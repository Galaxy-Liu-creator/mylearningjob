<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { Bookmark, CalendarCheck, Check, CircleCheck, Eye, Frown, Keyboard, Meh, PartyPopper, RotateCcw, Smile, X, Zap } from 'lucide-vue-next'
import { getTodayReview, gradeReview, type ReviewCardVO } from '@/api/review'
import { getQuestionDetail, submitAnswer } from '@/api/question'
import { addFavorite, removeFavorite } from '@/api/study'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import MarkdownStream from '@/components/MarkdownStream.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import type { QuestionDetailVO, SubmitResultVO } from '@/types/api'
import '@/styles/revision-workspace.css'

const cards = ref<ReviewCardVO[]>([])
const index = ref(0)
const loading = ref(true)
const loadError = ref(false)
const actionError = ref('')
const draft = ref('')
const multipleSet = ref(new Set<string>())
const submitting = ref(false)
const grading = ref(false)
const revealing = ref(false)
const savingFavorite = ref(false)
const submitResult = ref<SubmitResultVO | null>(null)
const reference = ref<QuestionDetailVO | null>(null)
const questionHeading = ref<HTMLElement | null>(null)
const current = computed(() => cards.value[index.value] ?? null)
const question = computed(() => current.value?.question ?? null)
const total = computed(() => cards.value.length)
const finished = computed(() => !loading.value && total.value > 0 && index.value >= total.value)
const isObjective = computed(() => question.value?.type !== 'ESSAY')
const submitted = computed(() => submitResult.value !== null)
const readyToGrade = computed(() => isObjective.value ? submitted.value : reference.value !== null)
const busy = computed(() => submitting.value || grading.value || revealing.value || savingFavorite.value)
const percent = computed(() => total.value ? Math.round(index.value / total.value * 100) : 0)
const userAnswer = computed(() => question.value?.type === 'MULTIPLE' ? [...multipleSet.value].sort().join(',') : draft.value)
const choices = computed(() => question.value?.type === 'JUDGE' ? [{ label: 'T', content: '正确' }, { label: 'F', content: '错误' }] : question.value?.options ?? [])
const ratings = [
  { quality: 1, label: '重来', icon: RotateCcw, tone: 'again' },
  { quality: 3, label: '困难', icon: Frown, tone: 'hard' },
  { quality: 4, label: '良好', icon: Meh, tone: 'good' },
  { quality: 5, label: '简单', icon: Smile, tone: 'easy' },
]
const answerText = (value: string | null) => value === 'T' ? '正确' : value === 'F' ? '错误' : value || '暂无参考答案'
const isChosen = (label: string) => question.value?.type === 'MULTIPLE' ? multipleSet.value.has(label) : draft.value === label
function choose(label: string) {
  if (submitted.value || busy.value) return
  if (question.value?.type === 'MULTIPLE') {
    const next = new Set(multipleSet.value)
    if (next.has(label)) next.delete(label)
    else next.add(label)
    multipleSet.value = next
  } else draft.value = label
}
function optionState(label: string) {
  const result = submitResult.value
  if (!result?.answer) return ''
  if (result.answer.split(',').map(v => v.trim()).includes(label)) return 'is-correct'
  return isChosen(label) ? 'is-wrong' : ''
}
function resetAnswer() { draft.value = ''; multipleSet.value = new Set(); submitResult.value = null; reference.value = null; actionError.value = '' }
async function load() {
  if (busy.value) return
  loading.value = true
  loadError.value = false
  try { cards.value = await getTodayReview(); index.value = 0; resetAnswer() }
  catch { loadError.value = true }
  finally { loading.value = false }
}
async function submitObjective() {
  if (busy.value || submitted.value || !question.value || !userAnswer.value.trim()) return
  submitting.value = true
  actionError.value = ''
  try { submitResult.value = await submitAnswer(question.value.id, { userAnswer: userAnswer.value }) }
  catch { actionError.value = '答案提交失败，请重试。' }
  finally { submitting.value = false }
}
async function revealReference() {
  if (busy.value || !question.value || reference.value) return
  revealing.value = true
  actionError.value = ''
  try { reference.value = await getQuestionDetail(question.value.id, 'view') }
  catch { actionError.value = '参考答案加载失败，请重试。' }
  finally { revealing.value = false }
}
async function gradeAndNext(quality: number, skip = false) {
  if (busy.value || !current.value || (!readyToGrade.value && !(skip && isObjective.value && quality === 5))) return
  grading.value = true
  actionError.value = ''
  try {
    await gradeReview(current.value.cardId, quality)
    index.value += 1
    resetAnswer()
    await nextTick()
    questionHeading.value?.focus({ preventScroll: true })
  } catch { actionError.value = '评价保存失败，请重试。' }
  finally { grading.value = false }
}
async function toggleFavorite() {
  if (busy.value || !question.value) return
  const target = question.value
  savingFavorite.value = true
  actionError.value = ''
  try {
    if (target.favorite) await removeFavorite(target.id)
    else await addFavorite(target.id)
    target.favorite = !target.favorite
  } catch { actionError.value = '收藏失败，请重试。' }
  finally { savingFavorite.value = false }
}
function onKeydown(event: KeyboardEvent) {
  if (event.repeat || event.ctrlKey || event.altKey || event.metaKey || busy.value || loading.value || loadError.value || finished.value) return
  const target = event.target
  if (target instanceof HTMLElement && target.closest('input, textarea, select, button, a, summary, [contenteditable="true"]')) return
  const key = Number(event.key)
  if (Number.isInteger(key) && key >= 1 && key <= 9) {
    if (readyToGrade.value && key <= ratings.length) { event.preventDefault(); void gradeAndNext(ratings[key - 1].quality) }
    else if (!readyToGrade.value && isObjective.value && choices.value[key - 1]) { event.preventDefault(); choose(choices.value[key - 1].label) }
  } else if (event.key === 'Enter' && !readyToGrade.value) {
    event.preventDefault()
    if (isObjective.value) void submitObjective()
    else void revealReference()
  }
}
onMounted(() => { void load(); window.addEventListener('keydown', onKeydown) })
onUnmounted(() => window.removeEventListener('keydown', onKeydown))
</script>

<template>
  <div class="learning-page revision-surface review-page" data-testid="review-page" :data-state="loading ? 'loading' : loadError ? 'error' : finished ? 'complete' : !total ? 'empty' : readyToGrade ? 'rate' : 'answer'">
    <LearningPageHeader title="今日复习" />
    <div v-if="loadError" class="learning-error" role="alert"><span>今日复习加载失败。</span><button type="button" class="learning-button is-outline" data-testid="review-retry" @click="load">重新加载</button></div>
    <SkeletonList v-else-if="loading" role="status" variant="card" :rows="3" />
    <div v-else-if="total === 0 || finished" class="review-empty learning-panel" role="status">
      <PartyPopper v-if="finished" :size="46" aria-hidden="true" /><CalendarCheck v-else :size="46" aria-hidden="true" />
      <h2 class="font-display">{{ finished ? '复习完成' : '暂无待复习题目' }}</h2>
      <p v-if="finished">已完成 {{ index }} 题</p>
      <RouterLink to="/study/dashboard" class="learning-button">返回学习总览</RouterLink><RouterLink to="/subjects" class="learning-text-link">浏览学科</RouterLink>
    </div>
    <div v-else-if="question && current" class="revision-layout review-layout">
      <article class="review-card learning-panel" :aria-busy="busy" :data-card-id="current.cardId" :data-question-id="question.id">
        <div class="review-card-head"><div class="review-type"><QuestionTypeBadge :type="question.type" /><span>{{ question.categoryName }}</span></div><span class="review-question-progress">第 {{ index + 1 }} / {{ total }} 题</span></div>
        <h2 ref="questionHeading" class="review-question-title font-display" tabindex="-1">{{ question.content }}</h2>
        <div v-if="isObjective" class="review-options" role="group" :aria-label="question.type === 'MULTIPLE' ? '多选选项' : question.type === 'JUDGE' ? '判断选项' : '单选选项'">
          <button v-for="option in choices" :key="option.label" type="button" class="review-option" :class="[{ 'is-selected': isChosen(option.label) }, optionState(option.label)]" :disabled="submitted || busy" :aria-pressed="isChosen(option.label)" data-testid="review-option" :data-option-label="option.label" @click="choose(option.label)">
            <span class="review-option-marker" aria-hidden="true">{{ option.label === 'T' ? '1' : option.label === 'F' ? '2' : option.label }}</span><span class="review-option-content">{{ option.content }}</span>
            <span v-if="optionState(option.label)" class="review-option-state"><Check v-if="optionState(option.label) === 'is-correct'" :size="16" aria-hidden="true" /><X v-else :size="16" aria-hidden="true" />{{ isChosen(option.label) ? '你的选择 · ' : '' }}{{ optionState(option.label) === 'is-correct' ? '正确' : '错误' }}</span>
          </button>
        </div>
        <div v-else class="review-essay"><button v-if="!reference" type="button" class="learning-button is-outline" :disabled="busy" data-testid="review-reference" @click="revealReference"><Eye :size="17" aria-hidden="true" />{{ revealing ? '加载中…' : '查看参考答案' }}</button></div>
        <section v-if="submitted && submitResult" class="review-feedback" :class="{ 'was-wrong': !submitResult.correct }" aria-live="polite"><h3><CircleCheck v-if="submitResult.correct" :size="22" aria-hidden="true" /><X v-else :size="22" aria-hidden="true" />{{ submitResult.correct ? '回答正确' : '回答错误' }}<span>正确答案：<strong>{{ answerText(submitResult.answer) }}</strong></span></h3><div v-if="submitResult.analysis" class="review-explanation"><strong>解析：</strong><MarkdownStream :text="submitResult.analysis" /></div></section>
        <section v-if="reference" class="review-feedback" aria-live="polite"><h3><CircleCheck :size="22" aria-hidden="true" />参考答案</h3><MarkdownStream :text="reference.referenceAnswer || reference.answer || '暂无参考答案'" /><div v-if="reference.analysis" class="review-explanation"><strong>解析：</strong><MarkdownStream :text="reference.analysis" /></div></section>
        <div v-if="actionError" class="learning-error review-action-error" role="alert">{{ actionError }}</div>
        <footer class="review-card-footer">
          <button type="button" class="review-favorite" :aria-pressed="question.favorite" :disabled="busy" data-testid="review-favorite" @click="toggleFavorite"><Bookmark :size="17" :fill="question.favorite ? 'currentColor' : 'none'" aria-hidden="true" />{{ savingFavorite ? '保存中…' : question.favorite ? '已收藏' : '收藏' }}</button>
          <div v-if="readyToGrade" class="review-ratings" role="group" aria-label="掌握程度"><span>掌握程度</span><button v-for="rating in ratings" :key="rating.quality" type="button" :class="`review-rating is-${rating.tone}`" :disabled="busy" data-testid="review-rate" :data-quality="rating.quality" @click="gradeAndNext(rating.quality)"><component :is="rating.icon" :size="17" aria-hidden="true" />{{ rating.label }}</button></div>
          <div v-else-if="isObjective" class="review-submit"><button type="button" class="review-skip" :disabled="busy" data-testid="review-skip" @click="gradeAndNext(5, true)"><Zap :size="14" aria-hidden="true" />简单，跳过</button><button type="button" class="learning-button" :disabled="!userAnswer.trim() || busy" data-testid="review-submit" @click="submitObjective">{{ submitting ? '提交中…' : '提交答案' }}<Check :size="16" aria-hidden="true" /></button></div>
        </footer>
      </article>
      <aside class="revision-aside review-aside learning-panel" aria-label="复习进度">
        <section><h2 class="learning-section-title">复习进度</h2><div class="review-progress-detail"><div class="revision-ring" :style="{ '--revision-progress': `${percent}%` }" role="img" :aria-label="`本轮复习已完成 ${percent}%`"><div><strong>{{ percent }}%</strong></div></div><dl><div><dt>已完成</dt><dd>{{ index }}</dd></div><div><dt>待复习</dt><dd>{{ total - index }}</dd></div></dl></div></section>
        <details class="review-shortcuts" data-testid="review-shortcuts"><summary><Keyboard :size="18" aria-hidden="true" />快捷键</summary><div v-if="readyToGrade" class="review-keyboard-list"><p v-for="(rating, i) in ratings" :key="rating.quality"><kbd>{{ i + 1 }}</kbd><span>{{ rating.label }}</span></p></div><div v-else class="review-keyboard-list"><p v-if="isObjective"><kbd>1–{{ choices.length }}</kbd><span>选择选项</span></p><p><kbd>Enter</kbd><span>{{ isObjective ? '提交答案' : '查看参考答案' }}</span></p></div></details>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.review-card { padding: 24px; min-width: 0; }
.review-card-head { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px; padding-bottom: 20px; border-bottom: 1px solid var(--border-200); }
.review-type { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; color: var(--text-500); font-size: 12px; }
.review-type :deep(.type-badge[class]) { padding: 0; background: transparent; border-radius: 0; }
.review-question-progress { font-size: 12px; color: var(--text-500); font-variant-numeric: tabular-nums; }
.review-question-title { margin: 24px 0; font-size: 23px; font-weight: 700; line-height: 1.9; color: var(--text-900); overflow-wrap: anywhere; }
.review-options { display: grid; gap: 12px; }
.review-option { display: flex; align-items: center; gap: 16px; width: 100%; padding: 16px; border: 1px solid var(--border-200); border-radius: 8px; background: var(--bg-surface); color: var(--text-900); font-size: 15px; line-height: 1.8; text-align: left; transition: border-color 160ms ease, background-color 160ms ease; }
.review-option:hover:not(:disabled) { border-color: var(--primary-500); background: var(--primary-50); }
.review-option-marker { display: grid; place-items: center; width: 34px; height: 34px; border-radius: 50%; flex-shrink: 0; color: var(--primary-700); background: var(--primary-50); font: 600 15px var(--font-mono); }
.review-option-content { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.review-option.is-selected { border-color: var(--primary-600); background: var(--primary-50); }
.review-option.is-selected .review-option-marker { color: var(--btn-primary-fg); background: var(--primary-600); }
.review-option.is-correct { color: var(--success-600); border-color: var(--success-600); background: var(--success-50); }
.review-option.is-wrong { color: var(--revision-danger-ink); border-color: var(--revision-danger-ink); background: var(--danger-50); }
.review-option.is-wrong .review-option-marker { color: var(--bg-surface); background: var(--danger-600); }
.review-option-state { display: flex; align-items: center; gap: 6px; font-size: 11px; }
.review-option:disabled { cursor: default; }
.review-feedback { padding: 22px; margin-top: 24px; border-radius: 8px; background: var(--primary-50); color: var(--text-700); }
.review-feedback h3 { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; color: var(--primary-700); font-size: 15px; }
.review-feedback h3 span { margin-left: auto; }
.review-explanation { margin-top: 16px; font-size: 14px; line-height: 1.9; }
.review-explanation > strong { color: var(--primary-700); }
.review-card-footer { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 16px; margin-top: 24px; padding-top: 20px; border-top: 1px solid var(--border-200); }
.review-favorite { display: inline-flex; align-items: center; gap: 9px; color: var(--text-500); font-size: 12px; padding-block: 8px; }
.review-favorite[aria-pressed='true'] { color: var(--primary-700); }
.review-ratings { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.review-ratings > span { font-size: 11px; color: var(--text-500); }
.review-rating { display: inline-flex; align-items: center; justify-content: center; gap: 6px; min-height: 40px; padding: 8px 12px; border: 1px solid var(--border-200); border-radius: 7px; font-size: 12px; }
.review-rating.is-again { color: var(--revision-danger-ink); background: var(--danger-50); border-color: var(--danger-200); }
.review-rating.is-hard { color: var(--revision-gold-ink); background: var(--accent-100); border-color: var(--accent-500); }
.review-rating.is-good { color: var(--jade-700); background: var(--jade-soft); border-color: var(--jade-ring); }
.review-rating.is-easy { color: var(--btn-primary-fg); background: var(--btn-primary-bg); border-color: var(--primary-600); box-shadow: var(--btn-primary-shadow); }
.review-rating:hover:not(:disabled) { border-color: var(--text-700); }
.review-rating:disabled, .review-favorite:disabled { opacity: .6; cursor: wait; }
.review-submit { display: flex; align-items: center; flex-wrap: wrap; gap: 14px; }
.review-skip { display: inline-flex; align-items: center; gap: 6px; color: var(--text-500); font-size: 11px; }
.review-action-error { margin: 20px 0 0; }
.review-progress-detail { display: flex; align-items: center; gap: 22px; margin-top: 22px; }
.review-progress-detail dl { flex: 1; min-width: 0; }
.review-progress-detail dl > div { display: flex; justify-content: space-between; gap: 10px; margin-block: 12px; font-size: 12px; }
.review-progress-detail dt { color: var(--text-500); }
.review-progress-detail dd { color: var(--primary-700); font-weight: 600; font-variant-numeric: tabular-nums; }
.review-shortcuts { padding-top: 20px; margin-top: 24px; border-top: 1px solid var(--border-200); }
.review-shortcuts summary { cursor: pointer; font-size: 14px; font-weight: 600; color: var(--text-700); }
.review-shortcuts summary svg { display: inline-block; vertical-align: middle; margin: 0 6px; }
.review-keyboard-list { margin-top: 16px; }
.review-keyboard-list p { display: flex; align-items: center; gap: 14px; font-size: 12px; }
.review-keyboard-list kbd { display: inline-block; min-width: 28px; padding: 2px 6px; border: 1px solid var(--border-200); border-radius: 4px; background: var(--bg-surface); color: var(--text-700); font: 12px/22px var(--font-mono); text-align: center; }
.review-empty { min-height: 400px; padding: 48px 28px; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 20px; text-align: center; color: var(--primary-700); }
.review-empty h2 { font-size: 28px; }
.review-empty p { color: var(--text-500); font-size: 14px; line-height: 1.9; }
@media (max-width: 1250px) { .review-progress-detail { gap: 12px; } .review-progress-detail .revision-ring { width: 96px; height: 96px; } }
@media (max-width: 1100px) { .review-shortcuts { margin: 0; padding: 0; border: 0; } }
@media (max-width: 760px) { .review-card { padding: 18px; } .review-question-title { font-size: 20px; } .review-option { padding: 12px; gap: 12px; flex-wrap: wrap; } .review-option-state { flex-basis: 100%; padding-left: 46px; } }
</style>
