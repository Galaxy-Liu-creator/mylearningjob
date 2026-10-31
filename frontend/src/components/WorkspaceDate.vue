<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'

const now = ref(new Date())
const date = computed(() => {
  const value = now.value
  return `${value.getFullYear()}.${String(value.getMonth() + 1).padStart(2, '0')}.${String(value.getDate()).padStart(2, '0')} 周${'日一二三四五六'[value.getDay()]}`
})
const isoDate = computed(() => {
  const value = now.value
  return `${value.getFullYear()}-${String(value.getMonth() + 1).padStart(2, '0')}-${String(value.getDate()).padStart(2, '0')}`
})
let timer: ReturnType<typeof setInterval> | undefined
function update() { now.value = new Date() }
function resume() { if (!document.hidden) update() }
onMounted(() => {
  timer = setInterval(update, 60_000)
  document.addEventListener('visibilitychange', resume)
})
onUnmounted(() => {
  clearInterval(timer)
  document.removeEventListener('visibilitychange', resume)
})
</script>

<template>
  <time class="workspace-date" :datetime="isoDate" data-testid="workspace-date">{{ date }}</time>
</template>

<style scoped>
.workspace-date { color: var(--text-700); font-size: 12px; font-variant-numeric: tabular-nums; white-space: nowrap; }
</style>
