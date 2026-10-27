<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Check, ChevronDown, CircleHelp, Play, RotateCcw, X } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import { getQuestionDetail } from '@/api/question'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import LearningPagination from '@/components/LearningPagination.vue'
import EmptyState from '@/components/EmptyState.vue'
import MarkdownStream from '@/components/MarkdownStream.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import { usePracticeStore } from '@/stores/practice'
import { humanDuration } from '@/utils/format'
import type { QuestionDetailVO, QuestionType, StudyRecordVO } from '@/types/api'
import '@/styles/study-history.css'

const route = useRoute()
const router = useRouter()
const practice = usePracticeStore()
const ungrouped = computed(() => route.params.taskId === 'none')
const taskId = computed(() => ungrouped.value ? undefined : Number(route.params.taskId))
const subjectId = computed(() => { const id = Number(route.params.subjectId || route.query.subjectId); return Number.isInteger(id) && id > 0 ? id : undefined })
const title = computed(() => typeof route.query.name === 'string' ? route.query.name : ungrouped.value ? '散题（未归入套题）' : '套题学习记录')
const backTo = computed(() => route.params.subjectId ? `/subjects/${subjectId.value}/records` : '/study/records')
const loading = ref(true)
const loadError = ref(false)
const operationError = ref('')
const records = ref<StudyRecordVO[]>([])
const total = ref(0)
const page = ref(1)
const size = 10
const filter = ref<'all' | 'correct' | 'wrong' | 'pending'>('all')
const type = ref<QuestionType | ''>('')
const busy = ref(false)
const expanded = ref(new Set<number>())
interface DetailState { loading: boolean; error: boolean; data: QuestionDetailVO | null }
const details = ref<Record<number, DetailState>>({})
let version = 0
const stateOf = (record: StudyRecordVO) => record.correct === null ? 'pending' : record.correct ? 'correct' : 'wrong'
const labelOf = (record: StudyRecordVO) => record.correct === null ? '待自评' : record.correct ? '回答正确' : '回答错误'
const answerText = (value: string | null) => value === 'T' ? '正确' : value === 'F' ? '错误' : value || '—'
const tabs = computed(() => [
  { value: 'all' as const, label: '全部', count: records.value.length },
  { value: 'correct' as const, label: '正确', count: records.value.filter(record => record.correct === true).length },
  { value: 'wrong' as const, label: '错误', count: records.value.filter(record => record.correct === false).length },
  { value: 'pending' as const, label: '待自评', count: records.value.filter(record => record.correct === null).length },
])
const visible = computed(() => records.value.filter(record => (filter.value === 'all' || stateOf(record) === filter.value) && (!type.value || record.type === type.value)))
async function load() {
  const currentVersion = ++version
  loading.value = true
  loadError.value = false
  expanded.value = new Set()
  details.value = {}
  if (!ungrouped.value && (!Number.isInteger(taskId.value) || (taskId.value ?? 0) <= 0)) { loadError.value = true; loading.value = false; return }
  try {
    const data = await studyApi.getRecords(page.value, size, { taskId: taskId.value, ungrouped: ungrouped.value, subjectId: subjectId.value })
    if (version === currentVersion) { records.value = data.records; total.value = data.total }
  } catch { if (version === currentVersion) loadError.value = true }
  finally { if (version === currentVersion) loading.value = false }
}
async function loadDetail(record: StudyRecordVO) {
  const currentVersion = version
  details.value[record.questionId] = { loading: true, error: false, data: null }
  try { const data = await getQuestionDetail(record.questionId, 'view'); if (version === currentVersion) details.value[record.questionId] = { loading: false, error: false, data } }
  catch { if (version === currentVersion) details.value[record.questionId] = { loading: false, error: true, data: null } }
}
function toggle(record: StudyRecordVO) {
  const next = new Set(expanded.value)
  if (next.has(record.id)) next.delete(record.id)
  else { next.add(record.id); if (!details.value[record.questionId]) void loadDetail(record) }
  expanded.value = next
}
async function redo(record?: StudyRecordVO) {
  if (busy.value) return
  busy.value = true
  operationError.value = ''
  try {
    if (record) await practice.startSingle(record.questionId, '学习记录重做')
    else if (taskId.value) await practice.startSet(taskId.value, title.value, subjectId.value)
    else return
    await router.push('/practice')
  } catch { operationError.value = '开始练习失败，请重试。' }
  finally { busy.value = false }
}
watch([taskId, subjectId], () => { page.value = 1; filter.value = 'all'; type.value = '' })
watch(page, () => { filter.value = 'all'; type.value = '' })
watch([page, taskId, subjectId], load, { immediate: true })
</script>

<template>
  <div class="learning-page history-surface record-set-page" data-testid="record-set-page" :data-state="loading ? 'loading' : loadError ? 'error' : visible.length ? 'ready' : 'empty'">
    <LearningPageHeader :title="title" show-title>
      <template #breadcrumb><RouterLink :to="backTo" class="learning-text-link" aria-label="返回学习记录"><ArrowLeft :size="15" aria-hidden="true" />学习记录</RouterLink></template>
      <template v-if="!ungrouped" #actions><button type="button" class="learning-button" :disabled="busy || loading || loadError" data-testid="record-set-redo" @click="redo()"><RotateCcw :size="16" aria-hidden="true" />{{ busy ? '准备中…' : '再练一次' }}</button></template>
    </LearningPageHeader>
    <div v-if="operationError" class="learning-error" role="alert">{{ operationError }}</div>
    <div class="history-record-toolbar">
      <div class="history-status-tabs" role="group" aria-label="本页作答状态"><span>本页</span><button v-for="tab in tabs" :key="tab.value" type="button" :aria-pressed="filter === tab.value" :data-filter="tab.value" data-testid="record-status" @click="filter = tab.value">{{ tab.label }}<span>{{ loading || loadError ? '—' : tab.count }}</span></button></div>
      <label class="history-select">本页题型<select v-model="type" aria-label="本页题型"><option value="">全部题型</option><option value="SINGLE">单选题</option><option value="MULTIPLE">多选题</option><option value="JUDGE">判断题</option><option value="ESSAY">大题</option></select></label>
    </div>
    <div v-if="loadError" class="learning-error" role="alert"><span>作答记录加载失败。</span><button type="button" class="learning-button is-outline" data-testid="record-set-retry" @click="load">重新加载</button></div>
    <SkeletonList v-else-if="loading" role="status" variant="card" :rows="3" />
    <EmptyState v-else-if="!records.length" title="暂无作答记录" />
    <template v-else>
      <div class="history-record-list">
        <article v-for="record in visible" :key="record.id" class="history-record learning-panel" :data-record-id="record.id" :data-question-id="record.questionId">
          <header class="history-record-head"><div class="history-record-type"><QuestionTypeBadge :type="record.type" /><time :datetime="record.createdAt">{{ record.createdAt.replace('T', ' ') }}</time></div><span class="history-result" :class="`is-${stateOf(record)}`"><CircleHelp v-if="record.correct === null" :size="15" aria-hidden="true" /><Check v-else-if="record.correct" :size="15" aria-hidden="true" /><X v-else :size="15" aria-hidden="true" />{{ labelOf(record) }}</span></header>
          <MarkdownStream :text="record.content" class="history-record-content" />
          <dl class="history-record-answer"><div><dt>我的作答</dt><dd>{{ answerText(record.userAnswer) }}</dd></div><div><dt>用时</dt><dd>{{ humanDuration(record.timeSpent) }}</dd></div></dl>
          <footer class="history-record-actions"><button type="button" class="learning-text-link" :aria-expanded="expanded.has(record.id)" :aria-controls="`record-detail-${record.id}`" data-testid="record-detail-toggle" @click="toggle(record)">{{ expanded.has(record.id) ? '收起答案解析' : '查看答案解析' }}<ChevronDown :size="15" :class="{ 'is-open': expanded.has(record.id) }" aria-hidden="true" /></button><button type="button" class="learning-button is-outline" :disabled="busy" data-testid="record-redo" @click="redo(record)"><Play :size="13" aria-hidden="true" />重做</button></footer>
          <section v-if="expanded.has(record.id)" :id="`record-detail-${record.id}`" class="history-record-detail" aria-label="答案与解析" :aria-busy="details[record.questionId]?.loading">
            <SkeletonList v-if="details[record.questionId]?.loading" role="status" variant="row" :rows="1" />
            <div v-else-if="details[record.questionId]?.error" class="learning-error" role="alert"><span>答案加载失败。</span><button type="button" class="learning-button is-outline" data-testid="record-detail-retry" @click="loadDetail(record)">重试</button></div>
            <template v-else-if="details[record.questionId]?.data">
              <ul v-if="details[record.questionId].data!.options?.length" class="history-options"><li v-for="option in details[record.questionId].data!.options" :key="option.label"><strong>{{ option.label }}.</strong><span>{{ option.content }}</span></li></ul>
              <h3>参考答案</h3><MarkdownStream :text="answerText(details[record.questionId].data!.referenceAnswer || details[record.questionId].data!.answer)" />
              <h3>解析</h3><MarkdownStream :text="details[record.questionId].data!.analysis || '暂无解析'" />
            </template>
          </section>
        </article>
      </div>
      <EmptyState v-if="!visible.length" title="本页无匹配记录"><template #action><button type="button" class="learning-button is-outline" @click="filter = 'all'; type = ''">清除筛选</button></template></EmptyState>
    </template>
    <LearningPagination v-if="!loading && !loadError" v-model:page="page" :total="total" :size="size" />
  </div>
</template>
