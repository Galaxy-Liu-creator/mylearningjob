<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Document, Reading } from '@element-plus/icons-vue'
import { getSubjects } from '@/api/subject'
import type { SubjectVO } from '@/api/subject'
import { GENERAL_SUBJECT_COVER, resolveSubjectVisual } from '@/utils/subjectVisual'

const router = useRouter()
const loading = ref(false)
const subjects = ref<SubjectVO[]>([])
const failedCoverIds = ref<Set<number>>(new Set())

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
    // 过滤启用的学科并按排序字段排序
    subjects.value = data.filter(s => s.status === 1).sort((a, b) => a.sort - b.sort)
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
    </header>

    <!-- 加载状态 -->
    <el-row v-if="loading" :gutter="24">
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
    <el-row v-else-if="subjects.length > 0" :gutter="24">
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
  </div>
</template>

<style scoped>
.subject-home-view {
  max-width: 1400px;
  margin: 0 auto;
  padding: 32px 24px;
}

/* ---------- 页头 ---------- */
.view-header {
  text-align: center;
  margin-bottom: 48px;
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

/* ---------- 骨架屏 ---------- */
.subject-skeleton {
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
  height: 160px;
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
  padding-bottom: 24px;
  margin-bottom: 24px;
  height: 100%;
  display: flex;
  flex-direction: column;
}

.subject-card:hover {
  transform: translateY(-4px);
}

.subject-cover {
  height: 160px;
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
  padding: 20px;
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

/* ---------- 响应式 ---------- */
@media (max-width: 1024px) {
  .subject-home-view {
    padding: 24px 16px;
  }
}

@media (max-width: 768px) {
  .subject-home-view {
    padding: 16px;
  }

  .view-header {
    margin-bottom: 32px;
  }

  .view-title {
    font-size: 28px;
  }

  .view-desc {
    font-size: 14px;
  }

  .subject-cover {
    height: 140px;
  }

}

@media (prefers-reduced-motion: reduce) {
  .subject-card,
  .cover-img { transition: none; }
  .subject-card:hover { transform: none; }
  .subject-card:hover .cover-img { transform: none; }
}
</style>
