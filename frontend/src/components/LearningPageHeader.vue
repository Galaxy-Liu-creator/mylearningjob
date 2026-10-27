<script setup lang="ts">
withDefaults(defineProps<{
  title: string
  showTitle?: boolean
  count?: number | null
  unit?: string
}>(), { showTitle: false, unit: '题' })
</script>

<template>
  <h1 v-if="!showTitle" class="sr-only">{{ title }}</h1>
  <header v-if="showTitle || count !== undefined || $slots.breadcrumb || $slots.actions" class="learning-page-head page-header" data-testid="page-header">
    <div v-if="showTitle || count !== undefined || $slots.breadcrumb" class="page-header-main">
      <nav v-if="$slots.breadcrumb" class="page-header-breadcrumb" aria-label="页面路径">
        <slot name="breadcrumb" />
      </nav>
      <div class="page-header-title">
        <h1 v-if="showTitle" class="learning-title">{{ title }}</h1>
        <span v-if="count !== undefined" class="page-header-count" aria-live="polite">
          {{ count === null ? '—' : count.toLocaleString() }} {{ unit }}
        </span>
      </div>
    </div>
    <div v-if="$slots.actions" class="page-header-actions">
      <slot name="actions" />
    </div>
  </header>
</template>

<style scoped>
.sr-only { position: absolute; width: 1px; height: 1px; padding: 0; margin: -1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; border: 0; }
.page-header { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 16px 24px; }
.page-header-main { min-width: 0; }
.page-header-title { display: flex; align-items: baseline; flex-wrap: wrap; gap: 16px; }
.page-header-count { color: var(--text-500); font-size: 14px; font-variant-numeric: tabular-nums; white-space: nowrap; }
.page-header-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; margin-left: auto; }
.page-header-breadcrumb { margin-bottom: 12px; }
</style>
