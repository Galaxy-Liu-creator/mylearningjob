# 分支收尾 + 密钥脱敏 + 套题管理闭环 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把 `feat/question-sets` 分支收尾（提交全部在途改动 + 端到端验证，即原计划 Phase 9），完成 AI 密钥脱敏，并补上套题管理闭环（admin 重命名/删除套题）。

**Architecture:** 前 5 个任务是收尾性质：纳入已写好的单测、移除已被 `/subjects` 取代的废弃题库页、按逻辑分组提交工作区、把明文 API Key 移入 `.env`、走查主链路。任务 6-8 新增功能：套题=已发布的 QUESTION_BANK 导入任务，删除套题即「解除 `Question.sourceFileUrl` 关联（默认）或连题软删」+ 删除任务行；重命名只改 `fileName`（`fileUrl` 不变，关联不受影响）。

**Tech Stack:** Spring Boot 4.1 / Java 21 / JPA / JUnit5 + Mockito；Vue 3.5 + Vite 6 + TS + Pinia + Element Plus；`./gradlew test` 与 `cd frontend && npm run build`（vue-tsc）+ Playwright MCP。

前序计划：`docs/superpowers/plans/2026-06-19-question-sets.md`（Phase 0~8 已实现，本计划接替其 Phase 9）。

---

## Global Constraints

- 后端测试（bash）：`./gradlew test --tests "<FQCN>"`；全量 `./gradlew test`。
- 前端构建：`cd frontend && npm run build`（`vue-tsc --noEmit && vite build`）。
- 提交只 `git add <精确路径>`，**严禁 `git add -A`**（工作区多组无关改动并存）。
- 当前分支 `feat/question-sets`，不切分支。
- 根目录 3 张截图（bank-page.png 等）保持 untracked，不提交不删除。
- 子代理并发上限 2（用户约束）。

---

### Task 1: 纳入套题单测并跑后端全量测试

**Files:**
- Add: `src/test/java/com/example/learning/questionset/service/QuestionSetServiceTest.java`（已写好，未跟踪）

- [ ] **Step 1: 单跑套题测试确认通过**

Run: `./gradlew test --tests "com.example.learning.questionset.service.QuestionSetServiceTest"`
Expected: PASS

- [ ] **Step 2: 后端全量测试**

Run: `./gradlew test`
Expected: BUILD SUCCESSFUL。若仅 `LearningApplicationTests.contextLoads`（@SpringBootTest）因本机 MySQL/Redis 未启动失败，记录为环境问题并在 Task 5 启动环境后复跑。

- [ ] **Step 3: 提交**

```bash
git add src/test/java/com/example/learning/questionset/
git commit -m "test(questionset): 套题服务单测(列表过滤0题/未发布拒绝/view透传)"
```

### Task 2: 移除废弃题库页并统一 /bank 引用

`/bank` 路由已是纯重定向（`frontend/src/router/index.ts:16-20`），`QuestionBankView.vue` 无任何引用，其工作区中 664 行的重写已被「题库并入学科中心」的已提交决策废弃。

**Files:**
- Delete: `frontend/src/views/bank/QuestionBankView.vue`（连同 `views/bank/` 目录）
- Modify: `frontend/src/views/LandingView.vue:81,103,150`
- Modify: `frontend/src/views/NotFoundView.vue:40`
- Modify: `frontend/src/views/practice/ResultView.vue:108,118`
- Modify: `frontend/src/views/study/FavoritesView.vue:79`
- Modify: `frontend/src/views/study/WrongBookView.vue:133`
- Modify: `frontend/src/views/study/RecordsView.vue:53`

- [ ] **Step 1: stash 保底废弃重写（可恢复）**

```bash
git stash push -m "abandoned: QuestionBankView 学科分区导航重写(被学科中心取代)" -- frontend/src/views/bank/QuestionBankView.vue
git rm frontend/src/views/bank/QuestionBankView.vue
```

- [ ] **Step 2: 9 处 `/bank` 引用改为 `/subjects`**

上列 6 个文件中所有 `'/bank'`（`router.push('/bank')`、`to="/bank"`、`router.replace('/bank')`）逐处替换为 `'/subjects'`；文案如「去题库逛逛」保持不变。router 里的 `/bank` 重定向**保留**（旧链接兜底）。

- [ ] **Step 3: 构建验证**

Run: `cd frontend && npm run build`
Expected: 构建成功（无 vue-tsc 报错、无对已删组件的悬空引用）

- [ ] **Step 4: 本任务不单独提交**（并入 Task 3 的 C7/C8 提交）

### Task 3: 工作区分逻辑提交

**Files:** 全部现存未提交改动（见 `git status`），按下列分组。提交前用 `git diff <file>` 复核每组内容与信息一致。

- [ ] **C1 后端 AI 修复**

```bash
git add src/main/java/com/example/learning/ai/config/AiClientConfig.java src/main/java/com/example/learning/ai/config/AiProperties.java src/main/java/com/example/learning/ai/dto/AnswerExplanationResult.java
git commit -m "fix(ai): WebClient 携带可配置 User-Agent 过中转站白名单; 解析结果反序列化改 @JsonAlias"
```

- [ ] **C2 后端小修**

```bash
git add src/main/java/com/example/learning/document/controller/DocumentImportController.java
git commit -m "fix(document): 导入任务异常统一为 BusinessException"
git add src/main/java/com/example/learning/question/controller/PracticeController.java
git commit -m "feat(practice): 随机练习 count 默认 0(返回全部)"
```

- [ ] **C3 前端 admin 套题选择器（原计划 Task 8.1）**

```bash
git add frontend/src/api/admin.ts frontend/src/views/admin/AdminQuestionsView.vue
git commit -m "feat(fe-admin): 新增/Excel导入题目选择所属套题"
```

- [ ] **C4 学科资源与导入链路**

```bash
git add frontend/src/views/subject/SubjectResourcesView.vue frontend/src/views/import/ImportUploadView.vue
git commit -m "feat(fe): 学科资源页开放全员上传+题数统计; 导入页支持学科/类型预填"
```

- [ ] **C5 调色板三态**

```bash
git add frontend/src/components/QuestionPalette.vue
git commit -m "feat(fe): 题目导航新增已作答未保存(drafted)状态"
```

- [ ] **C6 移除废弃题库页（含 Task 2 的引用改写）**

```bash
git add frontend/src/views/bank frontend/src/layouts/PublicLayout.vue frontend/src/layouts/StudyLayout.vue frontend/src/views/LandingView.vue frontend/src/views/NotFoundView.vue frontend/src/views/practice/ResultView.vue
git commit -m "refactor(fe): 移除废弃题库页, 导航与跳转统一指向学科中心"
```

- [ ] **C7 去卡片化样式 + 登录页（含 3 个 study 页的 /bank 改写）**

```bash
git add frontend/src/views/study/FavoritesView.vue frontend/src/views/study/RecordsView.vue frontend/src/views/study/WrongBookView.vue frontend/src/views/study/ProfileView.vue frontend/src/views/subject/SubjectHomeView.vue frontend/src/views/auth/LoginView.vue
git commit -m "style(fe): 学习/学科列表去卡片化; 登录页视觉增强"
```

- [ ] **C8 种子脚本与临时 PDF 清理**

```bash
git add temp-import/gen_seed.py temp-import/seed_network.sql
git add -u temp-import/
git commit -m "chore(seed): 计算机网络真题种子脚本; 清理已导入的临时PDF"
```

- [ ] **Step 收尾: `git status` 应只剩 3 张 untracked 截图**

### Task 4: AI 密钥脱敏

密钥现状：`application.yml:61`（anyrouter key）、`application-test.yml:22-23`（旧 muyuan.do key）、`docs/superpowers/specs/2026-06-19-question-sets-design.md:88`、`docs/superpowers/plans/2026-06-19-question-sets.md:40` 均为明文。`.env` 已被 gitignore 但没有 AI_* 项。

- [ ] **Step 1: .env 追加 AI 配置（不入库）**

在 `.env` 末尾追加（key 用 application.yml 里的现值）：

```
AI_BASE_URL=https://anyrouter.top
AI_API_KEY=sk-ZPEl7gmU9bcOSIvHZPwz3dkqVnOcJrJdyzyPNK3llLfMeQUz
AI_MODEL=gpt-5.5
```

- [ ] **Step 2: yml 默认值清空**

`src/main/resources/application.yml:61` 改为 `api-key: ${AI_API_KEY:}`；
`src/test/resources/application-test.yml` 的 ai 块改为：

```yaml
app:
  ai:
    base-url: ${AI_BASE_URL:https://anyrouter.top}
    api-key: ${AI_API_KEY:}
    model: ${AI_MODEL:gpt-5.5}
```

- [ ] **Step 3: docs 打码**

上述 spec/plan 两处明文 key 替换为 `sk-***（见 .env）`。

- [ ] **Step 4: 验证 .env 生效（spring-dotenv 对测试上下文同样生效）**

Run: `./gradlew test --tests "com.example.learning.question.service.QuestionAiExplanationServiceTest"`
Expected: PASS

- [ ] **Step 5: 提交并提醒轮换**

```bash
git add src/main/resources/application.yml src/test/resources/application-test.yml docs/superpowers/specs/2026-06-19-question-sets-design.md docs/superpowers/plans/2026-06-19-question-sets.md
git commit -m "chore(security): AI 密钥移出仓库默认值, 改由 .env 提供"
```

最终报告中提醒用户：两把 key 均已进 git 历史，需到 anyrouter.top 轮换（muyuan.do 旧 key 建议作废）。

### Task 5: 端到端走查主链路（原计划 Phase 9）

- [ ] **Step 1: 环境检查**：MySQL 3306 / Redis 6379 可达；不可达则报告阻塞项并跳过本任务运行时部分。
- [ ] **Step 2: 启动**：后台 `./gradlew bootRun`；`cd frontend && npm run dev`（后台）。
- [ ] **Step 3: Playwright 走查**（student/student123 与 admin/admin123）：
  1. 学科中心 → 有套题的学科 → 「题库」显示套题卡片（名称/题数/日期）。
  2. 「开始做题」→ 做题界面：三按钮导航、题号调色板、AI 解析未保存即可展开；保存答案 → 交卷 → 结果页 → 「再练一组」回同一套题。
  3. 「查看答案」→ 浏览页逐题含答案/解析。
  4. 「随机练习」选题量/题型 → 进入做题界面。
  5. 学科「错题本」「学习记录」只显示本学科数据。
  6. admin「题目管理」新增题必选套题；Excel 导入弹套题选择。
  7. AI 解析真实调用一次返回结构化解析（顺带验证 Task 4 的 .env 链路）。
- [ ] **Step 4: 问题回修**：发现问题回对应模块修复补测后重走该项。

### Task 6: 后端 — admin 重命名/删除套题（TDD）

**Files:**
- Modify: `src/main/java/com/example/learning/question/repository/QuestionRepository.java`
- Modify: `src/main/java/com/example/learning/questionset/service/QuestionSetService.java`
- Create: `src/main/java/com/example/learning/questionset/dto/RenameSetDTO.java`
- Modify: `src/main/java/com/example/learning/questionset/controller/QuestionSetController.java`
- Test: `src/test/java/com/example/learning/questionset/service/QuestionSetServiceTest.java`（追加用例）

**Interfaces:**
- Consumes: `QuestionSetService.requirePublishedQuestionBank(Long)`（已存在）、`CacheConfig.CACHE_CATEGORIES`。
- Produces: `renameSet(Long taskId, String name)`、`deleteSet(Long taskId, boolean deleteQuestions)`；REST：`PUT /api/admin/question-sets/{taskId}`（body `{name}`）、`DELETE /api/admin/question-sets/{taskId}?deleteQuestions=`。

- [ ] **Step 1: 写失败测试**（追加到 `QuestionSetServiceTest`）

```java
    @Test
    void renameSet_updatesFileName() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        service().renameSet(1L, " 期末模拟卷 ");

        assertEquals("期末模拟卷", t.getFileName());
        verify(taskRepository).save(t);
    }

    @Test
    void renameSet_blankName_throws() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        assertThrows(BusinessException.class, () -> service().renameSet(1L, "  "));
    }

    @Test
    void deleteSet_default_unlinksQuestionsAndDeletesTask() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        service().deleteSet(1L, false);

        verify(questionRepository).clearSourceFileUrl("/upload/a.pdf");
        verify(questionRepository, never()).softDeleteBySourceFileUrl(anyString());
        verify(taskRepository).delete(t);
    }

    @Test
    void deleteSet_withQuestions_softDeletesQuestions() {
        DocumentImportTask t = task(1L, "/upload/a.pdf");
        when(taskRepository.findById(1L)).thenReturn(Optional.of(t));

        service().deleteSet(1L, true);

        verify(questionRepository).softDeleteBySourceFileUrl("/upload/a.pdf");
        verify(questionRepository, never()).clearSourceFileUrl(anyString());
        verify(taskRepository).delete(t);
    }
```

（文件顶部 import 需补 `static org.mockito.ArgumentMatchers.anyString;` 若未有。）

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew test --tests "com.example.learning.questionset.service.QuestionSetServiceTest"`
Expected: 编译失败（`renameSet`/`deleteSet`/repo 方法不存在）

- [ ] **Step 3: QuestionRepository 增加两个 @Modifying 更新**

在 `findIdsByCategoryIds` 之后追加（import 补 `org.springframework.data.jpa.repository.Modifying`）：

```java
    /** 套题管理：删除套题时解除题目关联（题目保留在分类题库） */
    @Modifying
    @Query("update Question q set q.sourceFileUrl = null where q.sourceFileUrl = :url")
    int clearSourceFileUrl(@Param("url") String url);

    /** 套题管理：删除套题时连同题目软删（status 0） */
    @Modifying
    @Query("update Question q set q.status = 0 where q.sourceFileUrl = :url and q.status = 1")
    int softDeleteBySourceFileUrl(@Param("url") String url);
```

- [ ] **Step 4: QuestionSetService 实现 renameSet / deleteSet**

import 补：

```java
import com.example.learning.config.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.transaction.annotation.Transactional;
```

`requirePublishedQuestionBank` 之前插入：

```java
    /** admin：重命名套题（展示名=任务 fileName；fileUrl 不变，题目关联不受影响） */
    @Transactional
    public void renameSet(Long taskId, String name) {
        DocumentImportTask task = requirePublishedQuestionBank(taskId);
        if (name == null || name.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "套题名称不能为空");
        }
        task.setFileName(name.trim());
        taskRepository.save(task);
    }

    /**
     * admin：删除套题。deleteQuestions=false 仅解除关联（题目保留在分类题库）；
     * true 连题目一起软删。任务行删除后套题从各列表消失。
     */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public void deleteSet(Long taskId, boolean deleteQuestions) {
        DocumentImportTask task = requirePublishedQuestionBank(taskId);
        if (deleteQuestions) {
            questionRepository.softDeleteBySourceFileUrl(task.getFileUrl());
        } else {
            questionRepository.clearSourceFileUrl(task.getFileUrl());
        }
        taskRepository.delete(task);
    }
```

- [ ] **Step 5: 跑测试确认通过**

Run: `./gradlew test --tests "com.example.learning.questionset.service.QuestionSetServiceTest"`
Expected: PASS

- [ ] **Step 6: DTO + Controller 端点**

`RenameSetDTO.java`：

```java
package com.example.learning.questionset.dto;

import jakarta.validation.constraints.NotBlank;

/** admin 重命名套题请求体 */
public record RenameSetDTO(@NotBlank(message = "套题名称不能为空") String name) {
}
```

`QuestionSetController` 追加（import 补 `jakarta.validation.Valid`、`org.springframework.web.bind.annotation.{PutMapping,DeleteMapping,RequestBody}`、`com.example.learning.questionset.dto.RenameSetDTO`）：

```java
    /** admin 重命名套题 */
    @PutMapping("/api/admin/question-sets/{taskId}")
    public Result<Void> renameSet(@PathVariable Long taskId, @Valid @RequestBody RenameSetDTO dto) {
        questionSetService.renameSet(taskId, dto.name());
        return Result.ok();
    }

    /** admin 删除套题（deleteQuestions=true 连同题目软删） */
    @DeleteMapping("/api/admin/question-sets/{taskId}")
    public Result<Void> deleteSet(@PathVariable Long taskId,
            @RequestParam(required = false, defaultValue = "false") boolean deleteQuestions) {
        questionSetService.deleteSet(taskId, deleteQuestions);
        return Result.ok();
    }
```

- [ ] **Step 7: 全量测试 + 提交**

Run: `./gradlew test`
Expected: BUILD SUCCESSFUL

```bash
git add src/main/java/com/example/learning/question/repository/QuestionRepository.java src/main/java/com/example/learning/questionset/ src/test/java/com/example/learning/questionset/
git commit -m "feat(questionset): admin 重命名/删除套题(可选连题软删)"
```

### Task 7: 前端 — admin 套题管理页

**Files:**
- Modify: `frontend/src/api/admin.ts`
- Create: `frontend/src/views/admin/AdminQuestionSetsView.vue`
- Modify: `frontend/src/router/index.ts`（admin children）
- Modify: `frontend/src/layouts/AdminLayout.vue:4-25`（菜单）

**Interfaces:**
- Consumes: `getAdminQuestionSets()`（已存在）、`put/del`（`@/utils/request`，`del` 无 params 参数——查询串拼 URL）。
- Produces: `renameQuestionSet(taskId, name)`、`deleteQuestionSet(taskId, deleteQuestions)`；路由 `/admin/question-sets`。

- [ ] **Step 1: api/admin.ts 追加（放在 getAdminQuestionSets 之后）**

```ts
/** admin 重命名套题 */
export function renameQuestionSet(taskId: number, name: string): Promise<null> {
  return put<null>(`/api/admin/question-sets/${taskId}`, { name })
}

/** admin 删除套题（deleteQuestions=true 连同题目一起软删） */
export function deleteQuestionSet(taskId: number, deleteQuestions: boolean): Promise<null> {
  return del<null>(`/api/admin/question-sets/${taskId}?deleteQuestions=${deleteQuestions}`)
}
```

- [ ] **Step 2: 创建 AdminQuestionSetsView.vue**

```vue
<template>
  <div class="admin-sets-view">
    <div class="view-toolbar">
      <p class="toolbar-hint">套题来源于「资料导入」发布的题库文档，也可在题目管理中把题目归入套题</p>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-table v-loading="loading" :data="sets" row-key="taskId">
      <el-table-column prop="taskId" label="ID" width="72" />
      <el-table-column label="学科" width="160">
        <template #default="{ row }">{{ row.subjectName || '—' }}</template>
      </el-table-column>
      <el-table-column prop="name" label="套题名称" min-width="260" show-overflow-tooltip />
      <el-table-column prop="questionCount" label="题目数" width="100" align="center" />
      <el-table-column label="操作" width="170" align="center">
        <template #default="{ row }">
          <el-button size="small" text type="primary" @click="rename(row)">重命名</el-button>
          <el-button size="small" text type="danger" @click="openDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="deleteVisible" title="删除套题" width="440px">
      <p class="delete-tip">确定删除套题「{{ deleting?.name }}」？</p>
      <el-checkbox v-model="alsoDeleteQuestions">
        同时删除套题内的 {{ deleting?.questionCount ?? 0 }} 道题目
      </el-checkbox>
      <p class="delete-sub">
        {{ alsoDeleteQuestions ? '题目将被下架（软删除）' : '题目保留在分类题库中，仅解除与套题的关联' }}
      </p>
      <template #footer>
        <el-button @click="deleteVisible = false">取消</el-button>
        <el-button type="danger" :loading="deletingBusy" @click="confirmDelete">删除</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { deleteQuestionSet, getAdminQuestionSets, renameQuestionSet } from '@/api/admin'
import type { AdminQuestionSetVO } from '@/types/api'

const sets = ref<AdminQuestionSetVO[]>([])
const loading = ref(false)
const deleteVisible = ref(false)
const deleting = ref<AdminQuestionSetVO | null>(null)
const alsoDeleteQuestions = ref(false)
const deletingBusy = ref(false)

onMounted(load)

async function load() {
  loading.value = true
  try {
    sets.value = await getAdminQuestionSets()
  } finally {
    loading.value = false
  }
}

async function rename(row: AdminQuestionSetVO) {
  try {
    const { value } = await ElMessageBox.prompt('新的套题名称', `重命名「${row.name}」`, {
      inputValue: row.name,
      inputValidator: (v: string) => (v && v.trim() ? true : '名称不能为空'),
      confirmButtonText: '保存',
      cancelButtonText: '取消',
    })
    await renameQuestionSet(row.taskId, value.trim())
    ElMessage.success('已重命名')
    load()
  } catch {
    /* 取消或拦截器已提示 */
  }
}

function openDelete(row: AdminQuestionSetVO) {
  deleting.value = row
  alsoDeleteQuestions.value = false
  deleteVisible.value = true
}

async function confirmDelete() {
  if (!deleting.value) return
  deletingBusy.value = true
  try {
    await deleteQuestionSet(deleting.value.taskId, alsoDeleteQuestions.value)
    ElMessage.success('套题已删除')
    deleteVisible.value = false
    load()
  } catch {
    /* 拦截器已提示 */
  } finally {
    deletingBusy.value = false
  }
}
</script>

<style scoped>
.view-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  margin-bottom: 16px;
}
.toolbar-hint { margin: 0; font-size: 13px; color: var(--text-500); }
.delete-tip { margin: 0 0 12px; font-size: 14px; color: var(--text-900); }
.delete-sub { margin: 8px 0 0; font-size: 12px; color: var(--text-500); }
</style>
```

- [ ] **Step 3: 路由 + 菜单**

`router/index.ts` admin children 的 `categories` 之后插入：

```ts
      {
        path: 'question-sets',
        name: 'admin-question-sets',
        component: () => import('@/views/admin/AdminQuestionSetsView.vue'),
        meta: { title: '套题管理' },
      },
```

`AdminLayout.vue`：lucide import 增加 `Layers`；`menus` 数组「分类管理」后插入：

```ts
  { to: '/admin/question-sets', label: '套题管理', icon: Layers },
```

- [ ] **Step 4: 构建验证**

Run: `cd frontend && npm run build`
Expected: 构建成功

- [ ] **Step 5: 提交**

```bash
git add frontend/src/api/admin.ts frontend/src/views/admin/AdminQuestionSetsView.vue frontend/src/router/index.ts frontend/src/layouts/AdminLayout.vue
git commit -m "feat(fe-admin): 套题管理页(重命名/删除, 可选连题删除)"
```

### Task 8: 收尾验证

- [ ] **Step 1: 全量回归**：`./gradlew test` + `cd frontend && npm run build` 均绿。
- [ ] **Step 2: 若 Task 5 服务仍在运行**：Playwright 走查 /admin/question-sets（列表、重命名、删除-仅解除关联后学习者侧套题消失、题目仍在题库）。
- [ ] **Step 3: 汇报**：提交清单、验证结果、遗留事项（密钥轮换、document_chunk 分片、学科-分类名称弱关联、study/auth 测试缺口）。

---

## Self-Review 记录

- 覆盖：分支收尾（T1-T3）、Phase 9 验证（T5）、密钥脱敏（T4）、套题管理闭环前后端（T6-T7）、回归（T8）——目标全覆盖。
- 类型一致：`renameSet(Long,String)`/`RenameSetDTO.name` ↔ `renameQuestionSet(taskId,name)` body `{name}`；`deleteSet(Long,boolean)` ↔ `deleteQuestionSet` 查询参数 `deleteQuestions`；`Result.ok()` 无参重载已确认存在；`del(url)` 无 params 参数故查询串拼 URL。
- 无占位符：所有代码步骤为完整代码；提交命令带精确路径。
- 已核事实：`/bank` 纯重定向已提交；9 处引用位置已 grep 定位；`CacheConfig.CACHE_CATEGORIES` 常量存在；`application-test.yml` 含第二把旧 key。
