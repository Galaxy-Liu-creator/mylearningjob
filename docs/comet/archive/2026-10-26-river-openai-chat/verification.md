---
generated_from_state_version: 17
---

# 验证

## 当前结果

- 结果: **已归档**
- 验证情况: **已完成检查，验证结果已确认**
- 目标周期: 1
- 迭代: 2
- 验证器尝试次数: 1
- 完成时间: 2026-10-26T01:35:43.011Z
- 摘要: No findings. 全新独立只读会话完成当前第2轮候选全部 A1–A5 验收；新增弃用兼容 DTO 无运行调用。发现旧检查前后摘要不同后，通过正式 request-checks 刷新四组证据，最新检查全部通过且输入摘要一致，全部验收项通过。

## 验收

| 编号 | 结果 | 来源 | 验收项 | 原因 |
| --- | --- | --- | --- | --- |
| A1 | passed | brief.md | A1：默认配置与本地 `.env` 使用 River `/v1`、官方 1017 模型 ID 和空待填 Key；示例与启动说明一致，其他凭据与既有 UI 文件保持不变。 | 独立读取当前 brief/完整 Spec、application.yml、AiProperties、.env.example、README 与启动脚本，River /v1、deepseek-ai/DeepSeek-V4.1-Flash-1017 和空默认 Key 一致；本地 .env 只核对 AI 三项及非 AI 原始字节哈希，其他配置保留。新局部复查、索引及阶段/统一方案与此范围一致。 |
| A2 | passed | brief.md | A2：助手和题目解析的共用客户端发送 Bearer OpenAI `/v1/chat/completions` 请求，消息角色正确，没有 Anthropic 头或 `/messages` 请求，URL 不重复 `/v1`。 | 独立审查 AiClientConfig 的 Bearer 头、AiClient 的 system/user 消息和 /chat/completions 追加，以及助手和题目解析调用链。核对 AiClientHttpTest 实际 loopback 请求断言与通过 XML：POST /v1/chat/completions、单层 /v1、无 x-api-key 和 anthropic-version。 |
| A3 | passed | brief.md | A3：文本/图片助手、题目解析流式 delta 和 `[DONE]`、聚合文本与资料 JSON 抽取保持可用；超时、鉴权、错误与截断能显式失败。 | 审查 ChatCompletionRequest 的 image_url data URL、助手附件与文本组装、资料 JSON 的 json_object/封装剥离、正文 delta 过滤、[DONE] 主动取消、非法/空/断流/超时/截断失败及下游 SSE 保存路径。核对 HTTP6项、流4项、助手21项、题目解析6项、dotenv1项 XML，合计38项0失败0错误0跳过。恢复的 AnthropicMessageRequest 保留既有构造器/字段/嵌套类型并标为 Deprecated；rg 在生产和测试中仅命中其自身声明，运行请求全部使用新 DTO。 |
| A4 | passed | brief.md | A4：协议/配置及相关既有服务测试通过；连接诊断仅发送最小测试提示词、输出脱敏；记录网络、未填Key或模型生成的实际结果，未填Key时明确待认证实测。 | 由本独立会话正式请求并执行 Runtime Action20 刷新原四组检查，全部 passed/退出0；candidateId 与当前候选一致，inputBefore=inputAfter=4e31cb7f0987445c32e6f5a7a22de4369941dad8feea84eb3772c2068f41c5d3，candidateInputFingerprintGate 非空。逐一核对日志 SHA256；刷新 Java 检查为 UP-TO-DATE，并核对 Action18 实际 test 执行成功与当前38项 XML；脚本8项实跑通过。诊断仅发送 Reply only OK.，不输出 Key/响应正文，覆盖配置优先级、鉴权、失败流及重定向。复用前次独立观察 /tmp/river-verifier-outcome.json 的无Key HTTP401/退出2；按确认范围记录待填 Key 后真实认证生成，本轮未重复联网。 |
| A5 | passed | brief.md | A5：UI交付保持已归档状态，本轮无前端UI改动、无提交推送部署，旧Key不出现在改动、报告、日志或新供应商请求中。 | 逐文件哈希核对138个既有前端/迁移文件与接手基线一致；非 AI dotenv 原始字节哈希一致，先前 UI archive 状态 done/pass。独立审查本次22文件并核对审查开始至回报前哈希未变；扫描本次文件、正式产物及最新四组日志无实际 Key 模式。Git 最新提交仍为2026-09-18的08b632d15287a25a9ab3c8fe38726f441678063c；本次无提交、推送或部署操作。 |

## 检查

| 检查 | 命令 | 工作目录 | 状态 | 退出码 | 耗时 |
| --- | --- | --- | --- | ---: | ---: |
| AI协议与相关服务38项后端回归 | GRADLE_USER_HOME=/tmp/river-gradle /home/liuhan/StudyDir/MyLearningProgram/Learning/gradlew --offline --no-daemon --max-workers=2 test --tests com.example.learning.ai.* --tests com.example.learning.assistant.service.AssistantServiceTest --tests com.example.learning.question.service.QuestionAiExplanationServiceTest --tests com.example.learning.config.DotenvEnvironmentPostProcessorTest | . | passed | 0 | 9100 ms |
| 脱敏诊断脚本8项回归 | PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s scripts -p [REDACTED] | . | passed | 0 | 162 ms |
| Shell启动脚本语法 | -n start.sh | . | passed | 0 | 39 ms |
| 配置、UI、迁移与其他凭据保留核对 | /tmp/river-verify-preservation.py | . | passed | 0 | 92 ms |

### Builder 报告的证据

以下为 Builder 报告，不等同于 Runtime 检查凭据或独立验收结果。

- 后端定向回归: passed — 38项，0失败/错误/跳过，包含实际HTTP与既有助手/题目解析/环境加载测试
- 诊断脚本: passed — 8项，包含环境优先级/脱敏/认证/失败流/重定向控制
- 增量质量与范围保留: passed — 恢复后的Git工作区/暂存区空白、Python语法、离线Java局部测试及范围保留核对通过
- River无密钥连通与鉴权: passed — 实际端点返回HTTP401；脚本退出2，按已确认验收记录为待填Key认证生成
- 已知限制: AI_API_KEY 按用户要求留空；真实模型生成需用户填入新Key后重跑脚本并重启后端。

## 阻塞项

_无。_

## 风险与跳过的工作

- AI_API_KEY 按用户要求留空；真实模型认证生成待用户填写 River 新 Key 并重启后执行最小诊断。已有独立无Key请求结果为 HTTP401/退出2。

## 之前的迭代

| 目标周期 | 迭代 | 尝试 | 结果 | 未解决项 | 摘要 | 完成时间 |
| ---: | ---: | ---: | --- | --- | --- | --- |
| 1 | 1 | 1 | pass | — | No findings. 独立只读核验本次River OpenAI Chat切换及全部A1–A5，通过；复用本候选的Runtime四组检查并核对38项Java测试和8项脚本测试证据。 | 2026-10-26T00:53:09.529Z |
| 1 | 1 | 2 | pass | — | No findings. 同一候选补核通过：三份复查文档与既有客观证据一致，最新Runtime四组检查通过且输入指纹稳定；A1–A5全通过，生产实现与首轮候选快照一致。 | 2026-10-26T00:58:57.849Z |
| 1 | 1 | 2 | recovery | — | The user chose to revise the implementation after Verify stopped. | 2026-10-26T01:07:44.505Z |
| 1 | 2 | 1 | pass | — | No findings. 全新独立只读会话完成当前第2轮候选全部 A1–A5 验收；新增弃用兼容 DTO 无运行调用。发现旧检查前后摘要不同后，通过正式 request-checks 刷新四组证据，最新检查全部通过且输入摘要一致，全部验收项通过。 | 2026-10-26T01:35:43.011Z |



## 结论

No findings. 全新独立只读会话完成当前第2轮候选全部 A1–A5 验收；新增弃用兼容 DTO 无运行调用。发现旧检查前后摘要不同后，通过正式 request-checks 刷新四组证据，最新检查全部通过且输入摘要一致，全部验收项通过。
