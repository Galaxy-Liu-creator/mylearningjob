<template>
  <div class="resource-detail">
    <!-- 加载骨架屏 -->
    <el-skeleton v-if="loading" :rows="10" animated />

    <!-- 资源详情内容 -->
    <template v-else-if="resource">
      <!-- 顶部卡片 -->
      <el-card class="header-card" shadow="hover">
        <div class="header-content">
          <div class="title-section">
            <h1 class="title">{{ resource.title }}</h1>
            <div class="meta-info">
              <el-tag type="info" size="small">
                <el-icon><Calendar /></el-icon>
                {{ formatDate(resource.createdAt) }}
              </el-tag>
              <el-tag type="success" size="small">
                <el-icon><Collection /></el-icon>
                {{ resource.blocks.length }} 个知识板块
              </el-tag>
              <el-tag v-if="resource.status" :type="getStatusType(resource.status)" size="small">
                {{ resource.status }}
              </el-tag>
            </div>
          </div>
          <div class="action-section">
            <el-button v-if="resource.canEdit" :icon="EditPen" @click="openEdit">编辑信息</el-button>
            <el-button
              v-if="resource.canDownloadSource && resource.sourceStoredFileId"
              type="primary"
              :icon="Download"
              @click="handleDownload"
            >
              下载原文件
            </el-button>
          </div>
        </div>

        <!-- 资源摘要 -->
        <div v-if="resource.summary" class="summary-box">
          <div class="summary-title">
            <el-icon><Document /></el-icon>
            <span>资源摘要</span>
          </div>
          <p class="summary-content">{{ resource.summary }}</p>
        </div>
      </el-card>

      <!-- 知识板块区域 -->
      <el-card class="blocks-card" shadow="hover">
        <template #header>
          <div class="blocks-header">
            <h2 class="blocks-title">
              <el-icon><Reading /></el-icon>
              知识板块
            </h2>
            <el-button text @click="toggleAllPanels">
              {{ allExpanded ? '全部收起' : '全部展开' }}
            </el-button>
          </div>
        </template>

        <el-collapse v-model="activeNames" class="blocks-collapse">
          <el-collapse-item
            v-for="block in sortedBlocks"
            :key="block.id"
            :name="block.id"
            class="block-item"
          >
            <template #title>
              <div class="block-title-wrapper">
                <span class="block-title">{{ block.title }}</span>
                <el-tag v-if="block.pageRange" type="primary" size="small" class="page-tag">
                  {{ block.pageRange }}
                </el-tag>
              </div>
            </template>

            <!-- 板块摘要 -->
            <div v-if="block.summary" class="block-summary">
              <div class="section-label">
                <el-icon><Memo /></el-icon>
                摘要
              </div>
              <p class="summary-text">{{ block.summary }}</p>
            </div>

            <!-- 关键点 -->
            <div v-if="block.keyPoints && block.keyPoints.length > 0" class="block-section">
              <div class="section-label">
                <el-icon><Star /></el-icon>
                关键点
              </div>
              <div class="key-points-list">
                <div v-for="(point, index) in block.keyPoints" :key="index" class="key-point-item">
                  <span class="key-point-dot"></span>
                  <span class="key-point-text">{{ point }}</span>
                </div>
              </div>
            </div>

            <!-- 示例 -->
            <div v-if="block.examples && block.examples.length > 0" class="block-section">
              <div class="section-label">
                <el-icon><Promotion /></el-icon>
                示例
              </div>
              <div class="examples-list">
                <div v-for="(example, index) in block.examples" :key="index" class="example-item">
                  <span class="example-arrow">→</span>
                  <span class="example-text">{{ example }}</span>
                </div>
              </div>
            </div>
          </el-collapse-item>
        </el-collapse>
      </el-card>

      <!-- 返回顶部按钮 -->
      <el-backtop :right="40" :bottom="40" />

      <!-- 编辑资源信息弹窗 -->
      <el-dialog v-model="editVisible" title="编辑资源信息" width="520px">
        <el-form label-width="72px">
          <el-form-item label="标题" required>
            <el-input v-model="editForm.title" maxlength="255" show-word-limit placeholder="资源标题" />
          </el-form-item>
          <el-form-item label="摘要">
            <el-input
              v-model="editForm.summary"
              type="textarea"
              :rows="4"
              maxlength="2000"
              show-word-limit
              placeholder="资源摘要（可留空）"
            />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="editVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="saveEdit">保存</el-button>
        </template>
      </el-dialog>
    </template>

    <!-- 空状态 -->
    <el-empty v-else description="资源不存在或已被删除" />
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, reactive } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  Calendar,
  Collection,
  Document,
  Reading,
  Memo,
  Star,
  Promotion,
  Download,
  EditPen
} from '@element-plus/icons-vue'
import { downloadResourceSource, getResourceDetail, updateResource } from '@/api/resource'
import type { ResourceVO, ResourceBlockVO } from '@/api/resource'
import { saveBlobResponse } from '@/utils/request'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const resource = ref<ResourceVO | null>(null)
const activeNames = ref<number[]>([])
const allExpanded = ref(true)

const resourceId = computed(() => Number(route.params.resourceId))

const sortedBlocks = computed(() => {
  if (!resource.value?.blocks) return []
  return [...resource.value.blocks].sort((a, b) => a.sort - b.sort)
})

onMounted(async () => {
  await loadResource()
})

const loadResource = async () => {
  try {
    loading.value = true
    resource.value = await getResourceDetail(resourceId.value)

    // 默认展开所有面板
    if (resource.value?.blocks) {
      activeNames.value = resource.value.blocks.map(block => block.id)
      allExpanded.value = true
    }
  } catch (error: any) {
    ElMessage.error(error.message || '加载资源详情失败')
    // 如果资源不存在，可以选择返回列表页
    if (error.code === 404) {
      setTimeout(() => {
        router.back()
      }, 1500)
    }
  } finally {
    loading.value = false
  }
}

const toggleAllPanels = () => {
  if (allExpanded.value) {
    activeNames.value = []
    allExpanded.value = false
  } else {
    if (resource.value?.blocks) {
      activeNames.value = resource.value.blocks.map(block => block.id)
      allExpanded.value = true
    }
  }
}

const handleDownload = async () => {
  if (resource.value?.canDownloadSource && resource.value.sourceStoredFileId) {
    const response = await downloadResourceSource(resource.value.sourceStoredFileId)
    saveBlobResponse(response, `${resource.value.title}.bin`)
    ElMessage.success('开始下载原文件')
  }
}

// ---- 编辑资源信息 ----

const editVisible = ref(false)
const saving = ref(false)
const editForm = reactive({ title: '', summary: '' })

const openEdit = () => {
  if (!resource.value?.canEdit) return
  editForm.title = resource.value.title
  editForm.summary = resource.value.summary ?? ''
  editVisible.value = true
}

const saveEdit = async () => {
  if (!resource.value?.canEdit) return
  if (!editForm.title.trim()) {
    ElMessage.warning('资源标题不能为空')
    return
  }
  saving.value = true
  try {
    resource.value = await updateResource(resource.value.id, {
      title: editForm.title.trim(),
      summary: editForm.summary.trim() || undefined,
    })
    editVisible.value = false
    ElMessage.success('资源信息已更新')
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

const formatDate = (dateStr: string) => {
  // 后端日期为 "yyyy-MM-dd HH:mm:ss"，空格分隔符换成 T 保证各浏览器可解析
  const date = new Date(dateStr.replace(' ', 'T'))
  return date.toLocaleDateString('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  })
}

const getStatusType = (status: string): 'success' | 'warning' | 'info' | 'danger' => {
  const statusMap: Record<string, 'success' | 'warning' | 'info' | 'danger'> = {
    '已发布': 'success',
    '草稿': 'info',
    '处理中': 'warning',
    '失败': 'danger'
  }
  return statusMap[status] || 'info'
}
</script>

<style scoped>
/* 去卡片化：移除两个 el-card 的浮层外观，改用统一背景 + 细线分隔 */
.resource-detail :deep(.el-card) {
  border: none;
  box-shadow: none;
  background: transparent;
  border-radius: 0;
}

.resource-detail :deep(.el-card__header) {
  padding: 0 0 16px;
  border-bottom: 1px solid var(--border-200);
}

.resource-detail :deep(.el-card__body) {
  padding: 24px 0 0;
}

.header-card,
.blocks-card {
  margin-bottom: 44px;
}

.resource-detail {
  max-width: 1000px;
  margin: 0 auto;
  padding: 24px;
  background: var(--bg-page);
  min-height: 100vh;
}

/* 顶部卡片 */
.header-card :deep(.el-card__body) {
  padding: 24px 0 0;
}

.header-content {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 24px;
}

.title-section {
  flex: 1;
}

.title {
  font-size: 24px;
  font-weight: 600;
  color: var(--text-900);
  font-family: var(--font-display);
  margin: 0 0 16px 0;
  line-height: 1.4;
}

.meta-info {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}

.meta-info .el-tag {
  display: flex;
  align-items: center;
  gap: 4px;
}

.action-section {
  flex-shrink: 0;
}

/* 摘要框 */
.summary-box {
  background: var(--primary-50);
  border-left: 4px solid var(--primary-600);
  padding: 16px;
  margin-top: 24px;
  border-radius: 4px;
}

.summary-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
  color: var(--primary-700);
  margin-bottom: 12px;
  font-size: 14px;
}

.summary-content {
  color: var(--text-700);
  line-height: 1.7;
  margin: 0;
  font-size: 16px;
}

/* 知识板块卡片 */
.blocks-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.blocks-title {
  font-size: 18px;
  font-weight: 600;
  color: var(--text-900);
  margin: 0;
  display: flex;
  align-items: center;
  gap: 8px;
}

/* 折叠面板 */
.blocks-collapse {
  border: none;
}

.block-item {
  margin-bottom: 16px;
  border: 1px solid var(--border-200);
  border-radius: 8px;
  overflow: hidden;
}

.block-item:last-child {
  margin-bottom: 0;
}

.block-item :deep(.el-collapse-item__header) {
  background: var(--primary-50);
  padding: 16px 20px;
  border: none;
  font-size: 16px;
}

.block-item :deep(.el-collapse-item__wrap) {
  border: none;
}

.block-item :deep(.el-collapse-item__content) {
  padding: 20px;
  background: transparent;
}

.block-title-wrapper {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
  padding-right: 16px;
}

.block-title {
  font-size: 18px;
  font-weight: 600;
  color: var(--text-900);
}

.page-tag {
  background: var(--primary-100) !important;
  color: var(--primary-700) !important;
  border: 1px solid var(--primary-100);
}

/* 板块摘要 */
.block-summary {
  background: var(--primary-50);
  padding: 16px;
  border-radius: 6px;
  margin-bottom: 20px;
}

.section-label {
  display: flex;
  align-items: center;
  gap: 6px;
  font-weight: 600;
  color: var(--text-700);
  margin-bottom: 12px;
  font-size: 14px;
}

.summary-text {
  color: var(--text-500);
  line-height: 1.7;
  margin: 0;
}

/* 区块通用 */
.block-section {
  margin-bottom: 20px;
}

.block-section:last-child {
  margin-bottom: 0;
}

/* 关键点列表 */
.key-points-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.key-point-item {
  display: flex;
  align-items: flex-start;
}

.key-point-dot {
  width: 8px;
  height: 8px;
  background: var(--primary-500);
  border-radius: 50%;
  margin-right: 12px;
  margin-top: 6px;
  flex-shrink: 0;
}

.key-point-text {
  flex: 1;
  color: var(--text-900);
  line-height: 1.6;
  font-size: 15px;
}

/* 示例列表 */
.examples-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.example-item {
  display: flex;
  align-items: flex-start;
  padding: 12px;
  background: var(--accent-100);
  border-radius: 6px;
  border-left: 3px solid var(--accent-500);
}

.example-arrow {
  color: var(--accent-500);
  margin-right: 8px;
  font-weight: bold;
  font-size: 16px;
  flex-shrink: 0;
}

.example-text {
  flex: 1;
  color: #7A5618;
  line-height: 1.6;
  font-size: 14px;
}

/* 响应式设计 */
@media (max-width: 768px) {
  .resource-detail {
    padding: 16px;
  }

  .header-card :deep(.el-card__body) {
    padding: 24px 0 0;
  }

  .header-content {
    flex-direction: column;
  }

  .title {
    font-size: 20px;
  }

  .block-title {
    font-size: 16px;
  }

  .block-title-wrapper {
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
  }
}

/* 空状态 */
.el-empty {
  padding: 60px 0;
}
</style>
