<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from 'lucide-vue-next'
import * as adminApi from '@/api/admin'
import * as questionApi from '@/api/question'
import type { CategoryVO } from '@/types/api'

const loading = ref(false)
const loadError = ref('')
const tree = ref<CategoryVO[]>([])
const categorySearch = ref('')
const selected = ref<CategoryVO | null>(null)
const inlineForm = reactive({ name: '', sort: 0 })
const filteredTree = computed(() => {
  const query = categorySearch.value.trim().toLocaleLowerCase()
  function filter(rows: CategoryVO[]): CategoryVO[] {
    return rows.flatMap(row => {
      if (!query || row.name.toLocaleLowerCase().includes(query)) return [row]
      const children = filter(row.children ?? [])
      return children.length ? [{ ...row, children }] : []
    })
  }
  return filter(tree.value)
})
async function saveInline() {
  if (!selected.value || saving.value || loading.value) return
  if (!inlineForm.name.trim()) { ElMessage.warning('请输入分类名称'); return }
  saving.value = true
  try {
    await adminApi.updateCategory(selected.value.id, { name: inlineForm.name.trim(), sort: inlineForm.sort })
    ElMessage.success('分类已更新')
    await load()
  } catch { /* 请求拦截器呈现保存失败，编辑内容继续保留。 */ }
  finally { saving.value = false }
}
function findCategory(id: number, rows = tree.value): CategoryVO | undefined {
  for (const row of rows) { if (row.id === id) return row; const child = findCategory(id, row.children ?? []); if (child) return child }
}
function selectCategory(row: CategoryVO) {
  selected.value = row
  inlineForm.name = row.name; inlineForm.sort = row.sort
}
async function pickCategory(row: CategoryVO) {
  if (saving.value || row.id === selected.value?.id) return
  if (selected.value && (inlineForm.name !== selected.value.name || inlineForm.sort !== selected.value.sort)) {
    try { await ElMessageBox.confirm('切换分类将放弃未保存的修改。', '切换分类', { confirmButtonText: '切换', cancelButtonText: '继续编辑' }) } catch { return }
  }
  selectCategory(row)
}

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    tree.value = await questionApi.getCategories()
    const current = selected.value ? findCategory(selected.value.id) : undefined
    if (current || tree.value[0]) selectCategory(current ?? tree.value[0]!)
    else selected.value = null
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
    <div class="toolbar-card"><el-input v-model="categorySearch" clearable placeholder="搜索分类名称" aria-label="搜索分类名称" style="max-width:420px" /><el-button type="primary" @click="openCreateRoot"><Plus :size="15" aria-hidden="true" />新增科目</el-button></div>
    <div class="category-workbench">
      <section class="category-directory learning-panel" aria-labelledby="category-directory-title"><h2 id="category-directory-title">分类目录</h2><el-table v-loading="loading" :data="filteredTree" row-key="id" default-expand-all :tree-props="{ children: 'children' }" :show-header="false" highlight-current-row @row-click="pickCategory"><el-table-column label="分类" min-width="220"><template #default="{ row }"><button type="button" class="category-select" :aria-pressed="selected?.id === row.id" :disabled="saving" @click.stop="pickCategory(row)">{{ row.name }}<small>{{ row.questionCount }} 题</small></button></template></el-table-column></el-table></section>
      <div class="category-detail">
        <section class="category-editor learning-panel" aria-labelledby="category-info-title"><h2 id="category-info-title">分类信息</h2><form v-if="selected" @submit.prevent="saveInline"><div class="category-fields"><label>分类名称<input v-model="inlineForm.name" class="ea-input" :disabled="saving || loading" required /></label><label>上级分类<input class="ea-input" :value="selected.parentId === null ? '无' : findCategory(selected.parentId)?.name ?? '—'" readonly /></label><label>排序序号<input v-model.number="inlineForm.sort" class="ea-input" type="number" min="0" max="999" :disabled="saving || loading" required /></label></div><div class="category-editor-actions"><p>关联题目 <strong>{{ selected.questionCount }}</strong></p><button type="submit" class="learning-button" :disabled="saving || loading">{{ saving ? '保存中…' : '保存修改' }}</button></div></form><p v-else role="status">暂无分类</p></section>
        <section v-if="selected" class="category-children learning-panel" aria-labelledby="category-children-title"><div class="category-children-head"><h2 id="category-children-title">下级分类</h2><el-button v-if="selected.parentId === null" link type="primary" @click="openCreateChild(selected)">新增章节</el-button><el-button link type="danger" @click="remove(selected)">删除当前分类</el-button></div><el-table :data="selected.children ?? []"><el-table-column prop="name" label="分类名称" min-width="140" /><el-table-column prop="questionCount" label="关联题目" width="110" /><el-table-column label="操作" width="150"><template #default="{ row }"><el-button link type="primary" @click="openEdit(row)">编辑</el-button><el-button link type="danger" @click="remove(row)">删除</el-button></template></el-table-column></el-table></section>
      </div>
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
.category-workbench { display: grid; grid-template-columns: minmax(220px, 28%) minmax(0, 1fr); gap: 20px; align-items: start; }
.category-directory { min-width: 0; padding: 20px 12px; }
.category-directory h2 { padding: 0 8px 16px; }
.category-workbench h2 { font-size: 16px; margin: 0; }
.category-detail { min-width: 0; display: grid; gap: 20px; }
.category-editor, .category-children { padding: 22px; min-width: 0; }
.category-fields { display: grid; grid-template-columns: minmax(0, 1.3fr) minmax(0, 1fr) 100px; gap: 16px; margin-top: 22px; }
.category-fields label { display: flex; flex-direction: column; gap: 9px; min-width: 0; font-size: 13px; }
.category-fields input { min-width: 0; font-size: 14px; }
.category-editor-actions { display: flex; justify-content: space-between; align-items: center; gap: 12px; margin-top: 24px; font-size: 13px; }
.category-editor-actions strong { display: block; font-size: 23px; margin-top: 4px; color: var(--text-900); }
.category-select { text-align: left; width: 100%; font-size: 13px; }
.category-select small { margin-left: 10px; color: var(--text-500); font-size: 12px; }
.category-select[aria-pressed='true'] { color: var(--primary-700); font-weight: 600; }
.category-children-head { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; margin-bottom: 18px; }
.category-children-head h2 { flex: 1; }
@media (max-width: 1180px) { .category-workbench { grid-template-columns: 220px minmax(0,1fr); gap: 16px; } .category-fields { grid-template-columns: minmax(0,1fr); } }
@media (max-width: 880px) { .category-workbench { grid-template-columns: minmax(0,1fr); } }
.category-directory :deep(.cell) { display: flex; align-items: center; gap: 6px; }
.category-directory :deep(.el-table__indent) { flex-shrink: 0; }
.category-select { width: auto; flex: 1; }
</style>
