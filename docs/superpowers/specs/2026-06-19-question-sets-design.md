# 套题集合 + 做题界面 + AI 替换 + 占位页 — 设计文档

- 日期：2026-06-19
- 范围：学科中心题库由「逐题列表」改为「按 PDF 套题集合」；新增/改造做题界面与浏览模式；替换 AI 渠道与模型为 gpt-5.5；开发学科详情下的三个占位页。
- 关键原则：复用现有结构、最小侵入、不做数据迁移。

---

## 1. 背景与现状

- 学科与题目无外键，靠「学科名 == 同名顶级分类名」软关联（`SubjectService.resolveSubjectCategoryIds`）。
- 每个 PDF 导入对应一条 `DocumentImportTask`（含 `fileName`、`fileUrl`、`subjectId`、`importType`、`status`）。
- 发布时 `PublishImportService` 把每道题的 `Question.sourceFileUrl` 写为 `task.fileUrl`，因此同一 PDF 的题目共享同一个 `sourceFileUrl`。
- 现状 `GET /api/subjects/{id}/questions` 返回学科全部题目（拍平），前端 `SubjectQuestionsView` 逐题展示。
- 练习入口走 `practiceStore.start`（随机抽题）→ `/practice`（`PracticeView`，ExamLayout）。
- AI 走中转站 `muyuan.do` + `claude-opus-4-8`，`AiClient` 流式调用，硬编码 `temperature=0.3`、`max_tokens=16384`。

## 2. 核心建模决策（已确认）

**一套题 = 一个 `status=PUBLISHED` 且 `importType=QUESTION_BANK` 的 `DocumentImportTask`。**

- 对外标识：`taskId`（套题 id）。
- 题目归属键：`Question.sourceFileUrl == task.fileUrl`（与 `taskId` 1:1，文件名 UUID 化不会碰撞）。
- 套题的题目列表**完全由 `sourceFileUrl` 定义**，与 category 解耦。
- 不新增实体、不新增列、不做数据迁移；已导入 PDF 立即生效。

**手工/Excel 题目入套题（已确认）**：admin 新增题目或 Excel 导入时**必须选择一个套题**，后端据所选 `taskId` 取 `task.fileUrl` 写入新题 `sourceFileUrl`，并把该题 `categoryId` 对齐到套题所属学科的同名顶级分类，保证学科题目数统计一致。

**占位页深度（已确认）**：学科内维度——随机练习=本学科随机抽题；错题本/学习记录=只看本学科数据（后端按学科 category 集合过滤）。

## 3. 后端设计

### 3.1 套题集合接口（新增，复用导入任务）

新增 `QuestionSetController`（或并入 `SubjectController`，建议独立）：

- `GET /api/subjects/{id}/question-sets` → `List<QuestionSetVO>`
  - 数据源：`DocumentImportTaskRepository` 查 `subjectId=id AND importType=QUESTION_BANK AND status=PUBLISHED`，按 `createdAt` 倒序。
  - `QuestionSetVO { Long taskId; String name; /*=fileName*/ Long questionCount; LocalDateTime createdAt; }`
  - `questionCount = questionRepository.countByStatusAndSourceFileUrl(1, task.fileUrl)`。
  - 学习者列表默认**过滤掉 questionCount=0** 的套题；admin 选择器接口可含 0 题套题。
- `GET /api/question-sets/{taskId}/questions?mode=practice|view` → `List<QuestionDetailVO>`
  - 取 task → 取 `fileUrl` → `questionService` 按 `sourceFileUrl` 取题。
  - `mode=practice`：不含答案/解析；`mode=view`：含答案/解析（浏览模式）。
  - task 不存在或非 PUBLISHED/QUESTION_BANK → `BusinessException(NOT_FOUND)`。

### 3.2 QuestionRepository 新增查询

```java
List<Question> findByStatusAndSourceFileUrlOrderByIdAsc(Integer status, String sourceFileUrl);
long countByStatusAndSourceFileUrl(Integer status, String sourceFileUrl);
```

### 3.3 QuestionService 重构 + 新增

- 抽出私有助手 `buildDetails(Long userId, List<Question> questions, boolean includeAnswers)`，统一构建 `QuestionDetailVO`（含选项批量、收藏批量、分类名批量）。
- 现有 `detailsByCategories` 改为调用 `buildDetails(..., true)`（行为不变）。
- 新增 `detailsBySourceFileUrl(Long userId, String fileUrl, boolean includeAnswers)`：
  - `questionRepository.findByStatusAndSourceFileUrlOrderByIdAsc(1, fileUrl)` → `buildDetails`。

### 3.4 学科随机练习接口（占位页：随机练习）

- `GET /api/subjects/{id}/random?count=&types=` → `List<QuestionDetailVO>`（practice 模式）。
- `QuestionService` 抽出 `randomByCategories(userId, Set<Long> categoryIds, typesCsv, count)`，现有 `random(...)` 改为先 `resolveCategoryIds` 再委托它（行为不变）。
- `SubjectService` 复用 `resolveSubjectCategoryIds(subject)` 得到完整 category 集合（顶级 + 全部章节子分类），直接调 `randomByCategories(userId, 集合, types, count)`，避免二次解析与「单一 id」歧义。
  - 学科无对应分类（空题库）→ 集合为空 → 返回空列表，前端提示。

### 3.5 学科维度错题本 / 学习记录（占位页）

- `GET /api/study/wrong-questions` 与 `GET /api/study/records` 增加**可选 `subjectId`** 查询参数。
- `StudyService` 传入 `subjectId` 时：解析学科 categoryIds → 该集合下的 questionId 集合 → 过滤错题/记录。
  - 实现方式：新增按 `(userId, questionId∈集合)` 过滤的 repository 查询（分页）。
  - `subjectId` 为空时行为与现状完全一致（全局），保证向后兼容。

### 3.6 admin 套题归属（已确认）

- create / Excel 导入入参新增 `taskId`（套题 id，必填）。
- `AdminQuestionService`：
  - 据 `taskId` 取 `DocumentImportTask`（校验 PUBLISHED + QUESTION_BANK），取 `fileUrl` 写入 `question.sourceFileUrl`。
  - 把 `question.categoryId` 对齐到 `task.subjectId` 对应学科的同名顶级分类（沿用发布期 find-or-create 逻辑），保持统计一致。
  - Excel 批量导入：整批归入所选同一套题。
- admin 套题选择数据：复用 3.1 接口（按学科分组在前端组织），或新增 `GET /api/admin/question-sets`（含 0 题套题）。

### 3.7 AI 渠道与模型替换（gpt-5.5）

- `application.yml` `app.ai`：
  - `base-url: https://anyrouter.top`（`AiClient` 仍拼 `/v1/chat/completions`，最终端点 `https://anyrouter.top/v1/chat/completions`）。
  - `api-key: sk-ZPEl7gmU9bcOSIvHZPwz3dkqVnOcJrJdyzyPNK3llLfMeQUz`
  - `model: gpt-5.5`
- `ChatCompletionRequest`：
  - 新增 `@JsonProperty("max_completion_tokens") private Integer maxCompletionTokens;`
  - 类加 `@JsonInclude(JsonInclude.Include.NON_NULL)`，使被弃用的 `max_tokens`（不再赋值）不以 `null` 形式发送。
- `AiClient.chatCompletion`：
  - `temperature(1.0)`（gpt-5 系列仅支持默认 1；原 0.3 会被拒）。
  - 不再 `.maxTokens(...)`，改 `.maxCompletionTokens(16384)`。
  - 保留 `stream(true)` 与 `response_format=json_object`。
- 验证：实现后实跑一次「练习页 AI 解析」与一次「文档 AI 抽取」，确认渠道/模型接受参数；若被拒按报错回退（如去掉 temperature、调整 token 上限）。
- `.env` 未定义 `AI_*`，仅改 `application.yml` 默认值即可生效。

## 4. 前端设计

### 4.1 题库页改造：套题卡片网格（`SubjectQuestionsView`）

- 由逐题列表改为套题卡片网格。每卡：PDF 名（`fileName`）、题目数、导入时间。
- 两个操作：
  - 「开始做题」→ `practiceStore.startSet(taskId, name)` → `router.push('/practice')`。
  - 「查看答案」→ `router.push('/subjects/:subjectId/sets/:taskId')`。
- 空态：保留「去上传题库」（带 `subjectId` + `importType=QUESTION_BANK`）。
- 保留页头「上传题库」按钮与学科统计。

### 4.2 套题浏览页（新增 `SubjectSetBrowseView`）

- 路由：`/subjects/:subjectId/sets/:taskId`，name `subject-set-browse`，挂在 `SubjectDetailView` children；侧栏「题库」保持高亮（参照 resource-detail 处理）。
- 内容：调 `getSetQuestions(taskId, 'view')`，**移植当前 `SubjectQuestionsView` 的逐题 + 答案/解析 + AI 解析渲染**（含已有 AI 面板 📚/📝/💡）。
- 顶部含返回套题列表入口与「开始做题」入口。

### 4.3 做题界面改造（`PracticeView`，复用）

- `practiceStore` 新增：
  ```ts
  async startSet(taskId: number, title: string) // 拉取整套题 → session，source={ setId: taskId }
  ```
  `PracticeSession.source` 类型扩展为 `{ categoryId?; types?; count?; setId?; subjectId? } | null`。
- 底部导航行改为三按钮：`[上一题] [保存答案] [下一题]`。
  - 「保存答案」= 调 `submitAt(currentIndex)`（保存即判分）；保存与翻页解耦。
  - 「下一题」最后一题禁用/隐藏；不再兼任保存。
- **AI 解析随时可用**：去掉 `v-if="answerState.submitted"` 门槛。
  - 触发参数 `userAnswer`：有草稿/已提交答案则用之，否则用 `'查看解析'` 兜底（与 `SubjectQuestionsView` 既有行为一致）。
  - `whyWrong` 段在未判错时不显示（现有逻辑已处理）。
- 保留顶栏「交卷」→ `ResultView` 成绩单。
- `onMounted` 无 session 的回退路径由 `/bank` 改为 `/subjects`（顺手清理废弃路由引用）。

### 4.4 结果页（`ResultView`）

- 「再练一组」支持 `source.setId`：有 `setId` → `startSet`；否则沿用 `start({categoryId,types,count})`。

### 4.5 API 封装（`api/subject.ts` / `api/question.ts`）

- `getSubjectSets(subjectId): Promise<QuestionSetVO[]>`
- `getSetQuestions(taskId, mode): Promise<QuestionDetailVO[]>`
- `getSubjectRandom(subjectId, { count, types })`（随机练习）
- `getWrongQuestions` / `getRecords` 增加可选 `subjectId` 透传。
- 新增类型 `QuestionSetVO { taskId; name; questionCount; createdAt }`。

### 4.6 三个占位页开发（用 frontend-design + ui-ux-pro-max）

- `SubjectPracticeView`（随机练习）：题量/题型选择 → `getSubjectRandom` 灌 session → `/practice`。
- `SubjectWrongBookView`（错题本）：移植 `WrongBookView` 交互，调用带 `subjectId` 的错题接口；「重做」走 `startSingle`。
- `SubjectRecordsView`（学习记录）：移植 `RecordsView` 交互，调用带 `subjectId` 的记录接口。
- 三页通过 `inject('subjectInfo')` 取学科上下文，视觉与既有学科子页一致。

### 4.7 admin 套题选择器（`AdminQuestionsView`）

- 新增/编辑表单与 Excel 导入处增加「套题」选择控件（按学科分组展示套题），提交带 `taskId`。
- 选择控件数据来自 admin 套题接口（含 0 题套题）。

## 5. 路由变更

- 新增 `/subjects/:subjectId/sets/:taskId`（`subject-set-browse`）。
- `SubjectDetailView` 侧栏「题库」高亮逻辑扩展：`subject-set-browse` 也归「题库」。
- 其余复用既有 `/practice`、`/subjects/:id/practice|wrong-book|records`。

## 6. 测试与验证

- 后端：`QuestionService.detailsBySourceFileUrl`、套题接口、学科随机、subjectId 过滤的单元/切片测试（TDD）。
- AI：替换后实跑「练习页 AI 解析」+「文档 AI 抽取」各一次，确认 gpt-5.5 参数被接受。
- 前端：Playwright 走通 题库→选套题→开始做题→保存→AI解析(随时)→交卷→成绩单；查看答案浏览；三个占位页可用；admin 新增题目选套题。

## 7. 子 Agent 编排（一次最多 2 个）

前后端有依赖（前端依赖后端接口），大体顺序：

1. 后端批次（≤2 并行）：A=套题接口+QuestionService 重构+Repository；B=AI 替换+admin 套题归属+学科随机/subjectId 过滤。
2. 前端批次（≤2 并行，待后端接口就绪）：C=题库套题卡片+浏览页+做题界面改造+API+store；D=三个占位页+admin 套题选择器（用 frontend-design / ui-ux-pro-max）。

明细步骤、文件级改动与验收标准在随后的实现计划（writing-plans）中给出。

## 8. 非目标 / YAGNI

- 不新增 QuestionSet 实体、不做数据迁移、不改 `Question` 表结构。
- 不实现套题改名/手工组卷（超出当前需求）。
- 不接入 `DocumentChunk`/RAG。
- 不改动判分、错题本事件链、鉴权等既有机制。

## 9. 风险

- gpt-5.5 参数兼容（temperature / token 字段）——已设合适默认，仍需实跑确认（§3.7）。
- 套题归属依赖 `sourceFileUrl` 字符串匹配——UUID 化文件名可保证唯一；admin 归属时显式写入。
- subjectId 维度过滤需解析 category 集合，注意空题库学科的空集合处理。
