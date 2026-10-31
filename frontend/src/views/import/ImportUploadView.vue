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
          <el-form-item prop="fileName" class="file-form-item">
            <div class="file-zone" :class="{ 'is-dragging': dragging, 'has-file': selectedFile, 'has-error': uploads.error }" @dragover.prevent="dragging = !busy" @dragleave.prevent="dragging = false" @drop.prevent="onDrop">
              <input ref="fileInput" type="file" class="visually-hidden" accept=".pdf,.doc,.docx,.ppt,.pptx" :disabled="busy" tabindex="-1" aria-label="选择资料文件" @change="onFileChange" />
              <template v-if="!selectedFile">
                <CloudUpload :size="32" :stroke-width="1.4" class="upload-cloud" aria-hidden="true" />
                <p class="drop-title">将资料拖放至此，或 <button type="button" :disabled="busy" @click="fileInput?.click()">选择文件</button></p>
                <p class="file-caption">PDF / Word / PowerPoint · 单个文件不超过 20 MB</p>
              </template>
              <template v-else>
                <div class="file-icon"><FileText :size="28" :stroke-width="1.5" aria-hidden="true" /></div>
                <div class="file-details"><strong>{{ selectedFile.name }}</strong><p class="font-mono">{{ selectedSize }}</p><span class="file-status" role="status">已选择，开始入库后会在后台上传</span></div>
                <button type="button" class="change-file" :disabled="busy" @click="fileInput?.click()">更换文件</button><button type="button" class="remove-file" aria-label="移除文件" :disabled="busy" @click="removeFile"><X :size="18" /></button>
              </template>
            </div>
          </el-form-item>
          <p class="field-hint"><ShieldCheck :size="14" aria-hidden="true" />请上传有权使用的资料；清晰的文字与完整的页码有助于准确识别。</p>
        </section>
        <p v-if="uploads.error" class="upload-error" role="alert">{{ uploads.error }}</p>
        <div class="submit-row"><AppButton :loading="busy" @click="handleSubmit"><CloudUpload :size="17" aria-hidden="true" />{{ busy ? '正在创建上传记录…' : '开始智能入库' }}<ArrowRight v-if="!busy" :size="17" aria-hidden="true" /></AppButton><AppButton variant="secondary" :disabled="busy" @click="handleReset"><RotateCcw :size="15" aria-hidden="true" />重置</AppButton></div>
      </el-form>
      <aside class="upload-guide" aria-label="资料上传指南">
        <section class="guide-section"><h2>导入须知</h2><ul class="recognition-tips"><li>支持 PDF、DOC、DOCX、PPT 与 PPTX，单个文件不超过 20 MB。</li><li>保留清晰题号、独立选项和答案解析；较大资料可按章节拆分。</li><li>处理完成后核对预览内容，再发布到系统。</li></ul></section>
        <section class="guide-section recent-imports"><div class="recent-imports-heading"><h2>最近导入记录</h2><button type="button" class="learning-text-link" @click="openHistory">查看全部<ArrowRight :size="14" aria-hidden="true" /></button></div><p v-if="uploads.historyLoading && !uploads.records.length" role="status">加载记录…</p><p v-else-if="uploads.historyError" class="learning-error" role="alert">{{ uploads.historyError }}<button type="button" @click="uploads.refreshHistory()">重试</button></p><ul v-else-if="uploads.records.length"><li v-for="record in uploads.records.slice(0,5)" :key="record.id"><FileText :size="19" aria-hidden="true" /><div><RouterLink v-if="record.canPreview" :to="`/import/${record.taskId}/preview`">{{ record.fileName }}</RouterLink><strong v-else>{{ record.fileName }}</strong><span :class="{ 'is-failed': record.status === 'FAILED' }">{{ statusText(record.status) }}</span></div></li></ul><p v-else>暂无导入记录</p></section>
      </aside>
    </div>
    <section v-else class="history-panel" aria-label="上传历史">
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
        <td class="history-file"><RouterLink v-if="record.canPreview" :to="`/import/${record.taskId}/preview`">{{ record.fileName }}</RouterLink><strong v-else>{{ record.fileName }}</strong><small>{{ record.importType === 'QUESTION_BANK' ? '题库资料' : '学习资源' }}<template v-if="record.sizeBytes"> · {{ fileSize(record.sizeBytes) }}</template></small><p v-if="record.errorMessage" class="history-failure">{{ record.failureStage ? `${failureStage(record.failureStage)}：` : '' }}{{ record.errorMessage }}</p></td>
        <td>{{ record.subjectName }}</td><td><span :class="{ 'is-failed': record.status === 'FAILED' }">{{ statusText(record.status) }}</span><progress v-if="record.status === 'UPLOADING' && uploads.progress[record.id] !== undefined" :value="uploads.progress[record.id]" max="100" :aria-label="`${record.fileName} 上传进度`" /><small v-if="record.phase === 'LEGACY'">历史任务</small></td>
        <td class="history-actions"><RouterLink v-if="record.canPreview" :to="`/import/${record.taskId}/preview`">查看预览</RouterLink><button v-if="record.status === 'FAILED'" type="button" :disabled="busy" @click="uploads.prepareRetry(record)">重新上传</button></td>
      </tr></tbody></table></div>
      <LearningPagination :page="uploads.params.page" :total="uploads.total" :size="uploads.params.size" @update:page="changePage" />
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { storeToRefs } from 'pinia'
import { useRoute } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { ArrowRight, BookOpen, CloudUpload, FileText, RotateCcw, ShieldCheck, X } from 'lucide-vue-next'
import { getSubjects } from '@/api/subject'
import { getCategories } from '@/api/question'
import type { SubjectVO } from '@/api/subject'
import type { CategoryVO } from '@/types/api'
import { useImportUploadsStore } from '@/stores/importUploads'
import AppButton from '@/components/AppButton.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import LearningPagination from '@/components/LearningPagination.vue'

const route = useRoute(), uploads = useImportUploadsStore()
const { selectedFile } = storeToRefs(uploads)
const form = uploads.draft, formRef = ref<FormInstance>(), fileInput = ref<HTMLInputElement>()
const subjects = ref<SubjectVO[]>([]), categories = ref<CategoryVO[]>([]), dragging = ref(false)
const busy = computed(() => uploads.starting)
const flatCategories = computed(() => categories.value.flatMap(top => [{ id: top.id, label: top.name }, ...(top.children ?? []).map(child => ({ id: child.id, label: `${top.name} / ${child.name}` }))]))
const selectedSize = computed(() => selectedFile.value ? fileSize(selectedFile.value.size) : '')
const rules: FormRules = { subjectId: [{ required: true, message: '请选择学科', trigger: 'change' }], fileName: [{ required: true, message: '请选择资料文件', trigger: 'change' }] }
function fileSize(bytes: number) { return bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(2)} MB` : `${Math.max(1, Math.ceil(bytes / 1024))} KB` }
function statusText(value: string) { return ({ UPLOADING: '上传中', VERIFYING: '安全检查中', QUEUED: '等待处理', RUNNING: '处理中', UPLOADED: '已上传', PARSING: '文档解析中', AI_EXTRACTING: 'AI 整理中', REVIEWING: '待核对', PUBLISHED: '已发布', ARCHIVED: '已归档', DONE: '已完成', FAILED: '失败' } as Record<string, string>)[value] ?? value }
function failureStage(value: string) { return ({ UPLOAD: '文件上传', PARSE: '文档解析', AI_EXTRACT: 'AI 整理', PROCESS: '后台处理' } as Record<string, string>)[value] ?? '处理' }
function selectFile(file?: File) {
  if (!file || busy.value) return
  if (!/\.(pdf|docx?|pptx?)$/i.test(file.name)) return void ElMessage.error('请选择 PDF、Word 或 PPT 格式的文件')
  if (!file.size || file.size > 20 * 1024 * 1024) return void ElMessage.error('请选择非空且不超过 20 MB 的文件，超大资料请按章节拆分')
  uploads.selectFile(file); formRef.value?.clearValidate('fileName')
}
function onFileChange(event: Event) { const input = event.target as HTMLInputElement; selectFile(input.files?.[0]); input.value = '' }
function onDrop(event: DragEvent) { dragging.value = false; selectFile(event.dataTransfer?.files[0]) }
function removeFile() { uploads.selectFile(null) }
async function handleSubmit() {
  if (busy.value || !formRef.value) return
  try { await formRef.value.validate() } catch { return }
  if (typeof form.categoryId === 'string') {
    const found = flatCategories.value.find(category => category.label === form.categoryId?.toString().trim())
    if (found) form.categoryId = found.id
  }
  await uploads.start()
}
function handleReset() { uploads.reset(); applyQueryPrefill(); formRef.value?.clearValidate() }
function applyQueryPrefill() {
  if (selectedFile.value || form.subjectId) return
  const id = Number(route.query.subjectId)
  if (Number.isInteger(id) && id > 0) form.subjectId = id
  if (route.query.importType === 'QUESTION_BANK' || route.query.importType === 'LEARNING_RESOURCE') form.importType = route.query.importType
}
function openHistory() { uploads.tab = 'history'; void uploads.refreshHistory() }
function searchHistory() { uploads.params.page = 1; void uploads.refreshHistory() }
function changePage(page: number) { uploads.params.page = page; void uploads.refreshHistory() }
onMounted(async () => {
  try { subjects.value = await getSubjects() } catch { ElMessage.error('加载学科列表失败') }
  try { categories.value = await getCategories() } catch { ElMessage.error('加载分类列表失败') }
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
.upload-form :deep(.el-select__wrapper) { min-height: 44px; border-radius: 7px; background: var(--bg-page); border: 1px solid var(--border-200); box-shadow: none; }
.upload-form :deep(.el-select__wrapper.is-focused) { border-color: var(--primary-600); box-shadow: none; }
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
</style>
