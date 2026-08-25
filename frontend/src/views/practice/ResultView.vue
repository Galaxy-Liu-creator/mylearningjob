<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, BookX, Library, RotateCcw } from 'lucide-vue-next'
import type { EChartsCoreOption } from 'echarts/core'
import AppButton from '@/components/AppButton.vue'
import EChart from '@/components/EChart.vue'
import { usePracticeStore } from '@/stores/practice'
import { humanDuration } from '@/utils/format'
import { cssVar } from '@/utils/theme'
import { usePreferenceStore } from '@/stores/preference'

const router = useRouter()
const practiceStore = usePracticeStore()

const session = computed(() => practiceStore.session)
const restarting = ref(false)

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

const preferenceStore = usePreferenceStore()

const ringOption = computed<EChartsCoreOption>(() => (void preferenceStore.effectiveDark, {
  series: [
    {
      type: 'gauge',
      startAngle: 90,
      endAngle: -270,
      radius: '100%',
      pointer: { show: false },
      progress: {
        show: true,
        overlap: false,
        roundCap: true,
        clip: false,
        itemStyle: { color: cssVar('--primary-600') },
      },
      axisLine: { lineStyle: { width: 14, color: [[1, cssVar('--primary-50')]] } },
      splitLine: { show: false },
      axisTick: { show: false },
      axisLabel: { show: false },
      data: [
        {
          value: accuracy.value,
          detail: { valueAnimation: true, offsetCenter: ['0%', '0%'] },
        },
      ],
      detail: {
        fontSize: 30,
        fontWeight: 700,
        fontFamily: '"Noto Serif SC", serif',
        color: cssVar('--text-900'),
        formatter: '{value}%',
      },
    },
  ],
}))

const chips = computed(() => {
  if (!session.value) return []
  return session.value.answers.map((a, i) => {
    let tone = 'blank'
    if (a.submitted && a.correct === true) tone = 'correct'
    else if (a.submitted && a.correct === false) tone = 'wrong'
    else if (a.submitted) tone = 'pending'
    return { index: i, tone }
  })
})

async function restart() {
  const s = session.value
  if (!s || !s.source) return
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
  <div v-if="session" class="result-page">
    <header class="result-hero">
      <p class="hero-eyebrow">{{ session.title }}</p>
      <h1 class="hero-score font-display">
        {{ score }}<span class="score-unit">分</span>
      </h1>
      <p class="hero-caption">
        共 {{ session.questions.length }} 题 · 用时 {{ humanDuration(session.elapsedSeconds) }}
      </p>
    </header>

    <div class="result-body">
      <section class="result-card ring-card" aria-label="正确率">
        <h2 class="card-title">已判分正确率</h2>
        <EChart :option="ringOption" height="220px" />
        <p class="ring-caption">按已判分题目（含大题自评）计算</p>
      </section>

      <section class="result-card detail-card" aria-label="答题明细">
        <h2 class="card-title">答题明细</h2>
        <dl class="stats-grid">
          <div class="stat">
            <dt>答对</dt>
            <dd class="font-display is-correct">{{ practiceStore.correctCount }}</dd>
          </div>
          <div class="stat">
            <dt>答错</dt>
            <dd class="font-display is-wrong">{{ practiceStore.wrongCount }}</dd>
          </div>
          <div class="stat">
            <dt>待自评</dt>
            <dd class="font-display">{{ practiceStore.pendingGradeCount }}</dd>
          </div>
          <div class="stat">
            <dt>未作答</dt>
            <dd class="font-display">{{ practiceStore.unansweredCount }}</dd>
          </div>
        </dl>

        <div class="chips-wrap">
          <h3 class="chips-title">题目分布</h3>
          <div class="chips-grid" aria-hidden="true">
            <span v-for="chip in chips" :key="chip.index" class="chip font-mono" :class="`is-${chip.tone}`">
              {{ chip.index + 1 }}
            </span>
          </div>
          <ul class="chips-legend">
            <li><span class="dot is-correct" />答对</li>
            <li><span class="dot is-wrong" />答错</li>
            <li><span class="dot is-pending" />待自评</li>
            <li><span class="dot is-blank" />未答</li>
          </ul>
        </div>
      </section>
    </div>

    <div class="result-actions">
      <AppButton variant="secondary" @click="goWrongBook">
        <BookX :size="16" :stroke-width="1.75" aria-hidden="true" /> 去错题本攻坚
      </AppButton>
      <AppButton v-if="session.source" :loading="restarting" @click="restart">
        <RotateCcw :size="16" :stroke-width="1.75" aria-hidden="true" /> 再练一组
      </AppButton>
      <AppButton variant="gold" @click="backToBank">
        <Library :size="16" :stroke-width="1.75" aria-hidden="true" /> 回到题库
        <ArrowRight :size="16" :stroke-width="2" aria-hidden="true" />
      </AppButton>
    </div>
  </div>
</template>

<style scoped>
.result-page {
  max-width: 880px;
  margin: 0 auto;
  padding: 56px 24px 80px;
}

/* ============ 分数区 ============ */
.result-hero {
  text-align: center;
  margin-bottom: 40px;
}

.hero-eyebrow {
  font-size: 14px;
  color: var(--text-500);
  margin-bottom: 12px;
}

.hero-score {
  font-size: 88px;
  line-height: 1;
  font-weight: 900;
  color: var(--primary-600);
}

.score-unit {
  font-size: 26px;
  margin-left: 8px;
  color: var(--text-500);
  font-weight: 600;
}

.hero-caption {
  margin-top: 16px;
  font-size: 14px;
  color: var(--text-500);
}

/* ============ 两卡 ============ */
.result-body {
  display: grid;
  grid-template-columns: 320px 1fr;
  gap: 24px;
  margin-bottom: 36px;
}

.result-card {
  background: transparent;
  border: none;
  border-radius: var(--radius-lg);
  box-shadow: none;
  padding: 24px;
}

.card-title {
  font-size: 15px;
  font-weight: 700;
  margin-bottom: 16px;
}

.ring-caption {
  text-align: center;
  font-size: 12px;
  color: var(--text-500);
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  margin-bottom: 24px;
}

.stat {
  text-align: center;
  padding: 14px 8px;
  border-radius: var(--radius-md);
  background: transparent;
}

.stat dt {
  font-size: 12px;
  color: var(--text-500);
  margin-bottom: 6px;
}

.stat dd {
  font-size: 26px;
  font-weight: 700;
  color: var(--text-900);
}

.stat dd.is-correct { color: var(--success-600); }
.stat dd.is-wrong { color: var(--danger-600); }

.chips-title {
  font-size: 13px;
  color: var(--text-500);
  margin-bottom: 10px;
}

.chips-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}

.chip {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: var(--radius-sm);
  font-size: 13px;
  border: 1px solid var(--border-200);
  color: var(--text-700);
}

.chip.is-correct { background: var(--primary-600); border-color: var(--primary-600); color: #fff; }
.chip.is-wrong { background: var(--danger-600); border-color: var(--danger-600); color: #fff; }
.chip.is-pending { background: var(--accent-100); border-color: var(--accent-500); color: var(--accent-700); }

.chips-legend {
  display: flex;
  gap: 16px;
  font-size: 12px;
  color: var(--text-500);
}

.chips-legend li { display: flex; align-items: center; gap: 6px; }

.dot { width: 10px; height: 10px; border-radius: 3px; }
.dot.is-correct { background: var(--primary-600); }
.dot.is-wrong { background: var(--danger-600); }
.dot.is-pending { background: var(--accent-500); }
.dot.is-blank { background: var(--bg-surface); border: 1px solid var(--border-200); }

/* ============ 操作 ============ */
.result-actions {
  display: flex;
  justify-content: center;
  gap: 16px;
  flex-wrap: wrap;
}

@media (max-width: 768px) {
  .result-body { grid-template-columns: 1fr; }
  .hero-score { font-size: 64px; }
  .stats-grid { grid-template-columns: repeat(2, 1fr); }
}
</style>
