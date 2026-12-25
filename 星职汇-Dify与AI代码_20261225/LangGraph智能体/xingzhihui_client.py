# -*- coding: utf-8 -*-
"""
星职汇 Java 后端只读客户端。

边界：
- 只调用管理端 GET 接口聚合审核上下文，不调用任何审核/下架/封禁等写接口；
- 写操作仍由管理员在原页面点击按钮，走 Java 原有事务、权限与通知逻辑；
- 透传浏览器中的管理员 JWT，权限完全由 Spring Security 校验。
"""
from typing import Any, Dict, List, Optional

import requests


class JavaApiError(RuntimeError):
    """调用星职汇后端失败。"""


class JavaClient:
    def __init__(self, base_url: str, token: str, timeout: int = 10):
        self.base_url = base_url.rstrip("/")
        self.timeout = timeout
        self.session = requests.Session()
        self.session.headers.update({
            "Authorization": f"Bearer {token}",
            "Content-Type": "application/json",
        })

    def _get(self, path: str, params: Optional[Dict[str, Any]] = None) -> Any:
        try:
            resp = self.session.get(
                self.base_url + path,
                params={k: v for k, v in (params or {}).items() if v not in (None, "")},
                timeout=self.timeout,
            )
        except requests.RequestException as exc:
            raise JavaApiError(f"无法连接星职汇后端（{self.base_url}）：{exc}") from exc

        if resp.status_code == 401:
            raise JavaApiError("登录已过期，请重新登录管理端后再试。")
        if resp.status_code == 403:
            raise JavaApiError("当前账号无权访问管理端接口，请使用管理员账号。")

        try:
            body = resp.json()
        except ValueError as exc:
            raise JavaApiError(f"后端返回非 JSON 内容（HTTP {resp.status_code}）。") from exc

        if not resp.ok:
            msg = body.get("message") if isinstance(body, dict) else None
            raise JavaApiError(msg or f"后端请求失败（HTTP {resp.status_code}）。")

        if isinstance(body, dict) and body.get("code") not in (None, 200):
            raise JavaApiError(body.get("message") or "后端业务返回失败。")

        return body.get("data") if isinstance(body, dict) else body

    def list_jobs(self, status: Optional[str] = None) -> List[Dict[str, Any]]:
        return self._get("/admin/jobs", {"status": status}) or []

    def list_enterprises(self, status: Optional[str] = None) -> List[Dict[str, Any]]:
        return self._get("/admin/enterprises", {"status": status}) or []

    def list_reports(self, status: Optional[str] = None) -> List[Dict[str, Any]]:
        return self._get("/admin/reports", {"status": status}) or []

    def list_keywords(self, enabled: int = 1) -> List[Dict[str, Any]]:
        return self._get("/admin/keywords", {"enabled": enabled}) or []


def _safe_list(call, warning: str, warnings: List[str]) -> List[Dict[str, Any]]:
    """辅助数据拉取失败时降级为空列表，不阻断主岗位审核。"""
    try:
        return call() or []
    except JavaApiError as exc:
        warnings.append(f"{warning}：{exc}")
        return []


def build_context(client: JavaClient, job_id: int) -> Dict[str, Any]:
    """聚合单个岗位审核所需的全部只读信息。"""
    warnings: List[str] = []

    # 岗位是必须存在的核心数据
    jobs = client.list_jobs()
    job = next((j for j in jobs if str(j.get("id")) == str(job_id)), None)
    if job is None:
        raise JavaApiError(f"未找到岗位 #{job_id}，或该岗位不在当前管理员可见范围内。")

    enterprise_user_id = job.get("enterpriseUserId")

    enterprises = _safe_list(client.list_enterprises, "企业列表获取失败", warnings)
    enterprise = next(
        (e for e in enterprises if str(e.get("id")) == str(enterprise_user_id)),
        None,
    )

    all_reports = _safe_list(client.list_reports, "举报列表获取失败", warnings)
    reports = [r for r in all_reports if str(r.get("jobId")) == str(job_id)]

    keywords = _safe_list(client.list_keywords, "风险词库获取失败", warnings)

    return {
        "job": job,
        "enterprise": enterprise,
        "reports": reports,
        "keywords": keywords,
        "warnings": warnings,
    }
