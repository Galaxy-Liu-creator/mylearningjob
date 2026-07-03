# 全仓体检收尾：脱敏 + 依赖清理 + 判分单测 + 文档对齐 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 基于 2026-07-03 全仓体检结论，完成剩余脱敏（DB 密码默认值）、移除零使用依赖（websocket/caffeine）、补判分策略单测空白、修正 README 与实际不符的 4 处配置说明。

**Architecture:** 全部是收尾/加固性质的小改动，互不依赖：`application.yml` 只动 datasource.password 一行；build.gradle 删 3 行依赖；新增 1 个纯 Mockito-free 单测类（策略类无外部依赖，直接 new）；README 只改与代码事实不符的文字。每个任务独立提交。

**Tech Stack:** Spring Boot 4.1 / Java 21 / JUnit5；Vue 3.5 + Vite 6 + TS；`./gradlew test` 与 `cd frontend && npm run build` 验证。

前序计划：`docs/superpowers/plans/2026-07-02-branch-finish-and-set-admin.md`（Task 1-7 已完成并提交，本计划承接其 Task 8 收尾验证与遗留事项中的可落地项）。

## Global Constraints

- 当前分支 `feat/question-sets`，不切分支。
- 提交只 `git add <精确路径>`，严禁 `git add -A`。
- 根目录 3 张截图（bank-page.png / practice-page-before.png / real-subject-banner.png）保持 untracked。
- 后端测试：`./gradlew test`（bash，Windows 下 gradlew.bat 也可）；前端构建：`cd frontend && npm run build`。
- `LearningApplicationTests.contextLoads`（@SpringBootTest）依赖本机 MySQL；若因环境不可达失败，记录为环境阻塞，不算代码回归。
- 子代理并发上限 2（用户约束）。

---

### Task 1: 回归基线（不提交）

先确认改动前后端全绿，后续任务的失败才可归因。

- [x] **Step 1: 后端全量测试**

Run: `./gradlew test`
Expected: BUILD SUCCESSFUL（或仅 contextLoads 因 MySQL 未启动失败——记录后视为基线）

- [x] **Step 2: 前端构建**

Run: `cd frontend && npm run build`
Expected: vue-tsc 无报错，vite build 成功

### Task 2: DB 密码脱敏

`application.yml:10` 现为 `password: ${DB_PASSWORD:Lh060612#}`，真实个人密码作为默认值躺在仓库里（且已进 git 历史）。`.env` 已含 `DB_PASSWORD=Lh060612#`，spring-dotenv 会注入，去掉默认值不影响本机启动。

**Files:**
- Modify: `src/main/resources/application.yml:10`

- [x] **Step 1: 清空默认值**

```yaml
    password: ${DB_PASSWORD:}
```

- [x] **Step 2: 验证测试不受影响**

Run: `./gradlew test`
Expected: 与 Task 1 基线一致

- [x] **Step 3: 提交**

```bash
git add src/main/resources/application.yml
git commit -m "chore(security): DB 密码移出仓库默认值, 改由 .env 提供"
```

### Task 3: 移除零使用依赖（websocket / caffeine）

全仓 grep 确认 src 下无任何 `WebSocket`/`Caffeine` 引用；cache type 为 redis。三个依赖为纯负重。

**Files:**
- Modify: `build.gradle:24,30,60`

- [x] **Step 1: 删除 3 行依赖**

删除以下三行：

```groovy
    implementation 'com.github.ben-manes.caffeine:caffeine:3.1.8'
    implementation 'org.springframework.boot:spring-boot-starter-websocket'
    testImplementation 'org.springframework.boot:spring-boot-starter-websocket-test'
```

- [x] **Step 2: 编译 + 全量测试**

Run: `./gradlew clean test`
Expected: BUILD SUCCESSFUL（与基线一致）

- [x] **Step 3: 提交**

```bash
git add build.gradle
git commit -m "chore(deps): 移除零使用的 websocket/caffeine 依赖"
```

### Task 4: 判分策略单测（补测试空白）

`question/service/grading` 包（策略模式判分，5 个类）此前零测试。策略类无外部依赖，直接 new，无需 Mockito/Spring 上下文。

**Files:**
- Test: `src/test/java/com/example/learning/question/service/grading/GradingServiceTest.java`

**Interfaces:**
- Consumes: `GradingService(List<AnswerGrader>)`、`grade(QuestionType, String, String)` 返回 `Boolean`（null=待自评）；`BusinessException`。

- [x] **Step 1: 写测试**

```java
package com.example.learning.question.service.grading;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.question.entity.QuestionType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 判分策略单测：覆盖四种题型判分规则与未知题型分发异常。
 */
class GradingServiceTest {

    private final GradingService service = new GradingService(List.of(
            new SingleChoiceGrader(), new MultipleChoiceGrader(),
            new JudgeGrader(), new EssayGrader()));

    // ---- 单选 ----

    @Test
    void single_exactMatch_correct() {
        assertTrue(service.grade(QuestionType.SINGLE, "A", "A"));
    }

    @Test
    void single_trimAndCaseInsensitive_correct() {
        assertTrue(service.grade(QuestionType.SINGLE, "A", " a "));
    }

    @Test
    void single_wrongOption_incorrect() {
        assertFalse(service.grade(QuestionType.SINGLE, "A", "B"));
    }

    @Test
    void single_nullUserAnswer_incorrect() {
        assertFalse(service.grade(QuestionType.SINGLE, "A", null));
    }

    // ---- 多选 ----

    @Test
    void multiple_orderInsensitive_correct() {
        assertTrue(service.grade(QuestionType.MULTIPLE, "A,C", "C,A"));
    }

    @Test
    void multiple_whitespaceAndCaseAndDuplicate_normalized_correct() {
        assertTrue(service.grade(QuestionType.MULTIPLE, "A,C", " c , a , A "));
    }

    @Test
    void multiple_missingOption_incorrect() {
        assertFalse(service.grade(QuestionType.MULTIPLE, "A,B,C", "A,B"));
    }

    @Test
    void multiple_extraOption_incorrect() {
        assertFalse(service.grade(QuestionType.MULTIPLE, "A,C", "A,B,C"));
    }

    @Test
    void multiple_nullCorrectAnswer_incorrect() {
        assertFalse(service.grade(QuestionType.MULTIPLE, null, "A"));
    }

    // ---- 判断 ----

    @Test
    void judge_caseInsensitive_correct() {
        assertTrue(service.grade(QuestionType.JUDGE, "T", "t"));
    }

    @Test
    void judge_wrong_incorrect() {
        assertFalse(service.grade(QuestionType.JUDGE, "T", "F"));
    }

    // ---- 大题 ----

    @Test
    void essay_returnsNull_pendingSelfGrade() {
        assertNull(service.grade(QuestionType.ESSAY, "参考答案", "学生作答"));
    }

    // ---- 分发 ----

    @Test
    void unsupportedType_throwsBusinessException() {
        GradingService empty = new GradingService(List.of());
        assertThrows(BusinessException.class,
                () -> empty.grade(QuestionType.SINGLE, "A", "A"));
    }
}
```

- [x] **Step 2: 运行测试**

Run: `./gradlew test --tests "com.example.learning.question.service.grading.GradingServiceTest"`
Expected: 13 个用例全 PASS（这是对既有实现的表征测试；若有失败先确认是测试预期错还是实现 bug，再处理）

- [x] **Step 3: 提交**

```bash
git add src/test/java/com/example/learning/question/service/grading/
git commit -m "test(grading): 判分策略单测(单选/多选归一化/判断/大题待自评/未知题型)"
```

### Task 5: README 与代码事实对齐

README 有 4 处与实际不符：JDK 版本、AI base-url（旧中转站 muyuan.do/v1，且带 /v1 会拼出 /v1/v1）、前端端口、DB 密码示例。

**Files:**
- Modify: `README.md`

- [x] **Step 1: 逐处修正**

1. `## 📋 系统要求` 中 `- **JDK**: 17+` → `- **JDK**: 21+`（build.gradle toolchain 为 21）。
2. 所有 `https://muyuan.do/v1` → `https://anyrouter.top`，并在 AI 服务配置节补一句：`base-url 不含 /v1，由后端 AiClient 自动拼接 /v1/chat/completions`。
3. `$env:AI_API_KEY` / `export AI_API_KEY` 示例值保持 `sk-***（见 .env）` 不变（不得写入真实 key）。
4. `- **前端应用**: http://localhost:5174` → `http://localhost:5173`（vite.config.ts 实际端口）。
5. 数据库配置示例中 `password: ` 后补注释 `# 由 .env 的 DB_PASSWORD 提供`。

- [x] **Step 2: 提交**

```bash
git add README.md
git commit -m "docs(readme): 对齐实际配置(JDK21/anyrouter中转站/前端5173/密码走.env)"
```

### Task 6: 收尾验证与汇报

- [x] **Step 1: 全量回归**：`./gradlew test` + `cd frontend && npm run build` 均与基线一致。
- [x] **Step 2: 提交本计划文档（勾选完成项后）**

```bash
git add docs/superpowers/plans/2026-07-03-audit-hardening.md
git commit -m "docs(plan): 全仓体检收尾推进计划(已执行)"
```

- [x] **Step 3: 汇报**，必须包含：
  - AI 中转站三要素（base-url / key 出处 / model）；
  - 项目技术栈与完成度结论;
  - 遗留事项（不在本计划范围）：① anyrouter key 与旧 muyuan key 均已进 git 历史，需站点侧轮换/作废；② DB 密码同样进过 git 历史，建议改库密码；③ `document_chunk` 表悬空（长文档分块抽取未实现）；④ 无 Flyway/Liquibase 迁移体系；⑤ AI 抽取为同步阻塞调用（最长 5 分钟挂 HTTP），未做后台任务+轮询；⑥ auth/study/统计/Excel 导入导出等测试空白；⑦ LandingView 精选内容硬编码；⑧ LearningResource 无编辑接口。

---

## Self-Review 记录

- 覆盖：体检发现的可落地项（脱敏、依赖、测试空白最小闭环、文档不符）全部有任务；大工程项（分块、Flyway、异步化）明确列为遗留而非静默丢弃。
- 类型一致：`GradingService(List<AnswerGrader>)` 构造签名、`grade` 三参与返回 `Boolean` 均与源码核对；`QuestionType.SINGLE/MULTIPLE/JUDGE/ESSAY` 枚举值与 grader 源码一致；`BusinessException` 为 `common.exception` 包。
- 无占位符：所有代码步骤为完整代码，命令带预期输出。
- 已核事实：websocket/caffeine 全仓 grep 零引用；vite 端口 5173；.env 已含 DB_PASSWORD 与 AI_*；AiClient 拼接 /v1/chat/completions 的注释在 application.yml:58。

## 执行记录（2026-07-03，与计划的偏差）

1. **Task 2 发现隐藏缺陷并顺势修复**：去掉 yml 默认密码后 contextLoads 失败，排查出两层问题——
   - spring-dotenv 经 `SpringApplicationRunListener` 注入 .env，`@SpringBootTest` 不走该监听器 → 给 `LearningApplicationTests` 挂 `DotenvApplicationInitializer`；
   - dotenv 解析器把值内 `#` 后内容当注释截断（`Lh060612#`→`Lh060612`）→ `.env` 值加双引号，`.env.example` 补提示。
   结论：此前测试与 .env 链路从未真正打通，全靠 yml 硬编码默认值掩盖。
2. **Task 5 扩展到启动脚本**：`start.sh`/`start.ps1` 会在未设环境变量时强制 `export AI_BASE_URL=https://muyuan.do/v1`（旧站+带 /v1，会拼出 /v1/v1 错误端点，覆盖 .env 正确配置），已移除强制导出并对齐端口 5173，单独提交 `fix(scripts)`。
3. 最终回归：`./gradlew test` BUILD SUCCESSFUL（10 个测试类，集成测试 5 例按设计跳过）；`npm run build` 成功。
