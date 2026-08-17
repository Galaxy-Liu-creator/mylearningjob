<template>
  <div class="subject-detail-view">
    <!-- 学科横幅 -->
    <div v-if="subject" class="subject-banner" :style="bannerStyle">
      <img
        :src="bannerCoverUrl"
        alt=""
        aria-hidden="true"
        class="banner-image"
        @error="handleCoverError"
      />
      <div class="banner-overlay" aria-hidden="true"></div>
      <div class="banner-content">
        <div class="banner-left">
          <p class="banner-kicker">
            <span>学科中心</span>
            <span aria-hidden="true">/</span>
            <span>{{ subjectVisual.label }}</span>
          </p>
          <h1 class="subject-title font-display">{{ subject.name }}</h1>
          <p v-if="subject.description" class="subject-desc">{{ subject.description }}</p>
        </div>
        <span class="banner-mark font-display" aria-hidden="true">{{ subject.name.charAt(0) }}</span>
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
import { GENERAL_SUBJECT_COVER, resolveSubjectVisual } from '@/utils/subjectVisual'

const route = useRoute()

const subject = ref<SubjectVO | null>(null)
const loading = ref(false)
const coverLoadFailed = ref(false)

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

const subjectVisual = computed(() =>
  subject.value
    ? resolveSubjectVisual(subject.value)
    : { coverUrl: GENERAL_SUBJECT_COVER, accent: '#9bd6cc', label: 'SUBJECT' },
)

const bannerCoverUrl = computed(() =>
  coverLoadFailed.value ? GENERAL_SUBJECT_COVER : subjectVisual.value.coverUrl,
)

const bannerStyle = computed(() => {
  return {
    '--subject-accent': subjectVisual.value.accent,
  }
})

const handleCoverError = () => {
  coverLoadFailed.value = true
}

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
      coverLoadFailed.value = false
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
  display: flex;
  align-items: center;
  min-height: 196px;
  color: white;
  overflow: hidden;
  isolation: isolate;
  background: #0b2422;
  border-bottom: 1px solid color-mix(in srgb, var(--subject-accent) 30%, transparent);
}

.banner-image {
  position: absolute;
  inset: 0;
  z-index: -3;
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: center;
  transform: scale(1.015);
}

.banner-overlay {
  position: absolute;
  inset: 0;
  z-index: -2;
  background:
    linear-gradient(90deg, rgba(5, 21, 20, 0.96) 0%, rgba(5, 21, 20, 0.82) 42%, rgba(5, 21, 20, 0.24) 76%, rgba(5, 21, 20, 0.12) 100%),
    linear-gradient(180deg, rgba(0, 0, 0, 0.08), rgba(0, 0, 0, 0.32));
}

.subject-banner::after {
  content: '';
  position: absolute;
  inset: 0;
  z-index: -1;
  pointer-events: none;
  opacity: 0.22;
  background-image: radial-gradient(rgba(255, 255, 255, 0.22) 0.6px, transparent 0.6px);
  background-size: 5px 5px;
  mask-image: linear-gradient(90deg, rgba(0, 0, 0, 0.5), transparent 68%);
}

.banner-content {
  position: relative;
  z-index: 1;
  width: 100%;
  max-width: 1400px;
  margin: 0 auto;
  padding: 32px 40px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 32px;
}

.banner-left {
  flex: 1;
  min-width: 0;
}

.banner-kicker {
  display: flex;
  align-items: center;
  gap: 9px;
  margin: 0 0 12px;
  color: var(--subject-accent);
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.14em;
  text-transform: uppercase;
}

.subject-title {
  font-size: clamp(30px, 3vw, 40px);
  line-height: 1.2;
  font-weight: 900;
  letter-spacing: 0.02em;
  margin: 0 0 9px;
  color: #f2f7f5;
  text-shadow: 0 2px 18px rgba(0, 0, 0, 0.28);
}

.subject-desc {
  font-size: 14px;
  margin: 0;
  color: rgba(226, 240, 236, 0.76);
  line-height: 1.65;
  max-width: 680px;
}

.banner-mark {
  flex: 0 0 auto;
  padding-right: 10px;
  color: transparent;
  -webkit-text-stroke: 1px color-mix(in srgb, var(--subject-accent) 46%, transparent);
  font-size: 92px;
  font-weight: 900;
  line-height: 1;
  opacity: 0.54;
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
  .banner-content { padding-inline: 28px; }
  .banner-mark { font-size: 72px; }
}

@media (max-width: 768px) {
  .subject-banner {
    min-height: 142px;
  }

  .banner-content {
    padding: 22px 18px;
  }

  .banner-kicker {
    margin-bottom: 8px;
    font-size: 9px;
  }

  .subject-title {
    font-size: 26px;
    margin-bottom: 5px;
  }

  .subject-desc {
    max-width: calc(100vw - 82px);
    font-size: 12px;
    line-height: 1.5;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .banner-mark {
    padding-right: 0;
    font-size: 54px;
    opacity: 0.42;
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

}

@media (prefers-reduced-motion: reduce) {
  .banner-image { transform: none; }
}
</style>
