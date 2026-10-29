<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  BookOpen,
  Check,
  ChevronLeft,
  ChevronRight,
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
import { usePracticeStore } from '@/stores/practice'
import { usePreferenceStore } from '@/stores/preference'
import LearningWorkspace from '@/components/LearningWorkspace.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'

const router = useRouter()
const practiceStore = usePracticeStore()
const preferenceStore = usePreferenceStore()

const session = computed(() => practiceStore.session)
const question = computed(() => practiceStore.currentQuestion)
const answerState = computed(() => practiceStore.currentAnswer)
const currentIndex = computed(() => session.value?.currentIndex ?? 0)

const operationError = ref('')
const finishError = ref('')
const startingSet = ref(false)
const viewedIndices = ref(new Set<number>())
const saving = ref(false)
const grading = ref(false)
const showSubmitConfirm = ref(false)
const finishing = ref(false)
const showExitConfirm = ref(false)
const exiting = ref(false)
/** 刚答对时触发选项轻弹 */
const justCorrect = ref(false)
let exitTarget: string | null = null

const isLast = computed(() => currentIndex.value >= practiceStore.total - 1)
const isAnswerReview = computed(() => session.value?.mode === 'ANSWER_REVIEW')
const busy = computed(() => saving.value || grading.value || finishing.value || exiting.value || startingSet.value)
const reviewFlags = computed(() => session.value?.questions.map((_, index) => viewedIndices.value.has(index)) ?? [])
const completedCount = computed(() => isAnswerReview.value ? viewedIndices.value.size : practiceStore.answeredCount)
const progressPercent = computed(() => practiceStore.total ? Math.round(completedCount.value / practiceStore.total * 100) : 0)
const questionLabel = computed(() => `第 ${currentIndex.value + 1} 题`)
watch([() => session.value, currentIndex], ([currentSession, index], previous) => {
  if (currentSession !== previous?.[0]) viewedIndices.value = new Set()
  if (currentSession?.mode === 'ANSWER_REVIEW') viewedIndices.value.add(index)
}, { immediate: true })
/** 每题是否"已作答未保存"（有草稿、未提交），供调色板高亮 */
const draftedFlags = computed(
  () => session.value?.answers.map((a) => !a.submitted && a.userAnswer.trim() !== '') ?? [],
)
const hasPending = computed(
  () => !isAnswerReview.value && (practiceStore.blankCount > 0 || practiceStore.unsavedCount > 0),
)

/* ---------- 计时 ---------- */
let timerId: ReturnType<typeof setInterval> | null = null
let enteredAt = Date.now()

function startTimer() {
  if (timerId || isAnswerReview.value) return
  enteredAt = Date.now()
  timerId = setInterval(() => practiceStore.tick(), 1000)
}

function stopTimer() {
  if (!timerId) return
  clearInterval(timerId)
  timerId = null
}

watch(currentIndex, () => {
  enteredAt = Date.now()
  justCorrect.value = false
})

watch(isAnswerReview, (reviewing) => {
  if (reviewing) stopTimer()
  else startTimer()
})

/* ---------- 作答交互 ---------- */
const multipleSelected = computed(() => {
  const a = answerState.value
  if (!a) return new Set<string>()
  return new Set(a.userAnswer ? a.userAnswer.split(',') : [])
})

function chooseSingle(label: string) {
  if (isAnswerReview.value || answerState.value?.submitted) return
  practiceStore.updateDraft(label)
}

function toggleMultiple(label: string) {
  if (isAnswerReview.value || answerState.value?.submitted) return
  const set = new Set(multipleSelected.value)
  if (set.has(label)) set.delete(label)
  else set.add(label)
  practiceStore.updateDraft(Array.from(set).sort().join(','))
}

function chooseJudge(value: 'T' | 'F') {
  if (isAnswerReview.value || answerState.value?.submitted) return
  practiceStore.updateDraft(value)
}

function onEssayInput(event: Event) {
  if (isAnswerReview.value) return
  practiceStore.updateDraft((event.target as HTMLTextAreaElement).value)
}

function optionState(label: string): 'idle' | 'correct' | 'wrong' {
  const a = answerState.value
  if (isAnswerReview.value) {
    return a?.answer?.split(',').map((item) => item.trim()).includes(label) ? 'correct' : 'idle'
  }
  if (!a?.submitted || a.answer === null) return 'idle'
  const correctSet = a.answer.split(',').map((s) => s.trim())
  const chosenSet = a.userAnswer.split(',').map((s) => s.trim())
  if (correctSet.includes(label)) return 'correct'
  if (chosenSet.includes(label)) return 'wrong'
  return 'idle'
}

function isChosen(label: string): boolean {
  const a = answerState.value
  if (!a) return false
  if (question.value?.type === 'MULTIPLE') return multipleSelected.value.has(label)
  return a.userAnswer === label
}

/* ---------- AI 答案解析 ---------- */
/** 展开态（内容与流式状态由 AiExplanationStream 组件自管，后端有 DB 级缓存） */
const explanationShown = ref(new Set<number>())

function isExplanationShown(questionId: number): boolean {
  return explanationShown.value.has(questionId)
}

/** 点击：切换展开/收起（组件挂载即流式拉取，命中缓存秒回） */
function toggleExplanation(questionId: number): void {
  if (explanationShown.value.has(questionId)) {
    explanationShown.value.delete(questionId)
  } else {
    explanationShown.value.add(questionId)
  }
}

/* ---------- 保存 / 导航 ---------- */
/** 保存当前题（即提交判分）；无草稿或已保存则跳过 */
async function saveCurrent(): Promise<void> {
  const a = answerState.value
  if (busy.value || isAnswerReview.value || !a || a.submitted || !a.userAnswer.trim()) return
  operationError.value = ''
  saving.value = true
  try {
    const timeSpent = Math.max(1, Math.round((Date.now() - enteredAt) / 1000))
    const result = await practiceStore.submitAt(currentIndex.value, timeSpent)
    if (result?.correct === true) {
      justCorrect.value = true
      // 偏好开启"答对自动跳题"：给动效留 600ms 后进入下一题
      if (preferenceStore.autoAdvance && !isLast.value) {
        window.setTimeout(() => {
          if (justCorrect.value) go(1)
        }, 600)
      }
    }
  } catch {
    operationError.value = '答案保存失败，作答已保留，请重试。'
  } finally {
    saving.value = false
  }
}

async function gradeSelf(correct: boolean) {
  if (busy.value || isAnswerReview.value) return
  operationError.value = ''
  grading.value = true
  try {
    await practiceStore.gradeCurrent(correct)
  } catch {
    operationError.value = '自评保存失败，请重试。'
  } finally {
    grading.value = false
  }
}

/* ---------- 导航 ---------- */
function go(delta: number) {
  if (busy.value) return
  operationError.value = ''
  practiceStore.setIndex(currentIndex.value + delta)
}

function jumpTo(index: number) {
  if (busy.value) return
  operationError.value = ''
  practiceStore.setIndex(index)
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
})

onBeforeUnmount(() => {
  stopTimer()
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
  <LearningWorkspace v-if="session && question && answerState" flush>
    <div class="practice-page" :class="{ 'is-answer-review': isAnswerReview }" data-testid="practice-page" :data-mode="isAnswerReview ? 'answer-review' : 'practice'" :data-question-id="question.id" :data-state="busy ? 'busy' : operationError ? 'error' : 'ready'">
      <header class="exam-topbar">
        <LearningPageHeader :title="session.title" />
        <div class="paper-overview">
          <div class="paper-progress-summary">
            <div class="overview-row">
              <p class="question-position"><strong>{{ currentIndex + 1 }}</strong><span>/ {{ practiceStore.total }} 题</span></p>
              <span v-if="isAnswerReview" class="review-count">本次已查看 {{ completedCount }} 题</span>
              <div v-else class="elapsed-time"><span>已用时</span><CountdownTimer :seconds="session.elapsedSeconds" /></div>
            </div>
            <div class="paper-progress" role="progressbar" :aria-label="isAnswerReview ? '本次答案浏览进度' : '已保存答题进度'" :aria-valuenow="completedCount" :aria-valuemax="practiceStore.total" aria-valuemin="0"><span :style="{ width: `${progressPercent}%` }" /></div>
          </div>
          <div class="topbar-right">
            <template v-if="isAnswerReview">
              <button type="button" class="exit-practice-btn" :disabled="busy" @click="requestExit()">退出查看</button>
              <AppButton v-if="session.source?.setId" :loading="startingSet" size="sm" @click="startSetPracticeFromReview">开始本套练习</AppButton>
            </template>
            <template v-else-if="!isAnswerReview">
              <button type="button" class="exit-practice-btn" :disabled="busy" @click="requestExit()">退出练习</button>
              <AppButton variant="gold" size="sm" :disabled="busy" data-testid="finish-practice" @click="requestFinish"><Send :size="15" aria-hidden="true" />交卷</AppButton>
            </template>
          </div>
        </div>
      </header>
      <p v-if="operationError" class="operation-error" role="alert">{{ operationError }}</p>

    <!-- ============ 主体 ============ -->
    <div class="exam-body">
      <section class="question-area" aria-label="题目与答案">
        <article class="question-card">

          <div class="question-head">
            <div class="question-head-left">
              <QuestionTypeBadge :type="question.type" />
              <span class="question-no">{{ questionLabel }}</span>
            </div>
            <button
              v-if="!isAnswerReview"
              type="button"
              class="mark-btn"
              :class="{ 'is-marked': answerState.marked }"
              :disabled="busy"
              :aria-pressed="answerState.marked"
              aria-label="标记复查"
              @click="practiceStore.toggleMark()"
            >
              <Flag :size="16" :stroke-width="1.75" aria-hidden="true" />
              {{ answerState.marked ? '已标记' : '标记复查' }}
            </button>
          </div>

          <h2 class="question-content font-display" data-testid="question-content" tabindex="-1">{{ question.content }}</h2>
          <p v-if="question.categoryName" class="question-meta">{{ question.categoryName }}</p>

          <!-- ===== 单选 / 多选 ===== -->
          <div
            v-if="question.type === 'SINGLE' || question.type === 'MULTIPLE'"
            class="options-list"
            role="group"
            :aria-label="question.type === 'SINGLE' ? '单选选项' : '多选选项'"
          >
            <OptionItem
              v-for="opt in question.options"
              :key="opt.label"
              :label="opt.label"
              :content="opt.content"
              :multiple="question.type === 'MULTIPLE'"
              :selected="isChosen(opt.label)"
              :disabled="answerState.submitted || isAnswerReview || busy"
              :state="optionState(opt.label)"
              :review="isAnswerReview"
              :pop="justCorrect && optionState(opt.label) === 'correct'"
              @toggle="question.type === 'MULTIPLE' ? toggleMultiple(opt.label) : chooseSingle(opt.label)"
            />
          </div>

          <!-- ===== 判断 ===== -->
          <div v-else-if="question.type === 'JUDGE'" class="judge-row" role="group" aria-label="判断选项">
            <button
              v-for="judge in ([
                { value: 'T', label: '正确' },
                { value: 'F', label: '错误' },
              ] as const)"
              :key="judge.value"
              type="button"
              class="judge-btn"
              :class="[
                { 'is-selected': isChosen(judge.value) },
                (answerState.submitted || isAnswerReview) && optionState(judge.value) !== 'idle' ? `is-${optionState(judge.value)}` : '',
                { 'pop-correct': justCorrect && optionState(judge.value) === 'correct' },
              ]"
              :disabled="answerState.submitted || isAnswerReview || busy"
              :aria-pressed="isChosen(judge.value)"
              @click="chooseJudge(judge.value)"
            >
              <Check v-if="judge.value === 'T'" :size="20" :stroke-width="2" aria-hidden="true" />
              <X v-else :size="20" :stroke-width="2" aria-hidden="true" />
              {{ judge.label }}
            </button>
          </div>

          <!-- ===== 大题 ===== -->
          <div v-else-if="isAnswerReview" class="answer-review-reference">
            <h3 class="reference-title"><BookOpen :size="18" aria-hidden="true" />参考答案</h3>
            <p class="reference-text">{{ answerState.referenceAnswer || question.referenceAnswer || '暂无参考答案' }}</p>
          </div>

          <div v-else class="essay-area">
            <label class="visually-hidden" for="essay-input">作答区</label>
            <textarea
              id="essay-input"
              class="essay-input font-body"
              :value="answerState.userAnswer"
              :disabled="answerState.submitted || busy"
              rows="8"
              placeholder="输入解题过程与答案…"
              @input="onEssayInput"
            />
          </div>

          <!-- ===== 作答反馈（保存后展示判定与解析） ===== -->
          <Transition name="reveal">
            <section v-if="answerState.submitted || isAnswerReview" class="feedback" aria-live="polite">
              <div v-if="isAnswerReview && question.type !== 'ESSAY'" class="review-answer-summary">
                <Check :size="20" aria-hidden="true" /><h3>正确答案</h3>
                <strong>{{ answerState.answer === 'T' ? '正确' : answerState.answer === 'F' ? '错误' : answerState.answer || '暂无答案' }}</strong>
              </div>
              <!-- 客观题判定 -->
              <p
                v-if="!isAnswerReview && answerState.correct !== null"
                class="verdict"
                :class="answerState.correct ? 'is-correct' : 'is-wrong'"
              >
                <Check v-if="answerState.correct" :size="18" :stroke-width="2.5" aria-hidden="true" />
                <X v-else :size="18" :stroke-width="2.5" aria-hidden="true" />
                {{ answerState.correct ? '回答正确' : '回答错误' }}
                <span v-if="answerState.answer" class="verdict-answer">
                  正确答案：<strong class="font-mono">{{ answerState.answer === 'T' ? '正确' : answerState.answer === 'F' ? '错误' : answerState.answer }}</strong>
                </span>
              </p>

              <!-- 大题参考答案 + 自评 -->
              <div v-if="question.type === 'ESSAY' && !isAnswerReview" class="reference-card">
                <h3>参考答案</h3>
                <p class="reference-text">{{ answerState.referenceAnswer || '暂无参考答案' }}</p>
                <div v-if="!answerState.selfGraded && answerState.correct === null" class="self-grade">
                  <p class="self-grade-label">请对照参考答案完成自评：</p>
                  <div class="self-grade-actions">
                    <button type="button" class="grade-btn is-right" :disabled="grading" @click="gradeSelf(true)">
                      <Check :size="16" :stroke-width="2.5" aria-hidden="true" /> 我答对了
                    </button>
                    <button type="button" class="grade-btn is-wrong" :disabled="grading" @click="gradeSelf(false)">
                      <X :size="16" :stroke-width="2.5" aria-hidden="true" /> 我答错了
                    </button>
                  </div>
                </div>
                <p v-else-if="answerState.selfGraded" class="self-graded-tip">
                  已记录自评结果：{{ answerState.correct ? '答对' : '答错（已加入错题本）' }}
                </p>
              </div>

              <p v-if="isAnswerReview && !answerState.analysis" class="analysis-empty">暂无题目解析</p>
              <!-- 解析 -->
              <div v-if="answerState.analysis" class="analysis-card">
                <h3 class="reference-title"><BookOpen :size="18" aria-hidden="true" />题目解析</h3>
                <p>{{ answerState.analysis }}</p>
              </div>
            </section>
          </Transition>
        </article>

        <!-- 底部操作行：上一题 / 保存答案 / 下一题（保存与翻页解耦） -->
        <div class="nav-row">
          <AppButton variant="secondary" :disabled="currentIndex === 0 || busy" @click="go(-1)">
            <ChevronLeft :size="16" :stroke-width="2" aria-hidden="true" /> 上一题
          </AppButton>
          <AppButton
            v-if="!isAnswerReview"
            variant="gold"
            :loading="saving"
            :disabled="busy || answerState.submitted || !answerState.userAnswer.trim()"
            @click="saveCurrent"
          >
            <Check :size="16" :stroke-width="2" aria-hidden="true" />
            {{ answerState.submitted ? '已保存' : '保存答案' }}
          </AppButton>
          <AppButton variant="secondary" :disabled="isLast || busy" @click="go(1)">
            下一题 <ChevronRight :size="16" :stroke-width="2" aria-hidden="true" />
          </AppButton>
        </div>
      </section>

      <!-- 右侧题目导航 + AI解析 -->
      <div class="palette-col">
        <div class="palette-sticky">
          <QuestionPalette
            :total="practiceStore.total"
            :current-index="currentIndex"
            :answered="session.answers.map((a) => a.submitted)"
            :drafted="draftedFlags"
            :marked="session.answers.map((a) => a.marked)"
            :answer-review="isAnswerReview"
            :viewed="reviewFlags"
            :disabled="busy"
            @jump="jumpTo"
          />

          <!-- AI 解析与题目导航共用右栏，窄桌面随导航移至题目下方。 -->
          <section v-if="!isAnswerReview" class="ai-side" aria-label="AI 答案解析">
            <AppButton
              variant="secondary"
              size="sm"
              block
              :aria-expanded="isExplanationShown(question.id)"
              aria-controls="practice-ai-analysis"
              @click="toggleExplanation(question.id)"
            >
              <Sparkles :size="16" :stroke-width="1.75" aria-hidden="true" />
              {{ isExplanationShown(question.id) ? '收起 AI 解析' : 'AI 答案解析' }}
            </AppButton>
          </section>
    <!-- AI 解析在右栏内展开。 -->
    <Transition name="ai-drawer">
      <aside
        v-if="!isAnswerReview && isExplanationShown(question.id)"
        id="practice-ai-analysis"
        class="ai-drawer"
        role="complementary"
        aria-label="AI 答案解析"
      >
        <header class="ai-drawer-head">
          <span class="ai-drawer-title">
            <Sparkles :size="18" :stroke-width="1.75" aria-hidden="true" />
            AI 答案解析
          </span>
          <button
            type="button"
            class="ai-drawer-close"
            aria-label="收起 AI 解析"
            @click="toggleExplanation(question.id)"
          >
            <X :size="18" :stroke-width="2" aria-hidden="true" />
          </button>
        </header>
        <div class="ai-drawer-body">
          <AiExplanationStream
            :key="question.id"
            :question-id="question.id"
            :user-answer="answerState.userAnswer.trim() || '未作答'"
          />
        </div>
      </aside>
    </Transition>

        </div>
      </div>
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

    <!-- 退出确认：与交卷不同，退出后不进入成绩单；仅选择保留时提交已填写草稿。 -->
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
.practice-page { --practice-danger: #ac3931; --practice-gold: #7a5516; width: 100%; max-width: 1580px; margin-inline: auto; color: var(--text-700); }
html.dark .practice-page { --practice-danger: var(--danger-600); --practice-gold: var(--accent-700); }
.exam-topbar { padding: 24px 36px; border-bottom: 1px solid var(--border-200); background: var(--bg-page); }
.paper-overview { display: flex; align-items: center; flex-wrap: wrap; gap: 20px 32px; min-width: 0; }
.paper-progress-summary { flex: 1; min-width: min(100%, 240px); max-width: 360px; }
.overview-row { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 12px; }
.question-position { display: flex; align-items: baseline; gap: 8px; color: var(--text-500); font-size: 13px; font-variant-numeric: tabular-nums; }
.question-position strong { color: var(--text-900); font: 700 24px/1.3 var(--font-display); }
.elapsed-time { display: flex; align-items: center; gap: 8px; font-size: 12px; color: var(--text-500); }
.elapsed-time :deep(.timer-text) { font-size: 15px; letter-spacing: 0; }
.elapsed-time :deep(svg) { width: 16px; height: 16px; }
.review-count { font-size: 12px; color: var(--text-500); }
.paper-progress { height: 5px; margin-top: 12px; background: var(--primary-100); border-radius: 4px; overflow: hidden; }
.paper-progress > span { display: block; height: 100%; background: var(--primary-600); border-radius: inherit; }
.topbar-right { display: flex; align-items: center; justify-content: flex-end; flex-wrap: wrap; gap: 18px; margin-left: auto; }
.exit-practice-btn { min-height: 36px; color: var(--text-500); font-size: 13px; text-decoration: underline; text-underline-offset: 5px; }
.exit-practice-btn:hover { color: var(--practice-danger); }
.practice-page :deep(.app-btn) { border-radius: 7px; font-size: 13px; }
.practice-page :deep(.app-btn:hover) { transform: none; box-shadow: none; }
.operation-error { margin: 20px 36px 0; padding: 12px 16px; color: var(--practice-danger); background: var(--danger-50); border-radius: 7px; font-size: 13px; }
.exam-body { display: grid; grid-template-columns: minmax(0, 1fr) 284px; align-items: start; }
.question-area { min-width: 0; padding: 32px 36px 36px; }
.question-card { min-width: 0; }
.question-head { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 12px; margin-bottom: 24px; }
.question-head-left { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; }
.question-no { color: var(--text-500); font-size: 13px; font-variant-numeric: tabular-nums; }
.question-head :deep(.type-badge) { border-radius: 4px; height: 26px; padding: 0 10px; }
.mark-btn { display: inline-flex; align-items: center; gap: 7px; padding: 7px 0 7px 10px; color: var(--text-500); font-size: 12px; }
.mark-btn:hover, .mark-btn.is-marked { color: var(--danger-600); }
.mark-btn.is-marked svg { fill: var(--danger-50); }
.question-content { color: var(--text-900); font-size: 24px; line-height: 1.75; font-weight: 700; letter-spacing: -.02em; white-space: pre-wrap; overflow-wrap: anywhere; }
.question-meta { margin-top: 10px; color: var(--text-500); font-size: 12px; }
.options-list { display: flex; flex-direction: column; gap: 12px; margin-top: 28px; }
.options-list :deep(.option-item) { align-items: center; gap: 12px; padding: 16px; min-height: 60px; border: 1px solid var(--border-200); border-radius: 7px; background: var(--bg-surface); font-size: 15px; line-height: 1.8; overflow-wrap: anywhere; }
.options-list :deep(.option-content) { min-width: 0; }
.options-list :deep(.option-item:hover:not(.is-disabled)) { background: var(--primary-50); border-color: var(--primary-500); }
.options-list :deep(.option-item.is-selected) { background: var(--primary-50); border-color: var(--primary-600); }
.options-list :deep(.option-item.is-correct) { background: var(--success-50); border-color: var(--success-600); }
.options-list :deep(.option-item.is-review-answer) { background: var(--primary-50); border-color: var(--primary-600); }
.options-list :deep(.option-item.is-wrong) { background: var(--danger-50); border-color: var(--practice-danger); }
.options-list :deep(.option-state-text) { white-space: nowrap; }
.options-list :deep(.is-wrong .option-state-text) { color: var(--practice-danger); }
.judge-row { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; margin-top: 28px; }
.judge-btn { display: flex; align-items: center; justify-content: center; gap: 10px; min-height: 64px; padding: 14px; border: 1px solid var(--border-200); border-radius: 7px; color: var(--text-700); font-size: 16px; }
.judge-btn:hover:not(:disabled), .judge-btn.is-selected { border-color: var(--primary-600); background: var(--primary-50); color: var(--primary-700); }
.judge-btn.is-correct { border-color: var(--success-600); background: var(--success-50); color: var(--success-600); }
.is-answer-review .judge-btn.is-correct { border-color: var(--primary-600); background: var(--primary-50); color: var(--primary-700); }
.judge-btn.is-wrong { border-color: var(--practice-danger); background: var(--danger-50); color: var(--practice-danger); }
.essay-area { margin-top: 28px; }
.essay-input { width: 100%; min-height: 220px; padding: 18px; border: 1px solid var(--border-200); border-radius: 7px; background: var(--bg-surface); color: var(--text-900); font-size: 15px; line-height: 1.9; resize: vertical; caret-color: var(--primary-600); }
.essay-input::placeholder { color: var(--text-500); opacity: 1; }
.essay-input:focus-visible { outline: 2px solid var(--primary-600); outline-offset: 3px; }
.essay-input:disabled { background: var(--bg-page); }
.feedback { margin-top: 28px; border-top: 1px solid var(--border-200); padding-top: 24px; }
.verdict { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 12px; padding: 14px 16px; border-radius: 7px; font-size: 15px; font-weight: 600; }
.verdict.is-correct { background: var(--success-50); color: var(--success-600); }
.verdict.is-wrong { background: var(--danger-50); color: var(--practice-danger); }
.verdict-answer { margin-left: auto; color: var(--text-700); font-size: 13px; font-weight: 400; }
.review-answer-summary { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; padding: 18px; background: var(--primary-50); border-radius: 7px; color: var(--primary-700); }
.review-answer-summary h3 { color: inherit; font-size: 15px; }
.review-answer-summary strong { padding: 3px 10px; background: var(--primary-100); border-radius: 4px; font-size: 18px; overflow-wrap: anywhere; }
.reference-card, .analysis-card, .answer-review-reference { margin-top: 24px; }
.reference-card h3, .analysis-card h3, .reference-title { margin-bottom: 12px; color: var(--text-900); font-size: 15px; font-weight: 700; }
.reference-title { display: flex; align-items: center; gap: 8px; }
.reference-title svg { color: var(--primary-600); }
.reference-text, .analysis-card p { font-size: 15px; line-height: 1.95; white-space: pre-wrap; overflow-wrap: anywhere; }
.answer-review-reference { padding: 20px; border-radius: 7px; background: var(--primary-50); }
.analysis-empty { color: var(--text-500); font-size: 13px; margin-top: 20px; }
.self-grade { margin-top: 20px; padding-top: 20px; border-top: 1px solid var(--border-200); }
.self-grade-label { font-size: 13px; margin-bottom: 12px; }
.self-grade-actions { display: flex; flex-wrap: wrap; gap: 12px; }
.grade-btn { display: flex; align-items: center; gap: 7px; min-height: 40px; padding: 8px 16px; border: 1px solid var(--border-200); border-radius: 7px; font-size: 13px; }
.grade-btn.is-right { color: var(--success-600); }
.grade-btn.is-right:hover { background: var(--success-50); }
.grade-btn.is-wrong { color: var(--practice-danger); }
.grade-btn.is-wrong:hover { background: var(--danger-50); }
.grade-btn:disabled { opacity: .6; cursor: wait; }
.self-graded-tip { font-size: 13px; margin-top: 14px; }
.nav-row { position: static; display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 10px; margin-top: 32px; padding-block: 18px; background: var(--bg-surface); border-top: 1px solid var(--border-200); z-index: 2; }
.nav-row :deep(.app-btn) { padding-inline: 16px; }
.palette-col { min-width: 0; align-self: stretch; padding: 32px 24px; border-left: 1px solid var(--border-200); background: var(--bg-page); }
.palette-sticky { position: sticky; top: 101px; }
.ai-side { margin-top: 20px; }
.ai-drawer { margin-top: 20px; border-top: 1px solid var(--border-200); }
.ai-drawer-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding-block: 18px; }
.ai-drawer-title { display: flex; align-items: center; gap: 8px; font-size: 14px; font-weight: 600; color: var(--text-900); }
.ai-drawer-title svg { color: var(--primary-600); }
.ai-drawer-close { display: grid; place-items: center; width: 32px; height: 32px; border-radius: 4px; color: var(--text-500); }
.ai-drawer-close:hover { background: var(--primary-100); }
.ai-drawer-body :deep(.ai-explanation-stream) { padding: 0; border: 0; border-radius: 0; background: transparent; }
.ai-drawer-body { font-size: 14px; overflow-wrap: anywhere; }
.unanswered-count { color: var(--danger-600); font-variant-numeric: tabular-nums; }
.pending-tip { color: var(--text-900); font-size: 15px; line-height: 1.8; }
.pending-hint { margin-top: 12px; color: var(--text-700); font-size: 13px; line-height: 1.8; }
.finish-error { margin-bottom: 16px; color: var(--danger-600); font-size: 13px; }
.exit-choice { min-height: 40px; padding: 8px 14px; border-radius: 7px; font-size: 13px; }
.exit-choice.is-keep { background: var(--primary-600); color: #fff; }
.exit-choice.is-direct { color: var(--danger-600); }
.exit-choice.is-cancel { border: 1px solid var(--border-200); }
.exit-choice:disabled { opacity: .6; cursor: wait; }
html.dark .practice-page :deep(.app-btn.is-primary), html.dark .options-list :deep(.is-selected .option-marker), html.dark .options-list :deep(.is-correct .option-marker) { color: var(--ink-900); }
@media (min-width: 1680px) { .exam-topbar { padding: 28px 48px; } .question-area { padding: 40px 48px; } .exam-body { grid-template-columns: minmax(0, 1fr) 320px; } .palette-col { padding: 40px 28px; } }
@media (max-width: 1180px) { .exam-topbar { padding: 24px; } .exam-body { grid-template-columns: minmax(0, 1fr) 244px; } .question-area { padding: 28px 24px; } .palette-col { padding: 28px 18px; } .question-content { font-size: 22px; } .options-list :deep(.option-item) { flex-wrap: wrap; padding: 14px; } .options-list :deep(.option-state-text) { margin-left: 38px; } }
@media (max-width: 950px) { .exam-body { grid-template-columns: minmax(0, 1fr); } .palette-col { border-left: 0; border-top: 1px solid var(--border-200); padding: 24px; } .palette-sticky { position: static; } .question-area { padding-bottom: 0; } .nav-row { position: static; } .question-content { font-size: 21px; } }
@media (max-height: 700px) { .palette-sticky { position: static; } }
.reveal-enter-active, .reveal-leave-active, .ai-drawer-enter-active, .ai-drawer-leave-active { transition: opacity 180ms ease, transform 180ms ease; }
.reveal-enter-from, .reveal-leave-to, .ai-drawer-enter-from, .ai-drawer-leave-to { opacity: 0; transform: translateY(6px); }
@media (prefers-reduced-motion: reduce) { .practice-page *, .practice-page :deep(*) { animation: none !important; transition: none !important; scroll-behavior: auto !important; } }
</style>
