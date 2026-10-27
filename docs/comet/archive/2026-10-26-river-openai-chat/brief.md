# 目标

暂停后续 UI 修改，收纳已接受的 UI 交付后，将项目 AI 助手与题目 AI 解析切换到 River 的 OpenAI Chat Completions 接口。API Key 由用户自行填写，配置完成后执行能真实完成的测试。

# 范围

沿用当前项目目录 `/home/liuhan/StudyDir/MyLearningProgram/Learning` 与现有分支，保留已完成 UI 和用户其他改动。

- 基础地址 `https://api.river.ai/v1`，实际请求 `POST https://api.river.ai/v1/chat/completions`；不请求 `/messages` 或 `/responses`。
- 官方模型 ID `deepseek-ai/DeepSeek-V4.1-Flash-1017`，对应用户指定 DeepSeek-V4.1-Flash-1017。
- 共用 AiClient 改用 `Authorization: Bearer`、system/user messages、OpenAI SSE delta 与 `[DONE]`。保留当前流式界面与完整文本聚合接口。
- 共享客户端也被资料 JSON 抽取使用：保留 JSON 模式、既有错误传递和超时，覆盖其兼容性，不改业务提示词与数据流程。
- 助手图片附件按 OpenAI `image_url` data URL 格式发送，保留文本/文档输入。
- 本地忽略文件 `.env` 的旧 AI Key 清空为 `AI_API_KEY=`，由用户填新 Key；更新 URL、模型与示例配置。其他数据库、Redis、JWT 等凭据保持原样，不输出、不发送旧 Key。
- 更新 README 与启动说明中的旧地址、模型和路径说明，增加可重复的轻量 AI 接口检查入口。
- 测试真实请求形状、Bearer、路径仅一层 `/v1`、图片、JSON、流式结束及失败。新 Key 尚未填写时仅验证无密钥连接/鉴权响应，记录真实生成调用待用户填 Key；不把模拟结果写成真实模型调用成功。

官方技术来源：
- https://docs.river.ai/guides/inference/ — 地址、Chat Completions、Bearer、流式结束。
- https://docs.river.ai/guides/inference-models/ — 1017 模型完整 ID。
- https://docs.river.ai/guides/inference-controls/ — `reasoning_effort`、`max_tokens`、JSON 模式。
- https://docs.river.ai/guides/inference-images/ — 图片 content block。

## 目录结构

### 新建

- `src/main/java/com/example/learning/ai/dto/` 内 OpenAI 请求 DTO — 消息、JSON 与图片请求结构。
- `src/test/java/com/example/learning/ai/` 内必要的配置/HTTP/流式协议测试 — 实际请求形状和失败回归。
- `scripts/check-ai-connection.py` — 只从环境或本地 `.env` 读取配置，发送最小无业务数据的诊断请求并脱敏输出。

### 修改

- `src/main/java/com/example/learning/ai/client/AiClient.java` — OpenAI chat 请求和流解析。
- `src/main/java/com/example/learning/ai/config/` — Bearer 与可填写配置。
- `src/main/java/com/example/learning/assistant/service/` — 图片/文本内容块适配。
- `src/test/java/com/example/learning/ai/`、`assistant/service/` 与必要测试支持 — 匹配协议并回归现有行为。
- `src/main/resources/application.yml`、`.env.example`、本地忽略 `.env` — URL、模型与空 Key。
- `README.md`、`start.sh`、`start.ps1` — 可用配置与调用说明。

### 删除

- 不再被引用的 Anthropic 请求 DTO（若完全替换）；不删除其他功能或用户数据。

### 明确不建

- 前端 UI、数据库迁移、新的模型供应商路由系统 — 本轮只切换共用 AI 接口。
- 新 Key、可用默认密钥或硬编码凭据 — 用户自行填写。

# 非目标

不继续 UI 设计或修改，不改题库/导入/答题业务语义、数据库、认证权限，不处理历史审查的其他缺陷；不提交、推送、部署，不复用旧供应商 Key 向新域名发请求。

# 验收示例

- A1：默认配置与本地 `.env` 使用 River `/v1`、官方 1017 模型 ID 和空待填 Key；示例与启动说明一致，其他凭据与既有 UI 文件保持不变。
- A2：助手和题目解析的共用客户端发送 Bearer OpenAI `/v1/chat/completions` 请求，消息角色正确，没有 Anthropic 头或 `/messages` 请求，URL 不重复 `/v1`。
- A3：文本/图片助手、题目解析流式 delta 和 `[DONE]`、聚合文本与资料 JSON 抽取保持可用；超时、鉴权、错误与截断能显式失败。
- A4：协议/配置及相关既有服务测试通过；连接诊断仅发送最小测试提示词、输出脱敏；记录网络、未填Key或模型生成的实际结果，未填Key时明确待认证实测。
- A5：UI交付保持已归档状态，本轮无前端UI改动、无提交推送部署，旧Key不出现在改动、报告、日志或新供应商请求中。
