<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  BookOpen,
  Check,
  Flag,
  Send,
  Sparkles,
  X,
} from 'lucide-vue-next'
import AppButton from '@/components/AppButton.vue'
import '@/styles/learning-feedback.css'
import AiExplanationStream from '@/components/AiExplanationStream.vue'
import ConfirmModal from '@/components/ConfirmModal.vue'
import CountdownTimer from '@/components/CountdownTimer.vue'
import OptionItem from '@/components/OptionItem.vue'
import QuestionPalette from '@/components/QuestionPalette.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import { usePracticeStore, type AnswerState } from '@/stores/practice'
import { usePreferenceStore } from '@/stores/preference'
import LearningWorkspace from '@/components/LearningWorkspace.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import type { QuestionDetailVO } from '@/types/api'

const router = useRouter()
const practiceStore = usePracticeStore()
const preferenceStore = usePreferenceStore()

const session = computed(() => practiceStore.session)
const question = computed(() => practiceStore.currentQuestion)
const currentIndex = computed(() => session.value?.currentIndex ?? 0)

const operationError = ref('')
const finishError = ref('')
const startingSet = ref(false)
const viewedIndices = ref(new Set<number>())
const savingIdx = ref<number | null>(null)
const gradingIdx = ref<number | null>(null)
const showSubmitConfirm = ref(false)
const finishing = ref(false)
const showExitConfirm = ref(false)
const exiting = ref(false)
/** 刚答对的题目序号，触发轻弹反馈 */
const justCorrectIdx = ref<number | null>(null)
/** 已展开 AI 解析的题目 ID 集合（支持任意题目独立展开/收起） */
const openExplanationIds = ref(new Set<number>())
let exitTarget: string | null = null

const isAnswerReview = computed(() => session.value?.mode === 'ANSWER_REVIEW')
const busy = computed(
  () =>
    savingIdx.value !== null ||
    gradingIdx.value !== null ||
    finishing.value ||
    exiting.value ||
    startingSet.value,
)
const reviewFlags = computed(
  () => session.value?.questions.map((_, index) => viewedIndices.value.has(index)) ?? [],
)
const completedCount = computed(() =>
  isAnswerReview.value ? viewedIndices.value.size : practiceStore.answeredCount,
)
const progressPercent = computed(() =>
  practiceStore.total ? Math.round((completedCount.value / practiceStore.total) * 100) : 0,
)
const draftedFlags = computed(
  () => session.value?.answers.map((a) => !a.submitted && a.userAnswer.trim() !== '') ?? [],
)
const hasPending = computed(
  () => !isAnswerReview.value && (practiceStore.blankCount > 0 || practiceStore.unsavedCount > 0),
)

watch(
  [() => session.value, currentIndex],
  ([currentSession, index], previous) => {
    if (currentSession !== previous?.[0]) {
      viewedIndices.value = new Set()
      openExplanationIds.value = new Set()
      justCorrectIdx.value = null
      void nextTick(setupScrollObserver)
    }
    if (currentSession?.mode === 'ANSWER_REVIEW') {
      viewedIndices.value.add(index)
    }
  },
  { immediate: true },
)

/* ---------- 计时 ---------- */
let timerId: ReturnType<typeof setInterval> | null = null
const questionEnteredAt = new Map<number, number>()

function markEntered(idx: number) {
  if (!questionEnteredAt.has(idx)) {
    questionEnteredAt.set(idx, Date.now())
  }
}

function startTimer() {
  if (timerId || isAnswerReview.value) return
  markEntered(currentIndex.value)
  timerId = setInterval(() => practiceStore.tick(), 1000)
}

function stopTimer() {
  if (!timerId) return
  clearInterval(timerId)
  timerId = null
}

watch(isAnswerReview, (reviewing) => {
  if (reviewing) stopTimer()
  else startTimer()
})

/* ---------- 滚动联动右侧答题卡 ---------- */
const sectionEls = new Map<number, HTMLElement>()
let observer: IntersectionObserver | null = null
let jumpLockUntil = 0

function setSectionRef(idx: number, el: unknown) {
  if (el instanceof HTMLElement) {
    sectionEls.set(idx, el)
  } else {
    sectionEls.delete(idx)
  }
}

function teardownScrollObserver() {
  if (observer) {
    observer.disconnect()
    observer = null
  }
}

function setupScrollObserver() {
  teardownScrollObserver()
  if (typeof IntersectionObserver === 'undefined' || !session.value) return
  observer = new IntersectionObserver(
    (entries) => {
      if (Date.now() < jumpLockUntil) return
      for (const entry of entries) {
        if (!entry.isIntersecting) continue
        const idx = Number((entry.target as HTMLElement).dataset.qidx)
        if (!Number.isNaN(idx) && idx !== currentIndex.value) {
          practiceStore.setIndex(idx)
          markEntered(idx)
        }
      }
    },
    { rootMargin: '-18% 0px -62% 0px', threshold: 0 },
  )
  sectionEls.forEach((el) => observer?.observe(el))
}

function jumpTo(index: number) {
  if (busy.value) return
  operationError.value = ''
  jumpLockUntil = Date.now() + 650
  practiceStore.setIndex(index)
  markEntered(index)
  if (isAnswerReview.value) {
    viewedIndices.value.add(index)
  }
  const el = sectionEls.get(index)
  if (el && typeof el.scrollIntoView === 'function') {
    const reduced =
      typeof window !== 'undefined' &&
      window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
    el.scrollIntoView({ behavior: reduced ? 'auto' : 'smooth', block: 'start' })
  }
}

/* ---------- 按题作答交互 ---------- */
function answerAt(idx: number): AnswerState | undefined {
  return session.value?.answers[idx]
}

function multipleSetAt(idx: number): Set<string> {
  const a = answerAt(idx)
  if (!a || !a.userAnswer) return new Set()
  return new Set(a.userAnswer.split(','))
}

function isChosenAt(idx: number, q: QuestionDetailVO, value: string): boolean {
  const a = answerAt(idx)
  if (!a) return false
  if (q.type === 'MULTIPLE') return multipleSetAt(idx).has(value)
  return a.userAnswer === value
}

function optionStateAt(idx: number, q: QuestionDetailVO, value: string): 'idle' | 'correct' | 'wrong' {
  const a = answerAt(idx)
  if (!a || (!a.submitted && !isAnswerReview.value)) return 'idle'
  const correctList = (a.answer ?? '').split(',').map((s) => s.trim())
  const isCorrectOption = correctList.includes(value)
  if (isCorrectOption) return 'correct'
  if (isChosenAt(idx, q, value)) return 'wrong'
  return 'idle'
}

function chooseSingleAt(idx: number, label: string) {
  const a = answerAt(idx)
  if (isAnswerReview.value || !a || a.submitted) return
  markEntered(idx)
  practiceStore.setIndex(idx)
  practiceStore.updateDraftAt(idx, label)
}

function toggleMultipleAt(idx: number, label: string) {
  const a = answerAt(idx)
  if (isAnswerReview.value || !a || a.submitted) return
  markEntered(idx)
  practiceStore.setIndex(idx)
  const set = multipleSetAt(idx)
  if (set.has(label)) set.delete(label)
  else set.add(label)
  practiceStore.updateDraftAt(idx, Array.from(set).sort().join(','))
}

function chooseJudgeAt(idx: number, value: 'T' | 'F') {
  const a = answerAt(idx)
  if (isAnswerReview.value || !a || a.submitted) return
  markEntered(idx)
  practiceStore.setIndex(idx)
  practiceStore.updateDraftAt(idx, value)
}

function onEssayInputAt(idx: number, event: Event) {
  const a = answerAt(idx)
  if (isAnswerReview.value || !a || a.submitted) return
  markEntered(idx)
  practiceStore.setIndex(idx)
  practiceStore.updateDraftAt(idx, (event.target as HTMLTextAreaElement).value)
}

function toggleMarkAt(idx: number) {
  if (isAnswerReview.value || busy.value) return
  practiceStore.toggleMarkAt(idx)
}

function isExplanationShown(questionId: number): boolean {
  return openExplanationIds.value.has(questionId)
}

function toggleExplanation(questionId: number) {
  const next = new Set(openExplanationIds.value)
  if (next.has(questionId)) next.delete(questionId)
  else next.add(questionId)
  openExplanationIds.value = next
}

async function submitQuestionAt(idx: number) {
  const a = answerAt(idx)
  if (busy.value || isAnswerReview.value || !a || a.submitted) return
  if (!a.userAnswer.trim()) {
    ElMessage.warning(`请先完成第 ${idx + 1} 题再提交`)
    return
  }
  operationError.value = ''
  savingIdx.value = idx
  try {
    const startMs = questionEnteredAt.get(idx) ?? Date.now()
    const spent = Math.max(1, Math.round((Date.now() - startMs) / 1000))
    const result = await practiceStore.submitAt(idx, spent)
    if (result?.correct === true) {
      justCorrectIdx.value = idx
      if (preferenceStore.autoAdvance && idx < practiceStore.total - 1) {
        setTimeout(() => jumpTo(idx + 1), 620)
      }
    }
  } catch {
    operationError.value = '答案保存失败，作答已保留，请重试。'
  } finally {
    savingIdx.value = null
  }
}

async function gradeSelfAt(idx: number, correct: boolean) {
  if (busy.value || isAnswerReview.value) return
  operationError.value = ''
  gradingIdx.value = idx
  try {
    await practiceStore.gradeAt(idx, correct)
  } catch {
    operationError.value = '自评保存失败，请重试。'
  } finally {
    gradingIdx.value = null
  }
}

/* ---------- 交卷 ---------- */
function requestFinish() {
  finishError.value = ''
  showSubmitConfirm.value = true
}

async function confirmFinish() {
  if (finishing.value) return
  finishing.value = true
  finishError.value = ''
  try {
    const results = await practiceStore.submitAllDrafts()
    if (results.some((result) => result.status === 'rejected')) {
      finishError.value = '部分答案保存失败，请重试交卷，或返回检查。已保存的答案会保留。'
      return
    }
    practiceStore.finish()
    showSubmitConfirm.value = false
    router.replace('/practice/result')
  } catch {
    finishError.value = '交卷失败，请重试。当前作答已保留。'
  } finally {
    finishing.value = false
  }
}

/* ---------- 退出练习 ---------- */
function defaultExitTarget() {
  const subjectId = session.value?.source?.subjectId
  return subjectId ? `/subjects/${subjectId}/questions` : '/subjects'
}

function closeExitConfirm() {
  showExitConfirm.value = false
  exitTarget = null
}

function completeDirectExit() {
  const target = exitTarget || defaultExitTarget()
  exitTarget = null
  showExitConfirm.value = false
  practiceStore.clear()
  router.push(target)
}

function requestExit(target?: string) {
  exitTarget = target || defaultExitTarget()
  if (!hasPending.value) {
    completeDirectExit()
    return
  }
  showExitConfirm.value = true
}

async function keepCompletedAndExit() {
  exiting.value = true
  try {
    const results = await practiceStore.submitAllDrafts()
    if (results.some((result) => result.status === 'rejected')) {
      ElMessage.error('部分已填写题目保存失败，请稍后重试或选择直接退出。')
      return
    }
    ElMessage.success('已保留本次已完成题目。')
    completeDirectExit()
  } finally {
    exiting.value = false
  }
}

async function startSetPracticeFromReview() {
  const source = session.value?.source
  if (startingSet.value || !source?.setId || !session.value) return
  startingSet.value = true
  operationError.value = ''
  try {
    await practiceStore.startSet(source.setId, session.value.title, source.subjectId)
  } catch {
    operationError.value = '练习加载失败，请重试。'
  } finally {
    startingSet.value = false
  }
}

/* ---------- 生命周期 ---------- */
onMounted(() => {
  if (!session.value) {
    router.replace('/subjects')
    return
  }
  if (session.value.finished) {
    router.replace('/practice/result')
    return
  }
  if (!isAnswerReview.value) {
    startTimer()
  }
  void nextTick(setupScrollObserver)
})

onBeforeUnmount(() => {
  stopTimer()
  teardownScrollObserver()
  practiceStore.persist()
})

onBeforeRouteLeave((to) => {
  if (!session.value || session.value.finished || isAnswerReview.value || !hasPending.value) {
    return true
  }
  exitTarget = to.fullPath
  showExitConfirm.value = true
  return false
})
</script>

<template>
  <LearningWorkspace v-if="session && question" flush>
    <div
      class="practice-page"
      :class="{ 'is-answer-review': isAnswerReview }"
      data-testid="practice-page"
      :data-mode="isAnswerReview ? 'answer-review' : 'practice'"
      :data-question-id="question.id"
      :data-state="busy ? 'busy' : operationError ? 'error' : 'ready'"
    >
      <!-- 一体化顶部进度与交卷控制条（无外边距浮动卡片） -->
      <header class="exam-topbar">
        <LearningPageHeader :title="session.title" />
        <div class="topbar-title-col">
          <strong class="topbar-session-name">{{ session.title }}</strong>
          <span class="topbar-mode-tag">{{ isAnswerReview ? '答案查看' : '连贯练习' }}</span>
        </div>

        <div class="paper-overview">
          <div class="paper-progress-summary">
            <span>{{ isAnswerReview ? '已查看' : '已完成' }}</span>
            <strong class="font-mono">{{ completedCount }} / {{ practiceStore.total }}</strong>
          </div>
          <div
            class="paper-progress-track"
            role="progressbar"
            :aria-valuenow="progressPercent"
            aria-valuemin="0"
            aria-valuemax="100"
          >
            <i :style="{ width: `${progressPercent}%` }" />
          </div>
        </div>

        <div class="topbar-actions">
          <CountdownTimer v-if="!isAnswerReview" :seconds="session.elapsedSeconds" />
          <button type="button" class="learning-button is-outline topbar-btn" :disabled="busy" @click="requestExit()">
            {{ isAnswerReview ? '退出查看' : '退出练习' }}
          </button>
          <AppButton
            v-if="isAnswerReview && session.source?.setId"
            size="sm"
            :loading="startingSet"
            @click="startSetPracticeFromReview"
          >
            开始练习
          </AppButton>
          <AppButton v-else-if="!isAnswerReview" size="sm" :disabled="busy" @click="requestFinish">
            <Send :size="15" aria-hidden="true" />交卷
          </AppButton>
        </div>
      </header>

      <p v-if="operationError" class="learning-error practice-error-banner" role="alert">
        {{ operationError }}
      </p>

      <!-- 主体：左全题连贯长卷 + 右 1px 无缝拼接答题卡（无浮动卡片） -->
      <div class="exam-unified">
        <div class="paper-stream">
          <div class="paper-inner">
            <section
              v-for="(q, idx) in session.questions"
              :id="`practice-q-${idx}`"
              :key="q.id"
              :ref="(el) => setSectionRef(idx, el)"
              class="q-section"
              :data-qidx="idx"
              :data-question-id="q.id"
            >
              <header class="q-head">
                <div class="q-meta">
                  <span class="q-num font-mono">{{ String(idx + 1).padStart(2, '0') }}</span>
                  <QuestionTypeBadge :type="q.type" />
                  <span v-if="q.categoryName" class="q-cat">{{ q.categoryName }}</span>
                </div>
                <button
                  v-if="!isAnswerReview"
                  type="button"
                  class="q-mark-btn"
                  :class="{ 'is-marked': answerAt(idx)?.marked }"
                  :aria-pressed="Boolean(answerAt(idx)?.marked)"
                  :disabled="busy"
                  @click="toggleMarkAt(idx)"
                >
                  <Flag :size="14" aria-hidden="true" />
                  {{ answerAt(idx)?.marked ? '已标记' : '标记本题' }}
                </button>
              </header>

              <div class="q-stem">{{ q.content }}</div>

              <!-- 单选 / 多选 -->
              <div
                v-if="q.type === 'SINGLE' || q.type === 'MULTIPLE'"
                class="options-list"
                :role="q.type === 'MULTIPLE' ? 'group' : 'radiogroup'"
                :aria-label="`第 ${idx + 1} 题选项`"
              >
                <OptionItem
                  v-for="opt in q.options"
                  :key="opt.label"
                  :label="opt.label"
                  :content="opt.content"
                  :multiple="q.type === 'MULTIPLE'"
                  :selected="isChosenAt(idx, q, opt.label)"
                  :disabled="Boolean(answerAt(idx)?.submitted) || isAnswerReview || busy"
                  :state="optionStateAt(idx, q, opt.label)"
                  :review="isAnswerReview"
                  :pop="justCorrectIdx === idx && optionStateAt(idx, q, opt.label) === 'correct'"
                  @toggle="q.type === 'MULTIPLE' ? toggleMultipleAt(idx, opt.label) : chooseSingleAt(idx, opt.label)"
                />
              </div>

              <!-- 判断题 -->
              <div v-else-if="q.type === 'JUDGE'" class="judge-row" role="group" :aria-label="`第 ${idx + 1} 题判断`">
                <button
                  v-for="judge in ([{ value: 'T', label: '正确' }, { value: 'F', label: '错误' }] as const)"
                  :key="judge.value"
                  type="button"
                  class="judge-btn"
                  :class="[
                    { 'is-selected': isChosenAt(idx, q, judge.value) },
                    (answerAt(idx)?.submitted || isAnswerReview) && optionStateAt(idx, q, judge.value) !== 'idle'
                      ? `is-${optionStateAt(idx, q, judge.value)}`
                      : '',
                    { 'pop-correct': justCorrectIdx === idx && optionStateAt(idx, q, judge.value) === 'correct' },
                  ]"
                  :disabled="Boolean(answerAt(idx)?.submitted) || isAnswerReview || busy"
                  :aria-pressed="isChosenAt(idx, q, judge.value)"
                  @click="chooseJudgeAt(idx, judge.value)"
                >
                  <Check v-if="judge.value === 'T'" :size="18" :stroke-width="2" aria-hidden="true" />
                  <X v-else :size="18" :stroke-width="2" aria-hidden="true" />
                  {{ judge.label }}
                </button>
              </div>

              <!-- 简答题（答案查看态） -->
              <div v-else-if="isAnswerReview" class="answer-review-reference">
                <h3 class="reference-title"><BookOpen :size="17" aria-hidden="true" />参考答案</h3>
                <p class="reference-text">{{ answerAt(idx)?.referenceAnswer || q.referenceAnswer || '暂无参考答案' }}</p>
              </div>

              <!-- 简答题（作答态） -->
              <div v-else class="essay-area">
                <label class="visually-hidden" :for="`essay-input-${idx}`">第 {{ idx + 1 }} 题作答区</label>
                <textarea
                  :id="`essay-input-${idx}`"
                  class="essay-input font-body"
                  :value="answerAt(idx)?.userAnswer ?? ''"
                  :disabled="Boolean(answerAt(idx)?.submitted) || busy"
                  rows="5"
                  placeholder="输入解题过程与答案…"
                  @input="onEssayInputAt(idx, $event)"
                />
              </div>

              <!-- 单题工具条：提交保存 + AI 答案解析（每题独立恢复） -->
              <div class="q-action-row">
                <AppButton
                  v-if="!isAnswerReview && !answerAt(idx)?.submitted"
                  size="sm"
                  :loading="savingIdx === idx"
                  :disabled="busy || !answerAt(idx)?.userAnswer.trim()"
                  @click="submitQuestionAt(idx)"
                >
                  <Check :size="15" aria-hidden="true" />提交本题
                </AppButton>

                <button
                  v-if="!isAnswerReview"
                  type="button"
                  class="ai-explain-btn"
                  :class="{ 'is-open': isExplanationShown(q.id) }"
                  :aria-expanded="isExplanationShown(q.id)"
                  :data-testid="`practice-ai-btn-${q.id}`"
                  @click="toggleExplanation(q.id)"
                >
                  <Sparkles :size="15" :stroke-width="1.8" aria-hidden="true" />
                  {{ isExplanationShown(q.id) ? '收起 AI 解析' : 'AI 答案解析' }}
                </button>

                <span v-if="!isAnswerReview && answerAt(idx)?.submitted" class="q-saved-pill">
                  {{ answerAt(idx)?.correct === true ? '已判定正确' : answerAt(idx)?.correct === false ? '已收录错题本' : '已提交 · 待自评' }}
                </span>
              </div>

              <!-- 提交反馈与官方解析 -->
              <Transition name="reveal">
                <div v-if="answerAt(idx)?.submitted || isAnswerReview" class="feedback" aria-live="polite">
                  <div v-if="isAnswerReview && q.type !== 'ESSAY'" class="review-answer-summary">
                    <Check :size="18" aria-hidden="true" />
                    <h3>正确答案</h3>
                    <strong class="font-mono">
                      {{ answerAt(idx)?.answer === 'T' ? '正确' : answerAt(idx)?.answer === 'F' ? '错误' : answerAt(idx)?.answer || '暂无答案' }}
                    </strong>
                  </div>

                  <p
                    v-if="!isAnswerReview && answerAt(idx)?.correct !== null"
                    class="verdict"
                    :class="answerAt(idx)?.correct ? 'is-correct' : 'is-wrong'"
                  >
                    <Check v-if="answerAt(idx)?.correct" :size="17" :stroke-width="2.4" aria-hidden="true" />
                    <X v-else :size="17" :stroke-width="2.4" aria-hidden="true" />
                    {{ answerAt(idx)?.correct ? '回答正确' : '回答错误' }}
                    <span v-if="answerAt(idx)?.answer" class="verdict-answer">
                      正确答案：<strong class="font-mono">{{ answerAt(idx)?.answer === 'T' ? '正确' : answerAt(idx)?.answer === 'F' ? '错误' : answerAt(idx)?.answer }}</strong>
                    </span>
                  </p>

                  <!-- 大题参考答案与自评 -->
                  <div v-if="q.type === 'ESSAY' && !isAnswerReview" class="reference-card">
                    <h3>参考答案</h3>
                    <p class="reference-text">{{ answerAt(idx)?.referenceAnswer || '暂无参考答案' }}</p>
                    <div v-if="!answerAt(idx)?.selfGraded && answerAt(idx)?.correct === null" class="self-grade">
                      <p class="self-grade-label">请对照参考答案完成自评：</p>
                      <div class="self-grade-actions">
                        <button
                          type="button"
                          class="grade-btn is-right"
                          :disabled="gradingIdx === idx"
                          @click="gradeSelfAt(idx, true)"
                        >
                          <Check :size="15" :stroke-width="2.4" aria-hidden="true" />我答对了
                        </button>
                        <button
                          type="button"
                          class="grade-btn is-wrong"
                          :disabled="gradingIdx === idx"
                          @click="gradeSelfAt(idx, false)"
                        >
                          <X :size="15" :stroke-width="2.4" aria-hidden="true" />我答错了
                        </button>
                      </div>
                    </div>
                    <p v-else-if="answerAt(idx)?.selfGraded" class="self-graded-tip">
                      已记录自评结果：{{ answerAt(idx)?.correct ? '答对' : '答错（已加入错题本）' }}
                    </p>
                  </div>

                  <div v-if="answerAt(idx)?.analysis" class="analysis-card">
                    <h3>题目解析</h3>
                    <p>{{ answerAt(idx)?.analysis }}</p>
                  </div>
                </div>
              </Transition>

              <!-- 单题 AI 流式解析内联区 -->
              <Transition name="reveal">
                <section
                  v-if="!isAnswerReview && isExplanationShown(q.id)"
                  class="q-ai-panel"
                  aria-label="AI 答案解析"
                >
                  <header class="q-ai-head">
                    <span class="q-ai-title">
                      <Sparkles :size="16" :stroke-width="1.8" aria-hidden="true" />
                      AI 答案解析
                    </span>
                    <button
                      type="button"
                      class="q-ai-close"
                      aria-label="收起 AI 解析"
                      @click="toggleExplanation(q.id)"
                    >
                      <X :size="16" aria-hidden="true" />
                    </button>
                  </header>
                  <div class="q-ai-body">
                    <AiExplanationStream
                      :key="q.id"
                      :question-id="q.id"
                      :user-answer="answerAt(idx)?.userAnswer.trim() || '未作答'"
                    />
                  </div>
                </section>
              </Transition>
            </section>
          </div>
        </div>

        <!-- 右侧无缝拼接答题卡（无浮动阴影与间距） -->
        <aside class="palette-col" aria-label="答题卡导航">
          <div class="palette-sticky">
            <QuestionPalette
              :total="practiceStore.total"
              :current-index="currentIndex"
              :answered="session.answers.map((a) => a.submitted)"
              :drafted="draftedFlags"
              :marked="session.answers.map((a) => a.marked)"
              :viewed="reviewFlags"
              :answer-review="isAnswerReview"
              :disabled="busy"
              @jump="jumpTo"
            />
          </div>
        </aside>
      </div>

      <!-- 交卷确认 -->
      <ConfirmModal
        :open="showSubmitConfirm"
        title="确认交卷？"
        confirm-text="确认交卷"
        cancel-text="返回检查"
        :danger="hasPending"
        :loading="finishing"
        @confirm="confirmFinish"
        @cancel="showSubmitConfirm = false"
      >
        <p v-if="finishError" class="finish-error" role="alert">{{ finishError }}</p>
        <template v-if="hasPending">
          <p class="pending-tip">
            还有<template v-if="practiceStore.blankCount > 0">
              <strong class="unanswered-count">{{ practiceStore.blankCount }}</strong> 题未作答</template><template
              v-if="practiceStore.blankCount > 0 && practiceStore.unsavedCount > 0"
            >、</template><template v-if="practiceStore.unsavedCount > 0">
              <strong class="unanswered-count">{{ practiceStore.unsavedCount }}</strong> 题已作答未保存</template>。
          </p>
          <p class="pending-hint">
            建议返回<template v-if="practiceStore.blankCount > 0">作答</template><template
              v-if="practiceStore.blankCount > 0 && practiceStore.unsavedCount > 0"
            >、</template><template v-if="practiceStore.unsavedCount > 0">保存</template>。
            若直接交卷，未保存的将自动保存并计分，未作答的按 0 分处理。
          </p>
        </template>
        <p v-else>全部题目已保存完毕，交卷后即可查看本次成绩单。</p>
      </ConfirmModal>

      <!-- 退出确认 -->
      <ConfirmModal
        :open="showExitConfirm"
        title="还有未完成题目"
        :loading="exiting"
        @cancel="closeExitConfirm"
      >
        <p class="pending-tip">
          当前还有<template v-if="practiceStore.blankCount > 0">
            <strong class="unanswered-count">{{ practiceStore.blankCount }}</strong> 题未作答</template><template
            v-if="practiceStore.blankCount > 0 && practiceStore.unsavedCount > 0"
          >、</template><template v-if="practiceStore.unsavedCount > 0">
            <strong class="unanswered-count">{{ practiceStore.unsavedCount }}</strong> 题已作答未保存</template>。
        </p>
        <p class="pending-hint">
          保留退出会先保存所有已填写题目并结束本次作答；直接退出会丢弃当前未保存草稿。已保存的历史答题记录不会被删除。
        </p>
        <template #actions>
          <button type="button" class="exit-choice is-keep" :disabled="exiting" @click="keepCompletedAndExit">
            {{ exiting ? '正在保存…' : '保留已完成题目并退出' }}
          </button>
          <button type="button" class="exit-choice is-direct" :disabled="exiting" @click="completeDirectExit">
            直接退出
          </button>
          <button type="button" class="exit-choice is-cancel" :disabled="exiting" @click="closeExitConfirm">取消</button>
        </template>
      </ConfirmModal>
    </div>
  </LearningWorkspace>
</template>

<style scoped>
/* 一体化无缝长卷练习室：彻底去除浮动卡片，顶栏/长卷/答题卡以 1px 分割线连成一体 */
.practice-page {
  --practice-danger: var(--danger-600);
  min-height: calc(100svh - 60px);
  display: flex;
  flex-direction: column;
  background: var(--bg-surface);
  color: var(--text-700);
}

.exam-topbar {
  position: sticky;
  top: 60px;
  z-index: 15;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 14px 24px;
  min-height: 60px;
  padding: 10px clamp(20px, 3vw, 40px);
  background: var(--bg-surface);
  border-bottom: 1px solid var(--border-200);
}

.topbar-title-col {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  max-width: 360px;
}

.topbar-session-name {
  font-size: 15px;
  font-weight: 700;
  color: var(--text-900);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.topbar-mode-tag {
  flex-shrink: 0;
  padding: 2px 8px;
  border-radius: 5px;
  background: var(--surface-raised);
  border: 1px solid var(--border-200);
  color: var(--text-500);
  font-size: 11.5px;
  font-weight: 600;
}

.paper-overview {
  flex: 1 1 200px;
  max-width: 340px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.paper-progress-summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: var(--text-500);
}

.paper-progress-summary strong {
  color: var(--text-900);
  font-weight: 700;
}

.paper-progress-track {
  height: 4px;
  border-radius: 99px;
  background: var(--surface-sunken);
  overflow: hidden;
}

.paper-progress-track i {
  display: block;
  height: 100%;
  background: var(--jade-600);
  transition: width 220ms var(--ease-out);
}

.topbar-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-left: auto;
}

.topbar-btn {
  min-height: 36px;
  padding: 6px 14px;
  font-size: 13px;
}

.practice-error-banner {
  margin: 16px clamp(20px, 3vw, 40px) 0;
}

/* 左右 1px 无缝拼接一体化网格 */
.exam-unified {
  flex: 1 1 auto;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 292px;
  align-items: stretch;
  background: var(--bg-surface);
}

.paper-stream {
  min-width: 0;
  background: var(--bg-surface);
}

.paper-inner {
  max-width: 880px;
  margin: 0 auto;
  padding: 0 clamp(20px, 4vw, 48px) 72px;
}

/* 每一题以 1px 细线自然分隔，无浮动卡片圆角/投影 */
.q-section {
  padding: 32px 0;
  border-bottom: 1px solid var(--border-200);
  scroll-margin-top: 132px;
}

.q-section:last-child {
  border-bottom: 0;
}

.q-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}

.q-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.q-num {
  font-size: 18px;
  font-weight: 800;
  letter-spacing: -0.02em;
  color: var(--text-900);
}

.q-cat {
  font-size: 12px;
  color: var(--text-500);
}

.q-mark-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 11px;
  border-radius: 7px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  color: var(--text-500);
  font-size: 12.5px;
  font-weight: 500;
  transition: border-color 140ms ease, color 140ms ease, background-color 140ms ease;
}

.q-mark-btn:hover:not(:disabled) {
  border-color: var(--ring-hover);
  color: var(--text-900);
}

.q-mark-btn.is-marked {
  border-color: var(--danger-200);
  background: var(--danger-50);
  color: var(--danger-600);
}

.q-stem {
  margin-bottom: 20px;
  font-size: 16px;
  line-height: 1.85;
  color: var(--text-900);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.options-list {
  display: flex;
  flex-direction: column;
  border-top: 1px solid var(--border-200);
}

.judge-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.judge-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 50px;
  padding: 10px 16px;
  border: 1px solid var(--border-200);
  border-radius: 9px;
  background: var(--bg-surface);
  color: var(--text-700);
  font-size: 15px;
  font-weight: 600;
  transition: border-color 140ms ease, background-color 140ms ease, color 140ms ease;
}

.judge-btn:hover:not(:disabled) {
  border-color: var(--ring-hover);
  background: var(--primary-50);
  color: var(--text-900);
}

.judge-btn.is-selected {
  border-color: var(--primary-600);
  background: var(--btn-primary-bg);
  color: var(--btn-primary-fg);
}

.judge-btn.is-correct {
  border-color: var(--success-600);
  background: var(--success-50);
  color: var(--success-600);
}

.judge-btn.is-wrong {
  border-color: var(--danger-600);
  background: var(--danger-50);
  color: var(--danger-600);
}

.essay-input {
  width: 100%;
  min-height: 128px;
  padding: 14px 16px;
  border: 1px solid var(--border-200);
  border-radius: 9px;
  background: var(--bg-page);
  color: var(--text-900);
  font-size: 15px;
  line-height: 1.85;
  resize: vertical;
  caret-color: var(--jade-600);
}

.essay-input::placeholder { color: var(--text-500); opacity: 1; }
.essay-input:focus-visible { outline: none; border-color: var(--primary-600); box-shadow: 0 0 0 3px var(--ring-subtle); }
.essay-input:disabled { opacity: 0.72; }

.q-action-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 20px;
}

/* AI 答案解析按钮：克制的 1% 翡翠微光信号 */
.ai-explain-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 14px;
  border-radius: 8px;
  border: 1px solid var(--jade-ring);
  background: var(--jade-soft);
  color: var(--jade-700);
  font-size: 13px;
  font-weight: 600;
  transition: background-color 140ms ease, color 140ms ease, border-color 140ms ease;
}

.ai-explain-btn:hover,
.ai-explain-btn.is-open {
  background: var(--jade-600);
  border-color: var(--jade-600);
  color: #ffffff;
}

html.dark .ai-explain-btn:hover,
html.dark .ai-explain-btn.is-open {
  color: #09090B;
}

.q-saved-pill {
  margin-left: auto;
  font-size: 12px;
  color: var(--text-500);
}

.feedback {
  margin-top: 20px;
  padding-top: 18px;
  border-top: 1px dashed var(--border-200);
}

.verdict {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 12px;
  padding: 12px 15px;
  border-radius: 8px;
  font-size: 14.5px;
  font-weight: 600;
}

.verdict.is-correct { background: var(--success-50); color: var(--success-600); }
.verdict.is-wrong { background: var(--danger-50); color: var(--danger-600); }
.verdict-answer { margin-left: auto; color: var(--text-700); font-size: 13px; font-weight: 500; }

.review-answer-summary {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  padding: 14px 16px;
  background: var(--jade-soft);
  border: 1px solid var(--jade-ring);
  border-radius: 8px;
  color: var(--jade-700);
}

.review-answer-summary h3 { color: inherit; font-size: 14px; }
.review-answer-summary strong { padding: 2px 9px; background: var(--bg-surface); border-radius: 5px; font-size: 15px; color: var(--text-900); }

.reference-card,
.analysis-card,
.answer-review-reference {
  margin-top: 16px;
}

.reference-card h3,
.analysis-card h3,
.reference-title {
  margin-bottom: 8px;
  color: var(--text-900);
  font-size: 14px;
  font-weight: 700;
}

.reference-title { display: flex; align-items: center; gap: 7px; }
.reference-title svg { color: var(--jade-600); }
.reference-text,
.analysis-card p { font-size: 14.5px; line-height: 1.85; color: var(--text-700); white-space: pre-wrap; overflow-wrap: anywhere; }

.answer-review-reference {
  padding: 16px 18px;
  border-radius: 9px;
  border: 1px solid var(--border-200);
  background: var(--bg-page);
}

.self-grade { margin-top: 16px; padding-top: 14px; border-top: 1px solid var(--border-200); }
.self-grade-label { font-size: 13px; color: var(--text-500); margin-bottom: 10px; }
.self-grade-actions { display: flex; flex-wrap: wrap; gap: 10px; }
.grade-btn { display: inline-flex; align-items: center; gap: 6px; min-height: 36px; padding: 6px 14px; border: 1px solid var(--border-200); border-radius: 7px; font-size: 13px; font-weight: 500; }
.grade-btn.is-right { color: var(--success-600); }
.grade-btn.is-right:hover { background: var(--success-50); border-color: var(--success-600); }
.grade-btn.is-wrong { color: var(--danger-600); }
.grade-btn.is-wrong:hover { background: var(--danger-50); border-color: var(--danger-600); }
.grade-btn:disabled { opacity: 0.6; cursor: wait; }
.self-graded-tip { font-size: 13px; color: var(--text-500); margin-top: 12px; }

/* 单题 AI 解析内联展开区 */
.q-ai-panel {
  margin-top: 18px;
  border: 1px solid var(--border-200);
  border-radius: 10px;
  background: var(--bg-page);
  overflow: hidden;
}

.q-ai-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 16px;
  border-bottom: 1px solid var(--border-200);
  background: var(--surface-raised);
}

.q-ai-title {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  font-weight: 700;
  color: var(--text-900);
}

.q-ai-title svg { color: var(--jade-600); }

.q-ai-close {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border-radius: 6px;
  color: var(--text-500);
}

.q-ai-close:hover { background: var(--primary-100); color: var(--text-900); }

.q-ai-body { padding: 14px 16px; }
.q-ai-body :deep(.ai-explanation-stream) { padding: 0; border: 0; border-radius: 0; background: transparent; }

/* 右侧无缝拼接答题卡区 */
.palette-col {
  min-width: 0;
  border-left: 1px solid var(--border-200);
  background: var(--bg-page);
  padding: 24px 20px;
}

.palette-sticky {
  position: sticky;
  top: 138px;
}

.unanswered-count { color: var(--danger-600); font-variant-numeric: tabular-nums; }
.pending-tip { color: var(--text-900); font-size: 15px; line-height: 1.8; }
.pending-hint { margin-top: 12px; color: var(--text-700); font-size: 13px; line-height: 1.8; }
.finish-error { margin-bottom: 16px; color: var(--danger-600); font-size: 13px; }
.exit-choice { min-height: 38px; padding: 7px 14px; border-radius: 8px; font-size: 13px; font-weight: 600; border: 1px solid var(--border-200); }
.exit-choice.is-keep { background: var(--btn-primary-bg); color: var(--btn-primary-fg); border-color: var(--primary-600); }
.exit-choice.is-direct { color: var(--danger-600); border-color: var(--danger-200); background: var(--danger-50); }
.exit-choice.is-cancel { background: var(--bg-surface); color: var(--text-700); }

@media (max-width: 980px) {
  .exam-unified { grid-template-columns: minmax(0, 1fr); }
  .palette-col { border-left: 0; border-top: 1px solid var(--border-200); }
  .palette-sticky { position: static; }
}
</style>
