<template>
  <div class="subject-detail-view">
    <!-- 学科横幅 -->
    <div v-if="subject" class="subject-banner" :style="bannerStyle">
      <div class="banner-overlay"></div>
      <div class="banner-content">
        <div class="banner-left">
          <h1 class="subject-title">{{ subject.name }}</h1>
          <p v-if="subject.description" class="subject-desc">{{ subject.description }}</p>
        </div>
        <div class="banner-right">
          <div class="stat-card">
            <div class="stat-value">{{ subject.questionCount }}</div>
            <div class="stat-label">题目数</div>
          </div>
          <div class="stat-card">
            <div class="stat-value">{{ subject.resourceCount }}</div>
            <div class="stat-label">资源数</div>
          </div>
        </div>
      </div>
    </div>

    <!-- 骨架屏 -->
    <div v-else class="subject-banner skeleton-banner">
      <div class="banner-content">
        <div class="banner-left">
          <el-skeleton animated>
            <template #template>
              <el-skeleton-item variant="h1" style="width: 200px; height: 36px;" />
              <el-skeleton-item variant="text" style="width: 300px; height: 20px; margin-top: 12px;" />
            </template>
          </el-skeleton>
        </div>
        <div class="banner-right">
          <el-skeleton animated>
            <template #template>
              <div style="display: flex; gap: 16px;">
                <el-skeleton-item variant="rect" style="width: 100px; height: 80px; border-radius: 12px;" />
                <el-skeleton-item variant="rect" style="width: 100px; height: 80px; border-radius: 12px;" />
              </div>
            </template>
          </el-skeleton>
        </div>
      </div>
    </div>

    <!-- 主体内容 -->
    <el-container class="detail-container">
      <!-- 侧边栏 -->
      <el-aside width="200px" class="sidebar">
        <el-menu
          :default-active="activeMenu"
          :router="true"
          class="sidebar-menu"
        >
          <el-menu-item :index="`/subjects/${subjectId}/resources`">
            <el-icon><Reading /></el-icon>
            <span>学习资源</span>
          </el-menu-item>
          <el-menu-item :index="`/subjects/${subjectId}/questions`">
            <el-icon><Document /></el-icon>
            <span>题库</span>
          </el-menu-item>
          <el-menu-item :index="`/subjects/${subjectId}/practice`">
            <el-icon><Edit /></el-icon>
            <span>随机练习</span>
          </el-menu-item>
          <el-menu-item :index="`/subjects/${subjectId}/wrong-book`">
            <el-icon><Warning /></el-icon>
            <span>错题本</span>
          </el-menu-item>
          <el-menu-item :index="`/subjects/${subjectId}/records`">
            <el-icon><Clock /></el-icon>
            <span>学习记录</span>
          </el-menu-item>
        </el-menu>
      </el-aside>

      <!-- 内容区 -->
      <el-main class="content-area">
        <router-view />
      </el-main>
    </el-container>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Reading, Document, Edit, Warning, Clock } from '@element-plus/icons-vue'
import { getSubjectDetail } from '@/api/subject'
import type { SubjectVO } from '@/api/subject'

const route = useRoute()

const subject = ref<SubjectVO | null>(null)
const loading = ref(false)

const subjectId = computed(() => Number(route.params.subjectId))
// 资源详情页（resources/:resourceId）归属「学习资源」菜单项，保持其高亮
const activeMenu = computed(() =>
  route.name === 'subject-resource-detail'
    ? `/subjects/${subjectId.value}/resources`
    : route.path,
)

// 渐变色组
const gradients = [
  'linear-gradient(135deg, #19685F 0%, #0B2422 100%)',
  'linear-gradient(135deg, #2A8074 0%, #103834 100%)',
  'linear-gradient(135deg, #14554E 0%, #0B2422 100%)',
  'linear-gradient(135deg, #1F6F5C 0%, #0E2F2B 100%)',
  'linear-gradient(135deg, #2A8074 0%, #123F39 100%)',
]

const bannerStyle = computed(() => {
  if (subject.value?.coverUrl) {
    return {
      backgroundImage: `url(${subject.value.coverUrl})`,
      backgroundSize: 'cover',
      backgroundPosition: 'center',
    }
  }
  // 根据学科ID选择渐变色
  const gradientIndex = (subject.value?.id || 0) % gradients.length
  return {
    background: gradients[gradientIndex],
  }
})

const fetchSubjectDetail = async () => {
  if (!subjectId.value || isNaN(subjectId.value)) {
    ElMessage.error('学科ID无效')
    return
  }

  loading.value = true
  try {
    subject.value = await getSubjectDetail(subjectId.value)
  } catch (error: any) {
    ElMessage.error(error.message || '获取学科详情失败')
    subject.value = null
  } finally {
    loading.value = false
  }
}

// 监听路由变化
watch(
  () => route.params.subjectId,
  (newId) => {
    if (newId) {
      fetchSubjectDetail()
    }
  },
  { immediate: true }
)

onMounted(() => {
  fetchSubjectDetail()
})
</script>

<style scoped>
.subject-detail-view {
  min-height: 100vh;
  background: var(--bg-page);
}

/* ---------- 学科横幅 ---------- */
.subject-banner {
  position: relative;
  padding: 48px 32px;
  color: white;
  overflow: hidden;
}

.banner-overlay {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.3);
  z-index: 1;
}

.banner-content {
  position: relative;
  z-index: 2;
  max-width: 1400px;
  margin: 0 auto;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 32px;
}

.banner-left {
  flex: 1;
}

.subject-title {
  font-size: 36px;
  font-weight: 700;
  margin: 0 0 12px 0;
  text-shadow: 0 2px 4px rgba(0, 0, 0, 0.2);
}

.subject-desc {
  font-size: 16px;
  margin: 0;
  opacity: 0.95;
  line-height: 1.6;
  max-width: 600px;
}

.banner-right {
  display: flex;
  gap: 16px;
}

.stat-card {
  background: rgba(255, 255, 255, 0.2);
  backdrop-filter: blur(10px);
  border: 1px solid rgba(255, 255, 255, 0.3);
  border-radius: 12px;
  padding: 20px 24px;
  text-align: center;
  min-width: 100px;
}

.stat-value {
  font-size: 32px;
  font-weight: 700;
  margin-bottom: 4px;
}

.stat-label {
  font-size: 14px;
  opacity: 0.9;
}

.skeleton-banner {
  background: linear-gradient(135deg, #e5e7eb 0%, #d1d5db 100%);
}

.skeleton-banner .banner-overlay {
  display: none;
}

/* ---------- 主体容器 ---------- */
.detail-container {
  max-width: 1400px;
  margin: 0 auto;
  background: transparent;
}

/* ---------- 侧边栏 ---------- */
.sidebar {
  background: transparent;
  border-right: 1px solid var(--border-200);
  padding: 24px 0;
  min-height: calc(100vh - 200px);
}

.sidebar-menu {
  border-right: none;
}

.sidebar-menu .el-menu-item {
  height: 48px;
  line-height: 48px;
  margin: 4px 12px;
  border-radius: 8px;
  transition: all 0.2s;
}

.sidebar-menu .el-menu-item:hover {
  background: var(--primary-50);
}

.sidebar-menu .el-menu-item.is-active {
  background: var(--primary-100);
  color: var(--primary-700);
  font-weight: 600;
}

.sidebar-menu .el-icon {
  font-size: 18px;
  margin-right: 8px;
}

/* ---------- 内容区 ---------- */
.content-area {
  padding: 24px;
  background: transparent;
  min-height: calc(100vh - 200px);
}

/* ---------- 响应式 ---------- */
@media (max-width: 1024px) {
  .banner-content {
    flex-direction: column;
    align-items: flex-start;
  }

  .banner-right {
    width: 100%;
    justify-content: flex-start;
  }

  .subject-title {
    font-size: 28px;
  }

  .subject-desc {
    font-size: 14px;
  }
}

@media (max-width: 768px) {
  .subject-banner {
    padding: 32px 16px;
  }

  .detail-container {
    flex-direction: column;
  }

  .sidebar {
    width: 100% !important;
    border-right: none;
    border-bottom: 1px solid var(--border-200);
    padding: 16px 0;
    min-height: auto;
  }

  .sidebar-menu {
    display: flex;
    overflow-x: auto;
    white-space: nowrap;
  }

  .sidebar-menu .el-menu-item {
    display: inline-flex;
    margin: 0 8px;
  }

  .content-area {
    padding: 16px;
  }

  .subject-title {
    font-size: 24px;
  }

  .stat-card {
    padding: 16px 20px;
    min-width: 80px;
  }

  .stat-value {
    font-size: 24px;
  }

  .stat-label {
    font-size: 12px;
  }
}
</style>
