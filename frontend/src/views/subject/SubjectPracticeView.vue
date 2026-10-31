<script setup lang="ts">
import '@/styles/operations.css'
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Dices, Search } from 'lucide-vue-next'
import AppButton from '@/components/AppButton.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import SetRandomPracticeConfig from '@/components/SetRandomPracticeConfig.vue'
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
    const target = sets.value.find((item) => item.taskId === Number(route.query.setId)) ?? sets.value[0]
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

</script>

<template>
  <div class="subject-practice-view" data-testid="subject-random-page">
    <LearningPageHeader title="学科随机练习" />
    <div class="random-toolbar"><label class="learning-field"><Search :size="18" aria-hidden="true" /><input v-model="search" aria-label="搜索套题" placeholder="搜索套题" type="search" /></label><AppButton variant="secondary" @click="goQuestionBank">题库</AppButton></div>
    <el-skeleton v-if="loading" :rows="6" animated aria-label="加载套题" />
    <div v-else-if="loadError" class="learning-error" role="alert">{{ loadError }}<button type="button" class="learning-button is-outline" @click="loadSets">重新加载</button></div>
    <div v-else-if="sets.length" class="random-workbench">
      <section class="random-setup learning-panel glass-surface" aria-labelledby="random-setup-title"><h2 id="random-setup-title">选择练习范围</h2><label class="random-set-label" for="random-set">套题<select id="random-set" :value="selectedSet?.taskId ?? ''" :disabled="starting" @change="openConfig(sets.find(item => item.taskId === Number(($event.target as HTMLSelectElement).value))!)"><option disabled value="">选择套题</option><option v-for="set in sets" :key="set.taskId" :value="set.taskId">{{ set.name }}</option></select></label><SetRandomPracticeConfig v-if="modalOpen" :open="modalOpen" :set="selectedSet" :type-counts="typeCounts" :loading="typeCountsLoading" :starting="starting" @close="closeConfig" @start="startRandom" /><p v-else role="status" class="random-empty">从右侧选择套题，配置练习题型与题量。</p></section>
      <aside class="random-catalog learning-panel glass-surface" aria-labelledby="random-catalog-title"><h2 id="random-catalog-title">可练习套题</h2><ul v-if="visible.length" class="random-list"><li v-for="set in visible" :key="set.taskId"><button type="button" :disabled="starting" :aria-pressed="selectedSet?.taskId === set.taskId" @click="openConfig(set)"><span>{{ set.name }}</span><small>{{ set.questionCount }} 题</small></button></li></ul><p v-else class="random-empty" role="status">未找到匹配套题</p></aside>
    </div>
    <p v-else class="random-empty" role="status">暂无可练习套题</p>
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
.random-workbench { display: grid; grid-template-columns: minmax(0,1.6fr) minmax(240px,1fr); gap: 20px; align-items: start; }
.random-setup, .random-catalog { min-width: 0; padding: 24px; }
.random-workbench h2 { font-size: 16px; margin-bottom: 20px; }
.random-set-label { display: flex; flex-direction: column; gap: 9px; font-size: 13px; margin-bottom: 24px; }
.random-set-label select { min-height: 44px; max-width: 100%; padding: 10px 12px; border: 1px solid var(--border-200); border-radius: 7px; color: var(--text-900); background: var(--bg-surface); font-size: 14px; }
.random-list li { padding: 0; }
.random-list button { display: flex; flex-direction: column; gap: 6px; text-align: left; padding: 18px 10px; width: 100%; color: var(--text-700); font-size: 14px; overflow-wrap: anywhere; }
.random-list button[aria-pressed='true'] { color: var(--primary-700); background: var(--primary-50); }
.random-list button small { font-size: 12px; color: var(--text-500); }
@media (max-width: 1100px) { .random-workbench { grid-template-columns: minmax(0,1fr); } }
</style>
