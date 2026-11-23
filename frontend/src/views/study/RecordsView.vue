<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { ArrowDownUp, ArrowRight, BookOpen, Download, FileStack, Search, Shuffle } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import { getSubjects, type SubjectVO } from '@/api/subject'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import LearningPagination from '@/components/LearningPagination.vue'
import EmptyState from '@/components/EmptyState.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import type { RecordSetGroupVO, ResourceReadSummaryVO } from '@/types/api'
import '@/styles/study-history.css'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { AssessmentCancelledError, loadStudyAssessment, type AssessmentProgress } from '@/services/studyAssessment'
import { saveStudyAssessment } from '@/utils/studyAssessmentReport'

const activeTab = ref<'questions' | 'resources'>('questions')
const loading = ref(true)
const loadError = ref(false)
const subjectError = ref(false)
const groups = ref<RecordSetGroupVO[]>([])
const resourceReads = ref<ResourceReadSummaryVO[]>([])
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

const filteredResources = computed(() => {
  const kw = keyword.value.toLocaleLowerCase()
  return resourceReads.value
    .filter(item => !kw || item.title.toLocaleLowerCase().includes(kw) || item.subjectName.toLocaleLowerCase().includes(kw))
    .sort((a, b) => {
      const diff = (a.lastReadAt ?? '').localeCompare(b.lastReadAt ?? '')
      return descending.value ? -diff : diff
    })
})
const visibleResources = computed(() => filteredResources.value.slice((page.value - 1) * size, page.value * size))
const currentTotal = computed(() => activeTab.value === 'questions' ? filtered.value.length : filteredResources.value.length)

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

function formatReadDuration(seconds: number): string {
  if (!seconds || seconds <= 0) return '已阅读'
  if (seconds < 60) return `${seconds} 秒`
  const mins = Math.round(seconds / 60)
  if (mins < 60) return `${mins} 分钟`
  const hours = Math.floor(mins / 60)
  const rest = mins % 60
  return rest ? `${hours} 小时 ${rest} 分钟` : `${hours} 小时`
}

function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '—'
  return iso.replace('T', ' ').slice(0, 16)
}

const destination = (group: RecordSetGroupVO) => ({ path: `/study/records/set/${group.taskId ?? 'none'}`, query: { name: nameOf(group), ...(subjectId.value ? { subjectId: String(subjectId.value) } : {}) } })
function switchTab(tab: 'questions' | 'resources') {
  if (activeTab.value === tab) return
  activeTab.value = tab
  page.value = 1
}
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
    const [setData, readPage] = await Promise.all([
      studyApi.getRecordSets(subjectId.value || undefined),
      studyApi.getResourceReads(1, 100, subjectId.value || undefined),
    ])
    if (requestVersion === version) {
      groups.value = setData
      resourceReads.value = readPage.records
    }
  } catch { if (requestVersion === version) loadError.value = true }
  finally { if (requestVersion === version) loading.value = false }
}

watch(subjectId, () => { exportError.value = ''; page.value = 1; void load() })
onMounted(() => { void load(); void loadSubjects() })
</script>

<template>
  <div class="learning-page history-surface records-page" data-testid="records-page" :data-state="loading ? 'loading' : loadError ? 'error' : subjectError ? 'partial' : currentTotal ? 'ready' : 'empty'">
    <LearningPageHeader title="学习记录" />

    <div class="records-tabs" role="tablist" aria-label="学习记录分类">
      <button
        type="button"
        role="tab"
        class="records-tab"
        :class="{ 'is-active': activeTab === 'questions' }"
        :aria-selected="activeTab === 'questions'"
        data-testid="records-tab-questions"
        @click="switchTab('questions')"
      >
        答题记录
        <span v-if="!loading && !loadError" class="records-tab-count">{{ groups.length }}</span>
      </button>
      <button
        type="button"
        role="tab"
        class="records-tab"
        :class="{ 'is-active': activeTab === 'resources' }"
        :aria-selected="activeTab === 'resources'"
        data-testid="records-tab-resources"
        @click="switchTab('resources')"
      >
        讲义阅读
        <span v-if="!loading && !loadError" class="records-tab-count">{{ resourceReads.length }}</span>
      </button>
    </div>

    <form class="history-search" role="search" aria-label="搜索学习记录" @submit.prevent="search">
      <label class="history-select"><span class="history-sr-only">学科</span><select v-model="subjectId" aria-label="学科" :disabled="subjectError || exporting"><option value="">全部学科</option><option v-for="subject in subjects" :key="subject.id" :value="subject.id">{{ subject.name }}</option></select></label>
      <label class="learning-field"><Search :size="18" aria-hidden="true" /><input v-model="searchInput" type="search" :aria-label="activeTab === 'questions' ? '套题名称' : '讲义名称'" :placeholder="activeTab === 'questions' ? '搜索套题' : '搜索讲义'" :disabled="exporting" /></label>
      <button type="submit" class="learning-button" :disabled="exporting">搜索</button><button type="button" class="learning-button is-outline" :disabled="exporting" @click="sortBy('recent')" :aria-label="descending ? '最新记录优先，点击切换' : '最早记录优先，点击切换'">记录顺序<ArrowDownUp :size="14" aria-hidden="true" /></button>
      <button v-if="hasFilter" type="button" class="learning-text-link" data-testid="records-clear-filters" :disabled="exporting" @click="resetFilters">清除筛选</button>
      <button v-if="activeTab === 'questions'" type="button" class="learning-button is-outline history-export" data-testid="assessment-export" :disabled="exporting || loading || loadError || subjectError || !filtered.length" :aria-busy="exporting" @click="exportAssessment"><Download :size="16" aria-hidden="true" />{{ exporting ? '生成中…' : '导出评估' }}</button>
      <button v-if="exporting" type="button" class="learning-text-link" data-testid="assessment-cancel" @click="cancelExport">取消导出</button>
    </form>
    <p v-if="exporting" class="history-export-progress" role="status" data-testid="assessment-progress">{{ exportProgress }}</p>
    <div v-if="exportError" class="learning-error" role="alert" data-testid="assessment-error"><span>{{ exportError }}</span><button type="button" class="learning-button is-outline" data-testid="assessment-retry" @click="exportAssessment">重新导出</button></div>
    <div v-if="subjectError" class="learning-error" role="alert"><span>学科加载失败。</span><button type="button" class="learning-button is-outline" data-testid="records-subject-retry" @click="loadSubjects">重试学科</button></div>
    <div v-if="loadError" class="learning-error" role="alert"><span>学习记录加载失败。</span><button type="button" class="learning-button is-outline" data-testid="records-retry" @click="load">重新加载</button></div>
    <SkeletonList v-else-if="loading" role="status" variant="row" :rows="6" />

    <template v-else-if="activeTab === 'questions'">
      <EmptyState v-if="!filtered.length" :title="hasFilter ? '暂无匹配的答题记录' : '暂无答题记录'"><template #action><button v-if="hasFilter" type="button" class="learning-button is-outline" @click="resetFilters">清除筛选</button><RouterLink v-else to="/subjects" class="learning-button">开始学习<ArrowRight :size="16" aria-hidden="true" /></RouterLink></template></EmptyState>
      <div v-else class="history-table-wrap learning-panel">
        <table class="history-table">
          <caption class="history-sr-only">按套题汇总的作答记录</caption>
          <thead><tr><th scope="col" :aria-sort="sort === 'name' ? descending ? 'descending' : 'ascending' : 'none'"><button type="button" @click="sortBy('name')">套题名称<ArrowDownUp :size="13" aria-hidden="true" /></button></th><th scope="col" :aria-sort="sort === 'count' ? descending ? 'descending' : 'ascending' : 'none'"><button type="button" @click="sortBy('count')">作答次数<ArrowDownUp :size="13" aria-hidden="true" /></button></th><th scope="col" :aria-sort="sort === 'accuracy' ? descending ? 'descending' : 'ascending' : 'none'"><button type="button" @click="sortBy('accuracy')">正确率<ArrowDownUp :size="13" aria-hidden="true" /></button></th><th scope="col">操作</th></tr></thead>
          <tbody><tr v-for="group in visibleGroups" :key="group.taskId ?? 'none'" :data-group-id="group.taskId ?? 'none'">
            <td><div class="history-set-name"><span class="history-set-icon"><Shuffle v-if="group.taskId === null" :size="21" aria-hidden="true" /><FileStack v-else :size="21" aria-hidden="true" /></span><RouterLink :to="destination(group)">{{ nameOf(group) }}</RouterLink></div></td>
            <td>{{ group.recordCount }} <small>次</small></td><td><strong>{{ accuracy(group) }}%</strong><small class="history-correct-count">答对 {{ group.correctCount }} 次</small></td>
            <td><RouterLink :to="destination(group)" class="learning-button is-outline" data-testid="record-set-open" :aria-label="`查看记录：${nameOf(group)}`">查看记录<ArrowRight :size="14" aria-hidden="true" /></RouterLink></td>
          </tr></tbody>
        </table>
      </div>
      <LearningPagination v-if="!loading && !loadError" v-model:page="page" :total="filtered.length" :size="size" unit="组" />
    </template>

    <template v-else>
      <EmptyState v-if="!filteredResources.length" :title="hasFilter ? '暂无匹配的讲义阅读记录' : '暂无讲义阅读记录'"><template #action><button v-if="hasFilter" type="button" class="learning-button is-outline" @click="resetFilters">清除筛选</button><RouterLink v-else to="/subjects" class="learning-button">前往学科中心<ArrowRight :size="16" aria-hidden="true" /></RouterLink></template></EmptyState>
      <div v-else class="history-table-wrap learning-panel">
        <table class="history-table">
          <caption class="history-sr-only">讲义阅读学习记录</caption>
          <thead>
            <tr>
              <th scope="col">讲义名称</th>
              <th scope="col">阅读进度</th>
              <th scope="col">累计学习</th>
              <th scope="col">最近阅读</th>
              <th scope="col">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in visibleResources" :key="item.resourceId" :data-resource-id="item.resourceId">
              <td>
                <div class="history-set-name">
                  <span class="history-set-icon is-resource"><BookOpen :size="20" aria-hidden="true" /></span>
                  <div class="resource-name-copy">
                    <RouterLink :to="`/subjects/${item.subjectId}/resources/${item.resourceId}`">{{ item.title }}</RouterLink>
                    <small v-if="item.subjectName" class="resource-subject-tag">{{ item.subjectName }}</small>
                  </div>
                </div>
              </td>
              <td>
                <span v-if="item.totalBlocks > 0">{{ item.maxBlockSort }} / {{ item.totalBlocks }} <small>板块</small></span>
                <span v-else>已阅读</span>
              </td>
              <td>
                <strong>{{ formatReadDuration(item.totalReadSeconds) }}</strong>
                <small class="history-correct-count">共 {{ item.readDays }} 天</small>
              </td>
              <td class="resource-last-time">{{ formatDateTime(item.lastReadAt) }}</td>
              <td>
                <RouterLink
                  :to="`/subjects/${item.subjectId}/resources/${item.resourceId}`"
                  class="learning-button is-outline"
                  data-testid="record-resource-open"
                  :aria-label="`继续阅读：${item.title}`"
                >
                  继续阅读<ArrowRight :size="14" aria-hidden="true" />
                </RouterLink>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <LearningPagination v-if="!loading && !loadError" v-model:page="page" :total="filteredResources.length" :size="size" unit="份" />
    </template>
  </div>
</template>

<style scoped>
.records-tabs {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px;
  margin-bottom: 16px;
  border: 1px solid var(--border-200);
  border-radius: 10px;
  background: var(--surface-raised);
}

.records-tab {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 34px;
  padding: 0 14px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--text-500);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color 140ms ease, color 140ms ease, box-shadow 140ms ease;
}

.records-tab:hover {
  color: var(--text-900);
}

.records-tab.is-active {
  background: var(--bg-surface);
  color: var(--text-900);
  font-weight: 600;
  box-shadow: var(--shadow-card);
}

.records-tab-count {
  font-size: 11.5px;
  color: var(--text-500);
  font-variant-numeric: tabular-nums;
}

.history-set-icon.is-resource {
  color: var(--jade-600);
  background: var(--jade-50, var(--primary-50));
}

.resource-name-copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.resource-subject-tag {
  font-size: 12px;
  color: var(--text-500);
}

.resource-last-time {
  font-size: 12.5px;
  color: var(--text-500);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>
