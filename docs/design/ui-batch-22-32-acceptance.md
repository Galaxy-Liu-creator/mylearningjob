# 22–32 页统一验收

日期：2026-10-28。用户确认现有风格并要求剩余页面一次完成、统一验收。本轮十一页已实现，页面总进度 **32 / 32**，等待用户查看效果。

统一入口：[打开剩余十一页预览](http://127.0.0.1:5185/__ui-preview)。运行命令为项目根目录的 `node .impeccable/preview/batch-22-32.mjs`，只监听本机回环地址，所有 API 使用进程内示例数据，重启服务恢复初始状态。

## ① 用户体验

| 页码 | 页面 | 实现与保留功能 | 截图 |
| --- | --- | --- | --- |
| 22 | AI 助教 | 直接提问；新对话、历史会话、重命名、删除、流式回答、引用来源、附件与消息队列；历史读取及回答失败可重试 | [浅色](../../.impeccable/review/batch-22-32/assistant-1440.png) · [深色](../../.impeccable/review/batch-22-32/assistant-dark.png) |
| 23 | 随机练习 | 搜索套题，配置题量/题型与数量校验，保留已有进度确认；配置弹窗复用焦点、取消和背景滚动保护 | [页面](../../.impeccable/review/batch-22-32/random-1440.png) · [缩放配置](../../.impeccable/review/batch-22-32/random-config-zoom200.png) |
| 24 | 学科错题本 | 待攻克/已解决、搜索、套题列表、分页与带学科/状态的详情入口 | [页面](../../.impeccable/review/batch-22-32/wrong-1440.png) |
| 25 | 学科学习记录 | 搜索、分页，展示记录数与答对次数，带学科与套题名称的详情入口 | [页面](../../.impeccable/review/batch-22-32/records-1440.png) |
| 26 | 管理数据看板 | 六项真实统计、主题适配趋势、可展开逐日数据及完整高频错题表格；刷新与失败恢复 | [页面](../../.impeccable/review/batch-22-32/dashboard-1440.png) · [深色](../../.impeccable/review/batch-22-32/dashboard-dark.png) |
| 27 | 题目管理 | 分类/题型/状态/关键词筛选，分页、四题型编辑、上下架、删除、Excel 导入及逐行结果、导出；编辑抽屉在矮窗口内部滚动 | [页面](../../.impeccable/review/batch-22-32/questions-1440.png) · [缩放抽屉](../../.impeccable/review/batch-22-32/question-editor-zoom200.png) · [深色编辑](../../.impeccable/review/batch-22-32/question-editor-dark.png) |
| 28 | 分类管理 | 分类树、排序、题目数量，新增科目/章节、编辑和删除确认；保存中保护表单与关闭入口 | [页面](../../.impeccable/review/batch-22-32/categories-1440.png) |
| 29 | 套题管理 | 刷新、完整套题名称、学科和题量、重命名、删除及是否连同题目删除；默认保留题目 | [页面](../../.impeccable/review/batch-22-32/sets-1440.png) |
| 30 | 用户管理 | 查询与分页、角色/状态确认、取消恢复、密码重置确认和仅一次的普通文本结果 | [页面](../../.impeccable/review/batch-22-32/users-1440.png) · [深色](../../.impeccable/review/batch-22-32/users-dark.png) |
| 31 | 无权访问 | 明确显示 403、权限原因、上一页与对应角色首页；登录用户保留统一工作区 | [页面](../../.impeccable/review/batch-22-32/forbidden-1440.png) |
| 32 | 页面不存在 | 明确显示 404、地址恢复提示、首页与学科中心；未登录时使用公共页头 | [页面](../../.impeccable/review/batch-22-32/missing-1440.png) |

菜单页移除主体重复大标题、说明、装饰徽标和卡片外框，直接呈现工具栏与内容。错误页保留必要状态说明。实际套题名称、章节、操作名称、确认后果及加载错误继续显示。

## ② 开发体验

- 沿用 LearningWorkspace、AppSidebar、LearningPageHeader、LearningPagination、ConfirmModal 与既有 API/Store，无新增运行依赖、后端或数据库变更。
- SubjectHistoryList 共享学科错题和记录的读取、搜索、分页、状态与跳转；ErrorRecovery 共享登录/未登录错误页结构。operations.css 统一后台表格、工具栏、表单、弹层及对应反馈主题。
- 随机练习保留原抽题算法和校验，用已有确认弹窗管理焦点、滚动与忙碌状态；新增四项配置回归。
- AI 助教保留原流协议和会话/附件接口，读取及流数据异常显式显示；外部点击使用事件传播路径，避免“重新加载”按钮在 DOM 更新后被误判为面板外部点击。减少动态效果偏好同时控制自动滚动。
- 密码重置结果由普通文本 VNode 构造，报告只记录示例账号操作是否成功。保存、导入、下载和账号操作继续遵循现有确认及失败语义。
- 本轮按当前审查索引、统一实施方案与对应前端/测试规则开展本机检查，生产安全和数据门禁沿用原记录。

## ③ AI Agent 使用体验

- 每页提供稳定 `data-testid`；九个菜单页保留隐藏语义 h1，两个错误页用可见状态标题识别恢复场景。
- 筛选、分页条数、会话名称、账号角色与状态、附件和提问输入有可读名称；章节与会话展开状态可读取。
- 表格保留完整题干、名称和操作，可在窄窗口横向滚动；原生分页总量与页面状态清晰。
- 错误使用可读状态和重试入口，弹窗/抽屉支持键盘、焦点恢复与忙碌期间的取消保护；AI 引用仍能打开对应资源。

## 验证

- **12 个文件、87 项前端测试通过**。新增四项随机练习配置检查覆盖默认题量/题型、按可用数量调整、未选题型阻止开始、读取与启动期间的禁用状态。
- Vue 类型检查和生产构建通过。独立 lint/typecheck 任务未配置，类型检查由 build 执行；构建保留现有第三方 PURE 注释和包体积提示。
- [最终浏览器报告](../../.impeccable/review/batch-22-32/report.json)：**167 项检查通过，0 项失败，无未捕获运行异常**。
- **32 组 WCAG 2 A/AA、2.1 AA 检查均为 0 项违规**：十一页明暗主题、历史面板、随机配置、分类/题目编辑、导入结果、套题删除、深色角色下拉及访客错误页等。
- 每页检查桌面 1024×768、1440×900、1920×1080、1024×600、720×450 CSS 缩放空间。页面无横向整体溢出，表格使用内部滚动；弹窗和抽屉的操作在缩放/矮窗口下可达。
- 浏览器实际覆盖会话发送/历史/重命名/附件/错误恢复、随机题量与来源、错题状态与记录详情、分类创建编辑及删除取消、题目编辑和导入导出、套题重命名及删除取消、角色/状态确认与取消、密码重置普通文本结果、各列表失败重试及错误页恢复动作。全部写入使用隔离示例接口。
- 保留[首轮记录](../../.impeccable/review/batch-22-32/first-pass-report.json)、[第二轮记录](../../.impeccable/review/batch-22-32/second-pass-report.json)、[恢复流程定向复核](../../.impeccable/review/batch-22-32/recovery-report.json)和[账号动作记录](../../.impeccable/review/batch-22-32/account-actions-report.json)。实际问题为分页名称、弹层提示对比度和历史面板外部点击；同时修正了检查脚本对 Element Plus 内部输入、原生选项及异步路由完成的定位与等待方式。
- [增量质量检查](../../.impeccable/review/batch-22-32/quality-checks.json) · [交付范围与基线核对](../../.impeccable/review/batch-22-32/verification.json)。机械设计检测输出 `[]`。

此前批次见 [16–18 页](ui-batch-16-18-acceptance.md)、[19–21 页](ui-batch-19-21-acceptance.md)；全项目进度和部署版本以 [HANDOFF](../../HANDOFF.md) 为准。
