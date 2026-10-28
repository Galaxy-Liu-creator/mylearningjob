<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download, FileUp, Plus } from 'lucide-vue-next'
import * as adminApi from '@/api/admin'
import LearningPagination from '@/components/LearningPagination.vue'
import * as questionApi from '@/api/question'
import { questionTypeLabel } from '@/utils/format'
import type {
  AdminQuestionSetVO,
  AdminQuestionVO,
  CategoryVO,
  ImportResultVO,
  OptionVO,
  QuestionType,
  QuestionUpsertDTO,
} from '@/types/api'

/* ================= 筛选与列表 ================= */
const categories = ref<CategoryVO[]>([])
const sets = ref<AdminQuestionSetVO[]>([])
const filterCategory = ref<number | null>(null)
const filterType = ref<QuestionType | ''>('')
const filterStatus = ref<'' | 0 | 1>('')
const filterKeyword = ref('')

const loading = ref(false)
const loadError = ref('')
const records = ref<AdminQuestionVO[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)

const typeOptions: { value: QuestionType; label: string }[] = [
  { value: 'SINGLE', label: '单选题' },
  { value: 'MULTIPLE', label: '多选题' },
  { value: 'JUDGE', label: '判断题' },
  { value: 'ESSAY', label: '简答大题' },
]

const cascaderProps = {
  value: 'id',
  label: 'name',
  children: 'children',
  checkStrictly: true,
  emitPath: false,
} as const

/** 叶子节点 children 置空，避免级联出现空面板 */
function normalizeTree(list: CategoryVO[]): CategoryVO[] {
  return list.map((item) => ({
    ...item,
    children: item.children?.length ? normalizeTree(item.children) : (undefined as unknown as CategoryVO[]),
  }))
}

const categoryOptions = computed(() => normalizeTree(categories.value))

async function loadCategories() {
  try {
    categories.value = await questionApi.getCategories()
  } catch (cause) {
    loadError.value = cause instanceof Error ? cause.message : '操作失败，请重试'
  }
}

async function loadSets() {
  try {
    sets.value = await adminApi.getAdminQuestionSets()
  } catch (cause) {
    loadError.value = cause instanceof Error ? cause.message : '操作失败，请重试'
  }
}

function setLabel(s: AdminQuestionSetVO): string {
  return `${s.subjectName || '未分学科'} / ${s.name}（${s.questionCount}题）`
}

async function loadList() {
  loading.value = true
  loadError.value = ''
  try {
    const result = await adminApi.getAdminQuestions({
      categoryId: filterCategory.value ?? undefined,
      type: filterType.value || undefined,
      status: filterStatus.value === '' ? undefined : filterStatus.value,
      keyword: filterKeyword.value.trim() || undefined,
      page: page.value,
      size: size.value,
    })
    records.value = result.records
    total.value = result.total
  } catch (cause) {
    loadError.value = cause instanceof Error ? cause.message : '读取失败，请重试'
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  loadList()
}

function resetFilters() {
  filterCategory.value = null
  filterType.value = ''
  filterStatus.value = ''
  filterKeyword.value = ''
  search()
}

/* ================= 抽屉编辑器 ================= */
const drawerOpen = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)

const LABELS = ['A', 'B', 'C', 'D', 'E', 'F']

const form = reactive({
  categoryId: null as number | null,
  type: 'SINGLE' as QuestionType,
  content: '',
  options: [
    { label: 'A', content: '' },
    { label: 'B', content: '' },
    { label: 'C', content: '' },
    { label: 'D', content: '' },
  ] as OptionVO[],
  answerSingle: '',
  answerMultiple: [] as string[],
  answerJudge: 'T' as 'T' | 'F',
  referenceAnswer: '',
  analysis: '',
  difficulty: 3,
  status: 1,
  setId: undefined as number | undefined,
})

const isChoice = computed(() => form.type === 'SINGLE' || form.type === 'MULTIPLE')

function resetForm() {
  form.categoryId = null
  form.type = 'SINGLE'
  form.content = ''
  form.options = [
    { label: 'A', content: '' },
    { label: 'B', content: '' },
    { label: 'C', content: '' },
    { label: 'D', content: '' },
  ]
  form.answerSingle = ''
  form.answerMultiple = []
  form.answerJudge = 'T'
  form.referenceAnswer = ''
  form.analysis = ''
  form.difficulty = 3
  form.status = 1
  form.setId = undefined
}

function relabel() {
  form.options = form.options.map((opt, i) => ({ ...opt, label: LABELS[i] ?? 'X' }))
  const valid = new Set(form.options.map((o) => o.label))
  if (form.answerSingle && !valid.has(form.answerSingle)) form.answerSingle = ''
  form.answerMultiple = form.answerMultiple.filter((l) => valid.has(l))
}

function addOption() {
  if (form.options.length >= 6) return
  form.options.push({ label: LABELS[form.options.length] ?? 'X', content: '' })
}

function removeOption(index: number) {
  if (form.options.length <= 2) return
  form.options.splice(index, 1)
  relabel()
}

function openCreate() {
  editingId.value = null
  resetForm()
  drawerOpen.value = true
}

async function openEdit(row: AdminQuestionVO) {
  try {
    const detail = await adminApi.getAdminQuestion(row.id)
    editingId.value = detail.id
    resetForm()
    form.categoryId = detail.categoryId
    form.type = detail.type
    form.content = detail.content
    if (detail.options.length) {
      form.options = detail.options.map((o) => ({ ...o }))
    }
    if (detail.type === 'SINGLE') form.answerSingle = detail.answer ?? ''
    if (detail.type === 'MULTIPLE') form.answerMultiple = detail.answer ? detail.answer.split(',') : []
    if (detail.type === 'JUDGE') form.answerJudge = detail.answer === 'F' ? 'F' : 'T'
    form.referenceAnswer = detail.referenceAnswer ?? ''
    form.analysis = detail.analysis ?? ''
    form.difficulty = detail.difficulty
    form.status = detail.status
    drawerOpen.value = true
  } catch (cause) {
    loadError.value = cause instanceof Error ? cause.message : '操作失败，请重试'
  }
}

function validateForm(): string {
  if (editingId.value === null && !form.setId) return '请选择所属套题'
  if (!form.categoryId) return '请选择所属分类'
  if (!form.content.trim()) return '请输入题干'
  if (isChoice.value) {
    const filled = form.options.filter((o) => o.content.trim())
    if (filled.length < 2) return '选择题至少需要 2 个有效选项'
    if (form.options.some((o) => !o.content.trim())) return '请补全或删除空白选项'
    if (form.type === 'SINGLE' && !form.answerSingle) return '请勾选单选题答案'
    if (form.type === 'MULTIPLE' && form.answerMultiple.length === 0) return '请勾选多选题答案'
  }
  return ''
}

function buildDTO(): QuestionUpsertDTO {
  let answer: string | undefined
  if (form.type === 'SINGLE') answer = form.answerSingle
  else if (form.type === 'MULTIPLE') answer = [...form.answerMultiple].sort().join(',')
  else if (form.type === 'JUDGE') answer = form.answerJudge

  return {
    categoryId: form.categoryId as number,
    type: form.type,
    content: form.content.trim(),
    options: isChoice.value ? form.options.map((o) => ({ label: o.label, content: o.content.trim() })) : [],
    answer,
    referenceAnswer: form.type === 'ESSAY' ? form.referenceAnswer.trim() || undefined : undefined,
    analysis: form.analysis.trim() || undefined,
    difficulty: form.difficulty,
    status: form.status === 1 ? 1 : 0,
    setId: form.setId,
  }
}

async function save() {
  if (saving.value) return
  const error = validateForm()
  if (error) {
    ElMessage.warning(error)
    return
  }
  saving.value = true
  try {
    if (editingId.value === null) {
      await adminApi.createQuestion(buildDTO())
      ElMessage.success('题目已创建')
    } else {
      await adminApi.updateQuestion(editingId.value, buildDTO())
      ElMessage.success('题目已更新')
    }
    drawerOpen.value = false
    loadList()
  } catch {
    // 拦截器已 Toast
  } finally {
    saving.value = false
  }
}

async function remove(row: AdminQuestionVO) {
  try {
    await ElMessageBox.confirm(
      `确定删除题目「${row.content.slice(0, 30)}…」？删除后将对学员隐藏，已有答题记录不受影响。`,
      '删除确认',
      { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await adminApi.deleteQuestion(row.id)
    ElMessage.success('已删除')
    if (records.value.length === 1 && page.value > 1) page.value -= 1
    loadList()
  } catch (cause) {
    loadError.value = cause instanceof Error ? cause.message : '操作失败，请重试'
  }
}

/* ================= Excel 导入 / 导出 ================= */
const importInput = ref<HTMLInputElement | null>(null)
const importing = ref(false)
const importResult = ref<ImportResultVO | null>(null)
const importDialogOpen = ref(false)
const importConfigOpen = ref(false)
const importSetId = ref<number | undefined>(undefined)

function openImportConfig() {
  importSetId.value = undefined
  importConfigOpen.value = true
}

function pickImportFile() {
  importInput.value?.click()
}

async function onImportFile(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (!file.name.toLowerCase().endsWith('.xlsx')) {
    ElMessage.warning('请选择 .xlsx 格式的 Excel 文件')
    return
  }
  importing.value = true
  try {
    importResult.value = await adminApi.importQuestions(file, importSetId.value)
    importConfigOpen.value = false
    importDialogOpen.value = true
    loadList()
  } catch {
    // 拦截器已 Toast
  } finally {
    importing.value = false
  }
}

const exporting = ref(false)

async function exportExcel() {
  exporting.value = true
  try {
    await adminApi.exportQuestions(filterCategory.value ?? undefined)
    ElMessage.success('导出任务已开始下载')
  } catch {
    ElMessage.error('导出失败，请稍后重试')
  } finally {
    exporting.value = false
  }
}

onMounted(() => {
  loadCategories()
  loadSets()
  loadList()
})
</script>

<template>
  <div class="admin-questions" data-testid="admin-questions-page">
    <div v-if="loadError" class="learning-error" role="alert">{{ loadError }}<button type="button" class="learning-button is-outline" @click="loadList">重新加载</button></div>
    <!-- 筛选行 + 操作 -->
    <div class="toolbar-card">
      <div class="filter-row">
        <el-cascader
          v-model="filterCategory"
          :options="categoryOptions"
          :props="cascaderProps"
          placeholder="全部分类" aria-label="筛选分类"
          clearable
          style="width: 200px"
        />
        <el-select v-model="filterType" placeholder="全部题型" aria-label="筛选题型" clearable style="width: 140px">
          <el-option v-for="opt in typeOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
        </el-select>
        <el-select v-model="filterStatus" placeholder="全部状态" aria-label="筛选题目状态" clearable style="width: 130px">
          <el-option label="已上架" :value="1" />
          <el-option label="已下架" :value="0" />
        </el-select>
        <el-input
          v-model="filterKeyword"
          placeholder="题干关键词" aria-label="搜索题干"
          clearable
          style="width: 220px"
          @keyup.enter="search"
        />
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>

      <div class="action-row">
        <el-button type="primary" @click="openCreate">
          <Plus :size="15" :stroke-width="2" style="margin-right: 5px" /> 新增题目
        </el-button>
        <el-button :loading="importing" @click="openImportConfig">
          <FileUp :size="15" :stroke-width="2" style="margin-right: 5px" /> 导入 Excel
        </el-button>
        <el-button :loading="exporting" @click="exportExcel">
          <Download :size="15" :stroke-width="2" style="margin-right: 5px" /> 导出
        </el-button>
        <input
          ref="importInput"
          type="file"
          accept=".xlsx"
          class="visually-hidden"
          aria-label="选择 Excel 文件"
          @change="onImportFile"
        />
      </div>
    </div>

    <!-- 表格 -->
    <div class="table-card" role="region" aria-label="admin-questions 数据表" tabindex="0">
      <el-table v-loading="loading" :data="records" stripe style="width: 100%">
        <el-table-column prop="id" label="ID" width="76" />
        <el-table-column label="题干" min-width="260">
          <template #default="{ row }">
            <span class="cell-content">{{ row.content }}</span>
          </template>
        </el-table-column>
        <el-table-column label="题型" width="110">
          <template #default="{ row }">
            {{ questionTypeLabel(row.type) }}
          </template>
        </el-table-column>
        <el-table-column prop="categoryName" label="分类" width="140" />
        <el-table-column label="难度" width="90">
          <template #default="{ row }">
            <span class="font-mono">{{ row.difficulty }} / 5</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="92">
          <template #default="{ row }">
            <span>
              {{ row.status === 1 ? '上架' : '下架' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="170" />
        <el-table-column label="操作" width="140" align="right" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager-row">
        <label class="admin-page-size">每页<select v-model.number="size" aria-label="每页条数" @change="search"><option v-for="option in [10,20,50]" :key="option" :value="option">{{ option }}</option></select>条</label>
        <LearningPagination :page="page" :total="total" :size="size" @update:page="page = $event; loadList()" />
      </div>
    </div>

    <!-- 抽屉编辑器 -->
    <el-drawer
      class="operations-drawer"
      v-model="drawerOpen"
      :title="editingId === null ? '新增题目' : `编辑题目 #${editingId}`"
      size="min(560px, calc(100vw - 24px))"
      :before-close="(done: () => void) => { if (!saving) done() }"
      :close-on-press-escape="!saving"
      :show-close="!saving"
      destroy-on-close
    >
      <el-form :disabled="saving" label-position="top">
        <el-form-item label="所属套题" required>
          <el-select v-model="form.setId" placeholder="选择套题（题目将归入该套题）" filterable style="width: 100%">
            <el-option v-for="s in sets" :key="s.taskId" :label="setLabel(s)" :value="s.taskId" />
          </el-select>
        </el-form-item>

        <el-form-item label="所属分类" required>
          <el-cascader
            v-model="form.categoryId"
            :options="categoryOptions"
            :props="cascaderProps"
            placeholder="选择分类"
            style="width: 100%"
          />
        </el-form-item>

        <el-form-item label="题型" required>
          <el-radio-group v-model="form.type">
            <el-radio-button v-for="opt in typeOptions" :key="opt.value" :value="opt.value">
              {{ opt.label }}
            </el-radio-button>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="题干" required>
          <el-input v-model="form.content" type="textarea" :rows="4" placeholder="输入题干内容" />
        </el-form-item>

        <!-- 动态选项编辑 -->
        <el-form-item v-if="isChoice" label="选项（2-6 项）" required>
          <div class="option-editor">
            <div v-for="(opt, i) in form.options" :key="i" class="option-row">
              <span class="option-label font-mono">{{ opt.label }}</span>
              <el-input :aria-label="`选项 ${opt.label} 内容`" v-model="opt.content" placeholder="选项内容" />
              <el-button
                link
                type="danger"
                :disabled="form.options.length <= 2"
                @click="removeOption(i)"
              >
                删除
              </el-button>
            </div>
            <el-button v-if="form.options.length < 6" plain size="small" @click="addOption">
              添加选项
            </el-button>
          </div>
        </el-form-item>

        <!-- 按题型切换答案控件 -->
        <el-form-item v-if="form.type === 'SINGLE'" label="正确答案" required>
          <el-radio-group v-model="form.answerSingle">
            <el-radio v-for="opt in form.options" :key="opt.label" :value="opt.label">
              {{ opt.label }}
            </el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item v-else-if="form.type === 'MULTIPLE'" label="正确答案（多选）" required>
          <el-checkbox-group v-model="form.answerMultiple">
            <el-checkbox v-for="opt in form.options" :key="opt.label" :value="opt.label">
              {{ opt.label }}
            </el-checkbox>
          </el-checkbox-group>
        </el-form-item>

        <el-form-item v-else-if="form.type === 'JUDGE'" label="正确答案" required>
          <el-radio-group v-model="form.answerJudge">
            <el-radio-button value="T">正确（T）</el-radio-button>
            <el-radio-button value="F">错误（F）</el-radio-button>
          </el-radio-group>
        </el-form-item>

        <el-form-item v-else label="参考答案">
          <el-input
            v-model="form.referenceAnswer"
            type="textarea"
            :rows="4"
            placeholder="大题参考答案（供学员对照自评）"
          />
        </el-form-item>

        <el-form-item label="解析">
          <el-input v-model="form.analysis" type="textarea" :rows="3" placeholder="题目解析（可选）" />
        </el-form-item>

        <el-form-item label="难度">
          <el-rate v-model="form.difficulty" :max="5" />
        </el-form-item>

        <el-form-item label="状态">
          <el-switch
            v-model="form.status"
            :active-value="1"
            :inactive-value="0"
            active-text="上架"
            inactive-text="下架"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button :disabled="saving" @click="drawerOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-drawer>

    <!-- 导入配置：选择套题 -->
    <el-dialog class="operations-dialog" append-to-body v-model="importConfigOpen" title="导入题目到套题" width="480px">
      <el-form label-position="top">
        <el-form-item label="所属套题" required>
          <el-select v-model="importSetId" placeholder="选择套题" filterable style="width: 100%">
            <el-option v-for="s in sets" :key="s.taskId" :label="setLabel(s)" :value="s.taskId" />
          </el-select>
        </el-form-item>

      </el-form>
      <template #footer>
        <el-button @click="importConfigOpen = false">取消</el-button>
        <el-button type="primary" :loading="importing" :disabled="!importSetId" @click="pickImportFile">
          选择文件并导入
        </el-button>
      </template>
    </el-dialog>

    <!-- 导入结果 -->
    <el-dialog class="operations-dialog" append-to-body v-model="importDialogOpen" title="Excel 导入结果" width="520px">
      <div v-if="importResult" class="import-result">
        <p class="import-summary">
          成功导入 <strong class="ok">{{ importResult.successCount }}</strong> 条，
          失败 <strong class="fail">{{ importResult.failCount }}</strong> 条。
        </p>
        <el-table
          v-if="importResult.errors.length"
          :data="importResult.errors"
          size="small"
          max-height="280"
        >
          <el-table-column prop="row" label="行号" width="80" />
          <el-table-column prop="message" label="失败原因" />
        </el-table>
      </div>
      <template #footer>
        <el-button type="primary" @click="importDialogOpen = false">知道了</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.admin-questions {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.toolbar-card {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  padding: 18px 20px;
}

.filter-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.action-row {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.table-card {
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  padding: 16px;
}

.cell-content {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 13px;
  line-height: 20px;
}

.pager-row {
  display: flex;
  justify-content: flex-end;
  padding: 16px 8px 4px;
}

.option-editor {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
}

.option-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.option-label {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  flex-shrink: 0;
  border-radius: 6px;
  background: var(--primary-100);
  color: var(--primary-700);
  font-size: 13px;
  font-weight: 700;
}

.import-summary {
  font-size: 14px;
  margin-bottom: 14px;
}

.import-summary .ok { color: var(--success-600); font-size: 18px; }
.import-summary .fail { color: var(--danger-600); font-size: 18px; }

.import-hint { font-size: 13px; color: var(--text-500); margin: 4px 0 0; }
</style>
