<script setup lang="ts">
import '@/styles/operations.css'
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Dices, Search } from 'lucide-vue-next'
import AppButton from '@/components/AppButton.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import SetRandomPracticeModal from '@/components/SetRandomPracticeModal.vue'
import { getSetQuestions } from '@/api/question'
import { getSubjectSets } from '@/api/subject'
import { usePracticeStore } from '@/stores/practice'
import type { QuestionDetailVO, QuestionSetVO, QuestionType, QuestionTypeCountVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()
const subjectId = computed(() => Number(route.params.subjectId))

const loading = ref(false)
const loadError = ref('')
const search = ref('')
const visible = computed(() => sets.value.filter(set => set.name.toLocaleLowerCase().includes(search.value.trim().toLocaleLowerCase())))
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

watch(subjectId, () => { sets.value = []; closeConfig(); loadSets() }, { immediate: true })

watch(
  () => route.query.setId,
  (setId) => {
    const target = sets.value.find((item) => item.taskId === Number(setId))
    if (target && !modalOpen.value) void openConfig(target)
  },
)

async function loadSets() {
  loading.value = true
  loadError.value = ''
  try {
    sets.value = await getSubjectSets(subjectId.value)
    const target = sets.value.find((item) => item.taskId === Number(route.query.setId))
    if (target) void openConfig(target)
  } catch (cause) {
    loadError.value = cause instanceof Error ? cause.message : '读取套题失败'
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
  if (starting.value) return
  requestVersion += 1
  modalOpen.value = false
}

async function startRandom(config: { count: number; types: string[] }) {
  const set = selectedSet.value
  if (!set || starting.value) return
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
  <div class="subject-practice-view" data-testid="subject-random-page">
    <LearningPageHeader title="学科随机练习" />
    <div class="random-toolbar"><label class="learning-field"><Search :size="18" aria-hidden="true" /><input v-model="search" aria-label="搜索套题" placeholder="搜索套题" type="search" /></label><AppButton variant="secondary" @click="goQuestionBank">题库</AppButton></div>
    <el-skeleton v-if="loading" :rows="6" animated aria-label="加载套题" />
    <div v-else-if="loadError" class="learning-error" role="alert">{{ loadError }}<button type="button" class="learning-button is-outline" @click="loadSets">重新加载</button></div>
    <ul v-else-if="visible.length" class="random-list"><li v-for="set in visible" :key="set.taskId"><div><h2>{{ set.name }}</h2><p>{{ set.questionCount }} 题 · {{ formatDate(set.createdAt) }}</p></div><AppButton variant="secondary" :disabled="starting" @click="openConfig(set)"><Dices :size="16" aria-hidden="true" />配置练习</AppButton></li></ul>
    <p v-else class="random-empty" role="status">{{ search.trim() ? '未找到匹配套题' : '暂无可练习套题' }}</p>
    <SetRandomPracticeModal :open="modalOpen" :set="selectedSet" :type-counts="typeCounts" :loading="typeCountsLoading" :starting="starting" @close="closeConfig" @start="startRandom" />
  </div>
</template>
<style scoped>
.random-toolbar { display:flex; align-items:center; gap:12px; margin-bottom:24px; }
.random-toolbar .learning-field { flex:1; max-width:560px; }
.random-toolbar :deep(.app-btn) { margin-left:auto; }
.random-list { list-style:none; padding:0; margin:0; border-top:1px solid var(--border-200); }
.random-list li { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; gap:16px; padding:24px 0; border-bottom:1px solid var(--border-200); }
.random-list li > div { flex:1; min-width:160px; }
.random-list h2 { margin:0; font-size:17px; line-height:1.7; color:var(--text-900); overflow-wrap:anywhere; }
.random-list p { margin:10px 0 0; font-size:13px; color:var(--text-500); }
.random-empty { padding:56px 0; text-align:center; color:var(--text-500); }
.learning-error { color:var(--text-900); }
</style>
