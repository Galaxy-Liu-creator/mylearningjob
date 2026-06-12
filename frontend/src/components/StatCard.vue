<script setup lang="ts">
withDefaults(
  defineProps<{
    label: string
    value: string | number
    sub?: string
    dark?: boolean
  }>(),
  { sub: '', dark: false },
)
</script>

<template>
  <div class="stat-card" :class="{ 'is-dark': dark }">
    <div v-if="$slots.icon" class="stat-icon" aria-hidden="true">
      <slot name="icon" />
    </div>
    <div class="stat-body">
      <p class="stat-label">{{ label }}</p>
      <p class="stat-value font-display">{{ value }}</p>
      <p v-if="sub" class="stat-sub">{{ sub }}</p>
    </div>
  </div>
</template>

<style scoped>
.stat-card {
  display: flex;
  align-items: flex-start;
  gap: 16px;
  padding: 24px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
}

.stat-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  flex-shrink: 0;
  border-radius: 50%;
  background: var(--primary-100);
  color: var(--primary-600);
}

.stat-label {
  font-size: 13px;
  color: var(--text-500);
  margin-bottom: 4px;
}

.stat-value {
  font-size: 30px;
  line-height: 38px;
  font-weight: 700;
  color: var(--text-900);
}

.stat-sub {
  margin-top: 4px;
  font-size: 13px;
  color: var(--text-500);
}

/* 深色变体（学习中心第三张卡） */
.is-dark {
  background: var(--ink-800);
  border-color: rgba(242, 247, 245, 0.08);
}

.is-dark .stat-icon {
  background: rgba(242, 247, 245, 0.1);
  color: var(--accent-500);
}

.is-dark .stat-label,
.is-dark .stat-sub {
  color: var(--on-dark-muted);
}

.is-dark .stat-value {
  color: var(--on-dark);
}
</style>
