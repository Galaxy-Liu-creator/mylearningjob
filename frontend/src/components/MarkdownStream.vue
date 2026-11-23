<template>
  <div class="md-stream">
    <!-- eslint-disable-next-line vue/no-v-html — 内容经 DOMPurify 消毒 -->
    <div class="md-body" v-html="html" />
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'

const props = defineProps<{
  text: string
}>()

const html = computed(() =>
  DOMPurify.sanitize(marked.parse(props.text, { async: false }) as string),
)
</script>

<style scoped>
.md-stream {
  font-size: 14px;
  line-height: 1.78;
  color: var(--text-700);
  word-break: break-word;
}

.md-body :deep(h2) {
  margin: 16px 0 8px;
  font-size: 15px;
  font-weight: 700;
  color: var(--text-900);
  padding-left: 10px;
  border-left: 2px solid var(--jade-600);
}

.md-body :deep(h2:first-child) {
  margin-top: 0;
}

.md-body :deep(p) {
  margin: 6px 0;
}

.md-body :deep(ol),
.md-body :deep(ul) {
  margin: 6px 0;
  padding-left: 22px;
}

.md-body :deep(li) {
  margin: 4px 0;
}

.md-body :deep(strong) {
  color: var(--text-900);
}

.md-body :deep(code) {
  padding: 1px 6px;
  border-radius: 5px;
  background: var(--surface-raised);
  color: var(--text-900);
  font-family: var(--font-mono);
  font-size: 12.5px;
}
</style>
