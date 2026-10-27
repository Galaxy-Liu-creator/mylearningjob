<template>
  <div class="upload-page">
    <header class="page-heading">
      <div><p class="eyebrow font-mono">KNOWLEDGE INGESTION</p><h1 class="font-display">资料入库</h1><p class="page-intro">让每一份资料，成为知识的起点。上传习题、教案或讲义，交给 AI 整理。</p></div>
      <div class="subject-count"><span class="font-mono">{{ subjects.length.toString().padStart(2, '0') }}</span><p>个可选学科</p></div>
    </header>
    <div class="upload-grid">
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
          <p class="field-hint">{{ form.importType === 'QUESTION_BANK' ? '识别题目、选项、答案和解析，整理为可练习的题库。' : '提炼知识板块、关键概念与示例，整理为可阅读的学习资源。' }}</p>
        </section>
        <section class="form-section">
          <h2><span class="step-number font-mono">02</span>归档与分类</h2>
          <div class="field-pair">
            <el-form-item label="所属学科" prop="subjectId">
              <el-select v-model="form.subjectId" placeholder="选择所属学科" filterable aria-label="所属学科"><el-option v-for="subject in subjects" :key="subject.id" :label="subject.name" :value="subject.id" /></el-select>
            </el-form-item>
            <el-form-item label="资料分类（选填）" prop="categoryId">
              <el-select v-model="form.categoryId" placeholder="选择或输入新分类" filterable allow-create clearable default-first-option aria-label="资料分类"><el-option v-for="c in flatCategories" :key="c.id" :label="c.label" :value="c.id" /></el-select>
            </el-form-item>
          </div>
          <p class="field-hint">选择已有学科；分类支持输入新名称创建为顶级分类。</p>
        </section>
        <section class="form-section file-section">
          <h2><span class="step-number font-mono">03</span>上传源文件</h2>
          <el-form-item prop="storedFileId" class="file-form-item">
            <div class="file-zone" :class="{ 'is-dragging': dragging, 'has-file': selectedFile, 'has-error': uploadError }" @dragover.prevent="dragging = !busy" @dragleave.prevent="dragging = false" @drop.prevent="onDrop">
              <input ref="fileInput" type="file" class="visually-hidden" accept=".pdf,.doc,.docx,.ppt,.pptx" :disabled="busy" tabindex="-1" aria-label="选择资料文件" @change="onFileChange" />
              <template v-if="!selectedFile">
                <CloudUpload :size="32" :stroke-width="1.4" class="upload-cloud" aria-hidden="true" />
                <p class="drop-title">将资料拖放至此，或 <button type="button" :disabled="busy" @click="fileInput?.click()">选择文件</button></p>
                <p class="file-caption">PDF / Word / PowerPoint · 单个文件不超过 20 MB</p>
              </template>
              <template v-else>
                <div class="file-icon"><FileText :size="28" :stroke-width="1.5" aria-hidden="true" /></div>
                <div class="file-details"><strong>{{ selectedFile.name }}</strong><p class="font-mono">{{ selectedSize }}</p><span class="file-status" :class="{ error: uploadError }" role="status"><LoaderCircle v-if="uploading" :size="13" class="is-spinning" aria-hidden="true" /><CheckCircle2 v-else-if="form.storedFileId" :size="13" aria-hidden="true" />{{ uploading ? '正在上传…' : uploadError || '上传完成，已准备就绪' }}</span></div>
                <button type="button" class="change-file" :disabled="busy" @click="fileInput?.click()">更换文件</button><button type="button" class="remove-file" aria-label="移除文件" :disabled="busy" @click="removeFile"><X :size="18" /></button>
              </template>
            </div>
            <button v-if="uploadError" type="button" class="retry-upload" :disabled="busy" @click="selectFile(selectedFile ?? undefined)">重新上传</button>
          </el-form-item>
          <p class="field-hint"><ShieldCheck :size="14" aria-hidden="true" />请上传有权使用的资料；清晰的文字与完整的页码有助于准确识别。</p>
        </section>
        <div class="submit-row"><AppButton :loading="processing" :disabled="uploading" @click="handleSubmit"><Sparkles :size="17" aria-hidden="true" />{{ processing ? '正在整理资料…' : '开始智能入库' }}<ArrowRight v-if="!processing" :size="17" aria-hidden="true" /></AppButton><AppButton variant="secondary" :disabled="busy" @click="handleReset"><RotateCcw :size="15" aria-hidden="true" />重置</AppButton></div>
        <section class="pipeline" aria-label="入库处理进度" aria-live="polite">
          <div class="pipeline-heading"><Sparkles :size="18" /><h2>{{ currentTask ? getStatusText(currentTask.status) : '资料入库处理流程' }}</h2><span>{{ processing ? '处理中' : currentTask?.status === 'REVIEWING' ? '等待核对' : '按步骤整理' }}</span></div><ol><li v-for="(step, index) in steps" :key="step" :class="{ complete: index < currentStep, current: index === currentStep && processing }"><span><Check v-if="index < currentStep" :size="12" aria-hidden="true" /><template v-else>{{ index + 1 }}</template></span>{{ step }}</li></ol>
          <div v-if="currentTask" class="task-result"><p><strong>{{ getStatusText(currentTask.status) }}</strong><span>{{ currentTask.fileName }}</span></p><p v-if="currentTask.errorMessage" class="error" role="alert">{{ currentTask.errorMessage }}</p><AppButton v-if="currentTask.status === 'REVIEWING' || currentTask.status === 'PUBLISHED'" size="sm" @click="goToPreview">查看预览<ArrowRight :size="14" /></AppButton></div>
        </section>
      </el-form>
      <aside class="upload-guide" aria-label="资料上传指南">
        <section class="guide-section"><h3 class="font-mono">SPECIFICATIONS</h3><h2 class="font-display">排版与识别建议</h2><ul class="recognition-tips"><li><strong>序号清晰：</strong>保留题号与题型，便于区分题目边界。</li><li><strong>选项独占一行：</strong>尽量让 A / B / C / D 各占一行，减少内容混排。</li><li><strong>答案与解析附注：</strong>保留原文中的答案、解析标记，方便提取后核对。</li></ul><div class="large-file-note"><strong>大文件建议</strong><p>单个文件超过 20 MB 时，请按章节或页码拆分后分别上传。</p></div></section><section class="guide-section"><h3 class="font-mono">UPLOAD SPECIFICATIONS</h3><ul class="spec-list"><li><span>支持格式</span><strong>PDF / DOC / DOCX<br>PPT / PPTX</strong></li><li><span>文件大小</span><strong>≤ 20 MB / 文件</strong></li><li><span>整理方式</span><strong>文档解析 + AI 提取</strong></li></ul></section>
        <section class="guide-section workflow-guide"><h3>校核与发布闭环</h3><p>AI 整理完成后，前往预览页检查内容。核对题目与答案，或完善知识板块，再按权限发布。</p><span class="guide-note font-mono">UPLOAD → EXTRACT → REVIEW</span></section>
      </aside>
    </div>
    <footer class="page-footer"><span>让知识有序，让学习从容。</span><span class="font-mono">ELITE ACADEMY · KNOWLEDGE LIBRARY</span></footer>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, onBeforeUnmount, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { getSubjects } from '@/api/subject'
import { getCategories, createCategory } from '@/api/question'
import { createImportTask, parseDocument, aiExtract, getTaskPreview } from '@/api/import'
import type { SubjectVO, CategoryVO } from '@/api/subject'
import type { ImportTaskVO, ImportType } from '@/api/import'
import { upload } from '@/utils/request'
import { ArrowRight, BookOpen, Check, CheckCircle2, CloudUpload, FileText, FolderOpen, LoaderCircle, RotateCcw, ShieldCheck, Sparkles, X } from 'lucide-vue-next'
import AppButton from '@/components/AppButton.vue'

const route = useRoute()
const router = useRouter()

const formRef = ref<FormInstance>()
const fileInput = ref<HTMLInputElement>()
const selectedFile = ref<File | null>(null)
const uploading = ref(false)
const uploadError = ref('')
const dragging = ref(false)
const busy = computed(() => uploading.value || processing.value)
const steps = ['文件上传', '文档解析', 'AI 提取', '预览审核']
const selectedSize = computed(() => selectedFile.value ? `${(selectedFile.value.size / 1024 / 1024).toFixed(2)} MB` : '')
const subjects = ref<SubjectVO[]>([])
const categories = ref<CategoryVO[]>([])
const processing = ref(false)
const currentTask = ref<ImportTaskVO | null>(null)

const form = reactive({
  subjectId: undefined as number | undefined,
  categoryId: undefined as number | string | undefined,
  importType: 'QUESTION_BANK' as ImportType,
  fileName: '',
  storedFileId: undefined as number | undefined,
})

/** 分类树拍平为「父 / 子」下拉选项，供 allow-create 下拉选择 */
const flatCategories = computed(() => {
  const out: { id: number; label: string }[] = []
  for (const top of categories.value) {
    out.push({ id: top.id, label: top.name })
    for (const child of top.children ?? []) {
      out.push({ id: child.id, label: `${top.name} / ${child.name}` })
    }
  }
  return out
})

const rules: FormRules = {
  subjectId: [{ required: true, message: '请选择学科', trigger: 'change' }],
  importType: [{ required: true, message: '请选择导入类型', trigger: 'change' }],
  storedFileId: [{ required: true, message: '请上传文件', trigger: 'change' }],
}

// 保留 axios 的鉴权与刷新重试，文件状态由页面统一管理。
const selectFile = async (file?: File) => {
  if (!file || busy.value || !beforeUpload(file)) return
  selectedFile.value = file
  form.storedFileId = undefined
  currentTask.value = null
  uploadError.value = ''
  uploading.value = true
  try {
    const data = new FormData()
    data.append('file', file)
    const result = await upload<{ id: number; url: string }>('/api/upload', data)
    form.storedFileId = result.id
    formRef.value?.clearValidate('storedFileId')
    ElMessage.success('文件上传成功')
  } catch {
    uploadError.value = '文件上传失败，请重试或重新选择文件。'
  } finally {
    uploading.value = false
  }
}
const onFileChange = (event: Event) => {
  const input = event.target as HTMLInputElement
  void selectFile(input.files?.[0])
  input.value = ''
}
const onDrop = (event: DragEvent) => {
  dragging.value = false
  void selectFile(event.dataTransfer?.files[0])
}
const removeFile = () => {
  if (busy.value) return
  selectedFile.value = null
  form.fileName = ''
  form.storedFileId = undefined
  uploadError.value = ''
  currentTask.value = null
}

const currentStep = computed(() => {
  if (!currentTask.value) return form.storedFileId ? 1 : 0
  const statusMap: Record<string, number> = {
    UPLOADED: 1,
    PARSING: 1,
    AI_EXTRACTING: 2,
    REVIEWING: 3,
    PUBLISHED: 4,
    FAILED: 0,
  }
  return statusMap[currentTask.value.status] || 0
})

onMounted(async () => {
  await loadSubjects()
  await loadCategories()
  applyQueryPrefill()
})

// 从学科中心「上传题库/资料」入口跳转时，预填学科与导入类型
const applyQueryPrefill = () => {
  const { subjectId, importType } = route.query
  if (subjectId && !isNaN(Number(subjectId))) {
    form.subjectId = Number(subjectId)
  }
  if (importType === 'QUESTION_BANK' || importType === 'LEARNING_RESOURCE') {
    form.importType = importType
  }
}

const loadSubjects = async () => {
  try {
    const res = await getSubjects()
    subjects.value = res
  } catch (error) {
    ElMessage.error('加载学科列表失败')
  }
}

const loadCategories = async () => {
  try {
    categories.value = await getCategories()
  } catch (error) {
    ElMessage.error('加载分类列表失败')
  }
}

// 与后端 app.upload.max-import-bytes 保持一致。本项目不做分片上传，
// 超限时引导用户按章节拆分，而不是静默失败。
const MAX_IMPORT_SIZE_MB = 20

const beforeUpload = (file: File) => {
  if (!/\.(pdf|docx?|pptx?)$/i.test(file.name)) {
    ElMessage.error('请选择 PDF、Word 或 PPT 格式的文件')
    return false
  }
  const sizeMb = file.size / 1024 / 1024
  if (sizeMb > MAX_IMPORT_SIZE_MB) {
    ElMessage.error(
      `文件大小 ${sizeMb.toFixed(1)}MB 超过上限 ${MAX_IMPORT_SIZE_MB}MB，请按章节或页码拆分为多个文件后分别上传`,
    )
    return false
  }
  form.fileName = file.name
  return true
}

const handleSubmit = async () => {
  if (!formRef.value || busy.value) return

  await formRef.value.validate(async (valid) => {
    if (!valid) return

    processing.value = true

    try {
      // 0. 学科只能来自已维护的选项。
      const subjectId = form.subjectId!
      const categoryId = await resolveCategoryId(form.categoryId)

      // 1. 创建导入任务
      const taskRes = await createImportTask({
        fileName: form.fileName,
        storedFileId: form.storedFileId!,
        importType: form.importType,
        subjectId,
        categoryId,
      })
      currentTask.value = taskRes

      // 2. 解析文档
      const parseRes = await parseDocument(currentTask.value.id)
      currentTask.value = parseRes

      // 3. AI抽取：后端立即返回并在后台执行，前端轮询任务状态直到完成
      const extractRes = await aiExtract(currentTask.value.id)
      currentTask.value = extractRes
      await waitForExtraction(currentTask.value.id)

      ElMessage.success('导入处理完成，请查看预览结果')
    } catch (error: any) {
      ElMessage.error(error.message || '导入失败')
    } finally {
      processing.value = false
    }
  })
}

// ---- AI 抽取状态轮询（长文档可达数分钟，后端已异步化） ----

const POLL_INTERVAL = 3000
const POLL_TIMEOUT = 15 * 60 * 1000

let pollTimer: number | null = null

const stopPolling = () => {
  if (pollTimer !== null) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

onBeforeUnmount(stopPolling)

const waitForExtraction = (taskId: number) =>
  new Promise<void>((resolve, reject) => {
    const startedAt = Date.now()
    stopPolling()
    pollTimer = window.setInterval(async () => {
      try {
        const task = await getTaskPreview(taskId)
        currentTask.value = task
        if (task.status === 'REVIEWING' || task.status === 'PUBLISHED') {
          stopPolling()
          resolve()
        } else if (task.status === 'FAILED') {
          stopPolling()
          reject(new Error(task.errorMessage || 'AI 抽取失败'))
        } else if (Date.now() - startedAt > POLL_TIMEOUT) {
          stopPolling()
          reject(new Error('AI 抽取耗时过长，可稍后在学科资源页查看任务状态'))
        }
      } catch {
        // 单次轮询失败忽略，等待下一轮重试
      }
    }, POLL_INTERVAL)
  })

const resolveCategoryId = async (
  value: number | string | undefined,
): Promise<number | undefined> => {
  if (value === undefined || value === '' || typeof value === 'number') {
    return value === '' ? undefined : value
  }
  const name = value.trim()
  const existing = flatCategories.value.find((c) => c.label === name)
  if (existing) return existing.id
  const created = await createCategory(name)
  await loadCategories()
  form.categoryId = created.id
  return created.id
}

const handleReset = () => {
  formRef.value?.resetFields()
  removeFile()
  applyQueryPrefill()
}

const goToPreview = () => {
  if (currentTask.value) {
    router.push(`/import/${currentTask.value.id}/preview`)
  }
}

const getStatusText = (status: string) => {
  const statusMap: Record<string, string> = {
    UPLOADED: '已上传',
    PARSING: '解析中',
    AI_EXTRACTING: 'AI抽取中',
    REVIEWING: '待审核',
    PUBLISHED: '已发布',
    FAILED: '失败',
  }
  return statusMap[status] || status
}
</script>

<style scoped>
.upload-page { max-width: 1600px; margin: 0 auto; padding: 52px clamp(36px, 4.3vw, 82px) 26px; }
.page-heading { display: flex; justify-content: space-between; gap: 28px; align-items: center; padding-bottom: 34px; border-bottom: 1px solid var(--border-200); }
.eyebrow { font-size: 11px; letter-spacing: .18em; font-weight: 700; color: var(--primary-600); margin-bottom: 11px; }
h1 { font-size: 36px; line-height: 1.3; color: var(--text-900); font-weight: 900; }
.page-intro { margin-top: 14px; font-size: 14px; color: var(--text-500); line-height: 1.8; }
.subject-count { flex-shrink: 0; text-align: right; padding-left: 25px; border-left: 1px solid var(--border-200); }
.subject-count span { font-size: 31px; color: var(--primary-700); line-height: 1.2; }
.subject-count p { font-size: 11px; color: var(--text-500); margin-top: 8px; }
.upload-grid { display: grid; grid-template-columns: minmax(0, 1fr) 255px; gap: clamp(36px, 4vw, 76px); padding-top: 35px; }
.upload-form { min-width: 0; }
.form-section { margin-bottom: 30px; }
.form-section h2 { display: flex; align-items: center; gap: 12px; margin-bottom: 20px; color: var(--text-900); font-size: 16px; font-weight: 700; }
.step-number { color: var(--accent-700); font-size: 12px; }
.section-english { font-size: 9px; letter-spacing: .09em; font-weight: 400; margin-left: auto; color: var(--text-500); }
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
.upload-form :deep(.el-select__wrapper) { min-height: 44px; border-radius: 7px; background: var(--bg-page); box-shadow: 0 0 0 1px var(--border-200) inset; }
.upload-form :deep(.el-select__wrapper.is-focused) { box-shadow: 0 0 0 1px var(--primary-600) inset; }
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
.guide-note { display: block; color: var(--primary-600); font-size: 9px; margin-top: 17px; }
.page-footer { display: flex; justify-content: space-between; gap: 20px; margin-top: 44px; padding-top: 19px; border-top: 1px solid var(--border-200); color: var(--text-500); font-size: 10px; }
.page-footer .font-mono { font-size: 9px; letter-spacing: .04em; }
.is-spinning { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (max-width: 1400px) { .upload-grid { grid-template-columns: minmax(0, 1fr) 210px; gap: 32px; } .upload-page { padding-top: 38px; } .type-option { padding: 17px 12px; gap: 9px; } .type-option small { font-size: 10px; } .type-option > svg { width: 21px; } }

/* 参考稿的完整分栏、编号页签与流水线面板。 */
.upload-page { max-width: none; padding: 0; }
.page-heading { padding: 36px clamp(36px, 3.5vw, 68px) 30px; }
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
.pipeline { border: 1px solid var(--border-200); border-top: 3px solid var(--primary-600); border-radius: 9px; padding: 20px; }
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
.large-file-note { padding: 16px; margin-top: 25px; border-left: 2px solid var(--accent-500); background: color-mix(in srgb, var(--accent-100) 45%, var(--bg-surface)); color: var(--accent-700); font-size: 13px; line-height: 1.8; }.large-file-note p { margin-top: 5px; }
.spec-list li { font-size: 12px; }.workflow-guide { padding: 0; border-radius: 0; background: transparent; }.workflow-guide h3 { font-size: 16px; }.guide-note { font-size: 10px; }
.page-footer { margin: 0; padding: 20px clamp(36px, 3.5vw, 68px); font-size: 11px; }
@media (max-width: 1400px) { .upload-page { padding: 0; }.upload-grid { grid-template-columns: minmax(0, 1fr) 275px; gap: 0; }.upload-form { padding: 32px; }.upload-guide { padding: 35px 22px; }.type-option { padding: 16px 10px; }.type-option small { font-size: 11px; }.file-zone.has-file { padding: 16px; gap: 12px; }.change-file { font-size: 11px; padding: 7px; } }
</style>
