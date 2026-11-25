<template>
  <div class="import-preview-container admin-scope" data-testid="import-preview-page">
    <LearningPageHeader title="导入预览" />
    <nav class="import-steps" aria-label="导入流程">
      <RouterLink to="/import/upload">上传资料</RouterLink><span aria-hidden="true">/</span>
      <span :aria-current="task?.status !== 'PUBLISHED' ? 'step' : undefined">核对内容</span><span aria-hidden="true">/</span>
      <span :aria-current="task?.status === 'PUBLISHED' ? 'step' : undefined">发布</span>
    </nav>
    <el-skeleton v-if="loading" :rows="8" animated class="preview-skeleton" aria-label="加载导入预览" />
    <div v-else-if="error" class="learning-error" role="alert">{{ error }}<el-button @click="loadTaskPreview">重新加载</el-button></div>
    <div v-else-if="task" class="preview-content">
      <div class="preview-file">
        <p>{{ task.fileName }}</p>
        <span>{{ previewSubject }}</span>
        <span v-if="task.subjectReviewStatus === 'PENDING'" class="preview-badge is-pending">待审学科</span>
        <span v-if="task.requestedCategoryName" class="preview-badge">新分类：{{ task.requestedCategoryName }}</span>
        <span v-if="isMarkdownTask" class="preview-badge">Markdown 原文直通（免 AI 抽取）</span>
        <span>{{ contentCount }}</span>
        <span v-if="task.status !== 'REVIEWING'" role="status" :class="{ 'is-rejected': task.status === 'REJECTED' }">{{ getStatusText(task.status) }}</span>
      </div>
      <div v-if="task.status === 'REJECTED' && task.reviewReason" class="review-banner is-rejected" role="alert">
        <strong>审核已驳回：</strong><span>{{ task.reviewReason }}</span>
      </div>
      <div v-else-if="task.status === 'REVIEWING' && task.subjectReviewStatus === 'PENDING' && !isAdmin" class="review-banner is-pending" role="status">
        新学科「{{ task.subjectName }}」待管理员审核，通过后将同步创建学科并发布内容。
      </div>
      <div v-if="questionBankData" class="question-bank-section">
        <nav class="chapter-nav" aria-label="核对章节">
          <button v-for="(chapter, index) in questionBankData.chapters" :key="index" type="button" :aria-pressed="activeChapter === String(index)" @click="activeChapter = String(index)">{{ chapter.name }}<span>{{ chapter.questions.length }} 题</span></button>
        </nav>
        <template v-if="activeChapterData">
          <p v-if="activeChapterData.knowledge_points?.length" class="chapter-knowledge">{{ activeChapterData.knowledge_points.join('、') }}</p>
          <div class="question-table-scroll" role="region" aria-label="章节题目，横向滚动查看全部列" tabindex="0">
            <table class="questions-table">
              <caption class="sr-only">{{ activeChapterData.name }}</caption>
              <thead><tr><th scope="col">序号</th><th scope="col">题型</th><th scope="col">题目内容</th><th scope="col">难度</th><th scope="col">答案</th><th scope="col">知识点</th><th v-if="canEdit" scope="col">操作</th></tr></thead>
              <tbody><tr v-for="(question, index) in activeChapterData.questions" :key="index">
                <td>{{ index + 1 }}</td><td>{{ getQuestionTypeText(question.type) }}</td>
                <td class="question-content"><details><summary>{{ question.content }}</summary><ul v-if="question.options?.length" class="question-options"><li v-for="option in question.options" :key="option.label">{{ option.label }}. {{ option.content }}</li></ul><p v-if="question.analysis" class="question-analysis">{{ question.analysis }}</p></details></td>
                <td>{{ question.difficulty || 3 }} / 5</td><td class="question-answer">{{ question.answer }}</td><td class="question-knowledge">{{ question.knowledge_points?.join('、') }}</td>
                <td v-if="canEdit" class="question-action"><el-button link type="primary" :disabled="publishing || savingPreview" :aria-label="`编辑第 ${index + 1} 题`" @click="editQuestion(activeChapterData, question)">编辑</el-button></td>
              </tr></tbody>
            </table>
          </div>
        </template>
      </div>
      <section v-else-if="learningResourceData" class="learning-resource-section" :aria-label="learningResourceData.title">
        <h2 class="resource-document-title">{{ learningResourceData.title }}</h2>
        <article v-for="(block, index) in learningResourceData.blocks" :key="index" class="preview-block">
          <div class="block-title-row"><h3>{{ block.title }}</h3><el-button v-if="canEdit" link type="primary" :disabled="publishing || savingPreview" :aria-label="`编辑 ${block.title}`" @click="editBlock(block)">编辑</el-button></div>
          <p v-if="block.summary" class="block-summary">{{ block.summary }}</p>
          <div v-if="block.content_markdown" class="block-markdown">
            <h4>{{ isMarkdownTask ? 'Markdown 原文' : '详细讲解' }}</h4>
            <MarkdownStream :text="block.content_markdown" />
          </div>
          <div class="block-details">
            <section v-if="block.key_points?.length"><h4>关键点</h4><ul><li v-for="(point, idx) in block.key_points" :key="idx">{{ point }}</li></ul></section>
            <section v-if="block.examples?.length"><h4>示例</h4><ul><li v-for="(example, idx) in block.examples" :key="idx">{{ example }}</li></ul></section>
          </div>
          <section v-if="block.worked_examples?.length" class="block-worked">
            <h4>典型例题</h4>
            <div v-for="(item, wIdx) in block.worked_examples" :key="wIdx" class="block-worked-card">
              <p class="block-worked-title"><strong>例题 {{ wIdx + 1 }}<template v-if="item.title"> · {{ item.title }}</template></strong></p>
              <p class="block-worked-text">{{ item.prompt }}</p>
              <div v-if="item.solution" class="block-worked-meta">
                <strong>解析：</strong>
                <!-- eslint-disable-next-line vue/no-v-html -- 经 DOMPurify 白名单消毒 -->
                <div class="block-worked-solution" v-html="renderWorkedSolution(item.solution)" />
              </div>
              <p v-if="item.answer" class="block-worked-meta block-worked-answer"><strong>答案：</strong>{{ item.answer }}</p>
            </div>
          </section>
          <section v-if="block.images?.length" class="block-images">
            <h4>关联配图（{{ block.images.length }}）</h4>
            <div class="block-image-grid">
              <figure v-for="img in block.images" :key="img.stored_file_id" class="block-figure">
                <AuthenticatedImage
                  v-if="img.stored_file_id"
                  :src="`/api/files/${img.stored_file_id}/download?inline=true`"
                  :alt="img.caption || '讲义配图'"
                  class="block-figure-img"
                />
                <figcaption class="block-figure-cap">
                  {{ img.caption || '讲义配图' }}<template v-if="img.page_no"> · P.{{ img.page_no }}</template>
                </figcaption>
              </figure>
            </div>
          </section>
          <p v-if="block.page_range" class="block-page-range">第 {{ block.page_range }} 页</p>
        </article>
      </section>
      <p v-else class="no-data-state" role="status">暂无预览内容</p>
      <div class="action-bar">
        <el-button size="large" :disabled="publishing || savingPreview || reviewing" @click="goBack">返回上传</el-button>
        <el-button v-if="canResubmit" type="primary" size="large" :loading="reviewing" :disabled="savingPreview" @click="openResubmitDialog">调整归属并重新提交</el-button>
        <el-button v-if="canAdminReview" type="danger" plain size="large" :disabled="publishing || savingPreview || reviewing" @click="openRejectDialog">驳回</el-button>
        <el-button v-if="canAdminApprovePending" type="primary" size="large" :loading="reviewing" :disabled="savingPreview || (!questionBankData && !learningResourceData)" @click="openApproveDialog">通过并发布</el-button>
        <el-button v-if="canPublish" type="primary" size="large" :loading="publishing" :disabled="savingPreview || reviewing || (!questionBankData && !learningResourceData)" @click="handlePublish">发布到系统</el-button>
      </div>
    </div>
    <!-- 编辑题目对话框 -->
    <el-dialog
      v-model="editQuestionDialogVisible"
      title="编辑题目"
      width="min(800px, calc(100vw - 48px))"
      :close-on-click-modal="false" :before-close="beforeCloseEditor"
      class="import-edit-dialog" top="5vh" append-to-body :close-on-press-escape="!savingPreview" :show-close="!savingPreview"
      @close="closeEditQuestionDialog"
    >
      <el-form v-if="editingQuestion" :disabled="savingPreview" :model="editingQuestion" label-width="100px" class="edit-form">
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
                :aria-label="`选项 ${idx + 1} 标签`" placeholder="标签"
                class="option-label-input"
                maxlength="2"
              />
              <el-input
                v-model="option.content"
                :aria-label="`选项 ${idx + 1} 内容`" placeholder="选项内容"
                class="option-content-input"
              />
              <el-button
                type="danger"
                size="small"
                circle
                :icon="Close"
                :aria-label="`删除选项 ${idx + 1}`" @click="removeOption(idx)"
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
          <el-button size="large" :disabled="savingPreview" @click="closeEditQuestionDialog">取消</el-button>
          <el-button type="primary" size="large" :loading="savingPreview" :disabled="savingPreview" @click="saveQuestion">保存修改</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 编辑知识板块对话框 -->
    <el-dialog
      v-model="editBlockDialogVisible"
      title="编辑知识板块"
      width="min(700px, calc(100vw - 48px))"
      :close-on-click-modal="false" :before-close="beforeCloseEditor"
      class="import-edit-dialog" top="5vh" append-to-body :close-on-press-escape="!savingPreview" :show-close="!savingPreview"
      @close="closeEditBlockDialog"
    >
      <el-form v-if="editingBlock" :disabled="savingPreview" :model="editingBlock" label-width="100px" class="edit-form">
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
            :rows="3"
            placeholder="请输入板块导读摘要"
            maxlength="500"
            show-word-limit
          />
        </el-form-item>

        <el-form-item label="详细讲解">
          <el-input
            v-model="editingBlock.content_markdown"
            type="textarea"
            :rows="6"
            placeholder="支持 Markdown 分段、表格与代码块"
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
                :aria-label="`关键点 ${idx + 1}`" placeholder="输入关键点"
                class="list-item-input"
              />
              <el-button
                type="danger"
                size="small"
                circle
                :icon="Close"
                :aria-label="`删除关键点 ${idx + 1}`" @click="editingBlock.key_points.splice(idx, 1)"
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
                :aria-label="`示例 ${idx + 1}`" placeholder="输入示例"
                class="list-item-input"
              />
              <el-button
                type="danger"
                size="small"
                circle
                :icon="Close"
                :aria-label="`删除示例 ${idx + 1}`" @click="editingBlock.examples.splice(idx, 1)"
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

        <el-form-item label="典型例题">
          <div class="list-editor">
            <div
              v-for="(item, wIdx) in editingBlock.worked_examples"
              :key="wIdx"
              class="worked-edit-item"
            >
              <div class="list-item">
                <el-input v-model="item.title" placeholder="例题标题（可选，如 例 1.1）" class="list-item-input" />
                <el-button
                  type="danger"
                  size="small"
                  circle
                  :icon="Close"
                  :aria-label="`删除例题 ${wIdx + 1}`"
                  @click="editingBlock.worked_examples?.splice(wIdx, 1)"
                />
              </div>
              <el-input v-model="item.prompt" type="textarea" :rows="2" placeholder="例题题干" />
              <el-input v-model="item.solution" type="textarea" :rows="2" placeholder="解题分析与步骤" />
              <el-input v-model="item.answer" placeholder="最终答案或结论（可选）" />
            </div>
            <el-button
              type="primary"
              plain
              size="small"
              class="add-list-item-btn"
              @click="editingBlock.worked_examples?.push({ title: '', prompt: '', solution: '', answer: '' })"
            >
              + 添加例题
            </el-button>
          </div>
        </el-form-item>

        <el-form-item v-if="editingBlock.images?.length" label="关联配图">
          <div class="list-editor">
            <div
              v-for="(img, imgIdx) in editingBlock.images"
              :key="img.stored_file_id"
              class="image-edit-item"
            >
              <AuthenticatedImage
                v-if="img.stored_file_id"
                :src="`/api/files/${img.stored_file_id}/download?inline=true`"
                :alt="img.caption || '讲义配图'"
                class="image-edit-thumb"
              />
              <el-input v-model="img.caption" placeholder="输入配图图注" class="list-item-input" />
              <el-button
                type="danger"
                size="small"
                circle
                :icon="Close"
                :aria-label="`移除配图 ${imgIdx + 1}`"
                @click="editingBlock.images?.splice(imgIdx, 1)"
              />
            </div>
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
          <el-button size="large" :disabled="savingPreview" @click="closeEditBlockDialog">取消</el-button>
          <el-button type="primary" size="large" :loading="savingPreview" :disabled="savingPreview" @click="saveBlock">保存修改</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 管理员审核通过对话框 -->
    <el-dialog
      v-model="approveDialogVisible"
      title="通过审核并发布"
      width="min(520px, calc(100vw - 48px))"
      class="import-edit-dialog"
      append-to-body
      :close-on-click-modal="false"
      :close-on-press-escape="!reviewing"
      :show-close="!reviewing"
    >
      <el-form label-position="top" :disabled="reviewing">
        <el-form-item label="学科归属方式">
          <el-radio-group v-model="approveMode">
            <el-radio value="create">创建或复用申请学科「{{ task?.subjectName }}」</el-radio>
            <el-radio value="existing">归入已有启用学科</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="approveMode === 'existing'" label="目标学科">
          <el-select v-model="approveSubjectId" filterable placeholder="选择已有学科" style="width: 100%">
            <el-option v-for="subject in enabledSubjects" :key="subject.id" :label="subject.name" :value="subject.id" />
          </el-select>
        </el-form-item>
        <p v-if="task?.requestedCategoryName" class="review-dialog-note">
          发布时将在目标学科下自动创建分类「{{ task.requestedCategoryName }}」。
        </p>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="reviewing" @click="approveDialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="reviewing" @click="submitApprove">确认通过并发布</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 管理员驳回对话框 -->
    <el-dialog
      v-model="rejectDialogVisible"
      title="驳回导入任务"
      width="min(520px, calc(100vw - 48px))"
      class="import-edit-dialog"
      append-to-body
      :close-on-click-modal="false"
      :close-on-press-escape="!reviewing"
      :show-close="!reviewing"
    >
      <el-form label-position="top" :disabled="reviewing">
        <el-form-item label="驳回原因（1–500 字符）" required>
          <el-input
            v-model="rejectReason"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-word-limit
            placeholder="请说明驳回原因，原上传者修改后可重新提交"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="reviewing" @click="rejectDialogVisible = false">取消</el-button>
          <el-button type="danger" :loading="reviewing" @click="submitReject">确认驳回</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 原上传者调整归属并重提对话框 -->
    <el-dialog
      v-model="resubmitDialogVisible"
      title="调整归属并重新提交"
      width="min(520px, calc(100vw - 48px))"
      class="import-edit-dialog"
      append-to-body
      :close-on-click-modal="false"
      :close-on-press-escape="!reviewing"
      :show-close="!reviewing"
    >
      <el-form label-position="top" :disabled="reviewing">
        <el-form-item label="所属学科" required>
          <el-select
            v-model="resubmitForm.subjectId"
            filterable
            allow-create
            clearable
            default-first-option
            placeholder="选择或输入新学科"
            style="width: 100%"
            @change="onResubmitSubjectChange"
          >
            <el-option v-for="subject in enabledSubjects" :key="subject.id" :label="subject.name" :value="subject.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="资料分类（选填）">
          <el-input
            v-if="useResubmitCategoryTextInput"
            v-model="resubmitCategoryText"
            clearable
            maxlength="50"
            :placeholder="isResubmitNewSubject ? '输入新分类名称（留空按章节分类）' : '输入新分类名称（选填）'"
          />
          <el-select
            v-else
            v-model="resubmitForm.categoryId"
            filterable
            allow-create
            clearable
            default-first-option
            :loading="resubmitCategoriesLoading"
            placeholder="选择或输入新分类"
            style="width: 100%"
          >
            <el-option v-for="c in resubmitFlatCategories" :key="c.id" :label="c.label" :value="c.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="reviewing" @click="resubmitDialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="reviewing" @click="submitResubmit">提交审核</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted, watch } from 'vue'
import { getActivePinia } from 'pinia'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Close } from '@element-plus/icons-vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import AuthenticatedImage from '@/components/AuthenticatedImage.vue'
import MarkdownStream from '@/components/MarkdownStream.vue'
import {
  approveImportReview,
  getTaskPreview,
  publishTask,
  rejectImportReview,
  resubmitImportTask,
  updateTaskPreview,
  type ImportTaskVO,
} from '@/api/import'
import { resolveImportTarget } from '@/api/importUploads'
import { getSubjects, type SubjectVO } from '@/api/subject'
import { getCategories } from '@/api/question'
import type { CategoryVO } from '@/types/api'
import { useUserStore } from '@/stores/user'
import { ApiError } from '@/utils/request'
import { renderWorkedSolution } from '@/utils/workedSolution'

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

interface BlockWorkedExample {
  title?: string
  prompt: string
  solution?: string
  answer?: string
}

interface BlockImage {
  asset_key?: string
  stored_file_id?: number
  caption?: string
  page_no?: number
  width?: number
  height?: number
}

interface Block {
  title: string
  summary: string
  content_markdown?: string
  key_points: string[]
  examples: string[]
  worked_examples?: BlockWorkedExample[]
  images?: BlockImage[]
  page_range: string
}

interface LearningResourceExtractionResult {
  subject: string
  title: string
  blocks: Block[]
}

// 状态管理
const activePinia = getActivePinia()
const userStore = activePinia ? useUserStore(activePinia) : null
const loading = ref(false)
const publishing = ref(false)
const savingPreview = ref(false)
const reviewing = ref(false)
const error = ref('')
const subjects = ref<SubjectVO[]>([])
const enabledSubjects = computed(() => subjects.value.filter(subject => subject.status === 1))
const approveDialogVisible = ref(false)
const approveMode = ref<'create' | 'existing'>('create')
const approveSubjectId = ref<number | undefined>(undefined)
const rejectDialogVisible = ref(false)
const rejectReason = ref('')
const resubmitDialogVisible = ref(false)
const resubmitForm = reactive({
  subjectId: undefined as number | string | undefined,
  categoryId: undefined as number | string | undefined,
})
const resubmitCategories = ref<CategoryVO[]>([])
const resubmitCategoriesLoading = ref(false)
let resubmitCatSeq = 0
const resubmitFlatCategories = computed(() =>
  resubmitCategories.value.flatMap(top => [
    { id: top.id, label: top.name },
    ...(top.children ?? []).map(child => ({ id: child.id, label: `${top.name} / ${child.name}` })),
  ]),
)
const isResubmitNewSubject = computed(() => typeof resubmitForm.subjectId === 'string' && resubmitForm.subjectId.trim().length > 0)
const useResubmitCategoryTextInput = computed(() => isResubmitNewSubject.value || (!resubmitCategoriesLoading.value && resubmitFlatCategories.value.length === 0))
const resubmitCategoryText = computed({
  get: () => (typeof resubmitForm.categoryId === 'string' ? resubmitForm.categoryId : ''),
  set: (value: string) => { resubmitForm.categoryId = value || undefined },
})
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
const isAdmin = computed(() => userStore?.isAdmin === true)
const isMarkdownTask = computed(() => Boolean(
  task.value && (task.value.fileType === 'text/markdown' || /\.(md|markdown)$/i.test(task.value.fileName)),
))
const canEdit = computed(() => task.value?.canEdit === true)
const canPublish = computed(() => task.value?.canPublish === true)
const canResubmit = computed(() => task.value?.canResubmit === true)
const canAdminReview = computed(() =>
  isAdmin.value && task.value?.status === 'REVIEWING' && task.value.legacyFrozen === false,
)
const canAdminApprovePending = computed(() =>
  canAdminReview.value && task.value?.subjectId === null,
)
const activeChapterData = computed(() => questionBankData.value?.chapters[Number(activeChapter.value)])
const contentCount = computed(() => questionBankData.value ? `${questionBankData.value.chapters.reduce((total, chapter) => total + chapter.questions.length, 0)} 题` : `${learningResourceData.value?.blocks.length ?? 0} 个知识板块`)
const previewSubject = computed(() => task.value?.subjectName || questionBankData.value?.subject || learningResourceData.value?.subject)
function beforeCloseEditor(done: () => void) { if (!savingPreview.value) done() }

// 生命周期
onMounted(() => {
  loadTaskPreview()
})

// 加载任务预览数据
const loadTaskPreview = async () => {
  const taskId = Number(route.params.taskId)
  if (!taskId) {
    ElMessage.error('任务ID无效')
    error.value = '任务 ID 无效'
    return
  }

  loading.value = true
  error.value = ''
  questionBankData.value = null
  learningResourceData.value = null
  try {
    const res = await getTaskPreview(taskId)
    task.value = res

    if (task.value.aiResult) {
      parseAiResult(task.value.aiResult)
    }
  } catch (err: any) {
    ElMessage.error(err.message || '加载预览数据失败')
    error.value = err.message || '加载预览数据失败'
  } finally {
    loading.value = false
  }
}

// 解析AI结果
const parseAiResult = (aiResultJson: string) => {
  try {
    const result = JSON.parse(aiResultJson)
    if (!result || typeof result !== 'object') throw new Error('预览结构有误')
    if (task.value?.importType === 'QUESTION_BANK' &&
      (!Array.isArray(result.chapters) || result.chapters.some((chapter: Chapter) =>
        !chapter || !Array.isArray(chapter.questions) || chapter.questions.some(question => !question || typeof question !== 'object')))) {
      throw new Error('题库章节结构有误')
    }
    if (task.value?.importType === 'LEARNING_RESOURCE' &&
      (!Array.isArray(result.blocks) || result.blocks.some((block: Block) => !block || typeof block !== 'object'))) {
      throw new Error('知识板块结构有误')
    }
    if (task.value?.importType === 'QUESTION_BANK') {
      questionBankData.value = result as QuestionBankExtractionResult
    } else if (task.value?.importType === 'LEARNING_RESOURCE') {
      learningResourceData.value = result as LearningResourceExtractionResult
    }
  } catch (err) {
    throw new Error('预览数据格式有误，请重新加载')
  }
}

// 状态文本转换
const getStatusText = (status: string) => {
  const statusMap: Record<string, string> = {
    UPLOADED: '已上传',
    PARSING: '解析中',
    AI_EXTRACTING: 'AI抽取中',
    REVIEWING: '待审核',
    REJECTED: '已驳回',
    PUBLISHED: '已发布',
    ARCHIVED: '已归档',
    FAILED: '失败',
  }
  return statusMap[status] || status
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

  // 确保富内容字段存在
  if (draft.content_markdown == null) draft.content_markdown = ''
  if (!draft.key_points) draft.key_points = []
  if (!draft.examples) draft.examples = []
  if (!draft.worked_examples) draft.worked_examples = []
  if (!draft.images) draft.images = []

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
  if (!canPublish.value || savingPreview.value || publishing.value || error.value || (!questionBankData.value && !learningResourceData.value)) return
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

    await router.push('/import')
  } catch (err: any) {
    if (err !== 'cancel' && err !== 'close') {
      ElMessage.error(err.message || '发布失败')
    }
  } finally {
    publishing.value = false
  }
}

async function ensureSubjectsLoaded() {
  if (subjects.value.length) return
  try {
    subjects.value = await getSubjects()
  } catch {
    ElMessage.error('加载学科列表失败')
  }
}

async function openApproveDialog() {
  if (!task.value) return
  approveMode.value = 'create'
  approveSubjectId.value = undefined
  approveDialogVisible.value = true
  await ensureSubjectsLoaded()
}

async function submitApprove() {
  if (!task.value || reviewing.value) return
  if (approveMode.value === 'existing' && !approveSubjectId.value) {
    ElMessage.warning('请选择要归入的目标学科')
    return
  }
  reviewing.value = true
  try {
    await approveImportReview(task.value.id, {
      version: task.value.version,
      ...(approveMode.value === 'existing' && approveSubjectId.value ? { subjectId: approveSubjectId.value } : {}),
    })
    approveDialogVisible.value = false
    ElMessage.success('审核通过并已发布到系统')
    await loadTaskPreview()
  } catch (err: any) {
    if (err instanceof ApiError && err.code === 40900) {
      ElMessage.warning(err.message || '任务状态已变化，已重新加载最新状态')
      approveDialogVisible.value = false
      await loadTaskPreview()
    } else {
      ElMessage.error(err?.message || '审核通过失败')
    }
  } finally {
    reviewing.value = false
  }
}

function openRejectDialog() {
  rejectReason.value = ''
  rejectDialogVisible.value = true
}

async function submitReject() {
  if (!task.value || reviewing.value) return
  const reason = rejectReason.value.trim()
  if (!reason || reason.length > 500) {
    ElMessage.warning('请填写 1–500 个字符的驳回原因')
    return
  }
  reviewing.value = true
  try {
    await rejectImportReview(task.value.id, { version: task.value.version, reason })
    rejectDialogVisible.value = false
    ElMessage.success('已驳回该导入任务')
    await loadTaskPreview()
  } catch (err: any) {
    if (err instanceof ApiError && err.code === 40900) {
      ElMessage.warning(err.message || '任务状态已变化，已重新加载最新状态')
      rejectDialogVisible.value = false
      await loadTaskPreview()
    } else {
      ElMessage.error(err?.message || '驳回失败')
    }
  } finally {
    reviewing.value = false
  }
}

function normalizeResubmitSubject(value: number | string | undefined) {
  if (typeof value !== 'string') return
  const trimmed = value.trim()
  if (!trimmed) { resubmitForm.subjectId = undefined; return }
  const matched = enabledSubjects.value.find(subject => subject.name.trim().toLowerCase() === trimmed.toLowerCase())
  if (matched) resubmitForm.subjectId = matched.id
  else if (value !== trimmed) resubmitForm.subjectId = trimmed
}

function onResubmitSubjectChange(value: number | string | undefined) {
  normalizeResubmitSubject(value)
}

watch(() => resubmitForm.subjectId, async (value) => {
  if (!resubmitDialogVisible.value) return
  if (typeof value === 'number' && Number.isInteger(value) && value > 0) {
    const seq = ++resubmitCatSeq
    resubmitCategoriesLoading.value = true
    try {
      const tree = await getCategories(value)
      if (seq !== resubmitCatSeq) return
      resubmitCategories.value = tree
      if (typeof resubmitForm.categoryId === 'number') {
        const ids = new Set(tree.flatMap(top => [top.id, ...(top.children ?? []).map(child => child.id)]))
        if (!ids.has(resubmitForm.categoryId)) resubmitForm.categoryId = undefined
      }
    } catch {
      if (seq !== resubmitCatSeq) return
      resubmitCategories.value = []
      ElMessage.error('加载该学科分类失败')
    } finally {
      if (seq === resubmitCatSeq) resubmitCategoriesLoading.value = false
    }
  } else {
    resubmitCatSeq++
    resubmitCategories.value = []
    resubmitCategoriesLoading.value = false
    if (typeof resubmitForm.categoryId === 'number') resubmitForm.categoryId = undefined
  }
})

async function openResubmitDialog() {
  if (!task.value) return
  await ensureSubjectsLoaded()
  resubmitForm.subjectId = task.value.subjectId ?? (task.value.subjectName || undefined)
  resubmitForm.categoryId = task.value.categoryId ?? (task.value.requestedCategoryName || undefined)
  resubmitDialogVisible.value = true
  if (typeof resubmitForm.subjectId === 'number' && resubmitForm.subjectId > 0) {
    const seq = ++resubmitCatSeq
    resubmitCategoriesLoading.value = true
    try {
      const tree = await getCategories(resubmitForm.subjectId)
      if (seq === resubmitCatSeq) resubmitCategories.value = tree
    } catch {
      if (seq === resubmitCatSeq) {
        resubmitCategories.value = []
        ElMessage.error('加载该学科分类失败')
      }
    } finally {
      if (seq === resubmitCatSeq) resubmitCategoriesLoading.value = false
    }
  } else {
    resubmitCategories.value = []
  }
}

async function submitResubmit() {
  if (!task.value || reviewing.value) return
  normalizeResubmitSubject(resubmitForm.subjectId)
  if (typeof resubmitForm.categoryId === 'string') {
    const trimmed = resubmitForm.categoryId.trim()
    const matched = resubmitFlatCategories.value.find(c => c.label === trimmed)
    resubmitForm.categoryId = matched ? matched.id : (trimmed || undefined)
  }
  let target
  try {
    target = resolveImportTarget(resubmitForm.subjectId, resubmitForm.categoryId)
  } catch (cause) {
    ElMessage.warning(cause instanceof Error ? cause.message : '请核对学科与分类信息')
    return
  }
  reviewing.value = true
  try {
    await resubmitImportTask(task.value.id, { version: task.value.version, ...target })
    resubmitDialogVisible.value = false
    ElMessage.success('已重新提交审核')
    await loadTaskPreview()
  } catch (err: any) {
    if (err instanceof ApiError && err.code === 40900) {
      ElMessage.warning(err.message || '任务状态已变化，已重新加载最新状态')
      resubmitDialogVisible.value = false
      await loadTaskPreview()
    } else {
      ElMessage.error(err?.message || '重新提交失败')
    }
  } finally {
    reviewing.value = false
  }
}

// 返回
const goBack = () => {
  if (!publishing.value && !savingPreview.value && !reviewing.value) router.push('/import')
}
</script>

<style scoped>
.import-preview-container { max-width: 1480px; margin-inline: auto; min-width: 0; }
.import-steps { display: flex; align-items: center; flex-wrap: wrap; gap: 14px; margin-bottom: 24px; color: var(--text-500); font-size: 14px; }
.import-steps a { color: var(--text-500); text-decoration: none; padding-block: 8px; }
.import-steps a:hover { color: var(--primary-700); text-decoration: underline; }
.import-steps [aria-current] { color: var(--primary-700); font-weight: 600; }
.preview-file { display: flex; flex-wrap: wrap; align-items: baseline; gap: 10px 24px; padding-bottom: 24px; border-bottom: 1px solid var(--border-200); }
.preview-file p { width: 100%; margin: 0; color: var(--text-900); font-size: 16px; font-weight: 600; overflow-wrap: anywhere; }
.preview-file span { color: var(--text-500); font-size: 13px; }
.chapter-nav { display: flex; flex-wrap: wrap; gap: 8px 24px; padding-block: 20px 0; }
.chapter-nav button { display: inline-flex; align-items: center; flex-wrap: wrap; gap: 10px; min-height: 44px; padding: 8px 0; border: 0; border-bottom: 2px solid transparent; background: transparent; color: var(--text-500); font-size: 14px; text-align: left; }
.chapter-nav button[aria-pressed='true'] { color: var(--primary-700); border-bottom-color: var(--primary-600); font-weight: 600; }
.chapter-nav button:hover { color: var(--primary-700); }
.chapter-nav button span { font-size: 12px; }
.chapter-knowledge { margin: 18px 0; font-size: 13px; line-height: 1.8; color: var(--text-500); }
.question-table-scroll { overflow-x: auto; max-width: 100%; margin-top: 20px; scrollbar-color: var(--border-200) var(--bg-surface); }
.questions-table { width: 100%; border-collapse: collapse; font-size: 14px; line-height: 1.7; text-align: left; }
.questions-table th { padding: 14px 12px; background: var(--bg-page); color: var(--text-500); font-size: 13px; font-weight: 600; white-space: nowrap; }
.questions-table td { padding: 20px 12px; border-bottom: 1px solid var(--border-200); vertical-align: top; color: var(--text-700); }
.questions-table td:first-child { font-variant-numeric: tabular-nums; }
.questions-table td:nth-child(2), .questions-table td:nth-child(4) { white-space: nowrap; }
.question-content { min-width: 260px; width: 42%; }
.question-content summary { cursor: pointer; color: var(--text-900); overflow-wrap: anywhere; }
.question-options { margin: 12px 0; padding: 0; list-style: none; }
.question-options li { margin-block: 6px; }
.question-analysis { margin: 12px 0 0; color: var(--text-500); }
.question-answer { min-width: 120px; max-width: 240px; overflow-wrap: anywhere; }
.question-knowledge { min-width: 100px; }
.question-action { position: sticky; right: 0; background: var(--bg-surface); }
.resource-document-title { font-size: 18px; font-weight: 600; margin: 28px 0 4px; color: var(--text-900); overflow-wrap: anywhere; }
.preview-block { padding: 24px 0; border-bottom: 1px solid var(--border-200); }
.block-title-row { display: flex; justify-content: space-between; align-items: baseline; gap: 20px; }
.block-title-row h3 { margin: 0; font-size: 16px; font-weight: 600; color: var(--text-900); overflow-wrap: anywhere; }
.block-title-row :deep(.el-button) { flex-shrink: 0; }
.block-summary { margin: 14px 0 0; max-width: 72ch; font-size: 14px; line-height: 1.8; color: var(--text-700); overflow-wrap: anywhere; }
.block-details { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 24px; margin-top: 20px; }
.block-details h4 { margin: 0 0 8px; font-size: 13px; font-weight: 600; color: var(--text-500); }
.block-details ul { padding-left: 20px; margin: 0; font-size: 14px; line-height: 1.8; color: var(--text-700); overflow-wrap: anywhere; }
.block-page-range { margin: 16px 0 0; font-size: 13px; color: var(--text-500); }
.action-bar { position: sticky; bottom: 0; display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 12px; margin-top: 24px; padding: 16px 0; border-top: 1px solid var(--border-200); background: var(--bg-surface); z-index: 3; }
.action-bar :deep(.el-button + .el-button) { margin-left: 0; }
.preview-skeleton { padding-block: 32px; }
.no-data-state { padding: 48px 0; text-align: center; color: var(--text-500); }
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; }
:global(.import-edit-dialog) { display: flex; flex-direction: column; max-height: 90svh; margin-bottom: 5vh; max-width: calc(100vw - 48px); --el-dialog-bg-color: var(--bg-surface); }
:global(.import-edit-dialog .el-dialog__body) { min-height: 0; flex: 1; max-height: calc(85svh - 140px); overflow-y: auto; overscroll-behavior: contain; padding-right: 8px; scrollbar-color: var(--border-200) var(--bg-surface); }
:global(.import-edit-dialog .el-dialog__header), :global(.import-edit-dialog .el-dialog__footer) { flex-shrink: 0; }
:global(html.dark .import-preview-container .action-bar .el-button--primary) { --el-button-text-color: var(--ink-900); --el-button-hover-text-color: var(--ink-900); }
:global(html.dark .import-edit-dialog .el-button--primary:not(.is-plain)) { --el-button-text-color: var(--ink-900); --el-button-hover-text-color: var(--ink-900); }
:global(.import-edit-dialog .el-input__count), :global(.import-edit-dialog .el-input__count-inner) { color: var(--text-700); background: var(--bg-surface); }
.knowledge-point-tag { --el-tag-text-color: var(--text-700); --el-tag-bg-color: var(--bg-page); --el-tag-border-color: var(--border-200); }
:global(.import-edit-dialog .el-dialog__title) { color: var(--text-900); }
:global(.import-edit-dialog .el-form-item__label) { color: var(--text-700); }
:global(.import-edit-dialog .el-input__wrapper), :global(.import-edit-dialog .el-textarea__inner) { background: var(--bg-surface); }
.options-container, .list-editor { display: flex; flex-direction: column; gap: 12px; width: 100%; }
.option-item, .list-item { display: flex; align-items: center; gap: 8px; }
.option-label-input { width: 65px; flex-shrink: 0; }
.option-content-input, .list-item-input { flex: 1; min-width: 0; }
.add-option-btn, .add-list-item-btn { align-self: flex-start; }
.knowledge-points-container { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.knowledge-point-input { width: 150px; }
.dialog-footer { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 12px; }
@media (max-width: 880px) { .block-details { grid-template-columns: 1fr; gap: 16px; } .questions-table th, .questions-table td { padding-inline: 10px; } }
@media (prefers-reduced-motion: reduce) { .import-preview-container :deep(*) { animation: none !important; transition: none !important; } }
.preview-badge { display: inline-flex; align-items: center; padding: 2px 8px; border-radius: 999px; font-size: 12px; background: var(--bg-page); color: var(--text-700); border: 1px solid var(--border-200); }
.preview-badge.is-pending { color: var(--warning-600); border-color: color-mix(in srgb, var(--warning-600) 30%, transparent); background: color-mix(in srgb, var(--warning-600) 10%, transparent); }
.preview-file .is-rejected { color: var(--danger-600); font-weight: 600; }
.review-banner { margin: 14px 0 20px; padding: 12px 16px; border-radius: 8px; font-size: 13px; line-height: 1.7; }
.review-banner.is-rejected { background: color-mix(in srgb, var(--danger-600) 8%, var(--bg-surface)); border: 1px solid color-mix(in srgb, var(--danger-600) 28%, transparent); color: var(--danger-600); }
.review-banner.is-pending { background: color-mix(in srgb, var(--warning-600) 10%, var(--bg-surface)); border: 1px solid color-mix(in srgb, var(--warning-600) 28%, transparent); color: var(--text-700); }
.review-dialog-note { margin: 0; font-size: 13px; color: var(--text-500); line-height: 1.6; }
.block-markdown { margin-top: 16px; }
.block-markdown h4, .block-worked h4, .block-images h4 { margin: 0 0 8px; font-size: 13px; font-weight: 600; color: var(--text-500); }
.block-worked { margin-top: 18px; display: flex; flex-direction: column; gap: 10px; }
.block-worked-card { padding: 12px 14px; border-radius: 8px; background: var(--bg-page); }
.block-worked-title { margin: 0 0 6px; font-size: 13.5px; color: var(--text-900); }
.block-worked-text { margin: 0; font-size: 13.5px; line-height: 1.75; color: var(--text-700); white-space: pre-wrap; }
.block-worked-meta { margin: 6px 0 0; font-size: 13px; line-height: 1.7; color: var(--text-500); }
.block-worked-answer { white-space: pre-line; }
.block-worked-solution { margin-top: 4px; color: var(--text-700); }
.block-worked-solution :deep(ul), .block-worked-solution :deep(ol) { margin: 4px 0; padding-left: 20px; }
.block-worked-solution :deep(li) { margin: 4px 0; }
.block-worked-solution :deep(h4) { margin: 8px 0 4px; font-size: 13px; font-weight: 700; color: var(--text-900); }
.block-worked-solution :deep(p) { margin: 4px 0; }
.block-images { margin-top: 18px; }
.block-image-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 14px; }
.block-figure { margin: 0; display: flex; flex-direction: column; gap: 6px; padding: 10px; border-radius: 8px; background: var(--bg-page); }
.block-figure-img { display: block; width: 100%; max-height: 180px; object-fit: contain; border-radius: 6px; }
.block-figure-cap { font-size: 12.5px; line-height: 1.5; color: var(--text-500); }
.worked-edit-item { display: flex; flex-direction: column; gap: 8px; padding: 12px; border-radius: 8px; border: 1px solid var(--border-200); background: var(--bg-page); }
.image-edit-item { display: flex; align-items: center; gap: 10px; }
.image-edit-thumb { width: 72px; height: 48px; object-fit: contain; border-radius: 6px; border: 1px solid var(--border-200); background: var(--bg-page); flex-shrink: 0; }
</style>
