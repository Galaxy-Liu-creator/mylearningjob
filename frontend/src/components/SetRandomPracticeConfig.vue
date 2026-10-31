<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { QuestionSetVO, QuestionType, QuestionTypeCountVO } from '@/types/api'

const props = withDefaults(
  defineProps<{
    open: boolean
    set: QuestionSetVO | null
    typeCounts: QuestionTypeCountVO[]
    loading?: boolean
    starting?: boolean
  }>(),
  { loading: false, starting: false },
)

const emit = defineEmits<{
  close: []
  start: [config: { count: number; types: QuestionType[] }]
}>()

const TYPE_LABELS: Record<QuestionType, string> = {
  SINGLE: '单选题',
  MULTIPLE: '多选题',
  JUDGE: '判断题',
  ESSAY: '简答题',
}

const count = ref(10)
const selectedTypes = ref<QuestionType[]>([])

const selectableTypes = computed(() => props.typeCounts.filter((item) => item.count > 0))
const availableCount = computed(() =>
  props.typeCounts
    .filter((item) => selectedTypes.value.includes(item.type))
    .reduce((sum, item) => sum + item.count, 0),
)
const minCount = computed(() => Math.max(selectedTypes.value.length, 1))
const quickCounts = computed(() => {
  const maximum = Math.min(availableCount.value, 50)
  return [...new Set([10, 20, 30, 40, maximum])]
    .filter((item) => item >= minCount.value && item > 0 && item <= maximum)
    .sort((a, b) => a - b)
})
const canStart = computed(() =>
  selectedTypes.value.length > 0
  && count.value >= minCount.value
  && count.value <= availableCount.value
  && count.value <= 50,
)
const validationText = computed(() => {
  if (selectedTypes.value.length === 0) return '请至少选择一种题型。'
  if (count.value < minCount.value) return `题量至少为 ${minCount.value}，以保证每种已选题型都能参与抽取。`
  if (count.value > availableCount.value) return `所选题型共 ${availableCount.value} 题，无法组成 ${count.value} 题练习。`
  return ''
})

function clampCount() {
  const maximum = Math.min(availableCount.value, 50)
  if (maximum === 0) {
    count.value = 1
    return
  }
  count.value = Math.min(Math.max(Number(count.value) || minCount.value, minCount.value), maximum)
}

function resetForm() {
  selectedTypes.value = selectableTypes.value.map((item) => item.type)
  const total = Math.min(availableCount.value, 50)
  count.value = total >= 10 ? 10 : Math.max(minCount.value, total)
  clampCount()
}

function toggleType(type: QuestionType) {
  if (selectedTypes.value.includes(type)) {
    selectedTypes.value = selectedTypes.value.filter((item) => item !== type)
  } else {
    selectedTypes.value = [...selectedTypes.value, type]
  }
  clampCount()
}

function submit() {
  if (!canStart.value) return
  emit('start', { count: count.value, types: selectedTypes.value })
}

watch(() => [props.open, props.loading, props.typeCounts] as const, ([open, loading]) => { if (open && !loading) resetForm() }, { immediate: true, deep: true })
</script>
<template>
  <div class="practice-config" :aria-busy="loading || starting">
    <p v-if="loading" role="status">正在读取题型…</p>
    <div v-else class="random-config">
      <fieldset><legend>题型</legend><label v-for="item in typeCounts" :key="item.type" class="type-choice"><input type="checkbox" :checked="selectedTypes.includes(item.type)" :disabled="!item.count || starting" @change="toggleType(item.type)" /><span>{{ TYPE_LABELS[item.type] }}</span><span>{{ item.count }} 题</span></label></fieldset>
      <fieldset><legend>题量</legend><div class="count-choices"><button v-for="option in quickCounts" :key="option" type="button" :aria-pressed="count === option" :disabled="starting" @click="count = option">{{ option }} 题</button></div><label class="count-label" for="set-random-count">自定义题量<input id="set-random-count" v-model.number="count" type="number" :min="minCount" :max="Math.min(availableCount, 50)" :disabled="starting" @change="clampCount" @blur="clampCount" /></label><p class="available">可选 {{ availableCount }} 题</p></fieldset>
      <p v-if="validationText" role="status" class="validation">{{ validationText }}</p>
    </div>
<div class="random-actions"><button type="button" class="learning-button is-outline" :disabled="starting" @click="emit('close')">取消</button><button type="button" class="learning-button" :disabled="loading || starting || !canStart" @click="submit">{{ starting ? '准备中…' : '开始练习' }}</button></div>
  </div>
</template>
<style scoped>
.random-config { color:var(--text-700); }
fieldset { border:0; padding:0; margin:16px 0 24px; min-width:0; }
legend { font-size:14px; font-weight:600; margin-bottom:12px; }
.type-choice { display:flex; align-items:center; gap:12px; min-height:42px; font-size:14px; }
.type-choice span:last-child { margin-left:auto; }
.type-choice input { width:17px; height:17px; accent-color:var(--primary-600); }
.count-choices { display:flex; flex-wrap:wrap; gap:8px; margin-bottom:16px; }
.count-choices button { min-height:40px; padding:8px 16px; border:1px solid var(--border-200); border-radius:6px; background:var(--bg-surface); color:var(--text-700); }
.count-choices button[aria-pressed='true'] { border-color:var(--primary-600); color:var(--primary-700); background:var(--primary-50); }
.count-label { display:flex; align-items:center; gap:16px; font-size:14px; }
.count-label input { width:90px; padding:8px 10px; border:1px solid var(--border-200); border-radius:6px; background:var(--bg-surface); color:var(--text-900); font:inherit; }
.available,.validation { font-size:13px; color:var(--text-700); margin-top:12px; }
.random-config :is(input,button):focus-visible { outline:2px solid var(--primary-600); outline-offset:3px; }
.random-actions { display: flex; align-items: center; justify-content: flex-end; gap: 12px; padding-top: 20px; border-top: 1px solid var(--border-200); }
.random-config fieldset { display: flex; flex-wrap: wrap; gap: 10px; }
.random-config legend { width: 100%; }
.type-choice { padding: 9px 12px; border: 1px solid var(--border-200); border-radius: 7px; flex: 1 1 130px; }
.type-choice:has(input:checked) { background: var(--primary-50); border-color: var(--primary-600); }
.type-choice span:last-child { font-size: 12px; color: var(--text-500); }
.count-choices, .count-label { flex-basis: 100%; }
</style>
