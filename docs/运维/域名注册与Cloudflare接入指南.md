# 域名注册、Cloudflare 接入与账号注册功能规划

更新日期：2026-10-29（Asia/Taipei）。适用项目：Learning。

2026-11-01 决定：域名、Cloudflare DNS/代理和Turnstile后置，继续使用IP HTTPS。当前优先完成五分钟邮箱验证码注册、邮箱登录及SMTP接入；实现与验收入口见[邮箱注册与SMTP接入](邮箱注册与SMTP接入.md)。

本文从“已注册 Cloudflare 账号、目前通过服务器公网 IP 访问项目”开始，说明购买域名、配置网站入口和接入注册防刷的操作顺序。后半部分是邮箱、手机号注册的后续实施计划，待办按实际完成情况勾选。

## 1. 先了解费用和推荐路线

**域名通常需要付费，按年注册和续费；本项目初期可以使用 Cloudflare Free 和免费的 Turnstile。**

建议先在腾讯云注册一个普通 `.com` 或 `.cn` 域名，继续由腾讯云运行现有项目，再使用 Cloudflare 管理 DNS。这样域名购买、实名认证和腾讯云服务器相关手续可以在同一平台处理。

| 项目 | 费用与本项目建议 |
| --- | --- |
| 域名注册 | 向域名注册商支付，先买 1 年；同时核对首年价和续费价 |
| 域名续费 | 本次查询腾讯云标准续费参考价：`.com` 90 元/年，`.cn` 38 元/年 |
| Cloudflare 账号与基础 DNS | 选择 Free 方案即可开始 |
| Cloudflare 网站代理 | 初期评估 Free 方案中的基础缓存和防护；高级能力按需付费 |
| Turnstile 人机验证 | Free 方案可供本项目初期使用 |
| HTTPS 证书 | 可使用免费的 Let's Encrypt 证书，安排自动续期 |
| 腾讯云服务器 | 继续承担现有服务器费用；域名费用另计 |
| 腾讯云 ICP 备案 | 自助备案服务免费；用于备案的云资源需要符合平台条件 |
| 验证码邮件 | 根据发信服务商和用量确定；项目现有 QQ SMTP 可先用于小范围联调 |
| 验证码短信 | 独立开通短信服务，按服务商套餐或实际用量收费 |

价格核对日期为 2026-10-29。上表续费参考价来自[腾讯云续费价格页](https://buy.cloud.tencent.com/domain/price?type=renew)，适用于普通标准域名；首年优惠、特殊域名及最终金额以购买页面为准。选择普通 `.com` 时，可先按约 100 元/年的域名预算规划；选择 `.cn` 时，可先按约 50 元/年规划。

购买一个根域名后，可以自行配置 `learn.example.com`、`www.example.com` 等子域名，普通 DNS 子域名配置无需逐个购买。本文统一使用以下演示值，操作时替换成实际值：

| 名称 | 演示值 | 含义 |
| --- | --- | --- |
| 根域名 | `example.com` | 在注册商购买、在 Cloudflare 添加的域名 |
| 项目访问域名 | `learn.example.com` | 用户最终打开的网站地址 |
| 公网 IPv4 | `<服务器公网IPv4>` | 腾讯云实例详情中的公网地址 |
| 网站入口 | `https://learn.example.com` | 前端和 `/api/` 共用同一入口 |

参考：[腾讯云域名注册说明](https://cloud.tencent.com/document/product/242/9595)、[腾讯云 ICP 备案费用与准备](https://cloud.tencent.com/document/product/243/45097)、[Turnstile 套餐](https://developers.cloudflare.com/turnstile/plans/)、[Let's Encrypt 入门](https://letsencrypt.org/getting-started/)。

## 2. 当前项目情况与执行顺序

仓库中的部署记录和代码显示：

| 项目 | 当前情况 | 后续工作 |
| --- | --- | --- |
| 对外访问 | 用户确认目前使用公网 IP；[部署记录](腾讯云部署记录.md)记载地址为 `150.158.179.219` | 在控制台核对实际地址、实例地域和备案情况 |
| 部署方式 | 腾讯云服务器，Nginx 提供前端并转发 Spring Boot API | 保留现有运行方式，增加域名配置 |
| HTTPS | 当前采用公网 IP 证书，已有续期脚本 | 增加匹配项目域名的证书并验证续期 |
| 注册与登录 | 后端按用户名注册和查询登录用户 | 扩展邮箱、手机号注册及登录 |
| 联系方式 | 已有邮箱、手机号、验证状态和绑定接口 | 复用字段，统一格式和唯一性约束 |
| 验证码 | 已有 Redis 验证码与 SMTP 发送实现 | 增加注册用途、匿名入口和防刷校验 |
| 短信 | 正式 SMTP 发送器仅处理邮箱通道 | 增加真实短信发送实现 |
| Turnstile | 当前代码尚未接入 | 创建组件，完成前端取 token 和后端验证 |

本指南采用以下顺序：

```text
确认服务器地域、主体和预算
  → 注册域名、完成域名实名认证
  → 大陆服务器完成 ICP 备案
  → Cloudflare DNS 接管、先使用灰云解析
  → 项目适配域名、HTTPS 和 CORS
  → 创建并接入 Turnstile
  → 上线邮箱注册、邮箱登录和找回密码闭环
  → 根据访问实测决定是否开启橙云代理
  → 短信资质与预算就绪后增加手机号注册
```

注册域名和本地代码开发可以并行。大陆网站的公开上线以备案完成为前置；DNS 接管本身可以提前准备。

## 3. 购买前，先确认服务器地域和备案路线

1. 登录腾讯云控制台，找到正在运行项目的云服务器或轻量应用服务器。
2. 打开实例详情，记录“地域”和“公网 IP”。地域以实例页面为准。
3. 按下表确定路线。

| 实例地域 | 处理方式 |
| --- | --- |
| 中国大陆，例如北京、上海、广州 | 使用大陆云资源公开提供网站服务前办理 ICP 备案；优先在境内有资质的注册商购买支持备案的域名 |
| 中国香港、中国澳门、中国台湾及其他境外地域 | 按当地及云服务商要求准备上线；腾讯云中国大陆接入的 ICP 备案要求通常不适用该托管场景 |

腾讯云备案会核验域名后缀、实名状态和域名持有人与备案主体的关系；境外注册商注册的域名需要转入境内有资质的服务商后才能按其要求备案。因此，**如果本项目使用大陆实例，本指南优先采用“腾讯云注册域名 + Cloudflare DNS”**。[备案域名要求](https://cloud.tencent.com/document/product/243/18905)

Cloudflare 账号、域名购买和 DNS 管理分别承担不同工作：购买及续费留在腾讯云，DNS 在后续步骤交给 Cloudflare。网站托管在大陆时，Cloudflare 代理接入也沿用上述备案前置要求。

## 4. 在腾讯云注册域名：逐步操作

### 4.1 准备账号和实名信息模板

1. 登录用于管理本项目服务器的腾讯云账号，确认账号实名认证已完成。
2. 进入“域名注册”控制台，找到“信息模板”。
3. 点击“新建模板”，根据实际选择“个人”或“企业”。
4. 填写域名所有者、联系人、地址、已验证邮箱和手机号，提交所需证件材料。
5. 等待模板显示已通过实名审核。计划个人备案时使用本人信息；企业备案按企业主体准备。

操作入口和字段见[腾讯云信息模板管理](https://cloud.tencent.com/document/product/242/15435)。

### 4.2 查询名字、比较首年价和续费价

1. 打开[腾讯云域名注册页面](https://buy.cloud.tencent.com/domain/)。
2. 输入想注册的名称，查询 `.com`、`.cn` 等候选后缀。
3. 选择显示可新注册的普通域名。已被注册的名字可以更换拼写或后缀。
4. 选容易记、容易输入、与项目用途相符的名称；检查是否容易与现有品牌混淆。
5. 查询该后缀的续费价格，再决定是否加入购物车。先购买一个根域名即可。

如果计划大陆备案，在加入购物车前核对该后缀属于平台支持的[可备案域名范围](https://cloud.tencent.com/document/product/243/18905)。

### 4.3 下单并确认注册结果

1. 点击“立即加购”，再进入订单页。
2. 注册时长先选 **1 年**。
3. 选择已通过实名审核的信息模板。
4. 核对完整域名拼写、后缀、购买年限、首年总价和下一年续费价。
5. 检查订单附加服务，根据本项目需求保留所需项目。
6. 确认自动续费设置：长期使用建议开启，并设置可用付款方式和到期通知邮箱。
7. 提交订单、完成支付。
8. 回到“我的域名”，确认域名归属、有效期和实名状态；按平台邮件或控制台提示完成后续验证。
9. 在自己的管理记录中保存域名、注册商、到期日和续费设置。身份材料和账户凭据保存在受控位置。

本步骤完成标准：**域名已经出现在自己的域名列表中，注册成功、实名状态正常、到期时间清楚。**详细页面操作见[腾讯云单个域名注册](https://cloud.tencent.com/document/product/242/9595)。

### 4.4 选择 Cloudflare 直接购买时的替代路线

如果已经确认使用境外实例，也可以选择 Cloudflare Registrar：在控制台查找 **Register domains**，搜索域名，核对年限和价格，填写持有人资料与付款信息后购买，并完成注册邮箱验证。通过 Cloudflare Registrar 购买的域名自动使用其 Nameservers，后文“到腾讯云替换 NS”这一步可跳过。

Cloudflare Registrar 的域名在其管理期间使用 Cloudflare Nameservers；后续要切换其他 DNS 服务商，需要相应调整注册商安排。当前项目默认继续使用腾讯云购买路线。[Cloudflare 注册流程与限制](https://developers.cloudflare.com/registrar/get-started/register-domain/)

## 5. 大陆实例：办理 ICP 备案

如果第 3 节确认实例位于中国大陆，按以下步骤准备；境外实例按对应路线继续第 6 节。

1. 登录[腾讯云 ICP 备案控制台](https://console.cloud.tencent.com/beian/manage/welcome)。
2. 按是否已有备案选择“首次备案”“新增服务”或“接入备案”等实际场景。
3. 核验主体、根域名 `example.com`、域名实名信息和可用于备案的云资源。
4. 如实名信息刚完成，按控制台提示等待同步后再提交。
5. 填写网站名称、网站用途、负责人及联系方式，按清单上传材料。
6. 依次完成腾讯云审核、身份或短信核验、管局审核，按反馈修正材料。
7. 审核通过后，在网站页脚展示备案号及要求的查询链接，并按平台指引完成备案后的相关手续。

本项目的题库练习、AI 助教、用户注册等实际用途应如实填写，主体类型和业务范围按接入商审核结果确定。备案审核时间属于外部等待，不与代码开发工时合并估算。

参考：[腾讯云备案新手指引](https://cloud.tencent.com/document/product/243/45097)、[首次备案步骤](https://cloud.tencent.com/document/product/243/97668)。

## 6. 把域名 DNS 接入 Cloudflare

### 6.1 添加根域名并选择 Free

1. 登录 Cloudflare，回到当前截图中的账号首页。
2. 点击中间的 **Add a domain**，或从左侧 **Domains** 进入域名接入页面。
3. 输入根域名 `example.com`，继续选择 **Free** 方案。
4. 检查扫描得到的 DNS 记录。已有网站或邮箱时，保留所需的 A、CNAME、MX、TXT 等记录。

### 6.2 添加项目解析记录

进入该域名的 **DNS → Records → Add record**，填写：

| 字段 | 填写值 |
| --- | --- |
| Type | `A` |
| Name | `learn` |
| IPv4 address | `<服务器公网IPv4>`，只填地址 |
| Proxy status | **DNS only**，灰色云朵 |
| TTL | Auto |

保存后，项目目标地址是 `https://learn.example.com`。如果希望直接使用根域名，可把 Name 设为 `@`，并在后续所有配置中统一使用根域名。

目前先配置这一个网站入口，前端通过同域 `/api/` 调用后端。API、MySQL 和 Redis 沿用现有内网部署方式。

### 6.3 到腾讯云修改 Nameservers

1. 复制 Cloudflare 为该域名分配的两条 Nameserver，按页面显示完整复制。
2. 返回腾讯云“我的域名”，打开该域名的“管理”，找到“修改 DNS 服务器/Nameservers”。
3. 如果旧 DNSSEC 已开启，先按注册商迁移指引移除旧 DS 或关闭旧 DNSSEC。
4. 将原 Nameservers 替换为 Cloudflare 给出的两条地址，保存。
5. 回到 Cloudflare，检查域名激活状态，等待显示 **Active**。
6. 激活后如启用 DNSSEC，在 Cloudflare 生成新的 DS 信息，再按腾讯云支持的方式提交。

这里修改的是**域名使用的 DNS 服务器**。`learn` 的 A 记录则在 Cloudflare 的 DNS Records 中维护。详细步骤见[Cloudflare Full setup](https://developers.cloudflare.com/dns/zone-setups/full-setup/setup/)。

如果电脑已有 `nslookup`，可执行只读查询，把演示域名替换为实际域名：

```bash
nslookup -type=ns example.com
nslookup learn.example.com
```

灰云阶段的验收结果：NS 指向 Cloudflare 分配的服务器，`learn.example.com` 解析到本项目公网 IP。

## 7. 项目配置：把公网 IP 入口升级为域名 HTTPS

这一节由项目开发和运维执行。先保存现有 Nginx、部署配置和可回退版本，再调整配置。

| 文件或配置 | 需要完成的工作 |
| --- | --- |
| [Nginx 模板](../../deploy/tencent/nginx.conf.template) | `server_name`、HTTP 跳转目标改用项目域名，证书路径匹配新证书 |
| [配置生成器](../../deploy/tencent/configure.py) | 分别保存实际公网 IP 与网站域名/Origin，并确保重新部署后配置一致 |
| [Compose](../../deploy/tencent/compose.yml) | `APP_CORS_ALLOWED_ORIGINS` 支持 `https://learn.example.com`，沿用后端可信代理配置 |
| [部署脚本](../../deploy/tencent/deploy.sh) | 适配域名配置、证书签发和新地址的验收入口 |
| [证书续期脚本](../../deploy/tencent/renew-certificate.sh)及计时器 | 确认新域名证书纳入自动续期，续期后重载 Nginx |

实际操作顺序：

1. 保持 DNS 灰云，在受控环境准备域名配置，确保公网 80/443 和所选 ACME 验证方式可用。
2. 为项目域名签发浏览器信任的证书，例如 Let's Encrypt 域名证书，部署到 Nginx。
3. 配置 HTTP 跳转到 `https://learn.example.com`，保留 `/api/` 转发与现有流式响应设置。
4. 同步配置应用允许的 Origin。`PUBLIC_IP` 继续保存实际 IP，新增域名配置在代码中明确支持后使用。
5. 按项目现有发布方式上线配置，验证首页、深层页面刷新、登录、文件上传/下载和 AI 流式响应。
6. 验证证书续期路径和重载，记录配置版本与证书到期日。

当前[最新复查清单](../代码审查/2026-10-29-代码复查与问题归档/未解决问题清单.md)中的 `DEP-001` 涉及重新配置时公网 IP 与 CORS 未同步，域名改造时一并修复并覆盖回归。当前脚本以 IP 为参数且会重绘配置，域名支持应进入模板和脚本，避免仅手工修改生成结果。

完成标准：浏览器通过域名正常访问，证书匹配域名，跳转稳定，认证和核心学习功能通过，自动续期可验证。

## 8. 创建 Turnstile：控制台具体操作

Turnstile 用于识别自动化滥用，适合放在“发送注册验证码”和“提交注册”等入口。Managed 模式通常自动检查，需要时让用户勾选方框。邮箱验证码验证邮箱归属，短信验证码验证手机号归属。[Turnstile 工作方式](https://developers.cloudflare.com/turnstile/get-started/)

### 8.1 创建组件

1. 在 Cloudflare 左上角 **Quick search** 搜索 `Turnstile`，或打开[Turnstile 控制台](https://dash.cloudflare.com/?to=/:account/turnstile)。
2. 点击 **Add widget**。
3. 填写以下配置。

| 配置项 | 本项目建议值 |
| --- | --- |
| Widget name | `Learning 注册防刷` |
| Hostnames | `learn.example.com`，只填域名，省略协议、端口和路径 |
| Widget mode | **Managed** |
| Pre-clearance（若出现） | 初次表单接入关闭，由后端验证 token |

4. 点击 **Create**，保存 **Site key** 和 **Secret key**。
5. Site key 用于前端；Secret key 仅保存在服务器环境变量或受控配置中，前端、Git 和公开文档中只放占位符。

正式组件按实际域名配置。开发环境使用官方测试密钥，生产环境使用正式密钥并校验实际 hostname。[创建组件](https://developers.cloudflare.com/turnstile/get-started/widget-management/dashboard/)、[Hostname 要求](https://developers.cloudflare.com/turnstile/additional-configuration/hostname-management/)、[测试方式](https://developers.cloudflare.com/turnstile/troubleshooting/testing/)

### 8.2 前后端接入计划

1. Vue 注册页面加载 Turnstile 组件，成功后取得 token，与发码或注册请求一起提交；核对实际页面的 CSP 与跨域隔离响应头，按官方要求允许必要的脚本和 iframe 来源。[CSP 接入要求](https://developers.cloudflare.com/turnstile/reference/content-security-policy/)
2. Spring Boot 使用 Secret key 调用 Siteverify，检查结果、hostname 和对应 action。
3. 后端通过验证后，再执行对应发码或注册动作；校验服务超时或失败时返回明确错误，允许用户重新验证。
4. 每次受保护操作获取新 token。Turnstile token 有效期为 5 分钟且单次使用，发送验证码和提交注册不能重复使用同一个 token。
5. 后端继续按 IP、目标邮箱/手机号和时间窗口限流；前端提供验证过期、失败和重试状态。

以下是**拟采用的配置名**，由后续代码及构建流程接线后生效：

```dotenv
# 前端构建配置，可公开的组件标识
VITE_TURNSTILE_SITE_KEY=<Site key>

# 后端受控配置
TURNSTILE_SECRET_KEY=<Secret key>
TURNSTILE_ALLOWED_HOSTNAMES=learn.example.com
```

验收至少覆盖：正常通过、缺少 token、伪造或过期 token、重复使用、hostname/action 不符和验证服务不可用。测试时确认失败请求被后端拒绝，且不会触发邮件或短信发送。[Siteverify 要求](https://developers.cloudflare.com/turnstile/get-started/server-side-validation/)

## 9. 邮箱注册、手机号注册的流程规划

### 9.1 第一批：邮箱注册与邮箱登录

建议产品流程：

```text
填写邮箱 → 通过 Turnstile → 后端限流并发送邮件验证码
  → 填写验证码、密码和昵称 → 获取新的 Turnstile token
  → 后端验证并创建账户 → 跳转登录 → 邮箱或原用户名登录
```

建议实施内容：

1. **邮件发送**：小范围联调可先使用现有 QQ SMTP。准备发信邮箱和 SMTP 授权码，通过受控方式填写服务器的 `MAIL_USERNAME`、`MAIL_AUTH_CODE`，按发布流程重建后端并验证实际收信。正式域名发信再按邮件服务商要求配置 SPF、DKIM 等记录。
2. **匿名发码入口**：现有绑定接口面向已登录用户，注册需要独立的匿名发码接口和对应安全规则；接口契约随实现确认。
3. **验证码隔离**：Redis 键区分注册、绑定、找回密码用途，并绑定目标邮箱；复用现有冷却、错误次数和原子消费能力，增加 IP 与每日总量限制。
4. **注册事务与重试**：验证码校验成功后创建用户并设置邮箱已验证。明确验证码消费与数据库提交之间失败时的重试策略，通过短期验证凭据或持久化请求标识保障重试；注册幂等的最终约束落在持久化存储。
5. **联系方式唯一性**：先检查历史重复邮箱与手机号，再增加数据库唯一性约束；新增 Flyway 迁移在实现时核对实际清单后编号，沿用项目既有迁移门禁。
6. **登录与老用户兼容**：支持已验证邮箱和原用户名登录，保留原用户 ID 与学习数据；统一邮箱格式规则，处理数字用户名与手机号等跨标识歧义，避免字符串匹配导致错误账户关联。
7. **账号恢复**：验证邮箱找回密码、验证码失效、重置后会话撤销及旧账号绑定邮箱的完整流程。

相关实现入口：[认证服务](../../src/main/java/com/example/learning/user/service/AuthService.java)、[验证码服务](../../src/main/java/com/example/learning/user/service/VerifyCodeService.java)、[SMTP 发送器](../../src/main/java/com/example/learning/user/service/sender/SmtpCodeSender.java)、[原有联系方式迁移](../../src/main/resources/db/migration/V7__user_binding.sql)。

数据库约束和并发注册应使用真实 MySQL/Redis 验证；前端验收保持桌面网页范围，覆盖 1024×768、1440×900、1920×1080、较矮窗口与浏览器缩放。验证失败时保留表单并提供清楚的重试入口。

### 9.2 第二批：手机号注册与手机号登录

邮箱闭环稳定后再接入短信，初期范围可先确定为中国大陆 `+86` 手机号：

1. 在短信服务商控制台确认账号主体是否满足要求，再申请实名资质、短信签名和验证码模板。
2. 等待服务商审核和运营商报备完成，再购买合适的短信额度并设置费用告警。
3. 在现有 `CodeSender` 抽象下增加短信发送实现，按邮箱/短信通道分发。
4. 统一手机号国家码及存储格式，协调注册、登录、绑定和历史数据迁移。
5. 复用 Turnstile 和按用途区分的验证码流程，增加单 IP、单号码、日总量和费用预算限制。
6. 验证真实收信、发送失败、重复提交、唯一性冲突和旧账号绑定，按批次开放。

腾讯云当前大陆短信签名需要公司资质或相应公司授权，个人认证账号也要按其资质要求准备材料；先确认可申请路线，再安排代码接入。[腾讯云短信使用须知](https://cloud.tencent.com/document/product/382/13444)

## 10. 是否开启 Cloudflare 橙云代理

**灰云 + Turnstile 可以作为第一版上线方案。** Turnstile 可独立于网站代理使用，域名 HTTPS 和邮箱注册可以先完成。[独立使用说明](https://developers.cloudflare.com/turnstile/get-started/)

主要用户位于中国大陆时，先比较灰云直连与橙云代理的实际体验。Cloudflare 中国大陆节点属于 Enterprise 客户单独订阅的 China Network，普通 Free 方案使用全球网络，跨境路径可能增加延迟。[China Network 说明](https://developers.cloudflare.com/china-network/)

决定开启橙云时，按以下顺序执行：

1. 确认源站已有匹配域名的有效 HTTPS 证书，在 **SSL/TLS → Overview** 选择 **Full (strict)**。[TLS 要求](https://developers.cloudflare.com/ssl/origin-configuration/ssl-modes/full-strict/)
2. 在 Nginx 仅信任 Cloudflare 来源，恢复 `CF-Connecting-IP`，再传递给 Spring Boot，验证限流和登录日志中的真实 IP；源站入口按所选拓扑限制来源，并保留受控管理、证书验证和回退通道。[真实 IP 配置](https://developers.cloudflare.com/support/troubleshooting/restoring-visitor-ips/restoring-original-visitor-ips/)
3. 在 **DNS → Records** 把网站的 A 记录切换为 **Proxied**，等待该域名边缘证书就绪。
4. 缓存范围先限定为前端带版本摘要的静态资源；`/api/*`、私人文件和 AI SSE 绕过公共缓存，首页按发布更新策略设置缓存。
5. 从用户实际网络验证首页、登录、发送验证码、文件上传/下载和 AI 持续输出，检查错误率和延迟。
6. 检查 AI 首次输出和相邻输出间隔。当前 Nginx 读取超时为 310 秒，Cloudflare 官方表当前列出的代理读取超时为 125 秒；流式请求应及时输出并维持适当心跳，耗时任务优先采用已有异步任务路径。[代理连接限制](https://developers.cloudflare.com/fundamentals/reference/connection-limits/)

如果代理切换后影响核心功能，先恢复灰云并复验源站证书和入口规则，再根据日志调整。域名注册和 Turnstile 配置可以继续保留。

## 11. 分阶段交付与完成标准

| 阶段 | 负责人 | 主要交付 | 完成标准 | 当前状态 |
| --- | --- | --- | --- | --- |
| A：准备与选购 | 用户 | 实例地域、域名、实名与预算记录 | 域名注册和实名认证正常，备案路线明确 | 待执行 |
| B：备案与 DNS | 用户，开发协助 | 所需备案结果、Cloudflare Free、A 记录、NS | 适用备案完成；Cloudflare Active；灰云解析正确 | 待执行 |
| C：域名 HTTPS | 开发/运维 | 域名配置、证书、CORS、部署与续期适配 | 域名登录、上传和 AI 正常，证书续期有记录 | 待实施 |
| D：Turnstile | 用户建组件，开发接线 | 正式 Site key、受控 Secret key、前后端验证 | 正常请求通过，异常请求在后端被拒绝，生产使用正式密钥 | 待实施 |
| E：邮箱闭环 | 开发，用户提供发信配置 | 邮箱注册/登录/找回、唯一性迁移及限流 | 实际收信、并发注册、老用户兼容和恢复流程通过 | 待实施 |
| F：代理评估 | 用户与开发/运维 | 灰云与橙云访问记录、IP/缓存/流式验收 | 按实际体验决定保留灰云或开启橙云 | 待评估 |
| G：手机号闭环 | 用户办资质，开发接入 | 短信通道、费用限制、注册/登录 | 资质通过、实际收信、唯一性和费用控制验证完成 | 待准备 |

建议先交付 A～E，再按访问情况推进 F；G 以短信资质和费用预算就绪为前置。备案、DNS 更新、邮件服务审核和短信运营商报备的等待时间按外部进度安排。

后续实施沿用[审查档案索引](../代码审查/审查档案索引.md)与[统一整改实施方案](../代码整改方案/统一整改实施方案与维护机制.md)的当前基线，分别保留代码验证、目标环境验收和发布证据。本指南作为本功能的接入规划入口。

## 12. 实际执行记录与排错

### 12.1 建议记录的项目

- [ ] 服务器实例地域已确认，实际公网 IP 已记录。
- [ ] 域名已选定，首年实付、续费参考价和到期日已记录。
- [ ] 实名认证完成，适用的备案已完成。
- [ ] Cloudflare 域名状态为 Active，项目解析正确。
- [ ] 域名 HTTPS、CORS、跳转与续期验证完成。
- [ ] Turnstile 正式组件已创建，Secret key 已进入服务器受控配置。
- [ ] 前后端验证、失败重试与限流检查完成。
- [ ] 邮件实际收发、邮箱注册/登录/找回验证完成。
- [ ] 老用户数据、并发唯一性和数据库迁移/回退验证完成。
- [ ] 灰云/橙云采用方案与验收结果已记录。
- [ ] 手机号阶段的主体资质、短信费用上限和上线范围已确定。

### 12.2 常见问题

| 现象 | 优先检查 |
| --- | --- |
| 注册商已付款，Cloudflare 仍未激活 | 是否已修改 Nameservers、两条地址是否复制正确、旧 DNSSEC 是否已处理 |
| 域名解析正确，访问仍跳回公网 IP | Nginx 跳转模板和生成配置是否已切换为域名 |
| HTTPS 提示证书名称不匹配 | Nginx 实际加载的证书是否覆盖项目域名 |
| 页面能打开，登录或 API 出错 | CORS Origin、`/api/` 转发、部署地址生成逻辑及 `DEP-001` 回归 |
| 橙云后多人被统一限流或日志 IP 相同 | Nginx 是否正确恢复真实访客 IP、可信来源与代理层数是否匹配 |
| Turnstile 显示成功，后端仍拒绝 | token 是否过期/已使用、hostname/action 是否匹配、前后端密钥是否属于同一组件 |
| 邮件发不出 | 发信凭据、SMTP 授权码、服务商配额和后端明确错误；验证码内容通过收件邮箱查看 |
| AI 长时间等待后出现 524 | 首次输出/输出间隔、代理读取超时、心跳和异步任务路径 |

域名、备案号、Site key 和脱敏验收结果可以记录在项目文档；Secret key、SMTP 授权码、身份证件和完整运行凭据保存在对应平台或服务器受控位置。
