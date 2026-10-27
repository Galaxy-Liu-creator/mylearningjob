# 13–15 页 UI 升级验收

日期：2026-10-27（Asia/Taipei）。实现进度：15 / 32。用户已要求提交当前版本并部署腾讯云服务器；下一批为 16 练习结果、17 导入预览、18 学科学习资源。

沿用前十二页的墨绿、浅青、白底、中文衬线正文标题、细分隔线与克制金铜点缀。偏好设置继续由 SettingsLayout 承载，练习和答案查看接入统一 LearningWorkspace / AppSidebar。页面大标题按学习总览、错题本的当前实现保留读屏语义，主体不重复显示。

2026-10-27 接续完成用户反馈的精简收尾：删除“答案查看 · 不记录作答”、设置页操作说明与本地保存说明、大题草稿说明，以及阅读预览末尾的鼓励文案；清理失效样式和 AI 区域的过时注释。表中截图均指向精简后的版本。

同日再次按用户反馈调整：直接打开运行中的学习总览、错题本对照，删除偏好设置的返回按钮；练习/答案采用同一 LearningPageHeader 隐藏标题机制，删除主体顶部大标题和重复返回题库入口，进度与操作并排。以当前前端为设计依据。最新直接实测截图：[学习总览对照](../../.impeccable/review/batch-13-15/heading-feedback/reference-dashboard.png) · [错题本对照](../../.impeccable/review/batch-13-15/heading-feedback/reference-wrong-book.png) · [偏好设置](../../.impeccable/review/batch-13-15/heading-feedback/preference-live.png) · [练习](../../.impeccable/review/batch-13-15/heading-feedback/practice-live.png) · [答案](../../.impeccable/review/batch-13-15/heading-feedback/answers-live.png)。

## ① 用户体验

| 页面 | 实现内容 | 截图 |
| --- | --- | --- |
| 13 偏好设置 | 三种主题、四档整站缩放、练习题数、答对自动跳题、每日目标与实时阅读预览；保留即时本机保存、全部分页 CSV 导出，导出失败显示重试入口 | [桌面](../../.impeccable/review/batch-13-15/heading-feedback/preference-1440.png) · [深色](../../.impeccable/review/batch-13-15/heading-feedback/preference-dark.png) · [缩放后实际滚动控件](../../.impeccable/review/batch-13-15/heading-feedback/preference-zoom200-controls.png) |
| 14 练习进行中 | 实际用时、保存进度、题目/答题卡双栏；四种题型、草稿、标记、保存判分、大题自评、AI 解析及交卷/退出；窄桌面和缩放时改为上下排列 | [桌面](../../.impeccable/review/batch-13-15/heading-feedback/practice-1440.png) · [深色](../../.impeccable/review/batch-13-15/heading-feedback/practice-dark.png) · [大题与 AI](../../.impeccable/review/batch-13-15/heading-feedback/practice-essay-ai.png) |
| 15 答案查看 | 与练习共用布局，突出正确选项、参考答案和解析；答案导航区分本次已查看/当前/未查看；可开始本套正式练习 | [桌面](../../.impeccable/review/batch-13-15/heading-feedback/answers-1440.png) · [深色](../../.impeccable/review/batch-13-15/heading-feedback/answers-dark.png) · [缩放](../../.impeccable/review/batch-13-15/heading-feedback/answers-zoom200.png) |

- 用时继续使用既有正计时；进度基于已保存题目，答案浏览进度仅计算本次实际访问过的题目。重进答案页面后从当前题重新计算本次浏览数。
- 参考答案模式保留原有只读状态，隐藏交卷、保存、自评与作答输入；切换为正式练习时由既有 Store 读取 practice 模式题目并创建空白作答。
- 保存、自评与开始练习的失败在页面保留恢复信息。交卷逐项检查 submitAllDrafts 的结果，部分保存失败时保留会话，重试只提交剩余草稿。
- AI 解析改为右侧区域内展开，窄窗口时置于题目下方；底部导航使用文档流，避免覆盖解析。简答输入保留纯文本作答，移除原来无实际操作的格式工具图标。
- 确认弹窗支持初始焦点、Tab/Shift+Tab 循环、Escape、关闭后焦点/滚动恢复、处理中取消保护与矮窗口内部滚动。

## ② 开发体验

- 复用既有 API、Pinia Store、QuestionTypeBadge、OptionItem、AppButton、CountdownTimer。选项样式仅在练习页面内覆盖，共享 OptionItem 的其他使用处保持原样。
- 本次改动共用 QuestionPalette 和 ConfirmModal：前者增加实际浏览标识与忙碌禁用，后者补齐焦点和滚动清理。新增五项弹窗回归测试。
- learning-feedback.css 将现有语义提示色扩展至本批页面；局部暗色文字和金色状态对比度已验证。
- 本批保存在工作区，后端、数据库、依赖、路由与业务 Store 沿用编辑前内容。逐文件摘要核对保留范围外修改。

## ③ AI Agent 使用体验

- 偏好设置：`data-testid="preference-page"`，主题、显示大小、题数和每日目标使用具名原生 radio；导出按钮有 `export-wrong` / `export-records` 标识。
- 练习：`data-testid="practice-page"`、`data-mode`、`data-question-id`、`data-state`；保存/加载错误使用 role=alert，进度具备可读值。
- 题目导航使用具名按钮、aria-current 与 data-question-index；方向键与六列网格一致。答案查看模式的浏览状态不会误显示为作答草稿。
- 弹窗通过 aria-labelledby 关联标题、aria-busy 反映处理中状态；焦点留在当前弹窗，可在结束后返回触发控件。

## 验证

- 最新页面顶部调整：66 项前端测试、Vue 类型/构建及 45 项浏览器检查通过；五种桌面窗口、六组明暗主题无障碍检查（0 项违规）通过。直接在应用内浏览器打开学习总览、错题本，并核对三个页面的语义 h1 为 1px 隐藏标题、无重复返回入口、无横向控件溢出。[浏览器记录](../../.impeccable/review/batch-13-15/heading-feedback/browser-checks.json) · [实时页面核对](../../.impeccable/review/batch-13-15/heading-feedback/live-checks.json) · [构建测试摘要](../../.impeccable/review/batch-13-15/heading-feedback/verification.json)。
- 接续收尾后重新执行：9 个测试文件、66 项测试，Vue 类型与生产构建通过；39 项浏览器检查通过，包括五种桌面窗口、六组明暗主题 axe-core（0 项违规）、偏好持久化、101 行跨页 CSV、四题型、保存失败重试、AI 与答案转练习。浏览器沿用隔离示例接口与外部字体替代环境。最新记录见 [浏览器检查](../../.impeccable/review/batch-13-15/cleanup/browser-checks.json)、[质量检查](../../.impeccable/review/batch-13-15/cleanup/quality-checks.json)、[构建测试摘要](../../.impeccable/review/batch-13-15/cleanup/verification.json)。首轮两项定位断言错误已在检查脚本中更正；页面实现无需额外修改，确认轮全部通过。
- 接续的增量检查：Git 工作区/暂存差异与预览脚本语法通过；独立 lint/typecheck 和可映射局部测试未配置，采用上述完整测试与 build 验证。机械设计检测输出 `[]`。
- Vitest：9 个文件、66 项测试通过，其中新增 5 项弹窗焦点与滚动恢复测试；Vue 类型检查和生产构建通过。
- 51 项浏览器检查通过；三页浅/深色及自评、答案大题、交卷失败弹窗共 9 组 axe-core WCAG 2 A/AA、2.1 AA 检查均为 0 项违规；无未捕获异常。
- 检查桌面 1024×768、1440×900、1920×1080、1024×600 及 720×450 CSS 缩放空间，无控件横向越界；支持减少动态效果。
- 验证主题与偏好刷新持久化、CSV 全部分页、导出失败、四题型、草稿恢复、保存/自评重试、AI 解析、交卷失败保留、退出选项、答案只读及转正式练习。
- 浏览器使用本机 Chrome 和隔离示例接口，不依赖真实账号或后端服务。全页截图在缩放空间对部分屏外控件绘制不全，额外保存 top / controls / export 三张实际滚动视口截图。
- 增量质量检查的工作区/暂存差异和局部测试通过；独立 lint、typecheck 任务未配置，类型检查由 build 执行。构建保留既有第三方 PURE 注释和包体积提示。
- 机械设计检测输出 `[]`。完整证据见 [浏览器记录](../../.impeccable/review/batch-13-15/browser-checks.json)、[增量质量检查](../../.impeccable/review/batch-13-15/quality-checks.json)和[截图目录](../../.impeccable/review/batch-13-15/)。

本机审批预览：[打开三个页面](http://127.0.0.1:5180/__ui-preview)。在项目根目录运行 `node .impeccable/preview/batch-13-15.mjs`，以当前前端源代码与隔离示例接口启动。脚本固定监听 `127.0.0.1:5180`，所有 API 请求均在预览中处理，范围之外的接口显式报错。该地址需要本机预览服务运行。
