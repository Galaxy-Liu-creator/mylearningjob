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
const heatCells = computed(() => {
  if (!available.value.length) return []
  const first = available.value[0]!, last = available.value.at(-1)!
  const start = shifted(first, -((dateOf(first).getDay() + 6) % 7))
  const end = shifted(last, 6 - ((dateOf(last).getDay() + 6) % 7))
  const result = []
  for (let key = start; key <= end; key = shifted(key, 1)) result.push(cell(key))
  return result
})
const heatWeeks = computed(() => heatCells.value.length / 7)
const heatLabels = computed(() => heatCells.value.filter((_, index) => index % 7 === 0).map(day => `${Number(day.key.slice(5, 7))}/${Number(day.key.slice(8))}`))
function level(count: number) { return count === 0 ? 0 : count < 5 ? 1 : count < 15 ? 2 : count < 30 ? 3 : 4 }
function cell(key: string) {
  const value = days.value.get(key)
  return { key, number: Number(key.slice(8)), value, level: value ? level(value.count) : 0, enabled: Boolean(value) && key <= todayKey.value }
}
const shownCells = computed(() => mode.value === 'month' ? monthCells.value : heatCells.value)
const selectedDay = computed(() => days.value.get(selected.value))
const selectedLabel = computed(() => `${Number(selected.value.slice(5, 7))}月${Number(selected.value.slice(8))}日 周${weekdays[(dateOf(selected.value).getDay() + 6) % 7]}`)
const accuracy = computed(() => selectedDay.value?.count ? Math.round(selectedDay.value.correct / selectedDay.value.count * 1000) / 10 : null)
const summaryDays = computed(() => mode.value === 'month' ? available.value.filter(key => key.startsWith(month.value)) : available.value)
const activeDays = computed(() => summaryDays.value.filter(key => days.value.get(key)!.count > 0).length)
const total = computed(() => summaryDays.value.reduce((sum, key) => sum + days.value.get(key)!.count, 0))
const range = computed(() => summaryDays.value.length ? `${summaryDays.value[0]!.slice(5).replace('-', '.')}—${summaryDays.value.at(-1)!.slice(5).replace('-', '.')}` : '')
const tabStop = computed(() => shownCells.value.some(day => day.key === focused.value && day.enabled && (mode.value === 'heat' || day.key.startsWith(month.value))) ? focused.value : shownCells.value.find(day => day.enabled && (mode.value === 'heat' || day.key.startsWith(month.value)))?.key)
const usable = (day: ReturnType<typeof cell>) => day.enabled && (mode.value === 'heat' || day.key.startsWith(month.value))
function label(day: ReturnType<typeof cell>) {
  const state = day.key > todayKey.value ? '未来日期' : !day.value ? '未提供统计' : `答题${day.value.count}题，答对${day.value.correct}题`
  return `${day.key}${day.key === todayKey.value ? '，今天' : ''}，${state}`
}
function choose(key: string) { selected.value = key; focused.value = key }
function changeMode(value: 'month' | 'heat') {
  mode.value = value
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
    const week = available.value.filter(date => date >= first && date <= last)
    target = event.key === 'Home' ? week[0] : week.at(-1)
  } else return
  event.preventDefault()
  if (!target || !days.value.has(target)) return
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
      <div class="month-navigation" aria-label="月份导航">
        <button type="button" :disabled="!canPrevious || mode === 'heat'" aria-label="上个月" @click="moveMonth(-1)"><ChevronLeft :size="15" aria-hidden="true" /></button>
        <span aria-live="polite">{{ mode === 'month' ? monthLabel : `近${available.length}天` }}</span>
        <button type="button" :disabled="!canNext || mode === 'heat'" aria-label="下个月" @click="moveMonth(1)"><ChevronRight :size="15" aria-hidden="true" /></button>
      </div>
      <div class="calendar-modes" role="group" aria-label="日历视图">
        <button type="button" :aria-pressed="mode === 'month'" @click="changeMode('month')">月历</button>
        <button type="button" :aria-pressed="mode === 'heat'" @click="changeMode('heat')">热力图</button>
      </div>
    </header>
    <template v-if="daily !== null && available.length">
      <div class="calendar-content">
        <div v-if="mode === 'month'" class="month-view">
          <div class="weekdays" aria-hidden="true"><span v-for="day in weekdays" :key="day">{{ day }}</span></div>
          <div class="month-grid" role="group" :aria-label="monthLabel + '学习日期'" :style="{ '--calendar-rows': monthCells.length / 7 }">
            <button v-for="day in monthCells" :key="day.key" type="button" :data-date="day.key" :disabled="!usable(day)" :tabindex="tabStop === day.key ? 0 : -1" :aria-label="label(day)" :aria-pressed="selected === day.key" :aria-current="day.key === todayKey ? 'date' : undefined" :class="{ 'is-outside': !day.key.startsWith(month), 'is-selected': selected === day.key, 'has-activity': day.value && day.value.count > 0 }" :title="label(day)" @focus="focused = day.key" @click="choose(day.key)" @keydown="keyboard($event, day.key)">
              <span>{{ day.number }}</span><i v-if="day.key === todayKey" class="today-dot" aria-hidden="true" /><small v-if="usable(day) && day.value!.count > 0">{{ day.value!.count }}题</small>
            </button>
          </div>
        </div>
        <div v-else class="heat-view" :style="{ '--heat-weeks': heatWeeks }">
          <div class="heat-months" aria-hidden="true" :style="{ '--heat-weeks': heatWeeks }"><span v-for="name in heatLabels" :key="name">{{ name }}</span></div>
          <div class="heat-body"><div class="heat-weekdays" aria-hidden="true"><span v-for="day in weekdays" :key="day">{{ day }}</span></div><div class="heat-grid" role="group" aria-label="已载入日期学习热力图" :style="{ '--heat-weeks': heatWeeks }"><button v-for="day in heatCells" :key="day.key" type="button" :data-date="day.key" :data-intensity="day.value ? day.level : undefined" :disabled="!day.enabled" :tabindex="tabStop === day.key ? 0 : -1" :aria-label="label(day)" :aria-pressed="selected === day.key" :aria-current="day.key === todayKey ? 'date' : undefined" :title="label(day)" :class="{ 'is-selected': selected === day.key }" @focus="focused = day.key" @click="choose(day.key)" @keydown="keyboard($event, day.key)"><span>{{ day.number }}</span><i v-if="day.key === todayKey" class="today-dot" aria-hidden="true" /></button></div></div>
        </div>
        <aside class="calendar-detail" aria-label="选中日期学习详情">
          <div class="selected-date"><h3>{{ selectedLabel }}</h3><span v-if="selected === todayKey" class="today-badge">今天</span></div>
          <div class="day-statistics" aria-live="polite" aria-atomic="true"><p class="selected-count"><strong>{{ selectedDay?.count.toLocaleString('zh-CN') ?? '—' }}</strong> 题</p><p class="detail-label">当日答题</p><dl><div><dt>答对</dt><dd>{{ selectedDay?.correct.toLocaleString('zh-CN') ?? '—' }} 题</dd></div><div><dt>正确率</dt><dd>{{ accuracy === null ? '—' : `${accuracy}%` }}</dd></div></dl><div class="day-progress" aria-hidden="true"><i :style="{ width: `${accuracy ?? 0}%` }" /></div></div>
          <RouterLink to="/subjects" class="calendar-continue learning-button">继续学习<ArrowRight :size="14" aria-hidden="true" /></RouterLink>
        </aside>
      </div>
      <footer class="calendar-footer"><div class="calendar-summary" :aria-label="`${range}统计：学习${activeDays}天，答题${total}题`"><span>学习 <strong>{{ activeDays }}</strong> 天</span><span>答题 <strong>{{ total.toLocaleString('zh-CN') }}</strong> 题</span></div><span class="calendar-range">{{ range }}统计</span><div class="calendar-intensity" aria-label="答题量颜色：0题、1至4题、5至14题、15至29题、30题及以上"><span>少</span><i v-for="intensity in [0,1,2,3,4]" :key="intensity" :data-intensity="intensity" aria-hidden="true" /><span>多</span></div></footer>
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
.today-dot { position:absolute; right:5px; top:4px; width:4px; height:4px; background:var(--primary-600); border-radius:50%; }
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
.day-progress i { display:block; height:100%; background:var(--primary-600); border-radius:inherit; }
.calendar-continue.learning-button { min-height:30px; padding:4px 9px; border-radius:5px; gap:5px; font-size:11px; line-height:20px; width:100%; margin-top:auto; }
.calendar-footer { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; column-gap:8px; row-gap:3px; border-top:1px solid var(--border-200); padding-top:6px; font-size:10px; line-height:16px; min-width:0; }
.calendar-summary { display:flex; gap:12px; white-space:nowrap; }
.calendar-summary strong { margin-inline:2px; color:var(--primary-700); font-weight:600; font-size:15px; font-variant-numeric:tabular-nums; }
.calendar-range { color:var(--text-700); font-variant-numeric:tabular-nums; font-size:9px; white-space:nowrap; }
.calendar-intensity { display:flex; gap:3px; align-items:center; color:var(--text-700); }
.calendar-intensity i { width:8px; height:8px; border-radius:2px; }
[data-intensity='0'] { background:var(--primary-50); }
[data-intensity='1'] { background:color-mix(in srgb,var(--primary-600) 25%,var(--bg-surface)); }
[data-intensity='2'] { background:color-mix(in srgb,var(--primary-600) 50%,var(--bg-surface)); }
[data-intensity='3'] { background:color-mix(in srgb,var(--primary-600) 75%,var(--bg-surface)); }
[data-intensity='4'] { background:var(--primary-600); }
.heat-view { display:flex; flex-direction:column; align-items:center; justify-content:center; gap:7px; min-width:0; min-height:0; }
.heat-months { display:grid; grid-template-columns:repeat(var(--heat-weeks),minmax(0,1fr)); gap:4px; padding-left:16px; width:100%; max-width:calc(var(--heat-weeks) * 28px + 16px); color:var(--text-700); font-size:9px; text-align:center; }
.heat-body { display:flex; gap:7px; min-height:0; width:100%; max-width:calc(var(--heat-weeks) * 28px + 16px); }
.heat-weekdays { flex-shrink:0; width:9px; display:grid; grid-template-rows:repeat(7,24px); gap:4px; align-items:center; font-size:10px; color:var(--text-700); }
.heat-grid { flex:1; min-width:0; display:grid; grid-auto-flow:column; grid-template-columns:repeat(var(--heat-weeks),minmax(0,1fr)); grid-template-rows:repeat(7,24px); gap:4px; }
.heat-grid button { position:relative; min-width:0; min-height:0; padding:0; border-radius:3px; color:var(--text-900); font-size:9px; line-height:1; font-variant-numeric:tabular-nums; }
.heat-grid button[data-intensity='3'],.heat-grid button[data-intensity='4'] { color:var(--bg-surface); }
.heat-grid button:disabled { background:transparent; border:1px dashed var(--border-200); color:var(--text-500); opacity:.5; cursor:default; }
.heat-grid button.is-selected { outline:1px solid var(--primary-700); outline-offset:2px; }
.heat-grid .today-dot { right:2px; top:2px; width:3px; height:3px; background:currentColor; }
.study-calendar :is(button,a):focus-visible { outline:2px solid var(--primary-600); outline-offset:1px; z-index:1; }
.study-calendar button:not(:disabled):hover { background:var(--primary-100); color:var(--primary-700); }
.calendar-empty { grid-row:2 / -1; display:flex; align-items:center; justify-content:center; flex-direction:column; gap:14px; color:var(--text-700); text-align:center; }
.calendar-empty svg { color:var(--primary-700); }
.calendar-empty .calendar-continue { max-width:140px; margin-top:0; }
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
 .heat-grid { grid-template-rows:repeat(7,19px); gap:3px; }
 .heat-body,.heat-months { max-width:calc(var(--heat-weeks) * 22px + 16px); }
 .heat-months { gap:3px; }
 .heat-weekdays { grid-template-rows:repeat(7,19px); gap:3px; }
 .heat-view { gap:3px; }
 .today-dot { right:3px; top:3px; }
}
</style>
