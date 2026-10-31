<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowUpRight, BookOpen, ChevronRight, Folder, FolderTree, ListChecks, Plus, Search } from 'lucide-vue-next'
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
const chapterCount = computed(() => {
  const ids = new Set<number>()
  const visit = (rows: CategoryVO[]) => rows.forEach(row => { ids.add(row.id); visit(row.children) })
  workspace.value?.courses.forEach(course => visit(course.chapters))
  return ids.size
})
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
    <div class="category-workbench">
      <section v-loading="loading" class="category-directory" aria-labelledby="category-directory-title" :aria-busy="loading || saving">
        <header class="directory-heading"><h1 id="category-directory-title">分类目录</h1><button type="button" class="directory-create" aria-label="新增分类" title="新增分类" @click="openCreateRoot"><Plus :size="18" aria-hidden="true" /></button></header>
        <div class="directory-body">
          <el-input v-model="categorySearch" clearable placeholder="搜索课程或章节" aria-label="搜索课程或章节" class="directory-search"><template #prefix><Search :size="14" aria-hidden="true" /></template></el-input>
          <div class="directory-caption"><span>课程与章节</span><span>{{ courseNodes.length }} 门课程</span></div>
          <CategoryDirectory :nodes="courseNodes" :current-key="selectedKey" :query="categorySearch" label="课程与章节目录" @select="pickDirectory" />
          <details v-if="unassignedNodes.length" class="unassigned-categories" open><summary>未归属课程的分类</summary><CategoryDirectory :nodes="unassignedNodes" :current-key="selectedKey" :query="categorySearch" label="未归属课程分类" @select="pickDirectory" /></details>
        </div>
        <footer class="directory-footer"><FolderTree :size="14" aria-hidden="true" /><span>{{ courseNodes.length }} 门课程 · {{ chapterCount }} 个章节</span></footer>
      </section>
      <div class="category-detail">
        <header class="category-context"><nav aria-label="分类位置"><span>课程</span><ChevronRight :size="13" aria-hidden="true" /><button v-if="activeCourse" type="button" @click="pickDirectory(`course:${activeCourse.id}`)">{{ activeCourse.name }}</button><span v-else>未归属课程</span><template v-if="selected"><ChevronRight :size="13" aria-hidden="true" /><span class="current-category">{{ selected.name }}</span></template></nav><RouterLink to="/subjects" class="course-manage"><ArrowUpRight :size="15" aria-hidden="true" />管理课程</RouterLink></header>
        <div class="category-main">
          <section class="category-editor" aria-labelledby="category-info-title">
            <template v-if="selectedCourse"><h2 id="category-info-title" class="course-title"><BookOpen :size="24" :stroke-width="1.6" aria-hidden="true" />{{ selectedCourse.name }}</h2><p v-if="selectedCourse.description" class="course-description">{{ selectedCourse.description }}</p><div class="course-summary"><span><ListChecks :size="15" aria-hidden="true" /><strong>{{ selectedCourse.questionCount }}</strong> 道已发布题目</span><span><Folder :size="15" aria-hidden="true" /><strong>{{ selectedCourse.chapters.length }}</strong> 个章节分类</span></div></template>
            <template v-else-if="selected"><h2 id="category-info-title" class="course-title"><Folder :size="24" :stroke-width="1.6" aria-hidden="true" />{{ selected.name }}</h2><form @submit.prevent="saveInline"><div class="category-fields"><label>分类名称<input v-model="inlineForm.name" class="ea-input" :disabled="saving || loading" required /></label><label>上级分类<input class="ea-input" :value="selectedParentName" readonly /></label><label>排序序号<input v-model.number="inlineForm.sort" class="ea-input" type="number" min="0" max="999" :disabled="saving || loading" required /></label></div><div class="category-editor-actions"><p>关联题目 <strong>{{ selected.questionCount }}</strong> 题</p><button type="submit" class="learning-button" :disabled="saving || loading">{{ saving ? '保存中…' : '保存修改' }}</button></div></form></template>
            <template v-else><h2 id="category-info-title">课程与章节</h2><p class="category-empty" role="status">{{ loading ? '正在加载目录…' : '暂无分类' }}</p></template>
          </section>
          <section v-if="selected || selectedCourse" class="category-children" aria-labelledby="category-children-title">
            <div class="category-children-head"><h2 id="category-children-title">{{ selectedCourse ? '章节分类' : '下级分类' }}<span class="chapter-badge">{{ children.length }}</span></h2><div class="category-child-actions"><el-button v-if="selected && selected.parentId === null" link type="primary" @click="openCreateChild(selected)">新增章节</el-button><el-button v-if="selected" link type="danger" @click="remove(selected)">删除当前分类</el-button></div></div>
            <div class="category-table-wrap"><table class="category-table"><thead><tr><th scope="col">分类名称</th><th scope="col">关联题目</th><th scope="col">操作</th></tr></thead><tbody><tr v-for="row in children" :key="row.id"><td><span class="chapter-name"><Folder :size="17" :stroke-width="1.6" aria-hidden="true" />{{ row.name }}</span></td><td>{{ row.questionCount }} <span>题</span></td><td><div class="chapter-actions"><el-button link type="primary" @click="openEdit(row)">编辑</el-button><el-button link type="danger" @click="remove(row)">删除</el-button></div></td></tr><tr v-if="!children.length"><td colspan="3" class="category-empty">暂无{{ selectedCourse ? '章节分类' : '下级分类' }}</td></tr></tbody></table></div>
          </section>
        </div>
        <footer class="category-detail-footer"><span>{{ children.length }} 个{{ selectedCourse ? '章节' : '下级分类' }}<template v-if="selected || selectedCourse"> · {{ selectedCourse?.questionCount ?? selected?.questionCount }} 道题目</template></span><span>按分类排序展示</span></footer>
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
.admin-categories { min-height:calc(100svh - 65px); background:var(--bg-surface); }
.admin-categories > .learning-error { margin:0; border-radius:0; }
.category-workbench { display:grid; grid-template-columns:260px minmax(0,1fr); min-height:calc(100svh - 65px); }
.category-directory { min-width:0; display:flex; flex-direction:column; border-right:1px solid var(--border-200); }
.directory-heading { min-height:78px; display:flex; align-items:center; justify-content:space-between; gap:16px; padding:18px 20px; border-bottom:1px solid var(--border-200); }
.directory-heading h1 { margin:0; color:var(--text-900); font-size:20px; line-height:1.5; font-weight:700; }
.directory-create { display:grid; place-items:center; width:30px; height:32px; border-radius:6px; color:var(--primary-700); }.directory-create:hover { background:var(--primary-50); }
.directory-body { flex:1; padding:20px 10px 28px; min-width:0; }.directory-search { padding-inline:4px; }.directory-search :deep(.el-input__wrapper) { min-height:36px; background:var(--bg-surface); box-shadow:0 0 0 1px var(--border-200) inset; border-radius:7px; font-size:12px; }.directory-search :deep(.el-input__wrapper.is-focus) { box-shadow:0 0 0 1px var(--primary-600) inset; }.directory-search :deep(.el-input__inner) { color:var(--text-900); }.directory-search :deep(.el-input__inner::placeholder) { color:var(--text-500); }
.directory-caption { display:flex; align-items:center; justify-content:space-between; gap:12px; color:var(--text-500); font-size:11px; padding:14px 10px 6px; line-height:1.5; }
.unassigned-categories { border-top:1px solid var(--border-200); margin-top:20px; padding-top:16px; font-size:13px; }.unassigned-categories summary { cursor:pointer; margin:0 8px 10px; color:var(--text-500); }
.directory-footer, .category-detail-footer { display:flex; align-items:center; gap:8px; min-height:60px; padding:16px 20px; border-top:1px solid var(--border-200); color:var(--text-500); font-size:12px; line-height:1.7; }.directory-footer { margin-top:auto; }.directory-footer svg { flex-shrink:0; }
.category-detail { display:flex; flex-direction:column; min-width:0; }.category-context { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; gap:12px; min-height:78px; padding:20px 36px; border-bottom:1px solid var(--border-200); font-size:12px; }.category-context nav { display:flex; align-items:center; flex-wrap:wrap; gap:10px; min-width:0; color:var(--text-500); }.category-context nav button { color:var(--text-700); font-size:inherit; overflow-wrap:anywhere; text-align:left; }.category-context nav button:hover { color:var(--primary-700); }.current-category { color:var(--text-900); overflow-wrap:anywhere; }
.course-manage { display:inline-flex; align-items:center; gap:7px; font-size:12px; color:var(--primary-700); text-decoration:none; white-space:nowrap; }
.category-main { flex:1; padding:32px 36px; min-width:0; }.category-editor { padding-bottom:24px; border-bottom:1px solid var(--border-200); }.course-title { display:flex; align-items:flex-start; gap:16px; margin:0; color:var(--text-900); font-size:24px; line-height:1.5; font-weight:700; overflow-wrap:anywhere; }.course-title svg { color:var(--primary-700); flex-shrink:0; margin-top:6px; }
.course-description { max-width:58ch; margin-top:18px; color:var(--text-500); font-size:14px; line-height:1.8; white-space:pre-line; overflow-wrap:anywhere; }
.course-summary { display:flex; align-items:center; flex-wrap:wrap; gap:16px 20px; margin-top:16px; color:var(--text-500); font-size:13px; }.course-summary > span { display:inline-flex; align-items:center; gap:7px; }.course-summary > span + span { border-left:1px solid var(--border-200); padding-left:20px; }.course-summary strong { color:var(--text-900); font-weight:600; }
.category-children { padding-top:20px; }.category-children-head { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; gap:12px; margin-bottom:18px; }.category-children-head h2 { display:flex; align-items:center; gap:10px; margin:0; color:var(--text-900); font-size:15px; }.chapter-badge { display:inline-flex; align-items:center; justify-content:center; min-width:22px; min-height:20px; padding:0 5px; border:1px solid var(--border-200); border-radius:5px; background:var(--bg-page); color:var(--text-500); font-size:11px; font-weight:400; }.category-child-actions { display:flex; flex-wrap:wrap; gap:12px; }
.category-table-wrap { overflow-x:auto; }.category-table { width:100%; text-align:left; border-collapse:collapse; font-size:13px; }.category-table th { padding:12px 10px; border-bottom:1px solid var(--border-200); color:var(--text-500); font-size:12px; font-weight:400; }.category-table th:nth-child(2) { width:120px; }.category-table th:last-child { width:120px; text-align:right; }.category-table td { padding:20px 10px; border-bottom:1px solid var(--border-200); color:var(--text-700); }.category-table tbody tr:last-child td { border-bottom:0; }.category-table td:nth-child(2) { font-variant-numeric:tabular-nums; white-space:nowrap; }.category-table td:nth-child(2) > span { color:var(--text-500); }.chapter-name { display:flex; align-items:center; gap:10px; color:var(--text-900); overflow-wrap:anywhere; }.chapter-name svg { color:var(--workspace-gold); flex-shrink:0; }.chapter-actions { display:flex; align-items:center; justify-content:flex-end; gap:12px; }.chapter-actions :deep(.el-button + .el-button) { margin-left:0; }
.category-fields { display:grid; grid-template-columns:minmax(0,1.3fr) minmax(0,1fr) 100px; gap:16px; margin-top:24px; }.category-fields label { display:flex; flex-direction:column; gap:9px; min-width:0; font-size:13px; }.category-fields input { min-width:0; font-size:14px; }.category-editor-actions { display:flex; justify-content:space-between; align-items:center; flex-wrap:wrap; gap:12px; margin-top:24px; font-size:13px; }.category-editor-actions strong { color:var(--text-900); }.category-empty { color:var(--text-500); font-size:13px; padding-block:24px; }.category-table td.category-empty { text-align:center; color:var(--text-500); }
.category-detail-footer { justify-content:space-between; flex-wrap:wrap; padding-inline:36px; margin-top:auto; }
@media (max-width:1180px) { .category-workbench { grid-template-columns:236px minmax(0,1fr); }.category-context, .category-main, .category-detail-footer { padding-inline:24px; }.category-fields { grid-template-columns:minmax(0,1fr); } }
@media (max-width:900px) { .category-workbench { grid-template-columns:minmax(0,1fr); }.category-directory { border-right:0; border-bottom:1px solid var(--border-200); }.directory-body { padding-bottom:20px; }.category-directory :deep(.category-folder-tree) { max-height:260px; overflow:auto; }.directory-footer { min-height:44px; }.category-main { min-height:360px; }.category-detail-footer { gap:12px; } }
</style>
