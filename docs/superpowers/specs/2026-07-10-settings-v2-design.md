# 个人设置 V2 重设计（入口下拉 · 全页设置 · 去卡片化 · 内容扩充）

日期：2026-07-10
状态：已与用户逐段确认

## 背景与目标

在 2026-07-09 完成的个人设置页基础上做二次重构：

1. 设置入口收敛到顶栏头像下拉菜单（个人设置 + 退出登录）。
2. 点击「个人设置」后整页切换为设置视图：顶栏保留，左侧学习菜单替换为设置分区菜单，左上角有返回按钮。
3. 设置页去卡片化：整体一致背景色 + 1px 横线切分内容块。
4. 三个分区各自扩充内容（见下）。
5. 手机号绑定前后端代码保留，但前端隐藏不渲染。
6. 邮箱验证码改为真实发送：用项目方 QQ 邮箱作为发件人，SMTP 发码到用户填写的邮箱。
7. 「账号绑定」与「安全 · 密码」合并为「安全与账号」分区。

## 一、信息架构与路由

### 入口改造（StudyLayout 与 PublicLayout 一致）

- 顶栏头像 chip 改为可点击按钮，点击弹出**自研轻量下拉面板**（不用 el-dropdown）：
  - 面板顶部：昵称 + `@username`；
  - 菜单项：「个人设置」（跳 `/settings/profile`）、「退出登录」；
  - 交互：点击外部关闭、Esc 关闭、`aria-expanded`/`aria-haspopup` 可访问性属性。
- 移除两布局顶栏的独立退出按钮。
- `StudyLayout` 左侧菜单移除「个人设置」项。

### 路由与布局

- 顶栏抽为共享组件 `frontend/src/components/StudyTopbar.vue`，`StudyLayout` 与新建 `SettingsLayout` 共用（品牌、学科中心链接、主题切换、头像下拉）。
- 新建 `frontend/src/layouts/SettingsLayout.vue`：
  - 顶栏不变；
  - 内容区左侧为设置分区菜单，菜单上方「← 返回」按钮：有浏览历史则 `router.back()`，否则回 `/study/dashboard`；
  - 侧栏顶部保留身份块（头像 + 昵称 + 角色徽章），去卡片边框。
- 子路由（均需登录）：
  - `/settings/profile` 基本资料
  - `/settings/security` 安全与账号
  - `/settings/preference` 偏好设置
- 兼容重定向：`/study/profile` → `/settings/profile`；`?tab=binding`、`?tab=security` → `/settings/security`；`?tab=preference` → `/settings/preference`。
- 原 `ProfileView.vue` 的 `?tab=` 分发壳废弃删除，各 Section 升级为路由页面组件。
- `PublicLayout` 页脚「个人设置」链接改指 `/settings/profile`。

## 二、视觉风格（去卡片化）

- 设置页整体单一背景色（与内容区底色一致），**无边框卡片、无阴影面板、无圆角容器**。
- 内容按块组织：块 = 标题 + 说明 + 控件；块与块之间用 1px 横线（`--border-200`）分隔，风格对齐 GitHub Settings。
- 侧栏菜单与内容区之间以 1px 竖线（`--border-200`）分隔。
- 日/夜两套主题均沿用现有 token，不写死色值。
- 响应式 <768px：侧栏折叠为顶部横向 tab；返回按钮仍在左上角。

## 三、分区内容

### 基本资料 `/settings/profile`

| 块 | 内容 |
|---|---|
| 身份 | 头像（可更换，沿用现有上传逻辑）、昵称、**个性签名 bio**（新字段，≤200 字，多行输入），统一「保存」提交 |
| 账号信息（只读） | 用户名、用户 ID、角色、注册时间 |
| 学习数据概览（只读） | 累计答题 / 总正确率 / 连续打卡 / 加入天数，复用 `GET /study/stats`，无后端改动 |

### 安全与账号 `/settings/security`（绑定 + 密码合并）

| 块 | 内容 |
|---|---|
| 邮箱绑定 | 沿用 发码 → 填码 → 确认 状态机；验证码改真实发送。**手机绑定前后端代码保留，前端以常量 `SHOW_PHONE_BINDING = false` 隐藏渲染** |
| 修改密码 | 现有表单去卡片化；改密写库后旧密码立即失效（现有行为，验证阶段以"旧密码登录必须报错"确认） |
| 最近登录记录 | 最近 5 次登录：时间 / IP / 设备概要（前端将 UA 解析为「Chrome · Windows」式摘要） |
| 危险区（页底红色标题） | 注销账号：输入当前密码 + 二次确认弹窗 → 软删除 → 清 token 回首页 |

### 偏好设置 `/settings/preference`

| 块 | 内容 | 存储 |
|---|---|---|
| 外观 | 主题（跟随系统/日间/夜间）+ 字号四档（现状保留） | localStorage（现有 preference store） |
| 练习偏好 | 默认抽题数量（10/20/30 段控）+「答对自动进入下一题」开关；练习发起与答题流程读取 | localStorage（preference store 扩展） |
| 每日目标 | 每日目标题量（10/20/30/50）；学习总览「今日已答」按目标显示进度 | localStorage |
| 数据导出 | 「导出学习记录 CSV」「导出错题本 CSV」：前端分页拉全量现有接口，拼 CSV（UTF-8 BOM）触发下载 | 无后端改动 |

## 四、后端设计

### 邮箱验证码真实发送（QQ SMTP）

- 依赖 `spring-boot-starter-mail`；`smtp.qq.com:465` SSL。
- 凭据走环境变量：`MAIL_USERNAME`（发件 QQ 邮箱）、`MAIL_AUTH_CODE`（授权码），不入 git；README 补充开启 SMTP 与获取授权码步骤。
- 抽 `CodeSender` 接口：
  - `SmtpCodeSender`：`spring.mail.username` 已配置时生效，发送简洁 HTML 邮件（验证码 + 10 分钟有效提示）；发送失败抛业务异常（50000，"发送失败，请稍后再试"），并删除本次占用的冷却键，允许用户立即重试。
  - `LogCodeSender`：未配置邮箱时降级为日志打印（保持当前 mock 行为），保证零配置可跑通。
- `VerifyCodeService` 冷却（60s）/ 限次（5 次）/ 一次性校验逻辑不变，仅将发送动作委托给 `CodeSender`。

### 登录日志

- V8 新表 `login_log(id BIGINT PK AUTO, user_id BIGINT, ip VARCHAR(45), user_agent VARCHAR(255), created_at DATETIME)`，`user_id + created_at` 索引。
- `AuthService.login` 成功后记录：IP 取 `X-Forwarded-For` 首段，缺省 remote addr；UA 截断存原文。
- 新接口 `GET /api/users/me/login-logs` 返回最近 5 条。

### 注销账号

- V8 给 `user` 表加 `deleted TINYINT DEFAULT 0`，实体 `@TableLogic`，既有查询自动过滤已注销用户（已注销用户无法登录）。
- 新接口 `DELETE /api/users/me`，body：`{ "password": "..." }`：
  - 密码错误 → 40000；
  - 成功 → `deleted=1`，同时将 `username`（及 `email`，若非空）改写为 `原值#deleted{id}` 释放唯一键占用；
  - 前端收到成功后清 token、跳首页。

### 个性签名

- V8 给 `user` 表加 `bio VARCHAR(200)`；`UpdateProfileRequest`、`UserVO` 增加 bio（≤200 字校验）。

### 迁移文件

`V8__settings_v2.sql`：`user.bio`、`user.deleted` 两列 + `login_log` 表。手机绑定相关后端接口原样保留。

## 五、测试与验证

后端（TDD）：
- `CodeSender` 实现选择（配置了 mail → SMTP；未配置 → 日志降级）；
- 登录成功写 login_log；`/me/login-logs` 只返回本人最近 5 条；
- 注销账号：密码错 40000；成功软删 + 用户名/邮箱释放；已注销用户登录失败；
- bio 更新与长度校验；
- 既有验证码/绑定/密码测试保持通过。

前端（手动 + Playwright）：
- 头像下拉在两布局可用（打开/关闭/Esc/外部点击）；
- 返回按钮行为、旧路由重定向；
- 去卡片风格在日/夜主题下均正常；
- 练习偏好在练习发起与答题流程生效；每日目标进度显示；
- CSV 导出内容正确（含中文不乱码）；
- 改密后旧密码登录报错、新密码可登录。

邮件端到端：配置 QQ 授权码后真实发送一封验证码邮件确认。

## 实施顺序

1. 后端：V8 迁移 → CodeSender（SMTP + 降级）→ 登录日志 → 注销账号 → bio。
2. 前端基础：StudyTopbar 抽取 + 头像下拉 → SettingsLayout + 路由/重定向。
3. 分区页面：基本资料 → 安全与账号（含隐藏手机绑定）→ 偏好设置（练习偏好/每日目标/导出）。
4. 关联改动：Dashboard 每日目标进度、练习流程读取偏好、页脚链接。
5. QA：全量测试 + 双主题走查 + 邮件端到端。
