<script setup lang="ts">
import { Flag, Grid2X2 } from 'lucide-vue-next'

const props = defineProps<{
  total: number
  currentIndex: number
  /** 每题是否已保存（已提交判分） */
  answered: boolean[]
  /** 每题是否已作答但未保存（有草稿、未提交） */
  drafted?: boolean[]
  /** 每题是否标记复查 */
  marked: boolean[]
  /** 查看答案时只用于浏览题目与参考答案，不显示作答进度。 */
  answerReview?: boolean
  viewed?: boolean[]
  disabled?: boolean
}>()

const emit = defineEmits<{ jump: [index: number] }>()

function cellClass(index: number): string[] {
  const classes: string[] = []
  if (index === props.currentIndex) classes.push('is-current')
  else if (props.answerReview) {
    if (props.viewed?.[index]) classes.push('is-review')
  }
  else if (props.answered[index]) classes.push('is-answered')
  else if (props.drafted?.[index]) classes.push('is-drafted')
  if (!props.answerReview && props.marked[index]) classes.push('is-marked')
  return classes
}

function cellLabel(index: number): string {
  if (props.answerReview) return `第 ${index + 1} 题，${props.viewed?.[index] ? '本次已查看' : '本次未查看'}`
  return `第 ${index + 1} 题${props.answered[index] ? '，已保存' : props.drafted?.[index] ? '，已作答未保存' : '，未作答'}${props.marked[index] ? '，已标记' : ''}`
}

/** 方向键导航（可访问性硬指标：网格支持方向键） */
function onKeydown(event: KeyboardEvent, index: number) {
  if (props.disabled) return
  const cols = 6
  let next = -1
  switch (event.key) {
    case 'ArrowRight': next = index + 1; break
    case 'ArrowLeft': next = index - 1; break
    case 'ArrowDown': next = index + cols; break
    case 'ArrowUp': next = index - cols; break
    default: return
  }
  event.preventDefault()
  if (next >= 0 && next < props.total) {
    emit('jump', next)
    const grid = (event.currentTarget as HTMLElement).parentElement
    const target = grid?.children[next] as HTMLElement | undefined
    target?.focus()
  }
}
</script>

<template>
  <aside class="palette" :aria-label="answerReview ? '答案导航' : '题目导航'">
    <div class="palette-heading"><h2 class="palette-title"><Grid2X2 :size="19" aria-hidden="true" />{{ answerReview ? '答案导航' : '答题卡' }}</h2><span>共 {{ total }} 题</span></div>

    <ul class="palette-legend" aria-hidden="true">
      <template v-if="answerReview">
        <li><span class="dot is-review" />已查看</li>
        <li><span class="dot is-current" />当前题</li>
        <li><span class="dot is-blank" />未查看</li>
      </template>
      <template v-else>
        <li><span class="dot is-answered" />已保存</li>
        <li><span class="dot is-drafted" />未保存</li>
        <li><span class="dot is-blank" />未作答</li>
        <li><span class="dot is-marked" />标记</li>
      </template>
    </ul>

    <div class="palette-grid" role="group" aria-label="跳转到指定题目">
      <button
        v-for="(_, i) in total"
        :key="i"
        type="button"
        class="palette-cell"
        :class="cellClass(i)"
        :aria-label="cellLabel(i)"
        :disabled="disabled"
        :data-question-index="i"
        :aria-current="i === currentIndex ? 'true' : undefined"
        @click="emit('jump', i)"
        @keydown="onKeydown($event, i)"
      >
        <Flag v-if="!answerReview && marked[i]" class="palette-mark" :size="9" aria-hidden="true" />
        {{ i + 1 }}
      </button>
    </div>

  </aside>
</template>

<style scoped>
.palette { --palette-gold: #7a5516; --palette-red: #b13c34; min-width: 0; }
html.dark .palette { --palette-gold: var(--accent-700); --palette-red: var(--danger-600); }
.palette-heading { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 8px; margin-bottom: 22px; }
.palette-heading > span { color: var(--text-500); font-size: 12px; }
.palette-title { display: flex; align-items: center; gap: 9px; color: var(--text-900); font-size: 16px; font-weight: 700; }
.palette-title svg { color: var(--jade-600); }
.palette-legend { display: flex; flex-wrap: wrap; gap: 10px 14px; margin-bottom: 18px; color: var(--text-500); font-size: 11px; line-height: 18px; }
.palette-legend li { display: flex; align-items: center; gap: 6px; }
.dot { width: 10px; height: 10px; border-radius: 3px; flex-shrink: 0; }
.dot.is-answered, .dot.is-review { background: var(--jade-soft); border: 1px solid var(--jade-600); }
.dot.is-drafted { background: var(--accent-100); border: 1px solid var(--palette-gold); }
.dot.is-blank { background: var(--bg-surface); border: 1px solid var(--border-200); }
.dot.is-current { background: var(--primary-600); }
.dot.is-marked { background: var(--palette-red); }
.palette-grid { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 8px; max-height: max(180px, calc(100svh - 300px)); overflow-y: auto; padding: 4px; margin: -4px; scrollbar-color: var(--border-200) transparent; }
.palette-cell { position: relative; display: grid; place-items: center; min-width: 0; min-height: 36px; border: 1px solid var(--border-200); border-radius: 7px; background: var(--bg-surface); color: var(--text-700); font-family: var(--font-mono); font-size: 12.5px; font-weight: 500; font-variant-numeric: tabular-nums; transition: background-color 150ms ease, border-color 150ms ease, color 150ms ease; }
.palette-cell:hover { border-color: var(--ring-hover); color: var(--text-900); }
.palette-cell.is-answered, .palette-cell.is-review { background: var(--jade-soft); border-color: var(--jade-ring); color: var(--jade-700); font-weight: 600; }
.palette-cell.is-drafted { border-color: var(--palette-gold); background: var(--accent-100); color: var(--palette-gold); }
.palette-cell.is-marked { border-color: var(--palette-red); background: var(--danger-50); color: var(--palette-red); }
.palette-mark { position: absolute; top: 3px; right: 3px; color: var(--palette-red); fill: var(--palette-red); }
.palette-cell.is-current { background: var(--btn-primary-bg); border-color: var(--primary-600); color: var(--btn-primary-fg); box-shadow: var(--btn-primary-shadow); font-weight: 700; }
.palette-cell.is-current.is-marked, html.dark .palette-cell.is-current.is-marked { color: var(--palette-red); background: var(--danger-50); border-color: var(--palette-red); outline: 2px solid var(--primary-600); outline-offset: 2px; }
.palette-cell:disabled { cursor: wait; opacity: .65; }
@media (max-width: 950px) { .palette-grid { max-height: 240px; } }
</style>
