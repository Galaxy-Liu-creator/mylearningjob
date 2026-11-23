<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowRight, BookOpen, CalendarDays, CircleX, Clock3, FileText, History, ListChecks, Target } from 'lucide-vue-next'
import type { EChartsCoreOption } from 'echarts/core'
import * as questionApi from '@/api/question'
import * as reviewApi from '@/api/review'
import * as studyApi from '@/api/study'
import EChart from '@/components/EChart.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import StudyCalendar from '@/components/StudyCalendar.vue'
import { usePracticeStore } from '@/stores/practice'
import { usePreferenceStore } from '@/stores/preference'
import { cssVar } from '@/utils/theme'
import type { CategoryVO, ResourceReadSummaryVO, StudyRecordVO, StudyStatsVO } from '@/types/api'

const router = useRouter()
const practiceStore = usePracticeStore()
const preferences = usePreferenceStore()
interface RecentActivityItem {
  key: string
  kind: 'question' | 'resource'
  title: string
  to: string
  timestamp: string
  statusText: string
  statusTone: 'correct' | 'wrong' | 'pending' | 'reading'
  metaText: string
  questionId?: number
  resourceId?: number
}

const stats = ref<StudyStatsVO | null>(null)
const recentRecords = ref<StudyRecordVO[]>([])
const recentResourceReads = ref<ResourceReadSummaryVO[]>([])
const recommendations = ref<CategoryVO[]>([])
const todayReviewCount = ref<number | null>(null)
const upcomingDue = ref<reviewApi.DueCountVO[]>([])
const loading = ref(true)
const errors = ref<string[]>([])
const startingId = ref<number | null>(null)
const period = ref<7 | 30>(7)
const reducedMotion = ref(window.matchMedia('(prefers-reduced-motion: reduce)').matches)
const motionQuery = window.matchMedia('(prefers-reduced-motion: reduce)')
const updateMotion = (event: MediaQueryListEvent) => { reducedMotion.value = event.matches }
const now = ref(new Date())
let dateTimer: ReturnType<typeof setInterval> | undefined
const goalPercent = computed(() => stats.value ? Math.min(100, Math.round(stats.value.todayAnswered / preferences.dailyGoal * 100)) : 0)
const remaining = computed(() => Math.max(0, preferences.dailyGoal - (stats.value?.todayAnswered ?? 0)))
function formatDuration(seconds: number): string {
  if (!seconds || seconds <= 0) return '已阅读'
  if (seconds < 60) return `${seconds} 秒`
  const mins = Math.round(seconds / 60)
  if (mins < 60) return `${mins} 分钟`
  const hours = Math.floor(mins / 60)
  const rest = mins % 60
  return rest ? `${hours} 小时 ${rest} 分钟` : `${hours} 小时`
}

const resourceReadNote = computed(() => {
  if (!stats.value) return ''
  const todayRead = stats.value.todayResourcesRead ?? 0
  const totalSec = stats.value.totalReadSeconds ?? 0
  if (totalSec >= 60) {
    return `今日 ${todayRead} 份 · 累计 ${formatDuration(totalSec)}`
  }
  return `今日 ${todayRead} 份`
})

const recentActivities = computed<RecentActivityItem[]>(() => {
  const questionItems: RecentActivityItem[] = recentRecords.value.map((record) => ({
    key: `q-${record.id}`,
    kind: 'question',
    title: record.content,
    to: '/study/records',
    timestamp: record.createdAt ?? '',
    statusText: recordState(record),
    statusTone: record.correct === null ? 'pending' : record.correct ? 'correct' : 'wrong',
    metaText: `${record.timeSpent} 秒`,
    questionId: record.questionId,
  }))
  const resourceItems: RecentActivityItem[] = recentResourceReads.value.map((item) => {
    const progress = item.totalBlocks > 0 && item.maxBlockSort > 0
      ? `已读 ${item.maxBlockSort}/${item.totalBlocks} 板块`
      : formatDuration(item.totalReadSeconds)
    const meta = [item.subjectName, progress].filter(Boolean).join(' · ')
    return {
      key: `r-${item.resourceId}`,
      kind: 'resource',
      title: item.title,
      to: `/subjects/${item.subjectId}/resources/${item.resourceId}`,
      timestamp: item.lastReadAt ?? '',
      statusText: '讲义阅读',
      statusTone: 'reading',
      metaText: meta,
      resourceId: item.resourceId,
    }
  })
  return [...questionItems, ...resourceItems]
    .sort((a, b) => b.timestamp.localeCompare(a.timestamp))
    .slice(0, 4)
})

const daily = computed(() => {
  const byDate = new Map((stats.value?.daily ?? []).map(day => [day.date, day]))
  return Array.from({ length: period.value }, (_, index) => {
    const day = new Date(now.value)
    day.setDate(day.getDate() - (period.value - index - 1))
    const key = `${day.getFullYear()}-${String(day.getMonth() + 1).padStart(2, '0')}-${String(day.getDate()).padStart(2, '0')}`
    return byDate.get(key) ?? { date: key, count: 0, correct: 0, resourceCount: 0 }
  })
})
const dailyOption = computed<EChartsCoreOption>(() => {
  void preferences.effectiveDark
  return {
    animation: !reducedMotion.value,
    animationDuration: 350,
    color: [cssVar('--primary-600'), cssVar('--jade-600'), cssVar('--workspace-gold')],
    grid: { left: 38, right: 36, top: 42, bottom: 30 },
    tooltip: { trigger: 'axis', confine: true },
    legend: { top: 0, right: 0, itemWidth: 12, itemHeight: 8, textStyle: { color: cssVar('--text-500'), fontSize: 11 } },
    xAxis: { type: 'category', data: daily.value.map((_, index) => String(index + 1)), axisTick: { show: false }, axisLine: { lineStyle: { color: cssVar('--border-200') } }, axisLabel: { color: cssVar('--text-500'), fontSize: 11, interval: period.value === 7 ? 0 : 5 } },
    yAxis: [
      { type: 'value', name: '题 / 讲义', minInterval: 1, nameTextStyle: { color: cssVar('--text-500'), fontSize: 10 }, axisLabel: { color: cssVar('--text-500'), fontSize: 10 }, splitLine: { lineStyle: { color: cssVar('--border-200'), type: 'dashed' } } },
      { type: 'value', min: 0, max: 100, interval: 50, axisLabel: { color: cssVar('--text-500'), fontSize: 10, formatter: '{value}%' }, splitLine: { show: false } },
    ],
    series: [
      { name: '答题量', type: 'bar', barMaxWidth: 26, data: daily.value.map(d => d.count), itemStyle: { borderRadius: [3, 3, 0, 0] }, label: { show: period.value === 7, position: 'top', color: cssVar('--primary-700'), fontSize: 11, formatter: (p: { value?: unknown }) => Number(p.value) > 0 ? String(p.value) : '' } },
      { name: '阅读讲义', type: 'bar', barMaxWidth: 26, data: daily.value.map(d => d.resourceCount ?? 0), itemStyle: { borderRadius: [3, 3, 0, 0] }, label: { show: period.value === 7, position: 'top', color: cssVar('--jade-600'), fontSize: 11, formatter: (p: { value?: unknown }) => Number(p.value) > 0 ? `${p.value}讲` : '' } },
      { name: '正确率', type: 'line', yAxisIndex: 1, connectNulls: false, data: daily.value.map(d => d.count ? Number((d.correct / d.count * 100).toFixed(1)) : null), symbolSize: 5, lineStyle: { width: 1.5, type: 'dashed' } },
    ],
  }
})

async function load() {
  loading.value = true
  errors.value = []
  const results = await Promise.allSettled([
    studyApi.getStudyStats(366),
    studyApi.getRecords(1, 4),
    studyApi.getResourceReads(1, 4),
    questionApi.getCategories(),
    reviewApi.getTodayReview(),
    reviewApi.getUpcomingReview(7),
  ])
  const [s, records, resourceReads, categories, review, upcoming] = results
  stats.value = s.status === 'fulfilled' ? s.value : null
  recentRecords.value = records.status === 'fulfilled' ? records.value.records : []
  recentResourceReads.value = resourceReads.status === 'fulfilled' ? resourceReads.value.records : []
  recommendations.value = categories.status === 'fulfilled' ? categories.value.filter(c => c.questionCount > 0).slice(0, 2) : []
  todayReviewCount.value = review.status === 'fulfilled' ? review.value.length : null
  upcomingDue.value = upcoming.status === 'fulfilled' ? upcoming.value : []
  const labels = ['学习统计', '答题记录', '讲义记录', '推荐章节', '今日复习', '复习安排']
  results.forEach((result, index) => { if (result.status === 'rejected') errors.value.push(labels[index]) })
  loading.value = false
}

async function startCategory(category: CategoryVO) {
  if (startingId.value !== null) return
  startingId.value = category.id
  try {
    await practiceStore.start({ categoryId: category.id, count: 10, title: `${category.name} · 章节随机练习` })
    await router.push('/practice')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '开始练习失败，请重试')
  } finally { startingId.value = null }
}
const displayCount = (value: number | undefined | null) => value == null ? '—' : value.toLocaleString()
const recordState = (record: StudyRecordVO) => record.correct === null ? '待自评' : record.correct ? '回答正确' : '待巩固'

onMounted(() => {
  load()
  motionQuery.addEventListener('change', updateMotion)
  dateTimer = setInterval(() => { now.value = new Date() }, 60_000)
})
onUnmounted(() => { motionQuery.removeEventListener('change', updateMotion); clearInterval(dateTimer) })
</script>

<template>
  <div class="learning-page dashboard-page" data-testid="dashboard-page" :data-state="loading ? 'loading' : errors.length === 6 ? 'error' : errors.length ? 'partial' : 'ready'">
    <LearningPageHeader title="学习总览" />
    <SkeletonList v-if="loading" role="status" variant="row" :rows="4" />
    <template v-else>
      <div v-if="errors.length" class="learning-error" role="alert">
        <span>{{ errors.join('、') }}加载失败。</span>
        <button type="button" class="learning-button is-outline" data-testid="dashboard-retry" @click="load">重新加载</button>
      </div>
      <section class="dashboard-stats" aria-label="学习统计">
        <article class="learning-panel stat-card glass-surface" data-testid="stat-answered">
          <p class="stat-label"><FileText :size="20" aria-hidden="true" />累计答题</p>
          <p class="stat-value">{{ displayCount(stats?.totalAnswered) }} <small>题</small></p>
          <p class="stat-note">今日 {{ displayCount(stats?.todayAnswered) }} 题</p>
        </article>
        <article class="learning-panel stat-card glass-surface" data-testid="stat-resources">
          <p class="stat-label"><BookOpen :size="20" aria-hidden="true" />已读讲义</p>
          <p class="stat-value">{{ displayCount(stats?.totalResourcesRead ?? (stats ? 0 : null)) }} <small>份</small></p>
          <p v-if="resourceReadNote" class="stat-note">{{ resourceReadNote }}</p>
        </article>
        <article class="learning-panel stat-card glass-surface" data-testid="stat-accuracy">
          <p class="stat-label"><Target :size="20" aria-hidden="true" />正确率</p>
          <p class="stat-value">{{ displayCount(stats?.accuracy) }} <small>%</small></p>
          <p class="stat-note">答对 {{ displayCount(stats?.totalCorrect) }} 题</p>
        </article>
        <article class="learning-panel stat-card glass-surface" data-testid="stat-streak">
          <p class="stat-label"><CalendarDays :size="20" aria-hidden="true" />连续学习</p>
          <p class="stat-value">{{ displayCount(stats?.streakDays) }} <small>天</small></p>
        </article>
      </section>

      <div class="dashboard-grid">
        <div class="dashboard-main">
          <section class="learning-panel calendar-panel" aria-labelledby="calendar-heading">
            <!-- Preserve the original heatmap's intrinsic footprint; the new views share that exact space. -->
            <div class="calendar-footprint" aria-hidden="true"><div class="calendar-footprint-title" /><div class="calendar-footprint-grid"><i v-for="column in 13" :key="column" /></div><div class="calendar-footprint-legend" /></div>
            <StudyCalendar :daily="stats?.daily ?? null" :today="now" />
          </section>
          <section class="learning-panel activity-panel" aria-labelledby="activity-heading">
            <div class="panel-heading">
              <h2 id="activity-heading" class="learning-section-title"><ListChecks :size="20" aria-hidden="true" />学习活动</h2>
              <div class="chart-period" role="group" aria-label="学习活动时间范围">
                <button type="button" :aria-pressed="period === 7" data-testid="activity-7-days" @click="period = 7">7 天</button>
                <button type="button" :aria-pressed="period === 30" data-testid="activity-30-days" @click="period = 30">30 天</button>
              </div>
            </div>
            <template v-if="stats">
              <EChart :option="dailyOption" height="220px" aria-label="学习活动：每日答题量、讲义阅读与正确率" />
              <details class="activity-data" data-testid="activity-data">
                <summary>每日数据</summary>
                <table>
                  <caption class="sr-only">{{ period }} 天学习数据</caption>
                  <thead><tr><th scope="col">序号</th><th scope="col">答题量</th><th scope="col">阅读讲义</th><th scope="col">正确率</th></tr></thead>
                  <tbody>
                    <tr v-for="(day, index) in daily" :key="day.date"><th scope="row">{{ index + 1 }}</th><td>{{ day.count }} 题</td><td>{{ day.resourceCount ?? 0 }} 份</td><td>{{ day.count ? `${Math.round(day.correct / day.count * 100)}%` : '—' }}</td></tr>
                  </tbody>
                </table>
              </details>
            </template>
            <p v-else class="dashboard-empty">学习活动加载失败</p>
          </section>

          <section class="daily-goal learning-panel" aria-labelledby="goal-heading">
            <div class="goal-ring" :style="{ '--goal-progress': `${goalPercent}%` }" role="img" :aria-label="stats ? `今日目标完成 ${goalPercent}%` : '今日目标暂不可用'">
              <div><strong>{{ stats ? `${goalPercent}%` : '—' }}</strong></div>
            </div>
            <div class="goal-copy">
              <h2 id="goal-heading" class="learning-section-title">今日目标</h2>
              <p>{{ displayCount(stats?.todayAnswered) }} / {{ preferences.dailyGoal }} 题</p>
              <span v-if="stats">{{ remaining ? `还差 ${remaining} 题` : '已完成' }}</span>
            </div>
            <RouterLink to="/subjects" class="learning-button" data-testid="start-learning">开始学习<ArrowRight :size="16" aria-hidden="true" /></RouterLink>
          </section>

          <section aria-labelledby="recent-heading">
            <div class="panel-heading">
              <h2 id="recent-heading" class="learning-section-title"><History :size="20" aria-hidden="true" />最近学习</h2>
              <RouterLink to="/study/records" class="learning-text-link">全部记录<ArrowRight :size="15" aria-hidden="true" /></RouterLink>
            </div>
            <div class="learning-panel recent-list">
              <RouterLink
                v-for="item in recentActivities"
                :key="item.key"
                :to="item.to"
                class="recent-row"
                :aria-label="`查看学习记录：${item.title}`"
                :data-question-id="item.questionId"
                :data-resource-id="item.resourceId"
              >
                <span class="recent-icon" :class="{ 'is-reading': item.kind === 'resource' }">
                  <BookOpen v-if="item.kind === 'resource'" :size="19" aria-hidden="true" />
                  <FileText v-else :size="19" aria-hidden="true" />
                </span>
                <div class="recent-copy">
                  <h3>{{ item.title }}</h3>
                  <p>
                    <span :class="['record-result', item.statusTone]">{{ item.statusText }}</span>
                    <span>{{ item.metaText }}</span>
                  </p>
                </div>
                <ArrowRight :size="15" aria-hidden="true" />
              </RouterLink>
              <p v-if="!recentActivities.length" class="dashboard-empty">{{ errors.includes('答题记录') && errors.includes('讲义记录') ? '最近学习加载失败' : '暂无学习记录' }}</p>
            </div>
          </section>
        </div>

        <aside class="dashboard-side learning-panel" aria-label="练习与复习安排">
        <RouterLink to="/study/review" class="learning-panel stat-card glass-surface stat-review" :aria-label="`今日待复习 ${displayCount(todayReviewCount)} 题，开始复习`">
          <p class="stat-label"><Clock3 :size="20" aria-hidden="true" />待复习<ArrowRight :size="14" class="stat-arrow" aria-hidden="true" /></p>
          <p class="stat-value">{{ displayCount(todayReviewCount) }} <small>题</small></p>
        </RouterLink>
          <section>
            <h2 class="learning-section-title"><Target :size="20" aria-hidden="true" />章节练习</h2>
            <article v-for="category in recommendations" :key="category.id" class="recommendation">
              <h3>{{ category.name }}</h3>
              <button type="button" class="learning-button is-outline" :disabled="startingId !== null" :data-category-id="category.id" data-testid="start-category" @click="startCategory(category)">
                {{ startingId === category.id ? '准备中…' : '练习 10 题' }}<ArrowRight :size="15" aria-hidden="true" />
              </button>
            </article>
            <p v-if="!recommendations.length" class="side-empty">{{ errors.includes('推荐章节') ? '章节加载失败' : '暂无可练习章节' }}</p>
          </section>
          <RouterLink to="/study/wrong-book" class="wrong-count-link">
            <CircleX :size="20" aria-hidden="true" /><span>待攻克错题</span><strong>{{ displayCount(stats?.wrongCount) }}</strong><ArrowRight :size="15" aria-hidden="true" />
          </RouterLink>
          <details class="upcoming-review" data-testid="upcoming-review">
            <summary>复习安排</summary>
            <ul><li v-for="(day, index) in upcomingDue" :key="day.date"><span>{{ index === 0 ? '今天' : `第 ${index + 1} 天` }}</span><span>{{ day.count }} 题</span></li></ul>
            <p v-if="!upcomingDue.length" class="side-empty">{{ errors.includes('复习安排') ? '复习安排加载失败' : '暂无复习安排' }}</p>
          </details>
        </aside>
      </div>
    </template>
  </div>
</template>

<style scoped>
.dashboard-date { color: var(--text-500); font-size: 13px; white-space: nowrap; }
.dashboard-stats { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin-bottom: 24px; }
.stat-card { min-width: 0; min-height: 128px; padding: 18px 20px; text-decoration: none; }
.stat-label { display: flex; align-items: center; gap: 10px; color: var(--text-500); font-size: 13px; line-height: 1.5; }
.stat-label svg { color: var(--primary-700); flex-shrink: 0; }
.stat-label .stat-arrow { margin-left: auto; }
.stat-value { margin-top: 12px; color: var(--text-900); font: 500 clamp(26px, 2.6vw, 36px)/1.4 var(--font-display); font-variant-numeric: tabular-nums; white-space: nowrap; }
.stat-value small { font: 12px var(--font-body); color: var(--text-500); }
.stat-note { font-size: 11px; color: var(--text-500); margin-top: 4px; }
.stat-review:hover { border-color: var(--primary-500); }
.stat-review .stat-value { color: var(--danger-600); }
.dashboard-grid { display: grid; grid-template-columns: minmax(0, 1fr) 260px; gap: 24px; align-items: start; }
.dashboard-main { display: grid; gap: 24px; min-width: 0; }
.activity-panel { padding: 20px; }
.panel-heading { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 12px; }
.chart-period { display: flex; gap: 4px; }
.chart-period button { min-height: 32px; padding: 4px 12px; border-radius: 5px; color: var(--text-500); font-size: 12px; }
.chart-period button[aria-pressed='true'] { color: var(--primary-700); background: var(--primary-50); }
.activity-data { margin-top: 12px; color: var(--text-500); font-size: 12px; }
.activity-data summary, .upcoming-review summary { cursor: pointer; padding-block: 4px; }
.activity-data table { width: 100%; margin-top: 10px; border-collapse: collapse; text-align: left; }
.activity-data :is(td, th) { padding: 6px 10px; border-bottom: 1px solid var(--border-200); font-size: 12px; font-weight: 400; }
.daily-goal { display: flex; align-items: center; flex-wrap: wrap; gap: 24px; padding: 20px 24px; }
.goal-ring { flex-shrink: 0; width: 92px; height: 92px; padding: 8px; border-radius: 50%; background: conic-gradient(var(--jade-600) var(--goal-progress), var(--surface-sunken) 0); }
.goal-ring > div { display: grid; place-items: center; width: 100%; height: 100%; border-radius: 50%; background: var(--bg-surface); }
.goal-ring strong { color: var(--text-900); font: 600 25px var(--font-display); }
.goal-copy { flex: 1; }
.goal-copy p { margin-top: 7px; color: var(--text-900); font-size: 15px; font-variant-numeric: tabular-nums; }
.goal-copy > span { color: var(--text-500); font-size: 12px; }
.recent-list { margin-top: 12px; padding-inline: 16px; }
.recent-row { display: flex; align-items: center; gap: 14px; padding-block: 16px; border-bottom: 1px solid var(--border-200); color: var(--text-500); text-decoration: none; }
.recent-row:last-child { border: 0; }
.recent-row:hover h3 { color: var(--primary-700); }
.recent-icon { display: grid; place-items: center; width: 38px; height: 38px; flex-shrink: 0; border-radius: 50%; color: var(--primary-700); background: var(--primary-50); }
.recent-copy { flex: 1; min-width: 0; }
.recent-copy h3 { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--text-900); font-size: 13px; font-weight: 600; }
.recent-copy p { display: flex; flex-wrap: wrap; gap: 12px; margin-top: 3px; font-size: 11px; }
.record-result.correct { color: var(--success-600); }
.record-result.wrong { color: var(--danger-600); }
.record-result.pending { color: var(--workspace-gold); }
.record-result.reading { color: var(--jade-600); }
.recent-icon.is-reading { color: var(--jade-600); background: var(--jade-50, var(--primary-50)); }
.recent-row time { font-size: 11px; white-space: nowrap; }
.dashboard-side { padding: 22px 20px; background: var(--bg-page); }
.recommendation { margin-top: 20px; }
.recommendation h3 { margin-bottom: 10px; font-size: 14px; }
.recommendation .learning-button { min-height: 36px; padding: 6px 12px; font-size: 12px; }
.wrong-count-link { display: flex; align-items: center; gap: 10px; padding-block: 22px; margin-top: 22px; border-block: 1px solid var(--border-200); color: var(--primary-700); font-size: 13px; text-decoration: none; }
.wrong-count-link strong { margin-left: auto; font-variant-numeric: tabular-nums; }
.upcoming-review { padding-top: 18px; color: var(--text-700); font-size: 13px; }
.upcoming-review ul { list-style: none; margin-top: 12px; }
.upcoming-review li { display: flex; justify-content: space-between; padding-block: 6px; border-bottom: 1px solid var(--border-200); color: var(--text-500); font-size: 12px; font-variant-numeric: tabular-nums; }
.dashboard-empty { padding: 28px 16px; color: var(--text-500); font-size: 13px; }
.side-empty { margin-top: 16px; color: var(--text-500); font-size: 12px; }
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; }
@media (max-width: 1100px) { .dashboard-stats { grid-template-columns: repeat(3, minmax(0, 1fr)); } .dashboard-grid { grid-template-columns: minmax(0, 1fr); } .dashboard-side { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 20px; } .wrong-count-link { margin: 0; padding: 12px 0; border-top: 0; align-self: start; } .upcoming-review { padding-top: 0; } }
@media (max-width: 760px) { .dashboard-stats { grid-template-columns: repeat(2, minmax(0, 1fr)); } .stat-card { padding-inline: 14px; } .dashboard-side { grid-template-columns: minmax(0, 1fr); } .daily-goal { gap: 16px; padding: 18px; } .recent-row { gap: 10px; } .recent-row time { display: none; } }
/* The V3 reading grid keeps all existing practice and review actions below it. */
.dashboard-grid { display: grid; grid-template-columns: minmax(0, 1fr); gap: 20px; }
.dashboard-main { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 20px; align-items: stretch; }
.dashboard-main > section { min-width: 0; margin: 0; padding: 22px; background: var(--bg-surface); border: 1px solid var(--border-200); border-radius: 10px; }
.dashboard-main .daily-goal { padding: 22px; flex-wrap: wrap; }
.dashboard-main .recent-list { border: 0; }
/* The footprint retains the previous title, 13×7 cells and legend dimensions at every width. */
.calendar-panel { position:relative; --calendar-inset:22px; }
.calendar-footprint { visibility:hidden; pointer-events:none; }
.calendar-footprint-title { font-size:16px; height:1.6em; margin-bottom:26px; }
.calendar-footprint-grid { display:grid; grid-template-columns:repeat(13,1fr); grid-template-rows:repeat(7,1fr); gap:5px; max-width:380px; margin-inline:auto; }
.calendar-footprint-grid i { aspect-ratio:1; }
.calendar-footprint-legend { height:26px; margin-top:16px; }
@media (max-width:1180px) { .calendar-panel { --calendar-inset:18px; } }
.dashboard-side { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 20px; padding: 22px; background: var(--bg-surface); }
.dashboard-side .stat-review { border: 0; padding: 0; }
.dashboard-side .wrong-count-link { margin: 0; padding: 14px 0; border-top: 0; }
.dashboard-side .upcoming-review { padding-top: 0; }
.recent-row { grid-template-columns: 32px minmax(0,1fr) 16px; }
@media (max-width: 1180px) { .dashboard-main { gap: 16px; } .dashboard-main > section { padding: 18px; } .dashboard-side { grid-template-columns: repeat(2,minmax(0,1fr)); } }
@media (max-width: 880px) { .dashboard-main { grid-template-columns: minmax(0,1fr); } .dashboard-stats { grid-template-columns: repeat(2,minmax(0,1fr)); } .dashboard-side { grid-template-columns: minmax(0,1fr); } }
.dashboard-stats .stat-card { display: grid; grid-template-columns: minmax(0,1fr) auto; gap: 10px 8px; padding: 20px; }
.dashboard-stats .stat-label { grid-column: 1 / -1; }
.dashboard-stats .stat-value { margin: 0; font-size: 32px; line-height: 1.25; }
.dashboard-stats .stat-note { align-self: end; margin: 0; font-size: 11px; }
</style>
