<script setup lang="ts">
import { computed, reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type UploadFile } from 'element-plus'
import { Document, Reading, Plus } from '@element-plus/icons-vue'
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

const router = useRouter()
const userStore = useUserStore()
const loading = ref(false)
const subjects = ref<SubjectVO[]>([])
const allSubjects = ref<SubjectVO[]>([])
const failedCoverIds = ref<Set<number>>(new Set())
const managementDialogVisible = ref(false)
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
  try {
    const data = await getSubjects()
    allSubjects.value = [...data].sort((a, b) => a.sort - b.sort)
    // 普通用户只浏览启用的学科。
    subjects.value = allSubjects.value.filter(s => s.status === 1)
  } catch (error: any) {
    ElMessage.error(error.message || '加载学科列表失败')
    console.error('Failed to fetch subjects:', error)
  } finally {
    loading.value = false
  }
}

// 进入学科详情
const handleCardClick = (subjectId: number) => {
  router.push(`/subjects/${subjectId}`)
}

const openSubjectManagement = () => {
  if (!userStore.isAdmin) return
  managementDialogVisible.value = true
  if (managementForm.id === null) {
    const first = allSubjects.value[0]
    if (first) selectManagedSubject(first)
    else startCreateSubject()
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
  <div class="subject-home-view">
    <header class="view-header">
      <div>
        <h1 class="view-title">学科中心</h1>
        <p class="view-desc">选择您要学习的学科，开始探索知识之旅</p>
      </div>
      <el-button v-if="userStore.isAdmin" plain :icon="Plus" @click="openSubjectManagement">
        管理学科
      </el-button>
    </header>

    <!-- 加载状态 -->
    <el-row v-if="loading" class="subject-grid" :gutter="24">
      <el-col
        v-for="i in 6"
        :key="i"
        :xs="24"
        :sm="12"
        :md="8"
        :lg="6"
      >
        <el-skeleton animated class="subject-skeleton">
          <template #template>
            <div class="skeleton-content">
              <el-skeleton-item variant="image" class="skeleton-cover" />
              <el-skeleton-item variant="h3" class="skeleton-title" />
              <el-skeleton-item variant="text" class="skeleton-desc" />
              <div class="skeleton-stats">
                <el-skeleton-item variant="text" style="width: 40%" />
                <el-skeleton-item variant="text" style="width: 40%" />
              </div>
            </div>
          </template>
        </el-skeleton>
      </el-col>
    </el-row>

    <!-- 学科列表 -->
    <el-row v-else-if="subjects.length > 0" class="subject-grid" :gutter="24">
      <el-col
        v-for="subject in subjects"
        :key="subject.id"
        :xs="24"
        :sm="12"
        :md="8"
        :lg="6"
      >
        <div class="subject-card" @click="handleCardClick(subject.id)">
          <div class="subject-cover">
            <img
              :src="cardCover(subject)"
              alt=""
              aria-hidden="true"
              class="cover-img"
              @error="handleCoverError(subject.id)"
            />
            <span class="cover-name font-display">{{ subject.name }}</span>
          </div>
          <div class="subject-content">
            <h3 class="subject-name">{{ subject.name }}</h3>
            <p class="subject-description">
              {{ subject.description || '暂无描述' }}
            </p>
            <div class="subject-stats">
              <div class="stat-item">
                <el-icon><Document /></el-icon>
                <span>{{ subject.questionCount }} 题</span>
              </div>
              <div class="stat-item">
                <el-icon><Reading /></el-icon>
                <span>{{ subject.resourceCount }} 资源</span>
              </div>
            </div>
          </div>
        </div>
      </el-col>
    </el-row>

    <!-- 空状态 -->
    <el-empty v-else description="暂无可用学科">
      <template #description>
        <p>学科正在准备中，敬请期待</p>
      </template>
    </el-empty>

    <el-dialog
      v-model="managementDialogVisible"
      title="管理学科"
      width="min(960px, 94vw)"
      :close-on-click-modal="false"
      class="subject-manager-dialog"
    >
      <div class="subject-manager">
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
            <p>学科封面仅可由管理员上传、审核通过并发布后公开展示。</p>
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
                <h3>受控封面</h3>
                <p>只会使用系统生成的公开图片地址；旧外链与本机路径不会被加载。</p>
              </div>
              <span class="cover-state">{{ managementForm.coverUrl ? '已发布' : '使用内置封面' }}</span>
            </div>
            <img :src="managerCover" alt="当前学科封面预览" class="manager-cover-preview" @error="managerCoverFailed = true" />
            <el-form label-position="top" class="cover-operation-form">
              <el-form-item label="操作原因" required>
                <el-input v-model="coverReason" placeholder="例如：根据课程负责人确认更新封面" maxlength="120" show-word-limit />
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
    </el-dialog>
  </div>
</template>

<style scoped>
.subject-home-view {
  max-width: 1400px;
  min-height: calc(100svh - 68px);
  margin: 0 auto;
  padding: 48px 24px 64px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
}

/* ---------- 页头 ---------- */
.view-header {
  text-align: center;
  margin-bottom: 48px;
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
  gap: 20px;
}

.view-header > div {
  grid-column: 2;
}

.view-header > .el-button {
  grid-column: 3;
  justify-self: end;
}

.view-title {
  font-size: 36px;
  font-weight: 700;
  color: var(--text-900);
  margin: 0 0 12px 0;
}

.view-desc {
  font-size: 16px;
  color: var(--text-500);
  margin: 0;
}

.subject-grid {
  flex: 1;
  align-content: start;
}

/* ---------- 骨架屏 ---------- */
.subject-skeleton {
  min-height: 392px;
  border-radius: 12px;
  overflow: hidden;
  background: white;
  border: 1px solid var(--border-200);
  margin-bottom: 24px;
}

.skeleton-content {
  padding: 0;
}

.skeleton-cover {
  width: 100%;
  height: clamp(184px, 15vw, 224px);
}

.skeleton-title {
  margin: 20px 20px 12px;
  height: 24px;
}

.skeleton-desc {
  margin: 0 20px 16px;
  height: 16px;
}

.skeleton-stats {
  display: flex;
  gap: 16px;
  padding: 0 20px 20px;
}

/* ---------- 学科卡片 ---------- */
.subject-card {
  cursor: pointer;
  transition: all 0.3s cubic-bezier(0.4, 0, 0.2, 1);
  border-radius: 0;
  overflow: hidden;
  background: transparent;
  border-bottom: 1px solid var(--border-200);
  min-height: 392px;
  padding-bottom: 28px;
  margin-bottom: 24px;
  height: 100%;
  display: flex;
  flex-direction: column;
}

.subject-card:hover {
  transform: translateY(-4px);
}

.subject-cover {
  height: clamp(184px, 15vw, 224px);
  display: flex;
  align-items: center;
  justify-content: center;
  position: relative;
  overflow: hidden;
  background: #0b2422;
}

.subject-cover::after {
  content: '';
  position: absolute;
  inset: 0;
  z-index: 1;
  background: linear-gradient(180deg, transparent 32%, rgba(5, 21, 20, 0.88) 100%);
}

.cover-img {
  position: absolute;
  width: 100%;
  height: 100%;
  object-fit: cover;
  top: 0;
  left: 0;
  transition: transform 360ms cubic-bezier(0.215, 0.61, 0.355, 1);
}

.subject-card:hover .cover-img {
  transform: scale(1.035);
}

.cover-name {
  position: absolute;
  z-index: 2;
  left: 18px;
  right: 18px;
  bottom: 14px;
  color: #f2f7f5;
  font-size: 17px;
  font-weight: 800;
  letter-spacing: 0.02em;
  text-shadow: 0 2px 12px rgba(0, 0, 0, 0.4);
}

.subject-content {
  min-height: 140px;
  padding: 22px 20px 20px;
  flex: 1;
  display: flex;
  flex-direction: column;
}

.subject-name {
  font-size: 20px;
  font-weight: 600;
  color: var(--text-900);
  margin: 0 0 8px 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.subject-description {
  font-size: 14px;
  color: var(--text-500);
  margin: 0 0 16px 0;
  flex: 1;
  line-height: 1.6;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  text-overflow: ellipsis;
}

.subject-stats {
  display: flex;
  gap: 16px;
  padding-top: 16px;
  border-top: 1px solid var(--border-200);
}

.stat-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  color: var(--text-500);
}

.stat-item .el-icon {
  font-size: 16px;
  color: var(--text-500);
}

/* ---------- 管理学科 ---------- */
.subject-manager {
  display: grid;
  grid-template-columns: minmax(180px, 0.72fr) minmax(0, 1.6fr);
  min-height: 520px;
  border-top: 1px solid var(--border-200);
  border-bottom: 1px solid var(--border-200);
}

.manager-subject-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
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

.manager-editor {
  min-width: 0;
  padding: 24px 28px 30px;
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
  background: #0b2422;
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

/* ---------- 响应式 ---------- */
@media (max-width: 1024px) {
  .subject-home-view {
    padding: 36px 16px 48px;
  }

  .subject-cover,
  .skeleton-cover { height: 184px; }
}

@media (max-width: 768px) {
  .subject-home-view {
    min-height: auto;
    padding: 24px 16px 40px;
  }

  .view-header {
    margin-bottom: 32px;
    display: flex;
    flex-direction: column;
    align-items: center;
  }

  .view-title {
    font-size: 28px;
  }

  .view-desc {
    font-size: 14px;
  }

  .subject-cover,
  .skeleton-cover {
    height: 160px;
  }

  .subject-card,
  .subject-skeleton { min-height: 0; }

  .subject-manager {
    grid-template-columns: 1fr;
  }

  .manager-subject-list {
    max-height: 190px;
    border-right: 0;
    border-bottom: 1px solid var(--border-200);
  }

  .manager-editor {
    padding: 20px 16px 24px;
  }

  .cover-management-heading {
    flex-direction: column;
  }

}

@media (prefers-reduced-motion: reduce) {
  .subject-card,
  .cover-img { transition: none; }
  .subject-card:hover { transform: none; }
  .subject-card:hover .cover-img { transform: none; }
}
</style>
