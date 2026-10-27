# River OpenAI Chat 接入

## 配置

使用环境变量与本地 `.env` 配置 `AI_BASE_URL=https://api.river.ai/v1`、`AI_MODEL=deepseek-ai/DeepSeek-V4.1-Flash-1017`、`AI_API_KEY=`。环境变量继续优先于 dotenv。用户自行填写新Key，旧Key不用于新域名。共用客户端继续服务助手、题目解析、资料抽取。

## Scenario: 供应商配置与说明

Acceptance: A1

默认值、示例、本地忽略配置和启动提示使用一致地址/模型；空Key有明确填写指引，其他秘密值与UI文件保持原样。

## Scenario: OpenAI Chat 请求

Acceptance: A2

客户端使用Bearer鉴权，system提示为messages中的system项，用户内容为user项。基础URL带/v1时，仅追加/chat/completions。移除Anthropic头和Messages路径；保留超时和User-Agent。

## Scenario: 流式与多模态

Acceptance: A3

文本和图片以OpenAI格式发送，图片为image_url.url中的data URL。流式仅转发回答content，不将reasoning当作答案；[DONE]后及时结束。JSON抽取设置json_object并保留JSON封装剥离。错误、缺Key、空响应、输出截断等显式失败，成功路径不改变现有下游SSE事件。

## Scenario: 可重复测试与认证边界

Acceptance: A4

使用可控HTTP响应验证实际路径/headers/body、delta/结束、JSON、图片、失败；执行相关既有测试。诊断脚本从本地配置读取而不打印Key，只发最小合成提示词。无新Key时记录连通/鉴权及待认证状态；若用户填Key后可进行最小真实生成测试。

## Scenario: 范围与秘密

Acceptance: A5

不修改前端UI、数据库或权限。先前UI归档保留。本轮无提交、推送、部署，旧Key不被输出/记录/发送到River。
