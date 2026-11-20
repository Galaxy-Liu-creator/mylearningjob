# 手机号注册与阿里云 PNVS 接入

当前状态（2026-11-05）：按用户决定暂时关闭 SMS_ENABLED，默认改用[用户名滑块注册](滑块注册与短信扩展.md)。以下保留为后续短信扩展的配置说明。

2026-11-04。接入号码认证服务的短信认证 API，适用于已完成个人实名认证的账号。
现有邮箱注册继续使用 SMTP；本次只实现手机号注册，不开放手机号绑定或短信找回密码。

## 填写配置

仓库根目录 `.env` 已追加以下配置，已有配置保留。腾讯云运行时对应文件为
`/home/ubuntu/learning-deploy/.env`，部署 Compose 已透传同名变量到后端。

```dotenv
SMS_ENABLED=false
ALIBABA_CLOUD_ACCESS_KEY_ID=
ALIBABA_CLOUD_ACCESS_KEY_SECRET=
SMS_SIGN_NAME=
SMS_TEMPLATE_CODE=100001
SMS_SCHEME_NAME=learning-register
SMS_LIMIT_PER_PHONE_HOUR=5
SMS_LIMIT_PER_PHONE_DAY=10
SMS_LIMIT_PER_IP_HOUR=20
SMS_LIMIT_GLOBAL_DAY=100
```

1. 在[号码认证控制台](https://dypns.console.aliyun.com/)开通短信认证及控制台要求的关联功能。
2. 项目专用 RAM 用户创建 AccessKey，填写两个 `ALIBABA_CLOUD_ACCESS_KEY_*` 项。
   最小策略为 `dypns:SendSmsVerifyCode`、`dypns:CheckSmsVerifyCode`，Resource 为 `*`。
3. 从当前控制台复制系统赠送的签名名称，填写 `SMS_SIGN_NAME`；与系统赠送的登录/注册模板配套。
   模板通常为 `100001`，以账号当前列表为准。旧教程中的历史签名不作为默认配置。
4. 所有必填项填写后，将 `SMS_ENABLED` 改成 `true`。启用时缺少必填项会明确拒绝启动。
   保持 `false` 时其他功能正常，短信发码返回 `50302`，提示使用邮箱注册。
5. 本地重启后端；生产在发布本次代码与迁移后重建 backend 容器，使新增环境变量生效。
   2026-11-04 已按用户指令完成真实测试和生产发布。

AccessKey 只保存在受控环境配置中；不提交 `.env`，不进入前端或 API 响应、日志。
初期可按量付费测试。成功发码会收费，套餐应选择号码认证的短信认证产品。

## 接口与行为

| 接口 | 请求 | 响应 data |
|---|---|---|
| `POST /api/auth/register/phone-code` | `{ phone }` | `{ verificationId, expiresIn: 300, retryAfter: 60 }` |
| `POST /api/auth/register/phone` | `{ username, phone, code, password, nickname?, requestId, verificationId }` | `null` |

号码必须是11位中国大陆手机号（`1[3-9][0-9]{9}`）。用户名4–20位字母或数字；密码沿用统一策略。
前端去除号码首尾空格；服务端拒绝格式不合法的请求，不猜测国家区号或静默截断。

发码使用官方 Java SDK `dypnsapi20170525:2.0.0` 和 HTTPS endpoint `dypnsapi.aliyuncs.com`。
`SendSmsVerifyCode` 设置平台生成6位纯数字验证码、300秒有效、60秒冷却、重发覆盖旧码；
`ReturnVerifyCode=false`，不向服务端或浏览器返回明文验证码。发送与核验使用同一专用方案名。
核验只有 `Success=true`、`Code=OK`、`Model.VerifyResult=PASS` 且外部流水号匹配时通过。

Redis 保存独立的注册挑战、冷却、尝试计数和限额，手机号键以摘要表示。最多5次错误后作废。
核验成功后仅缓存与号码、挑战、验证码绑定的 HMAC，保留原过期时间，让数据库回滚后的同码重试
无需重复消费云端验证码。验证码不与绑定或找回密码共用。Redis 或云服务故障显式返回错误。
超时不自动重发付费短信；发送失败或结果不确定时，冷却与预算保留，防止重试造成额外发送。

用户与 `phone_registration` 消费记录同事务提交；数据库唯一 `request_id`、`verification_id`
提供请求幂等与挑战单次消费。相同请求重试核对用户名、手机号及密码；修改表单生成新 requestId。
成功后设置 `phone_verified=true`，跳转登录页预填用户名，可用手机号或用户名加密码登录。

## 数据库迁移与发布前检查

新增 `V14_9__phone_registration.sql`，不占用既有 V15 专项。迁移新增注册消费表，以及用户表
`active_phone` 生成列唯一索引。软删除账户不占用号码；已有空号码转为 NULL、活动号码去首尾空格。

发布前在目标库只读检查：

```sql
SELECT TRIM(phone) AS normalized_phone, COUNT(*) AS account_count
FROM `user`
WHERE deleted=0 AND phone IS NOT NULL AND TRIM(phone)<>''
GROUP BY TRIM(phone) HAVING COUNT(*)>1;
```

重复号码必须先人工处理。迁移通过临时唯一表在修改数据前拒绝重复，不选择或合并账户。
发布前备份并在副本验证 V14.8→V14.9。回滚应用时保留新增表、列和索引，不删除注册记录或业务卷。
新增唯一约束也保护手机号绑定与注册之间的并发竞争，现有歧义号码登录拒绝规则保留。
手机号账户注销时清空号码并清除验证标记，避免给20字字段追加账户ID后溢出，并释放号码。

## 验证

前端：`npm run test -- src/tests/邮箱注册.spec.ts --maxWorkers=1`、`npm run build`，
以及现有 `email-registration.spec.ts` 浏览器流程（包含手机号发码/重试、桌面窗口、明暗主题、缩放和 axe）。

后端：`AliyunPnvsClientTest`、`PhoneRegistrationIntegrationTest`、`EmailRegistrationIntegrationTest`、
`SecurityHttpContractTest`、`FlywayMigrationIntegrationTest`。事务、唯一约束和消费重试使用真实隔离 MySQL/Redis。
自动测试替换收费的 PNVS 外部边界。本轮另使用用户指定号码完成一次真实发码及核验，在生产备份隔离副本上完成注册、幂等重试和用户名/手机号登录；测试账户未写入生产。

2026-11-04 验证：前端18文件135项、最终注册组件11项、类型/生产构建通过；Chrome 5条流程、
桌面尺寸/矮窗口/缩放/明暗主题与axe通过。后端12类96项全部通过，无失败、错误或跳过，
编译和JAR构建通过；Compose配置通过。临时数据库/Redis/构建容器已清理，线上五服务healthy。
[完整汇总](手机号注册验收/verification-summary.json) · [后端汇总](手机号注册验收/backend-summary.json)。

## 官方资料

- [个人开发者接入指南](https://help.aliyun.com/zh/pnvs/use-cases/sms-verify-for-individual-developers)
- [SendSmsVerifyCode](https://help.aliyun.com/zh/pnvs/developer-reference/api-dypnsapi-2017-05-25-sendsmsverifycode)
- [CheckSmsVerifyCode](https://help.aliyun.com/zh/pnvs/developer-reference/api-dypnsapi-2017-05-25-checksmsverifycode)
- [短信认证新手指引](https://help.aliyun.com/zh/pnvs/getting-started/sms-authentication-service-novice-guide)


## 2026-11-04 上线结果

- 前后端版本：`pnvs20261104aa067bd6f832`；生产数据库 V14.9，短信开关已启用。
- 生产备份在私有目录保存并完成恢复演练，既有表行数保持；旧后端在V14.9上启动及手机号登录通过。
- 公网10项入口/权限/参数检查、135个HTML/JS/CSS摘要及TLS验证通过；五服务healthy，数据服务容器和全部挂载保留。
- 公开静态资源目录必须0755、文件0644；安全解包可能继承私有umask，封装镜像后须用nginx用户检查读取权限。运行配方已保存到发布目录 `FRONTEND_RUNTIME.Dockerfile`。
- 回滚目标为 `regbalance202611027f7cff0f4ab9` 的前后端和原受控配置，保留V14.9与业务卷。
- [上线回执](手机号注册验收/deployment-receipt.json) · [公网验证](手机号注册验收/public-verification.json)。

最终公网浏览器回归：4条功能流程及1项完整桌面尺寸/主题/缩放矩阵通过，axe通过；测试显式等待异步密码词库加载，不改变密码阈值或断言。
