# 阶段交接：邮箱接入、注册登录与 UI 收尾

更新时间：2026-11-05（Asia/Taipei）。阶段范围：2026-11-01～11-02，接续已上线的 V3 UI 与腾讯云部署阶段。

本文件是当前进度入口。状态依据为本阶段保存的构建、测试及上线回执；续接时先核对 Git、服务器版本与最新用户要求。[上阶段原始交接](HANDOFF-2026-10-31.md)保留截至10月31日的页面批次、设计与历史发布记录。

## 1. 当前项目进度

**32 / 32 个前端页面已实现并上线，项目处于上线后的用户验收与持续微调阶段。本阶段已完成邮箱 SMTP 接入、邮箱验证码注册、手机号滑块注册、三种登录标识以及注册页书签与比例收尾。**

| 模块 | 当前状态 | 说明与入口 |
| --- | --- | --- |
| V3 全站 UI | 已上线，按反馈持续微调 | 学科、学习总览、题库/套题、练习/答案、错题/复习、资源、AI、设置、管理页均沿用既有实现；详细页面批次见[上阶段交接](HANDOFF-2026-10-31.md) |
| 学习与管理体验 | 已上线 | 保留学习评估 HTML 导出、后台持续上传与上传历史、年度热力图、分类目录、管理看板及共享导航；[变更记录](docs/CHANGELOG.md) |
| QQ SMTP | 已配置并完成发信验证 | SMTP认证、受控测试邮件及生产注册发码成功；凭据保留在受控配置中 |
| 邮箱注册 | 已上线 | 必填用户名、邮箱、六位验证码和密码；昵称可选；[接入说明](docs/运维/邮箱注册与SMTP接入.md) |
| 用户名 / 邮箱 / 手机号登录 | 已上线 | 使用同一登录框；邮箱和手机号使用已验证绑定，歧义号码拒绝选取账户 |
| 注册入口 | 邮箱/手机号两个标签，已上线 | 完整手机号下自动显示滑块，号码保存为未验证资料；邮箱验证码继续保留；[本次验收](docs/运维/手机号滑块位置验收/verification-summary.json) |
| 短信注册扩展 | 代码保留，SMS_ENABLED=false | 当前手机号书签使用滑块；启用SMS后可恢复短信，密钥及已验证号码登录保留 |
| 找回密码、邮箱绑定/换绑 | 已有界面与后端链路 | 相关自动回归通过；真人生产闭环验收列为下一步 |
| 自助设备管理 | 后端/API已有，页面待接 | 会话列表与撤销函数已定义，尚无业务页面调用 |
| 域名 / Cloudflare / Turnstile | 按用户决定后置 | 继续使用服务器IP HTTPS；[后续接入指南](docs/运维/域名注册与Cloudflare接入指南.md) |
| 长期代码整改与外部门禁 | 继续按主题推进 | 见[当前审查档案索引](docs/代码审查/审查档案索引.md)和第7节 |

## 2. 当前线上版本

线上入口：[精英学院](https://150.158.179.219) · [注册页](https://150.158.179.219/register)。服务器根目录为`/home/ubuntu/learning-deploy`，SSH别名为`tencent`，Compose项目名为`learning-prod`。

| 项目 | 最近验收状态 |
| --- | --- |
| 前端发布快照 | `regflow2026110543788d799766` |
| 实际运行的后端版本 | `phoneslider20261105508336826950`；本次前端调整保持其容器与JAR |
| 当前完整源码快照SHA256 | `43788d79976649ded54cbcbe8565da184cff9013b8e8a925db6b32942daf7f82` |
| Git基准 | `17478405b7ca94a840c174cb8008682619aab910` |
| 数据库迁移 | `V14.10`，文件`V14_10__account_slider_registration.sql`；V15未创建 |
| 服务状态 | frontend、backend、mysql、redis、clamav五服务healthy |
| 证书 | IP HTTPS已启用，`learning-certificate.timer`为active |
| 最近公网验收 | 145个发布文件摘要一致、真实滑块出图、3条公网浏览器复验与自然下移测量通过 |

发布采用“Git基准＋已核对的未提交源码快照”。服务器`DEPLOYED_COMMIT`记录Git基准；`current`、`DEPLOYED_SOURCE`和发布目录中的`RELEASE_SOURCE.json`、`DEPLOYMENT_RECEIPT.json`定位完整发布内容。后端镜像存在与新前端发布标签同内容的兼容别名，实际运行容器仍保留上述后端版本。

证据入口：[最新上线回执](docs/运维/注册页自然布局验收/deployment-receipt.json) · [公网验证](docs/运维/注册页自然布局验收/public-verification.json) · [源码清单](docs/运维/注册页自然布局验收/source-manifest.json) · [腾讯云部署记录](docs/运维/腾讯云部署记录.md)。

## 3. 本阶段已完成内容

### 3.1 邮箱验证码与账户注册

- 用户设置4～20位字母或数字组成的用户名，输入任意可收信邮箱，获取六位随机数字验证码后完成注册。
- 验证码有效期300秒，重发间隔60秒，最多5次错误；重发替换旧验证码。注册、邮箱绑定和找回密码分别隔离。
- 邮箱去除首尾空格并转小写；注册后设置邮箱已验证。此前系统生成的内部用户名继续保留。
- 用户及`email_registration`消费记录同事务写入；`request_id`和`verification_id`的数据库唯一约束保障重试及单次消费。回滚后可重试，提交后的Redis清理故障通过同一requestId重试恢复。
- 用户名唯一性沿用数据库约束；请求重放同时核对用户名、邮箱和密码。前端网络失败保留表单及requestId，改动注册内容时生成新requestId。
- 密码沿用12～128位、字母/数字及`#&_`、强度及账户信息校验；服务端继续执行最终密码策略。
- SMTP默认`smtp.qq.com:465`，使用SSL；生产采用正式发送器。注册发信失败向调用方明确报错。
- 邮件预算覆盖注册、绑定和找回密码：每地址每小时5封、每日10封，全局每日500封；入口另有IP限流。

首次上线前完成重复邮箱预检、生产备份恢复及V14.7→V14.8演练，既有表行数保持一致、旧版本迁移校验通过；生产已执行V14.8。后续书签和比例微调保持该schema。迁移文件在`src/main/resources/db/migration/`，本次核对最新为V14.8。

### 3.2 注册方式与登录

- 当前默认邮箱注册，标签固定为“邮箱注册”“手机号注册”。SMS_ENABLED=false时手机号使用滑块；完整号码输入后直接出图，位置紧接手机号文本框。两种入口均必填用户名。
- 邮箱注册可用；PNVS扩展已验证并保留源码及配置，按用户11月5日决定暂时关闭。
- 登录支持用户名、已验证邮箱、已验证手机号；邮箱登录规范化处理。重复验证手机号或与另一账户数字用户名冲突时拒绝认证，避免选错账户。
- 注册成功后跳转登录页并预填用户名；旧的`?email=`预填方式继续兼容。
- 找回密码、邮箱绑定/换绑及会话撤销规则保留，SMTP失败显式返回；生产真人操作验收尚待补齐。

### 3.3 注册页最终视觉规则

以用户11月5日最新批注为准：**正常纵向表单，手机号位于密码下方；完整号码下自动展开滑块，创建按钮自然下移。**

- 移除注册内容固定高度和space-between；采用内容高度及普通字段间距，上方字段不会为填满页面而分散。
- 保持左右50/50分栏、公共横向内边距、520px内容宽度上限和现有字体、书签、主题。
- 矮窗口与缩放状态可滚动访问完整表单及操作。已实测用户1104×797及标准桌面尺寸、明暗主题和125%缩放。
- 本次运行改动仅RegisterView.vue模板重排及auth-surface.css两条布局规则；[说明与验收](docs/运维/注册页自然布局.md)。

全站仍复用`LearningWorkspace.vue`、`AppSidebar.vue`；主体与侧栏沿用近白/墨绿基准，卡片边框和阴影保持克制，AI助教沿用无外层卡片阴影的布局。后续优先对照运行中的已确认页面。

## 4. 已完成验证与证据范围

下表按代码快照与验收范围分别记录。

| 验证范围 | 结果 | 证据 |
| --- | --- | --- |
| 邮箱首次上线完整默认后端套件 | 92类、439项：436通过，0失败/错误，3项规模测试按开关跳过；AI/ClamAV标签专项未在该轮重跑 | [后端汇总](docs/运维/邮箱注册验收/backend-full-summary.json)、[邮箱验收](docs/运维/邮箱注册验收结果.json) |
| 后续用户名/手机号登录等认证回归 | 真实隔离MySQL/Redis下12类、87项全部通过，bootJar构建通过 | [认证回归汇总](docs/运维/注册方式与书签验收/verification-summary.json)、[认证上线回执](docs/运维/注册方式与书签上线回执.json) |
| 注册方式功能阶段前端 | 最近完整单元/组件套件18文件、131项通过，类型/生产构建通过 | [功能阶段回执](docs/运维/注册方式与书签上线回执.json) |
| 最新注册页比例 | 64组窗口/主题/方式/密码状态均与同窗口登录页等宽且无溢出；4项现有浏览器流程、2组axe通过；本机和云端类型/构建通过 | [布局汇总](docs/运维/注册页比例验收/summary.json)、[测量数据](docs/运维/注册页比例验收/geometry.json) |
| 最新公网与运行状态 | 135个产物摘要、TLS及页面入口通过；五服务healthy，证书计时器active；后端/数据服务容器及全部挂载保持 | [公网回执](docs/运维/注册页比例验收/public-verification.json)、[部署回执](docs/运维/注册页比例验收/deployment-receipt.json) |
| 真实SMTP | 认证成功，受控测试邮件被SMTP接收；生产注册发码返回200、有效期300秒，Redis实测TTL299秒 | [邮箱上线回执](docs/运维/邮箱注册上线回执.json) |

规模测试的3项跳过对应`StudySetScaleIntegrationTest`及`W0_SCALE_REVIEW`开关。自动浏览器用例拦截邮件接口，并阻断外部字体请求；真人收件箱确认、完整注册/找回密码/换绑与旧会话撤销操作另列下一步。

## 5. Git与工作区状态

- 当前分支：`codex/w0-w05-docker-test-baseline`。
- 本地HEAD：`17478405b7ca94a840c174cb8008682619aab910`。
- 远程：`origin` → `git@github.com:Galaxy-Liu-creator/mylearningjob.git`。
- 10月31日UI提交已在前序任务核对为已同步GitHub。用户随后明确要求邮箱部分暂不提交，因此11月1～2日认证、SMTP及注册页增量以未提交快照发布，本轮也只更新交接文档。
- 本次整理前暂存区为空，工作区存在大量早先的已修改/未跟踪文件及部分CRLF差异。续接先看`git status`和任务基线，逐文件区分本阶段内容与既有修改；提交按用户授权范围执行，避免`git add .`。
- 提交时沿用`AGENTS.md`的“变更大纲”要求。发布打包使用明确清单和SHA256：本阶段线上内容由基准提交及覆盖文件共同组成，打包时一并核对这些覆盖文件。

## 6. 运维与回滚接手

- 生产配置位于服务器`/home/ubuntu/learning-deploy/.env`，权限0600；`MAIL_USERNAME`、`MAIL_AUTH_CODE`已配置。本机补配材料在仓库外`../.deployment-secrets/`，配置值不写入交接或Git。
- SSH使用既有`tencent`别名。本机GNOME会话曾缺少代理变量，实际可用代理为`/run/user/1000/keyring/ssh`；必要时使用`SSH_AUTH_SOCK=/run/user/1000/keyring/ssh ssh tencent`。若代理拒绝签名，由用户在本机运行相同代理下的`ssh-add ~/.ssh/id_ed25519_tencent`解锁，口令由用户本人输入。
- 只更新前端时按既有方式保留后端、MySQL、Redis、ClamAV及持久化卷；运行配置和Nginx保持，发布标签按回执同步。证书沿用现有自动续期机制，变更前先核对真实证书状态与计时器。
- 当前前端回滚目标为`phoneslider20261105508336826950`：仅恢复其frontend镜像并同步RELEASE_TAG、current、DEPLOYED_SOURCE，保留实际运行的backend及V14.10业务卷。新发布标签提供与当前backend相同内容的镜像别名。
- 若回退整个认证功能版本，沿用[邮箱注册与SMTP接入](docs/运维/邮箱注册与SMTP接入.md)中的数据库备份及兼容回滚方案，保留V14.8与业务卷。当前清理继续保持dry-run，数据卷和新增表不作为常规应用回滚手段删除。
- 长期证据保存于仓库`docs/运维/`和服务器`releases/`、`backups/`；临时`/tmp`脚本仅作辅助。通用部署入口见[部署README](deploy/tencent/README.md)，逐次发布细节见[腾讯云部署记录](docs/运维/腾讯云部署记录.md)。

## 7. 待办与后续顺序

### 本阶段产品与验收待办

1. 使用受控真人邮箱完成生产闭环：注册并检查收件箱、用户名/邮箱登录、找回密码、绑定/更换邮箱、改密/恢复后旧会话撤销；记录最终体验。
2. 继续用户在线验收和页面反馈。注册页沿用第3.3节最终比例，业务区沿用已确认的V3规则。
3. 邮箱/手机号两标签及手机号下自动滑块已上线，V14.10保持；继续用户在线体验反馈。
4. 自助设备管理页面接入现有会话列表/撤销API，并补操作及故障恢复验收。
5. 域名购买、Cloudflare和Turnstile按用户决定后置，继续使用IP HTTPS。

### 长期代码与外部门禁

[10月29日未解决清单](docs/代码审查/2026-10-29-代码复查与问题归档/未解决问题清单.md)继续作为增量缺口入口。其中`UPL-001`、`DEP-001`仍列OPEN；处理前按现代码和对应证据复核，再按授权范围修复。后续预览/发布一致性、正式学科/套题关系、Outbox/Pending恢复/消费去重、复习原子化、ESSAY与向量检索按原波次推进。

历史环境的受控数据清理、连续七天观察、V15副本演练与审批仍由专题门禁管理；V15当前未创建，SB-09保持dry-run。状态及依赖顺序按[审查档案索引](docs/代码审查/审查档案索引.md)和[统一实施方案](docs/代码整改方案/统一整改实施方案与维护机制.md)执行；本阶段进度整理沿用这些问题状态。

## 8. 续接入口与常用验证

| 工作 | 主要代码/文档 |
| --- | --- |
| 注册/登录界面与书签 | [RegisterView](frontend/src/views/auth/RegisterView.vue)、[LoginView](frontend/src/views/auth/LoginView.vue)、[AuthShell](frontend/src/components/AuthShell.vue)、[认证页样式](frontend/src/styles/auth-surface.css) |
| 账户API与注册持久化 | [AuthController](src/main/java/com/example/learning/user/controller/AuthController.java)、[EmailRegistrationService](src/main/java/com/example/learning/user/service/EmailRegistrationService.java)、[RegistrationCodeStore](src/main/java/com/example/learning/user/service/RegistrationCodeStore.java)、[AuthService](src/main/java/com/example/learning/user/service/AuthService.java) |
| SMTP、预算与迁移 | [SmtpCodeSender](src/main/java/com/example/learning/user/service/sender/SmtpCodeSender.java)、[EmailDeliveryRateLimiter](src/main/java/com/example/learning/user/service/EmailDeliveryRateLimiter.java)、[V14.8](src/main/resources/db/migration/V14_8__email_registration.sql) |
| 接口与配置 | [API契约](docs/API契约.md)、`.env.example`、`deploy/tencent/compose.yml` |
| 功能与最新界面验收 | [邮箱说明](docs/运维/邮箱注册与SMTP接入.md)、[书签回执](docs/运维/注册方式与书签上线回执.json)、[最新比例记录](docs/运维/注册页比例与登录页对齐.md) |

在已有依赖环境下，从仓库根目录运行前端验证：

```bash
cd frontend
npm run test -- src/tests/邮箱注册.spec.ts --maxWorkers=1
npm run build
# 浏览器测试前启动本机Vite服务，默认目标为127.0.0.1:5173
npm run test:e2e -- email-registration.spec.ts
```

`npm run build`包含`vue-tsc --noEmit`；独立lint/typecheck脚本尚未配置。浏览器前先检查端口，使用本机已有Chrome；后端涉及事务/约束/迁移时继续使用隔离的真实MySQL/Redis环境。当前本机Gradle离线缓存不足，本阶段后端证据来自云端缓存与隔离测试库，测试容器已清理。后端相关入口为`EmailRegistrationIntegrationTest`、`AuthServiceTest`、`SecurityHttpContractTest`和`FlywayMigrationIntegrationTest`。

下一次接手先读取`AGENTS.md`、本文件、相关验收及用户最新指令。普通任务直接在明确范围内实施；只有用户显式调用Comet时才进入对应工作流。


## 2026-11-05 当前续接：手机号下自动滑块

用户最终要求只有邮箱注册、手机号注册两个标签。已发布`phoneslider20261105508336826950`：默认邮箱；完整手机号下自动加载拼图，取消点击展开。填写用户名/密码/昵称时保留未提交前的验证结果；换号、切换标签或过期使证明失效，网络重试保留原请求。

手机号随account注册接口保存到user.phone，phone_verified=false；注册后使用用户名登录，既有已验证联系方式登录和PNVS扩展保持。SMS_ENABLED=false，V14.10不变，无新增迁移。

后端113项、前端142项、Chrome7条与公网滑块2条通过，145个发布文件摘要一致，五服务healthy。回滚目标`slider20261105163650828383`；[证据](docs/运维/手机号滑块位置验收/)。未提交或推送Git。

## 当前页面补正：注册页自然排列

已按用户最新浏览器批注取消表单撑高和分散排列；密码在手机号上方，滑块在完整号码下自动显示，创建按钮随内容下移。前端版本与当前证据见第2节；后端、V14.10、短信关闭和账号规则保持。18项组件、本机8条/公网3条浏览器及145个产物摘要通过；没有Git提交或推送。
