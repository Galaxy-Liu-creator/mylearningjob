<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { ArrowDownUp, ArrowRight, Download, FileStack, Search, Shuffle } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import { getSubjects, type SubjectVO } from '@/api/subject'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import LearningPagination from '@/components/LearningPagination.vue'
import EmptyState from '@/components/EmptyState.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import type { RecordSetGroupVO } from '@/types/api'
import '@/styles/study-history.css'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { AssessmentCancelledError, loadStudyAssessment, type AssessmentProgress } from '@/services/studyAssessment'
import { saveStudyAssessment } from '@/utils/studyAssessmentReport'

const loading = ref(true)
const loadError = ref(false)
const subjectError = ref(false)
const groups = ref<RecordSetGroupVO[]>([])
const subjects = ref<SubjectVO[]>([])
const subjectId = ref<number | ''>('')
const searchInput = ref('')
const keyword = ref('')
const sort = ref<'name' | 'count' | 'accuracy' | 'recent'>('recent')
const descending = ref(true)
const page = ref(1)
const size = 6
let version = 0
const nameOf = (group: RecordSetGroupVO) => group.name ?? '散题（未归入套题）'
const accuracy = (group: RecordSetGroupVO) => group.recordCount ? Math.round(group.correctCount / group.recordCount * 100) : 0
const filtered = computed(() => groups.value.filter(group => nameOf(group).toLocaleLowerCase().includes(keyword.value.toLocaleLowerCase())).sort((a, b) => {
  const difference = sort.value === 'name' ? nameOf(a).localeCompare(nameOf(b), 'zh-CN') : sort.value === 'count' ? a.recordCount - b.recordCount : sort.value === 'accuracy' ? accuracy(a) - accuracy(b) : (a.lastAt ?? '').localeCompare(b.lastAt ?? '')
  return descending.value ? -difference : difference
}))
const visibleGroups = computed(() => filtered.value.slice((page.value - 1) * size, page.value * size))
const hasFilter = computed(() => Boolean(subjectId.value || keyword.value))
const userStore = useUserStore()
const exporting = ref(false)
const exportError = ref('')
const exportProgress = ref('')
let exportJob: { cancelled: boolean } | null = null
function cancelExport() {
  if (exportJob) exportJob.cancelled = true
  exportJob = null
  exporting.value = false
  exportProgress.value = ''
}
function showExportProgress(value: AssessmentProgress) {
  const label = value.stage === 'questions' ? '分析题目分类' : value.stage === 'scope' ? '确认学科范围' : '读取作答记录'
  exportProgress.value = `${label} ${value.completed} / ${value.total}`
}
async function exportAssessment() {
  if (exporting.value || loading.value || loadError.value || subjectError.value || !filtered.value.length) return
  const job = { cancelled: false }
  exportJob = job
  exporting.value = true
  exportError.value = ''
  exportProgress.value = '读取评估范围…'
  try {
    const report = await loadStudyAssessment({
      subjectId: subjectId.value || undefined,
      subjectName: subjects.value.find(subject => subject.id === subjectId.value)?.name ?? '全部学科',
      keyword: keyword.value,
      owner: userStore.displayName,
    }, { cancelled: () => job.cancelled, progress: showExportProgress })
    if (job.cancelled) return
    saveStudyAssessment(report)
    ElMessage.success('评估报告已导出')
  } catch (error) {
    if (!(error instanceof AssessmentCancelledError) && !job.cancelled) exportError.value = error instanceof Error ? error.message : '评估生成失败，请重试。'
  } finally {
    if (exportJob === job) { exportJob = null; exporting.value = false; exportProgress.value = '' }
  }
}
onUnmounted(cancelExport)

const destination = (group: RecordSetGroupVO) => ({ path: `/study/records/set/${group.taskId ?? 'none'}`, query: { name: nameOf(group), ...(subjectId.value ? { subjectId: String(subjectId.value) } : {}) } })
function sortBy(value: typeof sort.value) { descending.value = sort.value === value ? !descending.value : value !== 'name'; sort.value = value; page.value = 1 }
function search() { exportError.value = ''; keyword.value = searchInput.value.trim(); page.value = 1 }
function resetFilters() { exportError.value = ''; subjectId.value = ''; keyword.value = ''; searchInput.value = ''; page.value = 1 }
async function loadSubjects() {
  subjectError.value = false
  try { subjects.value = (await getSubjects()).filter(subject => subject.status === 1) }
  catch { subjectError.value = true }
}
async function load() {
  const requestVersion = ++version
  loading.value = true
  loadError.value = false
  try {
    const data = await studyApi.getRecordSets(subjectId.value || undefined)
    if (requestVersion === version) groups.value = data
  } catch { if (requestVersion === version) loadError.value = true }
  finally { if (requestVersion === version) loading.value = false }
}
watch(subjectId, () => { exportError.value = ''; page.value = 1; void load() })
onMounted(() => { void load(); void loadSubjects() })
</script>

<template>
  <div class="learning-page history-surface records-page" data-testid="records-page" :data-state="loading ? 'loading' : loadError ? 'error' : subjectError ? 'partial' : filtered.length ? 'ready' : 'empty'">
    <LearningPageHeader title="学习记录" />
    <form class="history-search" role="search" aria-label="搜索学习记录" @submit.prevent="search">
      <label class="history-select"><span class="history-sr-only">学科</span><select v-model="subjectId" aria-label="学科" :disabled="subjectError || exporting"><option value="">全部学科</option><option v-for="subject in subjects" :key="subject.id" :value="subject.id">{{ subject.name }}</option></select></label>
      <label class="learning-field"><Search :size="18" aria-hidden="true" /><input v-model="searchInput" type="search" aria-label="套题名称" placeholder="搜索套题" :disabled="exporting" /></label>
      <button type="submit" class="learning-button" :disabled="exporting">搜索</button>
      <button v-if="hasFilter" type="button" class="learning-text-link" data-testid="records-clear-filters" :disabled="exporting" @click="resetFilters">清除筛选</button>
      <button type="button" class="learning-button is-outline history-export" data-testid="assessment-export" :disabled="exporting || loading || loadError || subjectError || !filtered.length" :aria-busy="exporting" @click="exportAssessment"><Download :size="16" aria-hidden="true" />{{ exporting ? '生成中…' : '导出评估' }}</button>
      <button v-if="exporting" type="button" class="learning-text-link" data-testid="assessment-cancel" @click="cancelExport">取消导出</button>
    </form>
    <p v-if="exporting" class="history-export-progress" role="status" data-testid="assessment-progress">{{ exportProgress }}</p>
    <div v-if="exportError" class="learning-error" role="alert" data-testid="assessment-error"><span>{{ exportError }}</span><button type="button" class="learning-button is-outline" data-testid="assessment-retry" @click="exportAssessment">重新导出</button></div>
    <div v-if="subjectError" class="learning-error" role="alert"><span>学科加载失败。</span><button type="button" class="learning-button is-outline" data-testid="records-subject-retry" @click="loadSubjects">重试学科</button></div>
    <div v-if="loadError" class="learning-error" role="alert"><span>学习记录加载失败。</span><button type="button" class="learning-button is-outline" data-testid="records-retry" @click="load">重新加载</button></div>
    <SkeletonList v-else-if="loading" role="status" variant="row" :rows="6" />
    <EmptyState v-else-if="!filtered.length" :title="hasFilter ? '暂无匹配的学习记录' : '暂无学习记录'"><template #action><button v-if="hasFilter" type="button" class="learning-button is-outline" @click="resetFilters">清除筛选</button><RouterLink v-else to="/subjects" class="learning-button">开始学习<ArrowRight :size="16" aria-hidden="true" /></RouterLink></template></EmptyState>
    <div v-else class="history-table-wrap learning-panel">
      <table class="history-table">
        <caption class="history-sr-only">按套题汇总的作答记录</caption>
        <thead><tr><th scope="col" :aria-sort="sort === 'name' ? descending ? 'descending' : 'ascending' : 'none'"><button type="button" @click="sortBy('name')">套题名称<ArrowDownUp :size="13" aria-hidden="true" /></button></th><th scope="col" :aria-sort="sort === 'count' ? descending ? 'descending' : 'ascending' : 'none'"><button type="button" @click="sortBy('count')">作答次数<ArrowDownUp :size="13" aria-hidden="true" /></button></th><th scope="col" :aria-sort="sort === 'accuracy' ? descending ? 'descending' : 'ascending' : 'none'"><button type="button" @click="sortBy('accuracy')">正确率<ArrowDownUp :size="13" aria-hidden="true" /></button></th><th scope="col" :aria-sort="sort === 'recent' ? descending ? 'descending' : 'ascending' : 'none'"><button type="button" @click="sortBy('recent')">最近作答<ArrowDownUp :size="13" aria-hidden="true" /></button></th><th scope="col">操作</th></tr></thead>
        <tbody><tr v-for="group in visibleGroups" :key="group.taskId ?? 'none'" :data-group-id="group.taskId ?? 'none'">
          <td><div class="history-set-name"><span class="history-set-icon"><Shuffle v-if="group.taskId === null" :size="21" aria-hidden="true" /><FileStack v-else :size="21" aria-hidden="true" /></span><RouterLink :to="destination(group)">{{ nameOf(group) }}</RouterLink></div></td>
          <td>{{ group.recordCount }} <small>次</small></td><td><strong>{{ accuracy(group) }}%</strong><small class="history-correct-count">答对 {{ group.correctCount }} 次</small></td><td><time v-if="group.lastAt" :datetime="group.lastAt">{{ group.lastAt.replace('T', ' ') }}</time><span v-else>—</span></td>
          <td><RouterLink :to="destination(group)" class="learning-button is-outline" data-testid="record-set-open" :aria-label="`查看记录：${nameOf(group)}`">查看记录<ArrowRight :size="14" aria-hidden="true" /></RouterLink></td>
        </tr></tbody>
      </table>
    </div>
    <LearningPagination v-if="!loading && !loadError" v-model:page="page" :total="filtered.length" :size="size" unit="组" />
  </div>
</template>
