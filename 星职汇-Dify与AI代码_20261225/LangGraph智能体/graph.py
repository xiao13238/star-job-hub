# -*- coding: utf-8 -*-
"""
管理端岗位审核副驾 —— LangGraph 工作流。

图结构（对应课程练习）：
    START
      -> fetch_context   工具节点：带管理员 token 调用 Java 只读接口聚合数据（2-8 工具调度）
      -> rule_scan       确定性规则节点：风险词库 / 收费证件 / 薪资 / 企业与举报（1-4 条件判断基础）
      -> audit_llm       审核建议节点：输出结构化 JSON（2-4 嵌套字段与枚举）
      -> critic_llm      复核节点：证据是否充分、驳回理由是否具体（3-2 自循环重评估）
            ├─ 通过 / 达到最大轮数 -> finalize
            └─ 不通过且可重写     -> audit_llm（携带 feedback 回环）
      -> finalize -> END

边界：本图只生成“建议 + 驳回草稿”，不调用 Java 审核写接口，不自动通过/驳回/下架。
"""
import json
import re
from typing import Any, Dict, List, TypedDict

from langgraph.graph import END, START, StateGraph

import config
import llm
from xingzhihui_client import JavaClient, build_context


# ---------------- 状态结构（对应 1-1 / 2-4） ----------------

class AuditState(TypedDict, total=False):
    job_id: int
    token: str
    context: Dict[str, Any]
    rule_hits: List[Dict[str, str]]
    risk_level: str          # HIGH / MID / LOW / NONE
    draft: Dict[str, Any]
    critic: Dict[str, Any]
    rounds: int
    degraded: bool
    trace: List[str]
    result: Dict[str, Any]


# ---------------- 确定性规则 ----------------

FEE_PATTERN = r"押金|保证金|服装费|培训费|体检费|工本费|报名费|入会费|会费|充值|缴费|收费名额"
ID_DOC_PATTERN = r"扣押.{0,8}(身份证|学生证|银行卡)|身份证.{0,6}抵押|银行卡密码|短信验证码|提供.{0,4}银行卡号和密码"
FRAUD_PATTERN = r"刷单|刷信誉|刷销量|刷好评|垫付|连单|返利|博彩|彩票带赚"
HIGH_SALARY_PATTERN = r"日入\s*[5-9]\d{2}|日入上千|日赚上千|月入过万|轻松日赚\d{3,}"

HIGH_REPORT_TYPES = {"收费诈骗", "证件风险", "刷单诈骗"}


def _clip(value: Any, limit: int = 800) -> str:
    if value is None:
        return ""
    text = str(value)
    return text if len(text) <= limit else text[:limit] + "…"


def _hit(level: str, kind: str, message: str) -> Dict[str, str]:
    return {"level": level, "type": kind, "message": message}


def rule_scan_node(state: AuditState) -> Dict[str, Any]:
    ctx = state["context"]
    job = ctx["job"]
    enterprise = ctx.get("enterprise")
    reports = ctx.get("reports", [])
    keywords = ctx.get("keywords", [])

    hits: List[Dict[str, str]] = []

    text = " ".join([
        str(job.get("title") or ""),
        str(job.get("description") or ""),
        str(job.get("requirement") or ""),
        str(job.get("location") or ""),
        str(job.get("contact") or ""),
    ])

    # 1) 内置高危模式
    builtin_checks = [
        ("HIGH", "FEE", "出现收费/押金/培训贷等可疑表述", FEE_PATTERN),
        ("HIGH", "ID_DOC", "出现扣押证件或索要银行卡密码/验证码表述", ID_DOC_PATTERN),
        ("HIGH", "FRAUD", "出现刷单、垫付、返利等诈骗特征表述", FRAUD_PATTERN),
        ("MID", "SALARY", "出现明显高薪诱导话术", HIGH_SALARY_PATTERN),
    ]
    for level, kind, message, pattern in builtin_checks:
        found = re.search(pattern, text)
        if found:
            hits.append(_hit(level, kind, f"{message}（命中：{found.group(0)}）"))

    # 2) 管理端维护的风险关键词库
    for kw in keywords:
        word = (kw or {}).get("word")
        if word and str(word) in text:
            category = str(kw.get("category") or "风险词库")
            level = "HIGH" if any(x in category for x in ("诈骗", "收费", "证件", "刷单")) else "MID"
            hits.append(_hit(level, "KEYWORD", f"命中风险关键词「{word}」（分类：{category}）"))

    # 3) Java 规则引擎已写入的风险等级
    java_level = job.get("riskLevel")
    if java_level == "HIGH":
        hits.append(_hit("HIGH", "JAVA_RULE", f"平台规则引擎判定高风险：{job.get('riskHits') or ''}"))
    elif java_level == "MID":
        hits.append(_hit("MID", "JAVA_RULE", f"平台规则引擎提示：{job.get('riskHits') or ''}"))

    # 4) 岗位信息完整性
    missing_labels = []
    for field, label in [
        ("workTime", "工作时间"),
        ("location", "工作地点"),
        ("description", "岗位描述"),
        ("contact", "联系方式"),
    ]:
        if not job.get(field):
            missing_labels.append(label)
    if missing_labels:
        hits.append(_hit("MID", "INCOMPLETE", "岗位关键信息缺失：" + "、".join(missing_labels)))
    if job.get("suspicious") == 1:
        hits.append(_hit("MID", "SUSPICIOUS", "系统已将该岗位标记为信息待核实/可疑"))

    # 5) 薪资数值异常
    smin, smax = job.get("salaryMin"), job.get("salaryMax")
    try:
        if smin is not None and smax is not None and float(smin) > float(smax):
            hits.append(_hit("HIGH", "SALARY", f"薪资下限 {smin} 大于上限 {smax}，数据异常"))
        if smax is not None and float(smax) >= 300:
            hits.append(_hit("MID", "SALARY", f"时薪上限 {smax} 元明显高于常见校园兼职区间，需核实"))
    except (TypeError, ValueError):
        pass

    # 6) 企业资质与历史违规
    if enterprise:
        verify = enterprise.get("verifyStatus")
        if verify and verify != "APPROVED":
            hits.append(_hit("MID", "ENTERPRISE", f"发布企业核验状态为 {verify}，尚未完成认证"))
        if enterprise.get("publishBanned") == 1:
            reason = enterprise.get("banReason") or "未填写原因"
            hits.append(_hit("HIGH", "ENTERPRISE", f"企业当前处于限制发岗状态（原因：{reason}）"))
        violation_count = enterprise.get("violationCount") or 0
        if violation_count:
            hits.append(_hit("MID", "ENTERPRISE", f"企业历史核实违规 {violation_count} 次"))
    else:
        hits.append(_hit("LOW", "ENTERPRISE", "未匹配到企业账号信息"))

    # 7) 学生举报
    pending_reports = [r for r in reports if r.get("status") == "PENDING"]
    if pending_reports:
        severe = [r for r in pending_reports if r.get("reasonType") in HIGH_REPORT_TYPES]
        if severe:
            types = "、".join(sorted({str(r.get("reasonType")) for r in severe}))
            hits.append(_hit("HIGH", "REPORT", f"存在 {len(severe)} 条待处理高危举报（{types}）"))
        else:
            types = "、".join(sorted({str(r.get("reasonType")) for r in pending_reports}))
            hits.append(_hit("MID", "REPORT", f"存在 {len(pending_reports)} 条待处理举报（{types}）"))

    if any(h["level"] == "HIGH" for h in hits):
        risk_level = "HIGH"
    elif any(h["level"] == "MID" for h in hits):
        risk_level = "MID"
    elif hits:
        risk_level = "LOW"
    else:
        risk_level = "NONE"

    trace = state.get("trace", []) + [f"规则扫描完成：{risk_level}，命中 {len(hits)} 项"]
    return {"rule_hits": hits, "risk_level": risk_level, "trace": trace}


# ---------------- LLM 审核建议 ----------------

AUDIT_SYSTEM = """你是“星职汇”校园兼职平台的管理端审核副驾。
你的职责是基于系统提供的岗位、企业、举报和规则命中数据，给管理员提供审核建议。

铁律：
1. 只能依据给定数据，禁止编造不存在的资质、举报或条款；证据不足时选择 MANUAL。
2. 你没有审核权限，不能声称已通过或已驳回，只能输出建议和草稿。
3. 命中收费、扣证件、刷单等高危特征，或企业被限制发岗、存在高危举报时，倾向 REJECT 或 MANUAL。
4. 信息缺失、薪资异常、企业未认证等可补正问题，优先给出具体修改要求（MANUAL 或 REJECT 草稿）。
5. 驳回理由必须具体、可执行、语气专业克制，说明问题和企业修改方向，不能只写“不符合要求”。

只输出一个 JSON 对象，不要输出 JSON 以外的文字，格式：
{
  "decision": "APPROVE 或 REJECT 或 MANUAL",
  "confidence": 0到1之间的数字,
  "summary": "一句话审核结论",
  "evidence": ["支撑结论的关键事实，必须来自输入数据"],
  "rejectDraft": "建议驳回时给企业的具体原因与修改建议；非驳回场景为空字符串",
  "actions": ["建议管理员采取的后续动作"]
}"""


CRITIC_SYSTEM = """你是审核质量复核员，只检查审核建议质量，不直接改结论。
检查：
1. 结论是否有输入数据支撑，是否存在编造；
2. 驳回草稿是否具体说明了问题和修改方向；
3. 是否遗漏高危规则命中、待处理举报、企业限制发岗等关键风险；
4. 是否越权声称系统已自动执行审核。

判定“是否编造”时，以输入中同时给出的 job、enterprise、reports、ruleHits、riskLevel 为准；
这些就是审核节点可使用的原始数据，不能仅因某字段不在 ruleHits 或 draft 内，就认定审核节点编造。
只有当结论引用了上述输入中确实不存在的事实时，才判定为无依据。

只输出 JSON：{"passed": true 或 false, "feedback": "不通过时说明需要补充/修正什么；通过时为空字符串"}"""


def _job_view(job: Dict[str, Any]) -> Dict[str, Any]:
    fields = [
        "id", "title", "jobType", "location", "campusArea", "contactDepartment",
        "workTime", "salaryMin", "salaryMax", "requirement", "description",
        "contact", "deadline", "status", "suspicious", "trustBadge",
        "riskHits", "riskLevel", "qualMaterial", "qualRemark", "enterpriseName",
    ]
    view = {f: _clip(job.get(f)) for f in fields if job.get(f) not in (None, "")}
    if "requirement" in view:
        view["requirement"] = _clip(job.get("requirement"), 800)
    if "description" in view:
        view["description"] = _clip(job.get("description"), 800)
    return view


def _enterprise_view(ent: Dict[str, Any] | None) -> Dict[str, Any] | None:
    if not ent:
        return None
    return {
        "id": ent.get("id"),
        "enterpriseName": ent.get("enterpriseName") or ent.get("realName"),
        "verifyStatus": ent.get("verifyStatus"),
        "verifyRemark": ent.get("verifyRemark"),
        "publishBanned": ent.get("publishBanned"),
        "banReason": ent.get("banReason"),
        "violationCount": ent.get("violationCount"),
    }


def _reports_view(reports: List[Dict[str, Any]]) -> List[Dict[str, Any]]:
    return [
        {
            "reasonType": r.get("reasonType"),
            "detail": _clip(r.get("detail"), 300),
            "status": r.get("status"),
            "createTime": str(r.get("createTime") or ""),
        }
        for r in reports
    ]


def _norm_decision(value: Any) -> str:
    text = str(value or "").upper()
    if "APPROVE" in text or "通过" in text:
        return "APPROVE"
    if "REJECT" in text or "驳回" in text or "拒绝" in text:
        return "REJECT"
    return "MANUAL"


def _as_str_list(value: Any) -> List[str]:
    if not isinstance(value, list):
        return []
    return [str(v).strip() for v in value if str(v).strip()]


def _fallback_draft(hits: List[Dict[str, str]], risk_level: str) -> Dict[str, Any]:
    high = [h["message"] for h in hits if h["level"] == "HIGH"]
    mid = [h["message"] for h in hits if h["level"] == "MID"]
    if high:
        summary = "规则命中高危特征，AI 语义复核暂不可用，请人工重点核查后再决定是否驳回。"
        reject_draft = (
            "经平台规则扫描，该岗位存在以下需核实的问题："
            + "；".join(high[:3])
            + "。请补充合规说明与证明材料，在问题核实并整改前暂不予通过。"
        )
    else:
        summary = "AI 审核服务暂不可用，以下为规则扫描结果，请管理员人工审核。"
        reject_draft = ""
    return {
        "decision": "MANUAL",
        "confidence": None,
        "summary": summary,
        "evidence": high + mid,
        "rejectDraft": reject_draft,
        "actions": ["人工核对岗位描述与企业资质", "必要时联系企业补充材料"],
        "degraded": True,
    }


def audit_node(state: AuditState) -> Dict[str, Any]:
    ctx = state["context"]
    hits = state.get("rule_hits", [])
    feedback = (state.get("critic") or {}).get("feedback", "")
    rounds = state.get("rounds", 0) + 1

    user_payload = {
        "job": _job_view(ctx["job"]),
        "enterprise": _enterprise_view(ctx.get("enterprise")),
        "reports": _reports_view(ctx.get("reports", [])),
        "ruleHits": hits,
        "riskLevel": state.get("risk_level"),
        "previousCriticFeedback": feedback or "（首次审核，无修改意见）",
    }
    user_prompt = (
        "请基于以下 JSON 数据生成审核建议：\n"
        + json.dumps(user_payload, ensure_ascii=False, indent=2)
    )

    trace = state.get("trace", [])
    try:
        raw = llm.chat(AUDIT_SYSTEM, user_prompt, temperature=0.2)
        data = llm.parse_json_lenient(raw)
        draft = {
            "decision": _norm_decision(data.get("decision")),
            "confidence": data.get("confidence"),
            "summary": str(data.get("summary") or "").strip(),
            "evidence": _as_str_list(data.get("evidence")),
            "rejectDraft": str(data.get("rejectDraft") or "").strip(),
            "actions": _as_str_list(data.get("actions")),
            "degraded": False,
        }
        if not draft["summary"]:
            raise llm.LLMError("模型缺少 summary 字段")
        trace = trace + [f"第 {rounds} 轮 AI 建议：{draft['decision']}"]
    except Exception as exc:  # noqa: BLE001 - AI 失败降级为纯规则，不阻断审核页
        draft = _fallback_draft(hits, state.get("risk_level", "NONE"))
        draft["error"] = str(exc)[:200]
        trace = trace + [f"第 {rounds} 轮 AI 调用失败，降级规则建议：{str(exc)[:80]}"]

    return {"draft": draft, "rounds": rounds, "degraded": draft.get("degraded", False), "trace": trace}


def _as_bool(value: Any) -> bool:
    if isinstance(value, bool):
        return value
    return str(value).strip().lower() in ("true", "yes", "1", "pass", "passed", "通过", "合格")


def critic_node(state: AuditState) -> Dict[str, Any]:
    draft = state.get("draft") or {}

    # 降级草稿或已到最后一轮，不再额外调用复核模型
    if draft.get("degraded"):
        critic = {"passed": True, "feedback": ""}
        return {"critic": critic, "trace": state.get("trace", []) + ["降级结果跳过复核"]}

    ctx = state["context"]
    # 复核必须拿到与审核节点一致的完整原始数据（企业、举报、风险等级），
    # 否则会把审核节点正常引用的企业/举报字段误判为“编造”。
    user_prompt = json.dumps({
        "job": _job_view(ctx["job"]),
        "enterprise": _enterprise_view(ctx.get("enterprise")),
        "reports": _reports_view(ctx.get("reports", [])),
        "ruleHits": state.get("rule_hits", []),
        "riskLevel": state.get("risk_level"),
        "draft": draft,
    }, ensure_ascii=False, indent=2)

    trace = state.get("trace", [])
    try:
        raw = llm.chat(CRITIC_SYSTEM, user_prompt, temperature=0.1)
        data = llm.parse_json_lenient(raw)
        critic = {
            "passed": _as_bool(data.get("passed")),
            "feedback": str(data.get("feedback") or "").strip(),
        }
        msg = "复核通过" if critic["passed"] else f"复核要求重写：{critic['feedback'][:60]}"
    except Exception as exc:  # noqa: BLE001 - 复核失败不阻塞，直接放行当前建议
        critic = {"passed": True, "feedback": "", "error": str(exc)[:200]}
        msg = "复核服务异常，跳过复核"

    return {"critic": critic, "trace": trace + [msg]}


def route_after_critic(state: AuditState) -> str:
    if state.get("degraded"):
        return "finalize"
    critic = state.get("critic") or {}
    if critic.get("passed"):
        return "finalize"
    if state.get("rounds", 0) >= config.MAX_REVIEW_ROUNDS:
        return "finalize"
    return "audit"


def finalize_node(state: AuditState) -> Dict[str, Any]:
    ctx = state["context"]
    job = ctx["job"]
    draft = state.get("draft") or {}
    critic = state.get("critic") or {}

    result = {
        "jobId": job.get("id"),
        "jobTitle": job.get("title"),
        "decision": draft.get("decision", "MANUAL"),
        "confidence": draft.get("confidence"),
        "summary": draft.get("summary", ""),
        "evidence": draft.get("evidence", []),
        "rejectDraft": draft.get("rejectDraft", ""),
        "actions": draft.get("actions", []),
        "riskLevel": state.get("risk_level", "NONE"),
        "ruleHits": state.get("rule_hits", []),
        "reportsCount": len(ctx.get("reports", [])),
        "rounds": state.get("rounds", 0),
        "degraded": bool(state.get("degraded")),
        "criticFeedback": critic.get("feedback", ""),
        "warnings": ctx.get("warnings", []),
        "trace": state.get("trace", []),
        "disclaimer": "AI 仅提供审核建议与草稿，不会自动通过或驳回，最终操作由管理员确认。",
    }
    return {"result": result, "trace": state.get("trace", []) + ["汇总完成"]}


def _fetch_node(state: AuditState) -> Dict[str, Any]:
    client = JavaClient(config.JAVA_BASE_URL, state["token"])
    context = build_context(client, state["job_id"])
    trace = state.get("trace", []) + [
        f"已聚合岗位、企业、{len(context.get('reports', []))} 条举报与风险词库"
    ]
    return {"context": context, "trace": trace}


def build_graph():
    builder = StateGraph(AuditState)
    builder.add_node("fetch_context", _fetch_node)
    builder.add_node("rule_scan", rule_scan_node)
    builder.add_node("audit_llm", audit_node)
    builder.add_node("critic_llm", critic_node)
    builder.add_node("finalize", finalize_node)

    builder.add_edge(START, "fetch_context")
    builder.add_edge("fetch_context", "rule_scan")
    builder.add_edge("rule_scan", "audit_llm")
    builder.add_edge("audit_llm", "critic_llm")
    builder.add_conditional_edges(
        "critic_llm",
        route_after_critic,
        {"audit": "audit_llm", "finalize": "finalize"},
    )
    builder.add_edge("finalize", END)
    return builder.compile()


_GRAPH = build_graph()


def run_audit(job_id: int, token: str) -> Dict[str, Any]:
    final_state = _GRAPH.invoke({
        "job_id": job_id,
        "token": token,
        "rounds": 0,
        "rule_hits": [],
        "trace": [],
        "degraded": False,
    })
    return final_state["result"]
