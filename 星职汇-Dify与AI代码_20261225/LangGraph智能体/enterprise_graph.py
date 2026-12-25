# -*- coding: utf-8 -*-
"""
企业端「岗位描述 AI 润色 + 合规自检」LangGraph 工作流。

图结构（对应课程练习）：
    START
      -> risk_scan      确定性规则节点：收费/证件/刷单/高薪诱导等特征初筛
      -> polish_llm     润色节点：只整理表达，不虚构薪资福利，不洗白违规内容（1-4 提示词+条件基础）
      -> critic_llm     复核节点：检查是否编造待遇、是否把违规要求包装成福利（3-2 自循环重评估）
            ├─ 通过 / 达到最大次数 -> finalize
            └─ 不通过且可重写     -> polish_llm（携带 feedback 回环）
      -> finalize -> END

边界：
- 只返回润色文本与风险提示，不替企业发布/修改岗位，不写数据库；
- 规则命中不等于最终处罚，仅提示企业修改，最终审核仍由管理员与人工流程决定。
"""
import json
import os
import re
from typing import Any, Dict, List, TypedDict

from langgraph.graph import END, START, StateGraph

import llm


MAX_POLISH_ATTEMPTS = int(os.getenv("MAX_POLISH_ATTEMPTS", "2"))


# ---------------- 状态结构（对应 1-1） ----------------

class PolishState(TypedDict, total=False):
    raw: str
    job_title: str
    rule_hits: List[Dict[str, Any]]
    risk_level: str
    draft: Dict[str, Any]
    critic: Dict[str, Any]
    attempts: int
    degraded: bool
    trace: List[str]
    result: Dict[str, Any]


# ---------------- 确定性合规规则 ----------------

FEE_PATTERN = r"押金|保证金|服装费|培训费|体检费|工本费|报名费|入会费|会费|充值|缴费|收费名额"
ID_DOC_PATTERN = r"扣押.{0,8}(?:身份证|学生证|银行卡)|身份证.{0,6}抵押|银行卡密码|短信验证码|提供.{0,4}银行卡号和密码"
FRAUD_PATTERN = r"刷单|刷信誉|刷销量|刷好评|垫付|连单|返利|博彩|彩票带赚"
HIGH_SALARY_PATTERN = r"日入\s*[5-9]\d{2}|日入上千|日赚上千|月入过万|轻松日赚\d{3,}|高薪日结"


def _hit(level: str, kind: str, message: str, words: List[str] | None = None) -> Dict[str, Any]:
    return {"level": level, "type": kind, "message": message, "words": words or []}


def _all_matches(pattern: str, text: str) -> List[str]:
    """用 finditer 取完整匹配，避免正则分组时 findall 只返回括号内片段，并去重。"""
    words: List[str] = []
    for m in re.finditer(pattern, text):
        word = m.group(0)
        if word and word not in words:
            words.append(word)
    return words


def risk_scan_node(state: PolishState) -> Dict[str, Any]:
    text = " ".join([state.get("job_title", ""), state.get("raw", "")])
    hits: List[Dict[str, Any]] = []

    checks = [
        ("HIGH", "FEE", "出现收费/押金/培训贷等表述，建议删除或改为不向学生收费", FEE_PATTERN),
        ("HIGH", "ID_DOC", "出现扣押证件或索要验证码/密码表述，涉嫌违法，必须删除", ID_DOC_PATTERN),
        ("HIGH", "FRAUD", "出现刷单、垫付、返利等诈骗特征，必须删除", FRAUD_PATTERN),
        ("MID", "SALARY", "出现明显高薪诱导话术，需保证薪资真实可兑现", HIGH_SALARY_PATTERN),
    ]
    for level, kind, message, pattern in checks:
        words = _all_matches(pattern, text)
        if words:
            hits.append(_hit(
                level, kind,
                f"{message}（命中：{'、'.join(words)}）",
                words,
            ))

    if any(h["level"] == "HIGH" for h in hits):
        level = "HIGH"
    elif hits:
        level = "MID"
    else:
        level = "NONE"

    trace = state.get("trace", []) + [f"合规规则扫描完成：{level}，命中 {len(hits)} 类"]
    return {"rule_hits": hits, "risk_level": level, "trace": trace}


# ---------------- 润色 LLM ----------------

POLISH_SYSTEM = """你是“星职汇”校园兼职平台企业端的岗位描述润色助手。

必须遵守：
1. 在不新增原文没有的薪资、福利、补贴、工作地点、工作时间、岗位内容、联系方式或录用承诺的前提下，主动做专业化、结构化改写：理顺语序、统一数字与时间表达，并基于原文提炼已有亮点（如“无需经验”“有人带教”“排班灵活”等，必须确有原文依据），让文案更清晰、更有吸引力；不要只做轻微换词或原样返回。岗位名称仅可来自给定的 jobTitle。
2. 不得把押金、收费、扣押证件、刷单垫付、高薪诱导等违规或高风险要求包装成合理制度或“福利”。若原文存在这类内容，不要帮其美化或扩写，应在 polished 中移除或弱化该收费/违规表述，并在 riskNotes 中明确提示企业删除或修改。
3. 不得使用“轻松月入过万”“躺赚”等夸大诱导话术；原文确有薪资数字时只能原样保留并提示需真实。
4. 输出是可直接粘贴回发布表单的岗位描述正文，语气专业、真实、面向学生。必须按内容分模块、分点呈现，避免整段堆砌：依据原文实际包含的信息，从「岗位亮点」「工作内容」「排班时间」「薪资说明」「任职要求」「工作地点」「联系方式」中选择对应模块，用【模块名】作为小标题并换行；原文没有的信息不得编造对应模块。若原文信息较少，至少拆成「工作内容」「其他说明」两组。

只输出一个 JSON 对象，不要输出 JSON 以外的文字：
{
  "polished": "润色后的岗位描述正文（可含换行与分点）",
  "changes": ["本次主要调整点，1-4 条"],
  "riskNotes": ["需要企业删除或补充的合规风险提示；没有则为空数组"]
}"""


CRITIC_SYSTEM = """你是岗位描述合规复核员，只检查润色质量，不直接改写。

检查：
1. polished 是否编造了原文和 jobTitle 都没有的薪资、福利、地点、时间、联系方式、岗位名称或承诺；
2. 是否把收费、扣证件、刷单、高薪诱导等违规内容美化成正当要求，且没有在 riskNotes 提示；
3. polished 是否语句完整、可直接使用，而不是解释性文字。

判定“是否编造”时，jobTitle 是企业填写的合法岗位名称来源，polished 中出现与 jobTitle 一致的岗位名称或性质不属于编造。
原文客观出现违规词也不代表润色节点编造；规则扫描节点已负责关键词命中，
不要仅因 polished 引用或删除了原文事实就判不通过，重点判断是否“新增不实信息”或“美化违规”。
允许并鼓励基于原文的结构化重组、小标题分点与亮点提炼；只要没有新增事实或美化违规，
不得仅因措辞更积极、增加了模块标题或调整了排版而判不通过。

只输出 JSON：{"passed": true 或 false, "feedback": "不通过时说明需要修正什么；通过时为空字符串"}"""


def _as_str_list(value: Any) -> List[str]:
    if not isinstance(value, list):
        return []
    return [str(v).strip() for v in value if str(v).strip()]


def polish_node(state: PolishState) -> Dict[str, Any]:
    raw = state.get("raw", "")
    title = state.get("job_title", "")
    hits = state.get("rule_hits", [])
    feedback = (state.get("critic") or {}).get("feedback", "")
    attempts = state.get("attempts", 0) + 1

    user_prompt = json.dumps({
        "jobTitle": title,
        "rawDescription": raw,
        "ruleHits": hits,
        "previousCriticFeedback": feedback or "（首次润色，无修改意见）",
    }, ensure_ascii=False, indent=2)

    trace = state.get("trace", [])
    try:
        text = llm.chat(POLISH_SYSTEM, user_prompt, temperature=0.3)
        data = llm.parse_json_lenient(text)
        polished = str(data.get("polished") or "").strip()
        if not polished:
            raise llm.LLMError("模型缺少 polished 字段")
        draft = {
            "polished": polished,
            "changes": _as_str_list(data.get("changes")),
            "riskNotes": _as_str_list(data.get("riskNotes")),
            "degraded": False,
        }
        trace = trace + [f"第 {attempts} 轮润色完成"]
    except Exception as exc:  # noqa: BLE001 - 模型失败时返回原文，不阻断企业填写
        notes = ["AI 润色服务暂时不可用，已保留原始描述，可稍后重试。"]
        if hits:
            notes.extend(h["message"] for h in hits)
        draft = {
            "polished": raw,
            "changes": [],
            "riskNotes": notes,
            "degraded": True,
            "error": str(exc)[:200],
        }
        trace = trace + [f"第 {attempts} 轮润色失败，降级返回原文：{str(exc)[:80]}"]

    return {"draft": draft, "attempts": attempts, "degraded": draft.get("degraded", False), "trace": trace}


def critic_node(state: PolishState) -> Dict[str, Any]:
    draft = state.get("draft") or {}
    if draft.get("degraded"):
        return {"critic": {"passed": True, "feedback": ""},
                "trace": state.get("trace", []) + ["降级结果跳过复核"]}

    user_prompt = json.dumps({
        "jobTitle": state.get("job_title", ""),
        "rawDescription": state.get("raw", ""),
        "ruleHits": state.get("rule_hits", []),
        "draft": draft,
    }, ensure_ascii=False, indent=2)

    trace = state.get("trace", [])
    try:
        data = llm.parse_json_lenient(llm.chat(CRITIC_SYSTEM, user_prompt, temperature=0.1))
        passed = str(data.get("passed")).strip().lower() in ("true", "1", "yes", "通过", "合格")
        critic = {"passed": passed, "feedback": str(data.get("feedback") or "").strip()}
        msg = "复核通过" if passed else f"复核要求重写：{critic['feedback'][:60]}"
    except Exception as exc:  # noqa: BLE001 - 复核异常不阻塞，直接采用当前润色
        critic = {"passed": True, "feedback": "", "error": str(exc)[:200]}
        msg = "复核服务异常，跳过复核"

    return {"critic": critic, "trace": trace + [msg]}


def route_after_critic(state: PolishState) -> str:
    if state.get("degraded"):
        return "finalize"
    if (state.get("critic") or {}).get("passed"):
        return "finalize"
    if state.get("attempts", 0) >= MAX_POLISH_ATTEMPTS:
        return "finalize"
    return "polish"


def finalize_node(state: PolishState) -> Dict[str, Any]:
    draft = state.get("draft") or {}
    hits = state.get("rule_hits", [])

    # 规则命中以确定性结果兜底；若模型 riskNotes 已覆盖对应命中词，则不重复追加整条提示。
    risk_notes = list(draft.get("riskNotes", []))
    for h in hits:
        words = h.get("words") or []
        covered = any(
            any(word and word in note for word in words)
            for note in risk_notes
        )
        if not covered and h.get("message"):
            risk_notes.append(h["message"])

    result = {
        "engine": "langgraph",
        "polished": draft.get("polished", state.get("raw", "")),
        "changes": draft.get("changes", []),
        "riskNotes": risk_notes,
        "riskHits": hits,
        "riskLevel": state.get("risk_level", "NONE"),
        "attempts": state.get("attempts", 0),
        "rounds": state.get("attempts", 0),
        "degraded": bool(state.get("degraded")),
        "trace": state.get("trace", []),
        "disclaimer": "AI 仅整理表达并提示合规风险，不会替企业发布或修改岗位，最终内容由企业确认。",
    }
    return {"result": result, "trace": state.get("trace", []) + ["汇总完成"]}


def build_graph():
    builder = StateGraph(PolishState)
    builder.add_node("risk_scan", risk_scan_node)
    builder.add_node("polish_llm", polish_node)
    builder.add_node("critic_llm", critic_node)
    builder.add_node("finalize", finalize_node)

    builder.add_edge(START, "risk_scan")
    builder.add_edge("risk_scan", "polish_llm")
    builder.add_edge("polish_llm", "critic_llm")
    builder.add_conditional_edges(
        "critic_llm",
        route_after_critic,
        {"polish": "polish_llm", "finalize": "finalize"},
    )
    builder.add_edge("finalize", END)
    return builder.compile()


_GRAPH = build_graph()


def run_polish(raw_description: str, job_title: str = "") -> Dict[str, Any]:
    final_state = _GRAPH.invoke({
        "raw": raw_description or "",
        "job_title": job_title or "",
        "attempts": 0,
        "rule_hits": [],
        "trace": [],
        "degraded": False,
    })
    return final_state["result"]
