<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from 'lucide-vue-next'
import CategoryDirectory from '@/components/CategoryDirectory.vue'
import { getAdminWorkspace, type AdminWorkspaceSnapshot, type CourseCategories } from '@/api/adminWorkspace'
import * as adminApi from '@/api/admin'
import type { CategoryVO } from '@/types/api'

const loading = ref(false)
const loadError = ref('')
const workspace = ref<AdminWorkspaceSnapshot | null>(null)
const categorySearch = ref('')
const selectedKey = ref<string | null>(null)
const selected = ref<CategoryVO | null>(null)
const selectedCourse = ref<CourseCategories | null>(null)
const activeCourseId = ref<number | null>(null)
const inlineForm = reactive({ name: '', sort: 0 })
interface DirectoryNode { key: string; name: string; questionCount: number; children: DirectoryNode[]; category?: CategoryVO; course?: CourseCategories; courseId: number | null }
function categoryNode(row: CategoryVO, courseId: number | null): DirectoryNode {
  return { key: `category:${courseId ?? 'unassigned'}:${row.id}`, name: row.name, questionCount: row.questionCount, category: row, courseId, children: row.children.map(child => categoryNode(child, courseId)) }
}
const courseNodes = computed<DirectoryNode[]>(() => (workspace.value?.courses ?? []).map(course => ({ key: `course:${course.id}`, name: course.name, questionCount: course.questionCount, course, courseId: course.id, children: course.chapters.map(chapter => categoryNode(chapter, course.id)) })))
const unassignedNodes = computed(() => (workspace.value?.unassignedCategories ?? []).map(category => categoryNode(category, null)))
const activeCourse = computed(() => workspace.value?.courses.find(course => course.id === activeCourseId.value))
const selectedParentName = computed(() => {
  if (!selected.value) return ''
  if (activeCourse.value?.chapters.some(chapter => chapter.id === selected.value!.id)) return activeCourse.value.name
  return selected.value.parentId === null ? '未归属课程' : findCategory(selected.value.parentId)?.name ?? '—'
})
const children = computed(() => selectedCourse.value?.chapters ?? selected.value?.children ?? [])
function findDirectory(key: string, rows = [...courseNodes.value, ...unassignedNodes.value]): DirectoryNode | undefined {
  for (const row of rows) { if (row.key === key) return row; const child = findDirectory(key, row.children); if (child) return child }
}
function findCategory(id: number): CategoryVO | undefined {
  const find = (rows: DirectoryNode[]): CategoryVO | undefined => {
    for (const row of rows) { if (row.category?.id === id) return row.category; const child = find(row.children); if (child) return child }
  }
  return find([...courseNodes.value, ...unassignedNodes.value])
}
function selectDirectory(node: DirectoryNode) {
  selectedKey.value = node.key
  selected.value = node.category ?? null
  selectedCourse.value = node.course ?? null
  activeCourseId.value = node.courseId
  if (node.category) { inlineForm.name = node.category.name; inlineForm.sort = node.category.sort }
}
async function pickDirectory(key: string) {
  if (saving.value || loading.value || key === selectedKey.value) return
  if (selected.value && (inlineForm.name !== selected.value.name || inlineForm.sort !== selected.value.sort)) {
    try { await ElMessageBox.confirm('切换分类将放弃未保存的修改。', '切换分类', { confirmButtonText: '切换', cancelButtonText: '继续编辑' }) } catch { return }
  }
  const node = findDirectory(key)
  if (node) selectDirectory(node)
}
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
async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const previous = selectedKey.value
    workspace.value = await getAdminWorkspace()
    const current = previous ? findDirectory(previous) : undefined
    const first = current ?? courseNodes.value.find(node => node.questionCount > 0) ?? courseNodes.value[0] ?? unassignedNodes.value[0]
    if (first) selectDirectory(first)
    else { selectedKey.value = null; selected.value = null; selectedCourse.value = null }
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
    <div class="toolbar-card"><el-input v-model="categorySearch" clearable placeholder="搜索分类名称" aria-label="搜索分类名称" style="max-width:420px" /><el-button type="primary" @click="openCreateRoot"><Plus :size="15" aria-hidden="true" />新增分类</el-button></div>
    <div class="category-workbench">
      <section v-loading="loading" class="category-directory learning-panel" aria-labelledby="category-directory-title" :aria-busy="loading || saving">
        <h2 id="category-directory-title">分类目录</h2>
        <CategoryDirectory :nodes="courseNodes" :current-key="selectedKey" :query="categorySearch" label="课程与章节目录" @select="pickDirectory" />
        <details v-if="unassignedNodes.length" class="unassigned-categories" open><summary>未归属课程的分类</summary><CategoryDirectory :nodes="unassignedNodes" :current-key="selectedKey" :query="categorySearch" label="未归属课程分类" @select="pickDirectory" /></details>
      </section>
      <div class="category-detail">
        <section class="category-editor learning-panel" aria-labelledby="category-info-title"><h2 id="category-info-title">{{ selectedCourse ? '课程信息' : '章节信息' }}</h2><div v-if="selectedCourse" class="course-information"><h3>{{ selectedCourse.name }}</h3><p v-if="selectedCourse.description">{{ selectedCourse.description }}</p><dl><div><dt>已发布题目</dt><dd>{{ selectedCourse.questionCount }} 题</dd></div><div><dt>章节分类</dt><dd>{{ selectedCourse.chapters.length }} 个</dd></div></dl><RouterLink to="/subjects" class="learning-text-link">管理课程</RouterLink></div><form v-if="selected" @submit.prevent="saveInline"><div class="category-fields"><label>分类名称<input v-model="inlineForm.name" class="ea-input" :disabled="saving || loading" required /></label><label>上级分类<input class="ea-input" :value="selectedParentName" readonly /></label><label>排序序号<input v-model.number="inlineForm.sort" class="ea-input" type="number" min="0" max="999" :disabled="saving || loading" required /></label></div><div class="category-editor-actions"><p>关联题目 <strong>{{ selected.questionCount }}</strong></p><button type="submit" class="learning-button" :disabled="saving || loading">{{ saving ? '保存中…' : '保存修改' }}</button></div></form><p v-if="!selected && !selectedCourse" role="status">暂无分类</p></section>
        <section v-if="selected || selectedCourse" class="category-children learning-panel" aria-labelledby="category-children-title"><div class="category-children-head"><h2 id="category-children-title">{{ selectedCourse ? '章节分类' : '下级分类' }}</h2><el-button v-if="selected && selected.parentId === null" link type="primary" @click="openCreateChild(selected)">新增章节</el-button><el-button v-if="selected" link type="danger" @click="remove(selected)">删除当前分类</el-button></div><el-table :data="children"><el-table-column prop="name" label="分类名称" min-width="140" /><el-table-column prop="questionCount" label="关联题目" width="110" /><el-table-column label="操作" width="150"><template #default="{ row }"><el-button link type="primary" @click="openEdit(row)">编辑</el-button><el-button link type="danger" @click="remove(row)">删除</el-button></template></el-table-column></el-table></section>
      </div>
    </div>

    <el-dialog
      class="operations-dialog"
      append-to-body
      v-model="dialogOpen"
      :title="editingId === null ? (form.parentId === null ? '新增分类' : `新增章节 — ${form.parentName}`) : '编辑分类'"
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
.category-directory { min-width: 0; min-height: 320px; align-self: stretch; padding: 20px 12px; }
.category-directory h2 { padding: 0 8px 16px; }
.category-workbench h2 { font-size: 16px; margin: 0; }
.category-detail { min-width: 0; display: grid; gap: 20px; }
.category-editor, .category-children { padding: 22px; min-width: 0; }
.category-fields { display: grid; grid-template-columns: minmax(0, 1.3fr) minmax(0, 1fr) 100px; gap: 16px; margin-top: 22px; }
.category-fields label { display: flex; flex-direction: column; gap: 9px; min-width: 0; font-size: 13px; }
.category-fields input { min-width: 0; font-size: 14px; }
.category-editor-actions { display: flex; justify-content: space-between; align-items: center; gap: 12px; margin-top: 24px; font-size: 13px; }
.category-editor-actions strong { display: block; font-size: 23px; margin-top: 4px; color: var(--text-900); }
.category-children-head { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; margin-bottom: 18px; }
.category-children-head h2 { flex: 1; }
@media (max-width: 1180px) { .category-workbench { grid-template-columns: 220px minmax(0,1fr); gap: 16px; } .category-fields { grid-template-columns: minmax(0,1fr); } }
.unassigned-categories { border-top: 1px solid var(--border-200); margin-top: 20px; padding-top: 16px; font-size: 13px; }
.unassigned-categories summary { cursor: pointer; margin-bottom: 10px; color: var(--text-500); }
.course-information { margin-top: 22px; }
.course-information h3 { color: var(--text-900); font-size: 19px; }
.course-information p { margin-top: 12px; color: var(--text-500); font-size: 13px; line-height: 1.8; }
.course-information dl { display: flex; gap: 32px; margin: 24px 0; }
.course-information dt { color: var(--text-500); font-size: 12px; }
.course-information dd { margin-top: 8px; font-size: 22px; font-weight: 600; }
@media (max-width: 880px) { .category-workbench { grid-template-columns: minmax(0,1fr); } .category-directory { min-height: 0; } }
</style>
