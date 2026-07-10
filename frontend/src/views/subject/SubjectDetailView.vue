<template>
  <div class="subject-detail-view">
    <!-- 学科横幅 -->
    <div v-if="subject" class="subject-banner" :style="bannerStyle">
      <!-- 有封面图时，学科名/简介已绘制在图内，不再叠加文字，避免与图中文案重叠 -->
      <div v-if="!hasCover" class="banner-overlay"></div>
      <div class="banner-content">
        <!-- 有封面图时学科名/简介已绘制在图内；无封面时展示文字。统计数据已移至内容区标题旁 -->
        <div v-if="!hasCover" class="banner-left">
          <h1 class="subject-title">{{ subject.name }}</h1>
          <p v-if="subject.description" class="subject-desc">{{ subject.description }}</p>
        </div>
      </div>
    </div>

    <!-- 骨架屏 -->
    <div v-else class="subject-banner skeleton-banner">
      <div class="banner-content">
        <div class="banner-left">
          <el-skeleton animated>
            <template #template>
              <el-skeleton-item variant="h1" style="width: 280px; height: 40px;" />
              <el-skeleton-item variant="text" style="width: 360px; height: 20px; margin-top: 12px;" />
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
          <el-menu-item :index="`/subjects/${subjectId}/assistant`">
            <el-icon><ChatDotRound /></el-icon>
            <span>AI 助教</span>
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
import { ref, computed, onMounted, watch, provide } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Reading, Document, Edit, Warning, Clock, ChatDotRound } from '@element-plus/icons-vue'
import { getSubjectDetail } from '@/api/subject'
import type { SubjectVO } from '@/api/subject'

const route = useRoute()

const subject = ref<SubjectVO | null>(null)
const loading = ref(false)

// 向子视图（学习资源/题库等）下发学科信息，供其在内容区标题旁展示题目数/资源数
provide('subjectInfo', subject)

const subjectId = computed(() => Number(route.params.subjectId))
// 资源详情页归「学习资源」菜单项；套题浏览页归「题库」菜单项，保持其高亮
const activeMenu = computed(() => {
  if (route.name === 'subject-resource-detail') {
    return `/subjects/${subjectId.value}/resources`
  }
  if (route.name === 'subject-set-browse') {
    return `/subjects/${subjectId.value}/questions`
  }
  return route.path
})

// 渐变色组
const gradients = [
  'linear-gradient(135deg, #19685F 0%, #0B2422 100%)',
  'linear-gradient(135deg, #2A8074 0%, #103834 100%)',
  'linear-gradient(135deg, #14554E 0%, #0B2422 100%)',
  'linear-gradient(135deg, #1F6F5C 0%, #0E2F2B 100%)',
  'linear-gradient(135deg, #2A8074 0%, #123F39 100%)',
]

// 是否有封面图：有则横幅以图为主、不再叠加学科名/简介（图内已含），无则回退渐变 + 文字
const hasCover = computed(() => !!subject.value?.coverUrl)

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
  /* 垂直居中横幅内容，配合 min-height 让封面图文字稳定落在可见的中段，不被裁切 */
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-height: 260px;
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

.skeleton-banner {
  background: linear-gradient(135deg, var(--primary-50) 0%, var(--primary-100) 100%);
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

  .subject-title {
    font-size: 28px;
  }

  .subject-desc {
    font-size: 14px;
  }
}

@media (max-width: 768px) {
  .subject-banner {
    min-height: auto;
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
}
</style>
