# 邮箱注册与 SMTP 接入

更新日期：2026-11-01（Asia/Taipei）。当前使用服务器 IP HTTPS；域名、Cloudflare 与 Turnstile 后置。

## 注册链路

用户设置用户名并输入任意正常收信邮箱 → 后端限流并生成随机六位验证码 → Redis 保存签名校验数据300秒 → 通过项目配置的SMTP邮箱发送 → 用户提交验证码、密码、昵称和requestId → 后端校验并创建已验证账户。

发信邮箱和收件邮箱可以属于不同服务商。注册验证码重发间隔60秒、最多5次错误，新验证码替代旧验证码。验证码与绑定、找回密码分别隔离；邮件文案明确5分钟有效。

新增用户必须设置4–20位字母或数字组成的用户名；登录页支持用户名、已验证邮箱和已验证手机号。旧账户ID及学习数据保持原有归属。注册页提供邮箱与手机号两个曲边书签，颜色跟随现有主题；两种表单都包含用户名，短信验证入口标记待开放。旧的仅用户名注册请求已收口到邮箱验证流程。接口字段见[API契约](../API契约.md)。

## 配置与实际收信

本地 `.env` 设置 `MAIL_ENABLED=true`；生产 `prod` 已启用正式SMTP发送器。服务器配置保存在 `/home/ubuntu/learning-deploy/.env`，权限保持0600：

```dotenv
MAIL_USERNAME=<发信邮箱>
MAIL_AUTH_CODE=<SMTP授权码>
MAIL_LIMIT_PER_ADDRESS_HOUR=5
MAIL_LIMIT_PER_ADDRESS_DAY=10
MAIL_LIMIT_GLOBAL_DAY=500
```

现有配置默认 `smtp.qq.com:465`，使用SSL。使用其他发信服务时，按服务商要求同时配置服务器地址、端口和TLS方式。SMTP授权码只留在受控配置中。上述限额由SMTP发送器统一执行，覆盖注册、绑定和找回密码；发码入口另有IP限流。

更新运行配置后按现有后端版本重建容器，使环境变量生效。真实验收使用受控收件邮箱；注册发码、邮箱绑定、更换邮箱、邮箱登录、找回密码及旧会话撤销分别记录结果。未启用真实SMTP时，邮箱注册明确报错；开发日志发送器不会把注册验证码作为真实投递。

## 数据迁移与重试

本次新增 `V14_8__email_registration.sql`；V15继续留给既有专项。发布前对目标数据库执行只读预检：

```sql
SELECT LOWER(TRIM(email)) AS canonical_email, COUNT(*) AS account_count
FROM `user`
WHERE email IS NOT NULL AND TRIM(email) <> ''
GROUP BY LOWER(TRIM(email))
HAVING COUNT(*) > 1;
```

发现重复邮箱时先核对归属并处置。迁移使用临时唯一表预检冲突，再统一空值及大小写，增加 `uk_user_email` 唯一约束；预检失败时尚未修改用户数据。

`email_registration` 与用户在同一数据库事务中写入，分别以 `request_id` 和 `verification_id` 唯一约束保障重试及验证码单次使用。验证码校验不提前消费，数据库回滚后仍可重试；提交成功后按验证码ID清理Redis，避免删掉后来重发的验证码。即使提交后Redis清理失败，数据库消费记录仍会拒绝验证码重用，同一请求标识重试可返回成功。

发布顺序：目标数据预检、备份与迁移演练 → 后端及迁移 → 前端 → 真实收信和账户恢复验收。代码回退保留新增表和唯一约束，先核对旧应用兼容性；不通过删表或清空数据卷回退。项目既有安全与生产发布门禁继续沿用[当前审查基线](../代码审查/审查档案索引.md)。

## 验证入口

后端回归包含 `EmailAddressTest`、`RegistrationCodeStoreTest`、`EmailDeliveryRateLimiterTest`、现有SMTP/认证/找回密码回归，以及真实MySQL、Redis的 `EmailRegistrationIntegrationTest` 和迁移回归。并发、回滚和数据库唯一性结论以真实依赖测试结果为准。

前端回归见 `frontend/src/tests/邮箱注册.spec.ts`；浏览器回归见 `frontend/tests/e2e/email-registration.spec.ts`，覆盖失败重试及桌面双栏、矮窗口、CSS缩放状态。浏览器用例拦截邮件API，不触发真实邮件发送。

## 注册方式与书签微调（2026-11-01）

邮箱注册必须设置用户名，手机号表单同样保留用户名；短信发码及提交按钮暂未开放。邮箱验证码沿用300秒有效期，昵称仍可选；注册成功后登录页预填用户名。原有自动生成用户名的账户继续保留。

书签使用用户参考图的曲边形状与邮箱/手机图标，配色直接使用现有主题变量。用户最后一次视觉要求之后，书签外的表单模板及样式与改前副本逐项一致。1024×768、1440×900、1920×1080、1440×600、1152×720与125%CSS缩放的日夜双主题共24组通过：文档和表单均无纵向溢出，按钮及登录入口可见；极矮窗口仍允许表单内部滚动以访问内容。

前端131项及类型/构建、4项Chrome流程和2组axe通过；云端真实MySQL/Redis完成87项认证相关回归，0失败/错误/跳过，覆盖用户名保存/冲突/重试和三种登录标识、未验证及歧义手机号拒绝登录。本轮无新增数据库迁移，V14.8保持不变；完整默认套件的436项历史结果见下方首次上线记录。

[本次上线回执](注册方式与书签上线回执.json)。

## 邮箱首次上线验证记录（2026-11-01）

[结构化验收结果](邮箱注册验收结果.json) · [上线回执](邮箱注册上线回执.json) · [后端测试汇总](邮箱注册验收/backend-full-summary.json)。

- 前端类型检查、生产构建通过；18个文件共130项单元/组件测试通过。
- Chrome浏览器测试通过：注册网络失败后的原表单/请求标识保留、成功后登录邮箱预填；注册与登录各覆盖1024×768、1440×900、1920×1080、1440×600及125% CSS缩放，包含日夜主题。
- Impeccable机械检查无命中。后端改用云端缓存及独立MySQL/Redis环境构建，先通过84项定向回归，再完成92个测试类的完整默认套件：436项通过、0失败、0错误，3项规模测试因`W0_SCALE_REVIEW`未启用而跳过；默认套件排除的AI/ClamAV专项未在本轮重跑。
- 生产数据重复邮箱预检为0；数据库备份恢复至隔离副本，V14.7→V14.8演练通过，27张既有表行数保持一致，旧版迁移校验通过。[迁移演练日志](邮箱注册验收/migration-rehearsal.log)。
- QQ SMTP认证与受控测试邮件发送成功；正式注册发码接口返回200、有效期300秒，Redis实测TTL为299秒。实际收件箱确认和真人账户注册/恢复操作留给用户验收；数据库事务、重试、并发、邮箱登录及恢复规则由自动回归覆盖。
- 前后端已发布至[注册页](https://150.158.179.219/register)，五服务healthy、证书计时器active；运行JAR摘要与已测试产物一致，135个公网HTML/JS/CSS摘要及页面/API/跳转检查通过。MySQL/Redis/ClamAV原容器、镜像及全部服务挂载保留。
- 昨日前端UI已在`origin/codex/w0-w05-docker-test-baseline`的`1747840`历史中，本轮没有提交或推送。邮箱工作以未提交源码快照`email2026110192e50b4b102f`发布；源码SHA256为`92e50b4b102f3616136145e54d87a90c0e2ebf29677d73f8530b677b5f6511c5`。

回滚使用`1fa6e34b3ad81d7db4939266d9deb349f48e4a95`目录及对应前后端镜像，先恢复服务并等待健康，再同步发布标签、`current`和部署元数据；保留V14.8新增表、唯一约束及业务数据卷。生产备份路径为`/home/ubuntu/learning-deploy/backups/email2026110192e50b4b102f/database-before-email.sql.gz`，文件权限0600，内容仅保留服务器。

后端验证在具备项目依赖及隔离测试数据库的环境执行：

```bash
./gradlew test --tests 'com.example.learning.user.service.*' \
  --tests 'com.example.learning.security.http.SecurityHttpContractTest' \
  --tests 'com.example.learning.config.FlywayMigrationIntegrationTest'
```
