# -*- coding: utf-8 -*-
"""大模型调用与宽松 JSON 解析（火山方舟 OpenAI 兼容接口）。"""
import json
import re
from typing import Any, Dict

import requests

import config


class LLMError(RuntimeError):
    pass


def chat(system_prompt: str, user_prompt: str, temperature: float = 0.2) -> str:
    if not config.LLM_API_URL:
        raise LLMError("未配置 LLM_API_URL。")
    if not config.LLM_API_KEY or "xxxx" in config.LLM_API_KEY:
        raise LLMError("未配置有效的 LLM_API_KEY。")
    if not config.LLM_MODEL:
        raise LLMError("未配置 LLM_MODEL。")

    payload = {
        "model": config.LLM_MODEL,
        "messages": [
            {"role": "system", "content": system_prompt},
            {"role": "user", "content": user_prompt},
        ],
        "temperature": temperature,
    }
    headers = {
        "Authorization": f"Bearer {config.LLM_API_KEY}",
        "Content-Type": "application/json",
    }

    try:
        resp = requests.post(
            config.LLM_API_URL,
            headers=headers,
            json=payload,
            timeout=config.LLM_TIMEOUT,
        )
    except requests.RequestException as exc:
        raise LLMError(f"大模型请求失败：{exc}") from exc

    if resp.status_code != 200:
        raise LLMError(f"大模型接口 HTTP {resp.status_code}：{resp.text[:200]}")

    try:
        data = resp.json()
        return data["choices"][0]["message"]["content"] or ""
    except (ValueError, KeyError, IndexError) as exc:
        raise LLMError(f"大模型返回结构无法解析：{resp.text[:200]}") from exc


def parse_json_lenient(text: str) -> Dict[str, Any]:
    """从模型输出中提取 JSON 对象，兼容 ```json 代码块和前后说明文字。"""
    if not text:
        raise LLMError("模型返回为空。")

    cleaned = text.strip()
    cleaned = re.sub(r"^```(?:json)?\s*", "", cleaned)
    cleaned = re.sub(r"\s*```$", "", cleaned)

    start = cleaned.find("{")
    end = cleaned.rfind("}")
    if start >= 0 and end > start:
        cleaned = cleaned[start:end + 1]

    try:
        result = json.loads(cleaned)
    except json.JSONDecodeError as exc:
        raise LLMError(f"模型未返回合法 JSON：{exc}") from exc

    if not isinstance(result, dict):
        raise LLMError("模型返回的 JSON 不是对象。")
    return result
