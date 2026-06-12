<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import type { EChartsCoreOption } from 'echarts/core'
import * as adminApi from '@/api/admin'
import EChart from '@/components/EChart.vue'
import EmptyState from '@/components/EmptyState.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import { questionTypeLabel } from '@/utils/format'
import type { AdminOverviewVO, TopWrongVO, TrendVO } from '@/types/api'

const loading = ref(true)
const overview = ref<AdminOverviewVO | null>(null)
const trend = ref<TrendVO | null>(null)
const topWrong = ref<TopWrongVO[]>([])

const kpis = computed(() => [
  { label: '用户总数', value: overview.value?.userCount ?? 0, sub: '全平台注册学员' },
  { label: '题目总数', value: overview.value?.questionCount ?? 0, sub: '在库可练习题目' },
  { label: '今日活跃', value: overview.value?.todayActiveUsers ?? 0, sub: '今日登录答题用户' },
  {
    label: '今日答题',
    value: overview.value?.todayAnswerCount ?? 0,
    sub: `累计 ${overview.value?.totalAnswerCount ?? 0} 次 · 正确率 ${overview.value?.accuracy ?? 0}%`,
  },
])

const trendEmpty = computed(() => {
  const t = trend.value
  if (!t || t.dates.length === 0) return true
  return t.registrations.every((v) => v === 0) && t.answers.every((v) => v === 0)
})

const trendOption = computed<EChartsCoreOption>(() => {
  const t = trend.value
  return {
    color: ['#19685F', '#C99845'],
    tooltip: { trigger: 'axis' },
    legend: { data: ['新增注册', '答题次数'], top: 0, textStyle: { color: '#3D514D' } },
    grid: { left: 40, right: 16, top: 40, bottom: 28 },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: t?.dates ?? [],
      axisLine: { lineStyle: { color: '#E2E9E7' } },
      axisLabel: { color: '#6B807C', fontSize: 11 },
    },
    yAxis: {
      type: 'value',
      splitLine: { lineStyle: { color: '#EEF2F1' } },
      axisLabel: { color: '#6B807C', fontSize: 11 },
    },
    series: [
      {
        name: '新增注册',
        type: 'line',
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        data: t?.registrations ?? [],
        areaStyle: { opacity: 0.08 },
      },
      {
        name: '答题次数',
        type: 'line',
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        data: t?.answers ?? [],
        areaStyle: { opacity: 0.08 },
      },
    ],
  }
})

const topWrongOption = computed<EChartsCoreOption>(() => {
  const items = [...topWrong.value].reverse()
  return {
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params: unknown) => {
        const list = params as { dataIndex: number; value: number }[]
        const first = list[0]
        if (!first) return ''
        const item = items[first.dataIndex]
        if (!item) return ''
        return `${item.content}<br/>${questionTypeLabel(item.type)} · ${item.categoryName}<br/>错误 ${item.wrongCount} 次 · 错误率 ${item.wrongRate}%`
      },
    },
    grid: { left: 8, right: 40, top: 10, bottom: 10, containLabel: true },
    xAxis: {
      type: 'value',
      splitLine: { lineStyle: { color: '#EEF2F1' } },
      axisLabel: { color: '#6B807C', fontSize: 11 },
    },
    yAxis: {
      type: 'category',
      data: items.map((item) =>
        item.content.length > 16 ? `${item.content.slice(0, 16)}…` : item.content,
      ),
      axisLabel: { color: '#3D514D', fontSize: 12 },
      axisLine: { lineStyle: { color: '#E2E9E7' } },
    },
    series: [
      {
        name: '错误次数',
        type: 'bar',
        data: items.map((item) => item.wrongCount),
        barWidth: 14,
        itemStyle: {
          borderRadius: [0, 7, 7, 0],
          color: {
            type: 'linear',
            x: 0, y: 0, x2: 1, y2: 0,
            colorStops: [
              { offset: 0, color: '#D98A82' },
              { offset: 1, color: '#C2483F' },
            ],
          },
        },
        label: {
          show: true,
          position: 'right',
          color: '#6B807C',
          fontSize: 11,
          formatter: '{c} 次',
        },
      },
    ],
  }
})

onMounted(async () => {
  try {
    const [overviewData, trendData, topWrongData] = await Promise.all([
      adminApi.getStatsOverview(),
      adminApi.getStatsTrend(30),
      adminApi.getTopWrong(10),
    ])
    overview.value = overviewData
    trend.value = trendData
    topWrong.value = topWrongData
  } catch {
    // 拦截器已 Toast
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="admin-dash">
    <SkeletonList v-if="loading" variant="row" :rows="4" />

    <template v-else>
      <!-- KPI -->
      <div class="kpi-grid">
        <article v-for="kpi in kpis" :key="kpi.label" class="kpi-card">
          <p class="kpi-label">{{ kpi.label }}</p>
          <p class="kpi-value font-display">{{ kpi.value.toLocaleString('zh-CN') }}</p>
          <p class="kpi-sub">{{ kpi.sub }}</p>
        </article>
      </div>

      <!-- 趋势 -->
      <section class="chart-card" aria-label="注册与答题趋势">
        <h2 class="chart-title">注册 & 答题 30 天趋势</h2>
        <EmptyState
          v-if="trendEmpty"
          title="暂无趋势数据"
          description="平台产生注册或答题行为后，趋势图将自动呈现。"
        />
        <EChart v-else :option="trendOption" height="340px" />
      </section>

      <!-- 高频错题 -->
      <section class="chart-card" aria-label="高频错题排行">
        <h2 class="chart-title">高频错题 Top 10</h2>
        <EmptyState
          v-if="topWrong.length === 0"
          title="暂无错题数据"
          description="学员答题积累后，这里会列出最容易出错的题目。"
        />
        <EChart v-else :option="topWrongOption" :height="`${Math.max(topWrong.length * 44, 200)}px`" />
      </section>
    </template>
  </div>
</template>

<style scoped>
.admin-dash {
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
}

.kpi-card {
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  padding: 22px 24px;
}

.kpi-label {
  font-size: 13px;
  color: var(--text-500);
  margin-bottom: 8px;
}

.kpi-value {
  font-size: 34px;
  line-height: 40px;
  font-weight: 700;
  color: var(--text-900);
}

.kpi-sub {
  margin-top: 8px;
  font-size: 12px;
  color: var(--text-500);
}

.chart-card {
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  padding: 24px;
}

.chart-title {
  font-size: 16px;
  font-weight: 700;
  margin-bottom: 18px;
}

@media (max-width: 1024px) {
  .kpi-grid { grid-template-columns: repeat(2, 1fr); }
}
</style>
