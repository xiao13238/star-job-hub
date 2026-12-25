# 星职汇管理端 AI 审核助手（LangGraph）

管理端岗位审核页的“AI 审核建议”后端。它使用 LangGraph 编排：

```text
取数（Java 只读接口）→ 规则风险扫描 → AI 审核建议 → 复核自循环 → 汇总
```

> 边界：只生成建议和驳回理由草稿，**不自动审核、不下架、不封禁、不直连数据库写操作**。
> 通过/驳回仍由管理员在原页面点击，走 Spring Boot 原有接口、权限、通知和审计。

## 启动

首次启动先安装依赖（已创建 `.venv` 可跳过）：

```powershell
cd C:\Users\stu\IdeaProjects\xingzhihui\ai-admin-agent
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -i https://pypi.tuna.tsinghua.edu.cn/simple -r requirements.txt
```

之后双击 `启动AI审核助手.cmd`，或：

```powershell
.\.venv\Scripts\python.exe -m uvicorn app:app --host 127.0.0.1 --port 8001
```

健康检查：<http://127.0.0.1:8001/health>

## 接口

`POST http://127.0.0.1:8001/admin/audit`

- Header：`Authorization: Bearer <管理员登录 token>`
- Body：`{"jobId": 10}`
- 返回 `data`：`decision / summary / evidence / rejectDraft / actions / ruleHits / riskLevel / rounds / trace / disclaimer`

Python 会用同一 token 回调 Java：

- `GET /admin/jobs`
- `GET /admin/enterprises`
- `GET /admin/reports`
- `GET /admin/keywords`

## 配置

见 `.env`：Java 地址、服务端口、火山方舟模型 Key、复核最大轮数。

## 故障降级

- Java 未启动 / token 失效 / 非管理员：返回 502/401，前端提示原因。
- 大模型超时或返回非法 JSON：自动降级为纯规则扫描建议（`decision=MANUAL`、`degraded=true`），不影响原审核功能。
- 复核节点最多回环 `MAX_REVIEW_ROUNDS` 轮，防止无限循环。

## 回退

本目录为新增服务，不影响 Java 主系统。删除本目录并还原桌面备份 zip 中的前端文件即可完全移除入口。
