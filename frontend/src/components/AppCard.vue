<script setup lang="ts">
withDefaults(
  defineProps<{
    hoverable?: boolean
    dark?: boolean
    padding?: string
  }>(),
  {
    hoverable: false,
    dark: false,
    padding: '24px',
  },
)
</script>

<template>
  <div class="app-card" :class="{ 'is-hoverable': hoverable, 'is-dark': dark }" :style="{ padding }">
    <slot />
  </div>
</template>

<style scoped>
.app-card {
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  transition:
    transform var(--dur-base) var(--ease-out),
    box-shadow var(--dur-base) var(--ease-out);
}

.is-hoverable:hover {
  transform: translateY(-3px);
  box-shadow: var(--shadow-lift);
}

.is-dark {
  background: var(--ink-800);
  border-color: rgba(242, 247, 245, 0.08);
  color: var(--on-dark);
}
</style>
