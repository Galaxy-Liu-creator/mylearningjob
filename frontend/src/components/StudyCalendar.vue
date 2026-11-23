<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { ArrowRight, CalendarDays, ChevronLeft, ChevronRight } from 'lucide-vue-next'
import type { DailyStatVO } from '@/types/api'

const props = defineProps<{ daily: DailyStatVO[] | null; today: Date }>()
const dateKey = (date: Date) => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
const dateOf = (key: string) => { const [year, month, day] = key.split('-').map(Number); return new Date(year!, month! - 1, day!, 12) }
const shifted = (key: string, offset: number) => { const date = dateOf(key); date.setDate(date.getDate() + offset); return dateKey(date) }
const todayKey = computed(() => dateKey(props.today))
const days = computed(() => new Map((props.daily ?? []).filter(day => day.date <= todayKey.value).map(day => [day.date, day])))
const available = computed(() => [...days.value.keys()].sort())
const months = computed(() => [...new Set(available.value.map(key => key.slice(0, 7)))])
const month = ref(todayKey.value.slice(0, 7))
const selected = ref(todayKey.value)
const focused = ref(todayKey.value)
const mode = ref<'month' | 'heat'>('month')
const calendar = ref<HTMLElement>()
const heatScroll = ref<HTMLElement>()
const weekdays = ['一', '二', '三', '四', '五', '六', '日']
watch([available, todayKey], () => {
  if (!days.value.has(selected.value)) selected.value = available.value.at(-1) ?? todayKey.value
  month.value = selected.value.slice(0, 7)
  focused.value = selected.value
}, { immediate: true })
const monthLabel = computed(() => { const [year, value] = month.value.split('-'); return `${year}年${Number(value)}月` })
const monthIndex = computed(() => months.value.indexOf(month.value))
const canPrevious = computed(() => monthIndex.value > 0)
const canNext = computed(() => monthIndex.value >= 0 && monthIndex.value < months.value.length - 1)
function moveMonth(offset: number) {
  const target = months.value[monthIndex.value + offset]
  if (!target) return
  month.value = target
  selected.value = available.value.filter(key => key.startsWith(target)).at(-1)!
  focused.value = selected.value
}
const monthCells = computed(() => {
  const first = `${month.value}-01`, date = dateOf(first)
  const leading = (date.getDay() + 6) % 7
  const length = new Date(date.getFullYear(), date.getMonth() + 1, 0).getDate()
  return Array.from({ length: Math.ceil((leading + length) / 7) * 7 }, (_, index) => cell(shifted(first, index - leading)))
})
const heatStart = computed(() => dateKey(new Date(props.today.getFullYear(), props.today.getMonth() - 11, 1, 12)))
const heatCells = computed(() => {
  const start = shifted(heatStart.value, -((dateOf(heatStart.value).getDay() + 6) % 7))
  const end = shifted(todayKey.value, 6 - ((dateOf(todayKey.value).getDay() + 6) % 7))
  const result = []
  for (let key = start; key <= end; key = shifted(key, 1)) {
    const day = cell(key), outside = key < heatStart.value || key > todayKey.value
    result.push({ ...day, outside, enabled: day.enabled && !outside })
  }
  return result
})
const heatWeeks = computed(() => heatCells.value.length / 7)
const heatLabels = computed(() => Array.from({ length: 12 }, (_, index) => {
  const first = dateKey(new Date(props.today.getFullYear(), props.today.getMonth() - 11 + index, 1, 12))
  const dayIndex = heatCells.value.findIndex(day => day.key === first)
  return { key: first, name: `${Number(first.slice(5, 7))}月`, column: Math.floor(dayIndex / 7) + 1 }
}))
function revealSelectedDay() {
  const scroll = heatScroll.value, item = scroll?.querySelector<HTMLElement>(`[data-date="${selected.value}"]`)
  if (!scroll || !item) return
  const viewport = scroll.getBoundingClientRect(), bounds = item.getBoundingClientRect()
  if (bounds.left < viewport.left + 3) scroll.scrollLeft -= viewport.left + 3 - bounds.left
  else if (bounds.right > viewport.right - 3) scroll.scrollLeft += bounds.right - viewport.right + 3
}
watch([mode, heatWeeks, selected], async () => {
  if (mode.value !== 'heat') return
  await nextTick()
  revealSelectedDay()
}, { flush: 'post' })
watch(heatScroll, (element, _previous, cleanup) => {
  if (!element || typeof ResizeObserver === 'undefined') return
  const observer = new ResizeObserver(revealSelectedDay)
  observer.observe(element)
  cleanup(() => observer.disconnect())
})
function resCount(day?: DailyStatVO) { return day?.resourceCount ?? 0 }
function hasDayActivity(day?: DailyStatVO) { return Boolean(day && (day.count > 0 || resCount(day) > 0)) }
function level(count: number, resources = 0) {
  const score = count + resources * 5
  return score === 0 ? 0 : score < 5 ? 1 : score < 15 ? 2 : score < 30 ? 3 : 4
}
function cell(key: string) {
  const value = days.value.get(key)
  return { key, number: Number(key.slice(8)), value, level: value ? level(value.count, resCount(value)) : 0, enabled: Boolean(value) && key <= todayKey.value }
}
const shownCells = computed(() => mode.value === 'month' ? monthCells.value : heatCells.value)
const selectedDay = computed(() => days.value.get(selected.value))
const selectedResourceCount = computed(() => resCount(selectedDay.value))
const selectedLabel = computed(() => `${Number(selected.value.slice(5, 7))}月${Number(selected.value.slice(8))}日 周${weekdays[(dateOf(selected.value).getDay() + 6) % 7]}`)
const accuracy = computed(() => selectedDay.value?.count ? Math.round(selectedDay.value.correct / selectedDay.value.count * 1000) / 10 : null)
const summaryDays = computed(() => mode.value === 'month' ? available.value.filter(key => key.startsWith(month.value)) : available.value.filter(key => key >= heatStart.value))
const activeDays = computed(() => summaryDays.value.filter(key => hasDayActivity(days.value.get(key))).length)
const total = computed(() => summaryDays.value.reduce((sum, key) => sum + days.value.get(key)!.count, 0))
const totalResources = computed(() => summaryDays.value.reduce((sum, key) => sum + resCount(days.value.get(key)), 0))
const range = computed(() => summaryDays.value.length ? mode.value === 'heat' ? `${summaryDays.value[0]!.replaceAll('-', '.')}—${summaryDays.value.at(-1)!.replaceAll('-', '.')}` : `${summaryDays.value[0]!.slice(5).replace('-', '.')}—${summaryDays.value.at(-1)!.slice(5).replace('-', '.')}` : '')
const tabStop = computed(() => shownCells.value.some(day => day.key === focused.value && day.enabled && (mode.value === 'heat' || day.key.startsWith(month.value))) ? focused.value : shownCells.value.find(day => day.enabled && (mode.value === 'heat' || day.key.startsWith(month.value)))?.key)
const usable = (day: ReturnType<typeof cell>) => day.enabled && (mode.value === 'heat' || day.key.startsWith(month.value))
function cellBadge(day: ReturnType<typeof cell>): string {
  if (!usable(day) || !day.value) return ''
  const q = day.value.count
  const r = resCount(day.value)
  if (q > 0 && r > 0) return `${q}题·${r}讲`
  if (q > 0) return `${q}题`
  if (r > 0) return `${r}讲`
  return ''
}
function label(day: ReturnType<typeof cell>) {
  if (day.key > todayKey.value) return `${day.key}${day.key === todayKey.value ? '，今天' : ''}，未来日期`
  if (!day.value) return `${day.key}${day.key === todayKey.value ? '，今天' : ''}，未提供统计`
  const r = resCount(day.value)
  const resourcePart = r > 0 ? `，阅读${r}份讲义` : ''
  return `${day.key}${day.key === todayKey.value ? '，今天' : ''}，答题${day.value.count}题，答对${day.value.correct}题${resourcePart}`
}
function choose(key: string) { selected.value = key; focused.value = key }
function changeMode(value: 'month' | 'heat') {
  mode.value = value
  if (value === 'heat' && selected.value < heatStart.value) selected.value = available.value.filter(key => key >= heatStart.value).at(-1) ?? todayKey.value
  month.value = selected.value.slice(0, 7)
  focused.value = selected.value
}
async function keyboard(event: KeyboardEvent, key: string) {
  let target: string | undefined
  const offsets = mode.value === 'month' ? { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 } : { ArrowLeft: -7, ArrowRight: 7, ArrowUp: -1, ArrowDown: 1 }
  if (event.key in offsets) target = shifted(key, offsets[event.key as keyof typeof offsets])
  else if (event.key === 'Home' || event.key === 'End') {
    const weekday = (dateOf(key).getDay() + 6) % 7
    const first = shifted(key, -weekday), last = shifted(first, 6)
    const week = available.value.filter(date => date >= first && date <= last && (mode.value === 'month' || date >= heatStart.value))
    target = event.key === 'Home' ? week[0] : week.at(-1)
  } else return
  event.preventDefault()
  if (!target || !days.value.has(target) || (mode.value === 'heat' && target < heatStart.value)) return
  focused.value = target
  if (mode.value === 'month') month.value = target.slice(0, 7)
  await nextTick()
  calendar.value?.querySelector<HTMLButtonElement>(`[data-date="${target}"]`)?.focus()
}
</script>

<template>
  <div ref="calendar" class="study-calendar">
    <header class="calendar-header">
      <h2 id="calendar-heading"><CalendarDays :size="18" aria-hidden="true" />学习日历</h2>
      <div v-if="mode === 'month'" class="month-navigation" aria-label="月份导航">
        <button type="button" :disabled="!canPrevious" aria-label="上个月" @click="moveMonth(-1)"><ChevronLeft :size="15" aria-hidden="true" /></button>
        <span aria-live="polite">{{ monthLabel }}</span>
        <button type="button" :disabled="!canNext" aria-label="下个月" @click="moveMonth(1)"><ChevronRight :size="15" aria-hidden="true" /></button>
      </div>
      <p v-else class="heat-period">近12个月</p>
      <div class="calendar-modes" role="group" aria-label="日历视图">
        <button type="button" :aria-pressed="mode === 'month'" @click="changeMode('month')">月历</button>
        <button type="button" :aria-pressed="mode === 'heat'" @click="changeMode('heat')">热力图</button>
      </div>
    </header>
    <template v-if="daily !== null && available.length">
      <div class="calendar-content" :class="{ 'is-heat': mode === 'heat' }">
        <div v-if="mode === 'month'" class="month-view">
          <div class="weekdays" aria-hidden="true"><span v-for="day in weekdays" :key="day">{{ day }}</span></div>
          <div class="month-grid" role="group" :aria-label="monthLabel + '学习日期'" :style="{ '--calendar-rows': monthCells.length / 7 }">
            <button v-for="day in monthCells" :key="day.key" type="button" :data-date="day.key" :disabled="!usable(day)" :tabindex="tabStop === day.key ? 0 : -1" :aria-label="label(day)" :aria-pressed="selected === day.key" :aria-current="day.key === todayKey ? 'date' : undefined" :class="{ 'is-outside': !day.key.startsWith(month), 'is-selected': selected === day.key, 'has-activity': hasDayActivity(day.value) }" :title="label(day)" @focus="focused = day.key" @click="choose(day.key)" @keydown="keyboard($event, day.key)">
              <span>{{ day.number }}</span><i v-if="day.key === todayKey" class="today-dot" aria-hidden="true" /><small v-if="cellBadge(day)">{{ cellBadge(day) }}</small>
            </button>
          </div>
        </div>
        <div v-else ref="heatScroll" class="heat-scroll" tabindex="0" role="region" aria-label="近12个月学习热力图，可横向滚动查看更早月份" :style="{ '--heat-weeks': heatWeeks }">
          <div class="heat-plot">
            <div class="heat-body"><div class="heat-weekdays" aria-hidden="true"><span v-for="(day,index) in weekdays" :key="day">{{ index % 2 === 0 ? day : '' }}</span></div><div class="heat-grid" role="group" aria-label="近12个月每日答题量"><button v-for="day in heatCells" :key="day.key" type="button" class="heat-day" :data-date="day.key" :data-intensity="day.value ? day.level : undefined" :disabled="!day.enabled" :tabindex="tabStop === day.key ? 0 : -1" :aria-label="label(day)" :aria-pressed="selected === day.key" :aria-current="day.key === todayKey ? 'date' : undefined" :aria-hidden="day.outside ? true : undefined" :title="label(day)" :class="{ 'is-selected': selected === day.key, 'is-outside-period': day.outside }" @focus="focused = day.key" @click="choose(day.key)" @keydown="keyboard($event, day.key)" /></div></div>
            <div class="heat-months" aria-hidden="true"><span v-for="(item,index) in heatLabels" :key="item.key" :style="{ gridColumn: `${item.column} / ${heatLabels[index + 1]?.column ?? heatWeeks + 1}` }">{{ item.name }}</span></div>
          </div>
        </div>
        <aside class="calendar-detail" aria-label="选中日期学习详情">
          <div class="selected-date"><h3>{{ selectedLabel }}</h3><span v-if="selected === todayKey" class="today-badge">今天</span></div>
          <div class="day-statistics" aria-live="polite" aria-atomic="true"><p v-if="selectedDay && selectedDay.count === 0 && selectedResourceCount > 0" class="selected-count"><span v-if="mode === 'heat'" class="heat-count-label">讲义</span><strong>{{ selectedResourceCount.toLocaleString('zh-CN') }}</strong> 份</p><p v-else class="selected-count"><span v-if="mode === 'heat'" class="heat-count-label">答题</span><strong>{{ selectedDay?.count.toLocaleString('zh-CN') ?? '—' }}</strong> 题</p><p class="detail-label">{{ selectedDay && selectedDay.count === 0 && selectedResourceCount > 0 ? '当日讲义' : '当日答题' }}</p><dl><div><dt>答对</dt><dd>{{ selectedDay?.correct.toLocaleString('zh-CN') ?? '—' }} 题</dd></div><div><dt>正确率</dt><dd>{{ accuracy === null ? '—' : `${accuracy}%` }}</dd></div><div v-if="totalResources > 0 || selectedResourceCount > 0"><dt>讲义</dt><dd>{{ selectedResourceCount.toLocaleString('zh-CN') }} 份</dd></div></dl><div class="day-progress" aria-hidden="true"><i :style="{ width: `${accuracy ?? 0}%` }" /></div></div>
          <RouterLink to="/subjects" class="calendar-continue learning-button">继续学习<ArrowRight :size="14" aria-hidden="true" /></RouterLink>
        </aside>
      </div>
      <footer class="calendar-footer"><div class="calendar-summary" :aria-label="`${range}统计：学习${activeDays}天，答题${total}题${totalResources > 0 ? `，讲义${totalResources}份` : ''}`"><span>学习 <strong>{{ activeDays }}</strong> 天</span><span>答题 <strong>{{ total.toLocaleString('zh-CN') }}</strong> 题</span><span v-if="totalResources > 0">讲义 <strong>{{ totalResources.toLocaleString('zh-CN') }}</strong> 份</span></div><span class="calendar-range">{{ range }}统计</span><div class="calendar-intensity" aria-label="学习活跃度颜色：从少到多"><span>少</span><i v-for="intensity in [0,1,2,3,4]" :key="intensity" :data-intensity="intensity" aria-hidden="true" /><span>多</span></div></footer>
    </template>
    <div v-else class="calendar-empty" role="status"><CalendarDays :size="28" aria-hidden="true" /><p>{{ daily === null ? '学习活动加载失败' : '暂无每日统计' }}</p><RouterLink to="/subjects" class="calendar-continue learning-button">开始学习<ArrowRight :size="14" aria-hidden="true" /></RouterLink></div>
  </div>
</template>

<style scoped>
.study-calendar { position:absolute; inset:var(--calendar-inset,22px); display:grid; grid-template-rows:auto minmax(0,1fr) auto; gap:10px; container-type:inline-size; min-width:0; color:var(--text-700); font-size:12px; line-height:1.5; }
.calendar-header { min-height:32px; display:grid; grid-template-columns:auto minmax(0,1fr) auto; align-items:center; gap:8px; min-width:0; }
.calendar-header h2 { display:flex; align-items:center; gap:7px; margin:0; color:var(--text-900); font-size:16px; font-weight:700; white-space:nowrap; line-height:1.6; }
.calendar-header h2 svg { color:var(--primary-700); flex-shrink:0; }
.month-navigation { display:flex; justify-content:center; align-items:center; gap:4px; min-width:0; font-variant-numeric:tabular-nums; }
.month-navigation span { color:var(--text-900); font-size:12px; font-weight:600; white-space:nowrap; }
.month-navigation button { display:grid; place-items:center; min-width:24px; min-height:26px; padding:0; border:1px solid var(--border-200); border-radius:50%; color:var(--primary-700); }
.month-navigation button:disabled { color:var(--text-500); opacity:.45; cursor:default; }
.calendar-modes { display:flex; padding:2px; border:1px solid var(--border-200); border-radius:6px; }
.calendar-modes button { padding:4px 9px; border-radius:4px; min-height:26px; font-size:11px; white-space:nowrap; color:var(--text-700); }
.calendar-modes button[aria-pressed='true'] { color:var(--primary-700); background:var(--primary-100); font-weight:600; box-shadow:inset 0 1px color-mix(in srgb,var(--bg-surface) 60%,transparent); }
.calendar-content { display:grid; grid-template-columns:minmax(0,1fr) minmax(112px,29%); gap:18px; min-height:0; }
.month-view { display:grid; grid-template-rows:22px minmax(0,1fr); min-width:0; min-height:0; }
.weekdays { display:grid; grid-template-columns:repeat(7,minmax(0,1fr)); text-align:center; color:var(--text-700); font-size:11px; }
.month-grid { display:grid; grid-template-columns:repeat(7,minmax(0,1fr)); grid-template-rows:repeat(var(--calendar-rows),minmax(0,1fr)); min-height:0; }
.month-grid button { position:relative; display:flex; flex-direction:column; justify-content:center; align-items:center; gap:1px; margin:1px; padding:1px; min-width:0; min-height:0; border-top:1px solid var(--border-200); border-radius:4px; font-size:12px; line-height:15px; font-variant-numeric:tabular-nums; color:var(--text-700); }
.month-grid button:disabled { cursor:default; color:var(--text-500); }
.month-grid button.is-outside { opacity:.48; }
.month-grid small { font-size:9px; line-height:11px; color:var(--primary-700); }
.month-grid button.has-activity { background:var(--primary-50); color:var(--primary-700); }
.month-grid button.is-selected { box-shadow:inset 0 0 0 1px var(--primary-500); background:var(--primary-100); color:var(--primary-700); font-weight:600; }
.today-dot { position:absolute; right:5px; top:4px; width:4.5px; height:4.5px; background:var(--jade-600); border-radius:50%; box-shadow:0 0 6px var(--jade-glow); }
.calendar-detail { display:flex; flex-direction:column; min-width:0; padding-left:16px; border-left:1px solid var(--border-200); }
.selected-date { display:flex; flex-wrap:wrap; align-items:center; gap:4px 7px; }
.selected-date h3 { color:var(--text-900); font-size:12px; font-weight:600; line-height:18px; margin:0; }
.today-badge { padding:0 5px; font-size:10px; line-height:18px; border-radius:10px; background:var(--primary-50); color:var(--primary-700); }
.selected-count { margin:8px 0 0; font-size:11px; color:var(--text-700); line-height:1.25; }
.selected-count strong { color:var(--text-900); font:600 30px/1.15 var(--font-display); font-variant-numeric:tabular-nums; overflow-wrap:anywhere; }
.detail-label { font-size:11px; margin:2px 0 8px; color:var(--text-700); }
.day-statistics dl { display:grid; gap:4px; margin:0; padding-top:7px; border-top:1px solid var(--border-200); font-size:11px; }
.day-statistics dl > div { display:flex; justify-content:space-between; flex-wrap:wrap; gap:2px 6px; }
.day-statistics dt,.day-statistics dd { margin:0; font-weight:400; font-variant-numeric:tabular-nums; }
.day-progress { height:4px; margin:9px 0 10px; border-radius:3px; background:var(--border-200); overflow:hidden; }
.day-progress i { display:block; height:100%; background:var(--jade-600); border-radius:inherit; }
.calendar-continue.learning-button { min-height:30px; padding:4px 9px; border-radius:5px; gap:5px; font-size:11px; line-height:20px; width:100%; margin-top:auto; }
.calendar-footer { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; column-gap:8px; row-gap:3px; border-top:1px solid var(--border-200); padding-top:6px; font-size:10px; line-height:16px; min-width:0; }
.calendar-summary { display:flex; gap:12px; white-space:nowrap; }
.calendar-summary strong { margin-inline:2px; color:var(--primary-700); font-weight:600; font-size:15px; font-variant-numeric:tabular-nums; }
.calendar-range { color:var(--text-700); font-variant-numeric:tabular-nums; font-size:9px; white-space:nowrap; }
.calendar-intensity { display:flex; gap:3px; align-items:center; color:var(--text-700); }
.calendar-intensity i { width:8px; height:8px; border-radius:2px; }
[data-intensity='0'] { background:var(--surface-raised); }
[data-intensity='1'] { background:color-mix(in srgb,var(--jade-600) 24%,var(--bg-surface)); }
[data-intensity='2'] { background:color-mix(in srgb,var(--jade-600) 48%,var(--bg-surface)); }
[data-intensity='3'] { background:color-mix(in srgb,var(--jade-600) 74%,var(--bg-surface)); }
[data-intensity='4'] { background:var(--jade-600); }
.heat-period { text-align:center; margin:0; color:var(--text-700); font-size:11px; }
.calendar-content.is-heat { grid-template-columns:minmax(0,1fr); grid-template-rows:minmax(0,1fr) auto; gap:12px; }
.heat-scroll { min-width:0; min-height:0; overflow-x:auto; padding:3px; margin:-3px; display:flex; align-items:center; scrollbar-width:thin; scrollbar-color:var(--primary-100) transparent; }
.heat-plot { width:100%; min-width:calc(var(--heat-weeks) * 9px + 15px); flex-shrink:0; }
.heat-body { display:flex; gap:6px; width:100%; }
.heat-weekdays { width:9px; flex-shrink:0; display:grid; grid-template-rows:repeat(7,minmax(0,1fr)); gap:2px; align-items:center; color:var(--text-700); font-size:8px; line-height:1; }
.heat-grid { flex:1; min-width:0; display:grid; grid-auto-flow:column; grid-template-columns:repeat(var(--heat-weeks),minmax(7px,1fr)); grid-template-rows:repeat(7,1fr); gap:2px; }
.heat-grid button { position:relative; aspect-ratio:3 / 4; min-width:0; min-height:0; padding:0; border-radius:2px; }
.heat-grid button[data-intensity='0'] { background:color-mix(in srgb,var(--text-700) 7%,var(--bg-surface)); }
.heat-grid button:disabled { background:transparent; border:1px dashed var(--border-200); cursor:default; }
.heat-grid button.is-outside-period { visibility:hidden; }
.heat-grid button.is-selected { outline:1px solid var(--primary-700); outline-offset:1px; }
.heat-grid button:not(:disabled):hover { outline:1px solid var(--primary-700); outline-offset:1px; }
.heat-months { display:grid; grid-template-columns:repeat(var(--heat-weeks),minmax(0,1fr)); gap:2px; padding-left:15px; margin-top:8px; color:var(--text-700); font-size:9px; line-height:14px; }
.heat-months span { min-width:0; white-space:nowrap; }
.heat-months span:last-child { text-align:right; }
.is-heat .calendar-detail { display:grid; grid-template-columns:minmax(94px,1fr) auto auto; align-items:center; gap:10px; padding:10px 0 0; border-left:0; border-top:1px solid var(--border-200); }
.is-heat .day-statistics { display:flex; align-items:center; gap:12px; }
.is-heat .selected-count { display:flex; align-items:baseline; gap:3px; margin:0; font-size:10px; white-space:nowrap; }
.is-heat .selected-count strong { font-size:18px; }
.heat-count-label { color:var(--text-700); font-size:10px; }
.is-heat .detail-label,.is-heat .day-progress { display:none; }
.is-heat .day-statistics dl { display:flex; gap:10px; border:0; padding:0; font-size:10px; }
.is-heat .day-statistics dl > div { flex-direction:column; gap:2px; }
.is-heat .calendar-continue { width:auto; margin:0; }
.study-calendar :is(button,a):focus-visible { outline:2px solid var(--primary-600); outline-offset:1px; z-index:1; }
.study-calendar button:not(:disabled):not(.heat-day):hover { background:var(--primary-100); color:var(--primary-700); }
.calendar-empty { grid-row:2 / -1; display:flex; align-items:center; justify-content:center; flex-direction:column; gap:14px; color:var(--text-700); text-align:center; }
.calendar-empty svg { color:var(--primary-700); }
.calendar-empty .calendar-continue { max-width:140px; margin-top:0; }
@container (max-width:560px) {
 .is-heat .calendar-detail { grid-template-columns:minmax(0,1fr) auto; gap:4px 8px; }
 .is-heat .selected-date { grid-row:1; grid-column:1; }
 .is-heat .day-statistics { grid-row:2; grid-column:1; }
 .is-heat .day-statistics dl > div { flex-direction:row; gap:4px; }
 .is-heat .calendar-continue { grid-column:2; grid-row:1 / span 2; }
}
@container (max-width:420px) {
 .calendar-header { grid-template-columns:1fr auto; grid-template-rows:28px 26px; }
 .calendar-header h2 { font-size:14px; }
 .month-navigation { grid-column:1 / -1; grid-row:2; }
 .calendar-modes { grid-column:2; grid-row:1; }
 .calendar-content { gap:9px; grid-template-columns:minmax(0,1fr) 106px; }
 .calendar-detail { padding-left:10px; }
 .selected-date h3 { font-size:11px; }
 .selected-count { margin-top:4px; }
 .selected-count strong { font-size:26px; }
 .detail-label { margin-bottom:5px; }
 .day-statistics dl { gap:2px; padding-top:5px; }
 .day-progress { margin-block:6px 7px; }
 .calendar-footer { column-gap:6px; }
 .calendar-summary { gap:8px; }
 .heat-period { grid-column:1 / -1; grid-row:2; }
 .calendar-content.is-heat { gap:8px; }
 .is-heat .calendar-detail { grid-template-columns:minmax(0,1fr) auto; gap:4px 8px; padding-top:8px; }
 .is-heat .selected-date { grid-row:1; grid-column:1; }
 .is-heat .day-statistics { grid-row:2; grid-column:1; gap:10px; }
 .is-heat .day-statistics dl > div { flex-direction:row; gap:4px; }
 .is-heat .selected-count strong { font-size:15px; }
 .is-heat .calendar-continue { grid-column:2; grid-row:1 / span 2; }
 .today-dot { right:3px; top:3px; }
}
</style>
