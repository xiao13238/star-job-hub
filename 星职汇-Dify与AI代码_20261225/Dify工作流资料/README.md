# Dify 接入说明（三个应用）

## 一、总体边界（重要）
- Dify 在本项目中**只做辅助**：安全问答、岗位描述润色、推荐理由文案生成。
- Dify **不参与**匹配打分与排序（打分排序由 Spring Boot `MatchService` 完成）。
- Dify **不决定**审核结果，**不直接修改数据库**，不能绕过报名和审核流程。
- Dify 服务不可用时，后端 `DifyClient` 自动降级返回兜底文案，报名/审核主流程不受影响。

## 二、本地 Dify 环境
- Dify 已通过 Docker 部署在本机，控制台入口：`http://localhost`（网关 80 端口）。
- 后端调用 Dify 应用 API 的地址在 `application.yml` 的 `dify.base-url` 配置，默认 `http://localhost/v1`，如网关路由不同请按实际修改。

## 三、创建三个应用

### 应用 1：safety-assistant（安全问答，对话型）
1. 新建应用 → 选择「对话型应用（Chatflow / 聊天助手）」，命名“兼职安全小助手”。
2. 知识库：新建知识库并上传 `knowledge/兼职安全知识库.md`，分段为自动分段，开启向量检索。
3. 编排：绑定该知识库，系统提示词见 `prompts/01-安全问答助手提示词.md`。
4. 发布后在「访问 API」页面复制 API Key，填入 `application.yml` → `dify.api-keys.safety-assistant`。

工作流节点：
```
开始(接收 query、user)
   → 知识检索(绑定兼职安全知识库, TopK=3)
   → LLM(按系统提示词结合检索结果作答)
   → 结束(输出 answer)
```

### 应用 2：polish-assistant（岗位润色，文本生成型）
1. 新建应用 → 选择「文本生成 / Completion」，命名“岗位描述润色”。
2. 定义输入变量 `raw_description`，提示词见 `prompts/02-岗位描述润色助手提示词.md`。
3. 发布后复制 API Key，填入 `dify.api-keys.polish-assistant`。

工作流节点：
```
开始(输入 raw_description)
   → LLM(按润色约束整理表达, 不新增薪资福利)
   → 结束(输出 text)
```

### 应用 3：recommend-assistant（推荐理由，文本生成型）
1. 新建应用 → 选择「文本生成 / Completion」，命名“推荐理由生成”。
2. 定义输入变量 `student_summary`、`job_summary`，提示词见 `prompts/03-推荐理由生成助手提示词.md`。
3. 发布后复制 API Key，填入 `dify.api-keys.recommend-assistant`。

工作流节点：
```
开始(输入 student_summary、job_summary)
   → LLM(基于已有匹配点生成一句通俗理由, 不打分排序)
   → 结束(输出 text)
```

## 四、后端调用对应关系
| 场景 | Dify 应用 | 后端方法 | 接口 |
|---|---|---|---|
| 学生安全问答 | safety-assistant | `DifyClient.safetyAnswer` | `POST /assistant/chat` |
| 岗位描述润色 | polish-assistant | `DifyClient.polishDescription` | `POST /assistant/polish` |
| 推荐理由生成 | recommend-assistant | `DifyClient.recommendReason` | 推荐接口内部调用 `/jobs/recommend` |

## 五、API Key 配置示例
```yaml
dify:
  base-url: http://localhost/v1
  api-keys:
    safety-assistant: app-xxxxxxxx
    polish-assistant: app-xxxxxxxx
    recommend-assistant: app-xxxxxxxx
  timeout-ms: 5000
```

## 六、验收时说明
- 安全问答：学生端聊天页调用，依据知识库回答防骗问题。
- 岗位润色：企业发布岗位时调用，仅整理文案，不改变岗位事实信息。
- 推荐理由：后端排序完成后调用，只把匹配点改写成一句话，不影响推荐顺序。
