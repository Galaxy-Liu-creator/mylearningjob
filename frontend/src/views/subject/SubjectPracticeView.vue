<script setup lang="ts">
import { computed, inject, onMounted, ref, watch, type Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Dices, FileText } from 'lucide-vue-next'
import AppButton from '@/components/AppButton.vue'
import SetRandomPracticeModal from '@/components/SetRandomPracticeModal.vue'
import { getSetQuestions } from '@/api/question'
import { getSubjectSets, type SubjectVO } from '@/api/subject'
import { usePracticeStore } from '@/stores/practice'
import type { QuestionDetailVO, QuestionSetVO, QuestionType, QuestionTypeCountVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()
const subjectInfo = inject<Ref<SubjectVO | null>>('subjectInfo', ref<SubjectVO | null>(null))
const subjectId = computed(() => Number(route.params.subjectId))

const loading = ref(false)
const sets = ref<QuestionSetVO[]>([])
const selectedSet = ref<QuestionSetVO | null>(null)
const modalOpen = ref(false)
const typeCounts = ref<QuestionTypeCountVO[]>([])
const typeCountsLoading = ref(false)
const starting = ref(false)
let requestVersion = 0

const QUESTION_TYPES: QuestionType[] = ['SINGLE', 'MULTIPLE', 'JUDGE', 'ESSAY']

function buildTypeCounts(questions: QuestionDetailVO[]): QuestionTypeCountVO[] {
  return QUESTION_TYPES.map((type) => ({
    type,
    count: questions.filter((question) => question.type === type).length,
  }))
}

onMounted(loadSets)

watch(
  () => route.query.setId,
  (setId) => {
    const target = sets.value.find((item) => item.taskId === Number(setId))
    if (target && !modalOpen.value) void openConfig(target)
  },
)

async function loadSets() {
  loading.value = true
  try {
    sets.value = await getSubjectSets(subjectId.value)
    const target = sets.value.find((item) => item.taskId === Number(route.query.setId))
    if (target) void openConfig(target)
  } catch {
    sets.value = []
  } finally {
    loading.value = false
  }
}

async function openConfig(set: QuestionSetVO) {
  const version = ++requestVersion
  selectedSet.value = set
  typeCounts.value = []
  modalOpen.value = true
  typeCountsLoading.value = true
  try {
    // 与开始随机练习共用已稳定的套题题目接口，配置和实际抽题基于同一份题目集合。
    const questions = await getSetQuestions(set.taskId, 'practice')
    if (version === requestVersion) typeCounts.value = buildTypeCounts(questions)
  } catch (error: any) {
    if (version === requestVersion) {
      modalOpen.value = false
      ElMessage.error(error?.message || '读取套题题型分布失败')
    }
  } finally {
    if (version === requestVersion) typeCountsLoading.value = false
  }
}

function closeConfig() {
  requestVersion += 1
  modalOpen.value = false
}

async function startRandom(config: { count: number; types: string[] }) {
  const set = selectedSet.value
  if (!set) return
  if (practiceStore.hasActiveSession) {
    try {
      await ElMessageBox.confirm('当前有未完成的练习，开始新练习将覆盖进度，是否继续？', '提示', {
        confirmButtonText: '开始新练习',
        cancelButtonText: '取消',
        type: 'warning',
      })
    } catch {
      return
    }
  }

  starting.value = true
  try {
    await practiceStore.startSetRandom(set.taskId, {
      count: config.count,
      types: config.types.join(','),
      title: `${set.name} · 随机练习`,
      subjectId: subjectId.value,
    })
    modalOpen.value = false
    router.push('/practice')
  } catch (error: any) {
    ElMessage.error(error?.message || '开始随机练习失败')
  } finally {
    starting.value = false
  }
}

function goQuestionBank() {
  router.push(`/subjects/${subjectId.value}/questions`)
}

function formatDate(iso: string) {
  return iso ? iso.slice(0, 10) : ''
}
</script>

<template>
  <div class="subject-practice-view">
    <header class="view-header">
      <div>
        <p class="eyebrow">{{ subjectInfo?.name || '学科' }} · 题库练习</p>
        <h2 class="view-title font-display">按套题随机练习</h2>
        <p class="view-desc">选择一套已发布题库，再配置本次题量与题型。题目只会从该套题中随机抽取。</p>
      </div>
      <AppButton variant="secondary" size="sm" @click="goQuestionBank">查看全部套题</AppButton>
    </header>

    <div v-if="loading" class="loading-lines" aria-live="polite">
      <span v-for="item in 3" :key="item" />
    </div>

    <ol v-else-if="sets.length" class="set-list">
      <li v-for="(set, index) in sets" :key="set.taskId" class="set-row">
        <p class="set-index font-mono">{{ String(index + 1).padStart(2, '0') }}</p>
        <div class="set-main">
          <div class="set-title-row">
            <FileText :size="18" :stroke-width="1.75" aria-hidden="true" />
            <h3>{{ set.name }}</h3>
          </div>
          <p class="set-meta">{{ set.questionCount }} 题 <span aria-hidden="true">·</span> 发布于 {{ formatDate(set.createdAt) }}</p>
        </div>
        <AppButton variant="secondary" size="sm" @click="openConfig(set)">
          <Dices :size="15" :stroke-width="1.75" aria-hidden="true" /> 配置随机练习
        </AppButton>
      </li>
    </ol>

    <div v-else class="empty-state">
      <p class="font-display">尚无可练习套题</p>
      <span>请先在题库中上传并发布题目资料。</span>
      <AppButton size="sm" @click="goQuestionBank">前往题库</AppButton>
    </div>

    <SetRandomPracticeModal
      :open="modalOpen"
      :set="selectedSet"
      :type-counts="typeCounts"
      :loading="typeCountsLoading"
      :starting="starting"
      @close="closeConfig"
      @start="startRandom"
    />
  </div>
</template>

<style scoped>
.subject-practice-view { min-height: 400px; padding-top: 8px; }
.view-header { display: flex; align-items: flex-end; justify-content: space-between; gap: 24px; padding-bottom: 20px; border-bottom: 1px solid var(--border-200); }
.eyebrow { margin: 0 0 6px; color: var(--primary-600); font-size: 12px; font-weight: 700; letter-spacing: .1em; }
.view-title { margin: 0; color: var(--text-900); font-size: 28px; line-height: 1.3; }
.view-desc { max-width: 620px; margin: 8px 0 0; color: var(--text-500); font-size: 14px; line-height: 22px; }

.set-list { margin: 20px 0 0; padding: 0; list-style: none; border-top: 1px solid var(--border-200); }
.set-row { display: grid; grid-template-columns: 44px minmax(0, 1fr) auto; align-items: center; gap: 20px; min-height: 104px; padding: 18px 0 18px 12px; border-bottom: 1px solid var(--border-200); border-left: 3px solid transparent; }
.set-row:hover { border-left-color: var(--primary-600); }
.set-index { align-self: stretch; display: flex; align-items: center; justify-content: center; margin: 0; border-right: 1px solid var(--border-200); color: var(--text-500); font-size: 13px; }
.set-main { min-width: 0; }
.set-title-row { display: flex; align-items: center; gap: 10px; color: var(--primary-600); }
.set-title-row h3 { overflow: hidden; margin: 0; color: var(--text-900); font-size: 16px; line-height: 24px; text-overflow: ellipsis; white-space: nowrap; }
.set-meta { margin: 8px 0 0; color: var(--text-500); font-size: 13px; }
.set-meta span { padding: 0 5px; }

.loading-lines { display: grid; gap: 16px; margin-top: 24px; }
.loading-lines span { display: block; height: 88px; border-bottom: 1px solid var(--border-200); background: var(--primary-50); animation: loading-sweep 1.2s ease-in-out infinite; }
.empty-state { display: flex; flex-direction: column; align-items: flex-start; gap: 12px; margin-top: 48px; padding: 28px 0; border-top: 1px solid var(--border-200); border-bottom: 1px solid var(--border-200); color: var(--text-500); }
.empty-state p { margin: 0; color: var(--text-900); font-size: 20px; }

@keyframes loading-sweep { 50% { opacity: .45; } }
@media (max-width: 768px) {
  .view-header { align-items: flex-start; flex-direction: column; }
  .set-row { grid-template-columns: 36px minmax(0, 1fr); gap: 14px; }
  .set-row :deep(.app-btn) { grid-column: 2; justify-self: start; }
  .set-index { min-height: 76px; }
}
@media (prefers-reduced-motion: reduce) { .loading-lines span { animation: none; } }
</style>
