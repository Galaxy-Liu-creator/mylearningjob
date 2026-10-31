<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import type { EChartsCoreOption } from 'echarts/core'
import * as adminApi from '@/api/admin'
import EChart from '@/components/EChart.vue'
import { questionTypeLabel } from '@/utils/format'
import { cssVar } from '@/utils/theme'
import { usePreferenceStore } from '@/stores/preference'
import type { AdminOverviewVO, TopWrongVO, TrendVO } from '@/types/api'
const preference = usePreferenceStore()
const loading = ref(true), error = ref('')
const refreshError = ref('')
let refreshTimer: ReturnType<typeof setInterval> | undefined
let fetching = false, disposed = false
const overview = ref<AdminOverviewVO | null>(null), trend = ref<TrendVO | null>(null), topWrong = ref<TopWrongVO[]>([])
const metrics = computed(() => [
  { label:'用户总数', value:overview.value?.userCount, unit:'人' }, { label:'题目总数', value:overview.value?.questionCount, unit:'题' },
  { label:'今日活跃', value:overview.value?.todayActiveUsers, unit:'人' }, { label:'今日答题', value:overview.value?.todayAnswerCount, unit:'次' },
  { label:'累计答题', value:overview.value?.totalAnswerCount, unit:'次' }, { label:'正确率', value:overview.value?.accuracy, unit:'%' },
])
const metricCharts = computed(() => {
  void preference.effectiveDark
  const color = cssVar('--primary-600'), text = cssVar('--text-700'), border = cssVar('--border-200')
  return metrics.value.map(metric => {
    const value = metric.value ?? 0
    const option: EChartsCoreOption = metric.unit === '%' ? {
      animation:false,
      series:[{
        type:'gauge', startAngle:180, endAngle:0, center:['50%','88%'], radius:'140%', min:0, max:100,
        progress:{show:true,width:12,itemStyle:{color}}, pointer:{show:false},
        axisLine:{lineStyle:{width:12,color:[[1,border]]}}, axisTick:{show:false}, splitLine:{show:false},
        axisLabel:{show:false}, anchor:{show:false}, title:{show:false}, detail:{show:false}, data:[{value}],
      }],
    } : {
      animation:false, grid:{left:4,right:16,top:20,bottom:24},
      tooltip:{trigger:'item',renderMode:'richText',valueFormatter:(v:unknown) => `${Number(v).toLocaleString('zh-CN')} ${metric.unit}`},
      xAxis:{type:'value',min:0,minInterval:1,splitNumber:2,max:value === 0 ? 1 : null,
        axisLabel:{color:text,fontSize:11,hideOverlap:true},axisLine:{show:false},axisTick:{show:false},splitLine:{show:false}},
      yAxis:{type:'category',data:[metric.label],show:false},
      series:[{name:metric.label,type:'bar',barWidth:12,itemStyle:{color,borderRadius:3},data:[value]}],
    }
    return {...metric, option}
  })
})
const trendEmpty = computed(() => !trend.value?.dates.length || (trend.value.registrations.every(v => !v) && trend.value.answers.every(v => !v)))
const trendOption = computed<EChartsCoreOption>(() => {
  void preference.effectiveDark
  return {
    animation:false, color:[cssVar('--primary-600'),cssVar('--accent-700')],
    tooltip:{trigger:'axis',renderMode:'richText'}, legend:{data:['新增注册','答题次数'],top:0,textStyle:{color:cssVar('--text-700')}},
    grid:{left:48,right:16,top:48,bottom:32},
    xAxis:{type:'category',boundaryGap:false,data:trend.value?.dates.map((_, index) => String(index + 1))??[],axisLine:{lineStyle:{color:cssVar('--border-200')}},axisLabel:{color:cssVar('--text-700'),fontSize:12}},
    yAxis:{type:'value',splitLine:{lineStyle:{color:cssVar('--border-200')}},axisLabel:{color:cssVar('--text-700'),fontSize:12}},
    series:[{name:'新增注册',type:'line',data:trend.value?.registrations??[],symbolSize:5},{name:'答题次数',type:'line',data:trend.value?.answers??[],symbolSize:5}],
  }
})
async function load() {
  if (fetching || disposed) return
  fetching = true
  const initial = !overview.value
  if (initial) { loading.value = true; error.value = '' }
  const config = { silent: !initial }
  try {
    const [o,t,w] = await Promise.allSettled([adminApi.getStatsOverview(config),adminApi.getStatsTrend(30,config),adminApi.getTopWrong(10,config)])
    if (disposed) return
    if (o.status === 'rejected') throw o.reason
    if (t.status === 'rejected') throw t.reason
    if (w.status === 'rejected') throw w.reason
    // Unchanged snapshots leave chart options and open detail sections intact.
    if (JSON.stringify(overview.value) !== JSON.stringify(o.value)) overview.value = o.value
    if (JSON.stringify(trend.value) !== JSON.stringify(t.value)) trend.value = t.value
    if (JSON.stringify(topWrong.value) !== JSON.stringify(w.value)) topWrong.value = w.value
    refreshError.value = ''
  } catch(cause) {
    if (disposed) return
    const message = cause instanceof Error ? cause.message : '读取统计失败'
    if (initial) error.value = message
    else refreshError.value = `自动更新失败：${message}。保留上次数据，将在下次更新时重试。`
  } finally {
    fetching = false
    if (!disposed) loading.value = false
  }
}
onMounted(() => {
  void load()
  refreshTimer = setInterval(() => { void load() }, 60_000)
})
onBeforeUnmount(() => {
  disposed = true
  clearInterval(refreshTimer)
})
</script>
<template>
  <div class="admin-dash" data-testid="admin-dashboard-page">
    <el-skeleton v-if="loading" :rows="8" animated aria-label="加载管理统计" />
    <div v-else-if="error" class="learning-error" role="alert">{{ error }}<button type="button" class="learning-button is-outline" @click="load">重新加载</button></div>
    <template v-else>
      <div class="metrics" role="group" aria-label="管理统计">
        <figure v-for="metric in metricCharts" :key="metric.label" class="metric-chart">
          <figcaption><span>{{ metric.label }}</span><strong>{{ metric.value?.toLocaleString('zh-CN') ?? '—' }}<small>{{ metric.unit }}</small></strong></figcaption>
          <EChart :option="metric.option" merge height="94px" :aria-label="`${metric.label}：${metric.value ?? '暂无数据'}${metric.unit}${metric.unit === '%' ? '，范围 0% 至 100%' : ''}`" />
        </figure>
      </div>
      <section class="trend-section" aria-labelledby="admin-trend-title"><h2 id="admin-trend-title">近 30 天注册与答题</h2><div class="trend-plot"><EChart :option="trendOption" merge height="300px" aria-label="近30天注册与答题趋势" /><p v-if="trendEmpty" class="trend-empty" role="status">暂无趋势数据</p></div><details v-if="trend?.dates.length" class="trend-data"><summary>查看逐日数据</summary><div class="stat-table-wrap" tabindex="0"><table><caption class="sr-only">注册与答题逐日数据</caption><thead><tr><th scope="col">序号</th><th scope="col">新增注册</th><th scope="col">答题次数</th></tr></thead><tbody><tr v-for="(date,index) in trend.dates" :key="date"><th scope="row">{{ index + 1 }}</th><td>{{ trend.registrations[index] }}</td><td>{{ trend.answers[index] }}</td></tr></tbody></table></div></details></section>
      <section class="wrong-section" aria-labelledby="admin-wrong-title"><h2 id="admin-wrong-title">高频错题</h2><p v-if="!topWrong.length" class="empty-text">暂无错题数据</p><div v-else class="stat-table-wrap" tabindex="0" role="region" aria-label="高频错题数据"><table><thead><tr><th scope="col">题目</th><th scope="col">题型 / 分类</th><th scope="col">错误次数</th><th scope="col">错误率</th></tr></thead><tbody><tr v-for="item in topWrong" :key="item.questionId"><td class="wrong-content">{{ item.content }}</td><td>{{ questionTypeLabel(item.type) }} / {{ item.categoryName }}</td><td>{{ item.wrongCount }}</td><td>{{ item.wrongRate }}%</td></tr></tbody></table></div></section>
      <p class="refresh-status" role="status" aria-live="polite">{{ refreshError }}</p>
    </template>
  </div>
</template>
<style scoped>
.admin-dash { display:flex; flex-direction:column; gap:28px; }
.trend-plot { position:relative; height:300px; }
.trend-empty { position:absolute; inset:45% 0 auto; margin:0; text-align:center; color:var(--text-500); pointer-events:none; }
.refresh-status { min-height:24px; margin:0; font-size:13px; line-height:24px; color:var(--danger-600); }
.metrics { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:24px 36px; padding-bottom:28px; border-bottom:1px solid var(--border-200); }
.metric-chart { min-width:0; margin:0; padding:20px 24px 12px; border:1px solid color-mix(in srgb,var(--border-200) 72%,var(--text-500)); border-radius:12px; background:var(--bg-page); }
.metric-chart figcaption { display:flex; flex-direction:column; gap:8px; }
.metric-chart figcaption > span { font-size:14px; color:var(--text-500); }
.metric-chart strong { overflow-wrap:anywhere; font-size:28px; line-height:1.4; font-weight:600; color:var(--text-900); font-variant-numeric:tabular-nums; }
.metric-chart small { margin-left:6px; font-size:12px; font-weight:400; color:var(--text-500); }
h2 { margin:0 0 24px; color:var(--text-900); font-size:17px; font-weight:600; }
.wrong-section { border-top:1px solid var(--border-200); padding-top:28px; }
.trend-data summary { min-height:40px; padding-block:10px; color:var(--primary-700); font-size:14px; cursor:pointer; }
.stat-table-wrap { max-width:100%; overflow-x:auto; }
table { width:100%; border-collapse:collapse; text-align:left; font-size:14px; line-height:1.8; }
th { color:var(--text-500); font-weight:600; }
thead th { white-space:nowrap; background:var(--bg-page); }
th,td { padding:14px 12px; border-bottom:1px solid var(--border-200); }
td { color:var(--text-700); }
.wrong-content { min-width:200px; overflow-wrap:anywhere; }
.empty-text { padding:32px 0; color:var(--text-500); }
.sr-only { position:absolute; width:1px; height:1px; overflow:hidden; clip-path:inset(50%); }
@media(max-width:1200px) { .metrics { grid-template-columns:repeat(2,minmax(0,1fr)); } }
@media(max-width:760px) { .metrics { grid-template-columns:minmax(0,1fr); } }
/* V3 uses quiet, opaque panels and preserves the six existing live metrics. */
.admin-dash { gap: 20px; }
.metrics { gap: 16px; border: 0; padding: 0; }
.metric-chart { background: var(--bg-surface); border-color: var(--border-200); border-radius: 10px; padding: 20px; }
.trend-section, .wrong-section { padding: 24px; border: 1px solid var(--border-200); border-radius: 10px; background: var(--bg-surface); min-width: 0; }
h2 { margin-bottom: 18px; }
@media (min-width: 1680px) { .metrics { grid-template-columns: repeat(6,minmax(0,1fr)); } }
</style>
