<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { ArrowLeft, Check, Play, Search, Sparkles } from 'lucide-vue-next'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import LearningPagination from '@/components/LearningPagination.vue'
import ConfirmModal from '@/components/ConfirmModal.vue'
import AiExplanationStream from '@/components/AiExplanationStream.vue'
import { getSetQuestions } from '@/api/question'
import { useSetLaunch } from '@/composables/useSetLaunch'
import { questionTypeLabel, QUESTION_TYPE_LABEL } from '@/utils/format'
import type { QuestionDetailVO, QuestionType } from '@/types/api'

const route = useRoute()
const subjectId = computed(() => Number(route.params.subjectId))
const taskId = computed(() => Number(route.params.taskId))
const setName = computed(() => typeof route.query.name === 'string' ? route.query.name : '')
const loading = ref(true)
const loadError = ref('')
const questions = ref<QuestionDetailVO[]>([])
const search = ref('')
const type = ref<QuestionType | ''>('')
const page = ref(1)
const size = 10
const listStart = ref<HTMLElement | null>(null)
async function changePage(value: number) {
  page.value = value
  await nextTick()
  listStart.value?.scrollIntoView({ block: 'start' })
  listStart.value?.focus({ preventScroll: true })
}
const aiShown = ref(new Set<number>())
const filtered = computed(() => questions.value.map((question, index) => ({ question, index })).filter(({ question }) =>
  (!type.value || question.type === type.value) && question.content.toLocaleLowerCase().includes(search.value.trim().toLocaleLowerCase())))
const visible = computed(() => filtered.value.slice((page.value - 1) * size, page.value * size))
const { pending, busy, error, launch, confirm, cancel } = useSetLaunch()
let loadVersion = 0
async function loadQuestions() {
  const current = ++loadVersion
  loading.value = true
  loadError.value = ''
  aiShown.value = new Set()
  try {
    const data = await getSetQuestions(taskId.value, 'view')
    if (current === loadVersion) questions.value = data
  } catch (cause) {
    if (current === loadVersion) loadError.value = cause instanceof Error ? cause.message : '加载题目失败，请重试'
  } finally {
    if (current === loadVersion) loading.value = false
  }
}
watch([taskId, subjectId], () => { page.value = 1; search.value = ''; type.value = ''; questions.value = []; cancel(); loadQuestions() }, { immediate: true })
watch([search, type], () => { page.value = 1; aiShown.value = new Set() })
watch(page, () => { aiShown.value = new Set() })
function isCorrectOption(question: QuestionDetailVO, label: string) { return question.answer?.split(',').map(answer => answer.trim()).includes(label) ?? false }
function answerText(question: QuestionDetailVO) {
  if (question.type === 'ESSAY') return question.referenceAnswer || '暂无参考答案'
  return question.answer === 'T' ? '正确' : question.answer === 'F' ? '错误' : question.answer || '—'
}
function toggleAi(id: number) {
  const next = new Set(aiShown.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  aiShown.value = next
}
function startPractice() { return launch({ taskId: taskId.value, title: setName.value || '套题练习', subjectId: subjectId.value }) }
</script>

<template>
  <div class="set-browse-view" data-testid="set-browse-page" :data-state="loading ? 'loading' : loadError ? 'error' : filtered.length ? 'ready' : 'empty'">
    <LearningPageHeader :title="setName || '套题详情'" />
    <div class="browse-toolbar">
      <RouterLink :to="`/subjects/${subjectId}/questions`" class="learning-text-link"><ArrowLeft :size="16" aria-hidden="true" />套题列表</RouterLink>
      <p v-if="setName" class="set-name">{{ setName }}</p>
      <button type="button" class="learning-button" :disabled="busy || loading || !!loadError || !questions.length" @click="startPractice"><Play :size="16" aria-hidden="true" />{{ busy ? '准备中…' : '开始练习' }}</button>
    </div>
    <p v-if="error && !pending" role="alert" class="learning-error">{{ error }}</p>
    <div class="browse-filters">
      <label class="learning-field"><Search :size="18" aria-hidden="true" /><input v-model="search" type="search" aria-label="搜索套题题目" placeholder="搜索题目" /></label>
      <select v-model="type" aria-label="筛选题型"><option value="">全部题型</option><option v-for="(label, value) in QUESTION_TYPE_LABEL" :key="value" :value="value">{{ label }}</option></select>
    </div>
    <div v-if="loading" class="browse-loading" role="status" aria-label="加载套题"><el-skeleton v-for="i in 3" :key="i" :rows="4" animated /></div>
    <div v-else-if="loadError" class="learning-error" role="alert">{{ loadError }}<button type="button" class="learning-button is-outline" @click="loadQuestions">重新加载</button></div>
    <template v-else>
      <ol v-if="visible.length" ref="listStart" tabindex="-1" class="question-list">
        <li v-for="{ question, index } in visible" :key="question.id" class="question-item" :data-question-id="question.id" :value="index + 1">
          <p class="question-meta">第 {{ index + 1 }} 题 · {{ questionTypeLabel(question.type) }} · 难度 {{ question.difficulty }} / 5</p>
          <h2 class="question-content">{{ question.content }}</h2>
          <ul v-if="question.options.length" class="question-options">
            <li v-for="option in question.options" :key="option.label" :class="{ 'is-correct': isCorrectOption(question, option.label) }">
              <span class="option-label">{{ option.label }}.</span><span>{{ option.content }}</span><Check v-if="isCorrectOption(question, option.label)" :size="17" aria-label="正确选项" role="img" />
            </li>
          </ul>
          <dl class="question-explanation">
            <div><dt>{{ question.type === 'ESSAY' ? '参考答案' : '正确答案' }}</dt><dd>{{ answerText(question) }}</dd></div>
            <div v-if="question.analysis"><dt>解析</dt><dd>{{ question.analysis }}</dd></div>
          </dl>
          <div class="question-ai">
            <button type="button" class="ai-toggle" :aria-expanded="aiShown.has(question.id)" :aria-controls="`set-ai-${question.id}`" :aria-label="`${aiShown.has(question.id) ? '收起' : '打开'}第 ${index + 1} 题 AI 解析`" @click="toggleAi(question.id)"><Sparkles :size="16" aria-hidden="true" />{{ aiShown.has(question.id) ? '收起 AI 解析' : 'AI 解析' }}</button>
            <div v-if="aiShown.has(question.id)" :id="`set-ai-${question.id}`" class="ai-panel" role="region" :aria-label="`第 ${index + 1} 题 AI 解析`" aria-live="polite"><AiExplanationStream :question-id="question.id" :user-answer="question.answer || question.referenceAnswer || '查看解析'" /></div>
          </div>
        </li>
      </ol>
      <div v-else class="browse-empty"><p>{{ search.trim() || type ? '未找到匹配题目' : '该套题暂无题目' }}</p><button v-if="search.trim() || type" type="button" class="learning-button is-outline" @click="search = ''; type = ''">清除筛选</button></div>
      <LearningPagination :page="page" :total="filtered.length" :size="size" unit="题" @update:page="changePage" />
    </template>
    <ConfirmModal :open="!!pending" title="替换当前练习？" confirm-text="继续" :loading="busy" @confirm="confirm" @cancel="cancel"><p>当前练习尚未完成，继续将替换已有进度。</p><p v-if="error" class="launch-error" role="alert">{{ error }}</p></ConfirmModal>
  </div>
</template>

<style scoped>
.learning-error { color: var(--text-900); }
.set-browse-view { min-width: 0; }
.browse-toolbar { display: flex; align-items: center; flex-wrap: wrap; gap: 16px 24px; margin-bottom: 24px; }
.set-name { flex: 1; min-width: 160px; font-size: 16px; line-height: 1.7; font-weight: 600; color: var(--text-900); margin: 0; overflow-wrap: anywhere; }
.browse-toolbar > button { margin-left: auto; }
.browse-filters { display: flex; gap: 12px; margin-bottom: 24px; }
.browse-filters .learning-field { max-width: 560px; flex: 1; }
.browse-filters svg { flex-shrink: 0; }
.browse-filters select { min-height: 44px; padding: 8px 32px 8px 14px; border: 1px solid var(--border-200); border-radius: 7px; background: var(--bg-surface); color: var(--text-700); font: inherit; font-size: 14px; }
.question-list { scroll-margin-top: 96px; list-style: none; padding: 0; margin: 0; border-top: 1px solid var(--border-200); }
.question-item { padding: 28px 0; border-bottom: 1px solid var(--border-200); }
.question-meta { margin: 0 0 12px; color: var(--text-500); font-size: 13px; font-variant-numeric: tabular-nums; }
.question-content { margin: 0 0 20px; color: var(--text-900); font-size: 17px; font-weight: 600; line-height: 1.8; white-space: pre-wrap; overflow-wrap: anywhere; }
.question-options { display: grid; gap: 8px; padding: 0; margin: 0 0 20px; list-style: none; }
.question-options li { display: flex; align-items: flex-start; gap: 12px; padding: 12px 16px; border: 1px solid var(--border-200); border-radius: 6px; color: var(--text-700); font-size: 14px; line-height: 1.8; white-space: pre-wrap; overflow-wrap: anywhere; }
.question-options li > span:nth-child(2) { min-width: 0; flex: 1; }
.question-options .option-label { flex-shrink: 0; }
.question-options li svg { flex-shrink: 0; margin-top: 4px; }
.question-options li.is-correct { background: var(--primary-50); border-color: var(--primary-100); color: var(--primary-700); }
.question-explanation { margin: 0; display: grid; gap: 16px; }
.question-explanation div { display: grid; grid-template-columns: 70px minmax(0, 1fr); gap: 16px; }
.question-explanation dt { color: var(--text-500); font-size: 13px; line-height: 1.9; }
.question-explanation dd { margin: 0; color: var(--text-700); font-size: 14px; line-height: 1.8; white-space: pre-wrap; overflow-wrap: anywhere; max-width: 72ch; }
.question-ai { margin-top: 20px; }
.ai-toggle { display: inline-flex; align-items: center; gap: 8px; min-height: 40px; padding: 8px 12px; border: 1px solid var(--border-200); border-radius: 6px; background: var(--bg-surface); color: var(--primary-700); font-size: 14px; }
.ai-toggle:hover { background: var(--primary-50); }
.ai-panel { margin-top: 16px; padding-block: 20px 4px; border-top: 1px solid var(--border-200); }
.ai-panel :deep(.ai-explanation-stream) { padding: 0; border: 0; border-radius: 0; background: transparent; }
.ai-panel :deep(.ai-error .app-btn) { color: var(--primary-700); border-color: var(--border-200); background: var(--bg-surface); }
.browse-loading { display: grid; gap: 32px; }
.browse-empty { padding: 48px 16px; text-align: center; color: var(--text-500); }
.browse-empty p { margin-bottom: 20px; }
.launch-error { margin-top: 16px; padding: 12px; color: var(--text-900); background: var(--danger-50); border: 1px solid var(--danger-200); border-radius: 6px; }
@media (max-width: 880px) { .browse-filters { flex-wrap: wrap; } .browse-filters .learning-field { flex-basis: 220px; } .browse-toolbar > button { padding-inline: 14px; } }
</style>
