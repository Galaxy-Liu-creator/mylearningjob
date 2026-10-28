<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { BookX, Check, Clock3, Library, Minus, RotateCcw, X } from 'lucide-vue-next'
import LearningWorkspace from '@/components/LearningWorkspace.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import AppButton from '@/components/AppButton.vue'
import { usePracticeStore } from '@/stores/practice'
import { humanDuration } from '@/utils/format'

const router = useRouter()
const practiceStore = usePracticeStore()

const session = computed(() => practiceStore.session)
const restarting = ref(false)
const restartError = ref('')

const gradedCount = computed(() => {
  if (!session.value) return 0
  return session.value.answers.filter((a) => a.submitted && a.correct !== null).length
})

const accuracy = computed(() => {
  if (gradedCount.value === 0) return 0
  return Math.round((practiceStore.correctCount / gradedCount.value) * 1000) / 10
})

const score = computed(() => {
  if (!session.value || session.value.questions.length === 0) return 0
  return Math.round((practiceStore.correctCount / session.value.questions.length) * 100)
})

const answerStates = {
  correct: { label: '答对', icon: Check },
  wrong: { label: '答错', icon: X },
  pending: { label: '待自评', icon: Clock3 },
  blank: { label: '未作答', icon: Minus },
} as const

const chips = computed(() => {
  if (!session.value) return []
  return session.value.answers.map((answer, index) => {
    let tone: keyof typeof answerStates = 'blank'
    if (answer.submitted && answer.correct === true) tone = 'correct'
    else if (answer.submitted && answer.correct === false) tone = 'wrong'
    else if (answer.submitted) tone = 'pending'
    return { index, tone, ...answerStates[tone] }
  })
})

async function restart() {
  const s = session.value
  if (!s || !s.source || restarting.value) return
  restartError.value = ''
  restarting.value = true
  try {
    if (s.source.setId) {
      if (s.source.count && s.source.types) {
        await practiceStore.startSetRandom(s.source.setId, {
          count: s.source.count,
          types: s.source.types,
          title: s.title,
          subjectId: s.source.subjectId,
        })
      } else {
        await practiceStore.startSet(s.source.setId, s.title, s.source.subjectId)
      }
    } else if (s.source.subjectId) {
      await practiceStore.startSubjectRandom(s.source.subjectId, {
        count: s.source.count,
        types: s.source.types,
        title: s.title,
      })
    } else {
      await practiceStore.start({
        categoryId: s.source.categoryId,
        types: s.source.types,
        count: s.source.count,
        title: s.title,
      })
    }
    router.replace('/practice')
  } catch (error) {
    restartError.value = error instanceof Error ? error.message : '加载练习失败，请重试'
  } finally {
    restarting.value = false
  }
}

function backToBank() {
  practiceStore.clear()
  router.push('/subjects')
}

function goWrongBook() {
  practiceStore.clear()
  router.push('/study/wrong-book')
}

onMounted(() => {
  if (!session.value) {
    router.replace('/subjects')
  }
})
</script>

<template>
  <LearningWorkspace>
    <div v-if="session" class="result-page learning-page" data-testid="result-page">
      <LearningPageHeader :title="`练习结果：${session.title}`" />
      <div class="result-toolbar">
        <p class="session-meta">共 {{ session.questions.length }} 题 · 已评 {{ gradedCount }} 题 · 用时 {{ humanDuration(session.elapsedSeconds) }}</p>
        <div class="result-actions">
          <AppButton variant="secondary" :disabled="restarting" @click="goWrongBook"><BookX :size="16" aria-hidden="true" />错题本</AppButton>
          <AppButton variant="secondary" :disabled="restarting" @click="backToBank"><Library :size="16" aria-hidden="true" />回到题库</AppButton>
          <AppButton v-if="session.source" :loading="restarting" @click="restart"><RotateCcw :size="16" aria-hidden="true" />再练一组</AppButton>
        </div>
      </div>
      <p v-if="restartError" role="alert" class="learning-error">{{ restartError }}</p>
      <dl class="result-summary">
        <div><dt>得分</dt><dd>{{ score }}<span> / 100</span></dd></div>
        <div><dt>已评正确率</dt><dd>{{ gradedCount ? accuracy + '%' : '—' }}</dd></div>
      </dl>
      <dl class="answer-counts">
        <div><dt><Check :size="16" aria-hidden="true" />答对</dt><dd>{{ practiceStore.correctCount }}</dd></div>
        <div><dt><X :size="16" aria-hidden="true" />答错</dt><dd>{{ practiceStore.wrongCount }}</dd></div>
        <div><dt><Clock3 :size="16" aria-hidden="true" />待自评</dt><dd>{{ practiceStore.pendingGradeCount }}</dd></div>
        <div><dt><Minus :size="16" aria-hidden="true" />未作答</dt><dd>{{ practiceStore.unansweredCount }}</dd></div>
      </dl>
      <section class="answer-distribution" aria-labelledby="distribution-title">
        <h2 id="distribution-title">答题明细</h2>
        <ol class="answer-chips">
          <li v-for="chip in chips" :key="chip.index" class="answer-chip" :class="`is-${chip.tone}`" :aria-label="`第 ${chip.index + 1} 题：${chip.label}`">
            <span aria-hidden="true">{{ chip.index + 1 }}</span><component :is="chip.icon" :size="14" aria-hidden="true" />
          </li>
        </ol>
      </section>
    </div>
  </LearningWorkspace>
</template>

<style scoped>
.result-page { max-width: 1120px; }
.result-toolbar { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 20px; padding-bottom: 24px; border-bottom: 1px solid var(--border-200); }
.session-meta { margin: 0; font-size: 14px; line-height: 1.8; color: var(--text-500); }
.result-actions { display: flex; flex-wrap: wrap; gap: 10px; }
.result-summary { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 32px; padding: 32px 0; border-bottom: 1px solid var(--border-200); margin: 0; }
.result-summary dt, .answer-counts dt { font-size: 14px; color: var(--text-500); }
.result-summary dd { margin: 8px 0 0; font-size: 36px; line-height: 1.3; font-weight: 650; color: var(--text-900); font-variant-numeric: tabular-nums; }
.result-summary dd span { font-size: 16px; font-weight: 400; color: var(--text-500); }
.answer-counts { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 24px; margin: 0; padding: 28px 0; }
.answer-counts dt { display: flex; align-items: center; gap: 8px; }
.answer-counts dd { margin: 8px 0 0; font-size: 24px; line-height: 1.4; color: var(--text-900); font-variant-numeric: tabular-nums; }
.answer-distribution { border-top: 1px solid var(--border-200); padding-top: 28px; }
.answer-distribution h2 { font-size: 16px; font-weight: 650; margin: 0 0 20px; color: var(--text-900); }
.answer-chips { display: grid; grid-template-columns: repeat(auto-fill, minmax(68px, 1fr)); gap: 10px; padding: 0; margin: 0; list-style: none; }
.answer-chip { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding: 12px; border: 1px solid var(--border-200); border-radius: 6px; font-size: 14px; color: var(--text-700); font-variant-numeric: tabular-nums; }
.answer-chip.is-correct { background: var(--primary-50); color: var(--primary-700); border-color: var(--primary-100); }
.answer-chip.is-wrong { background: var(--danger-50); color: var(--text-900); border-color: var(--danger-200); }
.answer-chip.is-wrong svg { color: var(--danger-600); }
:global(html.dark .result-page .app-btn.is-primary) { color: var(--ink-900); }
.answer-chip.is-pending { background: var(--bg-page); border-style: dashed; }
@media (max-width: 880px) { .answer-counts { gap: 16px; } .result-toolbar { gap: 16px; } }
@media (max-width: 750px) { .answer-counts { grid-template-columns: repeat(2, minmax(0, 1fr)); } .result-summary { gap: 20px; } .result-actions :deep(.app-btn) { padding-inline: 14px; } }
</style>
