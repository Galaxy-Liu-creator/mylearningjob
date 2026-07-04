# 亮点批次设计：SSE 流式 + RAG 问答 + SM-2 复习 + CI

> 日期：2026-07-04　|　状态：已经用户确认　|　目标：简历含金量 × 产品实用，按性价比选定的四个亮点
> 环境约束：仅本机 Windows 运行；中转站 anyrouter.top **不支持 /v1/embeddings**（已实测），RAG 采用全文检索方案。

## 总览

| # | 亮点 | 维度 | 关键新增 |
|---|------|------|---------|
| 1 | SSE 流式打字机 | AI 体验/协议 | `chatCompletionStream` + SSE 端点 + 前端 `useSseStream` |
| 2 | RAG 学科知识库问答 | AI 深度 | `Retriever` 接口 + MySQL ngram 全文检索 + 引用溯源 + 流式回答 |
| 3 | SM-2 间隔重复复习 | 算法/产品 | `review_card` 表 + SM-2 调度 + 今日复习页 |
| 4 | GitHub Actions CI | 工程 | services 容器真库跑全量测试 + 徽章 |

依赖关系：#2 复用 #1 的流式通道；#3 独立；#4 独立（建议最先落地，为其余三项保驾）。

---

## 设计一：SSE 流式打字机

### 后端
- `AiClient` 新增 `Flux<String> chatCompletionStream(systemPrompt, userPrompt)`：复用现有流式 SSE 解析，但不再 `blockLast()` 聚合，逐 delta 发射。
- 新端点 `GET /api/questions/{id}/ai-explanation/stream?userAnswer=...`（`text/event-stream`，`Flux<ServerSentEvent<String>>`）：
  - 缓存命中：单事件 `cached` 返回完整 Markdown；
  - 未命中：逐 delta 发射 `delta` 事件，流结束发 `done` 事件并把完整 Markdown 写入 `question_ai_explanation`（沿用现有缓存表，原存 JSON 的字段改存 Markdown，字段名以实体为准；`model` 照旧）。
- AI 解析提示词改为输出分节 Markdown：`## 考查知识点 / ## 解题步骤 / ## 错因分析（答对省略）/ ## 正确答案 / ## 举一反三`。
- 旧 JSON 端点直接替换为流式端点（前端同步改造，个人项目无兼容期需求）；旧缓存行（JSON 格式）以格式探测（首字符 `{`）识别，视为未命中重新生成覆盖。

### 前端
- `composables/useSseStream.ts`：fetch + ReadableStream 手写 SSE 解析（原生 EventSource 不支持 Authorization 头），暴露 `{ text, status, abort }`；组件卸载自动 abort。
- 练习页 AI 解析面板：结构化卡片改为 Markdown 渲染（引入 `marked` + `dompurify`，AI 解析与 RAG 回答共用同一渲染组件 `MarkdownStream.vue`），流式期间尾部光标闪烁；缓存命中直接整段渲染。

### 测试
- `AiClient` 流式解析单测（mock SSE 片段序列 → delta 序列断言）。
- SSE 端点用 WebTestClient/MockMvc 断言事件序列（cached / delta*n+done 两分支）。

---

## 设计二：RAG 学科知识库问答（全文检索版）

### 语料与索引
- 语料 = `learning_resource_block`（title/summary/keyPointsJson）+ `document_chunk.content`，统一映射为逻辑「片段」：`(sourceType, sourceId, resourceId?, subjectId, text)`。
- Flyway `V2__rag_fulltext.sql`：为两表文本列建 **ngram FULLTEXT 索引**（MySQL 8 内置 ngram parser，中文可用）。

### 检索与问答链路
1. 用户在学科页「AI 助教」输入问题；
2. **查询改写**：轻量 LLM 调用把口语问题改写为 3-5 个检索关键词（失败则直接用原句）；
3. `Retriever` 接口：`List<Snippet> retrieve(Long subjectId, String query, int topK)`；实现 `FulltextRetriever`（`MATCH...AGAINST` 按学科过滤取 TopK=6，含来源信息）；向量实现留扩展位；
4. Prompt 组装：系统提示（只依据资料回答、用 [n] 标注引用、资料未覆盖时明确说"资料中未找到"）+ 编号片段 + 最近 3 轮问答摘要 + 当前问题；
5. **流式回答**（复用设计一通道）：`POST /api/subjects/{id}/assistant/ask` 返回 SSE；
6. 前端答案下方渲染引用来源卡（片段摘要 + 跳转资源详情/板块锚点）。

### 数据与边界
- 新表 `rag_qa_log(id, user_id, subject_id, question, rewritten_query, hit_snippets_json, answer, created_at)`（Flyway V2 一并建）。
- 学科间语料隔离；检索 0 命中直接返回固定话术不调 LLM 生成（防幻觉、省 token）。

### 测试
- `FulltextRetriever` SQL 走 CI 真库（数据种子在测试内构造）；
- 问答服务 Mockito 单测：改写失败降级、0 命中短路、Prompt 组装含编号引用。

---

## 设计三：SM-2 间隔重复复习

### 数据
- Flyway V2：`review_card(id, user_id, question_id, ease_factor DECIMAL(4,2) 默认2.5, interval_days INT, repetition INT, due_date DATE, last_reviewed_at, created_at, UNIQUE(user_id, question_id))`。

### 算法（SM-2 简化）
- 建卡：答错题时经现有错题事件流（Redis Stream 消费者）自动创建/重置卡片，due=次日。
- 复习评分映射：重做判分 对→q=4、错→q=1；前端另设「太简单」按钮→q=5。
- 更新规则：q<3 → repetition=0、interval=1；否则 repetition++，interval = 1 → 6 → round(interval×EF)；EF' = max(1.3, EF + 0.1 - (5-q)(0.08 + (5-q)×0.02))；due = today + interval。

### 产品
- 学习中心新页 `/study/review`「今日复习」：到期卡片队列逐题重做（复用练习组件与判分接口，提交后回调复习评分接口）；空队列显示激励空态。
- Dashboard 新卡片「今日待复习 N 题」+ 未来 7 日到期条形图（复用 EChart 封装）。
- 接口：`GET /api/review/today`（到期卡+题目详情）、`POST /api/review/{cardId}/grade`（body: quality）。

### 测试
- SM-2 公式纯单测穷举（q=0..5 × 各 repetition 阶段、EF 下限 1.3）；
- 建卡/重置经错题事件的集成点 Mockito 单测。

---

## 设计四：GitHub Actions CI

- `.github/workflows/ci.yml`，push/PR 触发，两 job 并行：
  - **backend**：ubuntu-latest；`services`: mysql:8（健康检查、密码走 job env `DB_PASSWORD`）、redis:7；Temurin 21 + gradle 缓存；`./gradlew test`（Flyway 在空库执行 V1+V2 建表，contextLoads 真库验证；AI 集成测试无 key 自动跳过）。
  - **frontend**：Node 20 + npm 缓存；`cd frontend && npm ci && npm run build`。
- README 顶部加 CI 状态徽章。

---

## 实施顺序与验收

1. **#4 CI**（半天）——先建安全网；
2. **#1 SSE 流式**（1 天）——通道是 #2 的依赖；
3. **#3 SM-2**（2-3 天）——独立，可与 #2 并行；
4. **#2 RAG 问答**（3-5 天）——最后压轴。

统一验收：`./gradlew test` + `npm run build` 全绿；CI 双 job 绿；四个功能各有一条可演示路径（流式解析打字机 / 学科 AI 助教带引用回答 / 今日复习队列走一轮调度 / GitHub Actions 徽章绿）。

## 风险与取舍记录

- anyrouter 无 embeddings → 检索层用 MySQL ngram 全文 + LLM 查询改写替代向量；`Retriever` 接口保留向量扩展位（换中转站即可插入）。
- AI 解析由结构化 JSON 卡片改为 Markdown 分节（用户已确认）：换取流式体验，旧缓存以格式探测自然过期重生成。
- ngram 全文索引对超短 query（单字）召回差 → 查询改写保证关键词≥2 字；命中 0 时明确告知而非硬答。
