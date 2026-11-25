<template>
  <div class="upload-page" data-testid="import-upload-page">
    <LearningPageHeader title="资料入库" />
    <nav class="upload-tabs" aria-label="资料入库操作"><button type="button" :aria-current="uploads.tab === 'upload' ? 'page' : undefined" @click="uploads.tab = 'upload'">上传资料</button><button type="button" :aria-current="uploads.tab === 'history' ? 'page' : undefined" @click="openHistory">上传历史</button></nav>
    <div v-if="uploads.tab === 'upload'" class="upload-grid">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" class="upload-form" :disabled="busy">
        <section class="form-section">
          <h2><span class="step-number font-mono">01</span>选择资料类型</h2>
          <fieldset class="type-options"><legend class="visually-hidden">导入类型</legend>
            <label class="type-option" :class="{ selected: form.importType === 'QUESTION_BANK' }">
              <input v-model="form.importType" type="radio" value="QUESTION_BANK" :disabled="busy" />
              <BookOpen :size="24" :stroke-width="1.6" aria-hidden="true" /><span><strong>题库资料</strong><small>习题、试卷与答案解析</small></span><span class="radio-dot" aria-hidden="true"></span>
            </label>
            <label class="type-option" :class="{ selected: form.importType === 'LEARNING_RESOURCE' }">
              <input v-model="form.importType" type="radio" value="LEARNING_RESOURCE" :disabled="busy" />
              <FileText :size="24" :stroke-width="1.6" aria-hidden="true" /><span><strong>学习资源</strong><small>教案、讲义与知识笔记</small></span><span class="radio-dot" aria-hidden="true"></span>
            </label>
          </fieldset>
          <p class="field-hint">{{ form.importType === 'QUESTION_BANK' ? '识别题目、选项、答案和解析，整理为可练习的题库。' : 'PDF/Word/PPT 将智能整理为知识板块；Markdown (.md) 跳过 AI 抽取，直接按原文与标题目录展示。' }}</p>
        </section>
        <section class="form-section">
          <h2><span class="step-number font-mono">02</span>归档与分类</h2>
          <div class="field-pair">
            <el-form-item label="所属学科" prop="subjectId">
              <EditableCombobox
                :model-value="subjectText"
                :options="subjectOptions"
                :selected-id="typeof form.subjectId === 'number' ? form.subjectId : null"
                placeholder="输入或下拉选择学科"
                aria-label="所属学科"
                :disabled="busy"
                :new-value-hint="subjectText.trim() ? `将按新学科「${subjectText.trim()}」提交` : ''"
                @update:model-value="onSubjectInput"
                @select="onSubjectSelect"
                @clear="onSubjectClear"
              />
            </el-form-item>
            <el-form-item label="资料分类（选填）" prop="categoryId">
              <EditableCombobox
                :model-value="categoryText"
                :options="categoryOptions"
                :selected-id="typeof form.categoryId === 'number' ? form.categoryId : null"
                :placeholder="isNewSubject ? '输入新分类名称（留空按章节分类）' : '输入或下拉选择分类（选填）'"
                aria-label="资料分类"
                :disabled="busy"
                :loading="categoriesLoading"
                :new-value-hint="categoryText.trim() ? `将按新分类「${categoryText.trim()}」提交` : ''"
                @update:model-value="onCategoryInput"
                @select="onCategorySelect"
                @clear="onCategoryClear"
              />
            </el-form-item>
          </div>
          <p class="field-hint">{{ targetHint }}</p>
        </section>
        <section class="form-section file-section">
          <h2><span class="step-number font-mono">03</span>上传源文件</h2>
          <el-form-item prop="fileName" class="file-form-item">
            <div class="file-zone" :class="{ 'is-dragging': dragging, 'has-file': selectedFile, 'has-error': uploads.error }" @dragover.prevent="dragging = !busy" @dragleave.prevent="dragging = false" @drop.prevent="onDrop">
              <input ref="fileInput" type="file" class="visually-hidden" :accept="fileAccept" :disabled="busy" tabindex="-1" aria-label="选择资料文件" @change="onFileChange" />
              <template v-if="!selectedFile">
                <CloudUpload :size="32" :stroke-width="1.4" class="upload-cloud" aria-hidden="true" />
                <p class="drop-title">将资料拖放至此，或 <button type="button" :disabled="busy" @click="fileInput?.click()">选择文件</button></p>
                <p class="file-caption">{{ fileCaption }}</p>
              </template>
              <template v-else>
                <div class="file-icon"><FileText :size="28" :stroke-width="1.5" aria-hidden="true" /></div>
                <div class="file-details"><strong>{{ selectedFile.name }}</strong><p class="font-mono">{{ selectedSize }}</p><span class="file-status" role="status">{{ isMarkdownSelected ? '已选择 Markdown 讲义，将跳过 AI 抽取并按原文与标题目录直接导入' : '已选择，开始入库后会在后台上传' }}</span></div>
                <button type="button" class="change-file" :disabled="busy" @click="fileInput?.click()">更换文件</button><button type="button" class="remove-file" aria-label="移除文件" :disabled="busy" @click="removeFile"><X :size="18" /></button>
              </template>
            </div>
          </el-form-item>
          <p class="field-hint"><ShieldCheck :size="14" aria-hidden="true" />{{ isMarkdownSelected ? '请上传有权使用的资料；将按 Markdown 标题层级自动生成阅读台右侧目录。' : '请上传有权使用的资料；清晰的文字与完整的页码有助于准确识别。' }}</p>
        </section>
        <p v-if="uploads.error" class="upload-error" role="alert">{{ uploads.error }}</p>
        <div class="submit-row"><AppButton :loading="busy" @click="handleSubmit"><CloudUpload :size="17" aria-hidden="true" />{{ busy ? '正在创建上传记录…' : (isMarkdownSelected ? '开始直接导入' : '开始智能入库') }}<ArrowRight v-if="!busy" :size="17" aria-hidden="true" /></AppButton><AppButton variant="secondary" :disabled="busy" @click="handleReset"><RotateCcw :size="15" aria-hidden="true" />重置</AppButton></div>
      </el-form>
      <aside class="upload-guide" aria-label="资料上传指南">
        <section class="guide-section"><h2>导入须知</h2><ul class="recognition-tips"><li>题库支持 PDF、DOC、DOCX、PPT 与 PPTX；学习资源额外支持 Markdown（.md），单个文件不超过 20 MB。</li><li>Markdown 讲义跳过 AI 抽取，直接按原文本展示并自动生成右侧目录导航。</li><li>处理完成后核对预览内容，再发布到系统。</li></ul></section>
        <section class="guide-section recent-imports"><div class="recent-imports-heading"><h2>最近导入记录</h2><button type="button" class="learning-text-link" @click="openHistory">查看全部<ArrowRight :size="14" aria-hidden="true" /></button></div><p v-if="uploads.historyLoading && !uploads.records.length" role="status">加载记录…</p><p v-else-if="uploads.historyError" class="learning-error" role="alert">{{ uploads.historyError }}<button type="button" @click="uploads.refreshHistory()">重试</button></p><ul v-else-if="uploads.records.length"><li v-for="record in uploads.records.slice(0,5)" :key="record.id"><FileText :size="19" aria-hidden="true" /><div><RouterLink v-if="record.canPreview" :to="`/import/${record.taskId}/preview`">{{ record.fileName }}</RouterLink><strong v-else>{{ record.fileName }}</strong><span :class="{ 'is-failed': record.status === 'FAILED' || record.status === 'REJECTED' }">{{ statusText(record.status) }}</span></div></li></ul><p v-else>暂无导入记录</p></section>
      </aside>
    </div>
    <section v-else class="history-panel" aria-label="上传历史">
      <input ref="retryFileInput" type="file" class="visually-hidden" :accept="retryFileAccept" tabindex="-1" aria-label="重新选择资料文件" @change="onRetryFileChange" />
      <form class="history-controls" @submit.prevent="searchHistory">
        <label class="history-search"><span class="visually-hidden">搜索上传文件</span><input v-model="uploads.params.keyword" maxlength="200" placeholder="搜索文件名" /></label>
        <el-select v-model="uploads.params.subjectId" clearable placeholder="全部学科" aria-label="筛选上传学科" @change="searchHistory"><el-option v-for="subject in subjects" :key="subject.id" :label="subject.name" :value="subject.id" /></el-select>
        <el-select v-model="uploads.params.group" aria-label="筛选上传状态" @change="searchHistory"><el-option label="全部状态" value="ALL" /><el-option label="处理中" value="ACTIVE" /><el-option label="已完成" value="DONE" /><el-option label="失败" value="FAILED" /></el-select>
        <button type="submit" class="learning-button is-outline">搜索</button>
      </form>
      <p v-if="uploads.historyError" class="learning-error" role="alert">{{ uploads.historyError }}<button type="button" class="learning-button is-outline" @click="uploads.refreshHistory()">重新加载</button></p>
      <el-skeleton v-if="uploads.historyLoading && !uploads.records.length" :rows="5" aria-label="读取上传历史" />
      <p v-else-if="!uploads.records.length" class="history-empty">暂无上传记录</p>
      <div v-else class="history-table-wrap" tabindex="0" role="region" aria-label="上传历史记录"><table class="history-table"><thead><tr><th scope="col">文件</th><th scope="col">学科</th><th scope="col">状态</th><th scope="col">操作</th></tr></thead><tbody><tr v-for="record in uploads.records" :key="record.id">
        <td class="history-file"><RouterLink v-if="record.canPreview" :to="`/import/${record.taskId}/preview`">{{ record.fileName }}</RouterLink><strong v-else>{{ record.fileName }}</strong><small>{{ record.importType === 'QUESTION_BANK' ? '题库资料' : '学习资源' }}<template v-if="record.sizeBytes"> · {{ fileSize(record.sizeBytes) }}</template></small><p v-if="record.errorMessage" class="history-failure">{{ record.failureStage ? `${failureStage(record.failureStage)}：` : '' }}{{ record.errorMessage }}</p><p v-else-if="record.status === 'REJECTED' && record.reviewReason" class="history-failure">驳回原因：{{ record.reviewReason }}</p></td>
        <td><span>{{ record.subjectName }}</span><span v-if="record.subjectReviewStatus === 'PENDING'" class="subject-pending-badge">待审学科</span><small v-if="record.requestedCategoryName">新分类：{{ record.requestedCategoryName }}</small></td><td><span :class="{ 'is-failed': record.status === 'FAILED' || record.status === 'REJECTED', 'is-active-status': isActiveStatus(record.status) }">{{ statusText(record.status) }}<template v-if="record.status === 'UPLOADING' && uploads.progress[record.id] !== undefined"> {{ uploads.progress[record.id] }}%</template></span><progress v-if="record.status === 'UPLOADING' && uploads.progress[record.id] !== undefined" :value="uploads.progress[record.id]" max="100" :aria-label="`${record.fileName} 上传进度`" /><progress v-else-if="isServerProcessing(record.status)" class="is-indeterminate" :aria-label="`${record.fileName} 处理进度`" /><small v-if="record.phase === 'LEGACY'">历史任务</small></td>
        <td class="history-actions"><div class="history-action-group"><RouterLink v-if="record.canPreview" :to="`/import/${record.taskId}/preview`">{{ record.status === 'REJECTED' ? '查看并重提' : '查看预览' }}</RouterLink><button v-if="record.status === 'FAILED'" type="button" :disabled="uploads.isRowBusy(record.id)" @click="handleRetryRow(record)">{{ uploads.isRowBusy(record.id) ? '重试中…' : '重新上传' }}</button><button type="button" class="history-delete-btn" :disabled="isDeleteDisabled(record)" @click="handleDeleteRow(record)">删除</button></div></td>
      </tr></tbody></table></div>
      <LearningPagination :page="uploads.params.page" :total="uploads.total" :size="uploads.params.size" @update:page="changePage" />
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { storeToRefs } from 'pinia'
import { RouterLink, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { ArrowRight, BookOpen, CloudUpload, FileText, RotateCcw, ShieldCheck, X } from 'lucide-vue-next'
import { getSubjects } from '@/api/subject'
import { getCategories } from '@/api/question'
import type { SubjectVO } from '@/api/subject'
import type { CategoryVO } from '@/types/api'
import { useImportUploadsStore } from '@/stores/importUploads'
import { useUserStore } from '@/stores/user'
import AppButton from '@/components/AppButton.vue'
import EditableCombobox, { type ComboboxOption } from '@/components/EditableCombobox.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import LearningPagination from '@/components/LearningPagination.vue'

const route = useRoute(), uploads = useImportUploadsStore(), userStore = useUserStore()
const { selectedFile } = storeToRefs(uploads)
const form = uploads.draft, formRef = ref<FormInstance>(), fileInput = ref<HTMLInputElement>(), retryFileInput = ref<HTMLInputElement>(), pendingRetryRecord = ref<import('@/api/importUploads').ImportUploadRecord | null>(null)
const subjects = ref<SubjectVO[]>([]), categories = ref<CategoryVO[]>([]), dragging = ref(false)
const categoriesLoading = ref(false)
let categoryLoadSeq = 0

const busy = computed(() => uploads.starting)
const enabledSubjects = computed(() => subjects.value.filter(subject => subject.status === 1))
const newSubjectLabel = computed(() => (typeof form.subjectId === 'string' ? form.subjectId.trim() : ''))
const isNewSubject = computed(() => Boolean(newSubjectLabel.value))
const targetHint = computed(() => {
  if (isNewSubject.value) {
    return userStore.isAdmin
      ? `将自动创建新学科「${newSubjectLabel.value}」，新分类将在发布时创建。`
      : `将提交新学科「${newSubjectLabel.value}」申请，管理员审核通过后公开。`
  }
  return '可选择已有学科，或直接输入新学科与新分类名称。'
})
const subjectText = ref('')
const categoryText = ref('')
const subjectOptions = computed<ComboboxOption[]>(() =>
  enabledSubjects.value.map(subject => ({ id: subject.id, label: subject.name, fillValue: subject.name })),
)
const flatCategories = computed(() =>
  categories.value.flatMap(top => [
    { id: top.id, name: top.name, label: top.name, isChild: false },
    ...(top.children ?? []).map(child => ({
      id: child.id,
      name: child.name,
      label: `${top.name} / ${child.name}`,
      isChild: true,
    })),
  ]),
)
const categoryOptions = computed<ComboboxOption[]>(() =>
  flatCategories.value.map(c => ({ id: c.id, label: c.label, fillValue: c.name })),
)
const MARKDOWN_FILE_RE = /\.(md|markdown)$/i
const STANDARD_DOC_RE = /\.(pdf|docx?|pptx?)$/i
const RESOURCE_DOC_RE = /\.(pdf|docx?|pptx?|md|markdown)$/i

const isMarkdownSelected = computed(() => Boolean(selectedFile.value && MARKDOWN_FILE_RE.test(selectedFile.value.name)))
const fileAccept = computed(() =>
  form.importType === 'LEARNING_RESOURCE'
    ? '.pdf,.doc,.docx,.ppt,.pptx,.md,.markdown'
    : '.pdf,.doc,.docx,.ppt,.pptx',
)
const retryFileAccept = computed(() =>
  pendingRetryRecord.value?.importType === 'LEARNING_RESOURCE'
    ? '.pdf,.doc,.docx,.ppt,.pptx,.md,.markdown'
    : '.pdf,.doc,.docx,.ppt,.pptx',
)
const fileCaption = computed(() =>
  form.importType === 'LEARNING_RESOURCE'
    ? 'PDF / Word / PowerPoint / Markdown (.md) · 单个文件不超过 20 MB'
    : 'PDF / Word / PowerPoint · 单个文件不超过 20 MB',
)
const selectedSize = computed(() => selectedFile.value ? fileSize(selectedFile.value.size) : '')

const rules: FormRules = {
  subjectId: [{
    required: true,
    trigger: 'change',
    validator: (_rule, value, callback) => {
      if (typeof value === 'number' && Number.isInteger(value) && value > 0) return callback()
      if (typeof value === 'string') {
        const trimmed = value.trim()
        if (!trimmed) return callback(new Error('请选择已有学科或输入新学科名称'))
        if (trimmed.length > 50) return callback(new Error('学科名称不能超过 50 个字符'))
        return callback()
      }
      callback(new Error('请选择已有学科或输入新学科名称'))
    },
  }],
  categoryId: [{
    trigger: 'change',
    validator: (_rule, value, callback) => {
      if (typeof value === 'string' && value.trim().length > 50) {
        return callback(new Error('资料分类名称不能超过 50 个字符'))
      }
      callback()
    },
  }],
  fileName: [{ required: true, message: '请选择资料文件', trigger: 'change' }],
}

function matchCategoryByText(raw: string) {
  const trimmed = raw.trim().toLocaleLowerCase()
  if (!trimmed) return undefined
  return (
    flatCategories.value.find(c => c.label.trim().toLocaleLowerCase() === trimmed) ??
    flatCategories.value.find(c => c.isChild && c.name.trim().toLocaleLowerCase() === trimmed) ??
    flatCategories.value.find(c => c.name.trim().toLocaleLowerCase() === trimmed)
  )
}

function normalizeSubjectInput(value: number | string | undefined) {
  if (typeof value !== 'string') return
  const trimmed = value.trim()
  if (!trimmed) { form.subjectId = undefined; return }
  const matched = enabledSubjects.value.find(subject => subject.name.trim().toLowerCase() === trimmed.toLowerCase())
  if (matched) form.subjectId = matched.id
  else if (value !== trimmed) form.subjectId = trimmed
}

function onSubjectInput(value: string) {
  subjectText.value = value
  const trimmed = value.trim()
  if (!trimmed) {
    form.subjectId = undefined
  } else {
    const matched = enabledSubjects.value.find(subject => subject.name.trim().toLowerCase() === trimmed.toLowerCase())
    form.subjectId = matched ? matched.id : trimmed
  }
  formRef.value?.clearValidate('subjectId')
}

function onSubjectSelect(option: ComboboxOption) {
  subjectText.value = option.fillValue ?? option.label
  form.subjectId = option.id
  formRef.value?.clearValidate('subjectId')
}

function onSubjectClear() {
  subjectText.value = ''
  form.subjectId = undefined
}

function onCategoryInput(value: string) {
  categoryText.value = value
  const trimmed = value.trim()
  if (!trimmed) {
    form.categoryId = undefined
  } else {
    const matched = matchCategoryByText(trimmed)
    form.categoryId = matched ? matched.id : trimmed
  }
  formRef.value?.clearValidate('categoryId')
}

function onCategorySelect(option: ComboboxOption) {
  categoryText.value = option.fillValue ?? option.label
  form.categoryId = option.id
  formRef.value?.clearValidate('categoryId')
}

function onCategoryClear() {
  categoryText.value = ''
  form.categoryId = undefined
}

function syncTextFromDraft() {
  if (typeof form.subjectId === 'number') {
    const matched = enabledSubjects.value.find(s => s.id === form.subjectId)
    if (matched && subjectText.value.trim().toLowerCase() !== matched.name.trim().toLowerCase()) {
      subjectText.value = matched.name
    }
  } else if (typeof form.subjectId === 'string') {
    if (subjectText.value.trim() !== form.subjectId.trim()) {
      subjectText.value = form.subjectId
    }
  } else if (!form.subjectId && subjectText.value) {
    subjectText.value = ''
  }

  if (typeof form.categoryId === 'number') {
    const matched = flatCategories.value.find(c => c.id === form.categoryId)
    if (matched) categoryText.value = matched.name
  } else if (typeof form.categoryId === 'string') {
    if (categoryText.value.trim() !== form.categoryId.trim()) {
      categoryText.value = form.categoryId
    }
  } else if (!form.categoryId && categoryText.value) {
    categoryText.value = ''
  }
}

async function loadCategoriesForSubject(subjectId: number) {
  const seq = ++categoryLoadSeq
  categoriesLoading.value = true
  try {
    const tree = await getCategories(subjectId)
    if (seq !== categoryLoadSeq) return
    categories.value = tree
    if (typeof form.categoryId === 'number') {
      const matched = flatCategories.value.find(c => c.id === form.categoryId)
      if (!matched) {
        form.categoryId = undefined
        categoryText.value = ''
      } else {
        categoryText.value = matched.name
      }
    } else if (typeof form.categoryId === 'string' && form.categoryId.trim()) {
      const matched = matchCategoryByText(form.categoryId)
      if (matched) form.categoryId = matched.id
    }
  } catch {
    if (seq !== categoryLoadSeq) return
    categories.value = []
    ElMessage.error('加载该学科分类失败，请重新选择或直接输入新分类')
  } finally {
    if (seq === categoryLoadSeq) categoriesLoading.value = false
  }
}

watch([enabledSubjects, () => form.subjectId], ([, value]) => {
  if (typeof value === 'number' && Number.isInteger(value) && value > 0) {
    const matched = enabledSubjects.value.find(s => s.id === value)
    if (matched && subjectText.value.trim().toLowerCase() !== matched.name.trim().toLowerCase()) {
      subjectText.value = matched.name
    }
  } else if (typeof value === 'string' && subjectText.value.trim() !== value.trim()) {
    subjectText.value = value
  } else if (value === undefined && subjectText.value !== '') {
    subjectText.value = ''
  }
}, { immediate: true })

watch(() => form.subjectId, (value) => {
  if (typeof value === 'number' && Number.isInteger(value) && value > 0) {
    void loadCategoriesForSubject(value)
  } else {
    categoryLoadSeq++
    categories.value = []
    categoriesLoading.value = false
    if (typeof form.categoryId === 'number') {
      form.categoryId = undefined
      categoryText.value = ''
    }
  }
}, { immediate: true })

watch(() => form.categoryId, (value) => {
  if (value === undefined && categoryText.value !== '') {
    categoryText.value = ''
  }
})

watch(() => form.importType, (type) => {
  if (type === 'QUESTION_BANK' && selectedFile.value && MARKDOWN_FILE_RE.test(selectedFile.value.name)) {
    uploads.selectFile(null)
    ElMessage.warning('题库资料不支持 Markdown，已清空所选文件；如需直接导入 Markdown 讲义请保持「学习资源」')
  }
})

function validateFileForImportType(file: File, importType: string): string | null {
  if (importType === 'LEARNING_RESOURCE') {
    if (!RESOURCE_DOC_RE.test(file.name)) return '请选择 PDF、Word、PPT 或 Markdown (.md) 格式的文件'
  } else {
    if (MARKDOWN_FILE_RE.test(file.name)) return 'Markdown 文件仅支持作为「学习资源」直接导入，请先切换资料类型'
    if (!STANDARD_DOC_RE.test(file.name)) return '请选择 PDF、Word 或 PPT 格式的文件'
  }
  if (!file.size || file.size > 20 * 1024 * 1024) return '请选择非空且不超过 20 MB 的文件，超大资料请按章节拆分'
  return null
}

function fileSize(bytes: number) { return bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(2)} MB` : `${Math.max(1, Math.ceil(bytes / 1024))} KB` }
function statusText(value: string) { return ({ UPLOADING: '上传中', VERIFYING: '安全检查中', QUEUED: '等待处理', RUNNING: '处理中', UPLOADED: '已上传', PARSING: '文档解析中', AI_EXTRACTING: 'AI 整理中', REVIEWING: '待核对', REJECTED: '已驳回', PUBLISHED: '已发布', ARCHIVED: '已归档', DONE: '已完成', FAILED: '失败' } as Record<string, string>)[value] ?? value }
function failureStage(value: string) { return ({ UPLOAD: '文件上传', PARSE: '文档解析', AI_EXTRACT: 'AI 整理', PROCESS: '后台处理' } as Record<string, string>)[value] ?? '处理' }
function selectFile(file?: File) {
  if (!file || busy.value) return
  const err = validateFileForImportType(file, form.importType)
  if (err) return void ElMessage.error(err)
  uploads.selectFile(file); formRef.value?.clearValidate('fileName')
}
function onFileChange(event: Event) { const input = event.target as HTMLInputElement; selectFile(input.files?.[0]); input.value = '' }
function onDrop(event: DragEvent) { dragging.value = false; selectFile(event.dataTransfer?.files[0]) }
function removeFile() { uploads.selectFile(null) }
async function handleSubmit() {
  if (busy.value || !formRef.value) return
  normalizeSubjectInput(form.subjectId)
  try { await formRef.value.validate() } catch { return }
  if (typeof form.categoryId === 'string') {
    const trimmed = form.categoryId.trim()
    const found = matchCategoryByText(trimmed)
    if (found) form.categoryId = found.id
    else form.categoryId = trimmed || undefined
  }
  const submittedNewSubject = typeof form.subjectId === 'string'
  const ok = await uploads.start()
  if (ok && submittedNewSubject && userStore.isAdmin) {
    try { subjects.value = await getSubjects() } catch { /* 列表刷新失败不阻断已发起的上传 */ }
  }
}
function handleReset() { uploads.reset(); applyQueryPrefill(); formRef.value?.clearValidate() }
function applyQueryPrefill() {
  if (selectedFile.value || form.subjectId) return
  const id = Number(route.query.subjectId)
  if (Number.isInteger(id) && id > 0) form.subjectId = id
  if (route.query.importType === 'QUESTION_BANK' || route.query.importType === 'LEARNING_RESOURCE') form.importType = route.query.importType
}
function isActiveStatus(status: string) {
  return ['UPLOADING', 'VERIFYING', 'QUEUED', 'RUNNING', 'UPLOADED', 'PARSING', 'AI_EXTRACTING'].includes(status)
}
function isServerProcessing(status: string) {
  return ['VERIFYING', 'QUEUED', 'RUNNING', 'UPLOADED', 'PARSING', 'AI_EXTRACTING'].includes(status)
}
function isDeleteDisabled(record: import('@/api/importUploads').ImportUploadRecord) {
  return uploads.isRowBusy(record.id) || ['VERIFYING', 'RUNNING'].includes(record.phase)
}
async function handleRetryRow(record: import('@/api/importUploads').ImportUploadRecord) {
  if (uploads.isRowBusy(record.id)) return
  if (uploads.canRetryWithoutFile(record)) {
    await uploads.retryInPlace(record)
    return
  }
  pendingRetryRecord.value = record
  retryFileInput.value?.click()
}
async function onRetryFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  const target = pendingRetryRecord.value
  pendingRetryRecord.value = null
  if (!file || !target) return
  const err = validateFileForImportType(file, target.importType)
  if (err) return void ElMessage.error(err)
  await uploads.retryInPlace(target, file)
}
async function handleDeleteRow(record: import('@/api/importUploads').ImportUploadRecord) {
  if (isDeleteDisabled(record)) return
  const keepsPublished = ['PUBLISHED', 'ARCHIVED', 'REVIEWING', 'REJECTED'].includes(record.status) || record.phase === 'LEGACY'
  const content = keepsPublished
    ? `确定删除「${record.fileName}」的上传记录吗？仅从上传历史移除，不会删除已发布的题库或学习资源。`
    : `确定删除「${record.fileName}」的上传记录吗？删除后无法恢复。`
  try {
    await ElMessageBox.confirm(content, '删除上传记录', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning',
    })
  } catch {
    return
  }
  const ok = await uploads.removeRecord(record)
  if (ok) ElMessage.success('上传记录已删除')
}
function openHistory() { uploads.tab = 'history'; void uploads.refreshHistory() }
function searchHistory() { uploads.params.page = 1; void uploads.refreshHistory() }
function changePage(page: number) { uploads.params.page = page; void uploads.refreshHistory() }
onMounted(async () => {
  syncTextFromDraft()
  try { subjects.value = await getSubjects() } catch { ElMessage.error('加载学科列表失败') }
  applyQueryPrefill()
  if (uploads.tab === 'history') void uploads.refreshHistory()
})
</script>

<style scoped>
.upload-page { max-width: 1600px; margin: 0 auto; padding: 52px clamp(36px, 4.3vw, 82px) 26px; }
.upload-grid { display: grid; grid-template-columns: minmax(0, 1fr) 255px; gap: clamp(36px, 4vw, 76px); padding-top: 35px; }
.upload-form { min-width: 0; }
.form-section { margin-bottom: 30px; }
.form-section h2 { display: flex; align-items: center; gap: 12px; margin-bottom: 20px; color: var(--text-900); font-size: 16px; font-weight: 700; }
.step-number { color: var(--accent-700); font-size: 12px; }
.type-options { display: grid; grid-template-columns: 1fr 1fr; gap: 15px; border: 0; padding: 0; min-width: 0; }
.type-option { position: relative; cursor: pointer; display: flex; align-items: center; padding: 21px 16px; gap: 13px; border: 1px solid var(--border-200); border-radius: 9px; color: var(--text-500); transition: border-color 160ms, background-color 160ms; }
.type-option.selected { background: var(--primary-50); color: var(--primary-700); border-color: var(--primary-600); }
.type-option:has(:focus-visible) { outline: 2px solid var(--primary-500); outline-offset: 4px; }
.type-option input { position: absolute; opacity: 0; width: 1px; height: 1px; }
.type-option:has(input:disabled) { cursor: default; opacity: .7; }
.type-option strong { display: block; font-size: 14px; color: var(--text-900); margin-bottom: 5px; }
.type-option small { font-size: 11px; line-height: 1.6; white-space: nowrap; }
.radio-dot { margin-left: auto; flex-shrink: 0; height: 15px; width: 15px; border: 1px solid var(--border-200); border-radius: 50%; background: var(--bg-surface); }
.selected .radio-dot { border: 4px solid var(--primary-600); }
.field-hint { display: flex; align-items: baseline; gap: 6px; font-size: 11px; color: var(--text-500); line-height: 1.8; margin-top: 10px; }
.field-hint svg { flex-shrink: 0; align-self: center; }
.field-pair { display: grid; grid-template-columns: 1fr 1fr; gap: 20px; }
.field-pair :deep(.el-form-item) { margin-bottom: 0; }
.upload-form :deep(.el-form-item__label) { color: var(--text-700); font-size: 12px; margin-bottom: 8px; }
.upload-form :deep(.el-select) { width: 100%; }
.upload-form :deep(.el-select__wrapper), .upload-form :deep(.el-input__wrapper) { min-height: 44px; border-radius: 7px; background: var(--bg-page); border: 1px solid var(--border-200); box-shadow: none; }
.upload-form :deep(.el-select__wrapper.is-focused), .upload-form :deep(.el-input__wrapper.is-focus) { border-color: var(--primary-600); box-shadow: none; }
.file-zone { display: flex; width: 100%; min-height: 155px; padding: 27px; border: 1px dashed var(--border-200); border-radius: 9px; background: var(--bg-page); align-items: center; flex-direction: column; justify-content: center; text-align: center; }
.file-zone.is-dragging { border-color: var(--primary-600); background: var(--primary-50); }
.file-zone.has-file { flex-direction: row; text-align: left; gap: 17px; min-height: 125px; }
.file-zone.has-error { border-color: var(--danger-600); }
.upload-cloud { color: var(--primary-600); margin-bottom: 11px; }
.drop-title { font-size: 13px; color: var(--text-700); }
.drop-title button, .retry-upload { color: var(--primary-600); font-weight: 700; text-decoration: underline; text-underline-offset: 4px; }
.file-caption { margin-top: 5px; color: var(--text-500); font-size: 10px; }
.file-icon { flex-shrink: 0; display: grid; place-items: center; width: 48px; height: 58px; background: var(--primary-100); color: var(--primary-700); border-radius: 6px; }
.file-details { flex: 1; min-width: 0; }
.file-details strong { display: block; overflow-wrap: anywhere; color: var(--text-900); font-size: 13px; line-height: 1.6; }
.file-details p { font-size: 10px; color: var(--text-500); margin: 3px 0 7px; }
.file-status { display: flex; align-items: center; gap: 5px; color: var(--success-600); font-size: 11px; line-height: 1.6; }
.remove-file { color: var(--text-500); padding: 6px; }
button:disabled { cursor: default; opacity: .5; }
.file-form-item { margin-bottom: 0; }
.retry-upload { font-size: 12px; margin-top: 8px; }
.submit-row { display: flex; gap: 16px; padding: 3px 0 27px; }
.upload-page :deep(.app-btn) { border-radius: 7px; }
.pipeline { padding-top: 22px; border-top: 1px solid var(--border-200); }
.pipeline ol { list-style: none; display: flex; justify-content: space-between; padding: 0; gap: 10px; }
.pipeline li { display: flex; align-items: center; gap: 7px; color: var(--text-500); font-size: 11px; }
.pipeline li > span { display: grid; place-items: center; width: 21px; height: 21px; border: 1px solid var(--border-200); border-radius: 50%; font: 10px var(--font-mono); }
.pipeline .complete, .pipeline .current { color: var(--primary-600); }
.pipeline .complete > span { color: var(--on-dark); background: var(--primary-600); border-color: var(--primary-600); }
.pipeline .current > span { border-color: var(--primary-600); }
.task-result { padding: 18px; background: var(--primary-50); border-radius: 7px; margin-top: 20px; font-size: 12px; }
.task-result p { display: flex; gap: 12px; flex-wrap: wrap; margin-bottom: 12px; overflow-wrap: anywhere; }
.error { color: var(--danger-600); }
.guide-section { padding-bottom: 26px; margin-bottom: 24px; border-bottom: 1px solid var(--border-200); }
.guide-section:last-child { border-bottom: none; }
.guide-icon { color: var(--primary-600); display: block; margin-bottom: 15px; }
.guide-section h2 { font-size: 20px; color: var(--text-900); font-weight: 800; margin-bottom: 13px; }
.guide-section > p { font-size: 12px; line-height: 1.9; color: var(--text-500); }
.guide-section dl { margin-top: 21px; display: grid; gap: 15px; }
.guide-section dt { font-size: 12px; font-weight: 700; color: var(--text-700); }
.guide-section dd { margin-top: 4px; font-size: 11px; color: var(--text-500); }
.guide-section h3 { font-size: 11px; letter-spacing: .04em; color: var(--text-700); font-weight: 700; margin-bottom: 15px; }
.spec-list { list-style: none; padding: 0; display: grid; gap: 16px; }
.spec-list li { display: flex; justify-content: space-between; gap: 10px; font-size: 10px; line-height: 1.7; }
.spec-list span { color: var(--text-500); }
.spec-list strong { text-align: right; font-weight: 500; color: var(--text-700); }
.workflow-guide { background: var(--primary-50); padding: 21px 18px; border-radius: 7px; }
.workflow-guide h3 { font-size: 13px; color: var(--primary-700); }
.is-spinning { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (max-width: 1400px) { .upload-grid { grid-template-columns: minmax(0, 1fr) 210px; gap: 32px; } .upload-page { padding-top: 38px; } .type-option { padding: 17px 12px; gap: 9px; } .type-option small { font-size: 10px; } .type-option > svg { width: 21px; } }

/* 参考稿的完整分栏、编号页签与流水线面板。 */
.upload-page { --upload-on-action: #fff; --el-text-color-placeholder: var(--text-500); max-width: none; padding: 0; }
.upload-grid { padding: 0; gap: 0; grid-template-columns: minmax(0, 1fr) minmax(275px, 28%); align-items: stretch; }
.upload-form { padding: 35px clamp(32px, 3.5vw, 68px) 40px; }
.upload-guide { padding: 38px 30px; background: var(--bg-page); border-left: 1px solid var(--border-200); }
.form-section { padding-bottom: 30px; margin-bottom: 30px; border-bottom: 1px solid var(--border-200); }
.form-section h2 { font-size: 17px; }
.step-number { border-radius: 4px; padding: 3px 7px; background: var(--ink-900); color: var(--on-dark); font-size: 12px; }
.type-options { padding: 6px; gap: 6px; border: 1px solid var(--border-200); border-radius: 9px; background: var(--bg-page); }
.type-option { border-color: transparent; padding: 18px 13px; gap: 10px; }
.type-option.selected { border-color: var(--border-200); background: var(--bg-surface); box-shadow: 0 1px 3px rgb(11 36 34 / .06); }
.type-option strong { font-size: 15px; }.type-option small { font-size: 12px; white-space: normal; }
.field-hint { font-size: 12px; }.upload-form :deep(.el-form-item__label) { font-size: 14px; }
.file-zone.has-file { background: var(--bg-surface); border-style: solid; padding: 20px; min-height: 112px; }
.file-details strong { font-size: 14px; }.file-details p, .file-status { font-size: 12px; }
.change-file { flex-shrink: 0; border: 1px solid var(--border-200); border-radius: 6px; padding: 8px 10px; font-size: 12px; color: var(--text-700); background: var(--bg-surface); }
.file-caption { font-size: 12px; }.drop-title { font-size: 14px; }
.file-section { border-bottom: 0; padding-bottom: 0; }
.pipeline { border: 1px solid var(--border-200); border-radius: 9px; padding: 20px; }
.pipeline-heading { display: flex; align-items: center; gap: 8px; padding-bottom: 18px; color: var(--primary-700); border-bottom: 1px solid var(--border-200); }
.pipeline-heading h2 { font-size: 14px; font-weight: 700; }.pipeline-heading > span { margin-left: auto; font-size: 11px; }
.pipeline ol { padding: 20px 0; gap: 14px; }
.pipeline li { flex: 1; align-items: flex-start; flex-direction: column; font-size: 13px; font-weight: 700; gap: 9px; }
.pipeline li > span { border: 0; width: auto; height: auto; border-radius: 0; font-size: 12px; background: transparent !important; color: var(--primary-600) !important; }
.task-result { border-top: 1px solid var(--border-200); padding: 16px 0 0; border-radius: 0; background: transparent; margin: 0; display: flex; justify-content: space-between; align-items: center; gap: 14px; flex-wrap: wrap; }
.task-result p { margin: 0; font-size: 12px; }
.guide-section { border-bottom: 0; margin-bottom: 32px; padding-bottom: 0; }
.guide-section h2 { font-size: 19px; }.guide-section h3 { font-size: 12px; }.guide-section > p { font-size: 13px; }
.recognition-tips { padding-left: 17px; font-size: 13px; line-height: 1.9; color: var(--text-700); }.recognition-tips li { margin-bottom: 15px; }.recognition-tips li::marker { color: var(--primary-600); }
.large-file-note { padding: 16px; margin-top: 25px; border: 1px solid var(--border-200); background: color-mix(in srgb, var(--accent-100) 45%, var(--bg-surface)); color: var(--accent-700); font-size: 13px; line-height: 1.8; }.large-file-note p { margin-top: 5px; }
.spec-list li { font-size: 12px; }.workflow-guide { padding: 0; border-radius: 0; background: transparent; }.workflow-guide h3 { font-size: 16px; }.guide-note { font-size: 10px; }
@media (max-width: 1400px) { .upload-page { padding: 0; }.upload-grid { grid-template-columns: minmax(0, 1fr) 275px; gap: 0; }.upload-form { padding: 32px; }.upload-guide { padding: 35px 22px; }.type-option { padding: 16px 10px; }.type-option small { font-size: 11px; }.file-zone.has-file { padding: 16px; gap: 12px; }.change-file { font-size: 11px; padding: 7px; } }
.upload-page :deep(.app-btn.is-primary) { color: var(--upload-on-action); }
.upload-page :deep(.el-select__placeholder.is-transparent) { color: var(--text-500); }
:global(html.dark .upload-page) { --upload-on-action: var(--ink-900); }
.upload-tabs { display:flex; gap:28px; padding:0 clamp(32px,3.5vw,68px); border-bottom:1px solid var(--border-200); }
.upload-tabs button { padding:20px 0 16px; border-bottom:2px solid transparent; color:var(--text-500); font-size:15px; }
.upload-tabs button[aria-current] { border-bottom-color:var(--primary-600); color:var(--primary-700); font-weight:600; }
.upload-error,.history-failure,.is-failed { color:var(--danger-600); }
.upload-error { margin:0 0 20px; font-size:14px; line-height:1.8; }
.history-panel { padding:32px clamp(24px,3.5vw,68px) 48px; }
.history-controls { display:flex; flex-wrap:wrap; align-items:center; gap:12px; margin-bottom:24px; }
.history-controls :deep(.el-select) { width:180px; }
.history-controls :deep(.el-select__wrapper) { min-height:42px; box-shadow:none; border:1px solid var(--border-200); background:var(--bg-page); }
.history-controls :deep(.el-select__wrapper.is-focused) { box-shadow:none; border-color:var(--primary-600); }
.history-search { display:flex; min-width:200px; flex:1; max-width:400px; }
.history-search input { width:100%; height:42px; padding:0 14px; border:1px solid var(--border-200); border-radius:6px; color:var(--text-900); background:var(--bg-page); }
.history-search input::placeholder { color:var(--text-500); }
.history-search input:focus-visible { outline:none; border-color:var(--primary-600); box-shadow:none; }
.history-table-wrap { max-width:100%; overflow-x:auto; }
.history-table { width:100%; border-collapse:collapse; text-align:left; font-size:14px; line-height:1.8; }
.history-table th { padding:12px 16px; border-bottom:1px solid var(--border-200); color:var(--text-500); font-weight:500; white-space:nowrap; }
.history-table td { padding:18px 16px; border-bottom:1px solid var(--border-200); vertical-align:top; color:var(--text-700); }
.history-file { min-width:220px; max-width:480px; overflow-wrap:anywhere; }
.history-file strong { display:block; font-weight:500; color:var(--text-900); }
.history-table small { display:block; margin-top:5px; color:var(--text-500); font-size:12px; }
.history-table a,.history-actions button { color:var(--primary-700); text-decoration:none; }
.history-table a:hover,.history-actions button:hover { text-decoration:underline; text-underline-offset:4px; }
.history-failure { margin:10px 0 0; font-size:13px; line-height:1.8; }
.history-actions { white-space:nowrap; }
.history-actions button { min-height:32px; }
.history-time { font-variant-numeric:tabular-nums; white-space:nowrap; font-size:13px; }
.history-table progress { display:block; width:110px; max-width:100%; height:8px; margin-top:10px; accent-color:var(--primary-600); }
.history-empty { padding:64px 0; text-align:center; color:var(--text-500); }
.upload-form { padding: 24px; background: var(--bg-surface); border: 1px solid var(--border-200); border-radius: 10px; }
.upload-guide { background: transparent; border: 0; padding: 0; }
.guide-section { padding: 22px; margin-bottom: 20px; background: var(--bg-surface); border: 1px solid var(--border-200); border-radius: 10px; }
.recent-imports-heading { display: flex; align-items: baseline; gap: 10px; justify-content: space-between; }
.recent-imports-heading .learning-text-link { font-size: 12px; }
.recent-imports ul { list-style: none; }
.recent-imports li { display: flex; gap: 12px; padding: 14px 0; border-bottom: 1px solid var(--border-200); }
.recent-imports li:last-child { border: 0; }
.recent-imports li > svg { color: var(--primary-600); flex-shrink: 0; margin-top: 3px; }
.recent-imports li > div { min-width: 0; }
.recent-imports strong, .recent-imports a { font-size: 13px; font-weight: 500; overflow-wrap: anywhere; }
.recent-imports span { display: block; font-size: 12px; color: var(--primary-700); margin-top: 4px; }
.recent-imports .is-failed { color: var(--danger-600); }
.recent-imports > p { font-size: 13px; color: var(--text-500); }
.upload-page { padding: 24px clamp(24px,2.7vw,48px) 40px; }
.upload-grid { gap: 20px; padding-top: 0; margin-top: 20px; }
@media (max-width: 1180px) { .upload-grid { grid-template-columns: minmax(0,1fr); } }
.subject-pending-badge { display: inline-block; margin-left: 6px; padding: 1px 7px; border-radius: 999px; font-size: 11px; font-weight: 600; color: var(--warning-600); background: color-mix(in srgb, var(--warning-600) 12%, transparent); vertical-align: middle; }
.history-action-group { display: inline-flex; align-items: center; gap: 14px; flex-wrap: nowrap; }
.history-actions .history-delete-btn { color: var(--danger-600); }
.history-actions .history-delete-btn:disabled { color: var(--text-500); opacity: .5; text-decoration: none; }
.is-active-status { color: var(--primary-700); font-weight: 500; }
.history-table progress.is-indeterminate { opacity: .85; }
</style>
