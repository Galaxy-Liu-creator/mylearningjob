<script setup lang="ts">
import { computed } from 'vue'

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
}>()

const emit = defineEmits<{ jump: [index: number] }>()

const answeredCount = computed(() => props.answered.filter(Boolean).length)
const viewedCount = computed(() => (props.answerReview ? props.total : answeredCount.value))
const progressPct = computed(() =>
  props.total === 0 ? 0 : Math.round((viewedCount.value / props.total) * 100),
)

function cellClass(index: number): string[] {
  const classes: string[] = []
  if (index === props.currentIndex) classes.push('is-current')
  else if (props.answerReview) classes.push('is-review')
  else if (props.marked[index]) classes.push('is-marked')
  else if (props.answered[index]) classes.push('is-answered')
  else if (props.drafted?.[index]) classes.push('is-drafted')
  return classes
}

function cellLabel(index: number): string {
  if (props.answerReview) return `第 ${index + 1} 题，答案查看`
  return `第 ${index + 1} 题${props.answered[index] ? '，已保存' : props.drafted?.[index] ? '，已作答未保存' : '，未作答'}${props.marked[index] ? '，已标记' : ''}`
}

/** 方向键导航（可访问性硬指标：网格支持方向键） */
function onKeydown(event: KeyboardEvent, index: number) {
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
    <h3 class="palette-title">{{ answerReview ? '答案导航' : '题目导航' }}</h3>

    <ul class="palette-legend" aria-hidden="true">
      <template v-if="answerReview">
        <li><span class="dot is-review" />参考答案</li>
        <li><span class="dot is-current" />当前查看</li>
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
        :aria-current="i === currentIndex ? 'true' : undefined"
        @click="emit('jump', i)"
        @keydown="onKeydown($event, i)"
      >
        {{ i + 1 }}
      </button>
    </div>

    <div class="palette-progress">
      <span class="progress-text">{{ answerReview ? '浏览' : '进度' }} <strong class="font-mono">{{ viewedCount }}/{{ total }}</strong></span>
      <div
        class="progress-track"
        role="progressbar"
        :aria-valuenow="viewedCount"
        aria-valuemin="0"
        :aria-valuemax="total"
        :aria-label="answerReview ? '答案浏览进度' : '答题进度'"
      >
        <div class="progress-fill" :style="{ width: `${progressPct}%` }" />
      </div>
    </div>
  </aside>
</template>

<style scoped>
.palette {
  padding: 16px 0;
  border-top: 1px solid var(--border-200);
  border-bottom: 1px solid var(--border-200);
}

.palette-title {
  font-size: 15px;
  font-weight: 700;
  margin-bottom: 12px;
}

.palette-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 14px;
  margin-bottom: 16px;
  font-size: 12px;
  color: var(--text-500);
}

.palette-legend li {
  display: flex;
  align-items: center;
  gap: 6px;
}

.dot {
  width: 10px;
  height: 10px;
  border-radius: 3px;
}

.dot.is-answered { background: var(--primary-600); }
.dot.is-drafted { background: var(--bg-surface); border: 1.5px solid var(--accent-500); }
.dot.is-blank { background: var(--bg-surface); border: 1px solid var(--border-200); }
.dot.is-current { background: var(--ink-800); }
.dot.is-marked { background: var(--accent-500); }
.dot.is-review { background: var(--primary-100); border: 1px solid var(--primary-600); }

.palette-grid {
  display: grid;
  grid-template-columns: repeat(6, 36px);
  gap: 10px;
}

.palette-cell {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 4px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  font-family: var(--font-mono);
  font-size: 13px;
  font-weight: 500;
  color: var(--text-700);
  transition:
    background-color var(--dur-fast) var(--ease-out),
    border-color var(--dur-fast) var(--ease-out),
    color var(--dur-fast) var(--ease-out);
}

.palette-cell:hover {
  border-color: var(--primary-500);
  color: var(--primary-600);
}

.palette-cell.is-answered {
  background: var(--primary-600);
  border-color: var(--primary-600);
  color: #fff;
}

/* 已作答未保存：金铜描边 + 浅底，区别于已保存的实心 */
.palette-cell.is-drafted {
  background: var(--accent-100);
  border-color: var(--accent-500);
  color: var(--accent-700);
  font-weight: 700;
}

.palette-cell.is-marked {
  background: var(--accent-500);
  border-color: var(--accent-500);
  color: #2A1D05;
}

.palette-cell.is-current {
  background: var(--ink-800);
  border-color: var(--ink-800);
  color: var(--on-dark);
}

.palette-cell.is-review {
  border-color: var(--primary-600);
  color: var(--primary-700);
}

.palette-progress {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid var(--border-200);
}

.progress-text {
  font-size: 13px;
  color: var(--text-500);
}

.progress-text strong {
  color: var(--text-900);
}

.progress-track {
  margin-top: 8px;
  height: 6px;
  border-radius: 999px;
  background: var(--primary-50);
  overflow: hidden;
}

.progress-fill {
  height: 100%;
  border-radius: 999px;
  background: var(--primary-600);
  transition: width var(--dur-base) var(--ease-out);
}
</style>
