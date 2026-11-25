# 前端 UI 质感与去 AI 模板化设计经验沉淀

> 定位：本项目长期积累的 UI 设计实战手册，承接 **EliteAcademy** 的视觉 Token、首页与登录/注册页踩坑复盘及「实战演进记录」，与 [AGENTS.md](../../AGENTS.md) 及 [UI 设计规范](../UI设计规范.md) 配合使用。
> 跨项目通用的去 AI 味方法论已同步沉淀至用户全局技能 [ui-craft-taste](/home/liuhan/.gemini/config/skills/ui-craft-taste/SKILL.md)（做任何项目的前端 UI 时均会随 `ui-workflow-router` 按需激活）。

---

## 核心原则总览：如何做出无 AI 味的高级质感界面

### 1. 先做减法，拿掉一切自证空洞的“AI 模板装饰”与死控件

* **反面踩坑**：
  * 毫无信息增量的全大写英文装饰眉标（如 `LEARN // GROW // ACHIEVE`）；
  * 充当版面填充物的巨型序号与虚构统计徽章、`icon-tile-stack`（带背景色块的小图标盒 + 居中短标题 + 三行凑数副标题）；
  * 在界面正文中夹带设计自白句（例如注册页里曾出现“一栏垂直填写……”这类偏设计说明的注释文案）；
  * 场景里无人会使用的装饰性开关（例如登录/注册页顶栏原本保留的手动日夜间切换按钮）。
* **正向做法与判别测试**：
  * 严格执行 [AGENTS.md](../../AGENTS.md) 原则：**假设把界面里所有宣传标语、注释说明和次要控件全部删掉**，如果用户依然能看懂模块主次与下一步操作，才算布局成立；一旦删掉就无法理解，必须重构排版层级，而不是靠加文字打补丁。
  * 在认证壳层 [`AuthShell.vue`](../../frontend/src/components/AuthShell.vue) 中移除手动日夜间按钮、仅留 `返回首页`，同时底层 CSS 继续尊重全局 `html.dark` 主题设定，做到界面精简但全站链路一致。

### 2. 先分清页面角色：首页要“产品自证”，认证页要“零干扰通行”

* **反面踩坑**：
  * **首页误区**：强套“左侧巨大标语 + 右侧水彩风景装饰画”的常规营销页结构，既挤压排版又导致大字与插画重叠，与实际桌面学习工具气质割裂；
  * **跨页错配误区**：改版登录/注册时直接照搬首页思路，把实景工作区截图塞进左侧栏——实际上用户来登录/注册是为了“迅速进门”，大块功能截图反而分散注意力、压缩有效空间。
* **正向做法**：
  * **首页（[LandingView.vue](../../frontend/src/views/LandingView.vue)）**：用一句话居中克制交代价值与主次 CTA，把页面最醒目的舞台交给**真实可用的工作区**——采用 **「正中完整主窗 + 左右各探出一截邻窗」的横向景深轮播**（`SLIDES` 五大核心工作流，支持点击探出窗口切换与 `2000ms` 自动滑动）。
  * **登录 / 注册页（[AuthShell.vue](../../frontend/src/components/AuthShell.vue) · [AuthAside.vue](../../frontend/src/components/AuthAside.vue)）**：保留右侧专注表单通道，左栏退回沉静清晰的价值锚点与品牌氛围，不抢夺输入焦点。

### 3. 画布连续统一，避免多层半透明混叠与彩色霓虹重影

* **反面踩坑**：
  * 首页把不同功能区包在不同底色横幅带里，造成视觉断层；
  * 旧版认证页左栏将图书馆底图、校园线稿与白雾渐变多层半透明叠加压在文字后面，导致字图打架、发灰发飘；
  * 卡片周围采用高饱和大范围霓虹发光投影，显得廉价浮躁。
* **正向做法**：
  * **首页统一画布 + 中性投影**：日间纯白 `#FFFFFF`、夜间品牌深墨绿 `#0B1917` 一体贯通；`CORE_CARDS` 使用独立圆角白卡 + `1px` 细描边 + 多层低透明中性灰黑底部阴影营造实体层高。
  * **认证左栏清透打底**：改用简洁平滑的「浅雅流光左幕」径向浅薄翠纸感底色（`#F8FAF9 -> #EDF3F1 -> #E4ECE9`，`html.dark` 下切入深墨翠），文字与胶囊清晰锐利悬浮于统一层次上。

### 4. 认证与多字段表单：保持密度均衡，并将安全校验后置到弹窗

* **反面踩坑**：
  * 登录页只有 `2` 个 `52px` 全宽输入框非常宽松，而旧版注册页把 6–7 个字段（混用双列窄框与单列宽框）、拟物斜切折角书签 `.registration-bookmark` 和静态大拼图块全铺在一页，造成“两张皮”的强烈密度落差与视觉左右晃动。
* **正向做法（方案 B 单列一线流，[RegisterView.vue](../../frontend/src/views/auth/RegisterView.vue)）**：
  * **锁定分栏对齐**：登录与注册共用同一全屏 `50 / 50` 骨架、统一 `520px` 表单宽度上限与顶距起线（[`auth-surface.css`](../../frontend/src/styles/auth-surface.css)），切换路由零跳动。
  * **单列等宽 + 轻量切签**：全程使用对齐一致的单列 `48px` 带引导图标输入框；用极简细下划线 [`.line-tabs`](../../frontend/src/styles/auth-surface.css#L69-L74) 替代拟物书签；将 `昵称（选填）` 折叠为标签行右侧轻量化 `+ 添加昵称（选填）` 开关，未输入密码前保持健壮性指示条克制不抢镜。
  * **安全验证后置弹窗**：手机号注册在静止态**完全不放内联滑块**；点击提交后 [`handleSubmit`](../../frontend/src/views/auth/RegisterView.vue#L296-L319) 先校验必填与密码规则，全部通过后再打开居中弹窗 [`.captcha-modal-backdrop`](../../frontend/src/styles/auth-surface.css#L77-L85) 挂载 [`SliderCaptcha.vue`](../../frontend/src/components/auth/SliderCaptcha.vue)，配套背景 `:inert` 隔离、焦点循环 [`trapModalFocus`](../../frontend/src/views/auth/RegisterView.vue#L227-L241)、`Esc` 关闭以及 `120s` 校验凭证过期/网络失败重试保护（[`performRegisterSubmit`](../../frontend/src/views/auth/RegisterView.vue#L243-L294)）。

### 5. 现代雕塑感展示排版 + 克制流光边界（非传统书法、非 emoji）

* **反面踩坑**：
  * 曾试探 `ZCOOL XiaoWei` / `Ma Shan Zheng` 等传统行楷字体搭配现代工具表单，产生强烈的时代违和感；
  * 把核心亮点文字写进普通方框或用 Emoji 充当图标，显得像未打磨的草稿。
* **正向做法（现代 SaaS 展示语言）**：
  * **「全重雕塑撞色」现代艺术字**：基于 [`tokens.css`](../../frontend/src/styles/tokens.css#L34-L36) 中的 `--font-body`（Linux 环境须确保 `"Noto Sans CJK SC"` 排在 `"Noto Sans SC"` 之前，否则 `900` 字重会被系统退化替换），配合 **`font-weight: 900` + 紧致负字距 `-0.035em ~ -0.04em` + 翡翠主色与暖金短下划线衬色**。左右两半（[`AuthAside.vue`](../../frontend/src/components/AuthAside.vue#L284-L319) `.display-art` 与 [`LoginView.vue`](../../frontend/src/views/auth/LoginView.vue) / `RegisterView.vue` `.auth-title`）共用这套字体雕塑语言，呼应自然。
  * **独立椭圆流光胶囊 + 对角光环**：三大核心特性分别收进 `border-radius: 999px` 独立胶囊 [`.pill-beam`](../../frontend/src/components/AuthAside.vue#L337-L382)，搭配定制 Lucide 线性 SVG 图标（零 Emoji）与 `1.5px` 错相旋转微流光边（`--beam-delay` 错开 `0s / -2.2s / -4.5s`）；左栏右上与左下对角配置柔光球与镂空锥形流光圆环（`.orb-tr` / `.orb-bl`），既丰富角落质感又保持文字区高对比净朗。

### 6. 物理动效必须服务浏览秩序，且随时可打断、可降级

* **正向规范**：
  * **仅驱动合成层属性**：滚动渐出（[`observeReveals`](../../frontend/src/views/LandingView.vue#L293-L315) 按离屏方向区分上出/下隐）、卡片轻抬 `4px` 与流光旋转，一律只操作 `opacity` 与 `transform`，绝不引发布局重排或尺寸变化。
  * **首页轮播 5 态自动暂停**：定时周期与底部进度条严格共享单常量 [`AUTO_ADVANCE_MS = 2000`](../../frontend/src/views/LandingView.vue#L18)，并在 ① 鼠标悬停 ② 键盘 `:focus-visible` ③ 轮播滚出视口 ④ 标签页切后台（`document.hidden`）⑤ 系统 `prefers-reduced-motion: reduce` 时强制暂停；同时注意点击侧方探出窗后不残留锁定态（仅检测 `:focus-visible`），环回跨屏时在 [`setActiveSlide`](../../frontend/src/views/LandingView.vue#L202-L233) 单帧关闭过渡避免隐藏窗飞越屏幕。
  * **认证装饰动效统一开关**：[`AuthAside.vue`](../../frontend/src/components/AuthAside.vue#L7-L8) 接入 [`useAmbientMotion.ts`](../../frontend/src/composables/useAmbientMotion.ts)，统管视口交叉、页面隐藏与减弱动效偏好下的启停。

### 7. 日夜双主题全链路对齐 + 真实渲染“计算样式”校验

* **反面踩坑与事故教训**：
  * **白图刺眼**：深色模式下页面暗了但截图仍是一块白底；
  * **异步透明**：`/api/subjects` 拉取晚于首轮观测绑定，导致后渲染卡片卡在 `opacity: 0`；
  * **最痛工程盲区（`RegisterView` 漏样式事故）**：重写 [`RegisterView.vue`](../../frontend/src/views/auth/RegisterView.vue) 时末尾遗漏 `<style scoped src="@/styles/auth-surface.css"></style>`，但因为本地单测与 Playwright 仅校验“DOM 元素是否存在、接口是否返回 200、无 JS 报错”，导致全线绿灯却把裸奔的浏览器原生输入框/按钮发到了公网线上！
* **正向硬规范**：
  * **主题配对与异步重绑**：首页展示图同步截取并切换 `*-light.jpg` / `*-dark.jpg`；异步数据更新后在 `nextTick` 重调 [`observeReveals`](../../frontend/src/views/LandingView.vue#L293-L315)；加载、报错重试、空态显式反馈不静默降级。
  * **Playwright 双层校验铁律**：每次改动在 `1024×768`、矮屏窗口（如 `1280×680`）、`1440×900`、`1920×1080` 及缩放下检查，不仅断言 `scrollWidth === innerWidth` 与零控制台报错，**必须强制读取关键节点的 `getComputedStyle` 与 `getBoundingClientRect()`**（容器实际宽度、标题字重 `900`、输入框高度、主按钮计算背景色、弹窗居中与宽高、左栏模块互不重叠）——只有样式真实算对，才算验收通过。

### 8. 先以结构差异化的交互草稿收敛审美，再最小侵入合入生产并定点部署

* **工作流经验**：
  * 布局与气质尚未拍板时，绝不在 Vue 业务工程里边改边猜；先在独立交互式 HTML 草稿里做出 **结构级差异的 2–3 套比选稿**（如首页方案 A/B/C、注册页方案 A/B/C、左栏深/浅背景及字体对比），确保每套草稿真正拉开了骨架差异而不是换色微调；
  * 一旦用户定稿，只修改目标前端视图并更新对应单测（如 [滑块注册.spec.ts](../../frontend/src/tests/滑块注册.spec.ts)），云端发布采用 `deploy/tencent/compose.yml` 的 `--no-deps frontend` 仅替换前端容器路径，保留线上 `.env`、`PUBLIC_IP` 与 MySQL/Redis/ClamAV/Backend 零中断运行，并将上线版本标签与公网验收证据追记至下方演进表。

---

## 首页 vs 登录/注册页：分场景设计速查对照

| 维度 | 优秀「首页」做法（[LandingView.vue](../../frontend/src/views/LandingView.vue)） | 优秀「登录 / 注册页」做法（[`AuthShell`](../../frontend/src/components/AuthShell.vue) + [`AuthAside`](../../frontend/src/components/AuthAside.vue) + [`RegisterView`](../../frontend/src/views/auth/RegisterView.vue)） |
| :--- | :--- | :--- |
| **核心任务** | 5 秒建立价值认知与产品可信度，引导浏览或注册 | 零心理负担、高聚焦完成身份验证并进入系统 |
| **主视觉主角** | 居中克制一句话标题 + 真实工作区多幕探出轮播 | 右栏干净单列表单 + 左栏「浅雅流光」品牌锚点（不放工作区截图） |
| **画布与层次** | 全页连续 `#FFFFFF / #0B1917` + 中性底层阴影独立卡 | 锁定 `50/50` 稳定分栏 + 左浅薄翠渐层 / 右纯白表单面 |
| **排版艺术感** | 优雅衬线大标题与清晰留白梯度 | `Noto Sans CJK SC 900` 雕塑重黑体 + 负字距 + 翡翠/暖金微衬线，左右标题基因统一 |
| **动效与交互** | 2 秒轮播 + 双向滚动渐出，5 态暂停、仅动 `transform/opacity` | 角隅缓呼吸光环 + 3 枚错相 `1.5px` 椭圆细流光胶囊，接入 `useAmbientMotion` |
| **复杂/次要控件处理** | 核心闭环收束成 4 卡，动态学科异步加载带显式重试 | 去掉手动日夜间按钮；选填昵称折叠、高占空滑块验证移出表单改在点击提交时居中弹窗 |

---

## 交付前八项快速自检清单

1. **减法测试**：删光装饰眉标、设计注释句、多余编号与无意义开关（如认证页手动主题切换）后，信息层级与主行动按钮是否依然一眼明晰？
2. **页面角色对齐**：首页是否端出真实产品界面而非水彩插画套版？认证页是否拿掉了抢焦点的产品截图？
3. **画布与投影**：页面是否为连续统一画布、无多层半透明噪图叠压文字？卡片阴影是否为克制的中性灰黑投射？
4. **表单降密与后置验证**：注册页是否保持单列等宽、细下划线切签、选填字段折叠？滑块等高占空人机验证是否收口到提交后居中弹窗（含 `:inert`、焦点循环与重试边界）？
5. **现代排印与克制流光**：是否在工具产品中使用重黑紧致字排（且 Linux 上 `Noto Sans CJK SC` 顺序正确）替代突兀书法体，并用定制 SVG 替换 Emoji、将流光收敛在 `1.5px` 细边和角落？
6. **动效与控制权**：所有动画是否仅用 `transform` / `opacity`？悬停、`:focus-visible`、滚出视口、`document.hidden` 与 `prefers-reduced-motion: reduce` 下能否停下且不锁死？
7. **双主题与全桌面视口**：夜间配图与暗色底面是否同步匹配？在 `1024×768`、矮窗（如 `1280×680`）、`1440×900`、`1920×1080` 及缩放下是否均无横向溢出与截断？
8. **计算样式硬校验**：Playwright 验收是否不仅测了 DOM 与 `200`，还断言了关键元素的 `getComputedStyle`（字重、高宽、主色、弹窗尺寸），避免遗漏 scoped CSS 之类的裸奔退化？

---

## 实战演进记录

| 日期 | 涉及页面 / 模块 | 问题诊断与改版要点 | 线上与验证状态 |
| --- | --- | --- | --- |
| 2026-11-16 | 首页 [LandingView.vue](../../frontend/src/views/LandingView.vue) | 去掉旧版偏置大字、`LEARN // GROW // ACHIEVE` 眉标、`01/02/03` 编号及水彩插画；改用统一 `#FFFFFF / #0B1917` 画布、5 幕真实工作区日/夜截图探出轮播（2 秒自动切换，悬停/聚焦/离屏/降噪暂停）、4 张中性柔阴影独立浮动卡片与双向滚动渐出效果；期间排查并修复了隐藏滑块瞬移穿越、`tabindex` 点击锁死自动播放及异步学科卡片 `reveal` 遗漏 | 已构建通过（19 套件 / 142 测）并仅替换前端容器部署至公网 `https://150.158.179.219/`（标签 `homecarousel202611162b443d954ef1`），Chrome 实测各桌面尺寸及 2 秒轮播/暗色联动无报错 |
| 2026-11-17 | 登录与注册页 [AuthShell.vue](../../frontend/src/components/AuthShell.vue) · [AuthAside.vue](../../frontend/src/components/AuthAside.vue) · [LoginView.vue](../../frontend/src/views/auth/LoginView.vue) · [RegisterView.vue](../../frontend/src/views/auth/RegisterView.vue) · [SliderCaptcha.vue](../../frontend/src/components/auth/SliderCaptcha.vue) | 移除登录/注册顶栏多余的手动日夜间切换按钮（保留全局系统暗色/偏好样式适配）；去除旧左侧双图白雾叠压、手写书法试探及 `LEARN // GROW // ACHIEVE` 装饰字；左栏采用「浅雅流光左幕」+ 右上/左下圆形流光动效 + 「全重雕塑撞色」现代展示排版 + 3 枚带自定义 SVG 图标的椭圆流光特点胶囊（经 `useAmbientMotion` 绑定可见性/后台/降噪暂停）；右侧登录保留结构并将「登录精英学院」升级为同款现代全重雕塑撞色艺术字；注册页改用单列垂直流、细下划线切签、折叠选填昵称，手机验证改为校验通过后点击注册居中弹出 [SliderCaptcha.vue](../../frontend/src/components/auth/SliderCaptcha.vue) 安全滑块弹窗；并补齐遗漏 scoped CSS 引发的计算样式强制校验与重部署 | `vitest run`（19 套件 / 141 测）及 `vue-tsc && vite build` 通过；已仅替换前端容器部署至公网 `https://150.158.179.219/`（标签 `authfixcss20261117b2b5e9242e83`），Chrome 公网实测各桌面尺寸、计算样式及弹窗滑块对接真实接口无报错（`ERRS: []`） |
| 2026-11-20 | 偏好设置页 [PreferenceSettings.vue](../../frontend/src/views/settings/PreferenceSettings.vue) · [workspace-surfaces.css](../../frontend/src/styles/workspace-surfaces.css) | 先在独立交互稿 [preference-redesign-drafts.html](preference-redesign-drafts.html) 输出 3 套结构方案，最终按用户选定落地**方案 B（860px 中轴线性单栏）**：去掉右侧占 40% 宽度的雕花金框阅读样张及多余「偏好设置」可见标题/状态条/副标牌（保留 `.visually-hidden` `h1` 地标）；升级浅色/深色/跟随系统写实微缩工作区缩略图，并将「显示大小」与无嵌套边框的实时排版样张（衬线题干 + 正文 + 等宽公式）内嵌同一区块；练习偏好改为独立 `1px` 分隔键值行并动态换算每日目标组数；数据导出拆为并列双一级卡片，消除嵌套卡与多余 `.CSV` 徽标；夜间激活态经局部 CSS Token（`--seg-active-bg` / `--switch-off-bg`）规避 scoped `:global` 退化 | 本地 `vitest run`（20 套件 / 144 测，含新增 [偏好设置交互.spec.ts](../../frontend/src/tests/偏好设置交互.spec.ts)）、`vue-tsc --noEmit && vite build` 及 `impeccable detect`（0 告警）全部通过；Vite + Chromium + axe-core 本地多视口实测通过；已仅替换前端容器部署至公网 `https://150.158.179.219/`（标签 `prefredesign20261120c4a3468771bf`，[上线回执](../运维/偏好设置美化上线回执.json)），公网 HTTPS、156 个静态产物（含 `PreferenceSettings-DAv_TH2G.js` / `PreferenceSettings-KJCgMwEE.css` 摘要核对一致）及 Chrome 公网实测无报错 |
| 2026-11-21 | AI 助教与个人密钥配置 [SubjectAssistantView.vue](../../frontend/src/views/subject/SubjectAssistantView.vue) · [AiModelEffortPicker.vue](../../frontend/src/components/assistant/AiModelEffortPicker.vue) · [AiProviderDrawer.vue](../../frontend/src/components/assistant/AiProviderDrawer.vue) · [AiExplanationStream.vue](../../frontend/src/components/AiExplanationStream.vue) | 先在 [assistant-redesign-drafts.html](assistant-redesign-drafts.html) 经 8 轮交互稿校准后落地**方案 A1 + 全栈个人配置（BYOK）**：去除消息区重复警告横条，仅保留右上角唯一配置状态胶囊；左侧会话栏透明融合主画布，把旧新建按钮与双操作按钮收敛为「搜索对话 + `SquarePen` 新建图标 + 行尾 `···` 独立浮层菜单」；放宽 `.ai-msg` 至与输入区对称轨道（`1040px` 居中上限，消除窄栏错位）；右下角选择器紧贴触发胶囊上沿 `6px` 展开平滑 4 档滑条（`低/中/高/极高`），去除左上角闪电图标，点入按供应商分组的模型清单选定模型后**自动回到思考强度视图**；右侧 `500px` 滑出纯手填多供应商抽屉（无模板），配合 `UserAiConfigService`（AES-256-GCM 入库 + SSRF 校验 + OpenAI `/chat/completions` 与 Anthropic `/v1/messages` + `SecurityConfig` 放行 `DispatcherType.ASYNC` 修复 SSE 收尾阻断），并对 AI 助教与做题 AI 解析强制无个人配置不回落服务端密钥 | 前端 `vitest run`（21 套件 / 149 测）、`vue-tsc && vite build`、`impeccable detect`（0 告警）及 Chrome + `axe-core` 四视口与日/夜检验通过（仅受外部共享 `LearningWorkspace` `min-height` 影响的 `4px` 文档高度差）；隔离无 `V14_11` 快照下后端 31 套件 150 项单元/安全契约测 + 3 套件 6 项真实 MySQL/Flyway 集成测全通过（`0` 失败/跳过）；已前后端全量部署至 `https://150.158.179.219/`（标签 `byokairedesign202611212ab8567c4bc8`，[上线回执](../运维/AI助教个人配置与美化上线回执.json)），公网 HTTPS 静态摘要核对、SSE 无密钥拒绝/SSRF/AES 密文入库与 Chrome 交互实测零报错 |
| 2026-11-21 | AI 助教去绿与去 AI 味改版 [SubjectAssistantView.vue](../../frontend/src/views/subject/SubjectAssistantView.vue) · [AiModelEffortPicker.vue](../../frontend/src/components/assistant/AiModelEffortPicker.vue) | 按本地交互稿 `landing-palette-preserve-layout-draft.html` 与 `ai-assistant-v2-pill-chat-draft.html` 落地 AI 助教新布局与首页同款克制松绿配色：破除左侧常驻双窄栏套娃，历史会话改为按需左滑抽屉（顶部 `历史对话 (N)` 切换，支持点击遮罩/`Esc` 关闭及搜索/重命名/删除）；空状态删去 Sparkles 星标方块、UI 说明书副标题与 3 张浮空提示卡，改为居中标题 + 居中单行圆角胶囊输入框（`54px` 高，`+` 添加附件、自适应文本区、轻量化无框模型/思考强度触发器与圆形松绿发送钮同水平行）+ 下方 3 枚轻量快捷芯片；对话态改为用户靠右圆角气泡、AI 靠左文档流的上下左右交替节奏；作用域内底色/边框/暗色模式全部去绿偏色（日 `#FFFFFF/#F2F4F4`，夜 `#171A1A/#222726`），仅保留首页克制松绿 `#19685F / #3BAE9C` | `vitest run`（21 套件 / 150 测）、`vue-tsc --noEmit && vite build` 及 Chrome（Playwright）四视口与日/夜几何实测通过（单行胶囊 `54px` 对齐、零报错零溢出）；已仅替换前端容器部署至公网 `https://150.158.179.219/`（标签 `aicalmv220261121383050df1dd9`，[上线回执](../运维/AI助教去绿改版上线回执.json)），5 容器 `healthy`（非前端容器零重启），公网静态产物 SHA256 逐字节一致且 Chrome 零报错 |
| 2026-11-21 | 学科独立全屏工作区重构 [SubjectDetailView.vue](../../frontend/src/views/subject/SubjectDetailView.vue) · [SubjectResourcesView.vue](../../frontend/src/views/subject/SubjectResourcesView.vue) · [SubjectQuestionsView.vue](../../frontend/src/views/subject/SubjectQuestionsView.vue) · [SubjectHistoryList.vue](../../frontend/src/components/SubjectHistoryList.vue) · [SubjectAssistantView.vue](../../frontend/src/views/subject/SubjectAssistantView.vue) | 经 4 轮本地交互稿 `subject-workspace-redesign-draft.html` 与 SuperDesign / Mintlify / Readwise 版式比选定稿后，将 `/subjects/:subjectId/*` 脱离 `PublicLayout` 与 `LearningWorkspace`，重构为独立 `100svh` 课程全屏工作区：移除全局顶栏、全局侧栏及各页冗余可见大标题（保留 `sr-only` 语义标题）；侧边菜单栏、收起态 Icon Rail、AI 会话栏与主体页面统一为纯净一致的白色底（日 `#FFFFFF` / 夜中性 `#171719`），彻底去除所有背景、边框、选中态与按钮的绿色偏色；左侧 5 项课程专属侧栏与首个内容卡顶边在 `y = 92px` 像素对齐；「随机练习」合并进「题库」顶部工具栏及每张套题卡片弹窗（旧 `/practice` 路由自动重定向并唤起弹窗）；「学习资源」去掉右侧概览死栏，落地用户选定的**版式 C（极简知识书签多列浮动卡片）**直接呈现真实 `blocks` 知识板块预览与板块检索；全课程卡片（学习资源 / 题库 / 错题本 / 学习记录及嵌套详情卡）采用 `16px` 圆角 + 三层纯中性浮影的独立浮动卡片形式（悬停 `-3px` 轻抬）；切入「AI 助教」时课程侧栏平滑回收为 `56px` Icon Rail，紧邻常驻可收展会话历史栏与满屏纯白对话画布，并清除文本输入框聚焦时的轮廓框与外圈光晕（仅保留闪烁光标） | 本地全量 `vitest run`（22 套件 / 153 测，含新增 [课程独立工作区.spec.ts](../../frontend/src/tests/课程独立工作区.spec.ts)）、`vue-tsc --noEmit && vite build`、`impeccable detect`（5 个视图全量 `0` 告警）及 `vite preview` + 真 Chrome（Playwright）在 `1024×768` / `1280×680` / `1440×900` / `1920×1080` 与日夜双主题下几何及计算样式验证通过（零控制台报错、零水平溢出、日间侧栏与主体严格同色 `rgb(255, 255, 255)`、夜间纯中性 `rgb(23, 23, 25)`、浮动卡片三层浮影生效、AI 输入框点击前后 `outline`/`box-shadow`/`borderColor` 严格零变化）；已仅替换前端容器部署至公网 `https://150.158.179.219/`（标签 `subjectws20261121acf818d0a69e`，[上线回执](../运维/学科独立工作区重构上线回执.json)），5 容器全部 `healthy`（非前端容器零重启），11 项核心静态产物 SHA256 与容器逐字节一致且公网 Chrome 实测零报错 |
| 2026-11-22 | 全站视觉统一（方案 C 精雕版）与练习长卷/错题直达重构 [tokens.css](../../frontend/src/styles/tokens.css) · [workspace-materials.css](../../frontend/src/styles/workspace-materials.css) · [workspace-surfaces.css](../../frontend/src/styles/workspace-surfaces.css) · [AuthAside.vue](../../frontend/src/components/AuthAside.vue) · [SubjectDetailView.vue](../../frontend/src/views/subject/SubjectDetailView.vue) · [WrongBookView.vue](../../frontend/src/views/study/WrongBookView.vue) · [PracticeView.vue](../../frontend/src/views/practice/PracticeView.vue) | 彻底终结「全局工作区白+绿 / 单学科黑白 / AI 助教跳回绿」的三套配色割裂，在**保持首页 [LandingView.vue](../../frontend/src/views/LandingView.vue) 与资料上传页 [ImportUploadView.vue](../../frontend/src/views/import/ImportUploadView.vue) 零改动**、严格保留个人资料/偏好设置/账号安全与管理后台分类管理原有排版的前提下，将全站其余页面与公共样式体系统一至**方案 C 精雕版（三层纯中性明度阶梯：日 `#EFEFF2 → #F8F8FA → #FFFFFF` / 夜 `#070709 → #0E0E11 → #16161B` + 实体键帽主按钮 Bevel + 1% 翡翠光学微信号 `#0D7A6E / #2DD4BF`）**：登录/注册左栏接入定制日/夜建筑书斋背景图并维持 50/50 零跳变；全局与单学科导航统一配备 `2.5px` 翡翠左光针；学科中心、学习总览热力图/目标环/双轴图与 AI 助教（纯净简约输入框、无流光）及供应商抽屉全面清零旧绿偏色；单学科右上角按页严格区分（学习资源=上传讲义资料、题库=上传题库、错题本与学习记录留空）；全局错题本移除展开/收起手风琴改为点击套题卡片直达错题详情；练习室去除浮动卡片改为 `1px` 无缝拼接的全题连贯长卷，支持自由滚动与右侧答题卡双向定位并完整加回每题内联流式「AI 答案解析」 | `vitest run`（23 套件 / 155 测全过，含新增 [视觉统一与练习长卷.spec.ts](../../frontend/src/tests/视觉统一与练习长卷.spec.ts)）、`vue-tsc --noEmit && vite build` 通过；`vite preview` + 真 Chrome（Playwright）在 `1024×768` / `1280×680` / `1440×900` / `1920×1080` 及日夜双主题下覆盖全站 20 路由验证通过（零 JS 报错、零横向溢出、首页与上传页保真、背景图加载 `896×1200`、练习室无浮影且长卷与 AI 解析可用）；已仅替换前端容器部署至公网 `https://150.158.179.219/`（标签 `schemecui202611225e19668631de`，[上线回执](../运维/全站视觉统一方案C精雕上线回执.json)），5 容器全部 `healthy`（非前端容器零重启），12 项核心静态产物 SHA256 与容器内逐字节一致且公网 Chrome 实测零报错 |
| 2026-11-22 | 登录/注册页 1:1 对齐设计稿重构 [AuthAside.vue](../../frontend/src/components/AuthAside.vue) · [AuthShell.vue](../../frontend/src/components/AuthShell.vue) · [auth-surface.css](../../frontend/src/styles/auth-surface.css) · [LoginView.vue](../../frontend/src/views/auth/LoginView.vue) · [RegisterView.vue](../../frontend/src/views/auth/RegisterView.vue) | 排查并消除线上登录/注册页与定稿 `01-public-auth-draft.html` 的 6 处视觉与结构偏差：① 左栏将遮挡定制背景图的 3 张巨型竖排卡片替换为 3 枚紧凑横向 `36px` 流光胶囊（`.beam-pill`），按登录/注册 `mode` 动态切换主副文案、采用纯翡翠强调词并精简品牌区与底栏；② 右栏「返回首页」移至右上角并改为 `34px` 立体描边按钮；③ 移除登录页残留的 `WELCOME BACK` 眉标与两页副标题，标题统一为 `28px / 900` 重黑无衬线体 + 纯翡翠强调词；④ 表单收紧为 `400px` 垂直居中窄列与无前置图标 `42px` 精炼输入框（聚焦翡翠微光环，夜间画布 `#0B0B0E` 与输入框 `#15151A` 层次分明）；⑤ 注册页电子邮箱与「发送验证码」同行并排，手机号滑块态单输入框，选填昵称折叠开关置于提交前；⑥ 去除厚重分割线与大号次按钮，回归简洁 `20px` 底栏并同步净化找回密码抽屉配色 | `vitest run`（23 套件 / 155 测全绿）、`vue-tsc --noEmit && vite build` 及本地 Chrome 16 组多视口计算样式复核（`1024×768` / `1280×680` / `1440×900` / `1920×1080` × 日/夜）全过；已仅替换前端容器部署至公网 `https://150.158.179.219/`（标签 `authalign20261122888ea20bf5eb`，[上线回执](../运维/登录注册对齐设计稿上线回执.json)），5 容器全部 `healthy`（非前端容器零重启），10 项核心产物 SHA256 与容器逐字节一致，公网 Chrome 实测 `/login` 与 `/register` 日/夜双主题零报错、零溢出、几何与计算样式与设计稿完全一致 |
| 2026-11-22 | 首页配色统一与真实工作区实景替换 [LandingView.vue](../../frontend/src/views/LandingView.vue) · [PublicHeader.vue](../../frontend/src/components/PublicHeader.vue) · [PublicLayout.vue](../../frontend/src/layouts/PublicLayout.vue) · `public/showcase/*` · `public/subject-covers/*` | 将此前保留旧绿的首页、公开顶栏/页脚及 5 张默认学科封面 SVG 全面切换为全站统一的方案 C 精雕体系（日 `#FFFFFF / #F8F8FA / #EFEFF2` + `#0D7A6E` 1% 翡翠微信号，夜 `#0B0B0E / #15151A / #101014` + `#2DD4BF`，顶部极淡建筑点阵、炭黑键帽 CTA 与嵌入式轮播托盘）；并从新版真实系统按精确 `1408×858`（`1152:702`）比例实景重采 `overview / practice / review / preview / assistant` 日/夜共 10 张高清截图（含新版无浮动卡片练习长卷+内联 AI 解析、单学科 56px Icon Rail AI 助教、方案 C 热力图与 SM-2 复习），保留 2 秒自动翻页（5 态暂停）与双向滚动渐出动效 | `vitest run`（23 套件 / 155 测全绿）、`vue-tsc --noEmit && vite build` 通过；10 张截图像素明度与纯中性色度复核全过；本地 Chromium 在 `1024×768` / `1280×680` / `1440×900` / `1920×1080` × 日/夜主题切换下 8/8 全过（零报错、零溢出、5 幕日/夜截图自动联动切换且 2 秒自动翻页生效），已仅替换前端容器部署至公网 `https://150.158.179.219/`（标签 `homeunified20261122f260b0aeb674`，[上线回执](../运维/首页方案C与真工作区实景上线回执.json)），5 容器全部 `healthy`（非前端容器零重启），22 项首页及实景图/封面静态产物 SHA256 与容器逐字节一致且公网 Chrome 实测零报错、2 秒轮播与日/夜联动正常 |
| 2026-11-22 | 资料入库、预览审核与管理端导入审核 [ImportUploadView.vue](../../frontend/src/views/import/ImportUploadView.vue) · [ImportPreviewView.vue](../../frontend/src/views/import/ImportPreviewView.vue) · [AdminImportReviewsView.vue](../../frontend/src/views/admin/AdminImportReviewsView.vue) · [AppSidebar.vue](../../frontend/src/components/AppSidebar.vue) | 「所属学科」开启 `allow-create` 与大小写/空白归一化并按选定学科联动过滤「资料分类」；真实 Chrome 实测发现 Element Plus 空选项下 `allow-create` 回车会丢失输入，改为在新学科或空分类列表下无缝切换为等高 `44px` 直接输入框；预览页补齐待审学科徽标、驳回原因横幅、管理员审批/驳回弹窗与原上传者重提弹窗；管理后台接入「导入审核」列表与路由 | `vitest run`（24 套件 / 162 测）与 `vue-tsc && vite build` 全绿；与后端 `V14_13` 迁移联合上线至 `https://150.158.179.219/`（标签 `importalign20261122be9ab3f29f68`，[上线回执](../运维/导入学科创建与审核对齐上线回执.json)），5 容器全部 `healthy`，公网接口冒烟及 Chrome 多视口/暗色模式实测 0 溢出、0 报错 |
| 2026-11-22 | 讲义阅读详情页 [ResourceDetailView.vue](../../frontend/src/views/resource/ResourceDetailView.vue) · [SubjectDetailView.vue](../../frontend/src/views/subject/SubjectDetailView.vue) | 先出 3 套差异化设计稿（[resource-reader-redesign-drafts.html](resource-reader-redesign-drafts.html)）对齐方案 A（精排长卷 + 右侧常驻目录）：彻底消除旧版 18 个横跨 1100px+ 的割裂大白盒与右侧大块留白，改用课程工作区全高无外框容器 + 顶部半透明毛玻璃阅读栏（含 GPU `scaleX` 2px 翡翠进度线与当前章节面包屑）+ 居中 `760px` 单张连续纸面长卷（每行约 40 汉字，纯数据分词安全高亮代码/冒号引导词，示例区无内框沉底色）+ 右侧 `248px` 吸顶目录（实时滚动高亮、关键词筛选、直达 AI 助教）与「只看关键点」速览开关 | `vitest run`（24 套件 / 166 测全绿）、`vue-tsc --noEmit && vite build` 与 `impeccable detect`（`0` 告警）全过；仅重建替换前端容器上线至 `https://150.158.179.219/`（标签 `readerredesign2026112222f0fd6a6ddf`），5 容器全部 `healthy`（非前端零重启），公网真实 Chrome 实测 `1024×768` / `1280×680` / `1440×900`（浅/深）/ `1920×1080` 全部 0 溢出、0 报错，滚动高亮、吸顶、筛选与「只看关键点」正常 |
| 2026-11-23 | 富内容讲义阅读与预览编辑 [ResourceDetailView.vue](../../frontend/src/views/resource/ResourceDetailView.vue) · [ImportPreviewView.vue](../../frontend/src/views/import/ImportPreviewView.vue) | 在方案 A 精排长卷基础上无缝扩展富内容呈现：DOMPurify 白名单消毒后的精讲 Markdown（含横向可滚动对比表格与沉底代码块）、可折叠解析的「典型例题」交互区、基于 `AuthenticatedImage` 的受控插图画廊（单图通栏/多图双列、图注与页码、点击放大 Lightbox + `Esc` 关闭、加载失败兜底），并同步扩展导入预览页的精讲/例题/配图编辑与裁剪能力 | `vitest run`（24 套件 / 167 测全绿）、`vue-tsc && vite build`、`impeccable detect`（`0` 告警）与后端 10 类测试全过；与 `V14_15` 迁移联合上线至 `https://150.158.179.219/`（标签 `richresource20261123f4954bda7972`），5 容器全部 `healthy`，公网真实 Chrome 5 组桌面视口/暗色模式实测 0 溢出、0 报错 |
| 2026-11-23 | 管理后台分类管理 [AdminCategoriesView.vue](../../frontend/src/views/admin/AdminCategoriesView.vue) · [CategoryDirectory.vue](../../frontend/src/components/CategoryDirectory.vue) | 左侧分类目录保持两级（课程 → 章节）并展示真实讲义/套题计数（解决含讲义章节显示 `0` 的误导）；右侧章节页删除重复的章节大标题，将底部「下级分类」替换为方案 C 分段滑动标签（GPU `translateX` 指示条 + `opacity/translateY` 平滑面板过渡）切换「讲义 / 套题」两个子分类，每个子分类下直观列出并直接管理该章节的讲义与套题（查看、重命名、删除、上传快捷入口），切章时自动聚焦有资料的子分类 | `vitest run`（25 套件 / 168 测全绿）、`vue-tsc && vite build`、`impeccable detect`（`0` 告警）与后端单测全过；联合上线至 `https://150.158.179.219/`（标签 `catsubtabs20261123f0c9039cc705`），5 容器全部 `healthy`，公网真实 Chrome 5 组桌面视口/暗色模式实测 `0` 溢出、`0` 报错，滑块位移与数据展示准确 |
| 2026-11-25 | AI 助教输入栏、`@` 引用、思考过程与全站选中高亮 [SubjectAssistantView.vue](../../frontend/src/views/subject/SubjectAssistantView.vue) · [SubjectDetailView.vue](../../frontend/src/views/subject/SubjectDetailView.vue) · [tokens.css](../../frontend/src/styles/tokens.css) | ① 单 `<textarea>` CSS Grid 自适应输入栏（多行/长内容自动下移工具栏，44px 滞回防抖不中断输入法）；② `@` 触发本学科「讲义 / 题库」分组下拉框与范围限定检索（Chrome 暗色实测拦截并修正 `:global(html.dark .mention-popover)`）；③ 修复课程工作区 `::selection` 误用 `--cw-nav-active`（白底白选）与全局工作区 `8.5%` 过淡问题，统一至 `--selection-bg` / `--selection-fg` 高对比翡翠高亮；④ 新增极简可折叠分阶段思考进度面板（实时秒表、逐阶段完成状态与可展开检索词/片段/模型 `reasoning_content` & `thinking_delta` 思考流）及新会话首问 AI 智能概括命名 | 后端 81 项 AI/助教单测、前端 `AI助教个人配置与选择器.spec.ts`（10 项）与 `课程独立工作区.spec.ts`（5 项）、`vue-tsc --noEmit && vite build` 及真实 Chrome 5 组桌面视口/日夜双色计算样式实测全过（0 溢出、0 报错） |
| 2026-11-25 | AI 助教 Markdown 表格框线与 KaTeX 数学公式渲染 [MarkdownStream.vue](../../frontend/src/components/MarkdownStream.vue) · [markdownMath.ts](../../frontend/src/utils/markdownMath.ts) | 修复 AI 助教回答中表格无框线/零内边距粘连以及 LaTeX 公式（`\[...\]`、`\(...\)`、`$$...$$`、`$...$`）未渲染的问题：① 新增词法级数学公式预处理与安全渲染模块 `markdownMath.ts`，在 `marked` 解析前提取数学定界符并跳过围栏/行内代码块，完整保护 `\[`/`\(`/`\\`/`_`/表格内竖线 `|` 不被 Markdown 破坏，结合 Pandoc 启发式规则避免误伤 `$100` 等货币价格、`$HOME` 变量、`[5]` 引用角标与普通括号，并通过 `DOMPurify` + KaTeX `trust: false` 双重防 XSS，经 DOM TreeWalker 将占位符安全回填为 KaTeX 块级/行内节点；② 表格自动包裹圆角横向滚动容器 `.md-table-wrap`，补齐外框、完整单元格网格框线、表头沉底区分、`9px 14px` 内边距、列对齐属性与 `min-width: 84px` 防窄列挤压，并顺手恢复被全局 reset 清零的 `ul/ol` 列表符号与代码块/引用块样式；③ 真 Chrome 暗色实测发现 Vue `<style scoped>` 中 `:global(html.dark) .md-stream` 会被编译为 `html.dark` 从而被本地 scoped 变量遮蔽，改为非 scoped `<style>` 声明日/夜中性表框变量后彻底解决 | 前端全量 `vitest run`（33 套件 / 201 测全绿，含新增 [AI助教Markdown表格与公式.spec.ts](../../frontend/src/tests/AI助教Markdown表格与公式.spec.ts) 7 项）、`vue-tsc --noEmit && vite build` 及本地 Chrome 10 组矩阵（`1024×768` / `1280×680` / `1440×900` / `1920×1080` / `1280×800@120%` × 日/夜）全过（`0` 溢出、`0` 报错、KaTeX 字体 `loaded`、日/夜边框色精确生效）；已仅替换前端容器部署至公网 `https://150.158.179.219/`（标签 `assistantmd2026112530f22ff6a5f8`，[上线回执](../运维/AI助教表格与公式渲染上线回执.json)），5 容器全部 `healthy`（非前端零重启），8 项核心静态与字体产物 SHA256 逐字节一致，公网 Chrome 日/夜实测零报错 |
