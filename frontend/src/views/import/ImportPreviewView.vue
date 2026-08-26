<template>
  <div class="import-preview-container admin-scope">
    <!-- 加载状态 -->
    <el-skeleton v-if="loading" :rows="12" animated class="preview-skeleton" />

    <!-- 错误状态 -->
    <el-empty v-else-if="error" description="加载失败" class="error-state">
      <el-button type="primary" @click="loadTaskPreview">重新加载</el-button>
    </el-empty>

    <!-- 主内容 -->
    <div v-else-if="task" class="preview-content">
      <!-- 任务信息头部 -->
      <div class="task-header-section">
        <div class="task-info-card">
          <div class="task-title-row">
            <h1 class="task-title">{{ task.fileName }}</h1>
            <div class="task-status-badges">
              <el-tag :type="getStatusTagType(task.status)" size="large" effect="dark">
                {{ getStatusText(task.status) }}
              </el-tag>
              <el-tag type="info" size="large" effect="plain">
                {{ getImportTypeText(task.importType) }}
              </el-tag>
            </div>
          </div>
        </div>
      </div>

      <!-- 题库预览模式 -->
      <div v-if="task.importType === 'QUESTION_BANK' && questionBankData" class="question-bank-section">
        <div class="section-header">
          <h2 class="section-title">题库内容预览</h2>
          <p class="section-subtitle">学科：{{ questionBankData.subject }}</p>
        </div>

        <el-tabs v-model="activeChapter" type="card" class="chapter-tabs">
          <el-tab-pane
            v-for="(chapter, index) in questionBankData.chapters"
            :key="index"
            :label="`${chapter.name} (${chapter.questions.length}题)`"
            :name="String(index)"
          >
            <div class="chapter-content-area">
              <!-- 章节知识点 -->
              <div v-if="chapter.knowledge_points?.length" class="chapter-knowledge-section">
                <span class="knowledge-label">知识点：</span>
                <div class="knowledge-tags">
                  <el-tag
                    v-for="(point, idx) in chapter.knowledge_points"
                    :key="idx"
                    size="default"
                    type="info"
                    effect="plain"
                    class="knowledge-tag"
                  >
                    {{ point }}
                  </el-tag>
                </div>
              </div>

              <!-- 题目表格 -->
              <el-table
                :data="chapter.questions"
                stripe
                class="questions-table"
                :header-cell-style="{ background: 'var(--bg-page)', color: 'var(--text-700)', fontWeight: '600' }"
              >
                <el-table-column type="index" label="序号" width="70" align="center" />
                <el-table-column prop="type" label="题型" width="100" align="center">
                  <template #default="{ row }">
                    <el-tag :type="getQuestionTypeColor(row.type)" size="default" effect="dark">
                      {{ getQuestionTypeText(row.type) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="content" label="题目内容" min-width="350">
                  <template #default="{ row }">
                    <div class="question-content-cell">
                      <span class="question-text">{{ row.content }}</span>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column prop="difficulty" label="难度" width="140" align="center">
                  <template #default="{ row }">
                    <el-rate
                      :model-value="row.difficulty || 3"
                      disabled
                      size="small"
                      :colors="['#F59E0B', '#F59E0B', '#EF4444']"
                    />
                  </template>
                </el-table-column>
                <el-table-column prop="answer" label="答案" width="120" align="center">
                  <template #default="{ row }">
                    <el-tag type="success" effect="plain" class="answer-tag">{{ row.answer }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="知识点" width="180">
                  <template #default="{ row }">
                    <div class="knowledge-points-cell">
                      <el-tag
                        v-for="(point, idx) in row.knowledge_points"
                        :key="idx"
                        size="small"
                        type="info"
                        effect="plain"
                        class="point-mini-tag"
                      >
                        {{ point }}
                      </el-tag>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column v-if="canEdit" label="操作" width="100" align="center" fixed="right">
                  <template #default="{ row }">
                    <el-button
                      link
                      type="primary"
                      size="small"
                      @click="editQuestion(chapter, row)"
                    >
                      编辑
                    </el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>

      <!-- 学习资源预览模式 -->
      <div v-else-if="task.importType === 'LEARNING_RESOURCE' && learningResourceData" class="learning-resource-section">
        <div class="section-header">
          <h2 class="section-title">学习资源预览</h2>
          <p class="section-subtitle">学科：{{ learningResourceData.subject }}</p>
          <p class="section-subtitle">标题：{{ learningResourceData.title }}</p>
        </div>

        <el-row :gutter="24" class="blocks-grid">
          <el-col
            v-for="(block, index) in learningResourceData.blocks"
            :key="index"
            :xs="24"
            :sm="12"
            :md="8"
            :lg="6"
            class="block-col"
          >
            <el-card shadow="hover" class="block-card">
              <template #header>
                <div class="block-card-header">
                  <h3 class="block-card-title">{{ block.title }}</h3>
                  <el-button
                    v-if="canEdit"
                    link
                    type="primary"
                    size="small"
                    @click="editBlock(block)"
                    class="block-edit-btn"
                  >
                    编辑
                  </el-button>
                </div>
              </template>

              <div class="block-card-body">
                <!-- 摘要 -->
                <div v-if="block.summary" class="block-section">
                  <h4 class="block-section-title">摘要</h4>
                  <p class="block-summary">{{ block.summary }}</p>
                </div>

                <!-- 关键点 -->
                <div v-if="block.key_points?.length" class="block-section">
                  <h4 class="block-section-title">关键点</h4>
                  <ul class="key-points-list">
                    <li v-for="(point, idx) in block.key_points" :key="idx" class="key-point-item">
                      {{ point }}
                    </li>
                  </ul>
                </div>

                <!-- 示例 -->
                <div v-if="block.examples?.length" class="block-section">
                  <h4 class="block-section-title">示例</h4>
                  <ul class="examples-list">
                    <li v-for="(example, idx) in block.examples" :key="idx" class="example-item">
                      {{ example }}
                    </li>
                  </ul>
                </div>

                <!-- 页码范围 -->
                <div v-if="block.page_range" class="block-page-range">
                  <el-icon class="page-icon"><Document /></el-icon>
                  <span>页码：{{ block.page_range }}</span>
                </div>
              </div>
            </el-card>
          </el-col>
        </el-row>
      </div>

      <!-- 无数据状态 -->
      <el-empty v-else description="暂无预览数据" class="no-data-state" />

      <!-- 底部操作栏 -->
      <div class="action-bar">
        <el-button size="large" @click="goBack">返回</el-button>
        <el-button
          v-if="canPublish"
          type="primary"
          size="large"
          :loading="publishing"
          :disabled="savingPreview"
          @click="handlePublish"
          class="publish-btn"
        >
          {{ publishing ? '发布中...' : '发布到系统' }}
        </el-button>
      </div>
    </div>

    <!-- 编辑题目对话框 -->
    <el-dialog
      v-model="editQuestionDialogVisible"
      title="编辑题目"
      width="800px"
      :close-on-click-modal="false"
      class="edit-dialog"
      @close="closeEditQuestionDialog"
    >
      <el-form v-if="editingQuestion" :model="editingQuestion" label-width="100px" class="edit-form">
        <el-form-item label="题型">
          <el-select v-model="editingQuestion.type" placeholder="请选择题型" style="width: 100%">
            <el-option label="单选题" value="SINGLE" />
            <el-option label="多选题" value="MULTIPLE" />
            <el-option label="判断题" value="JUDGE" />
            <el-option label="简答题" value="ESSAY" />
          </el-select>
        </el-form-item>

        <el-form-item label="题目内容">
          <el-input
            v-model="editingQuestion.content"
            type="textarea"
            :rows="4"
            placeholder="请输入题目内容"
            show-word-limit
            maxlength="500"
          />
        </el-form-item>

        <el-form-item
          v-if="['SINGLE', 'MULTIPLE'].includes(editingQuestion.type)"
          label="选项"
        >
          <div class="options-container">
            <div
              v-for="(option, idx) in editingQuestion.options"
              :key="idx"
              class="option-item"
            >
              <el-input
                v-model="option.label"
                placeholder="标签"
                class="option-label-input"
                maxlength="2"
              />
              <el-input
                v-model="option.content"
                placeholder="选项内容"
                class="option-content-input"
              />
              <el-button
                type="danger"
                size="small"
                circle
                :icon="Close"
                @click="removeOption(idx)"
              />
            </div>
            <el-button type="primary" plain size="small" @click="addOption" class="add-option-btn">
              + 添加选项
            </el-button>
          </div>
        </el-form-item>

        <el-form-item label="答案">
          <el-input v-model="editingQuestion.answer" placeholder="请输入答案（如：A 或 AB）" />
        </el-form-item>

        <el-form-item label="难度">
          <el-rate
            v-model="editingQuestion.difficulty"
            :colors="['#F59E0B', '#F59E0B', '#EF4444']"
            show-score
            score-template="{value} 星"
          />
        </el-form-item>

        <el-form-item label="知识点">
          <div class="knowledge-points-container">
            <el-tag
              v-for="(point, idx) in editingQuestion.knowledge_points"
              :key="idx"
              closable
              type="info"
              @close="removeKnowledgePoint(idx)"
              class="knowledge-point-tag"
            >
              {{ point }}
            </el-tag>
            <el-input
              v-if="showKnowledgePointInput"
              v-model="newKnowledgePoint"
              size="small"
              placeholder="输入知识点"
              class="knowledge-point-input"
              @blur="addKnowledgePoint"
              @keyup.enter="addKnowledgePoint"
            />
            <el-button
              v-else
              size="small"
              type="primary"
              plain
              @click="showKnowledgePointInput = true"
              class="add-knowledge-btn"
            >
              + 添加
            </el-button>
          </div>
        </el-form-item>

        <el-form-item label="解析">
          <el-input
            v-model="editingQuestion.analysis"
            type="textarea"
            :rows="3"
            placeholder="请输入题目解析（可选）"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button size="large" @click="closeEditQuestionDialog">取消</el-button>
          <el-button type="primary" size="large" :loading="savingPreview" :disabled="savingPreview" @click="saveQuestion">保存修改</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 编辑知识板块对话框 -->
    <el-dialog
      v-model="editBlockDialogVisible"
      title="编辑知识板块"
      width="700px"
      :close-on-click-modal="false"
      class="edit-dialog"
      @close="closeEditBlockDialog"
    >
      <el-form v-if="editingBlock" :model="editingBlock" label-width="100px" class="edit-form">
        <el-form-item label="标题">
          <el-input
            v-model="editingBlock.title"
            placeholder="请输入板块标题"
            maxlength="100"
            show-word-limit
          />
        </el-form-item>

        <el-form-item label="摘要">
          <el-input
            v-model="editingBlock.summary"
            type="textarea"
            :rows="4"
            placeholder="请输入板块摘要"
            maxlength="500"
            show-word-limit
          />
        </el-form-item>

        <el-form-item label="关键点">
          <div class="list-editor">
            <div
              v-for="(point, idx) in editingBlock.key_points"
              :key="idx"
              class="list-item"
            >
              <el-input
                v-model="editingBlock.key_points[idx]"
                placeholder="输入关键点"
                class="list-item-input"
              />
              <el-button
                type="danger"
                size="small"
                circle
                :icon="Close"
                @click="editingBlock.key_points.splice(idx, 1)"
              />
            </div>
            <el-button
              type="primary"
              plain
              size="small"
              @click="editingBlock.key_points.push('')"
              class="add-list-item-btn"
            >
              + 添加关键点
            </el-button>
          </div>
        </el-form-item>

        <el-form-item label="示例">
          <div class="list-editor">
            <div
              v-for="(example, idx) in editingBlock.examples"
              :key="idx"
              class="list-item"
            >
              <el-input
                v-model="editingBlock.examples[idx]"
                placeholder="输入示例"
                class="list-item-input"
              />
              <el-button
                type="danger"
                size="small"
                circle
                :icon="Close"
                @click="editingBlock.examples.splice(idx, 1)"
              />
            </div>
            <el-button
              type="primary"
              plain
              size="small"
              @click="editingBlock.examples.push('')"
              class="add-list-item-btn"
            >
              + 添加示例
            </el-button>
          </div>
        </el-form-item>

        <el-form-item label="页码范围">
          <el-input
            v-model="editingBlock.page_range"
            placeholder="例如：1-5 或 10"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button size="large" @click="closeEditBlockDialog">取消</el-button>
          <el-button type="primary" size="large" :loading="savingPreview" :disabled="savingPreview" @click="saveBlock">保存修改</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Document, Close } from '@element-plus/icons-vue'
import { getTaskPreview, publishTask, updateTaskPreview, type ImportTaskVO } from '@/api/import'
import { ApiError } from '@/utils/request'

// 路由
const route = useRoute()
const router = useRouter()

// 数据类型定义
interface Option {
  label: string
  content: string
}

interface QuestionDraft {
  type: string
  content: string
  options: Option[]
  answer: string
  analysis?: string
  difficulty: number
  knowledge_points: string[]
  page_no?: number
}

interface Chapter {
  name: string
  knowledge_points: string[]
  questions: QuestionDraft[]
}

interface QuestionBankExtractionResult {
  subject: string
  chapters: Chapter[]
}

interface Block {
  title: string
  summary: string
  key_points: string[]
  examples: string[]
  page_range: string
}

interface LearningResourceExtractionResult {
  subject: string
  title: string
  blocks: Block[]
}

// 状态管理
const loading = ref(false)
const publishing = ref(false)
const savingPreview = ref(false)
const error = ref(false)
const task = ref<ImportTaskVO | null>(null)
const questionBankData = ref<QuestionBankExtractionResult | null>(null)
const learningResourceData = ref<LearningResourceExtractionResult | null>(null)
const activeChapter = ref('0')

// 编辑题目相关状态
const editQuestionDialogVisible = ref(false)
const editingQuestion = ref<QuestionDraft | null>(null)
const editingChapter = ref<Chapter | null>(null)
const editingQuestionTarget = ref<QuestionDraft | null>(null)
const editingQuestionPath = ref<{ chapterIndex: number; questionIndex: number } | null>(null)
const showKnowledgePointInput = ref(false)
const newKnowledgePoint = ref('')

// 编辑知识板块相关状态
const editBlockDialogVisible = ref(false)
const editingBlock = ref<Block | null>(null)
const editingBlockTarget = ref<Block | null>(null)
const editingBlockIndex = ref<number | null>(null)

// 计算属性
const canEdit = computed(() => task.value?.canEdit === true)
const canPublish = computed(() => task.value?.canPublish === true && !savingPreview.value)

// 生命周期
onMounted(() => {
  loadTaskPreview()
})

// 加载任务预览数据
const loadTaskPreview = async () => {
  const taskId = Number(route.params.taskId)
  if (!taskId) {
    ElMessage.error('任务ID无效')
    error.value = true
    return
  }

  loading.value = true
  error.value = false
  try {
    const res = await getTaskPreview(taskId)
    task.value = res

    if (task.value.aiResult) {
      parseAiResult(task.value.aiResult)
    }
  } catch (err: any) {
    ElMessage.error(err.message || '加载预览数据失败')
    error.value = true
  } finally {
    loading.value = false
  }
}

// 解析AI结果
const parseAiResult = (aiResultJson: string) => {
  try {
    const result = JSON.parse(aiResultJson)
    if (task.value?.importType === 'QUESTION_BANK') {
      questionBankData.value = result as QuestionBankExtractionResult
    } else if (task.value?.importType === 'LEARNING_RESOURCE') {
      learningResourceData.value = result as LearningResourceExtractionResult
    }
  } catch (err) {
    ElMessage.error('解析预览数据失败')
    console.error('Parse AI result error:', err)
  }
}

// 状态文本转换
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

const getStatusTagType = (status: string) => {
  const typeMap: Record<string, any> = {
    UPLOADED: 'info',
    PARSING: 'warning',
    AI_EXTRACTING: 'warning',
    REVIEWING: 'primary',
    PUBLISHED: 'success',
    FAILED: 'danger',
  }
  return typeMap[status] || 'info'
}

const getImportTypeText = (importType: string) => {
  return importType === 'QUESTION_BANK' ? '题库导入' : '学习资源导入'
}

// 题型文本转换
const getQuestionTypeText = (type: string) => {
  const typeMap: Record<string, string> = {
    SINGLE: '单选',
    MULTIPLE: '多选',
    JUDGE: '判断',
    ESSAY: '简答',
  }
  return typeMap[type] || type
}

const getQuestionTypeColor = (type: string) => {
  const colorMap: Record<string, any> = {
    SINGLE: 'primary',
    MULTIPLE: 'success',
    JUDGE: 'warning',
    ESSAY: 'info',
  }
  return colorMap[type] || 'info'
}

// 编辑题目相关函数
const editQuestion = (chapter: Chapter, question: QuestionDraft) => {
  if (!canEdit.value) return
  editingChapter.value = chapter
  editingQuestionTarget.value = question
  const chapterIndex = questionBankData.value?.chapters.indexOf(chapter) ?? -1
  const questionIndex = chapter.questions.indexOf(question)
  editingQuestionPath.value = chapterIndex >= 0 && questionIndex >= 0 ? { chapterIndex, questionIndex } : null
  const draft: QuestionDraft = JSON.parse(JSON.stringify(question))

  // 确保必要字段有默认值
  if (!draft.options) draft.options = []
  if (!draft.knowledge_points) draft.knowledge_points = []
  if (!draft.difficulty) draft.difficulty = 3

  editingQuestion.value = draft
  editQuestionDialogVisible.value = true
}

const closeEditQuestionDialog = () => {
  editQuestionDialogVisible.value = false
  editingQuestion.value = null
  editingChapter.value = null
  editingQuestionTarget.value = null
  editingQuestionPath.value = null
  showKnowledgePointInput.value = false
  newKnowledgePoint.value = ''
}

const saveQuestion = async () => {
  if (!canEdit.value || !editingQuestion.value || !editingChapter.value) return

  if (editingQuestionTarget.value) {
    const original = JSON.parse(JSON.stringify(editingQuestionTarget.value)) as QuestionDraft
    Object.assign(editingQuestionTarget.value, editingQuestion.value)
    try {
      const saved = await persistPreview()
      if (!saved) return
      ElMessage.success('题目已保存')
      closeEditQuestionDialog()
    } catch (error: any) {
      Object.assign(editingQuestionTarget.value, original)
      ElMessage.error(error.message || '保存题目失败')
    }
  }
}

const addOption = () => {
  if (!editingQuestion.value) return
  if (!editingQuestion.value.options) {
    editingQuestion.value.options = []
  }
  const nextLabel = String.fromCharCode(65 + editingQuestion.value.options.length)
  editingQuestion.value.options.push({
    label: nextLabel,
    content: '',
  })
}

const removeOption = (index: number) => {
  if (!editingQuestion.value) return
  editingQuestion.value.options.splice(index, 1)
}

const addKnowledgePoint = () => {
  if (!editingQuestion.value || !newKnowledgePoint.value.trim()) {
    showKnowledgePointInput.value = false
    newKnowledgePoint.value = ''
    return
  }

  if (!editingQuestion.value.knowledge_points) {
    editingQuestion.value.knowledge_points = []
  }

  editingQuestion.value.knowledge_points.push(newKnowledgePoint.value.trim())
  newKnowledgePoint.value = ''
  showKnowledgePointInput.value = false
}

const removeKnowledgePoint = (index: number) => {
  if (!editingQuestion.value) return
  editingQuestion.value.knowledge_points.splice(index, 1)
}

// 编辑知识板块相关函数
const editBlock = (block: Block) => {
  if (!canEdit.value) return
  editingBlockTarget.value = block
  const index = learningResourceData.value?.blocks.indexOf(block) ?? -1
  editingBlockIndex.value = index >= 0 ? index : null
  const draft: Block = JSON.parse(JSON.stringify(block))

  // 确保数组字段存在
  if (!draft.key_points) draft.key_points = []
  if (!draft.examples) draft.examples = []

  editingBlock.value = draft
  editBlockDialogVisible.value = true
}

const closeEditBlockDialog = () => {
  editBlockDialogVisible.value = false
  editingBlock.value = null
  editingBlockTarget.value = null
  editingBlockIndex.value = null
}

const saveBlock = async () => {
  if (!canEdit.value || !editingBlock.value || !learningResourceData.value) return

  if (editingBlockTarget.value) {
    const original = JSON.parse(JSON.stringify(editingBlockTarget.value)) as Block
    Object.assign(editingBlockTarget.value, editingBlock.value)
    try {
      const saved = await persistPreview()
      if (!saved) return
      ElMessage.success('板块已保存')
      closeEditBlockDialog()
    } catch (error: any) {
      Object.assign(editingBlockTarget.value, original)
      ElMessage.error(error.message || '保存板块失败')
    }
  }
}

/** 每次编辑确认都立即提交完整预览及当前版本，发布不会再补发一次 PATCH。 */
const persistPreview = async (): Promise<boolean> => {
  if (!task.value || !canEdit.value || savingPreview.value) return false
  const updatedResult = task.value.importType === 'QUESTION_BANK'
    ? questionBankData.value
    : learningResourceData.value
  if (!updatedResult) return false

  savingPreview.value = true
  try {
    const updatedTask = await updateTaskPreview(
      task.value.id,
      JSON.stringify(updatedResult),
      task.value.version,
    )
    task.value = updatedTask
    if (updatedTask.aiResult) parseAiResult(updatedTask.aiResult)
    return true
  } catch (error) {
    if (error instanceof ApiError && error.code === 40900) {
      ElMessage.warning('预览已被其他人更新，已重新加载服务端版本；请核对后再次保存。')
      await loadTaskPreview()
      reconnectEditingTarget()
      return false
    }
    throw error
  } finally {
    savingPreview.value = false
  }
}

const reconnectEditingTarget = () => {
  if (editingQuestion.value && editingQuestionPath.value && questionBankData.value) {
    const { chapterIndex, questionIndex } = editingQuestionPath.value
    const chapter = questionBankData.value.chapters[chapterIndex]
    const question = chapter?.questions[questionIndex]
    if (chapter && question) {
      editingChapter.value = chapter
      editingQuestionTarget.value = question
    }
  }
  if (editingBlock.value && editingBlockIndex.value !== null && learningResourceData.value) {
    const block = learningResourceData.value.blocks[editingBlockIndex.value]
    if (block) editingBlockTarget.value = block
  }
}

// 发布任务
const handlePublish = async () => {
  if (!canPublish.value || savingPreview.value) return
  try {
    await ElMessageBox.confirm(
      '确认发布此导入任务吗？发布后将创建题目或学习资源。',
      '确认发布',
      {
        confirmButtonText: '确认发布',
        cancelButtonText: '取消',
        type: 'warning',
      }
    )

    publishing.value = true

    await publishTask(Number(route.params.taskId))
    ElMessage.success('发布成功！内容已导入系统')

    // 延迟跳转，让用户看到成功消息
    setTimeout(() => {
      router.push('/import')
    }, 1500)
  } catch (err: any) {
    if (err !== 'cancel') {
      ElMessage.error(err.message || '发布失败')
    }
  } finally {
    publishing.value = false
  }
}

// 返回
const goBack = () => {
  router.push('/import')
}
</script>

<style scoped>
/* ======================
   全局容器（与页面背景一体，不再做卡片浮层）
   ====================== */
.import-preview-container {
  min-height: 100vh;
  background: transparent;
  padding: 8px 0 120px;
}

/* ======================
   加载和错误状态
   ====================== */
.preview-skeleton {
  max-width: 1200px;
  margin: 0 auto;
  background: transparent;
  padding: 32px 0;
  border-radius: 12px;
  box-shadow: none;
}

.error-state,
.no-data-state {
  max-width: 600px;
  margin: 80px auto;
  padding: 48px 24px;
  background: transparent;
  border-radius: 12px;
  box-shadow: none;
}

/* ======================
   主内容区域
   ====================== */
.preview-content {
  max-width: 1400px;
  margin: 0 auto;
}

/* ======================
   任务信息头部
   ====================== */
.task-header-section {
  margin-bottom: 32px;
}

.task-info-card {
  background: transparent;
  border-radius: 0;
  padding: 0 0 20px;
  border-bottom: 1px solid var(--border-200);
  box-shadow: none;
}

.task-title-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
}

.task-title {
  font-size: 20px;
  font-weight: 600;
  color: var(--text-900);
  margin: 0;
  flex: 1;
}

.task-status-badges {
  display: flex;
  gap: 12px;
  align-items: center;
}

/* ======================
   区域标题
   ====================== */
.section-header {
  margin-bottom: 24px;
}

.section-title {
  font-size: 18px;
  font-weight: 600;
  color: var(--text-900);
  margin: 0 0 8px 0;
}

.section-subtitle {
  font-size: 14px;
  color: var(--text-500);
  margin: 4px 0;
}

/* ======================
   题库预览样式
   ====================== */
.question-bank-section {
  background: transparent;
  border-radius: 0;
  padding: 8px 0 0;
  box-shadow: none;
  margin-bottom: 24px;
}

.chapter-tabs {
  margin-top: 24px;
}

.chapter-content-area {
  padding: 24px 0;
}

.chapter-knowledge-section {
  background: var(--primary-50);
  border-left: 4px solid var(--primary-600);
  padding: 16px 20px;
  margin-bottom: 24px;
  border-radius: 8px;
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.knowledge-label {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-700);
  white-space: nowrap;
  line-height: 32px;
}

.knowledge-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.knowledge-tag {
  font-size: 13px;
}

/* ======================
   题目表格
   ====================== */
.questions-table {
  width: 100%;
  border-radius: 8px;
  overflow: hidden;
}

.questions-table :deep(.el-table__header) {
  font-weight: 600;
}

.question-content-cell {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
}

.question-text {
  flex: 1;
  line-height: 1.6;
  color: var(--text-700);
}

.answer-tag {
  font-family: 'Monaco', 'Courier New', monospace;
  font-weight: 600;
}

.knowledge-points-cell {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.point-mini-tag {
  font-size: 12px;
}

/* ======================
   学习资源预览样式
   ====================== */
.learning-resource-section {
  background: transparent;
  border-radius: 0;
  padding: 8px 0 0;
  box-shadow: none;
  margin-bottom: 24px;
}

.blocks-grid {
  margin-top: 24px;
}

.block-col {
  margin-bottom: 24px;
}

.block-card {
  height: 100%;
  border-radius: var(--radius-md);
  transition: border-color var(--dur-fast) var(--ease-out);
  border: 1px solid var(--border-200) !important;
  box-shadow: none !important;
  background: transparent;
}

.block-card:hover {
  border-color: var(--primary-600);
}

.block-card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

.block-card-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-900);
  margin: 0;
  flex: 1;
  line-height: 1.5;
}

.block-edit-btn {
  flex-shrink: 0;
}

.block-card-body {
  font-size: 14px;
  color: var(--text-700);
}

.block-section {
  margin-bottom: 20px;
}

.block-section:last-child {
  margin-bottom: 0;
}

.block-section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--primary-700);
  margin: 0 0 8px 0;
  text-transform: uppercase;
  letter-spacing: 0.5px;
}

.block-summary {
  margin: 0;
  line-height: 1.6;
  color: var(--text-500);
}

.key-points-list,
.examples-list {
  margin: 0;
  padding-left: 20px;
  list-style: none;
}

.key-point-item,
.example-item {
  position: relative;
  margin-bottom: 8px;
  padding-left: 12px;
  line-height: 1.6;
  color: var(--text-500);
}

.key-point-item::before {
  content: '●';
  position: absolute;
  left: 0;
  color: var(--primary-500);
  font-size: 12px;
}

.example-item::before {
  content: '▸';
  position: absolute;
  left: 0;
  color: var(--accent-500);
  font-size: 12px;
}

.block-page-range {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px solid var(--border-200);
  font-size: 13px;
  color: var(--text-500);
}

.page-icon {
  font-size: 16px;
}

/* ======================
   底部操作栏
   ====================== */
.action-bar {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  background: #FFFFFF;
  border-top: 1px solid var(--border-200);
  padding: 16px 24px;
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  border-top: 1px solid var(--border-200);
  z-index: 100;
}

.publish-btn {
  min-width: 140px;
}

/* ======================
   编辑对话框样式
   ====================== */
.edit-dialog :deep(.el-dialog) {
  border-radius: 12px;
}

.edit-dialog :deep(.el-dialog__header) {
  padding: 24px 24px 16px;
  border-bottom: 1px solid var(--border-200);
}

.edit-dialog :deep(.el-dialog__title) {
  font-size: 18px;
  font-weight: 600;
  color: var(--text-900);
}

.edit-dialog :deep(.el-dialog__body) {
  padding: 24px;
  max-height: 60vh;
  overflow-y: auto;
}

.edit-form :deep(.el-form-item__label) {
  font-weight: 600;
  color: var(--text-700);
}

/* 选项编辑器 */
.options-container,
.list-editor {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.option-item,
.list-item {
  display: flex;
  align-items: center;
  gap: 8px;
}

.option-label-input {
  width: 70px;
  flex-shrink: 0;
}

.option-content-input,
.list-item-input {
  flex: 1;
}

.add-option-btn,
.add-list-item-btn {
  align-self: flex-start;
}

/* 知识点编辑器 */
.knowledge-points-container {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.knowledge-point-tag {
  font-size: 13px;
}

.knowledge-point-input {
  width: 150px;
}

.add-knowledge-btn {
  font-size: 13px;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

/* ======================
   响应式设计
   ====================== */
@media (max-width: 768px) {
  .import-preview-container {
    padding: 16px 12px 100px;
  }

  .task-info-card {
    padding: 16px 20px;
  }

  .task-title-row {
    flex-direction: column;
    align-items: flex-start;
  }

  .task-title {
    font-size: 18px;
  }

  .question-bank-section,
  .learning-resource-section {
    padding: 20px 16px;
  }

  .chapter-knowledge-section {
    flex-direction: column;
    gap: 8px;
  }

  .questions-table {
    font-size: 13px;
  }

  .questions-table :deep(.el-table__cell) {
    padding: 8px 4px;
  }

  .block-card {
    margin-bottom: 16px;
  }

  .action-bar {
    padding: 12px 16px;
    flex-wrap: wrap;
  }

  .action-bar .el-button {
    flex: 1;
    min-width: 100px;
  }

  .edit-dialog :deep(.el-dialog) {
    width: 95% !important;
    margin: 0 auto;
  }
}

@media (max-width: 480px) {
  .task-status-badges {
    width: 100%;
  }

  .section-title {
    font-size: 16px;
  }

  .block-card-title {
    font-size: 15px;
  }
}
</style>
