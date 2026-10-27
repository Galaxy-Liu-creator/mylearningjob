# 目标

先将资料上传与个人中心两个现有前端页面，按用户提供的两张 PNG 的风格和排版改造；完成两页实现和视觉检查后，再用内置 imagegen 为其他页面生成同一风格的 UI 设计稿，供用户审查后决定是否实施。

# 范围

工作目录：`/home/liuhan/StudyDir/MyLearningProgram/Learning`。沿用 Vue 3、TypeScript、Element Plus、Lucide 和现有设计变量。原 Windows 项目和 GitHub 不属于本次 UI 实现写入范围；本次不提交或推送。

## 实现页面

1. `/import/upload`：按 `资料上传.png` 的宽工作台、品牌顶栏、左导航、标题区、资料类型双选卡、01/02/03 分区表单、文件状态与抽取流水线、右侧规则说明栏改造。保留题库/学习资源两种导入、已有学科选择、可选分类与创建分类、20 MB 限制、查询参数预填、上传/解析/抽取/轮询/失败反馈和预览跳转。后端不提供百分比、SHA-256、识别准确率时，使用真实步骤状态与文件编号，不展示示例伪数据。
2. `/settings/profile`：按 `个人中心.png` 的品牌顶栏、设置侧栏、头像和真实身份横幅、五项学习统计横条、资料维护表单、只读账号档案、右侧错题行动与快捷入口改造。保留头像上传、昵称/简介保存、资料同步、现有长度限制和 API；数据来自当前用户和学习统计接口。示例里的学籍认证、排名、所属方向、密码安全等级等无对应字段的内容不新增为事实。

两页共享视觉结构只对这两页生效。导入预览、账号与安全、偏好设置及其他路由的业务内容和页面实现保留，先提供设计稿。

## 视觉约束

- 用现有墨绿 `#0B2422`、主绿 `#19685F`、金铜 `#C99845`、白色/极浅青底与细边框，忠实承接参考图。
- 标题沿用 Noto Serif SC/Songti 衬线栈，正文沿用中文无衬线栈，编号与英文小标题使用现有等宽字体栈；不安装新字体或图标包。
- 顶栏与左栏形成稳定工作区，主体使用内容主栏与右侧辅助栏；保持参考图的留白、行高和阅读顺序。
- 使用分隔线组织信息，小圆角输入控件与轻量阴影；不增加粒子、流光或大面积玻璃特效。
- 保留浅/深主题切换、键盘焦点和 reduced-motion；仅做桌面网页版适配，检查 1280、1440、1920 像素等电脑宽度，不制作移动端布局或手机设计稿。

## 设计稿覆盖

路由实际映射 34 个不同的 view 文件，其中 `SubjectDetailView.vue` 是嵌套路由外壳，体现在各学科稿件中。除本次直接实现的两页之外，生成 31 个独立页面稿，另补同一练习页的答案查看模式，共 **32 张新 PNG**：

| 编号 | 页面 / 输出名 | 主要源码或路由 |
|---|---|---|
| 01 | 首页 | `LandingView.vue` |
| 02 | 登录 | `auth/LoginView.vue` |
| 03 | 注册 | `auth/RegisterView.vue` |
| 04 | 学科中心 | `subject/SubjectHomeView.vue`，同时覆盖 `/bank` 复用入口 |
| 05 | 学习总览 | `study/DashboardView.vue` |
| 06 | 我的收藏 | `study/FavoritesView.vue` |
| 07 | 错题本 | `study/WrongBookView.vue` |
| 08 | 套题错题 | `study/WrongSetDetailView.vue`，覆盖全局与学科入口 |
| 09 | 今日复习 | `study/ReviewView.vue` |
| 10 | 学习记录 | `study/RecordsView.vue` |
| 11 | 套题学习记录 | `study/RecordSetDetailView.vue`，覆盖全局与学科入口 |
| 12 | 账号与安全 | `settings/SecuritySettings.vue` |
| 13 | 偏好设置 | `settings/PreferenceSettings.vue` |
| 14 | 练习进行中 | `practice/PracticeView.vue` 的作答模式 |
| 15 | 答案查看 | `practice/PracticeView.vue` 的查看答案模式 |
| 16 | 练习结果 | `practice/ResultView.vue` |
| 17 | 导入预览 | `import/ImportPreviewView.vue` |
| 18 | 学科学习资源 | `subject/SubjectResourcesView.vue` |
| 19 | 学习资源详情 | `resource/ResourceDetailView.vue` |
| 20 | 学科题库 | `subject/SubjectQuestionsView.vue` |
| 21 | 套题详情 | `subject/SubjectSetBrowseView.vue` |
| 22 | AI助教 | `subject/SubjectAssistantView.vue` |
| 23 | 随机练习 | `subject/SubjectPracticeView.vue` |
| 24 | 学科错题本 | `subject/SubjectWrongBookView.vue` |
| 25 | 学科学习记录 | `subject/SubjectRecordsView.vue` |
| 26 | 管理数据看板 | `admin/AdminDashboardView.vue` |
| 27 | 题目管理 | `admin/AdminQuestionsView.vue` |
| 28 | 分类管理 | `admin/AdminCategoriesView.vue` |
| 29 | 套题管理 | `admin/AdminQuestionSetsView.vue` |
| 30 | 用户管理 | `admin/AdminUsersView.vue` |
| 31 | 无权访问 | `ForbiddenView.vue` |
| 32 | 页面不存在 | `NotFoundView.vue` |

全部新稿直接保存在 `Stitch设计稿/最新设计稿-完善版本/`，使用 `01-首页-设计稿.png` 等可识别、互不覆盖的文件名；已有同名交付物时创建版本化名称。保留两张原参考图，另提供离线可浏览的 HTML 图稿索引、逐页路由对照和内置 imagegen 的完整提示词/来源记录。每页默认提供一张桌面主视图；学科嵌套外壳、复用入口及特殊模式由索引说明覆盖关系。其余页面不实施 UI 修改。

## Source coverage

覆盖边界为用户两张图片的视觉与信息排布；图片中的个人信息、数值和能力示例不作为新增后端需求。

| 来源条目与位置 | 读取状态 | 需要保留的内容 | Spec 位置 | 验收 ID | 覆盖状态 | 理由 |
|---|---|---|---|---|---|---|
| S1：资料上传.png 顶栏与左侧导航 | complete | 品牌、用户入口、主导航、选中资料入库 | academic-ui/spec.md 上传页场景 | A1 | covered | 页面框架参考 |
| S2：资料上传.png 标题与类型卡 | complete | 衬线标题、英文标识、双类型卡及选中态 | academic-ui/spec.md 上传页场景 | A1 | covered | 核心操作入口 |
| S3：资料上传.png 学科/分类区域 | complete | 编号分区、横向双列表单、辅助说明 | academic-ui/spec.md 上传页场景 | A1 | covered | 对应现有表单 |
| S4：资料上传.png 文件与处理进度区域 | complete | 文件卡、替换入口、主次按钮、步骤流水线与预览入口 | academic-ui/spec.md 上传页场景 | A1 | covered | 状态取真实任务 |
| S5：资料上传.png 右侧说明栏 | complete | 识别规则、20 MB 建议、审核发布流程 | academic-ui/spec.md 上传页场景 | A1 | covered | 内容遵循真实接口能力 |
| S6：个人中心.png 顶栏、侧栏与身份横幅 | complete | 头像、昵称、用户名、角色与设置导航层次 | academic-ui/spec.md 个人中心场景 | A2 | covered | 身份字段取实际用户 |
| S7：个人中心.png 五项统计横条 | complete | 答题、正确率、连续学习、收藏、错题的平行呈现 | academic-ui/spec.md 个人中心场景 | A2 | covered | 对应已有五项统计 |
| S8：个人中心.png 资料表单与档案 | complete | 宽表单、简介字数、保存按钮、只读分隔行 | academic-ui/spec.md 个人中心场景 | A2 | covered | 保留原校验及接口 |
| S9：个人中心.png 右栏 | complete | 行动提示、错题 CTA、复习/收藏/安全快捷入口 | academic-ui/spec.md 个人中心场景 | A2 | covered | 用已有数据与可用路由实现 |
| S10：两图中硬编码身份、排名、认证与百分比 | complete | 仅为排版示意，不新增为页面事实 | academic-ui/spec.md 数据与范围约束 | A2 | non-goal | 无现有接口字段支持 |
| S11：用户要求其他页面先出稿再决定实施 | complete | 32 张独立 PNG 与索引，页面实现保持原状 | academic-ui/spec.md 全站设计稿场景 | A4、A5 | covered | 覆盖现有独立页面及答案模式 |

## 目录结构

### 新建

- `frontend/src/components/AcademicWorkspaceShell.vue` — 两个目标页面使用的可复用局部框架，避免全站布局连带改动。
- `Stitch设计稿/最新设计稿-完善版本/` 下的新 PNG、索引、生成记录与两页实现截图 — 用户本地审查交付物。
- 必要的局部页面行为验证文件 — 仅验证布局重构涉及的真实交互，不为纯样式建立镜像测试。

### 修改

- `frontend/src/views/import/ImportUploadView.vue` — 上传页面视觉与信息层次，保留真实导入链路。
- `frontend/src/views/settings/ProfileSettings.vue` — 个人中心视觉、统计与资料编辑布局。
- `frontend/src/layouts/ImportLayout.vue`、`SettingsLayout.vue` — 仅将对应两个路由接入局部新框架，其余路由维持原内容。
- 目标页面必要的局部样式与辅助组件 — 沿用现有 Token，禁止无关全站样式重写。

### 删除

无。

### 明确不建

- 后端接口、数据库迁移、认证流程和新业务能力 — 本次只做前端视觉改造与设计稿。
- 其他页面的 UI 实现 — 用户审稿后另行决定。
- 新的 UI、图标和动效依赖 — 复用现有栈；只按已批准锁文件恢复 Linux 依赖。
- 移动端界面及手机设计稿 — 用户已明确要求只制作桌面网页版适配。

# 非目标

不修复上一轮其他代码审查问题，不改后端与 API 语义，不虚构认证或统计，不覆盖两张原始参考图，不修改其他页面的实现，不部署、不提交、不推送。图稿是设计提案，不能作为用户已批准修改其余页面的授权。

# 已确认决定

- 用户已指定两张现有 PNG 作为视觉与布局依据，并指定新设计稿的本地保存目录。
- 用户已明确允许在当前项目按现有 `package-lock.json` 执行 `npm ci` 恢复 Linux 依赖，以运行页面预览和验收；不升级版本、不改锁文件。
- 用户对完整范围的最新修正为“基本可以这么做，但是不要做移动端，制作网页版适配就可以”，因此全部适配与截图验收限定在桌面网页版。
- 使用内置 imagegen，每张页面设计稿各发起一次生成调用；使用参考图与最终两页截图保持一致，不切换到 CLI/API 付费调用方式。

# 验收示例

- 资料上传页在桌面上具备参考图的工作区、类型卡、编号分区、文件卡、流水线与辅助栏；题库/资源两种导入、学科/分类、20 MB 校验、预填、失败状态和预览路径保持可用。
- 个人中心具备参考图的身份横幅、五项真实统计、资料编辑、账号档案与右侧行动栏；头像上传和资料保存可用，无伪造身份、排名、认证或百分比。
- 两个实现页面在 1280、1440、1920 等桌面电脑视口无水平溢出、遮挡或失效控件，保留键盘可访问性、浅深主题与 reduced-motion，其他页面内容与功能保持原状；不制作移动端布局。
- 两页实现完成后，使用内置 imagegen 生成清单中的 32 张新 PNG，逐张核对页面语义和共同风格；原参考图保持原字节，全部交付到指定目录并附索引、逐页映射和实际提示词记录。
- 其他页面仅交付设计稿，未更改其页面实现，且新稿没有替换任何产品页面或被当作生产页面截图；无提交、推送或部署动作。
- 按现有锁文件恢复依赖后完成类型检查、适用的现有测试与构建，实际在浏览器检查两个页面在常用电脑宽度下的布局及上传、保存等核心操作，记录真实执行结果和接口模拟边界。
