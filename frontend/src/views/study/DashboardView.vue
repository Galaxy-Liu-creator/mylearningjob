<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Play } from 'lucide-vue-next'
import type { EChartsCoreOption } from 'echarts/core'
import * as questionApi from '@/api/question'
import * as reviewApi from '@/api/review'
import * as studyApi from '@/api/study'
import ActivityTimeline, { type TimelineItem } from '@/components/ActivityTimeline.vue'
import AppButton from '@/components/AppButton.vue'
import EChart from '@/components/EChart.vue'
import PathStepper, { type StepItem } from '@/components/PathStepper.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import { usePracticeStore } from '@/stores/practice'
import { usePreferenceStore } from '@/stores/preference'
import { useUserStore } from '@/stores/user'
import { greeting } from '@/utils/format'
import { cssVar } from '@/utils/theme'
import type { CategoryVO, StudyStatsVO } from '@/types/api'

const router = useRouter()
const userStore = useUserStore()
const practiceStore = usePracticeStore()
const preferenceStore = usePreferenceStore()

const stats = ref<StudyStatsVO | null>(null)
const timelineItems = ref<TimelineItem[]>([])
const recommendations = ref<CategoryVO[]>([])
const todayReviewCount = ref(0)
const upcomingDue = ref<reviewApi.DueCountVO[]>([])
const loading = ref(true)
const startingId = ref<number | null>(null)

/* ---------- 认证路径 Stepper（按学习数据推进） ---------- */
const steps = computed<StepItem[]>(() => {
  const s = stats.value
  const milestones = [
    { label: '基础起步', done: (s?.totalAnswered ?? 0) > 0 },
    { label: '章节练习', done: (s?.totalAnswered ?? 0) >= 20 },
    { label: '错题攻坚', done: (s?.totalAnswered ?? 0) >= 20 && (s?.wrongCount ?? 1) === 0 },
    { label: '模拟考试', done: (s?.totalAnswered ?? 0) >= 100 },
    { label: '认证完成', done: false },
  ]
  const firstUndone = milestones.findIndex((m) => !m.done)
  return milestones.map((m, i) => ({
    label: m.label,
    status: m.done ? 'done' : i === firstUndone ? 'current' : 'future',
  }))
})

/* ---------- 近30天迷你柱状 ---------- */
const dailyOption = computed<EChartsCoreOption>(() => {
  void preferenceStore.effectiveDark // 依赖主题：切换日/夜后按新 token 重建
  const daily = stats.value?.daily ?? []
  return {
    grid: { left: 8, right: 8, top: 18, bottom: 22 },
    tooltip: {
      trigger: 'axis',
      formatter: (params: unknown) => {
        const list = params as { axisValue: string; value: number; seriesName: string }[]
        const first = list[0]
        if (!first) return ''
        return `${first.axisValue}<br/>答题 ${first.value} 题`
      },
    },
    xAxis: {
      type: 'category',
      data: daily.map((d) => d.date.slice(5)),
      axisTick: { show: false },
      axisLine: { lineStyle: { color: cssVar('--border-200') } },
      axisLabel: { color: cssVar('--text-500'), fontSize: 10, interval: 6 },
    },
    yAxis: { type: 'value', show: false },
    series: [
      {
        name: '答题数',
        type: 'bar',
        data: daily.map((d) => d.count),
        itemStyle: { color: cssVar('--primary-600'), borderRadius: [3, 3, 0, 0] },
        barWidth: '55%',
      },
    ],
  }
})

/* ---------- 未来7日复习到期条形 ---------- */
const upcomingOption = computed<EChartsCoreOption>(() => {
  void preferenceStore.effectiveDark // 依赖主题：切换日/夜后按新 token 重建
  const due = upcomingDue.value
  return {
    grid: { left: 8, right: 8, top: 18, bottom: 22 },
    tooltip: {
      trigger: 'axis',
      formatter: (params: unknown) => {
        const list = params as { axisValue: string; value: number }[]
        const first = list[0]
        if (!first) return ''
        return `${first.axisValue}<br/>到期 ${first.value} 题`
      },
    },
    xAxis: {
      type: 'category',
      data: due.map((d, i) => (i === 0 ? '今天' : d.date.slice(5))),
      axisTick: { show: false },
      axisLine: { lineStyle: { color: cssVar('--border-200') } },
      axisLabel: { color: cssVar('--text-500'), fontSize: 10 },
    },
    yAxis: { type: 'value', show: false, minInterval: 1 },
    series: [
      {
        name: '到期卡片',
        type: 'bar',
        data: due.map((d) => d.count),
        itemStyle: { color: cssVar('--accent-500'), borderRadius: [3, 3, 0, 0] },
        barWidth: '45%',
      },
    ],
  }
})

async function load() {
  loading.value = true
  try {
    const [statsData, recordsPage, categories, todayReview, upcoming] = await Promise.all([
      studyApi.getStudyStats(),
      studyApi.getRecords(1, 5),
      questionApi.getCategories(),
      reviewApi.getTodayReview(),
      reviewApi.getUpcomingReview(7),
    ])
    stats.value = statsData
    todayReviewCount.value = todayReview.length
    upcomingDue.value = upcoming
    timelineItems.value = recordsPage.records.map((r) => ({
      time: r.createdAt,
      text:
        r.correct === null
          ? `提交了大题「${r.content.slice(0, 24)}…」`
          : `${r.correct ? '答对' : '答错'}了「${r.content.slice(0, 24)}…」`,
      tone: r.correct === null ? 'gold' : r.correct ? 'success' : 'danger',
    }))
    recommendations.value = categories.slice(0, 2)
  } catch {
    // 拦截器已 Toast
  } finally {
    loading.value = false
  }
}

async function startCategory(category: CategoryVO) {
  startingId.value = category.id
  try {
    await practiceStore.start({
      categoryId: category.id,
      count: 10,
      title: `${category.name} · 章节随机练习`,
    })
    router.push('/practice')
  } catch (error) {
    if (error instanceof Error && error.message.includes('暂无')) {
      ElMessage.warning(error.message)
    }
  } finally {
    startingId.value = null
  }
}

onMounted(load)
</script>

<template>
  <div class="dashboard">
    <header class="dash-greeting">
      <h1 class="greeting-title font-display">{{ greeting() }}，{{ userStore.displayName }}。</h1>
      <p class="greeting-sub">准备好完成今天的目标了吗？</p>
    </header>

    <SkeletonList v-if="loading" variant="row" :rows="3" />

    <template v-else>
      <div class="dash-grid">
        <div class="dash-main">
          <!-- 统计条 -->
          <div class="ea-stat-strip dash-stats">
            <div class="ea-stat-strip__item">
              <p class="ea-stat-strip__label">今日已答</p>
              <p class="ea-stat-strip__value">
                {{ stats?.todayAnswered ?? 0 }}<span class="goal-total"> / {{ preferenceStore.dailyGoal }} 题</span>
              </p>
              <p class="ea-stat-strip__sub">
                {{ (stats?.todayAnswered ?? 0) >= preferenceStore.dailyGoal ? '今日目标已达成 ✓' : '保持节奏，稳步推进' }}
              </p>
            </div>
            <div class="ea-stat-strip__item">
              <p class="ea-stat-strip__label">总正确率</p>
              <p class="ea-stat-strip__value">{{ stats?.accuracy ?? 0 }}%</p>
              <p class="ea-stat-strip__sub">累计作答 {{ stats?.totalAnswered ?? 0 }} 题</p>
            </div>
            <div class="ea-stat-strip__item">
              <p class="ea-stat-strip__label">连续打卡</p>
              <p class="ea-stat-strip__value">{{ stats?.streakDays ?? 0 }} 天</p>
              <p class="ea-stat-strip__sub">坚持是最朴素的天赋</p>
            </div>
          </div>

          <!-- 认证路径 -->
          <section class="dash-block" aria-label="高级认证路径">
            <header class="ea-section-head">
              <div class="ea-section-head__titles">
                <span class="ea-section-head__label">PATH</span>
                <h2 class="ea-section-head__title">高级认证路径</h2>
              </div>
            </header>
            <PathStepper :steps="steps" />
          </section>

          <!-- 近30天趋势 -->
          <section class="dash-block" aria-label="近30天答题趋势">
            <header class="ea-section-head">
              <div class="ea-section-head__titles">
                <span class="ea-section-head__label">TREND</span>
                <h2 class="ea-section-head__title">近 30 天答题趋势</h2>
              </div>
            </header>
            <EChart :option="dailyOption" height="180px" />
          </section>

          <!-- 未来7日复习到期 -->
          <section class="dash-block" aria-label="未来7日复习到期分布">
            <header class="ea-section-head">
              <div class="ea-section-head__titles">
                <span class="ea-section-head__label">REVIEW</span>
                <h2 class="ea-section-head__title">未来 7 日复习到期</h2>
              </div>
            </header>
            <EChart :option="upcomingOption" height="180px" />
          </section>

          <!-- 推荐练习 -->
          <section class="dash-block" aria-label="推荐练习">
            <header class="ea-section-head">
              <div class="ea-section-head__titles">
                <span class="ea-section-head__label">PRACTICE</span>
                <h2 class="ea-section-head__title">推荐练习</h2>
              </div>
            </header>
            <div class="recommend-grid">
              <article
                v-for="(rec, i) in recommendations"
                :key="rec.id"
                class="recommend-card"
                :class="i % 2 === 0 ? 'theme-a' : 'theme-b'"
              >
                <div class="recommend-content">
                  <span class="recommend-tag">{{ rec.questionCount }} 题</span>
                  <h3 class="recommend-title font-display">{{ rec.name }}</h3>
                  <p class="recommend-desc">章节随机抽题，巩固核心知识脉络。</p>
                  <button
                    type="button"
                    class="recommend-start"
                    :disabled="startingId === rec.id"
                    @click="startCategory(rec)"
                  >
                    <Play :size="14" :stroke-width="2" aria-hidden="true" />
                    {{ startingId === rec.id ? '抽题中…' : '开始练习' }}
                  </button>
                </div>
              </article>
            </div>
          </section>
        </div>

        <!-- 右侧栏 -->
        <aside class="dash-side" aria-label="最近动态">
          <section class="dash-block">
            <header class="ea-section-head">
              <div class="ea-section-head__titles">
                <span class="ea-section-head__label">ACTIVITY</span>
                <h2 class="ea-section-head__title">最近动态</h2>
              </div>
            </header>
            <ActivityTimeline v-if="timelineItems.length" :items="timelineItems" />
            <p v-else class="side-empty">还没有学习动态，去题库开始第一题吧。</p>
          </section>

          <section class="cta-card review-card" aria-label="今日复习">
            <h2 class="cta-title font-display">今日复习</h2>
            <p class="cta-desc">
              今日待复习 <strong class="review-count font-mono">{{ todayReviewCount }}</strong> 题，
              SM-2 算法已按遗忘曲线为你排好队。
            </p>
            <AppButton variant="gold" @click="router.push('/study/review')">开始复习</AppButton>
          </section>

          <section class="cta-card" aria-label="错题攻坚">
            <h2 class="cta-title font-display">错题一对一攻坚</h2>
            <p class="cta-desc">
              {{ stats?.wrongCount ?? 0 }} 道未解决错题正在等待复盘，逐题攻克才算真正掌握。
            </p>
            <AppButton variant="gold" @click="router.push('/study/wrong-book')">查看方案</AppButton>
          </section>
        </aside>
      </div>
    </template>
  </div>
</template>

<style scoped>
.dashboard { max-width: 1080px; }

.dash-greeting { margin-bottom: 28px; }

.greeting-title {
  font-size: 32px;
  font-weight: 900;
}

.greeting-sub {
  margin-top: 6px;
  font-size: 14px;
  color: var(--text-500);
}

.dash-grid {
  display: grid;
  grid-template-columns: 1fr 320px;
  gap: 24px;
  align-items: start;
}

.dash-main {
  display: flex;
  flex-direction: column;
  gap: 36px;
  min-width: 0;
}

.dash-stats { margin-bottom: 8px; }

.dash-block { min-width: 0; }

/* ---------- 推荐练习深色卡 ---------- */
.recommend-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 16px;
}

.recommend-card {
  position: relative;
  min-height: 210px;
  border-radius: var(--radius-lg);
  overflow: hidden;
  display: flex;
  align-items: flex-end;
  transition: transform var(--dur-base) var(--ease-out), box-shadow var(--dur-base) var(--ease-out);
}

.recommend-card:hover {
  transform: translateY(-3px);
  box-shadow: var(--shadow-lift);
}

.theme-a {
  background:
    repeating-linear-gradient(135deg, rgba(242, 247, 245, 0.05) 0 2px, transparent 2px 36px),
    radial-gradient(360px 240px at 80% 0%, rgba(42, 128, 116, 0.65), transparent 70%),
    linear-gradient(160deg, var(--ink-800), var(--ink-900));
}

.theme-b {
  background:
    repeating-linear-gradient(0deg, rgba(242, 247, 245, 0.04) 0 2px, transparent 2px 28px),
    radial-gradient(320px 220px at 16% 10%, rgba(201, 152, 69, 0.32), transparent 70%),
    linear-gradient(200deg, #123F39, var(--ink-900));
}

.recommend-content {
  padding: 20px;
  color: var(--on-dark);
  width: 100%;
}

.recommend-tag {
  display: inline-flex;
  height: 22px;
  align-items: center;
  padding: 0 10px;
  border-radius: 999px;
  background: rgba(242, 247, 245, 0.14);
  font-size: 12px;
  margin-bottom: 10px;
}

.recommend-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--on-dark);
}

.recommend-desc {
  margin: 8px 0 14px;
  font-size: 13px;
  color: var(--on-dark-muted);
}

.recommend-start {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 16px;
  border-radius: var(--radius-sm);
  border: 1px solid rgba(242, 247, 245, 0.4);
  color: var(--on-dark);
  font-size: 13px;
  font-weight: 500;
  transition: all var(--dur-fast) var(--ease-out);
}

.recommend-start:hover:not(:disabled) {
  background: rgba(242, 247, 245, 0.1);
  border-color: rgba(242, 247, 245, 0.85);
}

.recommend-start:disabled { opacity: 0.6; cursor: wait; }

/* ---------- 右侧栏 ---------- */
.dash-side {
  display: flex;
  flex-direction: column;
  gap: 36px;
}

.side-empty {
  font-size: 14px;
  color: var(--text-500);
}

.cta-card {
  background:
    radial-gradient(280px 200px at 85% 0%, rgba(201, 152, 69, 0.25), transparent 70%),
    var(--ink-800);
  border-radius: var(--radius-lg);
  padding: 24px;
  color: var(--on-dark);
}

.cta-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--on-dark);
  margin-bottom: 10px;
}

.cta-desc {
  font-size: 14px;
  line-height: 24px;
  color: var(--on-dark-muted);
  margin-bottom: 18px;
}

/* 今日复习 CTA：主色底与错题攻坚卡区分 */
.review-card {
  background:
    radial-gradient(280px 200px at 85% 0%, rgba(42, 128, 116, 0.4), transparent 70%),
    var(--ink-900);
}

.review-count {
  font-size: 20px;
  color: var(--accent-500);
}

/* ---------- 响应式 ---------- */
@media (max-width: 1280px) {
  .dash-grid { grid-template-columns: 1fr; }
}

@media (max-width: 768px) {
  .recommend-grid { grid-template-columns: 1fr; }
  .greeting-title { font-size: 26px; }
}
.goal-total {
  font-size: 14px;
  font-weight: 500;
  color: var(--text-500);
}
</style>
