# -*- coding: utf-8 -*-
"""
星职汇管理端 LangGraph 审核助手 —— FastAPI 入口。

启动：
    .venv\\Scripts\\python.exe -m uvicorn app:app --host 127.0.0.1 --port 8001
"""
from fastapi import FastAPI, Header, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

import config
from graph import run_audit
from enterprise_graph import run_polish
from xingzhihui_client import JavaApiError

app = FastAPI(title="星职汇管理端 AI 审核助手", version="1.0.0")

# 纯静态前端由 8080 提供，开发期直接跨域调用本服务
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)


class AuditRequest(BaseModel):
    jobId: int = Field(..., description="待审核岗位 ID")


@app.get("/health")
def health():
    return {"code": 200, "data": {"status": "up", "port": config.AGENT_PORT}}


@app.post("/admin/audit")
def admin_audit(body: AuditRequest, authorization: str = Header(default="")):
    if not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="缺少管理员登录令牌，请重新登录管理端。")

    token = authorization[len("Bearer "):].strip()
    try:
        result = run_audit(body.jobId, token)
        return {"code": 200, "message": "success", "data": result}
    except JavaApiError as exc:
        # 后端不可达 / 权限问题 / 岗位不存在
        raise HTTPException(status_code=502, detail=str(exc)) from exc
    except Exception as exc:  # noqa: BLE001 - 统一兜底，避免前端无限 loading
        raise HTTPException(status_code=500, detail=f"AI 审核助手异常：{exc}") from exc


class PolishRequest(BaseModel):
    rawDescription: str = Field(..., description="企业输入的原始岗位描述")
    jobTitle: str = Field(default="", description="可选岗位名称，辅助合规扫描")


@app.post("/enterprise/polish")
def enterprise_polish(body: PolishRequest):
    raw = (body.rawDescription or "").strip()
    if not raw:
        raise HTTPException(status_code=400, detail="岗位描述不能为空。")
    try:
        result = run_polish(raw, (body.jobTitle or "").strip())
        return {"code": 200, "message": "success", "data": result}
    except Exception as exc:  # noqa: BLE001 - 统一兜底，前端可回退到原文
        raise HTTPException(status_code=500, detail=f"AI 润色助手异常：{exc}") from exc


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host=config.AGENT_HOST, port=config.AGENT_PORT)
