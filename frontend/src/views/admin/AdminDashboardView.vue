<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import type { EChartsCoreOption } from 'echarts/core'
import * as adminApi from '@/api/admin'
import EChart from '@/components/EChart.vue'
import { questionTypeLabel } from '@/utils/format'
import { cssVar } from '@/utils/theme'
import { usePreferenceStore } from '@/stores/preference'
import { Users, BookOpen, PenLine, CloudUpload } from 'lucide-vue-next'
import { getAdminWorkspace, type AdminWorkspaceSnapshot } from '@/api/adminWorkspace'
import type { AdminOverviewVO, TopWrongVO, TrendVO } from '@/types/api'
const preference = usePreferenceStore()
const loading = ref(true), error = ref('')
const refreshError = ref('')
let refreshTimer: ReturnType<typeof setInterval> | undefined
let fetching = false, disposed = false
const overview = ref<AdminOverviewVO | null>(null), trend = ref<TrendVO | null>(null), topWrong = ref<TopWrongVO[]>([])
const workspace = ref<AdminWorkspaceSnapshot | null>(null)
const metrics = computed(() => [
  { label:'用户总数', value:overview.value?.userCount, unit:'人', icon:Users, tone:'jade' },
  { label:'题目总数', value:overview.value?.questionCount, unit:'题', icon:BookOpen, tone:'jade' },
  { label:'今日答题', value:overview.value?.todayAnswerCount, unit:'次', icon:PenLine, tone:'jade' },
  { label:'待处理导入', value:workspace.value?.pendingImportCount, unit:'项', icon:CloudUpload, tone:'gold' },
])
const distributionOption = computed<EChartsCoreOption>(() => {
  void preference.effectiveDark
  const courses = workspace.value?.courses ?? []
  const empty = courses.every(course => course.questionCount === 0)
  return {
    animation:false, color:[cssVar('--primary-600')],
    tooltip:{trigger:'axis',renderMode:'richText',axisPointer:{type:'shadow'}},
    grid:{left:44,right:14,top:22,bottom:58},
    xAxis:{type:'category',data:courses.map(course => course.name),axisTick:{show:false},axisLine:{lineStyle:{color:cssVar('--border-200')}},axisLabel:{color:cssVar('--text-700'),fontSize:11,interval:0,formatter:(value:string) => value.match(/.{1,6}/gu)?.join('\n') ?? value}},
    yAxis:{type:'value',min:0,minInterval:1,max:empty ? 1 : null,axisLabel:{color:cssVar('--text-500'),fontSize:11},splitLine:{lineStyle:{color:cssVar('--border-200')}}},
    series:[{name:'已发布题目',type:'bar',barMaxWidth:42,itemStyle:{borderRadius:[4,4,0,0]},data:courses.map(course => course.questionCount)}],
  }
})
const importStatus = (value:string) => ({UPLOADED:'待处理',PARSING:'解析中',AI_EXTRACTING:'整理中',REVIEWING:'待核对',PUBLISHED:'已发布',FAILED:'失败',ARCHIVED:'已归档'} as Record<string,string>)[value] ?? value
const trendEmpty = computed(() => !trend.value?.dates.length || (trend.value.registrations.every(v => !v) && trend.value.answers.every(v => !v)))
const trendOption = computed<EChartsCoreOption>(() => {
  void preference.effectiveDark
  return {
    animation:false, color:[cssVar('--primary-600'),cssVar('--accent-700')],
    tooltip:{trigger:'axis',renderMode:'richText'}, legend:{data:['新增注册','答题次数'],top:0,textStyle:{color:cssVar('--text-700')}},
    grid:{left:48,right:16,top:48,bottom:32},
    xAxis:{type:'category',boundaryGap:false,data:trend.value?.dates.map(date => date.slice(5))??[],axisLine:{lineStyle:{color:cssVar('--border-200')}},axisLabel:{color:cssVar('--text-700'),fontSize:12}},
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
    const [o,t,w,c] = await Promise.allSettled([adminApi.getStatsOverview(config),adminApi.getStatsTrend(30,config),adminApi.getTopWrong(5,config),getAdminWorkspace(config)])
    if (disposed) return
    if (o.status === 'rejected') throw o.reason
    if (t.status === 'rejected') throw t.reason
    if (w.status === 'rejected') throw w.reason
    if (c.status === 'rejected') throw c.reason
    // Unchanged snapshots leave chart options and open detail sections intact.
    if (JSON.stringify(overview.value) !== JSON.stringify(o.value)) overview.value = o.value
    if (JSON.stringify(trend.value) !== JSON.stringify(t.value)) trend.value = t.value
    if (JSON.stringify(topWrong.value) !== JSON.stringify(w.value)) topWrong.value = w.value
    if (JSON.stringify(workspace.value) !== JSON.stringify(c.value)) workspace.value = c.value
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
        <article v-for="metric in metrics" :key="metric.label" class="metric-card learning-panel glass-surface" :class="`is-${metric.tone}`"><span class="metric-icon"><component :is="metric.icon" :size="26" :stroke-width="1.6" aria-hidden="true" /></span><div><h2>{{ metric.label }}</h2><strong>{{ metric.value?.toLocaleString('zh-CN') ?? '—' }}<small>{{ metric.unit }}</small></strong></div></article>
      </div>
      <div class="dashboard-panels">
        <section class="trend-section learning-panel" aria-labelledby="admin-trend-title"><h2 id="admin-trend-title">近 30 天注册与答题</h2><div class="trend-plot"><EChart :option="trendOption" merge height="260px" aria-label="近30天注册与答题趋势" /><p v-if="trendEmpty" class="trend-empty" role="status">暂无趋势数据</p></div><details v-if="trend?.dates.length" class="trend-data"><summary>查看逐日数据</summary><div class="stat-table-wrap" tabindex="0"><table><caption class="sr-only">注册与答题逐日数据</caption><thead><tr><th scope="col">日期</th><th scope="col">新增注册</th><th scope="col">答题次数</th></tr></thead><tbody><tr v-for="(date,index) in trend.dates" :key="date"><th scope="row">{{ date }}</th><td>{{ trend.registrations[index] }}</td><td>{{ trend.answers[index] }}</td></tr></tbody></table></div></details></section>
        <section class="distribution-section learning-panel" aria-labelledby="admin-distribution-title"><h2 id="admin-distribution-title">课程题量分布</h2><EChart :option="distributionOption" merge height="260px" aria-label="各课程已发布题目数量" /><details class="distribution-data"><summary>查看课程数据</summary><div class="stat-table-wrap" tabindex="0"><table><caption class="sr-only">课程已发布题量</caption><thead><tr><th scope="col">课程</th><th scope="col">题量</th></tr></thead><tbody><tr v-for="course in workspace?.courses" :key="course.id"><th scope="row">{{ course.name }}</th><td>{{ course.questionCount }}</td></tr></tbody></table></div></details></section>
        <section class="wrong-section learning-panel" aria-labelledby="admin-wrong-title"><h2 id="admin-wrong-title">高频错题 <span>Top 5</span></h2><p v-if="!topWrong.length" class="empty-text" role="status">暂无错题数据</p><div v-else class="stat-table-wrap" tabindex="0" role="region" aria-label="高频错题数据"><table><thead><tr><th scope="col">#</th><th scope="col">题目</th><th scope="col">错误次数</th><th scope="col">正确率</th></tr></thead><tbody><tr v-for="(item,index) in topWrong" :key="item.questionId"><td class="row-index">{{ index + 1 }}</td><td class="wrong-content">{{ item.content }}<small>{{ questionTypeLabel(item.type) }} · {{ item.categoryName }}</small></td><td>{{ item.wrongCount }}</td><td class="wrong-rate">{{ Number((100 - item.wrongRate).toFixed(1)) }}%</td></tr></tbody></table></div></section>
        <section class="imports-section learning-panel" aria-labelledby="admin-imports-title"><h2 id="admin-imports-title">最近导入任务</h2><p v-if="!workspace?.recentImports.length" class="empty-text" role="status">暂无导入任务</p><div v-else class="stat-table-wrap" tabindex="0" role="region" aria-label="最近导入任务"><table><thead><tr><th scope="col">#</th><th scope="col">文件名</th><th scope="col">状态</th><th scope="col">题目数量</th></tr></thead><tbody><tr v-for="(item,index) in workspace.recentImports" :key="item.taskId"><td class="row-index">{{ index + 1 }}</td><td class="import-filename"><RouterLink :to="`/import/${item.taskId}/preview`">{{ item.fileName }}</RouterLink></td><td><span class="import-status" :class="{ 'is-published':item.status === 'PUBLISHED', 'is-failed':item.status === 'FAILED' }">{{ importStatus(item.status) }}</span></td><td>{{ item.questionCount ?? '—' }}</td></tr></tbody></table></div></section>
      </div>
      <p v-if="overview" class="dashboard-secondary">今日活跃 {{ overview.todayActiveUsers }} 人 · 累计答题 {{ overview.totalAnswerCount.toLocaleString('zh-CN') }} 次 · 总体正确率 {{ overview.accuracy }}%</p>
      <p class="refresh-status" role="status" aria-live="polite">{{ refreshError }}</p>
    </template>
  </div>
</template>
<style scoped>
.admin-dash { display:flex; flex-direction:column; gap:20px; }
.metrics { display:grid; grid-template-columns:repeat(4,minmax(0,1fr)); gap:16px; }
.metric-card { display:flex; align-items:center; gap:16px; min-width:0; padding:22px; }
.metric-card > div { min-width:0; }
.metric-icon { width:48px; height:54px; display:grid; place-items:center; flex-shrink:0; color:var(--primary-700); background:var(--primary-50); border-radius:8px; }
.is-gold .metric-icon { color:var(--workspace-gold); background:var(--accent-100); }
.metric-card h2 { font-size:13px; font-weight:400; margin:0 0 6px; color:var(--text-700); }
.metric-card strong { display:block; color:var(--text-900); font:600 29px/1.3 var(--font-display); font-variant-numeric:tabular-nums; overflow-wrap:anywhere; }
.metric-card small { margin-left:5px; font:12px var(--font-body); color:var(--text-500); }
.dashboard-panels { display:grid; grid-template-columns:minmax(0,1.05fr) minmax(0,1fr); gap:20px; align-items:stretch; }
.dashboard-panels > section { min-width:0; padding:22px; }
.dashboard-panels h2 { margin:0 0 18px; color:var(--text-900); font-size:16px; font-weight:600; }
.dashboard-panels h2 span { margin-left:4px; font:12px var(--font-body); color:var(--text-500); }
.trend-plot { position:relative; height:260px; }
.trend-empty { position:absolute; inset:45% 0 auto; margin:0; text-align:center; color:var(--text-500); pointer-events:none; }
.refresh-status { min-height:0; margin:0; font-size:13px; line-height:24px; color:var(--danger-600); }
.refresh-status:empty { display:none; }
.trend-data summary, .distribution-data summary { min-height:36px; padding-block:8px; color:var(--primary-700); font-size:12px; cursor:pointer; }
.stat-table-wrap { max-width:100%; overflow-x:auto; }
table { width:100%; border-collapse:collapse; text-align:left; font-size:13px; line-height:1.8; }
th { color:var(--text-500); font-weight:500; white-space:nowrap; }
thead th { background:var(--bg-page); }
th,td { padding:12px 10px; border-bottom:1px solid var(--border-200); }
td { color:var(--text-700); }
.row-index { color:var(--text-500); font-variant-numeric:tabular-nums; }
.wrong-content { min-width:160px; overflow-wrap:anywhere; }
.wrong-content small { display:block; margin-top:4px; color:var(--text-500); font-size:11px; }
.wrong-rate { color:var(--danger-600); white-space:nowrap; font-variant-numeric:tabular-nums; }
.import-filename { min-width:140px; overflow-wrap:anywhere; }
.import-filename a { color:var(--text-700); text-decoration:none; }
.import-filename a:hover { color:var(--primary-700); text-decoration:underline; }
.import-status { display:inline-flex; align-items:center; justify-content:center; min-width:52px; padding:2px 6px; border-radius:4px; color:var(--text-700); background:var(--accent-100); white-space:nowrap; font-size:11px; }
.import-status.is-published { color:var(--primary-700); background:var(--primary-50); }
.import-status.is-failed { color:var(--danger-600); background:var(--danger-50); }
.dashboard-secondary { margin:0; color:var(--text-500); font-size:12px; }
.empty-text { margin:0; padding:36px 0; text-align:center; color:var(--text-500); font-size:13px; }
.sr-only { position:absolute; width:1px; height:1px; overflow:hidden; clip-path:inset(50%); }
@media(max-width:1180px) { .metrics { grid-template-columns:repeat(2,minmax(0,1fr)); } .dashboard-panels { grid-template-columns:minmax(0,1fr); } }
@media(max-width:880px) { .metric-card { padding:18px; gap:12px; } .metric-icon { width:38px; height:46px; } .metric-card strong { font-size:25px; } }
</style>
