# 学科 AI 助教 RAG 检索补全与学科隔离加固改造记录

- **日期**：2026-11-23
- **涉及范围**：学科 AI 助教检索层（`assistant/retrieve`）、会话与附件服务（`assistant/service` & `controller`）、文档切片入库与删除清理（`document`、`resource`、`questionset`）、学科分类同步（`subject`）、文件存储（`file`）、数据库迁移（`V14_18`）及前端附件上传对齐。
- **状态**：代码实现、后端 108 项单元测试及前端类型检查/单元测试已完成并通过；真实 MySQL 8 / Redis 7 集成测试（`FlywayMigrationIntegrationTest`、`FulltextRetrieverIntegrationTest`）已编写并编译通过，待本地或 CI 启动数据库容器后补跑闭环。

---

## 1. 改造背景与待解决问题

此前对后端学科 AI 助教的检索与隔离实现进行了全链路排查，发现 3 处检索盲区与 2 类隔离/上下文边界隐患：

| 编号 | 类别 | 原问题 | 实际后果 |
| :--- | :--- | :--- | :--- |
| **G-01** | 检索盲区 | `DocumentImportService` 仅对超过 `12000` 字符的文档落库 `document_chunk` | ≤12000 字的短讲义无法检索原文细节，AI 摘要遗漏的内容彻底搜不到 |
| **G-02** | 检索盲区 | `learning_resource_block` 全文索引仅覆盖 `(title, summary)`，且不拼装 `content_markdown`、`worked_examples_json`；`question` 未索引/未拼装 `question_option` | 富文本原理解析与典型例题搜不到也看不到；选择题仅传「答案 B」而无选项正文，无法针对选项答疑 |
| **G-03** | 数据泄露与残留 | `FulltextRetriever` 查询 `document_chunk` 未过滤 `t.status = 'PUBLISHED'`，且删除学习资源/套题时未清理孤儿 `document_chunk` | 待审核、被驳回、抽取失败或已被管理员删除的资料切片仍可被同学科其他用户检索引用 |
| **I-01** | 隔离边界 | `FulltextRetriever` 题库归属仍使用旧版 `root.name = s.name` 字符串匹配，未切到 V14.13 的 `category.subject_id` 与套题 `source_stored_file_id`；历史学科改名也不更新未绑定根分类 | 历史同名学科或公共旧分类可能跨学科串题；历史学科改名或自选分类套题在 AI 助教里漏检 |
| **I-02** | 上下文边界 | `AssistantService` 直接采信前端透传的 `request.history`、系统提示词未注入当前学科名、未校验学科启停状态；临时附件不绑定 `subjectId` 且权限错误被吞入提示词 | 接口层可传入跨学科/伪造历史上下文；多义词在零命中时易答偏；跨学科复用临时附件无显式拒绝 |

---

## 2. 文档与代码目录结构设计

本次改造按模块职责分层落地，整体目录结构如下：

```text
Learning/
├── docs/
│   └── 学科AI助教RAG检索与隔离改造记录.md               # 本文档：问题分析、设计方案、变更与验证记录
├── src/main/resources/db/migration/
│   └── V14_18__rag_fulltext_and_isolation.sql            # 增量迁移（严守 V15 预留纪律）：富文本/选项全文索引、stored_file.subject_id、短文档切片回填
├── src/main/java/com/example/learning/
│   ├── assistant/
│   │   ├── controller/
│   │   │   └── AssistantAttachmentController.java        # 新增可选 subjectId 参数，上传时绑定学科
│   │   ├── dto/
│   │   │   └── AskRequest.java                           # 保留 history 兼容反序列化并标明已由服务端会话接管
│   │   ├── retrieve/
│   │   │   └── FulltextRetriever.java                    # 三路全文候选检索 + 批量水合（富文本/选项）+ 关键词窗口摘录 + 严格学科隔离
│   │   └── service/
│   │       ├── AssistantAttachmentService.java           # 校验启用学科绑定；跨学科/越权附件显式抛 FORBIDDEN，禁止静默降级
│   │       └── AssistantService.java                     # 校验启用学科；注入学科名到提示词/查询改写；改用服务端持久化会话历史
│   ├── document/service/
│   │   └── DocumentImportService.java                    # 无论长短均落库 document_chunk；短文档仍走单次 AI 抽取
│   ├── file/
│   │   ├── entity/StoredFile.java                        # 新增可空 subjectId 映射
│   │   └── service/StoredFileService.java                # uploadAssistantAttachment 支持绑定 subjectId
│   ├── questionset/service/
│   │   └── QuestionSetService.java                       # deleteSet 同步删除 task 关联的 document_chunk
│   ├── resource/
│   │   ├── repository/LearningResourceRepository.java    # 新增 existsByTaskId
│   │   └── service/LearningResourceService.java          # deleteResource 在无剩余资源引用同任务时清理孤儿 document_chunk
│   └── subject/service/
│       ├── SubjectCatalogService.java                    # rename 时同步改名并绑定唯一无歧义的历史根分类（及无重名子分类）
│       └── SubjectService.java                           # resolveSubjectCategoryIds 兼容已绑定根分类下的未绑定子分类
├── src/test/java/com/example/learning/
│   ├── assistant/
│   │   ├── retrieve/
│   │   │   ├── FulltextRetrieverTest.java                # 新增：SQL 隔离门禁、18 参数绑定、富文本/选项格式化、智能摘录单测
│   │   │   └── FulltextRetrieverIntegrationTest.java     # 新增：真实 MySQL 8 ngram 全文召回与跨学科隔离集成测试
│   │   └── service/
│   │       ├── AssistantAttachmentServiceTest.java       # 新增：附件学科绑定与跨学科显式拒绝单测
│   │       └── AssistantServiceTest.java                 # 更新/扩展：服务端历史、学科校验、提示词注入、跨学科拦截单测
│   ├── config/
│   │   └── FlywayMigrationIntegrationTest.java           # 更新：版本升级至 14.18，校验新索引、新列与短文档回填边界
│   ├── document/service/
│   │   └── DocumentImportServiceChunkTest.java           # 更新：验证短文档单次抽取同时落库切片
│   ├── questionset/service/
│   │   └── QuestionSetServiceTest.java                   # 扩展：验证删套题清理切片
│   └── resource/service/
│       └── LearningResourceServiceUpdateTest.java        # 扩展：验证删资源清理/保留孤儿切片
└── frontend/src/
    ├── api/assistant.ts                                  # uploadAssistantAttachment 增加可选 subjectId 参数
    └── views/subject/SubjectAssistantView.vue            # 上传附件时携带当前 subjectId.value
```

---

## 3. 核心改造细项

### 3.1 数据库迁移 `V14_18__rag_fulltext_and_isolation.sql`

严格核对磁盘已有脚本（最新为 `V14_17__resource_reading_bookmark.sql`，`V15` 保留用于历史清理），本次新增增量脚本 `V14_18`：

1. **扩展学习资源块全文索引**：删除 V3 的 `ft_block_text(title, summary)`，重建为 `ft_block_rich_text(title, summary, content_markdown, key_points_json, examples_json, worked_examples_json) WITH PARSER ngram`。
2. **新增选择题选项全文索引**：在 `question_option` 上创建 `ft_option_content(content) WITH PARSER ngram`。
3. **文件表增加可选学科归属**：`stored_file` 增加可空列 `subject_id BIGINT NULL` 与普通索引 `idx_stored_file_subject(subject_id)`（刻意不加 `ON DELETE RESTRICT` 外键，避免已过期临时附件阻塞管理员删除空学科）。
4. **存量已发布短文档切片回填**：对满足以下全部条件的存量导入任务回填 `chunk_index = 0` 的 `document_chunk`：
   - `status = 'PUBLISHED'` 且 `subject_id IS NOT NULL`；
   - `extracted_text` 非空且 `OCTET_LENGTH(TRIM(extracted_text)) <= 65000`（严格小于 `TEXT` 65535 字节上限，避免截断）；
   - 尚无 `document_chunk` 记录；
   - 关联的 `learning_resource` 仍为 `PUBLISHED`（或关联 `question` 仍有 `status = 1` 启用题目），确保已删资源和未过审任务绝不被回填。

### 3.2 三路检索重构与学科硬隔离（`FulltextRetriever`）

将原有“单次大 SQL 直接拼正文并按头部截断”重构为**“轻量化候选召回（仅传主键与得分） + 按 TopK（≤6）批量水合正文 + 关键词智能开窗摘录”**：

1. **`BLOCK` 分支**：
   - 使用 `ft_block_rich_text` 检索 6 个文本列；
   - 批量水合后按清晰 Markdown 结构拼装：`标题` → `摘要` → `【核心要点】` → `【原理解析】` → `【典型例题】`（无典型例题时回退 `【示例】`）。
2. **`CHUNK` 分支（双门禁防泄露）**：
   - 强制 `t.subject_id = ? AND t.status = 'PUBLISHED'`；
   - 二次 `EXISTS` 校验：学习资源类要求存在 `r.task_id = t.id AND r.subject_id = ? AND r.status = 'PUBLISHED'`；题库类要求存在 `q.source_stored_file_id = t.stored_file_id AND q.status = 1`。
3. **`QUESTION` 分支（选项召回 + 三层隔离）**：
   - 内部对 `question(content, analysis)` 与 `question_option(content)` 两路纯全文索引命中结果按 `question_id` 合并累加得分（既利用索引又去重）；
   - 隔离规则：
     - **硬排除**：先通过 `NOT EXISTS` 排除归属其他学科已发布套题（`other_t.subject_id <> ?`）的题目；
     - **三路允许**：① 当前学科已发布套题（`own_t.subject_id = ?`，修复自选分类套题隐身）；② 当前学科 `category.subject_id = ?` 及其子分类；③ 仅当学科无 ID 绑定根分类、学科名无重名歧义、且历史未绑定根分类唯一时，才兼容按名称匹配 `root.subject_id IS NULL` 分类树；
   - 批量水合时加载 `question_option`，为选择题拼入 `【选项】A. ... B. ...`，大题/判断题无选项时自动省略。
4. **关键词智能开窗摘录（`excerptAroundMatch`）**：
   - 单片段上限由 `1200` 放宽至 `1800` 字符；
   - 若命中关键词落在前 `maxChars - 220` 之后，保留板块首行标题并围绕命中位置开窗摘录，避免精讲正文或长切片的关键段落在头部截断时丢失。

### 3.3 短文档切片落库、删除清理与历史学科改名

- **`DocumentImportService.aiExtract`**：无论文本是否超过 `SINGLE_SHOT_LIMIT (12000)`，统一先调用 `persistChunks(task.getId(), text)` 落库 `document_chunk`（先清旧切片保持重试幂等）；≤12000 字短文档仍保持单次 AI 抽取，不增加额外 LLM 调用成本。
- **`LearningResourceService.deleteResource`**：删除资源与板块后，若已无其他 `learning_resource` 引用该 `taskId`，同步调用 `chunkRepository.deleteByTaskId(taskId)` 清理孤儿切片（保留原有 5/7/8 参构造兼容历史测试）。
- **`QuestionSetService.deleteSet`**：删除套题任务时同步调用 `chunkRepository.deleteByTaskId(taskId)`（保留原有 4 参构造兼容历史测试）。
- **`SubjectCatalogService.rename` & `SubjectService.resolveSubjectCategoryIds`**：历史学科改名时，若尚无 `subject_id` 绑定根分类且旧名唯一对应单个未绑定历史根分类，则同步改名并绑定 `subject_id`（并在子分类无重名冲突时顺带绑定子分类）；`SubjectService` 同步补齐读取已绑定根分类下未绑定子分类的能力，保证题库页与 RAG 检索口径一致。

### 3.4 对话上下文、学科身份与附件隔离加固

- **`AssistantService.doAsk`**：
  - 校验 `subjectId` 对应学科存在且为启用态（`status = 1`），否则直接返回 SSE `error` 事件，不创建空会话也不调用 AI；
  - 将附件上下文解析前移至创建会话之前，跨学科/越权附件立即通过 SSE `error` 显式失败；
  - 多轮对话历史（最多 3 轮）完全改为由服务端基于已校验归属（`userId` + `subjectId`）的 `sessionId` 从 `rag_qa_log` 读取并反转为时间正序；新建会话或跨学科 `sessionId` 回退为新会话时历史为空，彻底忽略客户端透传的 `request.history`；
  - 在查询改写提示词与主回答系统提示词中均注入当前学科名称，锚定术语口径与超纲提醒。
- **`AssistantAttachmentController` / `AssistantAttachmentService` / `StoredFileService` + 前端**：
  - `POST /api/assistant/attachments` 新增可选表单字段 `subjectId`，上传时校验学科启用并写入 `stored_file.subject_id`；
  - `buildContext(userId, subjectId, attachments)` 对 `stored.subjectId != null && !stored.subjectId.equals(subjectId)` 显式抛出 `BusinessException(ErrorCode.FORBIDDEN, "附件不属于当前学科")`，不再吞入提示词；权限/非法引用校验同样显式失败，仅文件解析 IO 异常保留提示词降级说明；
  - 前端 `uploadAssistantAttachment(file, subjectId)` 与 `SubjectAssistantView.vue` 已同步透传当前 `subjectId.value`。

---

## 4. API 与数据兼容性说明

| 接口 / 数据项 | 兼容策略 | 说明 |
| :--- | :--- | :--- |
| `POST /api/subjects/{subjectId}/assistant/ask` | **完全向后兼容** | 请求体仍接受 `history` 字段（避免旧客户端 400），但服务端已忽略该字段并改用持久化会话日志 |
| `POST /api/assistant/attachments` | **完全向后兼容** | 新增可选参数 `subjectId`；历史 `subject_id IS NULL` 的临时附件仍按原 `ownerUserId + purpose` 放行 |
| SSE `sources` 载荷（`Snippet`） | **完全向后兼容** | 字段集合不变（`sourceType / sourceId / resourceId / title / text / score`），仅 `text` 内容更丰富且带选项/精讲 |
| 存量未重名历史学科 | **平滑兼容** | `FulltextRetriever` 与 `SubjectCatalogService.rename` 自动兼容并在改名时收口绑定 `subject_id` |

---

## 5. 三项体验检查

1. **① 用户体验**：
   - 短文档、富文本精讲、典型例题与选择题选项全部可被助教准确召回并引用，不再出现“讲义里明明写了却搜不到”或“选择题不知 B 选项内容”的断层；
   - 助教明确知道当前所处学科，术语口径更精准，未审核/被驳回/已删资料不再污染回答。
2. **② 开发体验**：
   - `FulltextRetriever` 将候选召回与水合拆分为清晰阶段，所有服务新增依赖均保留兼容构造器，既有测试零破坏；
   - 迁移版本号严格承接 `V14_17` → `V14_18`，遵守 `V15` 预留纪律与防静默降级约束。
3. **③ AI Agent 使用体验**：
   - 关键约束（18 个 SQL 参数位置、隔离门禁、服务端历史源、V14.18 回填口径）均有独立单测和真实 MySQL 集成测试作为可执行规格；
   - 本文档集中记录目录结构、改造对照与未执行的真实依赖门禁，便于后续 Agent 直接衔接验证。

---

## 6. 验证记录与待补齐门禁

### 6.1 本次已执行并通过的验证

- **后端定向单元测试（15 类，共 108 项，0 失败 / 0 错误 / 0 跳过）**：
  - `AssistantServiceTest`（26）、`AssistantAttachmentServiceTest`（4）、`FulltextRetrieverTest`（6）
  - `DocumentImportServiceChunkTest`（8）、`DocumentImportServiceStateTest`（19）、`RichLearningResourcePipelineTest`（2）、`DocumentUploadControllerTest`（1）
  - `LearningResourceServiceUpdateTest`（13）、`ResourceReadingServiceTest`（4）、`QuestionSetServiceTest`（11）
  - `FileAccessAuthorizerTest`（3）、`StoredFileServiceMalwarePolicyTest`（2）、`FileControllerSubjectCoverTest`（2）
  - `SubjectServiceCoverTest`（5）、`AdminWorkspaceAndCategoryTest`（2）
- **后端编译校验**：`./gradlew compileJava compileTestJava` 通过（含 `FlywayMigrationIntegrationTest` 与 `FulltextRetrieverIntegrationTest`）。
- **前端类型检查与单测**：`npx vue-tsc --noEmit` 通过；`npx vitest run src/tests/AI助教个人配置与选择器.spec.ts` 6/6 通过。

### 6.2 待执行真实依赖测试（环境门禁说明）

因当前宿主机 Docker / MySQL / Redis 服务处于停止状态，涉及真实 MySQL 8 `ngram` 全文索引、Flyway 迁移与事务的集成测试尚未在本次会话实跑。启动本地测试容器或 Docker 后，可执行以下命令完成最终闭环验证：

```bash
./gradlew test \
  --tests com.example.learning.config.FlywayMigrationIntegrationTest \
  --tests com.example.learning.assistant.retrieve.FulltextRetrieverIntegrationTest \
  --tests com.example.learning.subject.service.SubjectImportReviewIntegrationTest \
  --tests com.example.learning.subject.service.SubjectQuestionCountIntegrationTest
```

> 依据仓库《统一整改实施方案与维护机制》，在真实依赖集成测试实跑通过前，涉及迁移与全文索引的条目状态保持为 `READY_FOR_REVIEW`，不提前标记为最终关闭。
