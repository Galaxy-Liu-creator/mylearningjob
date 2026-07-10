<script setup lang="ts">
import { computed } from 'vue'
import { ChevronRight, FileStack, Shuffle } from 'lucide-vue-next'
import type { RecordSetGroupVO, WrongSetGroupVO } from '@/types/api'

const props = defineProps<{
  mode: 'records' | 'wrong'
  groups: RecordSetGroupVO[] | WrongSetGroupVO[]
}>()

const emit = defineEmits<{ open: [group: RecordSetGroupVO | WrongSetGroupVO] }>()

interface Card {
  key: string
  isUngrouped: boolean
  name: string
  metric: string
  metricTone: 'primary' | 'danger'
  sub: string
  time: string
  raw: RecordSetGroupVO | WrongSetGroupVO
}

const cards = computed<Card[]>(() =>
  (props.groups as Array<RecordSetGroupVO | WrongSetGroupVO>).map((g) => {
    const isUngrouped = g.taskId == null
    const name = g.name ?? '散题（未归入套题）'
    if (props.mode === 'records') {
      const r = g as RecordSetGroupVO
      const acc = r.recordCount > 0 ? Math.round((r.correctCount / r.recordCount) * 100) : 0
      return {
        key: String(r.taskId ?? 'none'),
        isUngrouped,
        name,
        metric: `${r.recordCount} 条`,
        metricTone: 'primary' as const,
        sub: `正确率 ${acc}%（${r.correctCount}/${r.recordCount}）`,
        time: r.lastAt ? `最近 ${r.lastAt}` : '',
        raw: g,
      }
    }
    const w = g as WrongSetGroupVO
    return {
      key: String(w.taskId ?? 'none'),
      isUngrouped,
      name,
      metric: `${w.wrongCount} 题`,
      metricTone: 'danger' as const,
      sub: '待复习错题',
      time: w.lastWrongAt ? `最近出错 ${w.lastWrongAt}` : '',
      raw: g,
    }
  }),
)
</script>

<template>
  <ul class="set-group-list">
    <li v-for="c in cards" :key="c.key">
      <button type="button" class="set-card" @click="emit('open', c.raw)">
        <span class="set-icon" :class="{ 'is-ungrouped': c.isUngrouped }" aria-hidden="true">
          <Shuffle v-if="c.isUngrouped" :size="20" :stroke-width="1.75" />
          <FileStack v-else :size="20" :stroke-width="1.75" />
        </span>
        <span class="set-main">
          <span class="set-name">{{ c.name }}</span>
          <span class="set-sub">{{ c.sub }}<template v-if="c.time"> · {{ c.time }}</template></span>
        </span>
        <span class="set-metric" :class="`is-${c.metricTone}`">{{ c.metric }}</span>
        <ChevronRight class="set-arrow" :size="18" :stroke-width="2" aria-hidden="true" />
      </button>
    </li>
  </ul>
</template>

<style scoped>
.set-group-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.set-card {
  display: flex;
  align-items: center;
  gap: 16px;
  width: 100%;
  padding: 16px 18px;
  border: 1px solid var(--border-200);
  border-radius: var(--radius-md);
  background: var(--bg-surface);
  text-align: left;
  transition: all var(--dur-fast) var(--ease-out);
}

.set-card:hover {
  border-color: var(--primary-500);
  transform: translateY(-2px);
  box-shadow: var(--shadow-card);
}

.set-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  flex-shrink: 0;
  border-radius: var(--radius-sm);
  background: var(--primary-50);
  color: var(--primary-600);
}

.set-icon.is-ungrouped {
  background: var(--accent-100);
  color: var(--accent-700);
}

.set-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.set-name {
  font-size: 15px;
  font-weight: 700;
  color: var(--text-900);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.set-sub {
  font-size: 12px;
  color: var(--text-500);
}

.set-metric {
  flex-shrink: 0;
  font-size: 14px;
  font-weight: 700;
  font-family: var(--font-mono);
}

.set-metric.is-primary { color: var(--primary-600); }
.set-metric.is-danger { color: var(--danger-600); }

.set-arrow {
  flex-shrink: 0;
  color: var(--text-500);
}
</style>
