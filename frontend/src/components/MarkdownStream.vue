<template>
  <div class="md-stream">
    <!-- eslint-disable-next-line vue/no-v-html — 内容经 DOMPurify 消毒与安全 KaTeX 渲染 -->
    <div class="md-body" v-html="html" />
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import 'katex/dist/katex.min.css'
import { renderAssistantMarkdown } from '@/utils/markdownMath'

const props = defineProps<{
  text: string
}>()

const html = computed(() => renderAssistantMarkdown(props.text))
</script>

<style>
.md-stream {
  --md-table-border: #d8d8df;
  --md-table-grid: #e4e4e7;
  --md-table-head-border: #d4d4dc;
  --md-table-stripe: rgba(9, 9, 11, 0.018);
}

html.dark .md-stream {
  --md-table-border: #343440;
  --md-table-grid: #2a2a35;
  --md-table-head-border: #3f3f4e;
  --md-table-stripe: rgba(255, 255, 255, 0.026);
}
</style>

<style scoped>
.md-stream {
  font-size: 14px;
  line-height: 1.78;
  color: var(--text-700);
  word-break: break-word;
  min-width: 0;
}

.md-body {
  min-width: 0;
}

.md-body > :deep(*:first-child) {
  margin-top: 0;
}

.md-body > :deep(*:last-child) {
  margin-bottom: 0;
}

/* ==================== 标题层级 ==================== */
.md-body :deep(h1) {
  margin: 18px 0 10px;
  font-size: 17px;
  font-weight: 700;
  line-height: 1.4;
  color: var(--text-900);
}

.md-body :deep(h2) {
  margin: 16px 0 8px;
  font-size: 15px;
  font-weight: 700;
  line-height: 1.45;
  color: var(--text-900);
  padding-left: 10px;
  border-left: 2px solid var(--jade-600);
}

.md-body :deep(h3) {
  margin: 14px 0 6px;
  font-size: 14.5px;
  font-weight: 700;
  line-height: 1.45;
  color: var(--text-900);
}

.md-body :deep(h4),
.md-body :deep(h5),
.md-body :deep(h6) {
  margin: 12px 0 6px;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.45;
  color: var(--text-900);
}

/* ==================== 段落、列表与基础行内元素 ==================== */
.md-body :deep(p) {
  margin: 7px 0;
}

.md-body :deep(ul),
.md-body :deep(ol) {
  margin: 7px 0;
  padding-left: 22px;
}

.md-body :deep(ul) {
  list-style: disc;
}

.md-body :deep(ul ul) {
  list-style: circle;
}

.md-body :deep(ol) {
  list-style: decimal;
}

.md-body :deep(ol ol) {
  list-style: lower-alpha;
}

.md-body :deep(li) {
  margin: 4px 0;
}

.md-body :deep(li > p) {
  margin: 4px 0;
}

.md-body :deep(strong) {
  color: var(--text-900);
  font-weight: 600;
}

.md-body :deep(a) {
  color: var(--jade-600);
  text-decoration: underline;
  text-underline-offset: 2px;
  text-decoration-color: var(--jade-ring);
}

.md-body :deep(a:hover) {
  color: var(--jade-700);
  text-decoration-color: currentColor;
}

.md-body :deep(hr) {
  margin: 16px 0;
  border: 0;
  border-top: 1px solid var(--border-200);
}

.md-body :deep(blockquote) {
  margin: 10px 0;
  padding: 6px 14px;
  border-left: 3px solid var(--border-200);
  border-radius: 0 6px 6px 0;
  background: var(--surface-raised);
  color: var(--text-500);
}

.md-body :deep(blockquote > :first-child) {
  margin-top: 0;
}

.md-body :deep(blockquote > :last-child) {
  margin-bottom: 0;
}

/* ==================== 行内代码与代码块 ==================== */
.md-body :deep(code) {
  padding: 1px 6px;
  border-radius: 5px;
  background: var(--surface-raised);
  color: var(--text-900);
  font-family: var(--font-mono);
  font-size: 12.5px;
}

.md-body :deep(pre) {
  margin: 12px 0;
  padding: 12px 14px;
  border: 1px solid var(--border-200);
  border-radius: 10px;
  background: var(--surface-raised);
  overflow-x: auto;
  line-height: 1.6;
}

.md-body :deep(pre code) {
  display: block;
  padding: 0;
  border-radius: 0;
  background: transparent;
  color: var(--text-900);
  font-size: 12.5px;
  white-space: pre;
  word-break: normal;
  overflow-wrap: normal;
}

/* ==================== 表格：外圆角框线 + 完整单元格网格 + 宽表滚动 ==================== */
.md-body :deep(.md-table-wrap) {
  width: 100%;
  max-width: 100%;
  margin: 12px 0 16px;
  border: 1px solid var(--md-table-border);
  border-radius: 10px;
  background: var(--bg-surface);
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
}

.md-body :deep(.md-table) {
  display: table;
  width: 100%;
  margin: 0;
  border-collapse: collapse;
  border-spacing: 0;
  font-size: 13.5px;
  line-height: 1.65;
  font-variant-numeric: tabular-nums;
  color: var(--text-700);
}

.md-body :deep(.md-table th),
.md-body :deep(.md-table td) {
  padding: 9px 14px;
  min-width: 84px;
  border-right: 1px solid var(--md-table-grid);
  border-bottom: 1px solid var(--md-table-grid);
  text-align: left;
  vertical-align: top;
  overflow-wrap: break-word;
}

.md-body :deep(.md-table th[align='center']),
.md-body :deep(.md-table td[align='center']) {
  text-align: center;
}

.md-body :deep(.md-table th[align='right']),
.md-body :deep(.md-table td[align='right']) {
  text-align: right;
}

.md-body :deep(.md-table th:last-child),
.md-body :deep(.md-table td:last-child) {
  border-right: 0;
}

.md-body :deep(.md-table tbody tr:last-child td) {
  border-bottom: 0;
}

.md-body :deep(.md-table thead th) {
  background: var(--surface-raised);
  color: var(--text-900);
  font-size: 13px;
  font-weight: 600;
  border-bottom: 1px solid var(--md-table-head-border);
  word-break: keep-all;
  overflow-wrap: break-word;
}

.md-body :deep(.md-table tbody tr:nth-child(even) td) {
  background: var(--md-table-stripe);
}

.md-body :deep(.md-table tbody tr:hover td) {
  background: var(--surface-hover);
}

/* ==================== LaTeX / KaTeX 数学公式 ==================== */
.md-body :deep(.md-math-block) {
  display: block;
  width: 100%;
  max-width: 100%;
  margin: 12px 0;
  padding: 6px 4px;
  overflow-x: auto;
  overflow-y: hidden;
  text-align: center;
}

.md-body :deep(.md-math-block-inline) {
  display: block;
  max-width: 100%;
  margin: 8px 0;
  overflow-x: auto;
  overflow-y: hidden;
  text-align: center;
}

.md-body :deep(.md-math-inline) {
  display: inline;
  margin: 0 0.08em;
}

.md-body :deep(.katex-display) {
  margin: 0;
  overflow: visible;
}

.md-body :deep(.katex) {
  font-size: 1.04em;
  line-height: 1.4;
  color: var(--text-900);
  word-break: normal;
  overflow-wrap: normal;
}

.md-body :deep(.md-math-block .katex),
.md-body :deep(.md-math-block-inline .katex) {
  font-size: 1.12em;
}

.md-body :deep(.katex .mord.text),
.md-body :deep(.katex .cjk_fallback) {
  font-family: var(--font-body);
}

.md-body :deep(.md-table .katex) {
  font-size: 1em;
}
</style>
