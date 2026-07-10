<script setup lang="ts">
import { Star } from 'lucide-vue-next'

withDefaults(defineProps<{ value: number; max?: number }>(), { max: 5 })
</script>

<template>
  <span class="difficulty-stars" :aria-label="`难度 ${value} / ${max}`" role="img">
    <Star
      v-for="i in max"
      :key="i"
      :size="14"
      :stroke-width="1.75"
      class="star"
      :class="{ 'is-filled': i <= value }"
      aria-hidden="true"
    />
  </span>
</template>

<style scoped>
.difficulty-stars {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.star {
  color: var(--border-200);
}

.star.is-filled {
  color: var(--accent-500);
  fill: var(--accent-500);
}
</style>
