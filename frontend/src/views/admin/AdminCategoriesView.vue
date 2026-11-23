<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowUpRight,
  BookOpen,
  ChevronRight,
  FileText,
  Folder,
  FolderTree,
  Layers,
  ListChecks,
  Plus,
  Search,
  Upload,
} from 'lucide-vue-next'
import CategoryDirectory from '@/components/CategoryDirectory.vue'
import {
  getAdminWorkspace,
  type AdminWorkspaceSnapshot,
  type CourseCategories,
  type CourseQuestionSetItem,
  type CourseResourceItem,
} from '@/api/adminWorkspace'
import * as adminApi from '@/api/admin'
import { deleteResource, updateResource } from '@/api/resource'
import type { CategoryVO } from '@/types/api'

type SubCategoryTab = 'resources' | 'sets'

const loading = ref(false)
const loadError = ref('')
const workspace = ref<AdminWorkspaceSnapshot | null>(null)
const categorySearch = ref('')
const selectedKey = ref<string | null>(null)
const selected = ref<CategoryVO | null>(null)
const selectedCourse = ref<CourseCategories | null>(null)
const activeCourseId = ref<number | null>(null)
const activeSubTab = ref<SubCategoryTab>('resources')
const directSubTab = ref<SubCategoryTab>('resources')
const inlineForm = reactive({ name: '', sort: 0 })

interface DirectoryNode {
  key: string
  name: string
  questionCount: number
  searchText?: string
  children: DirectoryNode[]
  category?: CategoryVO
  course?: CourseCategories
  courseId: number | null
}

function collectCategoryIds(row: CategoryVO): Set<number> {
  const ids = new Set<number>([row.id])
  const visit = (nodes: CategoryVO[]) => {
    for (const n of nodes) {
      ids.add(n.id)
      visit(n.children)
    }
  }
  visit(row.children)
  return ids
}

function resourcesInCategory(course: CourseCategories | undefined, category: CategoryVO): CourseResourceItem[] {
  if (!course?.resources?.length) return []
  const ids = collectCategoryIds(category)
  return course.resources.filter((item) => item.categoryId !== null && ids.has(item.categoryId))
}

function setsInCategory(course: CourseCategories | undefined, category: CategoryVO): CourseQuestionSetItem[] {
  if (!course?.questionSets?.length) return []
  const ids = collectCategoryIds(category)
  return course.questionSets.filter((item) => item.categoryId !== null && ids.has(item.categoryId))
}

function formatShortDate(value?: string | null): string {
  if (!value) return '—'
  return value.length >= 16 ? value.slice(0, 16) : value
}

function categoryNode(row: CategoryVO, course: CourseCategories | undefined): DirectoryNode {
  const courseId = course?.id ?? null
  const resList = resourcesInCategory(course, row)
  const setList = setsInCategory(course, row)
  const searchTokens = [...resList.map((r) => r.title), ...setList.map((s) => s.name)].join(' ')
  return {
    key: `category:${courseId ?? 'unassigned'}:${row.id}`,
    name: row.name,
    questionCount: row.questionCount,
    searchText: searchTokens || undefined,
    category: row,
    courseId,
    children: row.children.map((child) => categoryNode(child, course)),
  }
}

const courseNodes = computed<DirectoryNode[]>(() =>
  (workspace.value?.courses ?? []).map((course) => {
    const searchTokens = [
      ...(course.resources ?? []).map((r) => r.title),
      ...(course.questionSets ?? []).map((s) => s.name),
    ].join(' ')
    return {
      key: `course:${course.id}`,
      name: course.name,
      questionCount: course.questionCount,
      searchText: searchTokens || undefined,
      course,
      courseId: course.id,
      children: course.chapters.map((chapter) => categoryNode(chapter, course)),
    }
  }),
)

const unassignedNodes = computed(() =>
  (workspace.value?.unassignedCategories ?? []).map((category) => categoryNode(category, undefined)),
)

const activeCourse = computed(() =>
  workspace.value?.courses.find((course) => course.id === activeCourseId.value),
)

const selectedParentName = computed(() => {
  if (!selected.value) return ''
  if (activeCourse.value?.chapters.some((chapter) => chapter.id === selected.value!.id)) {
    return activeCourse.value.name
  }
  return selected.value.parentId === null ? '未归属课程' : findCategory(selected.value.parentId)?.name ?? '—'
})

const courseChapters = computed(() => selectedCourse.value?.chapters ?? [])

const chapterResources = computed<CourseResourceItem[]>(() => {
  if (!selected.value) return []
  return resourcesInCategory(activeCourse.value, selected.value)
})

const chapterSets = computed<CourseQuestionSetItem[]>(() => {
  if (!selected.value) return []
  return setsInCategory(activeCourse.value, selected.value)
})

const chapterQuestionCount = computed(() => {
  const fromSets = chapterSets.value.reduce((sum, item) => sum + item.questionCount, 0)
  return Math.max(selected.value?.questionCount ?? 0, fromSets)
})

const courseDirectResources = computed<CourseResourceItem[]>(() => {
  if (!selectedCourse.value?.resources?.length) return []
  const chapterIds = new Set<number>()
  selectedCourse.value.chapters.forEach((ch) => collectCategoryIds(ch).forEach((id) => chapterIds.add(id)))
  return selectedCourse.value.resources.filter(
    (item) => item.categoryId === null || !chapterIds.has(item.categoryId),
  )
})

const courseDirectSets = computed<CourseQuestionSetItem[]>(() => {
  if (!selectedCourse.value?.questionSets?.length) return []
  const chapterIds = new Set<number>()
  selectedCourse.value.chapters.forEach((ch) => collectCategoryIds(ch).forEach((id) => chapterIds.add(id)))
  return selectedCourse.value.questionSets.filter(
    (item) => item.categoryId === null || !chapterIds.has(item.categoryId),
  )
})

const hasCourseDirectMaterials = computed(
  () => courseDirectResources.value.length > 0 || courseDirectSets.value.length > 0,
)

const chapterCount = computed(() => {
  const ids = new Set<number>()
  const visit = (rows: CategoryVO[]) =>
    rows.forEach((row) => {
      ids.add(row.id)
      visit(row.children)
    })
  workspace.value?.courses.forEach((course) => visit(course.chapters))
  return ids.size
})

function findDirectory(
  key: string,
  rows = [...courseNodes.value, ...unassignedNodes.value],
): DirectoryNode | undefined {
  for (const row of rows) {
    if (row.key === key) return row
    const child = findDirectory(key, row.children)
    if (child) return child
  }
}

function findCategory(id: number): CategoryVO | undefined {
  const find = (rows: DirectoryNode[]): CategoryVO | undefined => {
    for (const row of rows) {
      if (row.category?.id === id) return row.category
      const child = find(row.children)
      if (child) return child
    }
  }
  return find([...courseNodes.value, ...unassignedNodes.value])
}

function selectDirectory(node: DirectoryNode, preserveTab = false) {
  selectedKey.value = node.key
  selected.value = node.category ?? null
  selectedCourse.value = node.course ?? null
  activeCourseId.value = node.courseId
  if (node.category) {
    inlineForm.name = node.category.name
    inlineForm.sort = node.category.sort
    if (!preserveTab) {
      const resCount = resourcesInCategory(activeCourse.value, node.category).length
      const setCount = setsInCategory(activeCourse.value, node.category).length
      activeSubTab.value = resCount === 0 && setCount > 0 ? 'sets' : 'resources'
    }
  } else if (node.course && !preserveTab) {
    directSubTab.value =
      courseDirectResources.value.length === 0 && courseDirectSets.value.length > 0
        ? 'sets'
        : 'resources'
  }
}

async function pickDirectory(key: string) {
  if (saving.value || loading.value || key === selectedKey.value) return
  if (
    selected.value &&
    (inlineForm.name !== selected.value.name || inlineForm.sort !== selected.value.sort)
  ) {
    try {
      await ElMessageBox.confirm('切换分类将放弃未保存的修改。', '切换分类', {
        confirmButtonText: '切换',
        cancelButtonText: '继续编辑',
      })
    } catch {
      return
    }
  }
  const node = findDirectory(key)
  if (node) selectDirectory(node)
}

async function saveInline() {
  if (!selected.value || saving.value || loading.value) return
  if (!inlineForm.name.trim()) {
    ElMessage.warning('请输入分类名称')
    return
  }
  saving.value = true
  try {
    await adminApi.updateCategory(selected.value.id, {
      name: inlineForm.name.trim(),
      sort: inlineForm.sort,
    })
    ElMessage.success('分类已更新')
    await load(true)
  } catch {
    /* 请求拦截器呈现保存失败，编辑内容继续保留。 */
  } finally {
    saving.value = false
  }
}

async function load(preserveTab = false) {
  loading.value = true
  loadError.value = ''
  try {
    const previous = selectedKey.value
    workspace.value = await getAdminWorkspace()
    const current = previous ? findDirectory(previous) : undefined
    const firstWithContent = courseNodes.value.find((node) => {
      const c = node.course
      return (
        (c?.resourceCount ?? c?.resources?.length ?? 0) > 0 ||
        (c?.questionSetCount ?? c?.questionSets?.length ?? 0) > 0 ||
        node.questionCount > 0
      )
    })
    const first = current ?? firstWithContent ?? courseNodes.value[0] ?? unassignedNodes.value[0]
    if (first) selectDirectory(first, Boolean(current && preserveTab))
    else {
      selectedKey.value = null
      selected.value = null
      selectedCourse.value = null
    }
  } catch (cause) {
    loadError.value = cause instanceof Error ? cause.message : '读取失败，请重试'
  } finally {
    loading.value = false
  }
}

onMounted(() => load(false))

/* ---------- 分类新增 / 编辑 / 删除 ---------- */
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

function openCreateChapterForCourse(course: CourseCategories) {
  if (!course.rootCategoryId) return
  editingId.value = null
  form.name = ''
  form.parentId = course.rootCategoryId
  form.parentName = course.name
  form.sort = course.chapters.length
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
    await load(true)
  } catch {
    // 拦截器已 Toast
  } finally {
    saving.value = false
  }
}

async function remove(row: CategoryVO) {
  try {
    await ElMessageBox.confirm(
      `确定删除分类「${row.name}」？含讲义、套题、题目或子分类的分类无法删除。`,
      '删除确认',
      { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await adminApi.deleteCategory(row.id)
    ElMessage.success('已删除')
    await load(false)
  } catch {
    // 40900 等由拦截器 Toast
  }
}

/* ---------- 讲义重命名 / 删除 ---------- */
async function renameResourceItem(item: CourseResourceItem) {
  try {
    const { value } = await ElMessageBox.prompt('新的讲义标题', `重命名「${item.title}」`, {
      inputValue: item.title,
      inputValidator: (v: string) => (v && v.trim() ? true : '标题不能为空'),
      confirmButtonText: '保存',
      cancelButtonText: '取消',
    })
    await updateResource(item.resourceId, { title: value.trim() })
    ElMessage.success('讲义标题已更新')
    await load(true)
  } catch {
    /* 取消或拦截器已提示 */
  }
}

async function removeResourceItem(item: CourseResourceItem) {
  try {
    await ElMessageBox.confirm(
      `确定删除讲义「${item.title}」？删除后该讲义及其 ${item.blockCount} 个知识板块将不可恢复。`,
      '删除讲义',
      { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await deleteResource(item.resourceId)
    ElMessage.success('讲义已删除')
    await load(true)
  } catch {
    /* 拦截器已提示 */
  }
}

/* ---------- 套题重命名 / 删除 ---------- */
const deleteSetDialogOpen = ref(false)
const deletingSet = ref<CourseQuestionSetItem | null>(null)
const alsoDeleteQuestions = ref(false)
const deletingSetBusy = ref(false)

async function renameSetItem(item: CourseQuestionSetItem) {
  try {
    const { value } = await ElMessageBox.prompt('新的套题名称', `重命名「${item.name}」`, {
      inputValue: item.name,
      inputValidator: (v: string) => (v && v.trim() ? true : '名称不能为空'),
      confirmButtonText: '保存',
      cancelButtonText: '取消',
    })
    await adminApi.renameQuestionSet(item.taskId, value.trim())
    ElMessage.success('套题已重命名')
    await load(true)
  } catch {
    /* 取消或拦截器已提示 */
  }
}

function openDeleteSet(item: CourseQuestionSetItem) {
  deletingSet.value = item
  alsoDeleteQuestions.value = false
  deleteSetDialogOpen.value = true
}

async function confirmDeleteSet() {
  if (!deletingSet.value || deletingSetBusy.value) return
  deletingSetBusy.value = true
  try {
    await adminApi.deleteQuestionSet(deletingSet.value.taskId, alsoDeleteQuestions.value)
    ElMessage.success('套题已删除')
    deleteSetDialogOpen.value = false
    await load(true)
  } catch {
    /* 拦截器已提示 */
  } finally {
    deletingSetBusy.value = false
  }
}

function chapterResourceCount(chapter: CategoryVO): number {
  return resourcesInCategory(selectedCourse.value ?? undefined, chapter).length
}

function chapterSetCount(chapter: CategoryVO): number {
  return setsInCategory(selectedCourse.value ?? undefined, chapter).length
}
</script>

<template>
  <div class="admin-categories" data-testid="admin-categories-page">
    <div v-if="loadError" class="learning-error" role="alert">
      {{ loadError }}
      <button type="button" class="learning-button is-outline" @click="load(false)">重新加载</button>
    </div>

    <div class="category-workbench">
      <!-- 左侧：课程与章节分类目录（保持简洁两级） -->
      <section
        v-loading="loading"
        class="category-directory"
        aria-labelledby="category-directory-title"
        :aria-busy="loading || saving"
      >
        <header class="directory-heading">
          <h1 id="category-directory-title">分类目录</h1>
          <button
            type="button"
            class="directory-create"
            aria-label="新增分类"
            title="新增分类"
            @click="openCreateRoot"
          >
            <Plus :size="18" aria-hidden="true" />
          </button>
        </header>

        <div class="directory-body">
          <el-input
            v-model="categorySearch"
            clearable
            placeholder="搜索课程、章节或资料"
            aria-label="搜索课程、章节或资料"
            class="directory-search"
          >
            <template #prefix><Search :size="14" aria-hidden="true" /></template>
          </el-input>

          <div class="directory-caption">
            <span>课程与章节</span>
            <span>{{ courseNodes.length }} 门课程</span>
          </div>

          <CategoryDirectory
            :nodes="courseNodes"
            :current-key="selectedKey"
            :query="categorySearch"
            label="课程与章节目录"
            @select="pickDirectory"
          />

          <details v-if="unassignedNodes.length" class="unassigned-categories" open>
            <summary>未归属课程的分类</summary>
            <CategoryDirectory
              :nodes="unassignedNodes"
              :current-key="selectedKey"
              :query="categorySearch"
              label="未归属课程分类"
              @select="pickDirectory"
            />
          </details>
        </div>

        <footer class="directory-footer">
          <FolderTree :size="14" aria-hidden="true" />
          <span>{{ courseNodes.length }} 门课程 · {{ chapterCount }} 个章节</span>
        </footer>
      </section>

      <!-- 右侧：课程或章节详情 -->
      <div class="category-detail">
        <header class="category-context">
          <nav aria-label="分类位置">
            <span>课程</span>
            <ChevronRight :size="13" aria-hidden="true" />
            <button
              v-if="activeCourse"
              type="button"
              @click="pickDirectory(`course:${activeCourse.id}`)"
            >
              {{ activeCourse.name }}
            </button>
            <span v-else>未归属课程</span>
            <template v-if="selected">
              <ChevronRight :size="13" aria-hidden="true" />
              <span class="current-category">{{ selected.name }}</span>
            </template>
          </nav>
          <RouterLink to="/subjects" class="course-manage">
            <ArrowUpRight :size="15" aria-hidden="true" />管理课程
          </RouterLink>
        </header>

        <div class="category-main">
          <!-- ===== 场景 1：选中课程 ===== -->
          <template v-if="selectedCourse">
            <section class="category-editor" aria-labelledby="category-info-title">
              <h2 id="category-info-title" class="course-title">
                <BookOpen :size="24" :stroke-width="1.6" aria-hidden="true" />
                {{ selectedCourse.name }}
              </h2>
              <p v-if="selectedCourse.description" class="course-description">
                {{ selectedCourse.description }}
              </p>
              <div class="course-summary">
                <span>
                  <FileText :size="15" aria-hidden="true" />
                  <strong>{{ selectedCourse.resourceCount ?? selectedCourse.resources?.length ?? 0 }}</strong> 份讲义
                </span>
                <span>
                  <Layers :size="15" aria-hidden="true" />
                  <strong>{{ selectedCourse.questionSetCount ?? selectedCourse.questionSets?.length ?? 0 }}</strong> 套题（{{ selectedCourse.questionCount }} 题）
                </span>
                <span>
                  <Folder :size="15" aria-hidden="true" />
                  <strong>{{ courseChapters.length }}</strong> 个章节分类
                </span>
              </div>
            </section>

            <section class="category-children" aria-labelledby="category-children-title">
              <div class="category-children-head">
                <h2 id="category-children-title">
                  章节分类<span class="chapter-badge">{{ courseChapters.length }}</span>
                </h2>
                <div class="category-child-actions">
                  <el-button
                    v-if="selectedCourse.rootCategoryId"
                    link
                    type="primary"
                    @click="openCreateChapterForCourse(selectedCourse)"
                  >
                    新增章节
                  </el-button>
                </div>
              </div>

              <div class="category-table-wrap">
                <table class="category-table">
                  <thead>
                    <tr>
                      <th scope="col">章节名称</th>
                      <th scope="col">讲义</th>
                      <th scope="col">套题 / 题目</th>
                      <th scope="col">操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="row in courseChapters" :key="row.id">
                      <td>
                        <button
                          type="button"
                          class="chapter-link-btn"
                          @click="pickDirectory(`category:${selectedCourse.id}:${row.id}`)"
                        >
                          <Folder :size="17" :stroke-width="1.6" aria-hidden="true" />
                          <span>{{ row.name }}</span>
                        </button>
                      </td>
                      <td class="num-cell">{{ chapterResourceCount(row) }} <span>份</span></td>
                      <td class="num-cell">
                        {{ chapterSetCount(row) }} <span>套</span>
                        <span v-if="row.questionCount > 0" class="muted-sub"> · {{ row.questionCount }} 题</span>
                      </td>
                      <td>
                        <div class="chapter-actions">
                          <el-button
                            link
                            type="primary"
                            @click="pickDirectory(`category:${selectedCourse.id}:${row.id}`)"
                          >
                            管理
                          </el-button>
                          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
                          <el-button link type="danger" @click="remove(row)">删除</el-button>
                        </div>
                      </td>
                    </tr>
                    <tr v-if="!courseChapters.length">
                      <td colspan="4" class="category-empty">暂无章节分类</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </section>

            <!-- 若课程存在未归到子章节的直属讲义/套题，一并展示防止遗漏 -->
            <section v-if="hasCourseDirectMaterials" class="category-subcats" aria-label="课程直属资料">
              <div class="subcat-bar">
                <div class="subcat-tabs" role="tablist" aria-label="课程直属资料子分类">
                  <span
                    class="subcat-slider"
                    aria-hidden="true"
                    :class="{ 'is-right': directSubTab === 'sets' }"
                  />
                  <button
                    type="button"
                    role="tab"
                    class="subcat-tab"
                    :class="{ 'is-active': directSubTab === 'resources' }"
                    :aria-selected="directSubTab === 'resources'"
                    @click="directSubTab = 'resources'"
                  >
                    <FileText :size="15" aria-hidden="true" />
                    <span>未分章讲义</span>
                    <span class="subcat-count">{{ courseDirectResources.length }}</span>
                  </button>
                  <button
                    type="button"
                    role="tab"
                    class="subcat-tab"
                    :class="{ 'is-active': directSubTab === 'sets' }"
                    :aria-selected="directSubTab === 'sets'"
                    @click="directSubTab = 'sets'"
                  >
                    <Layers :size="15" aria-hidden="true" />
                    <span>未分章套题</span>
                    <span class="subcat-count">{{ courseDirectSets.length }}</span>
                  </button>
                </div>
              </div>

              <Transition name="subcat-panel" mode="out-in">
                <div v-if="directSubTab === 'resources'" key="direct-res" class="category-table-wrap">
                  <table class="category-table">
                    <thead>
                      <tr>
                        <th scope="col">讲义名称</th>
                        <th scope="col">知识板块</th>
                        <th scope="col">创建时间</th>
                        <th scope="col">操作</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr v-for="item in courseDirectResources" :key="item.resourceId">
                        <td>
                          <RouterLink
                            :to="`/subjects/${item.subjectId}/resources/${item.resourceId}`"
                            class="material-link"
                          >
                            <FileText :size="16" :stroke-width="1.6" aria-hidden="true" />
                            <span>{{ item.title }}</span>
                          </RouterLink>
                        </td>
                        <td class="num-cell">{{ item.blockCount }} <span>个板块</span></td>
                        <td class="num-cell muted-cell">{{ formatShortDate(item.createdAt) }}</td>
                        <td>
                          <div class="chapter-actions">
                            <RouterLink
                              :to="`/subjects/${item.subjectId}/resources/${item.resourceId}`"
                              class="row-action-link"
                            >
                              查看
                            </RouterLink>
                            <el-button link type="primary" @click="renameResourceItem(item)">重命名</el-button>
                            <el-button link type="danger" @click="removeResourceItem(item)">删除</el-button>
                          </div>
                        </td>
                      </tr>
                      <tr v-if="!courseDirectResources.length">
                        <td colspan="4" class="category-empty">暂无未分章讲义</td>
                      </tr>
                    </tbody>
                  </table>
                </div>

                <div v-else key="direct-sets" class="category-table-wrap">
                  <table class="category-table">
                    <thead>
                      <tr>
                        <th scope="col">套题名称</th>
                        <th scope="col">题目数</th>
                        <th scope="col">发布时间</th>
                        <th scope="col">操作</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr v-for="item in courseDirectSets" :key="item.taskId">
                        <td>
                          <RouterLink
                            :to="`/subjects/${item.subjectId}/sets/${item.taskId}`"
                            class="material-link"
                          >
                            <ListChecks :size="16" :stroke-width="1.6" aria-hidden="true" />
                            <span>{{ item.name }}</span>
                          </RouterLink>
                        </td>
                        <td class="num-cell">{{ item.questionCount }} <span>题</span></td>
                        <td class="num-cell muted-cell">{{ formatShortDate(item.createdAt) }}</td>
                        <td>
                          <div class="chapter-actions">
                            <RouterLink
                              :to="`/subjects/${item.subjectId}/sets/${item.taskId}`"
                              class="row-action-link"
                            >
                              查看
                            </RouterLink>
                            <el-button link type="primary" @click="renameSetItem(item)">重命名</el-button>
                            <el-button link type="danger" @click="openDeleteSet(item)">删除</el-button>
                          </div>
                        </td>
                      </tr>
                      <tr v-if="!courseDirectSets.length">
                        <td colspan="4" class="category-empty">暂无未分章套题</td>
                      </tr>
                    </tbody>
                  </table>
                </div>
              </Transition>
            </section>
          </template>

          <!-- ===== 场景 2：选中章节分类（删除重复章节大标题，底部替换为「讲义 / 套题」平滑切换子分类） ===== -->
          <template v-else-if="selected">
            <section class="category-editor is-compact" aria-label="章节属性设置">
              <form @submit.prevent="saveInline">
                <div class="category-fields">
                  <label>
                    分类名称
                    <input v-model="inlineForm.name" class="ea-input" :disabled="saving || loading" required />
                  </label>
                  <label>
                    上级分类
                    <input class="ea-input" :value="selectedParentName" readonly />
                  </label>
                  <label>
                    排序序号
                    <input
                      v-model.number="inlineForm.sort"
                      class="ea-input"
                      type="number"
                      min="0"
                      max="999"
                      :disabled="saving || loading"
                      required
                    />
                  </label>
                </div>

                <div class="category-editor-actions">
                  <p class="chapter-stats">
                    讲义 <strong>{{ chapterResources.length }}</strong> 份
                    <span class="stat-dot" aria-hidden="true">·</span>
                    套题 <strong>{{ chapterSets.length }}</strong> 套
                    <span v-if="chapterQuestionCount > 0">（共 <strong>{{ chapterQuestionCount }}</strong> 题）</span>
                  </p>
                  <div class="editor-btn-group">
                    <el-button link type="danger" :disabled="saving || loading" @click="remove(selected)">
                      删除当前分类
                    </el-button>
                    <button type="submit" class="learning-button" :disabled="saving || loading">
                      {{ saving ? '保存中…' : '保存修改' }}
                    </button>
                  </div>
                </div>
              </form>
            </section>

            <!-- 两个子分类：讲义 / 套题（平滑切换） -->
            <section class="category-subcats" aria-label="章节资料子分类">
              <div class="subcat-bar">
                <div class="subcat-tabs" role="tablist" aria-label="章节子分类切换">
                  <span
                    class="subcat-slider"
                    aria-hidden="true"
                    :class="{ 'is-right': activeSubTab === 'sets' }"
                  />
                  <button
                    type="button"
                    role="tab"
                    class="subcat-tab"
                    data-testid="subcat-tab-resources"
                    :class="{ 'is-active': activeSubTab === 'resources' }"
                    :aria-selected="activeSubTab === 'resources'"
                    @click="activeSubTab = 'resources'"
                  >
                    <FileText :size="15" aria-hidden="true" />
                    <span>讲义</span>
                    <span class="subcat-count">{{ chapterResources.length }}</span>
                  </button>
                  <button
                    type="button"
                    role="tab"
                    class="subcat-tab"
                    data-testid="subcat-tab-sets"
                    :class="{ 'is-active': activeSubTab === 'sets' }"
                    :aria-selected="activeSubTab === 'sets'"
                    @click="activeSubTab = 'sets'"
                  >
                    <Layers :size="15" aria-hidden="true" />
                    <span>套题</span>
                    <span class="subcat-count">{{ chapterSets.length }}</span>
                  </button>
                </div>

                <RouterLink to="/import/upload" class="upload-shortcut">
                  <Upload :size="14" aria-hidden="true" />
                  <span>上传{{ activeSubTab === 'resources' ? '讲义' : '套题' }}</span>
                </RouterLink>
              </div>

              <Transition name="subcat-panel" mode="out-in">
                <div
                  v-if="activeSubTab === 'resources'"
                  key="tab-resources"
                  role="tabpanel"
                  aria-label="讲义列表"
                  class="category-table-wrap"
                >
                  <table class="category-table">
                    <thead>
                      <tr>
                        <th scope="col">讲义名称</th>
                        <th scope="col">知识板块</th>
                        <th scope="col">创建时间</th>
                        <th scope="col">操作</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr v-for="item in chapterResources" :key="item.resourceId">
                        <td>
                          <RouterLink
                            :to="`/subjects/${item.subjectId}/resources/${item.resourceId}`"
                            class="material-link"
                          >
                            <FileText :size="16" :stroke-width="1.6" aria-hidden="true" />
                            <span>{{ item.title }}</span>
                          </RouterLink>
                        </td>
                        <td class="num-cell">{{ item.blockCount }} <span>个板块</span></td>
                        <td class="num-cell muted-cell">{{ formatShortDate(item.createdAt) }}</td>
                        <td>
                          <div class="chapter-actions">
                            <RouterLink
                              :to="`/subjects/${item.subjectId}/resources/${item.resourceId}`"
                              class="row-action-link"
                            >
                              查看
                            </RouterLink>
                            <el-button link type="primary" @click="renameResourceItem(item)">重命名</el-button>
                            <el-button link type="danger" @click="removeResourceItem(item)">删除</el-button>
                          </div>
                        </td>
                      </tr>
                      <tr v-if="!chapterResources.length">
                        <td colspan="4" class="category-empty">
                          <div class="empty-subcat">
                            <span>当前章节暂无讲义</span>
                            <RouterLink to="/import/upload" class="empty-upload-link">
                              去资料入库上传讲义 →
                            </RouterLink>
                          </div>
                        </td>
                      </tr>
                    </tbody>
                  </table>
                </div>

                <div
                  v-else
                  key="tab-sets"
                  role="tabpanel"
                  aria-label="套题列表"
                  class="category-table-wrap"
                >
                  <table class="category-table">
                    <thead>
                      <tr>
                        <th scope="col">套题名称</th>
                        <th scope="col">题目数</th>
                        <th scope="col">发布时间</th>
                        <th scope="col">操作</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr v-for="item in chapterSets" :key="item.taskId">
                        <td>
                          <RouterLink
                            :to="`/subjects/${item.subjectId}/sets/${item.taskId}`"
                            class="material-link"
                          >
                            <ListChecks :size="16" :stroke-width="1.6" aria-hidden="true" />
                            <span>{{ item.name }}</span>
                          </RouterLink>
                        </td>
                        <td class="num-cell">{{ item.questionCount }} <span>题</span></td>
                        <td class="num-cell muted-cell">{{ formatShortDate(item.createdAt) }}</td>
                        <td>
                          <div class="chapter-actions">
                            <RouterLink
                              :to="`/subjects/${item.subjectId}/sets/${item.taskId}`"
                              class="row-action-link"
                            >
                              查看
                            </RouterLink>
                            <el-button link type="primary" @click="renameSetItem(item)">重命名</el-button>
                            <el-button link type="danger" @click="openDeleteSet(item)">删除</el-button>
                          </div>
                        </td>
                      </tr>
                      <tr v-if="!chapterSets.length">
                        <td colspan="4" class="category-empty">
                          <div class="empty-subcat">
                            <span>当前章节暂无套题</span>
                            <RouterLink to="/import/upload" class="empty-upload-link">
                              去资料入库上传套题 →
                            </RouterLink>
                          </div>
                        </td>
                      </tr>
                    </tbody>
                  </table>
                </div>
              </Transition>
            </section>
          </template>

          <!-- ===== 场景 3：空态 ===== -->
          <section v-else class="category-editor" aria-labelledby="category-info-title">
            <h2 id="category-info-title">课程与章节</h2>
            <p class="category-empty" role="status">{{ loading ? '正在加载目录…' : '暂无分类' }}</p>
          </section>
        </div>

        <footer class="category-detail-footer">
          <span v-if="selectedCourse">
            {{ courseChapters.length }} 个章节 ·
            {{ selectedCourse.resourceCount ?? selectedCourse.resources?.length ?? 0 }} 份讲义 ·
            {{ selectedCourse.questionSetCount ?? selectedCourse.questionSets?.length ?? 0 }} 套题（{{ selectedCourse.questionCount }} 题）
          </span>
          <span v-else-if="selected">
            {{ chapterResources.length }} 份讲义 · {{ chapterSets.length }} 套题 · {{ chapterQuestionCount }} 道题目
          </span>
          <span v-else>—</span>
          <span>按分类排序展示</span>
        </footer>
      </div>
    </div>

    <!-- 新增 / 编辑分类对话框 -->
    <el-dialog
      v-model="dialogOpen"
      class="operations-dialog"
      append-to-body
      :title="editingId === null ? (form.parentId === null ? '新增课程分类' : `新增章节（${form.parentName}）`) : '编辑分类'"
      width="440px"
      :before-close="(done: () => void) => { if (!saving) done() }"
      :close-on-press-escape="!saving"
      :show-close="!saving"
    >
      <el-form :disabled="saving" label-width="76px">
        <el-form-item label="分类名称" required>
          <el-input v-model="form.name" placeholder="请输入名称" maxlength="50" />
        </el-form-item>
        <el-form-item label="排序序号">
          <el-input-number v-model="form.sort" :min="0" :max="999" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="dialogOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <!-- 删除套题确认对话框 -->
    <el-dialog
      v-model="deleteSetDialogOpen"
      class="operations-dialog"
      append-to-body
      title="删除套题"
      width="440px"
      :before-close="(done: () => void) => { if (!deletingSetBusy) done() }"
      :close-on-press-escape="!deletingSetBusy"
      :show-close="!deletingSetBusy"
    >
      <p class="delete-tip">确定删除套题「{{ deletingSet?.name }}」？</p>
      <el-checkbox v-model="alsoDeleteQuestions" :disabled="deletingSetBusy">
        同时删除套题内的 {{ deletingSet?.questionCount ?? 0 }} 道题目
      </el-checkbox>
      <p class="delete-sub">
        {{ alsoDeleteQuestions ? '题目将被下架（软删除）' : '题目保留在分类题库中，仅解除与套题的关联' }}
      </p>
      <template #footer>
        <el-button :disabled="deletingSetBusy" @click="deleteSetDialogOpen = false">取消</el-button>
        <el-button type="danger" :loading="deletingSetBusy" @click="confirmDeleteSet">删除</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.admin-categories {
  min-width: 0;
  --el-color-primary: var(--primary-600);
  --el-color-primary-light-3: var(--primary-500);
  --el-color-primary-light-9: var(--primary-50);
  --el-color-primary-dark-2: var(--primary-700);
  --el-color-danger: var(--danger-600);
}

.category-workbench {
  display: grid;
  grid-template-columns: 268px minmax(0, 1fr);
  min-height: calc(100svh - 144px);
  overflow: hidden;
}

.category-directory,
.category-detail {
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.category-directory {
  border-right: 1px solid var(--border-200);
}

.directory-heading,
.category-context {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 58px;
  padding: 12px 20px;
}

.directory-heading h1 {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  color: var(--text-900);
}

.directory-create {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--text-700);
  cursor: pointer;
}

.directory-create:hover {
  background: var(--primary-50);
  color: var(--primary-700);
}

.directory-body {
  flex: 1;
  min-height: 0;
  padding: 0 16px 16px;
  overflow: auto;
}

.directory-search {
  margin-bottom: 16px;
}

.directory-search :deep(.el-input__wrapper) {
  background: var(--bg-surface);
  box-shadow: 0 0 0 1px var(--border-200) inset;
  border-radius: 6px;
}

.directory-caption {
  display: flex;
  justify-content: space-between;
  padding: 0 6px 8px;
  font-size: 12px;
  color: var(--text-500);
}

.unassigned-categories {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid var(--border-100);
}

.unassigned-categories summary {
  cursor: pointer;
  padding: 6px;
  font-size: 12px;
  color: var(--text-500);
}

.directory-footer,
.category-detail-footer {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 48px;
  padding: 12px 20px;
  border-top: 1px solid var(--border-100);
  font-size: 12px;
  color: var(--text-500);
  font-variant-numeric: tabular-nums;
}

.category-context {
  padding-inline: 36px;
  border-bottom: 1px solid var(--border-100);
  font-size: 12.5px;
  color: var(--text-500);
}

.category-context nav {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
}

.category-context button {
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--text-500);
  font: inherit;
  cursor: pointer;
}

.category-context button:hover {
  color: var(--text-900);
}

.current-category {
  color: var(--text-900);
  font-weight: 600;
}

.course-manage {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--text-700);
  font-size: 13px;
  text-decoration: none;
  white-space: nowrap;
}

.course-manage:hover {
  color: var(--primary-700);
}

.category-main {
  flex: 1;
  min-width: 0;
  padding: 28px 36px;
}

.category-editor {
  padding-bottom: 24px;
  border-bottom: 1px solid var(--border-100);
}

.category-editor.is-compact {
  padding-top: 0;
  padding-bottom: 22px;
}

.course-title {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  color: var(--text-900);
}

.course-description {
  margin: 10px 0 0;
  max-width: 66ch;
  color: var(--text-500);
  font-size: 14px;
  line-height: 1.75;
}

.course-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 26px;
  margin-top: 18px;
  color: var(--text-500);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.course-summary span {
  display: inline-flex;
  align-items: center;
  gap: 7px;
}

.course-summary strong {
  color: var(--text-900);
  font-weight: 600;
}

.category-fields {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(0, 1fr) 116px;
  gap: 14px;
}

.category-fields label {
  display: grid;
  gap: 7px;
  color: var(--text-500);
  font-size: 12.5px;
}

.ea-input {
  width: 100%;
  min-width: 0;
  height: 40px;
  padding: 0 12px;
  border: 1px solid var(--border-200);
  border-radius: 8px;
  background: var(--bg-surface);
  color: var(--text-900);
  font: inherit;
  font-size: 14px;
}

.ea-input:focus {
  outline: none;
  border-color: var(--jade-600);
}

.ea-input[readonly] {
  background: var(--bg-page);
  color: var(--text-500);
}

.category-editor-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 18px;
}

.chapter-stats {
  margin: 0;
  color: var(--text-500);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.chapter-stats strong {
  color: var(--text-900);
  font-weight: 600;
}

.stat-dot {
  margin-inline: 6px;
  color: var(--border-200);
}

.editor-btn-group {
  display: flex;
  align-items: center;
  gap: 14px;
}

/* ===== Sub-category Switcher (讲义 / 套题) ===== */
.category-children,
.category-subcats {
  padding-top: 24px;
}

.category-children-head,
.subcat-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}

.category-children-head h2 {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: 15px;
  font-weight: 700;
  color: var(--text-900);
}

.chapter-badge {
  display: inline-grid;
  place-items: center;
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  border-radius: 5px;
  background: var(--surface-raised);
  color: var(--text-500);
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
}

.subcat-tabs {
  position: relative;
  display: inline-grid;
  grid-template-columns: repeat(2, minmax(124px, 1fr));
  padding: 3px;
  border-radius: 10px;
  border: 1px solid var(--border-200);
  background: var(--surface-raised);
}

.subcat-slider {
  position: absolute;
  top: 3px;
  bottom: 3px;
  left: 3px;
  width: calc(50% - 3px);
  border-radius: 7px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-pill);
  transform: translateX(0);
  transition: transform 220ms var(--ease-out);
  will-change: transform;
  pointer-events: none;
}

.subcat-slider.is-right {
  transform: translateX(100%);
}

.subcat-tab {
  position: relative;
  z-index: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  height: 34px;
  padding: 0 16px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--text-500);
  font-family: var(--font-body);
  font-size: 13.5px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: color 160ms ease;
}

.subcat-tab:hover {
  color: var(--text-900);
}

.subcat-tab.is-active {
  color: var(--text-900);
  font-weight: 600;
}

.subcat-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 20px;
  height: 18px;
  padding: 0 6px;
  border-radius: 999px;
  background: var(--surface-sunken);
  color: var(--text-500);
  font-family: var(--font-mono);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  transition: background-color 160ms ease, color 160ms ease;
}

.subcat-tab.is-active .subcat-count {
  background: var(--jade-soft);
  color: var(--jade-700);
}

.upload-shortcut {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 12px;
  border-radius: 8px;
  border: 1px solid var(--border-200);
  background: var(--btn-outline-bg);
  box-shadow: var(--btn-outline-shadow);
  color: var(--text-700);
  font-size: 13px;
  font-weight: 500;
  text-decoration: none;
  white-space: nowrap;
  transition: border-color 140ms ease, color 140ms ease;
}

.upload-shortcut:hover {
  border-color: var(--jade-600);
  color: var(--text-900);
}

/* 平滑切换过渡（仅 compositor 属性） */
.subcat-panel-enter-active,
.subcat-panel-leave-active {
  transition: opacity 160ms var(--ease-out), transform 180ms var(--ease-out);
}

.subcat-panel-enter-from {
  opacity: 0;
  transform: translateY(6px);
}

.subcat-panel-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

/* ===== Tables ===== */
.category-table-wrap {
  overflow-x: auto;
}

.category-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 14px;
}

.category-table th {
  padding: 12px 10px;
  border-bottom: 1px solid var(--border-200);
  color: var(--text-500);
  font-size: 12px;
  font-weight: 500;
  text-align: left;
  white-space: nowrap;
}

.category-table th:last-child,
.category-table td:last-child {
  text-align: right;
  white-space: nowrap;
}

.category-table td {
  padding: 15px 10px;
  border-bottom: 1px solid var(--border-100);
  color: var(--text-900);
  vertical-align: middle;
}

.category-table tbody tr:hover td {
  background: var(--surface-hover);
}

.num-cell {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.num-cell span,
.muted-sub {
  color: var(--text-500);
  font-size: 12.5px;
}

.muted-cell {
  color: var(--text-500);
  font-size: 13px;
}

.chapter-link-btn,
.material-link {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--text-900);
  font: inherit;
  font-weight: 500;
  text-decoration: none;
  text-align: left;
  cursor: pointer;
}

.chapter-link-btn svg,
.material-link svg {
  color: var(--text-500);
  flex-shrink: 0;
}

.chapter-link-btn:hover,
.material-link:hover {
  color: var(--jade-700);
}

.chapter-link-btn:hover svg,
.material-link:hover svg {
  color: var(--jade-600);
}

.chapter-actions {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.chapter-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.row-action-link {
  font-size: 13px;
  color: var(--jade-700);
  text-decoration: none;
  font-weight: 500;
}

.row-action-link:hover {
  text-decoration: underline;
}

.category-empty {
  padding: 28px 0;
  color: var(--text-500);
  font-size: 14px;
}

.category-table td.category-empty {
  text-align: center;
  color: var(--text-500);
}

.empty-subcat {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.empty-upload-link {
  font-size: 13px;
  color: var(--jade-700);
  text-decoration: none;
  font-weight: 500;
}

.empty-upload-link:hover {
  text-decoration: underline;
}

.category-detail-footer {
  justify-content: space-between;
  flex-wrap: wrap;
  padding-inline: 36px;
  margin-top: auto;
}

.delete-tip {
  margin: 0 0 12px;
  font-size: 14px;
  color: var(--text-900);
}

.delete-sub {
  margin: 8px 0 0;
  font-size: 12px;
  color: var(--text-500);
}

@media (max-width: 1180px) {
  .category-workbench {
    grid-template-columns: 236px minmax(0, 1fr);
  }
  .category-context,
  .category-main,
  .category-detail-footer {
    padding-inline: 24px;
  }
  .category-fields {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 900px) {
  .category-workbench {
    grid-template-columns: minmax(0, 1fr);
  }
  .category-directory {
    border-right: 0;
    border-bottom: 1px solid var(--border-200);
  }
  .directory-body {
    padding-bottom: 20px;
  }
  .category-directory :deep(.category-folder-tree) {
    max-height: 260px;
    overflow: auto;
  }
  .directory-footer {
    min-height: 44px;
  }
  .category-main {
    min-height: 360px;
  }
  .category-detail-footer {
    gap: 12px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .subcat-slider,
  .subcat-tab,
  .subcat-count,
  .upload-shortcut,
  .subcat-panel-enter-active,
  .subcat-panel-leave-active {
    transition: none !important;
  }
}
</style>
