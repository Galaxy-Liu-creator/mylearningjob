# 亮点批次实施计划：CI + SSE 流式 + SM-2 复习 + RAG 问答

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 按 spec `docs/superpowers/specs/2026-07-04-highlights-batch-design.md` 落地四个亮点：GitHub Actions CI、AI 回答 SSE 流式打字机、SM-2 间隔重复复习、RAG 学科知识库问答（全文检索版）。

**Architecture:** CI 先行做安全网；SSE 通道（AiClient 流式 → MVC Flux<ServerSentEvent> → 前端 fetch 流解析）是 AI 解析与 RAG 问答共用的地基；SM-2 独立成模块（review 包）挂接现有错题 Redis Stream；RAG 用 MySQL ngram 全文检索实现 `Retriever` 接口（中转站无 embeddings，已实测）。

**Tech Stack:** Spring Boot 4.1 / Java 21 / Reactor Flux（仅出站流）/ Flyway V2-V3 / MySQL ngram FULLTEXT；Vue 3.5 + TS + marked + dompurify；GitHub Actions（mysql:8 + redis:7 services）。

## Global Constraints

- 分支 `feat/question-sets`，逐任务提交，`git add <精确路径>`，严禁 `git add -A`。
- 每个任务收尾跑 `./gradlew test`（涉后端）/ `cd frontend && npm run build`（涉前端），绿了才提交。
- 现有行为保持：AiClient 聚合方法 `chatCompletion` 不改签名；导入/抽取链路不受影响。
- AI 集成测试保持 `@Disabled`；CI 不需要 AI_API_KEY。
- 中转站无 `/v1/embeddings`（实测 Invalid URL），检索一律走 MySQL ngram FULLTEXT。
- 关键实体现状：`QuestionAiExplanation(questionId,userAnswer,correctAnswer,explanation,modelName)`；旧端点 `POST /questions/{id}/ai-explanation` 返回结构化 VO，本计划将其替换为流式端点。

---

### Task 1: GitHub Actions CI

**Files:**
- Create: `.github/workflows/ci.yml`
- Modify: `README.md`（标题下加徽章）

- [x] **Step 1: 写 workflow**

```yaml
name: CI

on:
  push:
    branches: ['**']
  pull_request:

jobs:
  backend:
    runs-on: ubuntu-latest
    services:
      mysql:
        image: mysql:8.0
        env:
          MYSQL_ROOT_PASSWORD: root
        ports: ['3306:3306']
        options: >-
          --health-cmd="mysqladmin ping -h localhost -proot"
          --health-interval=10s --health-timeout=5s --health-retries=10
      redis:
        image: redis:7
        ports: ['6379:6379']
        options: >-
          --health-cmd="redis-cli ping"
          --health-interval=10s --health-timeout=5s --health-retries=10
    env:
      DB_PASSWORD: root
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: '21' }
      - uses: gradle/actions/setup-gradle@v4
      - name: Run backend tests
        run: ./gradlew test

  frontend:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-node@v4
        with: { node-version: '20', cache: npm, cache-dependency-path: frontend/package-lock.json }
      - name: Build frontend
        run: cd frontend && npm ci && npm run build
```

说明：无 `.env` 时 spring-dotenv 静默跳过（ignoreIfMissing 默认真），`DB_PASSWORD` 走 job env；`createDatabaseIfNotExist=true` 自动建库，Flyway 在空库执行全部迁移，contextLoads 即真库验证。

- [x] **Step 2: README 徽章**：H1 下一行加 `![CI](https://github.com/Galaxy-Liu-creator/mylearningjob/actions/workflows/ci.yml/badge.svg?branch=feat/question-sets)`
- [x] **Step 3: 提交并推送，`gh run watch` 或轮询 `gh run list` 确认两 job 绿**（若 gh 不可用，推送后在汇报中注明需网页确认）

```bash
git add .github/workflows/ci.yml README.md
git commit -m "ci: GitHub Actions 双job(后端真库全量测试/前端构建)+徽章"
git push
```

### Task 2: AiClient 流式方法（SSE 地基）

**Files:**
- Modify: `src/main/java/com/example/learning/ai/client/AiClient.java`
- Test: `src/test/java/com/example/learning/ai/client/AiClientStreamTest.java`

**Interfaces:**
- Produces: `Flux<String> chatCompletionStream(String systemPrompt, String userPrompt)` —— 逐 delta 文本流，过滤控制帧与 [DONE]，错误转 RuntimeException。

- [x] **Step 1: 抽公共请求构造 + 新增流式方法**（在 `chatCompletion` 旁）

```java
    /** 流式调用：逐 delta 发射内容片段（不聚合），供 SSE 透传给前端 */
    public Flux<String> chatCompletionStream(String systemPrompt, String userPrompt) {
        ChatCompletionRequest request = buildRequest(systemPrompt, userPrompt, false);
        log.debug("调用AI API(stream-passthrough), model={}", aiProperties.getModel());
        return aiWebClient.post()
                .uri("/v1/chat/completions")
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(request)
                .retrieve()
                .bodyToFlux(String.class)
                .timeout(Duration.ofMillis(aiProperties.getTimeout()))
                .filter(data -> data != null && !data.isBlank() && !"[DONE]".equals(data.trim()))
                .mapNotNull(this::extractDelta)
                .filter(s -> !s.isEmpty())
                .onErrorMap(e -> new RuntimeException("AI服务调用失败: " + e.getMessage(), e));
    }

    /** 从 SSE chunk 提取增量文本；控制帧返回 null */
    private String extractDelta(String data) { /* 复用 appendDelta 的解析逻辑，返回 String 而非累加 */ }
```

同时把 `chatCompletion` 里的请求构造重构为私有 `buildRequest(systemPrompt, userPrompt, jsonMode)`，`appendDelta` 改为基于 `extractDelta` 实现（DRY）。

- [x] **Step 2: 单测**：`extractDelta` 场景（delta.content / message.content / usage 控制帧 / 非法 JSON→null 不抛）；`chatCompletionStream` 用 MockWebServer 或直接测 `extractDelta`（简化：仅测解析函数，Flux 组装靠 Task 3 端点测试覆盖）。
- [x] **Step 3: `./gradlew test` 绿后提交** `feat(ai): AiClient 流式透传方法`

### Task 3: AI 解析流式化（后端）

**Files:**
- Modify: `src/main/java/com/example/learning/ai/service/AiExtractionService.java`（`explainAnswer` 改产 Markdown）
- Modify: `src/main/java/com/example/learning/question/service/QuestionAiExplanationService.java`
- Modify: `src/main/java/com/example/learning/question/controller/QuestionController.java`
- Delete: `src/main/java/com/example/learning/ai/dto/AnswerExplanationResult.java` 及 ExplanationVO 相关（查引用后清理）
- Test: 重写 `QuestionAiExplanationServiceTest`、更新 `QuestionAiExplanationServiceIntegrationTest`

**Interfaces:**
- Produces: `Flux<ServerSentEvent<String>> streamExplanation(Long questionId, String userAnswer)`；SSE 事件：`event:cached data:<全文>` 或 `event:delta data:<片段>`×n + `event:done data:`；REST `POST /api/questions/{id}/ai-explanation/stream`（produces text/event-stream，body `{userAnswer}`）。

- [x] **Step 1**: `AiExtractionService` 新增 `String buildExplanationPrompts(...)`→改为两个方法 `explanationSystemPrompt()`（要求输出分节 Markdown：`## 考查知识点/## 解题步骤/## 错因分析(答对省略)/## 正确答案/## 举一反三`，禁止代码围栏）与 `explanationUserPrompt(content, options, userAnswer, correctAnswer)`（沿用现有拼接）。删除旧 `explainAnswer`。
- [x] **Step 2**: `QuestionAiExplanationService.streamExplanation`：

```java
    public Flux<ServerSentEvent<String>> streamExplanation(Long questionId, String userAnswer) {
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.QUESTION_NOT_FOUND));
        Optional<QuestionAiExplanation> cached =
                explanationRepository.findByQuestionIdAndUserAnswer(questionId, userAnswer);
        // 旧 JSON 缓存（首字符 {）视为未命中，重新生成覆盖
        if (cached.isPresent() && !cached.get().getExplanation().trim().startsWith("{")) {
            return Flux.just(sse("cached", cached.get().getExplanation()), sse("done", ""));
        }
        StringBuilder full = new StringBuilder();
        return aiClient.chatCompletionStream(
                        aiExtractionService.explanationSystemPrompt(),
                        aiExtractionService.explanationUserPrompt(question.getContent(),
                                buildOptionsText(question), userAnswer, question.getAnswer()))
                .doOnNext(full::append)
                .map(delta -> sse("delta", delta))
                .concatWith(Mono.fromCallable(() -> {
                    saveExplanation(question, userAnswer, cached.orElse(null), full.toString());
                    return sse("done", "");
                }))
                .onErrorResume(e -> Flux.just(sse("error", e.getMessage())));
    }
```

`saveExplanation` 落库（复用旧实体字段，`explanation` 存 Markdown；命中旧 JSON 行则更新该行）；`sse(event,data)` 私有工厂。注入 `AiClient`。删除 `getExplanation/generateExplanation/parseExplanation`。
- [x] **Step 3**: Controller：删除旧 `POST /questions/{id}/ai-explanation` 与 ExplanationVO，新增：

```java
    @PostMapping(value = "/questions/{id}/ai-explanation/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> streamAiExplanation(@PathVariable Long id,
            @Valid @RequestBody AiExplanationRequest request) {
        return aiExplanationService.streamExplanation(id, request.userAnswer());
    }
```

- [x] **Step 4**: 重写 `QuestionAiExplanationServiceTest`（StepVerifier：缓存命中两事件、旧 JSON 缓存触发重新生成、delta 流+落库、题目不存在抛异常、AI 错误→error 事件）；集成测试改为聚合 `streamExplanation` 的 delta 拼接非空断言（保持 @Disabled）。
- [x] **Step 5**: 全量测试绿，提交 `feat(ai): AI 解析改流式 Markdown(SSE), 缓存兼容旧 JSON 行`

### Task 4: 前端流式渲染与接入

**Files:**
- Create: `frontend/src/composables/useSseStream.ts`、`frontend/src/components/MarkdownStream.vue`、`frontend/src/components/AiExplanationStream.vue`
- Modify: `frontend/src/api/question.ts`（删 getAiExplanation/AiExplanationVO）、`frontend/src/views/practice/PracticeView.vue`、`frontend/src/views/subject/SubjectSetBrowseView.vue`、`frontend/package.json`

- [x] **Step 1**: `npm i marked dompurify && npm i -D @types/dompurify`
- [x] **Step 2**: `useSseStream(url, body)`：fetch POST + `Authorization: Bearer`，ReadableStream 逐行解析 `event:`/`data:`，按事件回调 `{ onCached, onDelta, onDone, onError }`，返回 `{ start, abort, streaming }`；`data:` 多行合并、`\n\n` 分帧；组件卸载 abort。
- [x] **Step 3**: `MarkdownStream.vue`：props `{ text, streaming }`，`marked.parse`+`DOMPurify.sanitize` 渲染，流式中尾部 CSS 光标动画。
- [x] **Step 4**: `AiExplanationStream.vue`：props `{ questionId, userAnswer }`，内部管理文本累积与状态，暴露展开即请求；替换 PracticeView 与 SubjectSetBrowseView 的 explanation-panel 区块及其取数逻辑（删 `explanations` Map/AiExplanationVO 依赖，保留展开/收起交互）。
- [x] **Step 5**: `npm run build` 绿，提交 `feat(fe): AI 解析流式打字机(useSseStream+Markdown 渲染)`

### Task 5: SM-2 数据与算法（TDD）

**Files:**
- Create: `src/main/resources/db/migration/V2__review_card.sql`、`review/entity/ReviewCard.java`、`review/repository/ReviewCardRepository.java`、`review/service/Sm2.java`、`review/service/ReviewService.java`
- Test: `review/service/Sm2Test.java`、`review/service/ReviewServiceTest.java`

**Interfaces:**
- Produces: `Sm2.Result apply(double ef, int intervalDays, int repetition, int quality)`（record Result(ef,intervalDays,repetition)）；`ReviewService.ensureCard(userId,questionId)`（错题建卡/重置）、`gradeCard(userId,cardId,quality)`、`todayCards(userId)`、`upcoming(userId,days)`。

- [x] **Step 1: V2 迁移**

```sql
CREATE TABLE `review_card` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `question_id` bigint NOT NULL,
  `ease_factor` decimal(4,2) NOT NULL DEFAULT 2.50,
  `interval_days` int NOT NULL DEFAULT 0,
  `repetition` int NOT NULL DEFAULT 0,
  `due_date` date NOT NULL,
  `last_reviewed_at` datetime(6) DEFAULT NULL,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_review_user_question` (`user_id`,`question_id`),
  KEY `idx_review_user_due` (`user_id`,`due_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```

- [x] **Step 2: Sm2 纯函数 + 先写失败测试**

```java
public final class Sm2 {
    public record Result(double easeFactor, int intervalDays, int repetition) {}
    public static Result apply(double ef, int intervalDays, int repetition, int quality) {
        int q = Math.max(0, Math.min(5, quality));
        double newEf = Math.max(1.3, ef + 0.1 - (5 - q) * (0.08 + (5 - q) * 0.02));
        if (q < 3) return new Result(newEf, 1, 0);
        int rep = repetition + 1;
        int interval = switch (rep) { case 1 -> 1; case 2 -> 6;
            default -> (int) Math.round(intervalDays * newEf); };
        return new Result(newEf, interval, rep);
    }
}
```

测试：q=5 三连（1→6→round(6*EF)）、q=1 重置、EF 下限 1.3、q 越界钳制。
- [x] **Step 3: ReviewService**（Mockito 测试先行）：`ensureCard` upsert（存在则重置 due=明天/repetition=0，不存在新建）；`gradeCard` 校验归属→Sm2.apply→落库；`todayCards` 查 `dueDate<=today` 关联题目详情（复用 QuestionService 取题逻辑或 repository 联查）；`upcoming` 按日聚合 count。
- [x] **Step 4: 挂接错题流**：`WrongBookStreamConsumer`（或其调用的 service）在记错题处调用 `reviewService.ensureCard(userId, questionId)`（读该消费者源码找准插入点，异常不阻断主流程 try/catch log）。
- [x] **Step 5**: 全量测试绿（本地 Flyway 会执行 V2），提交 `feat(review): SM-2 复习卡片(算法+服务+错题流挂接)`

### Task 6: SM-2 接口与前端

**Files:**
- Create: `review/controller/ReviewController.java`、`review/dto/ReviewCardVO.java`、`review/dto/GradeRequest.java`；`frontend/src/api/review.ts`、`frontend/src/views/study/ReviewView.vue`
- Modify: `frontend/src/router/index.ts`（study children 加 `review`）、`frontend/src/layouts/StudyLayout.vue`（菜单）、`frontend/src/views/study/DashboardView.vue`（待复习卡片+7 日条形图）

- [x] **Step 1**: REST：`GET /api/review/today` → `List<ReviewCardVO>`（cardId+QuestionDetailVO 练习模式）；`GET /api/review/upcoming?days=7` → `List<{date,count}>`；`POST /api/review/{cardId}/grade` body `{quality}`（1-5 校验）。当前用户从 SecurityContext 取（参照 StudyController 现有写法）。
- [x] **Step 2**: ReviewView：队列逐题——客观题选答案提交现有 `/questions/{id}/submit` 判分→对 quality=4/错 1，另有「太简单(5)」按钮；ESSAY 显参考答案+三按钮 记得5/模糊3/忘了1；每题评完调 grade 接口并推进；空队列激励空态。Dashboard 加「今日待复习 N 题」卡（点击跳 /study/review）+ upcoming 7 日 EChart 条形。
- [x] **Step 3**: 后端全量测试 + 前端 build 绿，提交 `feat(review): 今日复习页+仪表盘复习看板`

### Task 7: RAG 数据层与检索器

**Files:**
- Create: `src/main/resources/db/migration/V3__rag_fulltext.sql`、`assistant/retrieve/Snippet.java`、`assistant/retrieve/Retriever.java`、`assistant/retrieve/FulltextRetriever.java`、`assistant/entity/RagQaLog.java`、`assistant/repository/RagQaLogRepository.java`
- Test: `assistant/retrieve/FulltextRetrieverTest.java`（JdbcTemplate mock 级）——SQL 正确性由本地/CI 真库 contextLoads + 手工 curl 验证

- [x] **Step 1: V3 迁移**

```sql
ALTER TABLE `learning_resource_block` ADD FULLTEXT INDEX `ft_block_text` (`title`, `summary`) WITH PARSER ngram;
ALTER TABLE `document_chunk` ADD FULLTEXT INDEX `ft_chunk_content` (`content`) WITH PARSER ngram;
CREATE TABLE `rag_qa_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `subject_id` bigint NOT NULL,
  `question` text NOT NULL,
  `rewritten_query` varchar(500) DEFAULT NULL,
  `hit_snippets_json` mediumtext,
  `answer` mediumtext,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`), KEY `idx_qalog_user` (`user_id`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```

- [x] **Step 2**: `Snippet(sourceType, sourceId, resourceId, title, text, score)` record；`Retriever` 接口 `List<Snippet> retrieve(Long subjectId, String query, int topK)`；`FulltextRetriever` 用 `JdbcTemplate`：blocks（join learning_resource 过滤 subject_id+PUBLISHED）与 chunks（join document_import_task 过滤 subject_id）两段 `MATCH(...) AGAINST(? IN NATURAL LANGUAGE MODE)` UNION ALL 按 score 排序 LIMIT topK。
- [x] **Step 3**: 本地真库冒烟：`./gradlew test`（Flyway 执行 V3）+ 用 mysql CLI 对现网库跑一条 MATCH 查询确认 ngram 命中中文。提交 `feat(assistant): RAG 数据层(ngram 全文索引+Retriever)`

### Task 8: RAG 问答服务与端点

**Files:**
- Create: `assistant/service/AssistantService.java`、`assistant/controller/AssistantController.java`、`assistant/dto/AskRequest.java`
- Test: `assistant/service/AssistantServiceTest.java`

**Interfaces:**
- Produces: `POST /api/subjects/{id}/assistant/ask`（body `{question, history:[{q,a}]≤3}`，SSE）：先 `event:sources data:<Snippet[] JSON>`，后 delta*n + done；0 命中→`event:answer data:资料中未找到...` + done（不调 LLM）。

- [x] **Step 1**: AssistantService（Mockito 测试先行：改写失败降级用原句、0 命中短路、prompt 含编号片段、done 后写 rag_qa_log）：
  1. `rewriteQuery`：`aiClient.chatCompletion(改写系统词, question, false)` try/catch 降级原句，结果截 100 字符；
  2. `retriever.retrieve(subjectId, query, 6)`；空→短路流；
  3. 系统词：只依据资料、引用 `[n]` 标注、未覆盖明说；用户词=编号片段+history 摘要+问题；
  4. `aiClient.chatCompletionStream` 透传，`doOnNext` 聚合，done 时落 `rag_qa_log`。
- [x] **Step 2**: Controller 参照 Task 3 写法（`Flux<ServerSentEvent<String>>`）。
- [x] **Step 3**: 全量测试绿，提交 `feat(assistant): RAG 学科问答(查询改写+全文检索+流式引用回答)`

### Task 9: AI 助教前端

**Files:**
- Create: `frontend/src/api/assistant.ts`、`frontend/src/views/subject/SubjectAssistantView.vue`
- Modify: `frontend/src/router/index.ts`（subjects/:id children 加 `assistant`）、`frontend/src/views/subject/SubjectDetailView.vue`（标签页加「AI 助教」）

- [x] **Step 1**: 页面：对话式布局（问题输入+历史气泡），回答用 `MarkdownStream` 流式渲染；`sources` 事件先到→渲染引用卡（标题+摘要，block 类型可跳资源详情 `/subjects/{sid}/resources/{rid}`）；`[n]` 引用标注与卡片编号对应；保留最近 3 轮作为 history 传参；复用 `useSseStream`。
- [x] **Step 2**: `npm run build` 绿，提交 `feat(fe): 学科 AI 助教(流式问答+引用溯源)`

### Task 10: 收尾回归与文档

- [x] **Step 1**: `./gradlew clean test` + `npm run build` 全绿；四条演示路径人工核对代码完整性。
- [x] **Step 2**: `docs/功能实现与技术方案.md`：AI 集成章补「流式透传/RAG 问答」小节、新增「间隔重复复习」小节、13 章状态表更新；README 核心功能列表补三行。
- [x] **Step 3**: 提交计划勾选与文档，`git push`，确认 CI 绿（gh 或注明网页确认）。

---

## Self-Review 记录

- Spec 覆盖：spec 四设计 ↔ Task 1 / 2-4 / 5-6 / 7-9，收尾=Task 10；spec 的"引用溯源/0 命中短路/旧缓存格式探测/EF 下限"均有对应步骤。
- 类型一致：`chatCompletionStream` 签名在 Task 2 定义、Task 3/8 消费；`Retriever.retrieve(Long,String,int)` Task 7 定义 Task 8 消费；SSE 事件名 cached/delta/done/error/sources/answer 全计划统一；`Sm2.apply` 参数序与 Result 字段一致。
- 无占位符：算法/迁移/workflow 为完整代码；服务组装步骤给出方法级伪码+精确职责，执行者按现有代码风格补全（本仓库惯例已在 Global Constraints 说明）。
- 执行注：允许用子代理并行独立任务（上限 2），Task 5-6（SM-2 全栈）与 Task 2-4（SSE 线）文件不相交，可并行；Task 7-9 依赖 Task 2。
