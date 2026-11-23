<template>
  <div class="admin-reviews-view" data-testid="admin-import-reviews-page">
    <div v-if="loadError" class="learning-error" role="alert">
      {{ loadError }}
      <button type="button" class="learning-button is-outline" @click="load">重新加载</button>
    </div>

    <form class="review-toolbar" @submit.prevent="search">
      <el-input
        v-model="query.keyword"
        clearable
        maxlength="200"
        placeholder="搜索文件名"
        aria-label="搜索文件名"
        class="review-search"
        @clear="search"
      />
      <el-select v-model="query.status" clearable placeholder="全部状态" aria-label="筛选任务状态" class="review-filter" @change="search">
        <el-option label="待审核" value="REVIEWING" />
        <el-option label="已驳回" value="REJECTED" />
        <el-option label="已发布" value="PUBLISHED" />
        <el-option label="失败" value="FAILED" />
      </el-select>
      <el-select v-model="query.importType" clearable placeholder="全部类型" aria-label="筛选导入类型" class="review-filter" @change="search">
        <el-option label="题库资料" value="QUESTION_BANK" />
        <el-option label="学习资源" value="LEARNING_RESOURCE" />
      </el-select>
      <el-button type="primary" native-type="submit" :loading="loading">查询</el-button>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </form>

    <el-table v-loading="loading" :data="rows" row-key="taskId" class="review-table">
      <el-table-column label="文件" min-width="220">
        <template #default="{ row }">
          <div class="file-cell">
            <RouterLink :to="`/import/${row.taskId}/preview`" class="file-link">{{ row.fileName }}</RouterLink>
            <small class="file-meta">{{ row.importType === 'QUESTION_BANK' ? '题库资料' : '学习资源' }} · #{{ row.taskId }}</small>
            <p v-if="row.status === 'REJECTED' && row.reviewReason" class="reject-reason">驳回原因：{{ row.reviewReason }}</p>
          </div>
        </template>
      </el-table-column>

      <el-table-column label="归属学科与分类" min-width="190">
        <template #default="{ row }">
          <div class="target-cell">
            <span>{{ row.subjectName || '未指定学科' }}</span>
            <span v-if="row.subjectReviewStatus === 'PENDING'" class="status-pill is-pending">新学科申请</span>
            <small v-if="row.requestedCategoryName" class="file-meta">新分类：{{ row.requestedCategoryName }}</small>
          </div>
        </template>
      </el-table-column>

      <el-table-column label="状态" width="110" align="center">
        <template #default="{ row }">
          <span class="status-pill" :class="statusClass(row.status)">{{ statusText(row.status) }}</span>
        </template>
      </el-table-column>

      <el-table-column label="提交时间" width="168">
        <template #default="{ row }">
          <span class="time-cell">{{ row.createdAt }}</span>
        </template>
      </el-table-column>

      <el-table-column label="操作" width="210" align="right">
        <template #default="{ row }">
          <div class="row-actions">
            <RouterLink :to="`/import/${row.taskId}/preview`" class="action-link">预览</RouterLink>
            <el-button v-if="row.status === 'REVIEWING'" size="small" text type="primary" @click="openApprove(row)">通过并发布</el-button>
            <el-button v-if="row.status === 'REVIEWING'" size="small" text type="danger" @click="openReject(row)">驳回</el-button>
          </div>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="total > query.size" class="review-pagination">
      <LearningPagination :page="query.page" :total="total" :size="query.size" @update:page="changePage" />
    </div>

    <el-dialog
      v-model="approveVisible"
      title="通过审核并发布"
      width="min(500px, calc(100vw - 48px))"
      class="operations-dialog"
      append-to-body
      :close-on-click-modal="false"
      :close-on-press-escape="!submitting"
      :show-close="!submitting"
    >
      <el-form v-if="activeRow" label-position="top" :disabled="submitting">
        <p class="dialog-summary">{{ activeRow.fileName }}</p>
        <el-form-item label="学科归属">
          <el-radio-group v-model="approveMode">
            <el-radio value="default">
              {{ activeRow.subjectReviewStatus === 'PENDING' ? `创建或复用新学科「${activeRow.subjectName}」` : `保持当前学科「${activeRow.subjectName}」` }}
            </el-radio>
            <el-radio value="existing">归入其他已有启用学科</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="approveMode === 'existing'" label="目标学科">
          <el-select v-model="approveSubjectId" filterable placeholder="选择已有学科" style="width: 100%">
            <el-option v-for="subject in enabledSubjects" :key="subject.id" :label="subject.name" :value="subject.id" />
          </el-select>
        </el-form-item>
        <p v-if="activeRow.requestedCategoryName" class="dialog-note">
          发布时将在目标学科下自动创建分类「{{ activeRow.requestedCategoryName }}」。
        </p>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="approveVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="confirmApprove">确认通过并发布</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="rejectVisible"
      title="驳回导入任务"
      width="min(500px, calc(100vw - 48px))"
      class="operations-dialog"
      append-to-body
      :close-on-click-modal="false"
      :close-on-press-escape="!submitting"
      :show-close="!submitting"
    >
      <el-form v-if="activeRow" label-position="top" :disabled="submitting">
        <p class="dialog-summary">{{ activeRow.fileName }}</p>
        <el-form-item label="驳回原因（1–500 字符）" required>
          <el-input
            v-model="rejectReason"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-word-limit
            placeholder="请填写清晰的驳回原因，原上传者修改归属或内容后可重新提交"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="rejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="confirmReject">确认驳回</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  approveImportReview,
  getAdminImportReviews,
  rejectImportReview,
  type ImportReviewVO,
  type ImportTaskStatus,
} from '@/api/import'
import { getSubjects, type SubjectVO } from '@/api/subject'
import type { ImportType } from '@/types/api'
import { ApiError } from '@/utils/request'
import LearningPagination from '@/components/LearningPagination.vue'

const loading = ref(false)
const loadError = ref('')
const rows = ref<ImportReviewVO[]>([])
const total = ref(0)
const subjects = ref<SubjectVO[]>([])
const enabledSubjects = computed(() => subjects.value.filter(subject => subject.status === 1))

const query = reactive<{
  page: number
  size: number
  status: ImportTaskStatus | ''
  importType: ImportType | ''
  keyword: string
}>({
  page: 1,
  size: 10,
  status: 'REVIEWING',
  importType: '',
  keyword: '',
})

const activeRow = ref<ImportReviewVO | null>(null)
const approveVisible = ref(false)
const approveMode = ref<'default' | 'existing'>('default')
const approveSubjectId = ref<number | undefined>(undefined)
const rejectVisible = ref(false)
const rejectReason = ref('')
const submitting = ref(false)

function statusText(status: string) {
  return ({
    UPLOADED: '已上传',
    PARSING: '解析中',
    AI_EXTRACTING: 'AI 整理中',
    REVIEWING: '待审核',
    REJECTED: '已驳回',
    PUBLISHED: '已发布',
    ARCHIVED: '已归档',
    FAILED: '失败',
  } as Record<string, string>)[status] ?? status
}

function statusClass(status: string) {
  if (status === 'REVIEWING') return 'is-pending'
  if (status === 'PUBLISHED') return 'is-published'
  if (status === 'REJECTED' || status === 'FAILED') return 'is-rejected'
  return ''
}

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const result = await getAdminImportReviews({
      page: query.page,
      size: query.size,
      status: query.status || undefined,
      importType: query.importType || undefined,
      keyword: query.keyword,
    })
    rows.value = result.records
    total.value = result.total
  } catch (cause) {
    loadError.value = cause instanceof Error ? cause.message : '加载审核列表失败，请重试'
  } finally {
    loading.value = false
  }
}

async function loadSubjects() {
  try {
    subjects.value = await getSubjects()
  } catch {
    ElMessage.error('加载学科列表失败')
  }
}

function search() {
  query.page = 1
  void load()
}

function changePage(page: number) {
  query.page = page
  void load()
}

async function openApprove(row: ImportReviewVO) {
  activeRow.value = row
  approveMode.value = 'default'
  approveSubjectId.value = undefined
  approveVisible.value = true
  if (!subjects.value.length) await loadSubjects()
}

async function confirmApprove() {
  if (!activeRow.value || submitting.value) return
  if (approveMode.value === 'existing' && !approveSubjectId.value) {
    ElMessage.warning('请选择目标学科')
    return
  }
  submitting.value = true
  try {
    await approveImportReview(activeRow.value.taskId, {
      version: activeRow.value.version,
      ...(approveMode.value === 'existing' && approveSubjectId.value ? { subjectId: approveSubjectId.value } : {}),
    })
    approveVisible.value = false
    ElMessage.success('已审核通过并发布')
    await Promise.all([load(), loadSubjects()])
  } catch (cause) {
    if (cause instanceof ApiError && cause.code === 40900) {
      ElMessage.warning(cause.message || '任务状态已变化，已刷新列表')
      approveVisible.value = false
      await load()
    }
  } finally {
    submitting.value = false
  }
}

function openReject(row: ImportReviewVO) {
  activeRow.value = row
  rejectReason.value = ''
  rejectVisible.value = true
}

async function confirmReject() {
  if (!activeRow.value || submitting.value) return
  const reason = rejectReason.value.trim()
  if (!reason || reason.length > 500) {
    ElMessage.warning('请填写 1–500 个字符的驳回原因')
    return
  }
  submitting.value = true
  try {
    await rejectImportReview(activeRow.value.taskId, {
      version: activeRow.value.version,
      reason,
    })
    rejectVisible.value = false
    ElMessage.success('已驳回该任务')
    await load()
  } catch (cause) {
    if (cause instanceof ApiError && cause.code === 40900) {
      ElMessage.warning(cause.message || '任务状态已变化，已刷新列表')
      rejectVisible.value = false
      await load()
    }
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<style scoped>
.review-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}
.review-search {
  width: 240px;
  max-width: 100%;
}
.review-filter {
  width: 148px;
}
.file-cell,
.target-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.file-link {
  color: var(--text-900);
  font-weight: 500;
  text-decoration: none;
  overflow-wrap: anywhere;
}
.file-link:hover {
  color: var(--primary-700);
  text-decoration: underline;
  text-underline-offset: 4px;
}
.file-meta {
  font-size: 12px;
  color: var(--text-500);
}
.reject-reason {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--danger-600);
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.status-pill {
  display: inline-flex;
  align-items: center;
  width: fit-content;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  color: var(--text-700);
  background: var(--bg-page);
}
.status-pill.is-pending {
  color: var(--warning-600);
  background: color-mix(in srgb, var(--warning-600) 12%, transparent);
}
.status-pill.is-published {
  color: var(--success-600);
  background: color-mix(in srgb, var(--success-600) 12%, transparent);
}
.status-pill.is-rejected {
  color: var(--danger-600);
  background: color-mix(in srgb, var(--danger-600) 12%, transparent);
}
.time-cell {
  font-size: 13px;
  color: var(--text-500);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.row-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}
.action-link {
  font-size: 13px;
  color: var(--primary-700);
  text-decoration: none;
  padding: 4px 6px;
}
.action-link:hover {
  text-decoration: underline;
  text-underline-offset: 4px;
}
.review-pagination {
  margin-top: 20px;
}
.dialog-summary {
  margin: 0 0 14px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-900);
  overflow-wrap: anywhere;
}
.dialog-note {
  margin: 0;
  font-size: 12px;
  color: var(--text-500);
  line-height: 1.6;
}
</style>
