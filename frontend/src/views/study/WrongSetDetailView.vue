<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowLeft, CircleCheck, Play, Trash2 } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import { getQuestionDetail } from '@/api/question'
import AppPagination from '@/components/AppPagination.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import MarkdownStream from '@/components/MarkdownStream.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import { usePracticeStore } from '@/stores/practice'
import type { QuestionDetailVO, QuestionType, WrongQuestionVO } from '@/types/api'
import '@/styles/revision-workspace.css'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()
const ungrouped = computed(() => route.params.taskId === 'none')
const taskId = computed(() => ungrouped.value ? undefined : Number(route.params.taskId))
const subjectId = computed(() => {
  const id = Number(route.params.subjectId || route.query.subjectId)
  return Number.isInteger(id) && id > 0 ? id : undefined
})
const title = computed(() => typeof route.query.name === 'string' ? route.query.name : ungrouped.value ? '散题（未归入套题）' : '套题错题')
const backTo = computed(() => route.params.subjectId ? `/subjects/${subjectId.value}/wrong-book` : '/study/wrong-book')
const loading = ref(true)
const loadError = ref(false)
const summaryError = ref(false)
const operationError = ref('')
const records = ref<WrongQuestionVO[]>([])
const total = ref(0)
const page = ref(1)
const size = 5
const resolved = ref<0 | 1>(route.query.resolved === '1' ? 1 : 0)
const sort = ref<'recent' | 'most'>(route.query.sort === 'recent' ? 'recent' : 'most')
const typeFilter = ref<QuestionType | ''>('')
const busyId = ref<number | null>(null)
const summary = ref<{ pending: number; complete: number } | null>(null)
interface DetailState { loading: boolean; error: boolean; data: QuestionDetailVO | null }
const details = ref<Record<number, DetailState>>({})
let version = 0
const visibleRecords = computed(() => records.value.filter(item => !typeFilter.value || item.type === typeFilter.value))
const completedPercent = computed(() => {
  const s = summary.value
  return s && s.pending + s.complete ? Math.round(s.complete / (s.pending + s.complete) * 100) : 0
})
const categories = computed(() => {
  const counts = new Map<string, number>()
  records.value.forEach(item => counts.set(item.categoryName, (counts.get(item.categoryName) ?? 0) + 1))
  return [...counts].sort((a, b) => b[1] - a[1])
})
const answerText = (value: string | null) => value === 'T' ? '正确' : value === 'F' ? '错误' : value || '暂无参考答案'
const correctOption = (answer: string | null, label: string) => (answer ?? '').split(',').map(v => v.trim()).includes(label)
function changeStatus(value: 0 | 1) { page.value = 1; resolved.value = value; typeFilter.value = '' }
async function loadDetail(item: WrongQuestionVO, requestVersion = version) {
  details.value[item.questionId] = { loading: true, error: false, data: null }
  try {
    const data = await getQuestionDetail(item.questionId, 'view')
    if (version === requestVersion) details.value[item.questionId] = { loading: false, error: false, data }
  } catch { if (version === requestVersion) details.value[item.questionId] = { loading: false, error: true, data: null } }
}
async function load() {
  const requestVersion = ++version
  const detailJobs: Promise<void>[] = []
  loading.value = true
  loadError.value = false
  summaryError.value = false
  details.value = {}
  if (!ungrouped.value && (!Number.isInteger(taskId.value) || (taskId.value ?? 0) <= 0)) { loadError.value = true; loading.value = false; return }
  const [list, pending, complete] = await Promise.allSettled([
    studyApi.getWrongQuestions({ page: page.value, size, sort: sort.value, resolved: resolved.value, taskId: taskId.value, ungrouped: ungrouped.value, subjectId: subjectId.value }),
    studyApi.getWrongSets({ resolved: 0, subjectId: subjectId.value }),
    studyApi.getWrongSets({ resolved: 1, subjectId: subjectId.value }),
  ])
  if (requestVersion !== version) return
  if (list.status === 'fulfilled') {
    records.value = list.value.records
    total.value = list.value.total
    records.value.forEach(item => { detailJobs.push(loadDetail(item, requestVersion)) })
  } else { loadError.value = true }
  if (pending.status === 'fulfilled' && complete.status === 'fulfilled') {
    const id = taskId.value ?? null
    summary.value = { pending: pending.value.find(g => g.taskId === id)?.wrongCount ?? 0, complete: complete.value.find(g => g.taskId === id)?.wrongCount ?? 0 }
  } else { summary.value = null; summaryError.value = true }
  loading.value = false
  await Promise.all(detailJobs)
  if (requestVersion === version && typeof route.query.questionId === 'string') {
    await nextTick()
    const card = document.getElementById(`wrong-question-${route.query.questionId}`)
    card?.focus({ preventScroll: true })
    card?.scrollIntoView({ block: 'start', behavior: 'auto' })
  }
}
watch([() => route.params.taskId, () => route.params.subjectId, () => route.query.subjectId], () => { page.value = 1; typeFilter.value = ''; resolved.value = route.query.resolved === '1' ? 1 : 0 })
watch([page, resolved, sort, taskId, subjectId], load, { immediate: true })
async function redo(item: WrongQuestionVO) {
  if (busyId.value !== null) return
  busyId.value = item.questionId
  operationError.value = ''
  try { await practiceStore.startSingle(item.questionId, '错题重做'); await router.push('/practice') }
  catch { operationError.value = '开始练习失败，当前错题已保留，请重试。' }
  finally { busyId.value = null }
}
async function remove(item: WrongQuestionVO) {
  if (busyId.value !== null) return
  busyId.value = item.questionId
  operationError.value = ''
  try {
    await studyApi.removeWrongQuestion(item.questionId)
    ElMessage.success('已移出错题本')
    if (records.value.length === 1 && page.value > 1) page.value -= 1
    else await load()
  } catch { operationError.value = '移出错题本失败，题目已保留，请重试。' }
  finally { busyId.value = null }
}
</script>

<template>
  <div class="learning-page revision-surface wrong-set-page" data-testid="wrong-set-page" :data-state="loading ? 'loading' : loadError ? 'error' : summaryError ? 'partial' : visibleRecords.length ? 'ready' : 'empty'">
    <LearningPageHeader :title="title" show-title>
      <template #breadcrumb><RouterLink :to="backTo" class="learning-text-link" aria-label="返回错题本"><ArrowLeft :size="15" aria-hidden="true" />错题本</RouterLink></template>
    </LearningPageHeader>
    <div v-if="operationError" class="learning-error" role="alert">{{ operationError }}</div>
    <div class="revision-toolbar wrong-set-toolbar">
      <div class="wrong-set-status" role="group" aria-label="错题状态">
        <button type="button" :aria-pressed="resolved === 0" data-testid="set-status-pending" @click="changeStatus(0)">待攻克 <span v-if="summary">{{ summary.pending }}</span></button>
        <button type="button" :aria-pressed="resolved === 1" data-testid="set-status-resolved" @click="changeStatus(1)">已解决 <span v-if="summary">{{ summary.complete }}</span></button>
      </div>
      <div class="wrong-set-filters">
        <label class="revision-select">本页题型<select v-model="typeFilter" aria-label="本页题型"><option value="">全部题型</option><option value="SINGLE">单选题</option><option value="MULTIPLE">多选题</option><option value="JUDGE">判断题</option><option value="ESSAY">大题</option></select></label>
        <label class="revision-select">排序<select v-model="sort" aria-label="错题排序" @change="page = 1"><option value="most">错误次数</option><option value="recent">最近出错</option></select></label>
      </div>
    </div>
    <details class="wrong-set-overview" :open="summaryError" data-testid="wrong-set-stats">
      <summary>套题统计<span v-if="summaryError"> · 加载失败</span></summary>
      <div v-if="summaryError" class="learning-error" role="alert"><span>统计加载失败。</span><button type="button" class="learning-button is-outline" @click="load">重试统计</button></div>
      <div v-else class="wrong-set-overview-body">
        <div class="wrong-set-metrics">
          <div><strong>{{ summary ? summary.pending + summary.complete : '—' }}</strong><span>总数</span></div>
          <div><strong>{{ summary?.pending ?? '—' }}</strong><span>待攻克</span></div>
          <div><strong>{{ summary?.complete ?? '—' }}</strong><span>已解决</span></div>
        </div>
        <div class="revision-ring" :style="{ '--revision-progress': `${completedPercent}%` }" role="img" :aria-label="summary ? `已解决 ${completedPercent}%` : '解决情况暂不可用'"><div><strong>{{ summary ? `${completedPercent}%` : '—' }}</strong><small>已解决</small></div></div>
        <section class="wrong-set-categories" aria-label="本页分类">
          <h2>本页分类</h2><ul><li v-for="[name, count] in categories" :key="name"><span>{{ name }}</span><strong>{{ count }} 题</strong></li></ul>
          <p v-if="!categories.length">暂无分类</p>
        </section>
      </div>
    </details>
    <div v-if="loadError" class="learning-error" role="alert"><span>错题加载失败。</span><button type="button" class="learning-button is-outline" data-testid="wrong-set-retry" @click="load">重新加载</button></div>
    <SkeletonList v-else-if="loading" role="status" variant="card" :rows="3" />
    <EmptyState v-else-if="!records.length" :title="resolved ? '暂无已解决错题' : '暂无待攻克错题'" />
    <template v-else>
      <div class="revision-question-list">
        <article v-for="item in visibleRecords" :key="item.id" :id="`wrong-question-${item.questionId}`" tabindex="-1" class="revision-question learning-panel" :data-question-id="item.questionId">
          <header class="revision-question-head">
            <div class="revision-question-badges"><QuestionTypeBadge :type="item.type" /><span>{{ item.categoryName }}</span></div>
            <span>错误 <strong class="wrong-frequency">{{ item.wrongCount }}</strong> 次 · <time :datetime="item.lastWrongAt">{{ item.lastWrongAt.slice(0, 10) }}</time></span>
          </header>
          <p v-if="!details[item.questionId]?.data" class="revision-question-content">{{ item.content }}</p>
          <SkeletonList v-if="details[item.questionId]?.loading" role="status" variant="row" :rows="1" />
          <div v-else-if="details[item.questionId]?.error" class="learning-error" role="alert"><span>答案加载失败。</span><button type="button" class="learning-button is-outline" data-testid="wrong-answer-retry" @click="loadDetail(item)">重试答案</button></div>
          <template v-else-if="details[item.questionId]?.data">
            <MarkdownStream :text="details[item.questionId].data!.content" class="revision-question-content" />
            <ul v-if="details[item.questionId].data!.options?.length" class="revision-read-options">
              <li v-for="option in details[item.questionId].data!.options" :key="option.label" :class="{ 'is-answer': correctOption(details[item.questionId].data!.answer, option.label) }">
                <strong>{{ option.label }}</strong><span>{{ option.content }}</span><CircleCheck v-if="correctOption(details[item.questionId].data!.answer, option.label)" :size="15" aria-label="正确选项" />
              </li>
            </ul>
            <div class="revision-answer-strip"><div><small>正确答案</small><strong>{{ answerText(details[item.questionId].data!.referenceAnswer || details[item.questionId].data!.answer) }}</strong></div></div>
            <div class="revision-question-footer">
              <details class="revision-analysis"><summary>解析</summary><div class="revision-analysis-body"><MarkdownStream :text="details[item.questionId].data!.analysis || '暂无解析'" /></div></details>
              <div class="wrong-question-actions">
                <button type="button" class="revision-remove" :disabled="busyId !== null" data-testid="wrong-remove" @click="remove(item)"><Trash2 :size="15" aria-hidden="true" />移出错题本</button>
                <button type="button" class="learning-button is-outline" :disabled="busyId !== null" data-testid="wrong-redo" @click="redo(item)"><Play :size="13" aria-hidden="true" />重做</button>
              </div>
            </div>
          </template>
        </article>
      </div>
      <EmptyState v-if="!visibleRecords.length" title="本页无匹配题型">
        <template #action><button type="button" class="learning-button is-outline" @click="typeFilter = ''">全部题型</button></template>
      </EmptyState>
      <footer class="revision-pagination"><AppPagination v-model:page="page" :total="total" :size="size" /></footer>
    </template>
  </div>
</template>

<style scoped>
.wrong-set-page { max-width: 1120px; }
.wrong-set-toolbar { align-items: center; }
.wrong-set-status { display: flex; flex-wrap: wrap; gap: 6px; }
.wrong-set-status button { display: inline-flex; align-items: center; gap: 10px; padding: 10px 16px; border-radius: 6px; color: var(--text-500); background: var(--bg-page); font-size: 13px; }
.wrong-set-status button[aria-pressed='true'] { color: var(--primary-700); background: var(--primary-100); font-weight: 600; }
.wrong-set-status span { font-variant-numeric: tabular-nums; }
.wrong-set-filters { display: flex; align-items: center; flex-wrap: wrap; gap: 18px; }
.wrong-set-filters select { min-width: 110px; }
.wrong-set-overview { margin: -8px 0 22px; color: var(--text-500); font-size: 12px; }
.wrong-set-overview > summary { width: fit-content; padding-block: 6px; cursor: pointer; }
.wrong-set-overview-body { display: grid; grid-template-columns: minmax(0, 1fr) 112px minmax(0, 1fr); align-items: center; gap: 32px; margin-top: 12px; padding: 20px; border: 1px solid var(--border-200); border-radius: 8px; }
.wrong-set-metrics { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); }
.wrong-set-metrics > div { display: flex; flex-direction: column; align-items: center; gap: 6px; border-right: 1px solid var(--border-200); }
.wrong-set-metrics > div:last-child { border: 0; }
.wrong-set-metrics strong { color: var(--text-900); font: 600 26px var(--font-display); }
.wrong-set-metrics span { font-size: 12px; color: var(--text-500); }
.wrong-set-categories h2 { font-size: 13px; }
.wrong-set-categories ul { display: grid; gap: 10px; list-style: none; margin-top: 12px; }
.wrong-set-categories li { display: flex; justify-content: space-between; gap: 10px; font-size: 12px; }
.wrong-set-categories strong { font-weight: 400; }
.wrong-frequency { color: var(--danger-600); }
.revision-question-head { font-size: 12px; }
.revision-question-badges :deep(.type-badge[class]) { height: auto; padding: 0; color: var(--primary-700); background: transparent; border-radius: 0; font-size: 12px; line-height: inherit; }
.wrong-question-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 16px; margin-left: auto; }
.revision-pagination { justify-content: flex-end; }
@media (max-width: 880px) { .wrong-set-overview-body { grid-template-columns: minmax(0, 1fr) 112px; gap: 24px; } .wrong-set-categories { grid-column: 1 / -1; } }
</style>
