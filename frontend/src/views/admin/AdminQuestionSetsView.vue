<template>
  <div class="admin-sets-view" data-testid="admin-sets-page">
    <div v-if="loadError" class="learning-error" role="alert">{{ loadError }}<button type="button" class="learning-button is-outline" @click="load">重新加载</button></div>
    <div class="view-toolbar">

      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-table v-loading="loading" :data="sets" row-key="taskId">
      <el-table-column prop="taskId" label="ID" width="72" />
      <el-table-column label="学科" width="160">
        <template #default="{ row }">{{ row.subjectName || '—' }}</template>
      </el-table-column>
      <el-table-column prop="name" label="套题名称" min-width="260" />
      <el-table-column prop="questionCount" label="题目数" width="100" align="center" />
      <el-table-column label="操作" width="170" align="center">
        <template #default="{ row }">
          <el-button size="small" text type="primary" @click="rename(row)">重命名</el-button>
          <el-button size="small" text type="danger" @click="openDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog class="operations-dialog" append-to-body v-model="deleteVisible" title="删除套题" width="440px" :before-close="(done: () => void) => { if (!deletingBusy) done() }" :close-on-press-escape="!deletingBusy" :show-close="!deletingBusy">
      <p class="delete-tip">确定删除套题「{{ deleting?.name }}」？</p>
      <el-checkbox v-model="alsoDeleteQuestions" :disabled="deletingBusy">
        同时删除套题内的 {{ deleting?.questionCount ?? 0 }} 道题目
      </el-checkbox>
      <p class="delete-sub">
        {{ alsoDeleteQuestions ? '题目将被下架（软删除）' : '题目保留在分类题库中，仅解除与套题的关联' }}
      </p>
      <template #footer>
        <el-button :disabled="deletingBusy" @click="deleteVisible = false">取消</el-button>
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
const loadError = ref('')
const deleteVisible = ref(false)
const deleting = ref<AdminQuestionSetVO | null>(null)
const alsoDeleteQuestions = ref(false)
const deletingBusy = ref(false)

onMounted(load)

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    sets.value = await getAdminQuestionSets()
  } catch (cause) {
    loadError.value = cause instanceof Error ? cause.message : '读取失败，请重试'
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
  if (!deleting.value || deletingBusy.value) return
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
