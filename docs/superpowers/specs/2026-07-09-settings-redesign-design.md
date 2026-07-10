# 个人设置页重设计 — 设计文档

- 日期：2026-07-09
- 状态：已与用户逐屏确认（布局 → 分区/绑定流程 → 偏好/暗色配色），本文为定稿
- 视觉决策依据：`.superpowers/brainstorm/904-1783565129/content/` 下的三张确认稿（layout.html / binding-flow.html / preferences-theme.html）

## 1. 目标与范围

重做 `/study/profile` 个人设置页，解决"布局乱"的问题，并新增：

1. **左侧分区导航布局**（用户选定方案 A）：侧栏顶部放账号身份，下挂 4 个分区菜单，右侧面板只显示当前分区
2. **账号绑定**：邮箱、手机号，验证码绑定/更换/解绑（演示环境 mock 验证码，后端日志输出）
3. **偏好设置**：主题外观（跟随系统/日间/夜间，整站暗色主题）+ 字体大小（4 档），存 localStorage
4. **顶部导航栏日/夜快捷切换**（StudyLayout 与 PublicLayout 各一个）

不做（YAGNI）：真实邮件/短信服务、偏好后端同步、第三方账号绑定、两步验证。

## 2. 信息架构（用户已确认）

侧栏顶部：头像（可换）· 昵称 · @用户名 · 角色徽章 · 加入时间；退出登录沉底。

| 分区 | 内容 |
|---|---|
| 基本资料 | 昵称、头像 |
| 账号绑定 | 邮箱、手机号（验证码绑定/更换/解绑），已验证/未验证徽章 |
| 安全 · 密码 | 当前密码 → 新密码 → 确认 |
| 偏好设置 | 主题外观三档段控、字体大小四档段控 + 即时预览 |

关键契约变化：**邮箱从"基本资料"表单移除**，此后邮箱只能走验证码流程变更（`UpdateProfileRequest` 删除 `email` 字段，前端 `UpdateProfileDTO` 同步）。

## 3. 后端设计

### 3.1 数据库（V7 迁移）

`V7__user_binding.sql`：

```sql
ALTER TABLE `user`
  ADD COLUMN `phone` varchar(20) DEFAULT NULL,
  ADD COLUMN `email_verified` tinyint(1) NOT NULL DEFAULT 0,
  ADD COLUMN `phone_verified` tinyint(1) NOT NULL DEFAULT 0;
```

- 存量邮箱（老表单填的）→ `email_verified=0`，界面显示"未验证"徽章并引导重新验证
- **不加 DB 唯一索引**（存量可能有重复邮箱，加唯一键会导致迁移失败）；唯一性放在绑定时服务层校验，冲突返回 40900

### 3.2 端点（挂在现有 UserController，`/api/users/me` 族）

| 方法 | 路径 | 请求体 | 说明 |
|---|---|---|---|
| POST | `/api/users/me/verify-code` | `{channel: "EMAIL"\|"PHONE", target}` | 发验证码（mock：后端日志打印）；60s 冷却 |
| POST | `/api/users/me/binding` | `{channel, target, code}` | 校验并绑定/更换（覆盖旧值，置 verified=1），返回更新后 `UserVO` |
| DELETE | `/api/users/me/binding/{channel}` | — | 解绑（清空字段与 verified 标记），返回更新后 `UserVO` |

`UserVO` 增加 `phone`、`emailVerified`、`phoneVerified`（邮箱/手机号在 VO 中脱敏返回：`stu***@example.com`、`138****0000`，前端不再自行脱敏）。

### 3.3 验证码服务（新 `user/service/VerifyCodeService`）

复用项目已有 Redis（键风格对齐 `learning:cache:` 前缀约定）：

| 键 | 值/TTL | 用途 |
|---|---|---|
| `learning:verify:code:{channel}:{target}` | 6 位数字码 / 10min | 待校验验证码 |
| `learning:verify:cooldown:{channel}:{target}` | 1 / 60s | 发送冷却 |
| `learning:verify:tries:{channel}:{target}` | 计数 / 10min | 错误尝试；≥5 次作废该码 |

Mock 发送：`log.info("[MOCK-VERIFY] channel={} target={} code={}", ...)`——不接真实邮件/短信。校验通过后立即删除 code 与 tries 键（一次性）。

参数校验：EMAIL 走 `@Email`；PHONE 用大陆手机号正则 `^1[3-9]\d{9}$`。

### 3.4 错误码（沿用 `HTTP*100+序号` 约定，加入 ErrorCode）

| code | HTTP | 语义 |
|---|---|---|
| 40003 | 400 | 验证码错误或已失效（40001/40002 已被 INVALID_OPERATION/DATA_NOT_READY 占用） |
| 42900 | 429 | 发送过于频繁，请稍后再试 |
| 40900（复用） | 409 | 该邮箱/手机号已被其他账号绑定 |

## 4. 前端设计

### 4.1 偏好状态：`stores/preference.ts`（新 Pinia store）

- `theme: 'system' | 'light' | 'dark'`，localStorage 键 `ea_theme`
- `fontScale: 's' | 'm' | 'l' | 'xl'`，localStorage 键 `ea_font_scale`
- 生效逻辑：`effectiveDark = theme==='dark' || (theme==='system' && matchMedia('(prefers-color-scheme: dark)').matches)`；`theme==='system'` 时挂 matchMedia 监听
- 应用方式：`document.documentElement.classList.toggle('dark', effectiveDark)`；字号设 `document.documentElement.style.setProperty('--ea-zoom', …)`
- **防闪白（FOUC）**：`index.html` 内联一段前置脚本，在 Vue 挂载前读 localStorage 直接设 `html.dark` 与 `--ea-zoom`

### 4.2 暗色主题（整站，token 全套覆写）

用户已确认配色：深墨绿底 + 提亮青强调（非纯黑冷灰），金铜点缀保留。

`tokens.css` 新增 `html.dark { … }` 块，覆写全部色彩 token：

| Token | 日间 | 夜间 |
|---|---|---|
| `--bg-page` | #F6F8F7 | **#0B1917** |
| `--bg-surface` | #FFFFFF | **#122522** |
| `--border-200` | #E2E9E7 | **#26433D** |
| `--text-900 / 700 / 500` | #15211F / #3D514D / #6B807C | **#ECF4F1 / #C2D2CE / #89A19B** |
| `--primary-600`（强调） | #19685F | **#3BAE9C** |
| `--primary-100 / 50`（淡底） | #DCEBE8 / #EEF5F3 | **#183A34 / #12312C** |
| `--accent-500`（金铜） | #C99845 | 微提亮 **#D9AC5C** |
| 阴影/骨架屏/滚动条/::selection | 现值 | 相应加深适配 |

配套工作：

1. **Element Plus 暗色**：`main.ts` 引入 `element-plus/theme-chalk/dark/css-vars.css`（同样由 `html.dark` 激活，机制天然对齐）；新增 `styles/element.css`，把 `--el-color-primary` 系列对齐品牌青（日/夜两套），并在 `html.dark` 下校准 `--el-bg-color`、`--el-border-color` 等到品牌 token
2. **写死色值清理**：全局扫 `.vue` 中的硬编码 hex（如 ProfileView 的 `#FBF0EF`、骨架屏 `#ECF1F0`、资源卡渐变），改用 token 或补 `html.dark` 局部覆写
3. **暗色回归清单**（逐页人工过一遍）：登录/注册、学习中心首页、学科详情（题目/资源/AI 助教）、练习/考试页、错题本、导入向导、个人设置

### 4.3 字体大小：整体缩放方案

四档映射 `--ea-zoom`：小 0.9 / 标准 1.0 / 大 1.1 / 特大 1.2，应用于 `html { zoom: var(--ea-zoom, 1) }`。

选型理由（明确记录）：全站样式以 px 写死，改根字号+rem 需重构数百处字号声明、回归风险大；`zoom` 已于 2024 标准化（Chrome/Edge/Firefox 126+/Safari 均支持），一行生效、整站一致，图标与间距随文字同步缩放（微信"字体大小"同款行为）。设置页文案如实描述为影响整体显示大小；预览块即时反映当前档位。实现时需验证 Element Plus 弹层定位在 zoom 下的表现（现代 Chromium 已按标准计算，预期无碍）。

### 4.4 页面结构（ProfileView 重写）

```
views/study/ProfileView.vue          容器：侧栏 + 面板，管理当前分区（?tab= 同步到 URL，可深链）
views/study/profile/BasicProfileSection.vue    昵称、头像（迁移现有逻辑）
views/study/profile/BindingSection.vue         邮箱/手机绑定（状态机见 4.5）
views/study/profile/SecuritySection.vue        修改密码（迁移现有逻辑）
views/study/profile/PreferenceSection.vue      主题/字号段控 + 预览
```

- 路由不变（`/study/profile`），分区用组件内状态 + `?tab=` query 同步
- 响应式：<768px 侧栏折叠为顶部横向段控，面板全宽
- 顶栏快捷切换：`StudyLayout.vue` 的 `.topbar-user` 与 `PublicLayout.vue` 的 `.header-actions` 各加一个日/夜图标按钮（点按 = 显式设 light/dark，覆盖"跟随系统"）

### 4.5 绑定交互状态机（每通道独立，用户已确认流程）

```
未绑定 → [输入目标+发送验证码] → 待验证(60s 倒计时可重发) → [填码+确认] → 已绑定 ✓
已绑定 → [更换] → 进入"未绑定→…"同流程（新目标验证通过后覆盖）
已绑定 → [解绑] → 二次确认弹层 → 未绑定
存量未验证邮箱 → 显示"未验证"徽章 + [去验证]（同绑定流程，目标预填）
```

- 演示提示：发送成功后界面提示"演示环境请在后端日志查看验证码"
- 错误呈现：40003 在验证码输入框下方红字；60s 倒计时由前端在发送成功后本地维护，若仍收到 42900（如刷新后重试）则置灰按钮并提示"发送过于频繁，请稍后再试"

### 4.6 API 层（`api/user.ts` 增补）

```ts
sendVerifyCode(data: { channel: 'EMAIL'|'PHONE'; target: string }): Promise<null>
bindAccount(data: { channel: 'EMAIL'|'PHONE'; target: string; code: string }): Promise<UserVO>
unbindAccount(channel: 'EMAIL'|'PHONE'): Promise<UserVO>
```

`types/api.d.ts`：`UserVO` 增 `phone/emailVerified/phoneVerified`；`UpdateProfileDTO` 删 `email`。

## 5. 测试

- **后端（重点）**：VerifyCodeService + 绑定端点集成测试——发送写入 Redis 与冷却生效、验证成功绑定、错码/过期码返回 40001、5 次错码作废、他人已绑同目标返回 40900、解绑清空、`UpdateProfileRequest` 不再接受 email
- **前端**：`npm run build` + type-check 过；绑定状态机与偏好 store 的关键逻辑走查
- **人工 QA**：4.2 的暗色回归清单逐页检查；字号四档下设置页与考试页布局不破

## 6. 实施顺序（供 writing-plans 拆解）

1. 后端：V7 迁移 → ErrorCode → VerifyCodeService → 绑定端点 + UserVO/DTO 调整 → 测试
2. 前端基座：preference store → index.html 防闪白 → tokens.css 暗色块 → EP dark css + element.css → 顶栏快捷切换
3. 设置页：ProfileView 重写 + 四个分区组件 → 绑定流程接后端
4. 收尾：写死色值清理 → 暗色/字号回归 QA
