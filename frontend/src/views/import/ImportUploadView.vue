<template>
  <div class="import-upload-container admin-scope">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>上传学习资料</span>
          <span class="header-hint">上传习题或讲义，AI 自动整理入库，共建题库</span>
        </div>
      </template>

      <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
        <el-form-item label="选择学科" prop="subjectId">
          <el-select
            v-model="form.subjectId"
            placeholder="选择已有学科，或输入新名称创建"
            filterable
            allow-create
            default-first-option
            style="width: 100%"
          >
            <el-option
              v-for="subject in subjects"
              :key="subject.id"
              :label="subject.name"
              :value="subject.id"
            />
          </el-select>
          <div class="type-hint">可从下拉选择已有学科，或直接输入新名称回车创建。</div>
        </el-form-item>

        <el-form-item label="选择分类" prop="categoryId">
          <el-select
            v-model="form.categoryId"
            placeholder="选择已有分类，或输入新名称创建（可选）"
            filterable
            allow-create
            clearable
            default-first-option
            style="width: 100%"
          >
            <el-option
              v-for="c in flatCategories"
              :key="c.id"
              :label="c.label"
              :value="c.id"
            />
          </el-select>
          <div class="type-hint">可选择已有分类，或输入新名称创建（新分类为顶级分类）。</div>
        </el-form-item>

        <el-form-item label="导入类型" prop="importType">
          <el-radio-group v-model="form.importType">
            <el-radio value="QUESTION_BANK">题库</el-radio>
            <el-radio value="LEARNING_RESOURCE">学习资源</el-radio>
          </el-radio-group>
          <div class="type-hint">
            <span v-if="form.importType === 'QUESTION_BANK'">
              将从文档中识别题目、选项、答案、解析等信息
            </span>
            <span v-else-if="form.importType === 'LEARNING_RESOURCE'">
              将从文档中提炼知识板块、关键概念、示例等内容
            </span>
          </div>
        </el-form-item>

        <el-form-item label="上传文件" prop="storedFileId">
          <el-upload
            ref="uploadRef"
            :http-request="doUpload"
            :on-error="handleUploadError"
            :before-upload="beforeUpload"
            :file-list="fileList"
            :limit="1"
            accept=".pdf,.doc,.docx,.ppt,.pptx"
          >
            <el-button type="primary">选择文件</el-button>
            <template #tip>
              <div class="el-upload__tip">
                支持 PDF、Word、PPT 格式，文件大小不超过 10MB
              </div>
            </template>
          </el-upload>
        </el-form-item>

        <el-form-item>
          <el-button type="primary" :loading="processing" @click="handleSubmit">
            {{ processing ? '处理中...' : '开始导入' }}
          </el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <!-- 处理进度 -->
      <div v-if="currentTask" class="task-progress">
        <el-divider />
        <h3>处理进度</h3>
        <el-steps :active="currentStep" finish-status="success" align-center>
          <el-step title="文件上传" />
          <el-step title="文档解析" />
          <el-step title="AI抽取" />
          <el-step title="待审核" />
        </el-steps>

        <div class="task-info">
          <p><strong>文件名：</strong>{{ currentTask.fileName }}</p>
          <p><strong>状态：</strong>{{ getStatusText(currentTask.status) }}</p>
          <p v-if="currentTask.errorMessage" class="error-message">
            <strong>错误信息：</strong>{{ currentTask.errorMessage }}
          </p>
        </div>

        <div v-if="currentTask.status === 'REVIEWING'" class="actions">
          <el-button type="success" @click="goToPreview">查看预览</el-button>
        </div>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, onBeforeUnmount, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules, type UploadUserFile } from 'element-plus'
import { getSubjects, createSubject } from '@/api/subject'
import { getCategories, createCategory } from '@/api/question'
import { createImportTask, parseDocument, aiExtract, getTaskPreview } from '@/api/import'
import type { SubjectVO, CategoryVO } from '@/api/subject'
import type { ImportTaskVO, ImportType } from '@/api/import'
import { upload } from '@/utils/request'
import type { UploadRequestOptions } from 'element-plus'

const route = useRoute()
const router = useRouter()

const formRef = ref<FormInstance>()
const uploadRef = ref()
const fileList = ref<UploadUserFile[]>([])
const subjects = ref<SubjectVO[]>([])
const categories = ref<CategoryVO[]>([])
const processing = ref(false)
const currentTask = ref<ImportTaskVO | null>(null)

const form = reactive({
  // 值可能是已有 id（number）或用户新输入的名称（string，allow-create）
  subjectId: undefined as number | string | undefined,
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

// 走 axios 上传（拦截器提供 40101 静默刷新重试；el-upload 自带 XHR 没有这层）
const doUpload = async (options: UploadRequestOptions) => {
  const formData = new FormData()
  formData.append('file', options.file)
  const data = await upload<{ id: number; url: string }>('/api/upload', formData)
  form.storedFileId = data.id
  ElMessage.success('文件上传成功')
  return data
}

const currentStep = computed(() => {
  if (!currentTask.value) return 0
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

const beforeUpload = (file: File) => {
  const isLt10M = file.size / 1024 / 1024 < 10
  if (!isLt10M) {
    ElMessage.error('文件大小不能超过 10MB')
    return false
  }
  form.fileName = file.name
  return true
}

const handleUploadError = () => {
  ElMessage.error('文件上传失败')
}

const handleSubmit = async () => {
  if (!formRef.value) return

  await formRef.value.validate(async (valid) => {
    if (!valid) return

    processing.value = true

    try {
      // 0. allow-create：下拉里手输的新名称是 string，需先创建换取 id 再提交
      const subjectId = await resolveSubjectId(form.subjectId!)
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

// ---- allow-create 名称 → id 解析（重名时直接复用已有项） ----

const resolveSubjectId = async (value: number | string): Promise<number> => {
  if (typeof value === 'number') return value
  const name = value.trim()
  const existing = subjects.value.find((s) => s.name === name)
  if (existing) return existing.id
  const created = await createSubject({ name })
  subjects.value.push(created)
  form.subjectId = created.id
  return created.id
}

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
  fileList.value = []
  currentTask.value = null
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
.import-upload-container {
  max-width: 800px;
  margin: 0 auto;
  padding: 8px 0 40px;
}

/* 去卡片化：与页面背景一体 */
.import-upload-container :deep(.el-card) {
  border: none;
  box-shadow: none;
  background: transparent;
  border-radius: 0;
}

.import-upload-container :deep(.el-card__header) {
  padding: 0 0 18px;
  border-bottom: 1px solid var(--border-200, #e2e9e7);
}

.import-upload-container :deep(.el-card__body) {
  padding: 28px 0 0;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 16px;
  flex-wrap: wrap;
}

.card-header > span:first-child {
  font-size: 20px;
  font-weight: 700;
  color: var(--text-900, #15211f);
}

.header-hint {
  font-size: 13px;
  color: var(--text-500, #6b807c);
  font-weight: 400;
}

/* 提示文字独占一行，避免与单选项文字重叠 */
.type-hint {
  width: 100%;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--text-500);
}

.task-progress {
  margin-top: 30px;
}

.task-info {
  margin: 20px 0;
  padding: 15px;
  background-color: var(--primary-50);
  border-radius: 4px;
}

.task-info p {
  margin: 8px 0;
}

.error-message {
  color: var(--danger-600);
}

.actions {
  text-align: center;
  margin-top: 20px;
}
</style>
