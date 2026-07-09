<template>
  <div class="subject-resources-view">
    <div class="view-header">
      <div class="header-titles">
        <h2 class="view-title">学习资源</h2>
        <p class="view-desc">浏览和学习本学科的相关资源</p>
      </div>
      <div class="header-aside">
        <dl v-if="subjectInfo" class="subject-stats">
          <div class="stat">
            <dt class="stat-label">题目数</dt>
            <dd class="stat-value">{{ subjectInfo.questionCount }}</dd>
          </div>
          <div class="stat">
            <dt class="stat-label">资源数</dt>
            <dd class="stat-value">{{ subjectInfo.resourceCount }}</dd>
          </div>
        </dl>
        <el-button
          type="primary"
          @click="handleGoToImport"
        >
          上传资料
        </el-button>
      </div>
    </div>

    <!-- 加载骨架屏 -->
    <div v-if="loading" class="resource-list">
      <el-skeleton
        v-for="i in 3"
        :key="i"
        animated
        class="resource-skeleton"
      >
        <template #template>
          <div class="skeleton-card">
            <div class="skeleton-left">
              <el-skeleton-item variant="image" style="width: 60px; height: 60px" />
            </div>
            <div class="skeleton-middle">
              <el-skeleton-item variant="h3" style="width: 200px" />
              <el-skeleton-item variant="text" style="width: 100%; margin-top: 12px" />
              <el-skeleton-item variant="text" style="width: 80%; margin-top: 8px" />
              <el-skeleton-item variant="text" style="width: 150px; margin-top: 12px" />
            </div>
            <div class="skeleton-right">
              <el-skeleton-item variant="button" style="width: 100px; height: 36px" />
            </div>
          </div>
        </template>
      </el-skeleton>
    </div>

    <!-- 资源列表 -->
    <div v-else-if="resources.length > 0" class="resource-list">
      <el-card
        v-for="resource in resources"
        :key="resource.id"
        class="resource-card"
        shadow="never"
        @mouseenter="hoveredId = resource.id"
        @mouseleave="hoveredId = null"
      >
        <div class="card-content">
          <!-- 左侧图标 -->
          <div class="card-icon">
            <el-icon :size="32">
              <Document />
            </el-icon>
          </div>

          <!-- 中间内容 -->
          <div class="card-middle">
            <h3 class="card-title">{{ resource.title }}</h3>
            <p v-if="resource.summary" class="card-summary">
              {{ resource.summary }}
            </p>
            <div class="card-meta">
              <span class="meta-item">
                <el-icon><Clock /></el-icon>
                {{ formatDate(resource.createdAt) }}
              </span>
              <span class="meta-item">
                <el-icon><Grid /></el-icon>
                {{ resource.blocks.length }} 个知识板块
              </span>
            </div>
          </div>

          <!-- 右侧按钮 -->
          <div class="card-action">
            <el-button
              type="primary"
              @click="handleViewDetail(resource.id)"
            >
              查看详情
            </el-button>
          </div>
        </div>
      </el-card>
    </div>

    <!-- 空状态 -->
    <el-empty
      v-else
      description="暂无学习资源"
      :image-size="120"
    >
      <template #description>
        <p class="empty-text">该学科下还没有学习资源</p>
      </template>
      <el-button
        type="primary"
        @click="handleGoToImport"
      >
        去上传资料
      </el-button>
    </el-empty>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, inject, type Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Document, Clock, Grid } from '@element-plus/icons-vue'
import { getResourcesBySubject } from '@/api/resource'
import type { ResourceVO } from '@/api/resource'
import type { SubjectVO } from '@/api/subject'

const route = useRoute()
const router = useRouter()

// 由 SubjectDetailView 下发的学科信息（题目数/资源数），在标题旁展示
const subjectInfo = inject<Ref<SubjectVO | null>>('subjectInfo', ref<SubjectVO | null>(null))

const subjectId = computed(() => Number(route.params.subjectId))

const loading = ref(false)
const resources = ref<ResourceVO[]>([])
const hoveredId = ref<number | null>(null)

onMounted(async () => {
  await loadResources()
})

const loadResources = async () => {
  try {
    loading.value = true
    resources.value = await getResourcesBySubject(subjectId.value)
  } catch (error) {
    ElMessage.error('加载资源失败')
    console.error('Failed to load resources:', error)
  } finally {
    loading.value = false
  }
}

const handleViewDetail = (id: number) => {
  router.push(`/subjects/${subjectId.value}/resources/${id}`)
}

const handleGoToImport = () => {
  router.push({
    path: '/import/upload',
    query: { subjectId: String(subjectId.value), importType: 'LEARNING_RESOURCE' },
  })
}

const formatDate = (dateStr: string) => {
  // 后端日期为 "yyyy-MM-dd HH:mm:ss"，空格分隔符换成 T 保证各浏览器可解析
  const date = new Date(dateStr.replace(' ', 'T'))
  const now = new Date()
  const diff = now.getTime() - date.getTime()
  const days = Math.floor(diff / (1000 * 60 * 60 * 24))

  if (days === 0) {
    return '今天'
  } else if (days === 1) {
    return '昨天'
  } else if (days < 7) {
    return `${days} 天前`
  } else if (days < 30) {
    return `${Math.floor(days / 7)} 周前`
  } else {
    return date.toLocaleDateString('zh-CN', {
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
    })
  }
}
</script>

<style scoped>
.subject-resources-view {
  background: transparent;
  padding: 8px 0 0;
  min-height: 400px;
}

.view-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 24px;
  flex-wrap: wrap;
  padding-bottom: 16px;
  margin-bottom: 28px;
  border-bottom: 1px solid var(--border-200);
}

.header-titles { min-width: 0; }

.view-title {
  font-family: var(--font-display);
  font-size: 24px;
  font-weight: 700;
  color: var(--text-900);
  margin: 0 0 6px 0;
}

.view-desc {
  font-size: 14px;
  color: var(--text-500);
  margin: 0;
}

/* 标题旁的学科统计（去卡片：衬线数字 + 细竖线分隔） */
.header-aside {
  display: flex;
  align-items: flex-end;
  gap: 20px;
  flex-shrink: 0;
}

.subject-stats {
  display: flex;
  align-items: stretch;
  gap: 24px;
  margin: 0;
}

.subject-stats .stat {
  display: flex;
  flex-direction: column-reverse;
  align-items: flex-start;
  gap: 2px;
  padding-left: 24px;
  border-left: 1px solid var(--border-200);
}

.subject-stats .stat:first-child {
  padding-left: 0;
  border-left: none;
}

.subject-stats .stat-value {
  font-family: var(--font-display);
  font-size: 28px;
  line-height: 1.1;
  font-weight: 700;
  color: var(--text-900);
  margin: 0;
}

.subject-stats .stat-label {
  font-size: 12px;
  color: var(--text-500);
}

/* 资源列表 */
.resource-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.resource-card {
  border: none;
  border-bottom: 1px solid var(--border-200);
  border-radius: 0;
  transition: all 0.3s ease;
  cursor: pointer;
  background: transparent;
}

.resource-card:last-child {
  border-bottom: none;
}

.resource-card:hover {
  transform: translateY(-2px);
}

.resource-card :deep(.el-card__body) {
  padding: 24px;
}

.card-content {
  display: flex;
  align-items: center;
  gap: 20px;
}

/* 左侧图标 */
.card-icon {
  flex-shrink: 0;
  width: 60px;
  height: 60px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, var(--primary-500), var(--ink-800));
  border-radius: 12px;
}

.card-icon .el-icon {
  color: white !important;
}

/* 中间内容 */
.card-middle {
  flex: 1;
  min-width: 0;
}

.card-title {
  font-size: 18px;
  font-weight: 600;
  color: var(--text-900);
  margin: 0 0 8px 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.card-summary {
  font-size: 14px;
  color: var(--text-500);
  line-height: 1.6;
  margin: 0 0 12px 0;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  text-overflow: ellipsis;
}

.card-meta {
  display: flex;
  align-items: center;
  gap: 20px;
  flex-wrap: wrap;
}

.meta-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-500);
}

.meta-item .el-icon {
  font-size: 14px;
}

/* 右侧按钮 */
.card-action {
  flex-shrink: 0;
}

.card-action .el-button {
  min-width: 100px;
}

/* 骨架屏 */
.resource-skeleton {
  padding: 24px 0;
  border-bottom: 1px solid var(--border-200);
  background: transparent;
}

.skeleton-card {
  display: flex;
  align-items: center;
  gap: 20px;
}

.skeleton-left {
  flex-shrink: 0;
}

.skeleton-middle {
  flex: 1;
}

.skeleton-right {
  flex-shrink: 0;
}

/* 空状态 */
.empty-text {
  font-size: 14px;
  color: var(--text-500);
  margin: 8px 0 16px 0;
}

/* 响应式设计 */
@media (max-width: 768px) {
  .view-header {
    flex-direction: column;
    align-items: flex-start;
    gap: 16px;
  }

  .card-content {
    flex-direction: column;
    align-items: flex-start;
    gap: 16px;
  }

  .card-icon {
    width: 50px;
    height: 50px;
  }

  .card-icon .el-icon {
    font-size: 24px !important;
  }

  .card-action {
    width: 100%;
  }

  .card-action .el-button {
    width: 100%;
  }

  .card-meta {
    gap: 12px;
  }

  .skeleton-card {
    flex-direction: column;
    align-items: flex-start;
  }

  .skeleton-right {
    width: 100%;
  }
}

@media (max-width: 480px) {
  .view-title {
    font-size: 20px;
  }

  .card-title {
    font-size: 16px;
  }

  .card-summary {
    font-size: 13px;
  }

  .resource-card :deep(.el-card__body) {
    padding: 16px;
  }
}
</style>
