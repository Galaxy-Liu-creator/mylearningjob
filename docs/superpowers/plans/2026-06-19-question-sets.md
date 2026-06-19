# 套题集合 + 做题界面 + AI 替换 + 占位页 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 学科题库由「逐题列表」改为「按 PDF 套题集合」，提供做题界面（全套题 + 保存 + 随时 AI 解析）与查看答案浏览模式；AI 渠道换成 anyrouter.top + gpt-5.5；开发三个学科占位页。

**Architecture:** 套题复用已发布的 QUESTION_BANK 导入任务（`DocumentImportTask`），题目按 `Question.sourceFileUrl == task.fileUrl` 分组，不新增表、不做数据迁移。后端新增套题/学科随机/学科维度 study 接口与 admin 套题归属；前端复用 `PracticeView`/`practiceStore`，重写题库页为套题卡片并新增浏览页。

**Tech Stack:** Spring Boot 4 / Java 21 / JPA / JUnit5 + Mockito；Vue 3 + Vite + TS + Pinia + Element Plus；测试用 `./gradlew test` 与 `npm run build`（vue-tsc）+ Playwright。

参考规格：`docs/superpowers/specs/2026-06-19-question-sets-design.md`

---

## 约定

- 后端测试运行（bash）：`./gradlew test --tests "<FQCN>"`；全量 `./gradlew test`。
- 前端类型/构建：在 `frontend/` 下 `npm run build`（含 `vue-tsc --noEmit`）。
- 提交：每个 Task 末尾 `git add <精确路径>`（**只暂存本 Task 改动的文件**，工作区有大量无关改动，切勿 `git add -A`）。
- 执行前先建分支：`git switch -c feat/question-sets`（当前在 `main`）。

---

## Phase 0：AI 渠道与模型替换（gpt-5.5）

### Task 0.1: 替换 application.yml 的 app.ai 配置

**Files:**
- Modify: `src/main/resources/application.yml`（`app.ai` 块）

- [ ] **Step 1: 替换 app.ai 块**

把 `app:` 下的 `ai:` 整段替换为（保留其他同级配置不动）：

```yaml
  ai:
    # AI 中转站（OpenAI 兼容）。base-url 不含 /v1，由 AiClient 拼接 /v1/chat/completions，
    # 最终端点：https://anyrouter.top/v1/chat/completions
    base-url: ${AI_BASE_URL:https://anyrouter.top}
    api-key: ${AI_API_KEY:sk-ZPEl7gmU9bcOSIvHZPwz3dkqVnOcJrJdyzyPNK3llLfMeQUz}
    model: ${AI_MODEL:gpt-5.5}
    user-agent: ${AI_USER_AGENT:EliteAcademy/1.0}
    timeout: ${AI_TIMEOUT:300000}
```

- [ ] **Step 2: 提交**

```bash
git add src/main/resources/application.yml
git commit -m "feat(ai): 切换 AI 渠道至 anyrouter.top + gpt-5.5"
```

### Task 0.2: 请求 DTO 支持 max_completion_tokens 并忽略 null 字段

**Files:**
- Modify: `src/main/java/com/example/learning/ai/dto/ChatCompletionRequest.java`

- [ ] **Step 1: 加 max_completion_tokens 字段 + @JsonInclude(NON_NULL)**

完整替换文件为：

```java
package com.example.learning.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * OpenAI兼容的Chat Completion请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ChatCompletionRequest {

    private String model;

    private List<Message> messages;

    private Double temperature;

    /** 旧字段，保留兼容；gpt-5 系列改用 max_completion_tokens（见下）。不赋值即不发送。 */
    @JsonProperty("max_tokens")
    private Integer maxTokens;

    /** gpt-5 系列要求用 max_completion_tokens 限制输出 token */
    @JsonProperty("max_completion_tokens")
    private Integer maxCompletionTokens;

    /** 流式输出（SSE）。中转站网关对非流式长请求会 504，统一走流式 */
    private Boolean stream;

    @JsonProperty("response_format")
    private ResponseFormat responseFormat;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Message {
        private String role; // system, user, assistant
        private String content;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ResponseFormat {
        private String type; // json_object
    }
}
```

- [ ] **Step 2: 提交**

```bash
git add src/main/java/com/example/learning/ai/dto/ChatCompletionRequest.java
git commit -m "feat(ai): 请求体支持 max_completion_tokens 并忽略 null 字段"
```

### Task 0.3: AiClient 使用 gpt-5.5 兼容参数

**Files:**
- Modify: `src/main/java/com/example/learning/ai/client/AiClient.java:41-45`

- [ ] **Step 1: 改 temperature 与 token 参数**

把 `chatCompletion` 中的 builder 片段：

```java
        ChatCompletionRequest.ChatCompletionRequestBuilder requestBuilder = ChatCompletionRequest.builder()
                .model(aiProperties.getModel())
                .temperature(0.3)
                // 题库抽取的 JSON 输出可能很长，给足输出空间避免截断
                .maxTokens(16384)
                .stream(true)
```

替换为：

```java
        ChatCompletionRequest.ChatCompletionRequestBuilder requestBuilder = ChatCompletionRequest.builder()
                .model(aiProperties.getModel())
                // gpt-5 系列仅支持默认 temperature=1
                .temperature(1.0)
                // gpt-5 系列用 max_completion_tokens；JSON 输出可能很长，给足空间避免截断
                .maxCompletionTokens(16384)
                .stream(true)
```

- [ ] **Step 2: 编译 + 跑既有 AI 单测（确认未破坏）**

Run: `./gradlew test --tests "com.example.learning.question.service.QuestionAiExplanationServiceTest"`
Expected: PASS（这些用例 mock 了 AI，不发真实请求）

- [ ] **Step 3: 提交**

```bash
git add src/main/java/com/example/learning/ai/client/AiClient.java
git commit -m "feat(ai): AiClient 使用 gpt-5.5 兼容参数(temperature=1, max_completion_tokens)"
```

### Task 0.4: 真实联调验证（人工）

- [ ] **Step 1: 启动后端并触发一次真实 AI 解析**

启动应用后，登录拿 token，调用任一题目的解析接口（或在前端练习页点「AI 答案解析」）：

```bash
curl -sS -X POST "http://localhost:8080/api/questions/1/ai-explanation" \
  -H "Authorization: Bearer <ACCESS_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{"userAnswer":"A"}'
```

Expected: 返回 `code=200` 且 `data.explanation` 含 knowledgePoints/solutionSteps 等字段。
若报错（如 temperature/字段不被接受）：按响应体提示调整 Task 0.3 参数（如去掉 `.temperature(1.0)`、改 token 上限）后重试，记录最终可用参数。

- [ ] **Step 2: 无需提交（验证步骤）**

---

## Phase 1：后端 — 套题集合接口

### Task 1.1: QuestionRepository 增加按 sourceFileUrl 的查询

**Files:**
- Modify: `src/main/java/com/example/learning/question/repository/QuestionRepository.java`

- [ ] **Step 1: 新增两个查询方法**

在接口体内（`countByStatusAndCategoryIdIn` 之后）加入：

```java
    /** 套题题目：按来源文件 URL 查启用题目（同一 PDF 共享 sourceFileUrl），按 id 升序保证展示稳定 */
    List<Question> findByStatusAndSourceFileUrlOrderByIdAsc(Integer status, String sourceFileUrl);

    /** 套题题目数：统计某来源文件下的启用题目数 */
    long countByStatusAndSourceFileUrl(Integer status, String sourceFileUrl);

    /** 学科维度过滤：取分类集合下全部题目 id（含软删，用于错题/记录回溯） */
    @Query("select q.id from Question q where q.categoryId in :categoryIds")
    List<Long> findIdsByCategoryIds(@Param("categoryIds") Collection<Long> categoryIds);
```

- [ ] **Step 2: 提交**

```bash
git add src/main/java/com/example/learning/question/repository/QuestionRepository.java
git commit -m "feat(question): 新增按 sourceFileUrl/分类集合的查询"
```

### Task 1.2: QuestionService 抽出 buildDetails + 新增 detailsBySourceFileUrl

**Files:**
- Modify: `src/main/java/com/example/learning/question/service/QuestionService.java`
- Test: `src/test/java/com/example/learning/question/service/QuestionServiceSetTest.java`

- [ ] **Step 1: 写失败测试**

创建 `src/test/java/com/example/learning/question/service/QuestionServiceSetTest.java`：

```java
package com.example.learning.question.service;

import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.AnswerRecordRepository;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.grading.GradingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QuestionServiceSetTest {

    @Mock QuestionRepository questionRepository;
    @Mock QuestionOptionRepository optionRepository;
    @Mock CategoryRepository categoryRepository;
    @Mock AnswerRecordRepository answerRecordRepository;
    @Mock GradingService gradingService;
    @Mock FavoriteQuery favoriteQuery;
    @Mock ApplicationEventPublisher eventPublisher;

    QuestionService service() {
        return new QuestionService(questionRepository, optionRepository, categoryRepository,
                answerRecordRepository, gradingService, favoriteQuery, eventPublisher);
    }

    private Question q(long id, QuestionType type) {
        Question q = new Question();
        q.setId(id);
        q.setCategoryId(10L);
        q.setType(type);
        q.setContent("题干" + id);
        q.setDifficulty(3);
        q.setAnswer("A");
        q.setAnalysis("解析");
        return q;
    }

    @Test
    void detailsBySourceFileUrl_practiceMode_hidesAnswer() {
        when(questionRepository.findByStatusAndSourceFileUrlOrderByIdAsc(1, "/upload/x.pdf"))
                .thenReturn(List.of(q(1L, QuestionType.JUDGE)));
        when(optionRepository.findByQuestionIdInOrderByLabelAsc(List.of(1L))).thenReturn(List.of());
        when(favoriteQuery.favoriteQuestionIds(99L, List.of(1L))).thenReturn(Set.of());
        when(categoryRepository.findAllById(Set.of(10L))).thenReturn(List.of());

        List<QuestionDetailVO> result = service().detailsBySourceFileUrl(99L, "/upload/x.pdf", false);

        assertEquals(1, result.size());
        assertNull(result.get(0).answer());
        assertNull(result.get(0).analysis());
    }

    @Test
    void detailsBySourceFileUrl_viewMode_showsAnswer() {
        when(questionRepository.findByStatusAndSourceFileUrlOrderByIdAsc(1, "/upload/x.pdf"))
                .thenReturn(List.of(q(1L, QuestionType.JUDGE)));
        when(optionRepository.findByQuestionIdInOrderByLabelAsc(List.of(1L))).thenReturn(List.of());
        when(favoriteQuery.favoriteQuestionIds(99L, List.of(1L))).thenReturn(Set.of());
        when(categoryRepository.findAllById(Set.of(10L))).thenReturn(List.of());

        List<QuestionDetailVO> result = service().detailsBySourceFileUrl(99L, "/upload/x.pdf", true);

        assertEquals("A", result.get(0).answer());
        assertEquals("解析", result.get(0).analysis());
    }

    @Test
    void detailsBySourceFileUrl_blank_returnsEmpty() {
        assertTrue(service().detailsBySourceFileUrl(99L, "  ", true).isEmpty());
        verifyNoInteractions(questionRepository);
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew test --tests "com.example.learning.question.service.QuestionServiceSetTest"`
Expected: 编译失败 / FAIL（`detailsBySourceFileUrl` 不存在）

- [ ] **Step 3: 实现 buildDetails + detailsBySourceFileUrl，重构 detailsByCategories**

在 `QuestionService` 中，把现有 `detailsByCategories`（约 236-264 行）的方法体替换为委托，并新增两个方法：

```java
    /**
     * 学科题库：按分类集合返回全部启用题目详情（view 模式，含答案/解析）。
     */
    public List<QuestionDetailVO> detailsByCategories(Long userId, Set<Long> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return List.of();
        }
        List<Question> questions = questionRepository.findByStatusAndCategoryIdInOrderByIdAsc(1, categoryIds);
        return buildDetails(userId, questions, true);
    }

    /**
     * 套题题目：按来源文件 URL 返回该套题全部启用题目。
     * @param includeAnswers true=view(含答案/解析)；false=practice(不含)
     */
    public List<QuestionDetailVO> detailsBySourceFileUrl(Long userId, String sourceFileUrl, boolean includeAnswers) {
        if (sourceFileUrl == null || sourceFileUrl.isBlank()) {
            return List.of();
        }
        List<Question> questions = questionRepository.findByStatusAndSourceFileUrlOrderByIdAsc(1, sourceFileUrl);
        return buildDetails(userId, questions, includeAnswers);
    }

    /** 把题目列表组装为 QuestionDetailVO（批量查选项/收藏/分类名，避免 N+1） */
    private List<QuestionDetailVO> buildDetails(Long userId, List<Question> questions, boolean includeAnswers) {
        if (questions.isEmpty()) {
            return List.of();
        }
        List<Long> ids = questions.stream().map(Question::getId).toList();
        Map<Long, List<OptionVO>> optionMap = optionRepository.findByQuestionIdInOrderByLabelAsc(ids).stream()
                .collect(Collectors.groupingBy(o -> o.getQuestionId(),
                        Collectors.mapping(OptionVO::from, Collectors.toList())));
        Set<Long> favorites = favoriteQuery.favoriteQuestionIds(userId, ids);
        Map<Long, String> categoryNames = categoryNames(
                questions.stream().map(Question::getCategoryId).collect(Collectors.toSet()));

        List<QuestionDetailVO> result = new ArrayList<>();
        for (Question q : questions) {
            List<OptionVO> options = isChoice(q.getType())
                    ? optionMap.getOrDefault(q.getId(), List.of()) : List.of();
            result.add(new QuestionDetailVO(q.getId(), q.getCategoryId(),
                    categoryNames.getOrDefault(q.getCategoryId(), ""),
                    q.getType(), q.getContent(), options, q.getDifficulty(),
                    favorites.contains(q.getId()),
                    includeAnswers ? q.getAnswer() : null,
                    includeAnswers ? q.getReferenceAnswer() : null,
                    includeAnswers ? q.getAnalysis() : null));
        }
        return result;
    }
```

- [ ] **Step 4: 跑测试确认通过**

Run: `./gradlew test --tests "com.example.learning.question.service.QuestionServiceSetTest"`
Expected: PASS

- [ ] **Step 5: 提交**

```bash
git add src/main/java/com/example/learning/question/service/QuestionService.java src/test/java/com/example/learning/question/service/QuestionServiceSetTest.java
git commit -m "feat(question): 抽出 buildDetails 并新增 detailsBySourceFileUrl"
```

### Task 1.3: DocumentImportTaskRepository 增加套题查询

**Files:**
- Modify: `src/main/java/com/example/learning/document/repository/DocumentImportTaskRepository.java`

- [ ] **Step 1: 新增查询方法**

加入 import 与方法：

```java
import com.example.learning.document.entity.ImportType;
```

```java
    /** 套题列表：某学科下已发布的题库导入任务（一个任务=一套题），按创建时间倒序 */
    List<DocumentImportTask> findBySubjectIdAndImportTypeAndStatusOrderByCreatedAtDesc(
            Long subjectId, ImportType importType, TaskStatus status);

    /** admin 套题选择器：全部已发布题库导入任务 */
    List<DocumentImportTask> findByImportTypeAndStatusOrderByCreatedAtDesc(
            ImportType importType, TaskStatus status);
```

- [ ] **Step 2: 提交**

```bash
git add src/main/java/com/example/learning/document/repository/DocumentImportTaskRepository.java
git commit -m "feat(document): 套题查询(按学科/全部已发布题库任务)"
```

### Task 1.4: 套题 DTO + Service + Controller

**Files:**
- Create: `src/main/java/com/example/learning/questionset/dto/QuestionSetVO.java`
- Create: `src/main/java/com/example/learning/questionset/dto/AdminQuestionSetVO.java`
- Create: `src/main/java/com/example/learning/questionset/service/QuestionSetService.java`
- Create: `src/main/java/com/example/learning/questionset/controller/QuestionSetController.java`
- Test: `src/test/java/com/example/learning/questionset/service/QuestionSetServiceTest.java`

> 新建 `questionset` 包：依赖 document + question + subject 仓库，无人反向依赖它，避免包循环。

- [ ] **Step 1: 写 DTO**

`QuestionSetVO.java`：
```java
package com.example.learning.questionset.dto;

import java.time.LocalDateTime;

/** 学习者侧套题卡片 */
public record QuestionSetVO(Long taskId, String name, long questionCount, LocalDateTime createdAt) {
}
```

`AdminQuestionSetVO.java`：
```java
package com.example.learning.questionset.dto;

/** admin 套题选择器项（含学科信息，含 0 题套题） */
public record AdminQuestionSetVO(Long taskId, String name, Long subjectId,
                                 String subjectName, long questionCount) {
}
```

- [ ] **Step 2: 写失败测试**

`src/test/java/com/example/learning/questionset/service/QuestionSetServiceTest.java`：
```java
package com.example.learning.questionset.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.QuestionService;
import com.example.learning.questionset.dto.QuestionSetVO;
import com.example.learning.subject.repository.SubjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QuestionSetServiceTest {

    @Mock DocumentImportTaskRepository taskRepository;
    @Mock QuestionRepository questionRepository;
    @Mock QuestionService questionService;
    @Mock SubjectRepository subjectRepository;

    QuestionSetService service() {
        return new QuestionSetService(taskRepository, questionRepository, questionService, subjectRepository);
    }

    private DocumentImportTask task(long id, String fileUrl) {
        DocumentImportTask t = new DocumentImportTask();
        t.setId(id);
        t.setFileName("第1章.pdf");
        t.setFileUrl(fileUrl);
        t.setImportType(ImportType.QUESTION_BANK);
        t.setStatus(TaskStatus.PUBLISHED);
        t.setSubjectId(5L);
        return t;
    }

    @Test
    void listBySubject_filtersEmptySets() {
        DocumentImportTask t1 = task(1L, "/upload/a.pdf");
        DocumentImportTask t2 = task(2L, "/upload/b.pdf");
        when(taskRepository.findBySubjectIdAndImportTypeAndStatusOrderByCreatedAtDesc(
                5L, ImportType.QUESTION_BANK, TaskStatus.PUBLISHED)).thenReturn(List.of(t1, t2));
        when(questionRepository.countByStatusAndSourceFileUrl(1, "/upload/a.pdf")).thenReturn(8L);
        when(questionRepository.countByStatusAndSourceFileUrl(1, "/upload/b.pdf")).thenReturn(0L);

        List<QuestionSetVO> sets = service().listBySubject(5L);

        assertEquals(1, sets.size());
        assertEquals(1L, sets.get(0).taskId());
        assertEquals(8L, sets.get(0).questionCount());
    }

    @Test
    void setQuestions_rejectsNonPublished() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        t.setStatus(TaskStatus.REVIEWING);
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        assertThrows(BusinessException.class, () -> service().setQuestions(1L, "practice", 99L));
    }

    @Test
    void setQuestions_viewModeDelegatesWithAnswers() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));
        when(questionService.detailsBySourceFileUrl(99L, "/upload/a.pdf", true)).thenReturn(List.of());

        service().setQuestions(1L, "view", 99L);

        verify(questionService).detailsBySourceFileUrl(99L, "/upload/a.pdf", true);
    }
}
```

- [ ] **Step 3: 跑测试确认失败**

Run: `./gradlew test --tests "com.example.learning.questionset.service.QuestionSetServiceTest"`
Expected: 编译失败（`QuestionSetService` 不存在）

- [ ] **Step 4: 实现 Service**

`QuestionSetService.java`：
```java
package com.example.learning.questionset.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.QuestionService;
import com.example.learning.questionset.dto.AdminQuestionSetVO;
import com.example.learning.questionset.dto.QuestionSetVO;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class QuestionSetService {

    private final DocumentImportTaskRepository taskRepository;
    private final QuestionRepository questionRepository;
    private final QuestionService questionService;
    private final SubjectRepository subjectRepository;

    /** 学科下的套题列表（过滤 0 题套题，供学习者展示） */
    public List<QuestionSetVO> listBySubject(Long subjectId) {
        List<DocumentImportTask> tasks = taskRepository
                .findBySubjectIdAndImportTypeAndStatusOrderByCreatedAtDesc(
                        subjectId, ImportType.QUESTION_BANK, TaskStatus.PUBLISHED);
        List<QuestionSetVO> sets = new ArrayList<>();
        for (DocumentImportTask t : tasks) {
            long count = questionRepository.countByStatusAndSourceFileUrl(1, t.getFileUrl());
            if (count > 0) {
                sets.add(new QuestionSetVO(t.getId(), t.getFileName(), count, t.getCreatedAt()));
            }
        }
        return sets;
    }

    /** 套题题目（mode=practice|view） */
    public List<QuestionDetailVO> setQuestions(Long taskId, String mode, Long userId) {
        DocumentImportTask task = requirePublishedQuestionBank(taskId);
        boolean includeAnswers = "view".equalsIgnoreCase(mode);
        return questionService.detailsBySourceFileUrl(userId, task.getFileUrl(), includeAnswers);
    }

    /** admin 套题选择器：全部已发布题库套题（含 0 题），带学科名 */
    public List<AdminQuestionSetVO> listForAdmin() {
        List<DocumentImportTask> tasks = taskRepository
                .findByImportTypeAndStatusOrderByCreatedAtDesc(ImportType.QUESTION_BANK, TaskStatus.PUBLISHED);
        Map<Long, String> subjectNames = subjectRepository.findAllById(
                        tasks.stream().map(DocumentImportTask::getSubjectId).filter(java.util.Objects::nonNull).toList())
                .stream().collect(Collectors.toMap(Subject::getId, Subject::getName));
        List<AdminQuestionSetVO> result = new ArrayList<>();
        for (DocumentImportTask t : tasks) {
            long count = questionRepository.countByStatusAndSourceFileUrl(1, t.getFileUrl());
            result.add(new AdminQuestionSetVO(t.getId(), t.getFileName(), t.getSubjectId(),
                    t.getSubjectId() == null ? "" : subjectNames.getOrDefault(t.getSubjectId(), ""), count));
        }
        return result;
    }

    /** 校验任务存在且为已发布题库套题，返回任务 */
    public DocumentImportTask requirePublishedQuestionBank(Long taskId) {
        DocumentImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "套题不存在"));
        if (task.getImportType() != ImportType.QUESTION_BANK || task.getStatus() != TaskStatus.PUBLISHED) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "套题不存在或未发布");
        }
        return task;
    }
}
```

- [ ] **Step 5: 跑测试确认通过**

Run: `./gradlew test --tests "com.example.learning.questionset.service.QuestionSetServiceTest"`
Expected: PASS

- [ ] **Step 6: 实现 Controller**

`QuestionSetController.java`：
```java
package com.example.learning.questionset.controller;

import com.example.learning.common.result.Result;
import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.questionset.dto.AdminQuestionSetVO;
import com.example.learning.questionset.dto.QuestionSetVO;
import com.example.learning.questionset.service.QuestionSetService;
import com.example.learning.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class QuestionSetController {

    private final QuestionSetService questionSetService;

    /** 学科套题列表 */
    @GetMapping("/api/subjects/{id}/question-sets")
    public Result<List<QuestionSetVO>> listBySubject(@PathVariable Long id) {
        return Result.ok(questionSetService.listBySubject(id));
    }

    /** 套题题目（practice 默认不含答案；view 含答案/解析） */
    @GetMapping("/api/question-sets/{taskId}/questions")
    public Result<List<QuestionDetailVO>> setQuestions(
            @PathVariable Long taskId,
            @RequestParam(required = false, defaultValue = "practice") String mode) {
        return Result.ok(questionSetService.setQuestions(taskId, mode, SecurityUtils.currentUserId()));
    }

    /** admin 套题选择器 */
    @GetMapping("/api/admin/question-sets")
    public Result<List<AdminQuestionSetVO>> listForAdmin() {
        return Result.ok(questionSetService.listForAdmin());
    }
}
```

- [ ] **Step 7: 全量编译 + 提交**

Run: `./gradlew test --tests "com.example.learning.questionset.*"`
Expected: PASS

```bash
git add src/main/java/com/example/learning/questionset/
git commit -m "feat(questionset): 套题列表/题目/admin选择器接口"
```

---

## Phase 2：后端 — 学科随机 + 学科维度 study

### Task 2.1: QuestionService 抽出 randomByCategories

**Files:**
- Modify: `src/main/java/com/example/learning/question/service/QuestionService.java:182-228`
- Test: `src/test/java/com/example/learning/question/service/QuestionServiceRandomTest.java`

- [ ] **Step 1: 写失败测试**

```java
package com.example.learning.question.service;

import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.AnswerRecordRepository;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.grading.GradingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QuestionServiceRandomTest {

    @Mock QuestionRepository questionRepository;
    @Mock QuestionOptionRepository optionRepository;
    @Mock CategoryRepository categoryRepository;
    @Mock AnswerRecordRepository answerRecordRepository;
    @Mock GradingService gradingService;
    @Mock FavoriteQuery favoriteQuery;
    @Mock ApplicationEventPublisher eventPublisher;

    QuestionService service() {
        return new QuestionService(questionRepository, optionRepository, categoryRepository,
                answerRecordRepository, gradingService, favoriteQuery, eventPublisher);
    }

    @Test
    void randomByCategories_emptyCategories_returnsEmpty() {
        when(questionRepository.findIdsByTypesAndCategories(anySet(), eq(Set.of())))
                .thenReturn(List.of());
        assertTrue(service().randomByCategories(99L, Set.of(), null, 10).isEmpty());
    }

    @Test
    void randomByCategories_returnsQuestions() {
        Question q = new Question();
        q.setId(1L); q.setCategoryId(10L); q.setType(QuestionType.SINGLE);
        q.setContent("t"); q.setDifficulty(2); q.setAnswer("A");
        when(questionRepository.findIdsByTypesAndCategories(anySet(), eq(Set.of(10L))))
                .thenReturn(List.of(1L));
        when(questionRepository.findAllById(List.of(1L))).thenReturn(List.of(q));
        when(optionRepository.findByQuestionIdInOrderByLabelAsc(List.of(1L))).thenReturn(List.of());
        when(favoriteQuery.favoriteQuestionIds(eq(99L), anyList())).thenReturn(Set.of());
        when(categoryRepository.findAllById(anySet())).thenReturn(List.of());

        assertEquals(1, service().randomByCategories(99L, Set.of(10L), null, 0).size());
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew test --tests "com.example.learning.question.service.QuestionServiceRandomTest"`
Expected: 编译失败（`randomByCategories` 不存在）

- [ ] **Step 3: 重构 random → 委托 randomByCategories**

把现有 `random(...)`（182-228 行）整段替换为：

```java
    /** 3.6 随机抽题：count=0 返回全部，否则限制数量并打乱 */
    public List<QuestionDetailVO> random(Long userId, Long categoryId, String typesCsv, int count) {
        return randomByCategories(userId, resolveCategoryIds(categoryId), typesCsv, count);
    }

    /**
     * 随机抽题（分类集合版）：categoryIds=null 表示全库；空集合表示无范围（返回空）。
     */
    public List<QuestionDetailVO> randomByCategories(Long userId, Set<Long> categoryIds, String typesCsv, int count) {
        Collection<QuestionType> types = parseTypes(typesCsv);

        List<Long> ids = categoryIds == null
                ? questionRepository.findIdsByTypes(types)
                : questionRepository.findIdsByTypesAndCategories(types, categoryIds);
        if (ids.isEmpty()) {
            return List.of();
        }

        List<Long> picked;
        if (count == 0) {
            picked = ids;
        } else {
            int limit = Math.min(Math.max(count, 1), 50);
            List<Long> shuffled = new ArrayList<>(ids);
            Collections.shuffle(shuffled);
            picked = shuffled.subList(0, Math.min(limit, shuffled.size()));
        }

        Map<Long, Question> questionMap = questionRepository.findAllById(picked).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        Map<Long, List<OptionVO>> optionMap = optionRepository.findByQuestionIdInOrderByLabelAsc(picked).stream()
                .collect(Collectors.groupingBy(o -> o.getQuestionId(),
                        Collectors.mapping(OptionVO::from, Collectors.toList())));
        Set<Long> favorites = favoriteQuery.favoriteQuestionIds(userId, picked);
        Map<Long, String> categoryNames = categoryNames(questionMap.values().stream()
                .map(Question::getCategoryId).collect(Collectors.toSet()));

        List<QuestionDetailVO> result = new ArrayList<>();
        for (Long id : picked) {
            Question q = questionMap.get(id);
            if (q == null) {
                continue;
            }
            List<OptionVO> options = isChoice(q.getType())
                    ? optionMap.getOrDefault(id, List.of()) : List.of();
            result.add(new QuestionDetailVO(q.getId(), q.getCategoryId(),
                    categoryNames.getOrDefault(q.getCategoryId(), ""),
                    q.getType(), q.getContent(), options, q.getDifficulty(),
                    favorites.contains(id), null, null, null));
        }
        return result;
    }
```

- [ ] **Step 4: 跑测试确认通过**

Run: `./gradlew test --tests "com.example.learning.question.service.QuestionServiceRandomTest"`
Expected: PASS

- [ ] **Step 5: 提交**

```bash
git add src/main/java/com/example/learning/question/service/QuestionService.java src/test/java/com/example/learning/question/service/QuestionServiceRandomTest.java
git commit -m "feat(question): 抽出 randomByCategories 供学科随机复用"
```

### Task 2.2: 学科随机接口

**Files:**
- Modify: `src/main/java/com/example/learning/subject/service/SubjectService.java`
- Modify: `src/main/java/com/example/learning/subject/controller/SubjectController.java`

- [ ] **Step 1: SubjectService 暴露 categoryIds + 随机方法**

把 `resolveSubjectCategoryIds` 改为 `public`（供 study 复用），并新增 `subjectRandom`、`subjectCategoryIds`：

将 `private Set<Long> resolveSubjectCategoryIds(Subject subject)` 的可见性改为 `public`（方法体不变）。

在 `getSubjectQuestions(...)` 之后新增：

```java
    /** 学科随机练习：解析学科分类集合后随机抽题（practice 模式） */
    public List<QuestionDetailVO> subjectRandom(Long subjectId, Long userId, String typesCsv, int count) {
        Subject subject = subjectRepository.findById(subjectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));
        Set<Long> categoryIds = resolveSubjectCategoryIds(subject);
        if (categoryIds.isEmpty()) {
            return List.of();
        }
        return questionService.randomByCategories(userId, categoryIds, typesCsv, count);
    }

    /** 学科分类集合（顶级 + 子分类）；空表示该学科尚无题库 */
    public Set<Long> subjectCategoryIds(Long subjectId) {
        Subject subject = subjectRepository.findById(subjectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));
        return resolveSubjectCategoryIds(subject);
    }
```

- [ ] **Step 2: SubjectController 新增随机端点**

在 `getSubjectQuestions` 方法后加入：

```java
    /**
     * 学科随机练习：本学科随机抽题（practice 模式，不含答案）。
     */
    @GetMapping("/{id}/random")
    public Result<List<QuestionDetailVO>> subjectRandom(
            @PathVariable Long id,
            @RequestParam(required = false) String types,
            @RequestParam(required = false, defaultValue = "10") Integer count) {
        return Result.ok(subjectService.subjectRandom(id, SecurityUtils.currentUserId(), types, count));
    }
```

- [ ] **Step 3: 编译验证**

Run: `./gradlew compileJava`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: 提交**

```bash
git add src/main/java/com/example/learning/subject/service/SubjectService.java src/main/java/com/example/learning/subject/controller/SubjectController.java
git commit -m "feat(subject): 学科随机练习接口 + 暴露分类集合"
```

### Task 2.3: 学习记录/错题本支持 subjectId 过滤

**Files:**
- Modify: `src/main/java/com/example/learning/study/repository/WrongQuestionRepository.java`
- Modify: `src/main/java/com/example/learning/question/repository/AnswerRecordRepository.java`
- Modify: `src/main/java/com/example/learning/study/service/StudyService.java`
- Modify: `src/main/java/com/example/learning/study/controller/StudyController.java`

- [ ] **Step 1: 仓库新增 questionIdIn 查询**

`WrongQuestionRepository.java` 新增导入与方法：
```java
import java.util.Collection;
```
```java
    Page<WrongQuestion> findByUserIdAndQuestionIdIn(Long userId, Collection<Long> questionIds, Pageable pageable);

    Page<WrongQuestion> findByUserIdAndResolvedAndQuestionIdIn(
            Long userId, Integer resolved, Collection<Long> questionIds, Pageable pageable);
```

`AnswerRecordRepository.java` 新增导入与方法：
```java
import org.springframework.data.domain.Pageable;
```
（若已存在则忽略）
```java
    Page<AnswerRecord> findByUserIdAndQuestionIdInOrderByCreatedAtDesc(
            Long userId, Collection<Long> questionIds, Pageable pageable);
```

- [ ] **Step 2: StudyService 注入 SubjectService 并加 subjectId 过滤**

构造器新增 `SubjectService subjectService` 依赖（在字段、构造参数、赋值三处加入）：

```java
import com.example.learning.subject.service.SubjectService;
```

字段区加：
```java
    private final SubjectService subjectService;
```
构造器参数末尾加 `SubjectService subjectService` 并 `this.subjectService = subjectService;`。

> 注意：`StudyService` 已注入 `questionRepository`、`categoryRepository`。新增 `subjectService` 用于解析学科分类集合。

新增私有助手（放在 `// ===== helpers =====` 区）：
```java
    /** 学科维度过滤的 questionId 集合；学科无题库返回 null（调用方据此返回空页） */
    private Collection<Long> subjectQuestionIds(Long subjectId) {
        Set<Long> categoryIds = subjectService.subjectCategoryIds(subjectId);
        if (categoryIds.isEmpty()) {
            return null;
        }
        List<Long> ids = questionRepository.findIdsByCategoryIds(categoryIds);
        return ids.isEmpty() ? null : ids;
    }
```

把 `wrongQuestions(...)` 方法签名与查询改为支持 subjectId：
```java
    /** 4.4 错题本（分页，sort=recent|most，resolved 过滤，subjectId 学科维度过滤） */
    public PageResult<WrongQuestionItemVO> wrongQuestions(Long userId, int page, int size,
                                                          String sort, Integer resolved, Long subjectId) {
        Collection<Long> questionIds = null;
        if (subjectId != null) {
            questionIds = subjectQuestionIds(subjectId);
            if (questionIds == null) {
                return PageResult.of(List.of(), 0L, page, size);
            }
        }
        Sort order = "most".equalsIgnoreCase(sort)
                ? Sort.by(Sort.Direction.DESC, "wrongCount").and(Sort.by(Sort.Direction.DESC, "lastWrongAt"))
                : Sort.by(Sort.Direction.DESC, "lastWrongAt");
        PageRequest pageRequest = PageRequest.of(Math.max(page - 1, 0), size, order);

        Page<WrongQuestion> result;
        if (questionIds == null) {
            result = resolved == null
                    ? wrongQuestionRepository.findByUserId(userId, pageRequest)
                    : wrongQuestionRepository.findByUserIdAndResolved(userId, resolved, pageRequest);
        } else {
            result = resolved == null
                    ? wrongQuestionRepository.findByUserIdAndQuestionIdIn(userId, questionIds, pageRequest)
                    : wrongQuestionRepository.findByUserIdAndResolvedAndQuestionIdIn(userId, resolved, questionIds, pageRequest);
        }

        Map<Long, Question> questions = questionMap(result.getContent().stream()
                .map(WrongQuestion::getQuestionId).toList());
        Map<Long, String> categoryNames = categoryNames(questions.values());

        List<WrongQuestionItemVO> records = result.getContent().stream().map(w -> {
            Question q = questions.get(w.getQuestionId());
            return new WrongQuestionItemVO(w.getId(), w.getQuestionId(),
                    q == null ? null : q.getType(),
                    q == null ? "" : TextUtils.brief(q.getContent()),
                    q == null ? "" : categoryNames.getOrDefault(q.getCategoryId(), ""),
                    w.getWrongCount(), w.getLastWrongAt(), w.getResolved());
        }).toList();
        return PageResult.of(records, result.getTotalElements(), page, size);
    }
```

把 `records(...)` 方法改为支持 subjectId：
```java
    /** 4.6 答题历史（分页，subjectId 学科维度过滤） */
    public PageResult<AnswerRecordItemVO> records(Long userId, int page, int size, Long subjectId) {
        Collection<Long> questionIds = null;
        if (subjectId != null) {
            questionIds = subjectQuestionIds(subjectId);
            if (questionIds == null) {
                return PageResult.of(List.of(), 0L, page, size);
            }
        }
        PageRequest pageRequest = PageRequest.of(Math.max(page - 1, 0), size);
        Page<AnswerRecord> result = questionIds == null
                ? answerRecordRepository.findByUserIdOrderByCreatedAtDesc(userId, pageRequest)
                : answerRecordRepository.findByUserIdAndQuestionIdInOrderByCreatedAtDesc(userId, questionIds, pageRequest);

        Map<Long, Question> questions = questionMap(result.getContent().stream()
                .map(AnswerRecord::getQuestionId).toList());

        List<AnswerRecordItemVO> records = result.getContent().stream().map(r -> {
            Question q = questions.get(r.getQuestionId());
            return new AnswerRecordItemVO(r.getId(), r.getQuestionId(),
                    q == null ? null : q.getType(),
                    q == null ? "" : TextUtils.brief(q.getContent()),
                    r.getCorrect(), r.getUserAnswer(), r.getTimeSpent(), r.getCreatedAt());
        }).toList();
        return PageResult.of(records, result.getTotalElements(), page, size);
    }
```

- [ ] **Step 3: StudyController 透传 subjectId**

`wrongQuestions` 端点加 `@RequestParam(required = false) Long subjectId` 并传参；`records` 端点同样：

```java
    @GetMapping("/wrong-questions")
    public Result<PageResult<WrongQuestionItemVO>> wrongQuestions(
            @Valid @ModelAttribute PageQuery pageQuery,
            @RequestParam(required = false, defaultValue = "recent") String sort,
            @RequestParam(required = false) Integer resolved,
            @RequestParam(required = false) Long subjectId) {
        return Result.ok(studyService.wrongQuestions(SecurityUtils.currentUserId(),
                pageQuery.getPage(), pageQuery.getSize(), sort, resolved, subjectId));
    }

    @GetMapping("/records")
    public Result<PageResult<AnswerRecordItemVO>> records(
            @Valid @ModelAttribute PageQuery pageQuery,
            @RequestParam(required = false) Long subjectId) {
        return Result.ok(studyService.records(SecurityUtils.currentUserId(),
                pageQuery.getPage(), pageQuery.getSize(), subjectId));
    }
```

- [ ] **Step 4: 编译 + 全量测试**

Run: `./gradlew test`
Expected: BUILD SUCCESSFUL（若有调用 `wrongQuestions`/`records` 旧签名的测试，按新签名补 `subjectId` 实参/`null`）

- [ ] **Step 5: 提交**

```bash
git add src/main/java/com/example/learning/study/ src/main/java/com/example/learning/question/repository/AnswerRecordRepository.java
git commit -m "feat(study): 错题本/学习记录支持 subjectId 学科维度过滤"
```

---

## Phase 3：后端 — admin 套题归属

### Task 3.1: QuestionUpsertDTO 增加 setId

**Files:**
- Modify: `src/main/java/com/example/learning/admin/dto/QuestionUpsertDTO.java`
- Modify: `src/main/java/com/example/learning/admin/service/AdminQuestionService.java`（importRow 构造处）

- [ ] **Step 1: record 末尾加 setId**

```java
public record QuestionUpsertDTO(
        @NotNull(message = "categoryId不能为空") Long categoryId,
        @NotNull(message = "type不能为空") QuestionType type,
        @NotBlank(message = "题干不能为空") String content,
        List<OptionVO> options,
        String answer,
        String referenceAnswer,
        String analysis,
        @NotNull(message = "difficulty不能为空")
        @Min(value = 1, message = "难度须为1-5") @Max(value = 5, message = "难度须为1-5")
        Integer difficulty,
        @NotNull(message = "status不能为空")
        @Min(value = 0, message = "status须为0或1") @Max(value = 1, message = "status须为0或1")
        Integer status,
        /** 套题（导入任务）id；新增/修改时把题目归入该套题。手工/Excel 题必填（前端强制） */
        Long setId) {
}
```

- [ ] **Step 2: 修复 importRow 的构造调用**

`AdminQuestionService.importRow` 中 `new QuestionUpsertDTO(...)`（约 221-230 行）末尾补 `null`（Excel 行的 setId 由 importExcel 统一处理，见 Task 3.2）：

```java
        QuestionUpsertDTO dto = new QuestionUpsertDTO(
                resolveOrCreateCategory(row.getCategory().trim()),
                type,
                row.getContent().trim(),
                options,
                row.getAnswer() == null ? null : row.getAnswer().trim(),
                row.getReferenceAnswer(),
                row.getAnalysis(),
                difficulty,
                1,
                null);
```

- [ ] **Step 3: 编译验证**

Run: `./gradlew compileJava compileTestJava`
Expected: BUILD SUCCESSFUL（若有测试构造 QuestionUpsertDTO，按新参数补 `null`）

- [ ] **Step 4: 提交**

```bash
git add src/main/java/com/example/learning/admin/dto/QuestionUpsertDTO.java src/main/java/com/example/learning/admin/service/AdminQuestionService.java
git commit -m "feat(admin): QuestionUpsertDTO 增加 setId"
```

### Task 3.2: AdminQuestionService 应用套题归属

**Files:**
- Modify: `src/main/java/com/example/learning/admin/service/AdminQuestionService.java`
- Modify: `src/main/java/com/example/learning/admin/controller/AdminQuestionController.java`
- Test: `src/test/java/com/example/learning/admin/service/AdminQuestionServiceSetTest.java`

- [ ] **Step 1: 写失败测试**

```java
package com.example.learning.admin.service;

import com.example.learning.admin.dto.QuestionUpsertDTO;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminQuestionServiceSetTest {

    @Mock QuestionRepository questionRepository;
    @Mock QuestionOptionRepository optionRepository;
    @Mock CategoryRepository categoryRepository;
    @Mock DocumentImportTaskRepository taskRepository;
    @Mock SubjectRepository subjectRepository;

    AdminQuestionService service() {
        return new AdminQuestionService(questionRepository, optionRepository, categoryRepository,
                taskRepository, subjectRepository);
    }

    private QuestionUpsertDTO judgeDto(Long setId) {
        return new QuestionUpsertDTO(10L, QuestionType.JUDGE, "题干", null, "T",
                null, null, 3, 1, setId);
    }

    @Test
    void create_withSetId_setsSourceFileUrlAndAlignsCategory() {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(7L); task.setFileUrl("/upload/set.pdf");
        task.setImportType(ImportType.QUESTION_BANK); task.setStatus(TaskStatus.PUBLISHED);
        task.setSubjectId(5L);
        Subject subject = new Subject(); subject.setId(5L); subject.setName("数学");
        Category root = new Category(); root.setId(100L); root.setName("数学"); root.setParentId(null);

        when(categoryRepository.findById(10L)).thenReturn(Optional.of(new Category()));
        when(taskRepository.findById(7L)).thenReturn(Optional.of(task));
        when(subjectRepository.findById(5L)).thenReturn(Optional.of(subject));
        when(categoryRepository.findFirstByNameAndParentIdIsNull("数学")).thenReturn(Optional.of(root));

        service().create(judgeDto(7L));

        ArgumentCaptor<Question> captor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(captor.capture());
        assertEquals("/upload/set.pdf", captor.getValue().getSourceFileUrl());
        assertEquals(100L, captor.getValue().getCategoryId());
    }

    @Test
    void create_withUnpublishedSet_throws() {
        DocumentImportTask task = new DocumentImportTask();
        task.setId(7L); task.setImportType(ImportType.QUESTION_BANK); task.setStatus(TaskStatus.REVIEWING);
        when(categoryRepository.findById(10L)).thenReturn(Optional.of(new Category()));
        when(taskRepository.findById(7L)).thenReturn(Optional.of(task));

        assertThrows(BusinessException.class, () -> service().create(judgeDto(7L)));
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew test --tests "com.example.learning.admin.service.AdminQuestionServiceSetTest"`
Expected: 编译失败（构造器签名不含 taskRepository/subjectRepository）

- [ ] **Step 3: 注入依赖 + 套题归属逻辑**

`AdminQuestionService` 加导入：
```java
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.subject.repository.SubjectRepository;
```

字段 + 构造器加 `DocumentImportTaskRepository taskRepository`、`SubjectRepository subjectRepository`：
```java
    private final DocumentImportTaskRepository taskRepository;
    private final SubjectRepository subjectRepository;

    public AdminQuestionService(QuestionRepository questionRepository,
                                QuestionOptionRepository optionRepository,
                                CategoryRepository categoryRepository,
                                DocumentImportTaskRepository taskRepository,
                                SubjectRepository subjectRepository) {
        this.questionRepository = questionRepository;
        this.optionRepository = optionRepository;
        this.categoryRepository = categoryRepository;
        this.taskRepository = taskRepository;
        this.subjectRepository = subjectRepository;
    }
```

`create` 与 `update` 在 `applyUpsert(question, dto)` 之后、`questionRepository.save` 之前插入：
```java
        if (dto.setId() != null) {
            applySetAssignment(question, dto.setId());
        }
```

新增私有方法（放在 `applyUpsert` 附近）：
```java
    /** 把题目归入指定套题：设置 sourceFileUrl，并把分类对齐到套题所属学科的顶级分类 */
    private void applySetAssignment(Question question, Long setId) {
        DocumentImportTask task = taskRepository.findById(setId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "套题不存在"));
        if (task.getImportType() != ImportType.QUESTION_BANK || task.getStatus() != TaskStatus.PUBLISHED) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "套题未发布，无法加入");
        }
        question.setSourceFileUrl(task.getFileUrl());
        if (task.getSubjectId() != null) {
            subjectRepository.findById(task.getSubjectId()).ifPresent(subject ->
                    categoryRepository.findFirstByNameAndParentIdIsNull(subject.getName())
                            .ifPresent(root -> question.setCategoryId(root.getId())));
        }
    }
```

- [ ] **Step 4: 跑测试确认通过**

Run: `./gradlew test --tests "com.example.learning.admin.service.AdminQuestionServiceSetTest"`
Expected: PASS

- [ ] **Step 5: Excel 导入支持 setId**

`importExcel` 签名改为带 setId，并在 setId 存在时统一归属：

```java
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public ImportResultVO importExcel(MultipartFile file, Long setId) {
        List<QuestionExcelRow> rows;
        try {
            rows = FastExcel.read(file.getInputStream())
                    .head(QuestionExcelRow.class)
                    .sheet()
                    .doReadSync();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "Excel 文件读取失败");
        }
        // 选了套题：预校验任务，整批归入该套题
        DocumentImportTask set = setId == null ? null : taskRepository.findById(setId)
                .filter(t -> t.getImportType() == ImportType.QUESTION_BANK && t.getStatus() == TaskStatus.PUBLISHED)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_ERROR, "套题不存在或未发布"));

        int successCount = 0;
        List<ImportResultVO.RowError> errors = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            int rowNumber = i + 2;
            try {
                importRow(rows.get(i), set);
                successCount++;
            } catch (BusinessException e) {
                errors.add(new ImportResultVO.RowError(rowNumber, e.getMessage()));
            } catch (Exception e) {
                errors.add(new ImportResultVO.RowError(rowNumber, "导入失败: " + e.getMessage()));
            }
        }
        return new ImportResultVO(successCount, errors.size(), errors);
    }
```

`importRow` 改为接受 set 参数并在末尾归属：

```java
    private void importRow(QuestionExcelRow row, DocumentImportTask set) {
        QuestionType type = QuestionType.fromLabel(row.getType());
        if (type == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "题型无效（须为 单选/多选/判断/大题）");
        }
        if (row.getContent() == null || row.getContent().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "题干不能为空");
        }
        if (row.getCategory() == null || row.getCategory().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "分类不能为空");
        }
        int difficulty = row.getDifficulty() == null ? 3 : row.getDifficulty();
        if (difficulty < 1 || difficulty > 5) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "难度须为1-5");
        }

        List<OptionVO> options = new ArrayList<>();
        String[] cells = {row.getOptionA(), row.getOptionB(), row.getOptionC(),
                row.getOptionD(), row.getOptionE(), row.getOptionF()};
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] != null && !cells[i].isBlank()) {
                options.add(new OptionVO(OPTION_LABELS.get(i), cells[i].trim()));
            }
        }

        QuestionUpsertDTO dto = new QuestionUpsertDTO(
                resolveOrCreateCategory(row.getCategory().trim()),
                type,
                row.getContent().trim(),
                options,
                row.getAnswer() == null ? null : row.getAnswer().trim(),
                row.getReferenceAnswer(),
                row.getAnalysis(),
                difficulty,
                1,
                set == null ? null : set.getId());
        validateUpsert(dto);
        Question question = new Question();
        applyUpsert(question, dto);
        if (set != null) {
            applySetAssignment(question, set.getId());
        }
        questionRepository.save(question);
        saveOptions(question, dto);
    }
```

- [ ] **Step 6: AdminQuestionController 透传 setId**

`importExcel` 端点加 `@RequestParam(required = false) Long setId`：
```java
    @PostMapping("/import")
    public Result<ImportResultVO> importExcel(@RequestPart("file") MultipartFile file,
                                              @RequestParam(required = false) Long setId) {
        return Result.ok(adminQuestionService.importExcel(file, setId));
    }
```

- [ ] **Step 7: 全量测试 + 提交**

Run: `./gradlew test`
Expected: BUILD SUCCESSFUL

```bash
git add src/main/java/com/example/learning/admin/ src/test/java/com/example/learning/admin/service/AdminQuestionServiceSetTest.java
git commit -m "feat(admin): 新增/Excel导入题目可归入指定套题"
```

---

## Phase 4：前端 — API + 类型 + practice store

### Task 4.1: 类型与 API 封装

**Files:**
- Modify: `frontend/src/types/api.d.ts`
- Modify: `frontend/src/api/subject.ts`
- Modify: `frontend/src/api/question.ts`
- Modify: `frontend/src/api/study.ts`

- [ ] **Step 1: types/api.d.ts 增加套题类型**

在 `/* ---------- 3. 题库 / 练习 ---------- */` 区末尾加：
```ts
export interface QuestionSetVO {
  taskId: number
  name: string
  questionCount: number
  createdAt: string
}

export interface AdminQuestionSetVO {
  taskId: number
  name: string
  subjectId: number | null
  subjectName: string
  questionCount: number
}
```
并在 `QuestionUpsertDTO` 接口加可选字段：
```ts
  setId?: number | null
```

- [ ] **Step 2: api/subject.ts 增加套题/随机接口**

文件顶部导入补 `QuestionSetVO`：
```ts
import type { CategoryVO, QuestionDetailVO, QuestionSetVO } from '@/types/api'
```
文件末尾加：
```ts
/** 学科套题列表 */
export const getSubjectSets = (id: number) =>
  get<QuestionSetVO[]>(`/api/subjects/${id}/question-sets`)

/** 学科随机练习抽题（practice 模式） */
export const getSubjectRandom = (id: number, params: { count?: number; types?: string }) =>
  get<QuestionDetailVO[]>(`/api/subjects/${id}/random`, params)
```

- [ ] **Step 3: api/question.ts 增加套题题目接口**

文件末尾加：
```ts
/** 套题题目（practice 不含答案；view 含答案/解析） */
export function getSetQuestions(
  taskId: number,
  mode: 'practice' | 'view' = 'practice',
): Promise<QuestionDetailVO[]> {
  return get<QuestionDetailVO[]>(`/api/question-sets/${taskId}/questions`, { mode })
}
```

- [ ] **Step 4: api/study.ts 增加 subjectId 透传**

`getWrongQuestions` 与 `getRecords` 改为：
```ts
/** 4.4 错题本分页列表（可按学科过滤） */
export function getWrongQuestions(params: {
  page: number
  size: number
  sort?: 'recent' | 'most'
  resolved?: 0 | 1
  subjectId?: number
}): Promise<Page<WrongQuestionVO>> {
  return get<Page<WrongQuestionVO>>('/api/study/wrong-questions', params)
}
```
```ts
/** 4.6 答题记录分页列表（可按学科过滤） */
export function getRecords(page: number, size: number, subjectId?: number): Promise<Page<StudyRecordVO>> {
  return get<Page<StudyRecordVO>>('/api/study/records', { page, size, subjectId })
}
```

- [ ] **Step 5: 类型检查 + 提交**

Run: `cd frontend && npm run build`
Expected: 构建成功（注意：`getRecords` 调用方未传 subjectId 仍兼容）

```bash
git add frontend/src/types/api.d.ts frontend/src/api/subject.ts frontend/src/api/question.ts frontend/src/api/study.ts
git commit -m "feat(fe): 套题/学科随机/学科维度 study 接口封装"
```

### Task 4.2: practice store 新增 startSet / startSubjectRandom

**Files:**
- Modify: `frontend/src/stores/practice.ts`

- [ ] **Step 1: 扩展 source 类型**

把 `PracticeSession.source` 类型改为：
```ts
  /** 重新练习时复用的来源参数 */
  source:
    | { categoryId?: number; types?: string; count?: number; setId?: number; subjectId?: number }
    | null
```

- [ ] **Step 2: 新增 actions**

在 `startSingle` 之后加入：
```ts
    /** 开始一套题练习：加载该套题全部题目 */
    async startSet(taskId: number, title: string) {
      const questions = await questionApi.getSetQuestions(taskId, 'practice')
      if (!questions.length) {
        throw new Error('该套题暂无可练习的题目')
      }
      this.session = {
        title,
        questions,
        answers: questions.map(() => blankAnswer()),
        currentIndex: 0,
        elapsedSeconds: 0,
        finished: false,
        source: { setId: taskId },
      }
      this.persist()
    },

    /** 学科随机练习 */
    async startSubjectRandom(subjectId: number, options: { count?: number; types?: string; title: string }) {
      const count = options.count ?? 10
      const questions = await subjectApi.getSubjectRandom(subjectId, { count, types: options.types })
      if (!questions.length) {
        throw new Error('该学科暂无可练习的题目')
      }
      this.session = {
        title: options.title,
        questions,
        answers: questions.map(() => blankAnswer()),
        currentIndex: 0,
        elapsedSeconds: 0,
        finished: false,
        source: { subjectId, types: options.types, count },
      }
      this.persist()
    },
```

文件顶部导入补：
```ts
import * as subjectApi from '@/api/subject'
```

- [ ] **Step 3: 类型检查 + 提交**

Run: `cd frontend && npm run build`
Expected: 构建成功

```bash
git add frontend/src/stores/practice.ts
git commit -m "feat(fe): practice store 支持套题/学科随机"
```

---

## Phase 5：前端 — 题库套题卡片 + 浏览页 + 路由

### Task 5.1: 路由新增套题浏览页

**Files:**
- Modify: `frontend/src/router/index.ts`
- Modify: `frontend/src/views/subject/SubjectDetailView.vue`

- [ ] **Step 1: router 增加 subject-set-browse 子路由**

在 `/subjects/:subjectId` 的 children 中、`questions` 路由之后加入：
```ts
          {
            path: 'sets/:taskId',
            name: 'subject-set-browse',
            component: () => import('@/views/subject/SubjectSetBrowseView.vue'),
            meta: { title: '套题详情' },
          },
```

- [ ] **Step 2: SubjectDetailView 侧栏高亮兼容浏览页**

把 `activeMenu` computed 改为：
```ts
const activeMenu = computed(() => {
  // 资源详情归「学习资源」；套题浏览归「题库」
  if (route.name === 'subject-resource-detail') {
    return `/subjects/${subjectId.value}/resources`
  }
  if (route.name === 'subject-set-browse') {
    return `/subjects/${subjectId.value}/questions`
  }
  return route.path
})
```

- [ ] **Step 3: 提交**

```bash
git add frontend/src/router/index.ts frontend/src/views/subject/SubjectDetailView.vue
git commit -m "feat(fe): 套题浏览路由 + 侧栏高亮归属题库"
```

### Task 5.2: 套题浏览页（移植当前逐题视图）

**Files:**
- Create: `frontend/src/views/subject/SubjectSetBrowseView.vue`

- [ ] **Step 1: 创建浏览页**

把**当前** `SubjectQuestionsView.vue` 的整份内容复制为新文件 `SubjectSetBrowseView.vue`，然后做以下三处改动（其余逐题 + 答案 + AI 解析渲染与样式原样保留）：

1. `<script setup>` 顶部数据加载改为按套题加载（view 模式含答案）：
```ts
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Sparkles } from 'lucide-vue-next'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import DifficultyStars from '@/components/DifficultyStars.vue'
import OptionItem from '@/components/OptionItem.vue'
import { getSetQuestions } from '@/api/question'
import { getAiExplanation } from '@/api/question'
import type { AiExplanationVO, QuestionDetailVO } from '@/types/api'

const route = useRoute()
const router = useRouter()

const subjectId = computed(() => Number(route.params.subjectId))
const taskId = computed(() => Number(route.params.taskId))

const loading = ref(false)
const questions = ref<QuestionDetailVO[]>([])
const aiResults = ref(new Map<number, AiExplanationVO>())
const aiLoading = ref(new Set<number>())
const aiShown = ref(new Set<number>())

onMounted(loadQuestions)

async function loadQuestions() {
  loading.value = true
  try {
    questions.value = await getSetQuestions(taskId.value, 'view')
  } catch {
    questions.value = []
  } finally {
    loading.value = false
  }
}
```
（保留原 `isCorrectOption`、`toggleAi` 不变。）

2. 顶部「开始做题」入口（替换原 `handleUpload` 区，新增返回与做题）：
```ts
function startPractice() {
  // 由用户点击进入做题界面（在套题列表页统一处理 startSet）；此处跳回列表的做题入口
  router.push({ path: `/subjects/${subjectId.value}/questions` })
}
function backToList() {
  router.push({ path: `/subjects/${subjectId.value}/questions` })
}
```

3. 模板页头标题改为「套题详情 · 查看答案」，并把右上「上传题库」按钮换成「返回套题列表」（调用 `backToList`）。空态文案改为「该套题暂无题目」。

> 其余 `<template>` 的题目列表渲染、`<style>` 全部保留不变。frontend-design / ui-ux-pro-max 在执行时用于细节润色。

- [ ] **Step 2: 类型检查**

Run: `cd frontend && npm run build`
Expected: 构建成功

- [ ] **Step 3: 提交**

```bash
git add frontend/src/views/subject/SubjectSetBrowseView.vue
git commit -m "feat(fe): 套题浏览页(逐题+答案+AI解析)"
```

### Task 5.3: 题库页重写为套题卡片网格

**Files:**
- Modify: `frontend/src/views/subject/SubjectQuestionsView.vue`（整文件替换）

- [ ] **Step 1: 用 frontend-design + ui-ux-pro-max 设计套题卡片，并整文件替换**

整份替换为以下实现（含两操作：开始做题 / 查看答案）：

```vue
<template>
  <div class="subject-questions-view">
    <div class="view-header">
      <div class="header-titles">
        <h2 class="view-title">题库</h2>
        <p class="view-desc">每份上传的资料是一套题，选择一套开始练习或查看答案</p>
      </div>
      <div class="header-aside">
        <dl v-if="subjectInfo" class="subject-stats">
          <div class="stat">
            <dt class="stat-label">题目数</dt>
            <dd class="stat-value">{{ subjectInfo.questionCount }}</dd>
          </div>
          <div class="stat">
            <dt class="stat-label">套题数</dt>
            <dd class="stat-value">{{ sets.length }}</dd>
          </div>
        </dl>
        <el-button type="primary" @click="handleUpload">上传题库</el-button>
      </div>
    </div>

    <div v-if="loading" class="set-grid">
      <el-skeleton v-for="i in 3" :key="i" animated class="set-skeleton">
        <template #template>
          <el-skeleton-item variant="text" style="width: 60%" />
          <el-skeleton-item variant="text" style="width: 40%; margin-top: 12px" />
        </template>
      </el-skeleton>
    </div>

    <ul v-else-if="sets.length" class="set-grid">
      <li v-for="set in sets" :key="set.taskId" class="set-card">
        <div class="set-card-body">
          <div class="set-icon" aria-hidden="true"><FileText :size="22" :stroke-width="1.75" /></div>
          <h3 class="set-name" :title="set.name">{{ set.name }}</h3>
          <p class="set-meta">
            <span class="set-count">{{ set.questionCount }} 题</span>
            <span class="set-date">{{ formatDate(set.createdAt) }}</span>
          </p>
        </div>
        <div class="set-card-actions">
          <el-button type="primary" :loading="startingId === set.taskId" @click="beginPractice(set)">开始做题</el-button>
          <el-button text @click="browse(set)">查看答案</el-button>
        </div>
      </li>
    </ul>

    <el-empty v-else description="该学科暂无套题" :image-size="120">
      <template #description>
        <p class="empty-text">上传习题文档，AI 自动识别题目、答案与解析并生成一套题</p>
      </template>
      <el-button type="primary" @click="handleUpload">去上传题库</el-button>
    </el-empty>
  </div>
</template>

<script setup lang="ts">
import { ref, inject, onMounted, type Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { FileText } from 'lucide-vue-next'
import { getSubjectSets } from '@/api/subject'
import { usePracticeStore } from '@/stores/practice'
import type { SubjectVO } from '@/api/subject'
import type { QuestionSetVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()

const subjectInfo = inject<Ref<SubjectVO | null>>('subjectInfo', ref<SubjectVO | null>(null))
const subjectId = () => Number(route.params.subjectId)

const loading = ref(false)
const sets = ref<QuestionSetVO[]>([])
const startingId = ref<number | null>(null)

onMounted(loadSets)

async function loadSets() {
  loading.value = true
  try {
    sets.value = await getSubjectSets(subjectId.value())
  } catch {
    sets.value = []
  } finally {
    loading.value = false
  }
}

async function beginPractice(set: QuestionSetVO) {
  // 已有进行中的练习则确认覆盖
  if (practiceStore.hasActiveSession) {
    try {
      await ElMessageBox.confirm('当前有未完成的练习，开始新练习将覆盖进度，是否继续？', '提示', {
        confirmButtonText: '开始新练习',
        cancelButtonText: '取消',
        type: 'warning',
      })
    } catch {
      return
    }
  }
  startingId.value = set.taskId
  try {
    await practiceStore.startSet(set.taskId, set.name)
    router.push('/practice')
  } catch (e: any) {
    ElMessage.error(e?.message || '开始做题失败')
  } finally {
    startingId.value = null
  }
}

function browse(set: QuestionSetVO) {
  router.push({ path: `/subjects/${subjectId.value()}/sets/${set.taskId}` })
}

function handleUpload() {
  router.push({
    path: '/import/upload',
    query: { subjectId: String(subjectId.value()), importType: 'QUESTION_BANK' },
  })
}

function formatDate(iso: string) {
  return iso ? iso.slice(0, 10) : ''
}
</script>

<style scoped>
.subject-questions-view { background: transparent; padding: 8px 0 0; min-height: 400px; }

.view-header {
  display: flex; justify-content: space-between; align-items: flex-end;
  gap: 24px; flex-wrap: wrap; padding-bottom: 16px; margin-bottom: 28px;
  border-bottom: 1px solid var(--border-200);
}
.header-titles { min-width: 0; }
.view-title { font-family: var(--font-display); font-size: 24px; font-weight: 700; color: var(--text-900); margin: 0 0 6px; }
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
.header-aside { display: flex; align-items: flex-end; gap: 20px; flex-shrink: 0; }
.subject-stats { display: flex; gap: 24px; margin: 0; }
.subject-stats .stat { display: flex; flex-direction: column-reverse; gap: 2px; padding-left: 24px; border-left: 1px solid var(--border-200); }
.subject-stats .stat:first-child { padding-left: 0; border-left: none; }
.subject-stats .stat-value { font-family: var(--font-display); font-size: 28px; line-height: 1.1; font-weight: 700; color: var(--text-900); margin: 0; }
.subject-stats .stat-label { font-size: 12px; color: var(--text-500); }

.set-grid {
  list-style: none; margin: 0; padding: 0;
  display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: 20px;
}
.set-card {
  display: flex; flex-direction: column; justify-content: space-between;
  padding: 22px; border: 1px solid var(--border-200); border-radius: var(--radius-lg);
  background: var(--bg-surface); transition: border-color var(--dur-fast) var(--ease-out), box-shadow var(--dur-fast) var(--ease-out);
}
.set-card:hover { border-color: var(--primary-100); box-shadow: var(--shadow-sm, 0 6px 20px rgba(0,0,0,0.06)); }
.set-icon {
  display: inline-flex; align-items: center; justify-content: center; width: 44px; height: 44px;
  border-radius: 12px; background: var(--primary-50); color: var(--primary-700); margin-bottom: 14px;
}
.set-name { font-size: 16px; font-weight: 700; color: var(--text-900); margin: 0 0 10px; line-height: 1.4;
  display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
.set-meta { display: flex; align-items: center; gap: 12px; margin: 0 0 18px; font-size: 13px; color: var(--text-500); }
.set-count { font-weight: 700; color: var(--primary-700); }
.set-card-actions { display: flex; align-items: center; gap: 8px; }
.set-skeleton { padding: 22px; border: 1px solid var(--border-200); border-radius: var(--radius-lg); }
.empty-text { font-size: 14px; color: var(--text-500); margin: 8px 0 16px; }

@media (max-width: 768px) {
  .view-header { flex-direction: column; align-items: flex-start; gap: 16px; }
  .set-grid { grid-template-columns: 1fr; }
}
</style>
```

- [ ] **Step 2: 类型检查 + 提交**

Run: `cd frontend && npm run build`
Expected: 构建成功

```bash
git add frontend/src/views/subject/SubjectQuestionsView.vue
git commit -m "feat(fe): 题库页改为套题卡片(开始做题/查看答案)"
```

---

## Phase 6：前端 — 做题界面 + 结果页

### Task 6.1: PracticeView 三按钮 + AI 随时可用

**Files:**
- Modify: `frontend/src/views/practice/PracticeView.vue`

- [ ] **Step 1: 底部导航改为三按钮**

把 `.nav-row`（模板 401-419 行）整段替换为：
```html
        <!-- 底部操作行：上一题 / 保存答案 / 下一题（保存与翻页解耦） -->
        <div class="nav-row">
          <AppButton variant="secondary" :disabled="currentIndex === 0" @click="go(-1)">
            <ChevronLeft :size="16" :stroke-width="2" aria-hidden="true" /> 上一题
          </AppButton>
          <AppButton
            variant="gold"
            :loading="saving"
            :disabled="answerState.submitted || !answerState.userAnswer.trim()"
            @click="saveCurrent"
          >
            <Check :size="16" :stroke-width="2" aria-hidden="true" />
            {{ answerState.submitted ? '已保存' : '保存答案' }}
          </AppButton>
          <AppButton variant="secondary" :disabled="isLast" @click="go(1)">
            下一题 <ChevronRight :size="16" :stroke-width="2" aria-hidden="true" />
          </AppButton>
        </div>
```

- [ ] **Step 2: 删除不再使用的 saveAndNext**

删除 `saveAndNext` 函数（177-181 行）。

- [ ] **Step 3: AI 解析随时可用**

把 AI 区块的 `<section v-if="answerState.submitted" class="ai-side" ...>`（435 行）改为不带条件：
```html
          <section class="ai-side" aria-label="AI 答案解析">
```
并把按钮的 `@click` 改为带兜底 userAnswer：
```html
              @click="fetchExplanation(question.id, answerState.userAnswer.trim() || '查看解析')"
```

- [ ] **Step 4: 无 session 回退到 /subjects**

把 `onMounted` 中 `router.replace('/bank')`（228 行）改为 `router.replace('/subjects')`。

- [ ] **Step 5: 类型检查 + 提交**

Run: `cd frontend && npm run build`
Expected: 构建成功

```bash
git add frontend/src/views/practice/PracticeView.vue
git commit -m "feat(fe): 做题界面三按钮导航 + AI解析随时可用"
```

### Task 6.2: ResultView「再练一组」支持套题/学科随机

**Files:**
- Modify: `frontend/src/views/practice/ResultView.vue`

- [ ] **Step 1: 替换再练一组处理函数**

先 Read `ResultView.vue`，定位绑定「再练一组」按钮、当前调用 `practiceStore.start(...session.source...)` 的函数，整体替换为：
```ts
async function restart() {
  const s = session.value
  if (!s || !s.source) {
    router.push('/subjects')
    return
  }
  restarting.value = true
  try {
    if (s.source.setId) {
      await practiceStore.startSet(s.source.setId, s.title)
    } else if (s.source.subjectId) {
      await practiceStore.startSubjectRandom(s.source.subjectId, {
        count: s.source.count,
        types: s.source.types,
        title: s.title,
      })
    } else {
      await practiceStore.start({
        categoryId: s.source.categoryId,
        types: s.source.types,
        count: s.source.count,
        title: s.title,
      })
    }
    router.push('/practice')
  } catch {
    // 拦截器已 Toast
  } finally {
    restarting.value = false
  }
}
```
（若原函数名不是 `restart`，保留原函数名，仅替换函数体；确保模板按钮仍绑定该函数。）

- [ ] **Step 2: 类型检查 + 提交**

Run: `cd frontend && npm run build`
Expected: 构建成功

```bash
git add frontend/src/views/practice/ResultView.vue
git commit -m "feat(fe): 结果页再练一组支持套题/学科随机"
```

---

## Phase 7：前端 — 三个学科占位页

### Task 7.1: SubjectPracticeView 学科随机练习

**Files:**
- Modify: `frontend/src/views/subject/SubjectPracticeView.vue`（整文件替换）

- [ ] **Step 1: 用 ui-ux-pro-max 设计交互，整文件替换**

```vue
<template>
  <div class="subject-practice-view">
    <div class="view-header">
      <h2 class="view-title">随机练习</h2>
      <p class="view-desc">从本学科题库中随机抽题练习</p>
    </div>

    <div class="practice-config">
      <div class="config-row">
        <span class="config-label">题量</span>
        <el-radio-group v-model="count">
          <el-radio-button :value="10">10 题</el-radio-button>
          <el-radio-button :value="20">20 题</el-radio-button>
          <el-radio-button :value="30">30 题</el-radio-button>
          <el-radio-button :value="0">全部</el-radio-button>
        </el-radio-group>
      </div>
      <div class="config-row">
        <span class="config-label">题型</span>
        <el-checkbox-group v-model="types">
          <el-checkbox-button value="SINGLE">单选</el-checkbox-button>
          <el-checkbox-button value="MULTIPLE">多选</el-checkbox-button>
          <el-checkbox-button value="JUDGE">判断</el-checkbox-button>
          <el-checkbox-button value="ESSAY">大题</el-checkbox-button>
        </el-checkbox-group>
      </div>
      <el-button type="primary" size="large" :loading="starting" @click="start">开始练习</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { usePracticeStore } from '@/stores/practice'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()

const subjectId = computed(() => Number(route.params.subjectId))
const count = ref(10)
const types = ref<string[]>([])
const starting = ref(false)

async function start() {
  if (practiceStore.hasActiveSession) {
    try {
      await ElMessageBox.confirm('当前有未完成的练习，开始新练习将覆盖进度，是否继续？', '提示', {
        confirmButtonText: '开始新练习', cancelButtonText: '取消', type: 'warning',
      })
    } catch { return }
  }
  starting.value = true
  try {
    await practiceStore.startSubjectRandom(subjectId.value, {
      count: count.value,
      types: types.value.length ? types.value.join(',') : undefined,
      title: '随机练习',
    })
    router.push('/practice')
  } catch (e: any) {
    ElMessage.error(e?.message || '开始练习失败')
  } finally {
    starting.value = false
  }
}
</script>

<style scoped>
.subject-practice-view { background: transparent; padding: 8px 0 0; min-height: 400px; }
.view-header { padding-bottom: 16px; margin-bottom: 28px; border-bottom: 1px solid var(--border-200); }
.view-title { font-family: var(--font-display); font-size: 24px; font-weight: 700; color: var(--text-900); margin: 0 0 6px; }
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
.practice-config { display: flex; flex-direction: column; gap: 24px; max-width: 560px; }
.config-row { display: flex; align-items: center; gap: 16px; }
.config-label { width: 48px; flex-shrink: 0; font-size: 14px; font-weight: 600; color: var(--text-700); }
</style>
```

- [ ] **Step 2: 类型检查 + 提交**

Run: `cd frontend && npm run build`
Expected: 构建成功

```bash
git add frontend/src/views/subject/SubjectPracticeView.vue
git commit -m "feat(fe): 学科随机练习页"
```

### Task 7.2: SubjectWrongBookView 学科错题本

**Files:**
- Modify: `frontend/src/views/subject/SubjectWrongBookView.vue`（整文件替换）

- [ ] **Step 1: 整文件替换**

```vue
<template>
  <div class="subject-wrong-book-view">
    <div class="view-header">
      <h2 class="view-title">错题本</h2>
      <p class="view-desc">复习本学科做错的题目</p>
    </div>

    <div class="toolbar">
      <el-radio-group v-model="resolved" @change="reload">
        <el-radio-button :value="0">待攻克</el-radio-button>
        <el-radio-button :value="1">已解决</el-radio-button>
      </el-radio-group>
      <el-radio-group v-model="sort" @change="reload">
        <el-radio-button value="recent">最近</el-radio-button>
        <el-radio-button value="most">最常错</el-radio-button>
      </el-radio-group>
    </div>

    <el-skeleton v-if="loading" :rows="4" animated />

    <ul v-else-if="items.length" class="wrong-list">
      <li v-for="w in items" :key="w.id" class="wrong-item">
        <div class="wrong-main">
          <QuestionTypeBadge :type="w.type" />
          <p class="wrong-content">{{ w.content }}</p>
        </div>
        <div class="wrong-aside">
          <span class="wrong-count">错 {{ w.wrongCount }} 次</span>
          <el-button size="small" type="primary" :loading="redoingId === w.questionId" @click="redo(w)">重做</el-button>
          <el-button size="small" text @click="remove(w)">移出</el-button>
        </div>
      </li>
    </ul>

    <el-empty v-else description="本学科暂无错题" :image-size="120" />

    <el-pagination
      v-if="total > size"
      class="pager"
      layout="prev, pager, next"
      :total="total"
      :page-size="size"
      :current-page="page"
      @current-change="onPage"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import { getWrongQuestions, removeWrongQuestion } from '@/api/study'
import { usePracticeStore } from '@/stores/practice'
import type { WrongQuestionVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()

const subjectId = computed(() => Number(route.params.subjectId))
const items = ref<WrongQuestionVO[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const sort = ref<'recent' | 'most'>('recent')
const resolved = ref<0 | 1>(0)
const loading = ref(false)
const redoingId = ref<number | null>(null)

onMounted(load)

async function load() {
  loading.value = true
  try {
    const res = await getWrongQuestions({
      page: page.value, size: size.value, sort: sort.value,
      resolved: resolved.value, subjectId: subjectId.value,
    })
    items.value = res.records
    total.value = res.total
  } catch {
    items.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function reload() { page.value = 1; load() }
function onPage(p: number) { page.value = p; load() }

async function redo(w: WrongQuestionVO) {
  redoingId.value = w.questionId
  try {
    await practiceStore.startSingle(w.questionId, '错题重做')
    router.push('/practice')
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    redoingId.value = null
  }
}

async function remove(w: WrongQuestionVO) {
  try {
    await removeWrongQuestion(w.questionId)
    ElMessage.success('已移出错题本')
    load()
  } catch { /* 拦截器已 Toast */ }
}
</script>

<style scoped>
.subject-wrong-book-view { background: transparent; padding: 8px 0 0; min-height: 400px; }
.view-header { padding-bottom: 16px; margin-bottom: 20px; border-bottom: 1px solid var(--border-200); }
.view-title { font-family: var(--font-display); font-size: 24px; font-weight: 700; color: var(--text-900); margin: 0 0 6px; }
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
.toolbar { display: flex; justify-content: space-between; gap: 16px; flex-wrap: wrap; margin-bottom: 20px; }
.wrong-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; }
.wrong-item { display: flex; align-items: center; gap: 16px; padding: 18px 0; border-bottom: 1px solid var(--border-200); }
.wrong-main { display: flex; align-items: center; gap: 12px; min-width: 0; flex: 1; }
.wrong-content { margin: 0; font-size: 15px; color: var(--text-900); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.wrong-aside { display: flex; align-items: center; gap: 10px; flex-shrink: 0; }
.wrong-count { font-size: 13px; color: var(--danger-600); }
.pager { margin-top: 24px; justify-content: center; }
</style>
```

- [ ] **Step 2: 类型检查 + 提交**

Run: `cd frontend && npm run build`
Expected: 构建成功

```bash
git add frontend/src/views/subject/SubjectWrongBookView.vue
git commit -m "feat(fe): 学科错题本页"
```

### Task 7.3: SubjectRecordsView 学科学习记录

**Files:**
- Modify: `frontend/src/views/subject/SubjectRecordsView.vue`（整文件替换）

- [ ] **Step 1: 整文件替换**

```vue
<template>
  <div class="subject-records-view">
    <div class="view-header">
      <h2 class="view-title">学习记录</h2>
      <p class="view-desc">本学科的答题历史</p>
    </div>

    <el-skeleton v-if="loading" :rows="4" animated />

    <ul v-else-if="items.length" class="record-list">
      <li v-for="r in items" :key="r.id" class="record-item">
        <span class="record-verdict" :class="verdictClass(r.correct)">{{ verdictText(r.correct) }}</span>
        <QuestionTypeBadge :type="r.type" />
        <p class="record-content">{{ r.content }}</p>
        <span class="record-time">{{ humanDuration(r.timeSpent) }}</span>
        <span class="record-date">{{ formatDate(r.createdAt) }}</span>
      </li>
    </ul>

    <el-empty v-else description="本学科暂无答题记录" :image-size="120" />

    <el-pagination
      v-if="total > size"
      class="pager"
      layout="prev, pager, next"
      :total="total"
      :page-size="size"
      :current-page="page"
      @current-change="onPage"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import { getRecords } from '@/api/study'
import { humanDuration } from '@/utils/format'
import type { StudyRecordVO } from '@/types/api'

const route = useRoute()
const subjectId = computed(() => Number(route.params.subjectId))
const items = ref<StudyRecordVO[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loading = ref(false)

onMounted(load)

async function load() {
  loading.value = true
  try {
    const res = await getRecords(page.value, size.value, subjectId.value)
    items.value = res.records
    total.value = res.total
  } catch {
    items.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function onPage(p: number) { page.value = p; load() }
function verdictText(c: boolean | null) { return c === null ? '待评' : c ? '正确' : '错误' }
function verdictClass(c: boolean | null) { return c === null ? 'is-pending' : c ? 'is-correct' : 'is-wrong' }
function formatDate(iso: string) { return iso ? iso.slice(0, 16).replace('T', ' ') : '' }
</script>

<style scoped>
.subject-records-view { background: transparent; padding: 8px 0 0; min-height: 400px; }
.view-header { padding-bottom: 16px; margin-bottom: 20px; border-bottom: 1px solid var(--border-200); }
.view-title { font-family: var(--font-display); font-size: 24px; font-weight: 700; color: var(--text-900); margin: 0 0 6px; }
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
.record-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; }
.record-item { display: flex; align-items: center; gap: 14px; padding: 14px 0; border-bottom: 1px solid var(--border-200); }
.record-verdict { flex-shrink: 0; width: 40px; font-size: 13px; font-weight: 700; }
.record-verdict.is-correct { color: var(--success-600); }
.record-verdict.is-wrong { color: var(--danger-600); }
.record-verdict.is-pending { color: var(--text-500); }
.record-content { flex: 1; min-width: 0; margin: 0; font-size: 15px; color: var(--text-900); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.record-time, .record-date { flex-shrink: 0; font-size: 13px; color: var(--text-500); }
.pager { margin-top: 24px; justify-content: center; }
</style>
```

- [ ] **Step 2: 类型检查 + 提交**

Run: `cd frontend && npm run build`
Expected: 构建成功

```bash
git add frontend/src/views/subject/SubjectRecordsView.vue
git commit -m "feat(fe): 学科学习记录页"
```

---

## Phase 8：前端 — admin 套题选择器

### Task 8.1: admin API + 套题选择控件

**Files:**
- Modify: `frontend/src/api/admin.ts`
- Modify: `frontend/src/views/admin/AdminQuestionsView.vue`

- [ ] **Step 1: admin.ts 增加套题接口**

先 Read `frontend/src/api/admin.ts` 确认导入风格，加入：
```ts
import type { AdminQuestionSetVO } from '@/types/api'

/** admin 套题选择器：全部已发布题库套题 */
export const getAdminQuestionSets = () =>
  get<AdminQuestionSetVO[]>('/api/admin/question-sets')
```
（`get` 已在该文件导入；若导出风格为对象则按现有风格挂载。）

- [ ] **Step 2: AdminQuestionsView 增加套题选择**

Read `frontend/src/views/admin/AdminQuestionsView.vue`，做以下改动：

1. 表单 model 增加 `setId: undefined as number | undefined`（或 null）。
2. 加载套题列表：`const sets = ref<AdminQuestionSetVO[]>([])`，在 `onMounted` 调 `getAdminQuestionSets()` 填充。
3. 新增/编辑表单加套题选择项（放在分类项附近）：
```html
<el-form-item label="所属套题" required>
  <el-select v-model="form.setId" placeholder="选择套题" filterable style="width: 100%">
    <el-option
      v-for="s in sets"
      :key="s.taskId"
      :label="`${s.subjectName} / ${s.name}（${s.questionCount}题）`"
      :value="s.taskId"
    />
  </el-select>
</el-form-item>
```
4. 提交 create/update 的 payload 带上 `setId: form.setId`。
5. Excel 导入对话框：上传前要求选择套题，把 `setId` 作为查询参数附加到导入请求 URL（`/api/admin/questions/import?setId=<id>`）。

> AdminQuestionsView 较大，执行时先通读再按上述 5 点最小改动接入；用 ui-ux-pro-max 校验控件布局与一致性。

- [ ] **Step 3: 类型检查 + 提交**

Run: `cd frontend && npm run build`
Expected: 构建成功

```bash
git add frontend/src/api/admin.ts frontend/src/views/admin/AdminQuestionsView.vue
git commit -m "feat(fe-admin): 新增/导入题目选择所属套题"
```

---

## Phase 9：端到端验证

### Task 9.1: 后端全量测试

- [ ] **Step 1: 全量测试**

Run: `./gradlew test`
Expected: BUILD SUCCESSFUL

### Task 9.2: 前端构建

- [ ] **Step 1: 构建**

Run: `cd frontend && npm run build`
Expected: 构建成功（无 vue-tsc 报错）

### Task 9.3: 走查主链路（Playwright / 手动）

- [ ] **Step 1: 启动后端 + 前端，登录后验证**

逐项确认（用 playwright MCP 或手动）：
1. 学科中心 → 进入一个有 PDF 套题的学科 → 「题库」显示套题卡片（PDF 名 / 题目数 / 时间）。
2. 点某套题「开始做题」→ 进入做题界面，展示该套题**全部**题目；上一题/下一题/保存答案三按钮可用；右侧题号导航；AI 解析**未保存即可**点击展开；可交卷 → 成绩单 → 「再练一组」回到同一套题。
3. 套题卡片「查看答案」→ 浏览页逐题显示答案/解析 + AI 解析。
4. 「随机练习」页选题量/题型 → 开始 → 进入做题界面。
5. 「错题本」「学习记录」只显示本学科数据。
6. 管理员「题目管理」新增题目必须选套题；保存后该题出现在对应套题中。
7. AI 解析返回正常（gpt-5.5 联调 Task 0.4 已确认）。

- [ ] **Step 2: 如有问题，回到对应 Task 修复并补测**

---

## Self-Review 记录

- 规格覆盖：套题建模(Task1)、套题接口(Task1.4)、学科随机(Task2.1-2.2)、学科维度 study(Task2.3)、admin 套题归属(Task3)、AI 替换(Phase0)、题库套题页(Task5.3)、浏览页(Task5.2)、做题界面(Task6.1)、再练一组(Task6.2)、三占位页(Phase7)、admin 选择器(Task8) — 均有对应任务。
- 类型一致：`detailsBySourceFileUrl(userId, url, includeAnswers)`、`randomByCategories(userId, Set, types, count)`、`getSetQuestions(taskId, mode)`、`startSet(taskId, title)`、`startSubjectRandom(subjectId, {count,types,title})`、`source.{setId,subjectId}`、`QuestionUpsertDTO.setId`/`importExcel(file, setId)` 在前后端各 Task 中一致。
- 无占位符：所有代码步骤含完整代码或精确改动点。大文件（AdminQuestionsView/ResultView）给出「先 Read 再按 N 点改」的精确指令。
