<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { CalendarCheck, Check, ChevronRight, Eye, PartyPopper, X, Zap } from 'lucide-vue-next'
import AppButton from '@/components/AppButton.vue'
import OptionItem from '@/components/OptionItem.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import { getTodayReview, gradeReview, type ReviewCardVO } from '@/api/review'
import { getQuestionDetail, submitAnswer } from '@/api/question'
import type { SubmitResultVO } from '@/types/api'

const router = useRouter()

const cards = ref<ReviewCardVO[]>([])
const index = ref(0)
const loading = ref(true)
const doneCount = ref(0)

/* ---------- 当前题作答状态（推进时重置） ---------- */
const draft = ref('')
const multipleSet = ref(new Set<string>())
const submitting = ref(false)
const grading = ref(false)
const submitResult = ref<SubmitResultVO | null>(null)
/** ESSAY：查看参考答案后填充 */
const referenceAnswer = ref<string | null>(null)
const revealing = ref(false)

const current = computed(() => cards.value[index.value] ?? null)
const question = computed(() => current.value?.question ?? null)
const total = computed(() => cards.value.length)
const finished = computed(() => !loading.value && total.value > 0 && index.value >= total.value)
const isObjective = computed(() =>
  question.value?.type === 'SINGLE' || question.value?.type === 'MULTIPLE' || question.value?.type === 'JUDGE',
)
const submitted = computed(() => submitResult.value !== null)

const userAnswer = computed(() => {
  if (question.value?.type === 'MULTIPLE') return Array.from(multipleSet.value).sort().join(',')
  return draft.value
})

/* ---------- 选项交互 ---------- */
function chooseSingle(label: string) {
  if (submitted.value) return
  draft.value = label
}

function toggleMultiple(label: string) {
  if (submitted.value) return
  const set = new Set(multipleSet.value)
  if (set.has(label)) set.delete(label)
  else set.add(label)
  multipleSet.value = set
}

function isChosen(label: string): boolean {
  if (question.value?.type === 'MULTIPLE') return multipleSet.value.has(label)
  return draft.value === label
}

function optionState(label: string): 'idle' | 'correct' | 'wrong' {
  const res = submitResult.value
  if (!res || res.answer === null) return 'idle'
  const correctSet = res.answer.split(',').map((s) => s.trim())
  const chosenSet = res.userAnswer.split(',').map((s) => s.trim())
  if (correctSet.includes(label)) return 'correct'
  if (chosenSet.includes(label)) return 'wrong'
  return 'idle'
}

/* ---------- 提交 / 评分 / 推进 ---------- */
/** 客观题：复用判分接口，答对 quality=4、答错 quality=1 */
async function submitObjective() {
  if (!current.value || !question.value || !userAnswer.value.trim()) return
  submitting.value = true
  try {
    const result = await submitAnswer(question.value.id, { userAnswer: userAnswer.value })
    submitResult.value = result
    await gradeReview(current.value.cardId, result.correct ? 4 : 1)
  } catch {
    // 拦截器已 Toast
  } finally {
    submitting.value = false
  }
}

/** 太简单：不作答直接评 5 并推进 */
async function gradeAndNext(quality: number) {
  if (!current.value) return
  grading.value = true
  try {
    await gradeReview(current.value.cardId, quality)
    advance()
  } catch {
    // 拦截器已 Toast
  } finally {
    grading.value = false
  }
}

/** ESSAY：查看参考答案（practice 队列不含答案，按需拉 view 模式详情） */
async function revealReference() {
  if (!question.value) return
  revealing.value = true
  try {
    const detail = await getQuestionDetail(question.value.id, 'view')
    referenceAnswer.value = detail.referenceAnswer ?? '暂无参考答案'
  } catch {
    // 拦截器已 Toast
  } finally {
    revealing.value = false
  }
}

function advance() {
  doneCount.value += 1
  index.value += 1
  draft.value = ''
  multipleSet.value = new Set()
  submitResult.value = null
  referenceAnswer.value = null
}

async function load() {
  loading.value = true
  try {
    cards.value = await getTodayReview()
  } catch {
    // 拦截器已 Toast
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="review-page">
    <header class="review-head">
      <div>
        <h1 class="review-title font-display">今日复习</h1>
        <p class="review-sub">SM-2 间隔重复调度 — 在遗忘临界点巩固记忆。</p>
      </div>
      <span v-if="total > 0 && !finished" class="review-progress font-mono">
        {{ Math.min(index + 1, total) }} / {{ total }}
      </span>
    </header>

    <SkeletonList v-if="loading" variant="card" :rows="2" />

    <!-- 空队列激励空态 -->
    <div v-else-if="total === 0" class="review-empty">
      <CalendarCheck :size="44" :stroke-width="1.5" aria-hidden="true" />
      <h2 class="empty-title font-display">今天没有到期的复习卡片</h2>
      <p class="empty-desc">
        错题会自动进入复习计划，按遗忘曲线安排重现。保持练习节奏，明天再来看看。
      </p>
      <AppButton variant="gold" @click="router.push('/study/dashboard')">返回学习总览</AppButton>
    </div>

    <!-- 全部完成 -->
    <div v-else-if="finished" class="review-empty">
      <PartyPopper :size="44" :stroke-width="1.5" aria-hidden="true" />
      <h2 class="empty-title font-display">今日复习完成！</h2>
      <p class="empty-desc">共复习 {{ doneCount }} 张卡片，算法已为它们排好下一次复现时间。</p>
      <AppButton variant="gold" @click="router.push('/study/dashboard')">返回学习总览</AppButton>
    </div>

    <!-- 复习队列 -->
    <article v-else-if="question && current" class="review-card">
      <div class="card-head">
        <QuestionTypeBadge :type="question.type" />
        <span class="card-category">{{ question.categoryName }}</span>
      </div>

      <p class="card-content">{{ question.content }}</p>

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
          :disabled="submitted"
          :state="optionState(opt.label)"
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
            submitted && optionState(judge.value) !== 'idle' ? `is-${optionState(judge.value)}` : '',
          ]"
          :disabled="submitted"
          :aria-pressed="isChosen(judge.value)"
          @click="chooseSingle(judge.value)"
        >
          <Check v-if="judge.value === 'T'" :size="20" :stroke-width="2" aria-hidden="true" />
          <X v-else :size="20" :stroke-width="2" aria-hidden="true" />
          {{ judge.label }}
        </button>
      </div>

      <!-- ===== 大题：回忆后对照参考答案自评 ===== -->
      <div v-else class="essay-zone">
        <template v-if="referenceAnswer === null">
          <p class="essay-hint">先在脑海中回忆答案，再对照参考答案自评。</p>
          <AppButton variant="secondary" :loading="revealing" @click="revealReference">
            <Eye :size="16" :stroke-width="1.75" aria-hidden="true" /> 查看参考答案
          </AppButton>
        </template>
        <template v-else>
          <div class="reference-card">
            <h3>参考答案</h3>
            <p class="reference-text">{{ referenceAnswer }}</p>
          </div>
          <p class="self-grade-label">回忆得怎么样？</p>
          <div class="grade-actions">
            <button type="button" class="quality-btn is-good" :disabled="grading" @click="gradeAndNext(5)">
              <Check :size="16" :stroke-width="2.5" aria-hidden="true" /> 记得（5）
            </button>
            <button type="button" class="quality-btn is-mid" :disabled="grading" @click="gradeAndNext(3)">
              模糊（3）
            </button>
            <button type="button" class="quality-btn is-bad" :disabled="grading" @click="gradeAndNext(1)">
              <X :size="16" :stroke-width="2.5" aria-hidden="true" /> 忘了（1）
            </button>
          </div>
        </template>
      </div>

      <!-- ===== 客观题判分反馈 ===== -->
      <Transition name="reveal">
        <section v-if="submitted && submitResult" class="feedback" aria-live="polite">
          <p class="verdict" :class="submitResult.correct ? 'is-correct' : 'is-wrong'">
            <Check v-if="submitResult.correct" :size="18" :stroke-width="2.5" aria-hidden="true" />
            <X v-else :size="18" :stroke-width="2.5" aria-hidden="true" />
            {{ submitResult.correct ? '回答正确，间隔已拉长' : '回答错误，明天再见' }}
            <span v-if="submitResult.answer" class="verdict-answer">
              正确答案：<strong class="font-mono">{{
                submitResult.answer === 'T' ? '正确' : submitResult.answer === 'F' ? '错误' : submitResult.answer
              }}</strong>
            </span>
          </p>
          <div v-if="submitResult.analysis" class="analysis-card">
            <h3>题目解析</h3>
            <p>{{ submitResult.analysis }}</p>
          </div>
        </section>
      </Transition>

      <!-- ===== 底部操作 ===== -->
      <div v-if="isObjective" class="action-row">
        <template v-if="!submitted">
          <AppButton
            variant="gold"
            :loading="submitting"
            :disabled="!userAnswer.trim()"
            @click="submitObjective"
          >
            <Check :size="16" :stroke-width="2" aria-hidden="true" /> 提交答案
          </AppButton>
          <AppButton variant="ghost" :loading="grading" @click="gradeAndNext(5)">
            <Zap :size="16" :stroke-width="1.75" aria-hidden="true" /> 太简单，直接过（5）
          </AppButton>
        </template>
        <AppButton v-else variant="primary" @click="advance">
          下一题 <ChevronRight :size="16" :stroke-width="2" aria-hidden="true" />
        </AppButton>
      </div>
    </article>
  </div>
</template>

<style scoped>
.review-page { max-width: 760px; }

.review-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 28px;
}

.review-title {
  font-size: 28px;
  font-weight: 900;
}

.review-sub {
  margin-top: 6px;
  font-size: 14px;
  color: var(--text-500);
}

.review-progress {
  font-size: 18px;
  color: var(--primary-700);
  font-weight: 700;
  flex-shrink: 0;
}

/* ---------- 空态 / 完成态 ---------- */
.review-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 14px;
  padding: 72px 24px;
  text-align: center;
  color: var(--primary-600);
}

.empty-title {
  font-size: 22px;
  font-weight: 700;
  color: var(--text-900);
}

.empty-desc {
  max-width: 420px;
  font-size: 14px;
  line-height: 24px;
  color: var(--text-500);
}

/* ---------- 卡片 ---------- */
.review-card {
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  padding: 28px;
  background: var(--bg-surface);
}

.card-head {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.card-category {
  font-size: 13px;
  color: var(--text-500);
}

.card-content {
  font-size: 17px;
  line-height: 30px;
  color: var(--text-900);
  white-space: pre-wrap;
  margin-bottom: 22px;
}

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
  background: var(--success-50);
  border-color: var(--success-600);
  color: var(--success-600);
  font-weight: 700;
}

.judge-btn.is-wrong {
  background: var(--danger-50);
  border-color: var(--danger-600);
  color: var(--danger-600);
  font-weight: 700;
}

.judge-btn:disabled { cursor: default; }

/* ---------- 大题 ---------- */
.essay-zone { margin-top: 4px; }

.essay-hint {
  font-size: 14px;
  color: var(--text-500);
  margin-bottom: 14px;
}

.reference-card {
  padding: 18px 20px;
  border-radius: var(--radius-md);
  background: var(--bg-page);
  margin-bottom: 18px;
}

.reference-card h3 {
  font-size: 14px;
  color: var(--primary-600);
  margin-bottom: 10px;
}

.reference-text {
  font-size: 15px;
  line-height: 26px;
  color: var(--text-700);
  white-space: pre-wrap;
}

.self-grade-label {
  font-size: 14px;
  color: var(--text-700);
  margin-bottom: 12px;
}

.grade-actions {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}

.quality-btn {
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

.quality-btn.is-good { color: var(--success-600); }
.quality-btn.is-good:hover:not(:disabled) { background: var(--success-50); border-color: var(--success-600); }

.quality-btn.is-mid { color: var(--accent-700); }
.quality-btn.is-mid:hover:not(:disabled) { background: var(--accent-100); border-color: var(--accent-500); }

.quality-btn.is-bad { color: var(--danger-600); }
.quality-btn.is-bad:hover:not(:disabled) { background: var(--danger-50); border-color: var(--danger-600); }

.quality-btn:disabled { opacity: 0.6; cursor: wait; }

/* ---------- 反馈 ---------- */
.feedback { margin-top: 24px; }

.verdict {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 16px;
  font-weight: 700;
  padding: 14px 16px;
  border-radius: var(--radius-md);
}

.verdict.is-correct {
  background: var(--success-50);
  color: var(--success-600);
}

.verdict.is-wrong {
  background: var(--danger-50);
  color: var(--danger-600);
}

.verdict-answer {
  margin-left: auto;
  font-size: 14px;
  font-weight: 400;
  color: var(--text-700);
}

.analysis-card {
  margin-top: 16px;
  padding: 18px 20px;
  border-radius: var(--radius-md);
  background: var(--bg-page);
}

.analysis-card h3 {
  font-size: 14px;
  color: var(--primary-600);
  margin-bottom: 10px;
}

.analysis-card p {
  font-size: 15px;
  line-height: 26px;
  color: var(--text-700);
  white-space: pre-wrap;
}

/* ---------- 操作行 ---------- */
.action-row {
  display: flex;
  gap: 12px;
  margin-top: 24px;
}

/* ---------- 动画 ---------- */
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

@media (max-width: 768px) {
  .review-card { padding: 20px; }
  .judge-row { grid-template-columns: 1fr; }
  .action-row { flex-direction: column; }
}
</style>
