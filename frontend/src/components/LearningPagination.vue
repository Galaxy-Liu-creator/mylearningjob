<script setup lang="ts">
import { computed } from 'vue'
import AppPagination from '@/components/AppPagination.vue'

const props = withDefaults(defineProps<{ page: number; total: number; size: number; unit?: string }>(), { unit: '条' })
defineEmits<{ 'update:page': [page: number] }>()
const totalPages = computed(() => Math.ceil(props.total / props.size))
</script>

<template>
  <footer class="learning-pagination">
    <p aria-live="polite" data-testid="pagination-summary">共 {{ total }} {{ unit }} · 每页 {{ size }} {{ unit }} · 共 {{ totalPages }} 页<span v-if="totalPages"> · 第 {{ page }} 页</span></p>
    <AppPagination :page="page" :total="total" :size="size" @update:page="$emit('update:page', $event)" />
  </footer>
</template>

<style scoped>
.learning-pagination { display: flex; align-items: center; justify-content: flex-end; flex-wrap: wrap; gap: 8px 20px; padding-top: 18px; }
.learning-pagination p { color: var(--text-500); font-size: 12px; line-height: 1.8; font-variant-numeric: tabular-nums; }
.learning-pagination :deep(.pagination) { flex-wrap: wrap; }
html.dark .learning-pagination :deep(.page-btn.is-active) { color: var(--ink-900); }
</style>
