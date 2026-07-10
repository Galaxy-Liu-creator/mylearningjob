<script setup lang="ts">
import type { QuestionType } from '@/types/api'
import { questionTypeLabel } from '@/utils/format'

defineProps<{ type: QuestionType }>()
</script>

<template>
  <span class="type-badge" :class="`is-${type.toLowerCase()}`">{{ questionTypeLabel(type) }}</span>
</template>

<style scoped>
.type-badge {
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
}

/* 单选 */
.is-single {
  background: var(--primary-100);
  color: var(--primary-700);
}

/* 多选：蓝灰 */
.is-multiple {
  background: #E3E9F2;
  color: #3D5878;
}

html.dark .is-multiple {
  background: #22334a;
  color: #a9c0e2;
}

/* 判断：金色淡底 / 铜金字 */
.is-judge {
  background: var(--accent-100);
  color: var(--accent-700);
}

/* 大题：深底白字 */
.is-essay {
  background: var(--ink-800);
  color: var(--on-dark);
}
</style>
