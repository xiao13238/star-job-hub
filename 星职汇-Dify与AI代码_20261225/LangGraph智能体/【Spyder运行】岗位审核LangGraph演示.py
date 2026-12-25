# -*- coding: utf-8 -*-
"""
Spyder 直接运行：管理端 LangGraph 岗位审核副驾（不依赖 8001 网页服务）。

用法：
1. 用 Spyder 打开本文件（解释器选 D:\\anaconda，已安装 langgraph）。
2. 直接按 F5 运行；可修改下面的 JOB_ID 切换要审核的岗位。
3. 观察控制台节点流转：
       fetch_context -> rule_scan -> audit_llm -> critic_llm
       复核不通过时自动回到 audit_llm，形成“生成-评分-带反馈重写”自循环，
       达到最大轮数或复核通过后进入 finalize。

边界：本脚本只读取 Java 后端数据并生成审核建议/驳回草稿，
     不会自动通过、驳回或下架岗位，最终仍由管理员人工确认。
"""
import os
import sys
import json

# 无论 Spyder 的工作目录在哪里，都切换到本文件目录，保证能读到 .env
HERE = os.path.dirname(os.path.abspath(__file__))
os.chdir(HERE)
if HERE not in sys.path:
    sys.path.insert(0, HERE)

import requests  # noqa: E402

import config  # noqa: E402
from graph import build_graph  # noqa: E402
from xingzhihui_client import JavaClient, JavaApiError  # noqa: E402

# ===================== 可修改参数 =====================
USERNAME = "admin"
PASSWORD = "admin123456"
JOB_ID = 12        # 想审核的岗位 ID；设为 None 时自动优先选待审核岗位，否则选第一个
# ======================================================

DECISION_CN = {
    "APPROVE": "建议通过",
    "REJECT": "建议驳回",
    "MANUAL": "建议人工复核",
}


def login_token():
    """用管理员账号登录 Java 后端，换取 JWT（与网页登录是同一个接口）。"""
    resp = requests.post(
        config.JAVA_BASE_URL.rstrip("/") + "/auth/login",
        json={"username": USERNAME, "password": PASSWORD},
        timeout=10,
    )
    body = resp.json()
    if body.get("code") != 200:
        raise RuntimeError(f"登录失败：{body.get('message') or resp.text[:200]}")
    return body["data"]["token"]


def pick_job_id(client, preferred):
    jobs = client.list_jobs()
    if not jobs:
        raise RuntimeError("当前没有可查看的岗位。")
    if preferred is not None:
        hit = next((j for j in jobs if str(j.get("id")) == str(preferred)), None)
        if hit:
            return hit["id"], hit.get("title")
        print(f"提示：未找到岗位 #{preferred}，改为自动选择。")
    pending = next((j for j in jobs if j.get("status") == "PENDING"), None)
    chosen = pending or jobs[0]
    return chosen["id"], chosen.get("title")


def show_node(node, out):
    """把每个节点返回的状态更新打印成易读的教学日志。"""
    print("\n" + "=" * 72)
    print(f"[节点] {node}")
    print("-" * 72)

    if node == "fetch_context":
        ctx = out.get("context", {}) or {}
        job = ctx.get("job", {}) or {}
        ent = (ctx.get("enterprise") or {}).get("enterpriseName") or "未匹配企业"
        print(f"岗位：{job.get('title')}（状态 {job.get('status')}）")
        print(f"企业：{ent}")
        print(f"举报：{len(ctx.get('reports', []))} 条；"
              f"风险词：{len(ctx.get('keywords', []))} 个")
        for w in ctx.get("warnings", []):
            print(f"  辅助数据降级提示：{w}")

    elif node == "rule_scan":
        print(f"规则风险等级：{out.get('risk_level')}；"
              f"命中 {len(out.get('rule_hits', []))} 项")
        for h in out.get("rule_hits", []):
            print(f"  - [{h.get('level')}] {h.get('message')}")

    elif node == "audit_llm":
        draft = out.get("draft", {}) or {}
        decision = DECISION_CN.get(draft.get("decision"), draft.get("decision"))
        print(f"第 {out.get('rounds')} 轮 AI 建议：{decision}"
              f"（置信度 {draft.get('confidence')}）")
        print(f"一句话结论：{draft.get('summary')}")
        evidence = draft.get("evidence", []) or []
        if evidence:
            print("依据：")
            for i, item in enumerate(evidence, 1):
                print(f"  {i}. {item}")
        if draft.get("rejectDraft"):
            print(f"驳回草稿：{draft.get('rejectDraft')}")
        if draft.get("degraded"):
            print("注意：大模型调用失败，本结果已降级为纯规则建议。")

    elif node == "critic_llm":
        critic = out.get("critic", {}) or {}
        print("质量复核：" + ("通过，进入汇总" if critic.get("passed") else "不通过，带意见回到审核节点重写"))
        if critic.get("feedback"):
            print(f"复核意见：{critic.get('feedback')}")

    elif node == "finalize":
        print("流程结束，最终结构化结果：")
        print(json.dumps(out.get("result", {}), ensure_ascii=False, indent=2))

    else:
        print(json.dumps(out, ensure_ascii=False, indent=2)[:1200])


def main():
    print("正在登录星职汇 Java 后端并构建 LangGraph 状态图 ...")
    token = login_token()
    client = JavaClient(config.JAVA_BASE_URL, token)

    job_id, title = pick_job_id(client, JOB_ID)
    print(f"选定岗位 #{job_id}：{title}")
    print("开始执行图（含大模型调用，约需 30-60 秒，请稍候）...")

    graph = build_graph()
    init_state = {
        "job_id": job_id,
        "token": token,
        "rounds": 0,
        "rule_hits": [],
        "trace": [],
        "degraded": False,
    }

    final_result = None
    # stream_mode="updates"：每执行完一个节点就推送该节点的状态更新，
    # 这样在 Spyder 控制台能清楚看到 audit <-> critic 的回环次数。
    for update in graph.stream(init_state, stream_mode="updates"):
        for node, out in update.items():
            show_node(node, out or {})
            if node == "finalize":
                final_result = (out or {}).get("result")

    print("\n" + "#" * 72)
    print("完成：AI 仅生成建议与草稿，不会自动审核；请在管理端页面人工确认。")
    print("#" * 72)
    return final_result


if __name__ == "__main__":
    try:
        main()
    except JavaApiError as exc:
        print(f"\n[后端接口错误] {exc}")
        print("请确认 8080 Java 后端已启动，且 admin 账号有权限访问管理端。")
    except requests.RequestException as exc:
        print(f"\n[网络连接错误] {exc}")
        print(f"请确认星职汇 Java 后端正在运行：{config.JAVA_BASE_URL}")
    except Exception as exc:  # noqa: BLE001
        print(f"\n[运行异常] {type(exc).__name__}: {exc}")
        raise
