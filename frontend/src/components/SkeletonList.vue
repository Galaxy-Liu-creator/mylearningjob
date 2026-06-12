<script setup lang="ts">
withDefaults(
  defineProps<{
    rows?: number
    variant?: 'row' | 'card'
  }>(),
  { rows: 4, variant: 'row' },
)
</script>

<template>
  <div class="skeleton-list" :class="`is-${variant}`" aria-busy="true" aria-label="加载中">
    <div v-for="i in rows" :key="i" class="skeleton-item">
      <template v-if="variant === 'card'">
        <div class="ea-skeleton line-badge" />
        <div class="ea-skeleton line-lg" />
        <div class="ea-skeleton line-md" />
        <div class="ea-skeleton line-sm" />
      </template>
      <template v-else>
        <div class="ea-skeleton row-avatar" />
        <div class="row-lines">
          <div class="ea-skeleton line-lg" />
          <div class="ea-skeleton line-sm" />
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.skeleton-list.is-row {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.skeleton-list.is-card {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 20px;
}

.is-card .skeleton-item {
  padding: 24px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.is-row .skeleton-item {
  display: flex;
  gap: 16px;
  align-items: center;
  padding: 20px 24px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
}

.row-avatar { width: 44px; height: 44px; border-radius: 50%; flex-shrink: 0; }
.row-lines { flex: 1; display: flex; flex-direction: column; gap: 10px; }

.line-badge { width: 64px; height: 22px; border-radius: 999px; }
.line-lg { width: 92%; height: 16px; }
.line-md { width: 70%; height: 14px; }
.line-sm { width: 42%; height: 12px; }

@media (max-width: 768px) {
  .skeleton-list.is-card { grid-template-columns: 1fr; }
}
</style>
