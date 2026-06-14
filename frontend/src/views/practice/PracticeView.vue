<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  Bold,
  Check,
  ChevronLeft,
  ChevronRight,
  Flag,
  GraduationCap,
  Italic,
  List,
  Sparkles,
  Underline,
  X,
} from 'lucide-vue-next'
import AppButton from '@/components/AppButton.vue'
import ConfirmModal from '@/components/ConfirmModal.vue'
import CountdownTimer from '@/components/CountdownTimer.vue'
import OptionItem from '@/components/OptionItem.vue'
import QuestionPalette from '@/components/QuestionPalette.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import { usePracticeStore } from '@/stores/practice'
import { getAiExplanation } from '@/api/question'
import { cnIndex, questionTypeLabel } from '@/utils/format'
import type { AiExplanationVO, QuestionType } from '@/types/api'

const router = useRouter()
const practiceStore = usePracticeStore()

const session = computed(() => practiceStore.session)
const question = computed(() => practiceStore.currentQuestion)
const answerState = computed(() => practiceStore.currentAnswer)
const currentIndex = computed(() => session.value?.currentIndex ?? 0)

const saving = ref(false)
const grading = ref(false)
const showSubmitConfirm = ref(false)
const finishing = ref(false)
/** 刚答对时触发选项轻弹 */
const justCorrect = ref(false)

const isLast = computed(() => currentIndex.value >= practiceStore.total - 1)
/** 每题是否"已作答未保存"（有草稿、未提交），供调色板高亮 */
const draftedFlags = computed(
  () => session.value?.answers.map((a) => !a.submitted && a.userAnswer.trim() !== '') ?? [],
)
const hasPending = computed(
  () => practiceStore.blankCount > 0 || practiceStore.unsavedCount > 0,
)

/* ---------- 计时 ---------- */
let timerId: ReturnType<typeof setInterval> | null = null
let enteredAt = Date.now()

watch(currentIndex, () => {
  enteredAt = Date.now()
  justCorrect.value = false
})

/* ---------- 题型分组标题 ---------- */
const TYPE_ORDER: QuestionType[] = ['SINGLE', 'MULTIPLE', 'JUDGE', 'ESSAY']

const groupHeading = computed(() => {
  const q = question.value
  const s = session.value
  if (!q || !s) return ''
  const presentTypes = TYPE_ORDER.filter((t) => s.questions.some((item) => item.type === t))
  const idx = presentTypes.indexOf(q.type) + 1
  const count = s.questions.filter((item) => item.type === q.type).length
  return `${cnIndex(idx)}、${questionTypeLabel(q.type)}（本卷共 ${count} 题）`
})

/* ---------- 作答交互 ---------- */
const multipleSelected = computed(() => {
  const a = answerState.value
  if (!a) return new Set<string>()
  return new Set(a.userAnswer ? a.userAnswer.split(',') : [])
})

function chooseSingle(label: string) {
  if (answerState.value?.submitted) return
  practiceStore.updateDraft(label)
}

function toggleMultiple(label: string) {
  if (answerState.value?.submitted) return
  const set = new Set(multipleSelected.value)
  if (set.has(label)) set.delete(label)
  else set.add(label)
  practiceStore.updateDraft(Array.from(set).sort().join(','))
}

function chooseJudge(value: 'T' | 'F') {
  if (answerState.value?.submitted) return
  practiceStore.updateDraft(value)
}

function onEssayInput(event: Event) {
  practiceStore.updateDraft((event.target as HTMLTextAreaElement).value)
}

function optionState(label: string): 'idle' | 'correct' | 'wrong' {
  const a = answerState.value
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
/** 按题缓存解析结果、加载态与展开态（Map/Set 经 ref 包裹后具备响应式） */
const explanations = ref(new Map<number, AiExplanationVO>())
const explanationLoading = ref(new Set<number>())
const explanationShown = ref(new Set<number>())

function isExplanationLoading(questionId: number): boolean {
  return explanationLoading.value.has(questionId)
}

function isExplanationShown(questionId: number): boolean {
  return explanationShown.value.has(questionId)
}

/** 点击：已展开则收起；已缓存则直接展开；否则拉取后展开 */
async function fetchExplanation(questionId: number, userAnswer: string): Promise<void> {
  if (explanationShown.value.has(questionId)) {
    explanationShown.value.delete(questionId)
    return
  }
  if (explanations.value.has(questionId)) {
    explanationShown.value.add(questionId)
    return
  }
  explanationLoading.value.add(questionId)
  try {
    const result = await getAiExplanation(questionId, {
      userAnswer,
      recordId: answerState.value?.recordId ?? undefined,
    })
    explanations.value.set(questionId, result)
    explanationShown.value.add(questionId)
  } catch {
    // 请求拦截器已 Toast
  } finally {
    explanationLoading.value.delete(questionId)
  }
}

/* ---------- 保存 / 导航 ---------- */
/** 保存当前题（即提交判分）；无草稿或已保存则跳过 */
async function saveCurrent(): Promise<void> {
  const a = answerState.value
  if (!a || a.submitted || !a.userAnswer.trim()) return
  saving.value = true
  try {
    const timeSpent = Math.max(1, Math.round((Date.now() - enteredAt) / 1000))
    const result = await practiceStore.submitAt(currentIndex.value, timeSpent)
    if (result?.correct === true) justCorrect.value = true
  } catch {
    // 拦截器已 Toast
  } finally {
    saving.value = false
  }
}

/** 下一题：先保存当前草稿，再前进 */
async function saveAndNext() {
  await saveCurrent()
  go(1)
}

async function gradeSelf(correct: boolean) {
  grading.value = true
  try {
    await practiceStore.gradeCurrent(correct)
  } catch {
    // 拦截器已 Toast
  } finally {
    grading.value = false
  }
}

/* ---------- 导航 ---------- */
function go(delta: number) {
  practiceStore.setIndex(currentIndex.value + delta)
}

function jumpTo(index: number) {
  practiceStore.setIndex(index)
}

/* ---------- 交卷 ---------- */
function requestFinish() {
  showSubmitConfirm.value = true
}

async function confirmFinish() {
  finishing.value = true
  try {
    // 未保存的草稿在交卷时统一保存并计分；完全未作答的题保持未提交（按 0 分）
    await practiceStore.submitAllDrafts()
  } catch {
    // 单题失败不阻塞交卷
  } finally {
    practiceStore.finish()
    showSubmitConfirm.value = false
    finishing.value = false
    router.replace('/practice/result')
  }
}

/* ---------- 生命周期 ---------- */
onMounted(() => {
  if (!session.value) {
    router.replace('/bank')
    return
  }
  if (session.value.finished) {
    router.replace('/practice/result')
    return
  }
  enteredAt = Date.now()
  timerId = setInterval(() => practiceStore.tick(), 1000)
})

onBeforeUnmount(() => {
  if (timerId) clearInterval(timerId)
  practiceStore.persist()
})
</script>

<template>
  <div v-if="session && question && answerState" class="practice-page">
    <!-- ============ 顶栏 ============ -->
    <header class="exam-topbar">
      <div class="topbar-left">
        <RouterLink to="/" class="brand" aria-label="精英学院 首页">
          <span class="brand-mark" aria-hidden="true"><GraduationCap :size="18" :stroke-width="1.75" /></span>
          <strong class="font-display">EliteAcademy</strong>
        </RouterLink>
        <span class="paper-name">{{ session.title }}</span>
      </div>
      <div class="topbar-right">
        <CountdownTimer :seconds="session.elapsedSeconds" />
        <AppButton variant="gold" @click="requestFinish">交 卷</AppButton>
      </div>
    </header>

    <!-- ============ 主体 ============ -->
    <div class="exam-body">
      <main class="question-area">
        <article class="question-card">
          <p class="group-heading">{{ groupHeading }}</p>

          <div class="question-head">
            <div class="question-head-left">
              <QuestionTypeBadge :type="question.type" />
              <h1 class="question-no font-display">第 {{ currentIndex + 1 }} 题</h1>
            </div>
            <button
              type="button"
              class="mark-btn"
              :class="{ 'is-marked': answerState.marked }"
              :aria-pressed="answerState.marked"
              aria-label="标记复查"
              @click="practiceStore.toggleMark()"
            >
              <Flag :size="16" :stroke-width="1.75" aria-hidden="true" />
              {{ answerState.marked ? '已标记' : '标记复查' }}
            </button>
          </div>

          <p class="question-content">{{ question.content }}</p>
          <p class="question-meta">{{ question.categoryName }}</p>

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
              :disabled="answerState.submitted"
              :state="optionState(opt.label)"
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
                answerState.submitted && optionState(judge.value) !== 'idle' ? `is-${optionState(judge.value)}` : '',
                { 'pop-correct': justCorrect && optionState(judge.value) === 'correct' },
              ]"
              :disabled="answerState.submitted"
              :aria-pressed="isChosen(judge.value)"
              @click="chooseJudge(judge.value)"
            >
              <Check v-if="judge.value === 'T'" :size="20" :stroke-width="2" aria-hidden="true" />
              <X v-else :size="20" :stroke-width="2" aria-hidden="true" />
              {{ judge.label }}
            </button>
          </div>

          <!-- ===== 大题 ===== -->
          <div v-else class="essay-area">
            <div class="essay-toolbar" aria-hidden="true">
              <span class="tool-btn"><Bold :size="15" :stroke-width="2" /></span>
              <span class="tool-btn"><Italic :size="15" :stroke-width="2" /></span>
              <span class="tool-btn"><Underline :size="15" :stroke-width="2" /></span>
              <span class="tool-divider" />
              <span class="tool-btn"><List :size="15" :stroke-width="2" /></span>
            </div>
            <label class="visually-hidden" for="essay-input">作答区</label>
            <textarea
              id="essay-input"
              class="essay-input font-body"
              :value="answerState.userAnswer"
              :disabled="answerState.submitted"
              rows="8"
              placeholder="在此输入您的计算过程与最终答案（支持输入 LaTeX 公式，例如 $x^2 + y^2 = r^2$）…"
              @input="onEssayInput"
            />
            <p class="essay-hint">草稿自动保存，刷新页面不丢失。</p>
          </div>

          <!-- ===== 作答反馈（保存后展示判定与解析） ===== -->
          <Transition name="reveal">
            <section v-if="answerState.submitted" class="feedback" aria-live="polite">
              <!-- 客观题判定 -->
              <p
                v-if="answerState.correct !== null"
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
              <div v-if="question.type === 'ESSAY'" class="reference-card">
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

              <!-- 解析 -->
              <div v-if="answerState.analysis" class="analysis-card">
                <h3>题目解析</h3>
                <p>{{ answerState.analysis }}</p>
              </div>
            </section>
          </Transition>
        </article>

        <!-- 底部操作行：保留"下一题"（兼具保存）；最后一题为"保存" -->
        <div class="nav-row">
          <AppButton variant="secondary" :disabled="currentIndex === 0" @click="go(-1)">
            <ChevronLeft :size="16" :stroke-width="2" aria-hidden="true" /> 上一题
          </AppButton>
          <AppButton v-if="!isLast" :loading="saving" @click="saveAndNext">
            下一题 <ChevronRight :size="16" :stroke-width="2" aria-hidden="true" />
          </AppButton>
          <AppButton
            v-else
            variant="gold"
            :loading="saving"
            :disabled="answerState.submitted || !answerState.userAnswer.trim()"
            @click="saveCurrent"
          >
            <Check :size="16" :stroke-width="2" aria-hidden="true" />
            {{ answerState.submitted ? '已保存' : '保存' }}
          </AppButton>
        </div>
      </main>

      <!-- 右侧题目导航 + AI解析 -->
      <div class="palette-col">
        <div class="palette-sticky">
          <QuestionPalette
            :total="practiceStore.total"
            :current-index="currentIndex"
            :answered="session.answers.map((a) => a.submitted)"
            :drafted="draftedFlags"
            :marked="session.answers.map((a) => a.marked)"
            @jump="jumpTo"
          />

          <!-- AI解析：移到题目导航下方，仅当前题已保存后可用 -->
          <section v-if="answerState.submitted" class="ai-side" aria-label="AI 答案解析">
            <AppButton
              variant="secondary"
              size="sm"
              block
              :loading="isExplanationLoading(question.id)"
              @click="fetchExplanation(question.id, answerState.userAnswer)"
            >
              <Sparkles :size="16" :stroke-width="1.75" aria-hidden="true" />
              {{ isExplanationShown(question.id) ? '收起 AI 解析' : 'AI 答案解析' }}
            </AppButton>

            <Transition name="reveal">
              <div v-if="isExplanationShown(question.id) && explanations.get(question.id)" class="explanation-panel">
                <div class="explanation-section">
                  <div class="explanation-section-title">
                    <span class="explanation-icon">📚</span>
                    本题考点
                  </div>
                  <div class="explanation-content">
                    <ul class="knowledge-list">
                      <li v-for="(point, idx) in explanations.get(question.id)!.explanation.knowledgePoints" :key="idx">
                        {{ point }}
                      </li>
                    </ul>
                  </div>
                </div>

                <div class="explanation-section">
                  <div class="explanation-section-title">
                    <span class="explanation-icon">📝</span>
                    解题步骤
                  </div>
                  <div class="explanation-content">
                    <ol class="steps-list">
                      <li v-for="(step, idx) in explanations.get(question.id)!.explanation.solutionSteps" :key="idx">
                        {{ step }}
                      </li>
                    </ol>
                  </div>
                </div>

                <div v-if="explanations.get(question.id)!.explanation.whyWrong && !answerState.correct" class="explanation-section">
                  <div class="explanation-section-title">
                    <span class="explanation-icon">❌</span>
                    错因分析
                  </div>
                  <div class="explanation-content explanation-wrong">
                    {{ explanations.get(question.id)!.explanation.whyWrong }}
                  </div>
                </div>

                <div class="explanation-section">
                  <div class="explanation-section-title">
                    <span class="explanation-icon">✅</span>
                    正确答案
                  </div>
                  <div class="explanation-content explanation-answer">
                    <strong>{{ explanations.get(question.id)!.explanation.correctAnswer }}</strong>
                  </div>
                </div>

                <div v-if="explanations.get(question.id)!.explanation.similarTip" class="explanation-section">
                  <div class="explanation-section-title">
                    <span class="explanation-icon">💡</span>
                    类似题提醒
                  </div>
                  <div class="explanation-content explanation-tip">
                    {{ explanations.get(question.id)!.explanation.similarTip }}
                  </div>
                </div>
              </div>
            </Transition>
          </section>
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
  </div>
</template>

<style scoped>
.practice-page {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}

/* ============ 顶栏 ============ */
.exam-topbar {
  position: sticky;
  top: 0;
  z-index: 10;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  height: 64px;
  padding: 0 28px;
  background: var(--bg-surface);
  border-bottom: 1px solid var(--border-200);
}

.topbar-left {
  display: flex;
  align-items: center;
  gap: 16px;
  min-width: 0;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  color: var(--text-900);
  flex-shrink: 0;
}

.brand strong { font-size: 16px; font-weight: 900; }

.brand-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: var(--ink-900);
  color: var(--accent-500);
}

.paper-name {
  font-size: 13px;
  color: var(--text-500);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.topbar-right {
  display: flex;
  align-items: center;
  gap: 20px;
  flex-shrink: 0;
}

/* ============ 主体两栏 ============ */
.exam-body {
  flex: 1;
  display: flex;
  gap: 28px;
  align-items: flex-start;
  width: 100%;
  max-width: 1200px;
  margin: 0 auto;
  padding: 28px 24px 64px;
}

.question-area {
  flex: 1;
  min-width: 0;
  max-width: 760px;
}

.group-heading {
  font-size: 14px;
  color: var(--text-500);
  margin-bottom: 16px;
}

/* ---------- 题卡 ---------- */
.question-card {
  background: transparent;
  border: none;
  border-radius: var(--radius-lg);
  box-shadow: none;
  padding: 28px;
}

.question-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 18px;
}

.question-head-left {
  display: flex;
  align-items: center;
  gap: 14px;
}

.question-no {
  font-size: 26px;
  font-weight: 900;
}

.mark-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 14px;
  border-radius: 999px;
  border: 1px solid var(--border-200);
  font-size: 13px;
  color: var(--text-500);
  transition: all var(--dur-fast) var(--ease-out);
}

.mark-btn:hover {
  border-color: var(--accent-500);
  color: var(--accent-500);
}

.mark-btn.is-marked {
  background: var(--accent-100);
  border-color: var(--accent-500);
  color: #8A6519;
  font-weight: 700;
}

.question-content {
  font-size: 17px;
  line-height: 30px;
  color: var(--text-900);
  white-space: pre-wrap;
}

.question-meta {
  margin-top: 10px;
  margin-bottom: 22px;
  font-size: 13px;
  color: var(--text-500);
}

/* ---------- 选项 ---------- */
.options-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

/* ---------- 判断 ---------- */
.judge-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.judge-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  height: 64px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  font-size: 17px;
  font-weight: 500;
  color: var(--text-700);
  transition: all var(--dur-fast) var(--ease-out);
}

.judge-btn:hover:not(:disabled) {
  background: var(--primary-50);
  border-color: var(--primary-100);
}

.judge-btn.is-selected {
  background: var(--primary-50);
  border-color: var(--primary-600);
  color: var(--primary-700);
  font-weight: 700;
}

.judge-btn.is-correct {
  background: #EDF6F1;
  border-color: var(--success-600);
  color: var(--success-600);
  font-weight: 700;
}

.judge-btn.is-wrong {
  background: #FBF0EF;
  border-color: var(--danger-600);
  color: var(--danger-600);
  font-weight: 700;
}

.judge-btn:disabled { cursor: default; }

/* ---------- 大题 ---------- */
.essay-toolbar {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 8px 10px;
  background: var(--bg-page);
  border: 1px solid var(--border-200);
  border-bottom: none;
  border-radius: var(--radius-sm) var(--radius-sm) 0 0;
}

.tool-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 6px;
  color: var(--text-500);
}

.tool-divider {
  width: 1px;
  height: 18px;
  margin: 0 4px;
  background: var(--border-200);
}

.essay-input {
  width: 100%;
  min-height: 200px;
  padding: 14px 16px;
  border: 1px solid var(--border-200);
  border-radius: 0 0 var(--radius-sm) var(--radius-sm);
  background: var(--bg-surface);
  font-size: 15px;
  line-height: 26px;
  color: var(--text-900);
  resize: vertical;
}

.essay-input:focus {
  outline: none;
  border-color: var(--primary-600);
  box-shadow: 0 0 0 3px var(--primary-100);
}

.essay-input:disabled {
  background: var(--bg-page);
  color: var(--text-700);
}

.essay-hint {
  margin-top: 8px;
  font-size: 12px;
  color: var(--text-500);
}

/* ---------- 反馈 ---------- */
.feedback { margin-top: 24px; }

.verdict {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  font-weight: 700;
  padding: 14px 16px;
  border-radius: var(--radius-md);
}

.verdict.is-correct {
  background: #EDF6F1;
  color: var(--success-600);
}

.verdict.is-wrong {
  background: #FBF0EF;
  color: var(--danger-600);
}

.verdict-answer {
  margin-left: auto;
  font-size: 14px;
  font-weight: 400;
  color: var(--text-700);
}

.reference-card,
.analysis-card {
  margin-top: 16px;
  padding: 18px 20px;
  border-radius: var(--radius-md);
  background: transparent;
  border: none;
}

.reference-card h3,
.analysis-card h3 {
  font-size: 14px;
  color: var(--primary-600);
  margin-bottom: 10px;
}

.reference-text,
.analysis-card p {
  font-size: 15px;
  line-height: 26px;
  color: var(--text-700);
  white-space: pre-wrap;
}

.self-grade {
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px dashed var(--border-200);
}

.self-grade-label {
  font-size: 14px;
  color: var(--text-700);
  margin-bottom: 12px;
}

.self-grade-actions {
  display: flex;
  gap: 12px;
}

.grade-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 40px;
  padding: 0 18px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  font-weight: 500;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  transition: all var(--dur-fast) var(--ease-out);
}

.grade-btn.is-right { color: var(--success-600); }
.grade-btn.is-right:hover:not(:disabled) { background: #EDF6F1; border-color: var(--success-600); }

.grade-btn.is-wrong { color: var(--danger-600); }
.grade-btn.is-wrong:hover:not(:disabled) { background: #FBF0EF; border-color: var(--danger-600); }

.grade-btn:disabled { opacity: 0.6; cursor: wait; }

.self-graded-tip {
  margin-top: 12px;
  font-size: 14px;
  color: var(--text-500);
}

/* ---------- AI解析（右栏，置于题目导航下方） ---------- */
.ai-side {
  margin-top: 16px;
}

.explanation-panel {
  margin-top: 12px;
  padding: 16px;
  background: transparent;
  border: none;
  border-left: 3px solid var(--primary-600);
  border-radius: 0;
  box-shadow: none;
  animation: slideIn 0.3s ease-out;
}

@keyframes slideIn {
  from {
    opacity: 0;
    transform: translateY(-10px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

.explanation-section {
  margin-bottom: 20px;
}

.explanation-section:last-child {
  margin-bottom: 0;
}

.explanation-section-title {
  font-size: 16px;
  font-weight: 600;
  color: #1F2937;
  margin-bottom: 12px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.explanation-icon {
  font-size: 18px;
  line-height: 1;
}

.explanation-content {
  color: #4B5563;
  line-height: 1.8;
  font-size: 14px;
}

.knowledge-list,
.steps-list {
  margin: 0;
  padding-left: 24px;
}

.knowledge-list li,
.steps-list li {
  margin-bottom: 8px;
}

.knowledge-list li:last-child,
.steps-list li:last-child {
  margin-bottom: 0;
}

.explanation-wrong {
  padding: 12px 16px;
  background: #FEF2F2;
  border-radius: 6px;
  color: #991B1B;
  border-left: 3px solid #EF4444;
}

.explanation-answer {
  padding: 12px 16px;
  background: #F0FDF4;
  border-radius: 6px;
  color: #15803D;
  border-left: 3px solid #22C55E;
  font-size: 15px;
}

.explanation-answer strong {
  font-size: 16px;
  font-family: var(--font-mono);
}

.explanation-tip {
  padding: 12px 16px;
  background: #FEF3C7;
  border-radius: 6px;
  color: #92400E;
  border-left: 3px solid #F59E0B;
}

/* ---------- 底部导航 ---------- */
.nav-row {
  display: flex;
  justify-content: space-between;
  margin-top: 24px;
}

/* ---------- 右栏 ---------- */
.palette-col {
  width: 300px;
  flex-shrink: 0;
}

.palette-sticky {
  position: sticky;
  top: 92px;
}

.unanswered-count {
  color: var(--danger-600);
  font-size: 18px;
  font-family: var(--font-mono);
}

.pending-tip {
  font-size: 15px;
  color: var(--text-900);
  line-height: 26px;
}

.pending-hint {
  margin-top: 8px;
  font-size: 13px;
  color: var(--text-500);
  line-height: 22px;
}

/* ============ 响应式 ============ */
@media (max-width: 1024px) {
  .exam-body { flex-direction: column-reverse; }
  .palette-col { width: 100%; }
  .palette-sticky { position: static; }
  .question-area { max-width: none; width: 100%; }
}

@media (max-width: 768px) {
  .exam-topbar { padding: 0 16px; }
  .paper-name { display: none; }
  .question-card { padding: 20px; }
  .judge-row { grid-template-columns: 1fr; }

  .explanation-panel {
    padding: 16px;
  }

  .explanation-section-title {
    font-size: 15px;
  }

  .explanation-content {
    font-size: 13px;
  }
}

/* ============ 动画 ============ */
.reveal-enter-active,
.reveal-leave-active {
  transition: all 0.3s ease;
}

.reveal-enter-from {
  opacity: 0;
  transform: translateY(-10px);
}

.reveal-leave-to {
  opacity: 0;
  transform: translateY(10px);
}
</style>
