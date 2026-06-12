<script setup lang="ts">
withDefaults(
  defineProps<{
    title: string
    description?: string
  }>(),
  { description: '' },
)
</script>

<template>
  <div class="empty-state">
    <svg
      class="empty-illustration"
      viewBox="0 0 120 90"
      fill="none"
      aria-hidden="true"
    >
      <rect x="22" y="14" width="76" height="58" rx="8" stroke="var(--primary-500)" stroke-width="2" />
      <path d="M22 30h76" stroke="var(--primary-500)" stroke-width="2" />
      <circle cx="31" cy="22" r="2.4" fill="var(--accent-500)" />
      <circle cx="39" cy="22" r="2.4" fill="var(--primary-100)" />
      <path d="M34 44h36M34 54h52M34 64h24" stroke="var(--border-200)" stroke-width="3" stroke-linecap="round" />
      <path d="M86 60l8 8M94 60l-8 8" stroke="var(--primary-500)" stroke-width="2" stroke-linecap="round" />
    </svg>
    <h3 class="empty-title font-display">{{ title }}</h3>
    <p v-if="description" class="empty-desc">{{ description }}</p>
    <div v-if="$slots.action" class="empty-action">
      <slot name="action" />
    </div>
  </div>
</template>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 64px 24px;
  text-align: center;
}

.empty-illustration {
  width: 120px;
  height: 90px;
  margin-bottom: 20px;
}

.empty-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--text-900);
  margin-bottom: 8px;
}

.empty-desc {
  max-width: 360px;
  font-size: 14px;
  color: var(--text-500);
}

.empty-action {
  margin-top: 24px;
}
</style>
