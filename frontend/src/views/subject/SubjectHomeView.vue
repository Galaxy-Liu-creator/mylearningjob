<script setup lang="ts">
import { computed, reactive, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type UploadFile } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { ArrowRight, BookOpen, Boxes, Code2, Cpu, Database, FileText, LayoutList, Network, Search, Settings2, Sigma } from 'lucide-vue-next'
import LearningWorkspace from '@/components/LearningWorkspace.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import {
  createSubject,
  getSubjects,
  updateSubject,
  updateSubjectCover,
} from '@/api/subject'
import type { SubjectVO } from '@/api/subject'
import { uploadFile } from '@/api/file'
import { useUserStore } from '@/stores/user'
import { GENERAL_SUBJECT_COVER, resolveSubjectVisual } from '@/utils/subjectVisual'

const userStore = useUserStore()
const loading = ref(true)
const loadError = ref(false)
const searchInput = ref('')
const keyword = ref('')
const activeFilter = ref('all')
const filters = computed(() => [
  { id: 'all', label: '全部学科', count: subjects.value.length },
  { id: 'resources', label: '有学习资源', count: subjects.value.filter(s => s.resourceCount > 0).length },
  { id: 'questions', label: '有练习题库', count: subjects.value.filter(s => s.questionSetCount > 0).length },
])
const visibleSubjects = computed(() => subjects.value.filter(subject => {
  const matchesText = `${subject.name} ${subject.description ?? ''}`.toLocaleLowerCase().includes(keyword.value.toLocaleLowerCase())
  return matchesText && (activeFilter.value === 'all' || (activeFilter.value === 'resources' ? subject.resourceCount > 0 : subject.questionSetCount > 0))
}))
const subjectIcon = (name: string) => {
  if (/网络|通信/.test(name)) return Network
  if (/数据库/.test(name)) return Database
  if (/结构|工程/.test(name)) return Boxes
  if (/系统/.test(name)) return Settings2
  if (/组成|硬件/.test(name)) return Cpu
  if (/数学|代数|概率|统计/.test(name)) return Sigma
  if (/程序|编译|编程/.test(name)) return Code2
  return BookOpen
}
const search = () => { keyword.value = searchInput.value.trim() }
const resetFilters = () => { searchInput.value = ''; keyword.value = ''; activeFilter.value = 'all' }
const subjects = ref<SubjectVO[]>([])
const allSubjects = ref<SubjectVO[]>([])
const failedCoverIds = ref<Set<number>>(new Set())
const managementDrawerVisible = ref(false)
const managementSaving = ref(false)
const coverUploading = ref(false)
const coverOperationLoading = ref(false)
const managerCoverFailed = ref(false)
const pendingCoverFileId = ref<number | null>(null)
const pendingCoverFileName = ref('')
const coverReason = ref('')

const managementForm = reactive({
  id: null as number | null,
  name: '',
  description: '',
  sort: 0,
  coverUrl: undefined as string | undefined,
})

const isCreatingSubject = computed(() => managementForm.id === null)
const managerCover = computed(() => {
  if (managerCoverFailed.value) return GENERAL_SUBJECT_COVER
  return resolveSubjectVisual({ name: managementForm.name, coverUrl: managementForm.coverUrl }).coverUrl
})

const cardCover = (subject: SubjectVO) =>
  failedCoverIds.value.has(subject.id)
    ? GENERAL_SUBJECT_COVER
    : resolveSubjectVisual(subject).coverUrl

const handleCoverError = (subjectId: number) => {
  failedCoverIds.value = new Set(failedCoverIds.value).add(subjectId)
}

// 获取学科列表
const fetchSubjects = async () => {
  loading.value = true
  loadError.value = false
  try {
    const data = await getSubjects()
    allSubjects.value = [...data].sort((a, b) => a.sort - b.sort)
    // 普通用户只浏览启用的学科。
    subjects.value = allSubjects.value.filter(s => s.status === 1)
  } catch (error: any) {
    loadError.value = true
    ElMessage.error(error.message || '加载学科列表失败')
    console.error('Failed to fetch subjects:', error)
  } finally {
    loading.value = false
  }
}

const openSubjectManagement = () => {
  if (!userStore.isAdmin) return
  managementDrawerVisible.value = true
  if (managementForm.id === null) {
    const first = allSubjects.value[0]
    if (first) selectManagedSubject(first)
    else startCreateSubject()
  }
}

const scrollManagementControlIntoView = (event: FocusEvent) => {
  if (event.target instanceof HTMLElement) {
    event.target.scrollIntoView({ block: 'nearest', inline: 'nearest' })
  }
}

const startCreateSubject = () => {
  managementForm.id = null
  managementForm.name = ''
  managementForm.description = ''
  managementForm.sort = allSubjects.value.reduce((max, subject) => Math.max(max, subject.sort), 0) + 1
  managementForm.coverUrl = undefined
  resetCoverOperation()
}

const selectManagedSubject = (subject: SubjectVO) => {
  managementForm.id = subject.id
  managementForm.name = subject.name
  managementForm.description = subject.description || ''
  managementForm.sort = subject.sort
  managementForm.coverUrl = subject.coverUrl
  resetCoverOperation()
}

const resetCoverOperation = () => {
  pendingCoverFileId.value = null
  pendingCoverFileName.value = ''
  coverReason.value = ''
  managerCoverFailed.value = false
}

const refreshManagementSubject = async (subjectId: number) => {
  await fetchSubjects()
  const refreshed = allSubjects.value.find((subject) => subject.id === subjectId)
  if (refreshed) selectManagedSubject(refreshed)
}

const saveManagedSubject = async () => {
  const name = managementForm.name.trim()
  if (!name) {
    ElMessage.warning('请填写学科名称')
    return
  }
  const existingSubjectId = managementForm.id
  const creating = existingSubjectId === null
  managementSaving.value = true
  try {
    const payload = {
      name,
      description: managementForm.description.trim() || undefined,
      sort: managementForm.sort,
    }
    const saved = creating
      ? await createSubject(payload)
      : await updateSubject(existingSubjectId!, payload)
    await refreshManagementSubject(saved.id)
    ElMessage.success(creating ? '学科已创建' : '学科信息已保存')
  } catch (error: any) {
    ElMessage.error(error.message || '保存学科失败')
  } finally {
    managementSaving.value = false
  }
}

const selectCoverFile = async (file: UploadFile) => {
  const raw = file.raw
  if (!raw) return
  const allowedTypes = new Set(['image/jpeg', 'image/png', 'image/webp', 'image/gif'])
  if (!allowedTypes.has(raw.type)) {
    ElMessage.error('封面仅支持 JPG、PNG、WebP 或 GIF 图片')
    return
  }
  if (raw.size > 5 * 1024 * 1024) {
    ElMessage.error('封面图片不能超过 5MB')
    return
  }
  coverUploading.value = true
  try {
    const result = await uploadFile(raw, 'subject-cover')
    pendingCoverFileId.value = result.id
    pendingCoverFileName.value = raw.name
    ElMessage.success('图片已安全上传，请填写原因后确认绑定')
  } catch (error: any) {
    ElMessage.error(error.message || '封面上传失败')
  } finally {
    coverUploading.value = false
  }
}

const ensureCoverOperationReady = () => {
  if (!managementForm.id) {
    ElMessage.warning('请先保存新学科，再管理封面')
    return false
  }
  if (!coverReason.value.trim()) {
    ElMessage.warning('请填写本次封面操作原因')
    return false
  }
  return true
}

const bindCover = async () => {
  if (!ensureCoverOperationReady() || !pendingCoverFileId.value || !managementForm.id) return
  try {
    await ElMessageBox.confirm(
      '确认发布这张图片并将其作为该学科的公开封面吗？替换后旧封面会立即撤销公开状态。',
      '确认绑定封面',
      { confirmButtonText: '确认绑定', cancelButtonText: '取消', type: 'warning' },
    )
    coverOperationLoading.value = true
    const updated = await updateSubjectCover(managementForm.id, {
      storedFileId: pendingCoverFileId.value,
      reason: coverReason.value.trim(),
    })
    managementForm.coverUrl = updated.coverUrl
    await refreshManagementSubject(updated.id)
    ElMessage.success('学科封面已发布')
  } catch (error: any) {
    if (error !== 'cancel') ElMessage.error(error.message || '绑定封面失败')
  } finally {
    coverOperationLoading.value = false
  }
}

const revokeCover = async () => {
  if (!ensureCoverOperationReady() || !managementForm.id) return
  try {
    await ElMessageBox.confirm(
      '确认撤销当前封面吗？撤销后旧公开地址会立即失效，学科中心将使用内置封面。',
      '确认撤销封面',
      { confirmButtonText: '确认撤销', cancelButtonText: '取消', type: 'warning' },
    )
    coverOperationLoading.value = true
    const updated = await updateSubjectCover(managementForm.id, {
      storedFileId: null,
      reason: coverReason.value.trim(),
    })
    managementForm.coverUrl = updated.coverUrl
    await refreshManagementSubject(updated.id)
    ElMessage.success('学科封面已撤销')
  } catch (error: any) {
    if (error !== 'cancel') ElMessage.error(error.message || '撤销封面失败')
  } finally {
    coverOperationLoading.value = false
  }
}

onMounted(() => {
  fetchSubjects()
})
</script>

<template>
  <LearningWorkspace :header="false">
  <div class="learning-page catalog-page" data-testid="subjects-page" :data-state="loading ? 'loading' : loadError ? 'error' : visibleSubjects.length ? 'ready' : 'empty'">
    <LearningPageHeader title="学科中心" />

    <form class="catalog-search" :class="{ 'has-management': userStore.isAdmin }" role="search" aria-label="搜索学科" @submit.prevent="search">
      <label class="learning-field">
        <Search :size="20" aria-hidden="true" />
        <input v-model="searchInput" type="search" aria-label="学科名称或简介" placeholder="搜索学科" />
      </label>
      <button type="submit" class="learning-button">搜索</button>
      <el-button v-if="userStore.isAdmin" native-type="button" plain :icon="Plus" class="catalog-manage" @click="openSubjectManagement">管理学科</el-button>
    </form>
    <div class="catalog-filters" role="group" aria-label="学科筛选">
      <button v-for="filter in filters" :key="filter.id" type="button" :aria-pressed="activeFilter === filter.id" :class="{ active: activeFilter === filter.id }" @click="activeFilter = filter.id">
        {{ filter.label }} <span>{{ loading || loadError ? '—' : filter.count }}</span>
      </button>
      <span v-if="keyword" class="catalog-search-result" role="status">“{{ keyword }}” · {{ visibleSubjects.length }} 个结果</span>
    </div>

    <div v-if="loadError" class="learning-error" role="alert">
      <span>学科列表加载失败，请重试。</span><button type="button" class="learning-button is-outline" @click="fetchSubjects">重新加载</button>
    </div>
    <div v-else-if="loading" class="catalog-grid" role="status" aria-label="正在加载学科" aria-busy="true">
      <div v-for="i in 9" :key="i" class="catalog-skeleton learning-panel"><el-skeleton :rows="3" /></div>
    </div>
    <div v-else-if="visibleSubjects.length" class="catalog-grid">
      <article v-for="subject in visibleSubjects" :key="subject.id" class="catalog-card learning-panel glass-surface">
        <div class="catalog-card-main">
          <span class="catalog-icon">
            <img v-if="subject.coverUrl && !failedCoverIds.has(subject.id)" :src="cardCover(subject)" alt="" @error="handleCoverError(subject.id)" />
            <component :is="subjectIcon(subject.name)" v-else :size="32" :stroke-width="1.6" aria-hidden="true" />
          </span>
          <div class="catalog-card-copy">
            <h2 class="font-display"><RouterLink :to="`/subjects/${subject.id}`">{{ subject.name }}</RouterLink></h2>
            <p v-if="subject.description">{{ subject.description }}</p>
          </div>
        </div>
        <div class="catalog-card-links">
          <RouterLink :to="`/subjects/${subject.id}/resources`" :aria-label="`${subject.name}学习资源，${subject.resourceCount}篇`">
            <FileText :size="19" aria-hidden="true" /><div class="catalog-entry-copy"><strong>学习资源</strong><span>{{ subject.resourceCount.toLocaleString() }} 篇</span></div><ArrowRight :size="14" aria-hidden="true" />
          </RouterLink>
          <RouterLink :to="`/subjects/${subject.id}/questions`" :aria-label="`${subject.name}题库，${subject.questionSetCount}套，共${subject.questionCount}道`">
            <LayoutList :size="20" aria-hidden="true" /><div class="catalog-entry-copy"><strong>题库</strong><span>{{ subject.questionSetCount.toLocaleString() }} 套 · 共 {{ subject.questionCount.toLocaleString() }} 道</span></div><ArrowRight :size="14" aria-hidden="true" />
          </RouterLink>
        </div>
      </article>
    </div>
    <el-empty v-else :description="subjects.length ? '没有找到符合条件的学科' : '学科正在准备中，敬请期待'">
      <button v-if="subjects.length" type="button" class="learning-button is-outline" @click="resetFilters">查看全部学科</button>
    </el-empty>

    <el-drawer
      v-model="managementDrawerVisible"
      title="管理学科"
      direction="rtl"
      size="min(920px, calc(100vw - 48px))"
      append-to-body
      :close-on-click-modal="false"
      class="subject-manager-drawer"
      modal-class="subject-manager-overlay"
    >
      <div class="subject-manager" @focusin="scrollManagementControlIntoView">
        <aside class="manager-subject-list" aria-label="已创建的学科">
          <el-button type="primary" plain class="new-subject-btn" @click="startCreateSubject">
            <el-icon><Plus /></el-icon>新建学科
          </el-button>
          <button
            v-for="subject in allSubjects"
            :key="subject.id"
            type="button"
            class="manager-subject-item"
            :class="{ active: managementForm.id === subject.id }"
            @click="selectManagedSubject(subject)"
          >
            <span>{{ subject.name }}</span>
            <small>排序 {{ subject.sort }}</small>
          </button>
        </aside>

        <section class="manager-editor">
          <div class="manager-editor-heading">
            <h2>{{ isCreatingSubject ? '新建学科' : '编辑学科' }}</h2>
          </div>
          <el-form label-position="top" class="manager-form">
            <el-form-item label="学科名称" required>
              <el-input v-model="managementForm.name" maxlength="50" show-word-limit />
            </el-form-item>
            <el-form-item label="学科描述">
              <el-input v-model="managementForm.description" type="textarea" :rows="3" maxlength="300" show-word-limit />
            </el-form-item>
            <el-form-item label="展示排序">
              <el-input-number v-model="managementForm.sort" :min="0" :max="9999" />
            </el-form-item>
            <el-button type="primary" :loading="managementSaving" @click="saveManagedSubject">
              保存学科信息
            </el-button>
          </el-form>

          <div class="cover-management" :class="{ disabled: isCreatingSubject }">
            <div class="cover-management-heading">
              <div>
                <h3>学科封面</h3>
              </div>
              <span class="cover-state">{{ managementForm.coverUrl ? '已发布' : '使用内置封面' }}</span>
            </div>
            <img :src="managerCover" alt="当前学科封面预览" class="manager-cover-preview" @error="managerCoverFailed = true" />
            <el-form label-position="top" class="cover-operation-form">
              <el-form-item label="操作原因" required>
                <el-input v-model="coverReason" placeholder="填写封面变更原因" maxlength="120" show-word-limit />
              </el-form-item>
              <div class="cover-actions">
                <el-upload
                  :auto-upload="false"
                  :show-file-list="false"
                  accept="image/jpeg,image/png,image/webp,image/gif"
                  :disabled="isCreatingSubject || coverUploading || coverOperationLoading"
                  :on-change="selectCoverFile"
                >
                  <el-button plain :loading="coverUploading" :disabled="isCreatingSubject || coverOperationLoading">
                    上传图片
                  </el-button>
                </el-upload>
                <span v-if="pendingCoverFileName" class="pending-cover-file">待绑定：{{ pendingCoverFileName }}</span>
                <el-button
                  type="primary"
                  :loading="coverOperationLoading"
                  :disabled="!pendingCoverFileId || isCreatingSubject"
                  @click="bindCover"
                >
                  确认绑定
                </el-button>
                <el-button
                  type="danger"
                  plain
                  :loading="coverOperationLoading"
                  :disabled="isCreatingSubject"
                  @click="revokeCover"
                >
                  撤销封面
                </el-button>
              </div>
            </el-form>
          </div>
        </section>
      </div>
    </el-drawer>
  </div>
  </LearningWorkspace>
</template>

<style scoped>
.catalog-search { display: grid; grid-template-columns: minmax(0, 1fr) 104px; gap: 12px; margin-bottom: 20px; }
.catalog-search.has-management { grid-template-columns: minmax(0, 1fr) 104px auto; }
.catalog-search .learning-field { min-height: 46px; }
.catalog-search .catalog-manage { height: 46px; margin: 0; padding-inline: 18px; }
.catalog-filters { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; margin-bottom: 28px; }
.catalog-filters button { display: inline-flex; align-items: center; justify-content: center; gap: 14px; min-width: 148px; min-height: 42px; padding: 8px 20px; background: var(--bg-surface); color: var(--text-700); border: 1px solid var(--border-200); border-radius: 9px; font-size: 14px; transition: background-color 160ms ease, color 160ms ease, border-color 160ms ease, box-shadow 160ms ease; }
.catalog-filters button:hover { border-color: var(--ring-hover); color: var(--text-900); }
.catalog-filters button.active { background: var(--btn-primary-bg); color: var(--btn-primary-fg); border-color: var(--primary-600); box-shadow: var(--btn-primary-shadow); font-weight: 600; }
.catalog-filters button span { font: 12px var(--font-mono); opacity: 0.78; }
.catalog-search-result { color: var(--text-500); font-size: 13px; overflow-wrap: anywhere; }
.catalog-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px; }
.catalog-card { display: flex; flex-direction: column; min-width: 0; padding: 20px 18px 0; transition: transform 180ms var(--ease-out), border-color 160ms ease, box-shadow 180ms var(--ease-out); }
.catalog-card:hover { transform: translateY(-2px); border-color: var(--ring-hover); box-shadow: var(--shadow-lift); }
.catalog-card-main { display: flex; gap: 16px; flex: 1; padding-bottom: 20px; }
.catalog-icon { width: 58px; height: 58px; flex-shrink: 0; display: grid; place-items: center; border-radius: 10px; background: var(--surface-raised); border: 1px solid var(--border-200); color: var(--text-900); overflow: hidden; }
.catalog-icon img { width: 100%; height: 100%; object-fit: cover; }
.catalog-card-copy { min-width: 0; }
.catalog-card-copy h2 { font-size: 20px; line-height: 1.5; font-weight: 700; margin-bottom: 6px; overflow-wrap: anywhere; }
.catalog-card-copy h2 a { color: var(--text-900); text-decoration: none; }
.catalog-card-copy h2 a:hover { color: var(--primary-700); }
.catalog-card-copy p { color: var(--text-500); font-size: 13px; line-height: 1.8; }
.catalog-card-links { display: grid; grid-template-columns: 1fr 1.2fr; border-top: 1px solid var(--border-200); margin-top: auto; padding-block: 12px; }
.catalog-card-links a { display: grid; grid-template-columns: 20px minmax(0, 1fr) 14px; align-items: center; gap: 5px; color: var(--primary-700); font-size: 12px; text-decoration: none; min-width: 0; padding-block: 2px; }
.catalog-card-links a + a { border-left: 1px solid var(--border-200); margin-left: 12px; padding-left: 12px; }
.catalog-card-links a:hover strong { text-decoration: underline; text-underline-offset: 4px; }
.catalog-card-links strong { font-weight: 500; white-space: nowrap; }
.catalog-entry-copy { display: grid; gap: 3px; min-width: 0; }
.catalog-card-links span { color: var(--text-500); font-variant-numeric: tabular-nums; line-height: 1.6; overflow-wrap: anywhere; }
.catalog-card-links svg { flex-shrink: 0; }
.catalog-skeleton { padding: 24px; min-height: 180px; }
@media (max-width: 1380px) { .catalog-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (min-width: 1700px) { .catalog-card { padding: 24px 22px 0; } .catalog-card-links a { font-size: 14px; } .catalog-card-copy p { font-size: 14px; } }
@media (max-width: 760px) { .catalog-grid { grid-template-columns: minmax(0, 1fr); } .catalog-filters button { min-width: auto; padding-inline: 16px; gap: 10px; } }

/* ---------- 管理学科 ---------- */
:global(.subject-manager-drawer) {
  --el-drawer-bg-color: var(--bg-surface);
  color: var(--text-700);
  scrollbar-color: var(--border-200) var(--bg-surface);
  transition: transform var(--dur-base) var(--ease-out);
}
:global(.subject-manager-drawer button:focus-visible) { outline: 2px solid var(--primary-600); outline-offset: 3px; }

:global(.subject-manager-drawer .el-drawer__header) {
  margin-bottom: 0;
  padding: 22px 28px;
  border-bottom: 1px solid var(--border-200);
  color: var(--text-900);
}

:global(.subject-manager-drawer .el-drawer__body) {
  min-height: 0;
  padding: 0;
  overflow: hidden;
}

.subject-manager {
  display: grid;
  grid-template-columns: minmax(180px, 0.72fr) minmax(0, 1.6fr);
  height: 100%;
  min-height: 0;
}

.manager-subject-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-height: 0;
  padding: 20px 16px;
  border-right: 1px solid var(--border-200);
  overflow-y: auto;
}

.new-subject-btn {
  width: 100%;
  justify-content: center;
  margin-bottom: 12px;
}

.manager-subject-item {
  width: 100%;
  padding: 12px 10px;
  border: 0;
  border-left: 2px solid transparent;
  background: transparent;
  color: var(--text-700);
  cursor: pointer;
  text-align: left;
  display: flex;
  justify-content: space-between;
  gap: 8px;
  align-items: baseline;
}

.manager-subject-item:hover,
.manager-subject-item.active {
  border-left-color: var(--primary-600);
  background: var(--primary-50);
  color: var(--text-900);
}

.manager-subject-item small {
  color: var(--text-500);
  white-space: nowrap;
}

.manager-subject-item > span { min-width: 0; overflow-wrap: anywhere; }

.manager-editor {
  min-width: 0;
  min-height: 0;
  padding: 24px 28px 30px;
  overflow-y: auto;
}

.manager-editor-heading {
  padding-bottom: 16px;
  border-bottom: 1px solid var(--border-200);
}

.manager-editor-heading h2,
.cover-management-heading h3 {
  margin: 0;
  color: var(--text-900);
  font-size: 18px;
}

.manager-editor-heading p,
.cover-management-heading p {
  margin: 6px 0 0;
  color: var(--text-500);
  font-size: 13px;
  line-height: 1.65;
}

.manager-form {
  padding: 20px 0 24px;
  border-bottom: 1px solid var(--border-200);
}

.cover-management {
  padding-top: 24px;
}

.cover-management.disabled {
  opacity: 0.7;
}

.cover-management-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.cover-state {
  color: var(--primary-700);
  font-size: 13px;
  white-space: nowrap;
}

.manager-cover-preview {
  display: block;
  width: min(100%, 360px);
  height: 150px;
  margin: 16px 0;
  border: 1px solid var(--border-200);
  object-fit: cover;
  background: var(--surface-sunken);
}

.cover-operation-form {
  max-width: 620px;
}

.cover-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.pending-cover-file {
  color: var(--text-500);
  font-size: 13px;
  overflow-wrap: anywhere;
}

@media (max-width: 760px) {
  :global(.subject-manager-drawer .el-drawer__body) { overflow-y: auto; }
  .subject-manager { grid-template-columns: 1fr; height: auto; min-height: 100%; }
  .manager-subject-list { max-height: 190px; border-right: 0; border-bottom: 1px solid var(--border-200); }
  .manager-editor { padding: 20px 16px 24px; overflow-y: visible; }
  .cover-management-heading { flex-direction: column; }
}

@media (prefers-reduced-motion: reduce) {
  :global(.subject-manager-overlay),
  :global(.subject-manager-drawer) { transition-duration: 0.01ms !important; }
}
</style>
