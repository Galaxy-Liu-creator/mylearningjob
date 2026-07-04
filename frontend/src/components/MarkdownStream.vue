<template>
  <div class="md-stream">
    <!-- eslint-disable-next-line vue/no-v-html — 内容经 DOMPurify 消毒 -->
    <div class="md-body" v-html="html" />
    <span v-if="streaming" class="md-cursor" aria-hidden="true" />
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'

const props = defineProps<{
  text: string
  streaming?: boolean
}>()

const html = computed(() =>
  DOMPurify.sanitize(marked.parse(props.text, { async: false }) as string),
)
</script>

<style scoped>
.md-stream {
  font-size: 14px;
  line-height: 1.75;
  color: var(--text-900, #15211f);
  word-break: break-word;
}

.md-body :deep(h2) {
  margin: 18px 0 8px;
  font-size: 15px;
  font-weight: 700;
  color: var(--primary-700, #1f6f63);
  padding-left: 10px;
  border-left: 3px solid var(--primary-500, #2a8074);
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
  color: var(--primary-700, #1f6f63);
}

.md-body :deep(code) {
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--primary-50, #eef6f4);
  font-size: 13px;
}

/* 流式打字机光标 */
.md-cursor {
  display: inline-block;
  width: 8px;
  height: 16px;
  margin-left: 2px;
  vertical-align: -2px;
  background: var(--primary-500, #2a8074);
  animation: md-cursor-blink 0.9s steps(1) infinite;
}

@keyframes md-cursor-blink {
  50% {
    opacity: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .md-cursor {
    animation: none;
  }
}
</style>
