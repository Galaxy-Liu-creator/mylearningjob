<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from 'lucide-vue-next'
import * as adminApi from '@/api/admin'
import * as questionApi from '@/api/question'
import type { CategoryVO } from '@/types/api'

const loading = ref(false)
const loadError = ref('')
const tree = ref<CategoryVO[]>([])

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    tree.value = await questionApi.getCategories()
  } catch (cause) {
    loadError.value = cause instanceof Error ? cause.message : '读取失败，请重试'
  } finally {
    loading.value = false
  }
}

onMounted(load)

/* ---------- 新增 / 编辑 ---------- */
const dialogOpen = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)

const form = reactive({
  name: '',
  parentId: null as number | null,
  parentName: '',
  sort: 0,
})

function openCreateRoot() {
  editingId.value = null
  form.name = ''
  form.parentId = null
  form.parentName = ''
  form.sort = 0
  dialogOpen.value = true
}

function openCreateChild(parent: CategoryVO) {
  editingId.value = null
  form.name = ''
  form.parentId = parent.id
  form.parentName = parent.name
  form.sort = 0
  dialogOpen.value = true
}

function openEdit(row: CategoryVO) {
  editingId.value = row.id
  form.name = row.name
  form.parentId = row.parentId
  form.parentName = ''
  form.sort = row.sort
  dialogOpen.value = true
}

async function save() {
  if (saving.value) return
  if (!form.name.trim()) {
    ElMessage.warning('请输入分类名称')
    return
  }
  saving.value = true
  try {
    if (editingId.value === null) {
      await adminApi.createCategory({
        name: form.name.trim(),
        parentId: form.parentId ?? undefined,
        sort: form.sort,
      })
      ElMessage.success('分类已创建')
    } else {
      await adminApi.updateCategory(editingId.value, {
        name: form.name.trim(),
        sort: form.sort,
      })
      ElMessage.success('分类已更新')
    }
    dialogOpen.value = false
    load()
  } catch {
    // 拦截器已 Toast
  } finally {
    saving.value = false
  }
}

async function remove(row: CategoryVO) {
  try {
    await ElMessageBox.confirm(
      `确定删除分类「${row.name}」？含题目或子分类的分类无法删除。`,
      '删除确认',
      { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await adminApi.deleteCategory(row.id)
    ElMessage.success('已删除')
    load()
  } catch {
    // 40900 等由拦截器 Toast
  }
}
</script>

<template>
  <div class="admin-categories" data-testid="admin-categories-page">
    <div v-if="loadError" class="learning-error" role="alert">{{ loadError }}<button type="button" class="learning-button is-outline" @click="load">重新加载</button></div>
    <div class="toolbar-card">

      <el-button type="primary" @click="openCreateRoot">
        <Plus :size="15" :stroke-width="2" style="margin-right: 5px" /> 新增科目
      </el-button>
    </div>

    <div class="table-card" role="region" aria-label="admin-categories 数据表" tabindex="0">
      <el-table
        v-loading="loading"
        :data="tree"
        row-key="id"
        default-expand-all
        :tree-props="{ children: 'children' }"
        style="width: 100%"
      >
        <el-table-column prop="name" label="分类名称" min-width="240" />
        <el-table-column prop="sort" label="排序" width="90" />
        <el-table-column prop="questionCount" label="题目数" width="110">
          <template #default="{ row }">
            <span class="font-mono">{{ row.questionCount }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" align="right">
          <template #default="{ row }">
            <el-button v-if="row.parentId === null" link type="primary" @click="openCreateChild(row)">
              新增章节
            </el-button>
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog
      class="operations-dialog"
      append-to-body
      v-model="dialogOpen"
      :title="editingId === null ? (form.parentId === null ? '新增科目' : `新增章节 — ${form.parentName}`) : '编辑分类'"
      width="420px"
      :before-close="(done: () => void) => { if (!saving) done() }"
      :close-on-press-escape="!saving"
      :show-close="!saving"
    >
      <el-form :disabled="saving" label-position="top">
        <el-form-item label="分类名称" required>
          <el-input v-model="form.name" placeholder="如：财务管理 / 第一章 估值基础" />
        </el-form-item>
        <el-form-item label="排序（数字越小越靠前）">
          <el-input-number v-model="form.sort" :min="0" :max="999" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="dialogOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.admin-categories {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.toolbar-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  padding: 18px 20px;
}

.toolbar-tip {
  font-size: 13px;
  color: var(--text-500);
}

.table-card {
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  padding: 16px;
}
</style>
