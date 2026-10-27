<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { ArrowRight, BookOpen, ChevronDown, ChevronUp, Play, Search } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import { getSubjects, type SubjectVO } from '@/api/subject'
import EmptyState from '@/components/EmptyState.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import '@/styles/revision-workspace.css'
import type { WrongQuestionVO, WrongSetGroupVO } from '@/types/api'

const loading = ref(true)
const groupError = ref(false)
const subjectError = ref(false)
const groups = ref<Record<0 | 1, WrongSetGroupVO[]>>({ 0: [], 1: [] })
const subjects = ref<SubjectVO[]>([])
const resolved = ref<0 | 1>(0)
const subjectId = ref<number | ''>('')
const keyword = ref('')
const openKeys = ref(new Set<string>())
interface Preview { loading: boolean; error: boolean; records: WrongQuestionVO[] }
const previews = ref<Record<string, Preview>>({})
let version = 0
const keyOf = (group: WrongSetGroupVO) => String(group.taskId ?? 'none')
const nameOf = (group: WrongSetGroupVO) => group.name ?? '散题（未归入套题）'
const counts = computed(() => ({ 0: groups.value[0].reduce((sum, g) => sum + g.wrongCount, 0), 1: groups.value[1].reduce((sum, g) => sum + g.wrongCount, 0) }))
const visibleGroups = computed(() => groups.value[resolved.value].filter(g => nameOf(g).toLocaleLowerCase().includes(keyword.value.trim().toLocaleLowerCase())))
const destination = (group: WrongSetGroupVO, questionId?: number) => ({ path: `/study/wrong-book/set/${group.taskId ?? 'none'}`, query: { name: nameOf(group), resolved: String(resolved.value), ...(questionId ? { questionId: String(questionId), sort: 'recent' } : {}), ...(subjectId.value ? { subjectId: String(subjectId.value) } : {}) } })

async function loadSubjects() {
  subjectError.value = false
  try { subjects.value = (await getSubjects()).filter(s => s.status === 1) }
  catch { subjectError.value = true }
}
async function loadPreview(group: WrongSetGroupVO) {
  const requestVersion = version
  const key = keyOf(group)
  previews.value[key] = { loading: true, error: false, records: [] }
  try {
    const data = await studyApi.getWrongQuestions({ page: 1, size: 5, resolved: resolved.value, taskId: group.taskId ?? undefined, ungrouped: group.taskId === null, subjectId: subjectId.value || undefined, sort: 'recent' })
    if (requestVersion === version) previews.value[key] = { loading: false, error: false, records: data.records }
  } catch { if (requestVersion === version) previews.value[key] = { loading: false, error: true, records: [] } }
}
async function load() {
  const requestVersion = ++version
  loading.value = true
  groupError.value = false
  previews.value = {}
  openKeys.value = new Set()
  try {
    const [pending, completed] = await Promise.all([studyApi.getWrongSets({ resolved: 0, subjectId: subjectId.value || undefined }), studyApi.getWrongSets({ resolved: 1, subjectId: subjectId.value || undefined })])
    if (requestVersion !== version) return
    groups.value = { 0: pending, 1: completed }
    const initial = visibleGroups.value.slice(0, 2)
    openKeys.value = new Set(initial.map(keyOf))
    initial.forEach(group => { void loadPreview(group) })
  } catch { if (requestVersion === version) groupError.value = true }
  finally { if (requestVersion === version) loading.value = false }
}
function toggle(group: WrongSetGroupVO) {
  const key = keyOf(group)
  const keys = new Set(openKeys.value)
  if (keys.has(key)) keys.delete(key)
  else { keys.add(key); if (!previews.value[key]) void loadPreview(group) }
  openKeys.value = keys
}
watch([resolved, subjectId], load)
onMounted(() => { void load(); void loadSubjects() })
</script>

<template>
  <div class="learning-page revision-surface wrong-book-page" data-testid="wrong-book-page" :data-state="loading ? 'loading' : groupError ? 'error' : subjectError ? 'partial' : visibleGroups.length ? 'ready' : 'empty'">
    <LearningPageHeader title="错题本" />
    <div class="wrong-book-heading" data-testid="wrong-book-heading">
      <div class="revision-tabs" role="group" aria-label="错题状态">
        <button type="button" :aria-pressed="resolved === 0" data-testid="wrong-status-pending" @click="resolved = 0">待攻克<span>{{ loading || groupError ? '—' : counts[0] }}</span></button>
        <button type="button" :aria-pressed="resolved === 1" data-testid="wrong-status-resolved" @click="resolved = 1">已解决<span>{{ loading || groupError ? '—' : counts[1] }}</span></button>
      </div>
      <RouterLink to="/study/review" class="learning-button" data-testid="wrong-start-review"><Play :size="16" aria-hidden="true" />开始复习<ArrowRight :size="16" aria-hidden="true" /></RouterLink>
    </div>
    <div class="revision-toolbar">
      <label class="revision-select">
        <span class="visually-hidden">学科</span>
        <select v-model="subjectId" aria-label="学科" :disabled="subjectError">
          <option value="">全部学科</option><option v-for="subject in subjects" :key="subject.id" :value="subject.id">{{ subject.name }}</option>
        </select>
      </label>
      <label class="learning-field"><Search :size="18" aria-hidden="true" /><input v-model="keyword" type="search" aria-label="搜索套题名称" placeholder="搜索套题" /></label>
    </div>
    <div v-if="subjectError" class="learning-error" role="alert"><span>学科筛选加载失败。</span><button type="button" class="learning-button is-outline" @click="loadSubjects">重试筛选</button></div>
    <div v-if="groupError" class="learning-error" role="alert"><span>错题加载失败。</span><button type="button" class="learning-button is-outline" data-testid="wrong-book-retry" @click="load">重新加载</button></div>
    <SkeletonList v-else-if="loading" role="status" variant="row" :rows="4" />
    <EmptyState v-else-if="!visibleGroups.length" :title="keyword ? '未找到套题' : resolved === 0 ? '暂无待攻克错题' : '暂无已解决错题'">
      <template #action><button v-if="keyword" type="button" class="learning-button is-outline" @click="keyword = ''">清除搜索</button><RouterLink v-else to="/subjects" class="learning-button">浏览学科<ArrowRight :size="16" aria-hidden="true" /></RouterLink></template>
    </EmptyState>
    <div v-else class="wrong-groups">
      <section v-for="group in visibleGroups" :key="keyOf(group)" class="wrong-group learning-panel" :data-group-id="keyOf(group)">
        <button type="button" class="wrong-group-heading" :aria-expanded="openKeys.has(keyOf(group))" :aria-controls="`wrong-group-${keyOf(group)}`" data-testid="wrong-group-toggle" @click="toggle(group)">
          <BookOpen :size="21" class="wrong-group-icon" aria-hidden="true" />
          <strong class="wrong-group-name">{{ nameOf(group) }}</strong>
          <span class="wrong-group-count">{{ group.wrongCount }} 题</span>
          <ChevronUp v-if="openKeys.has(keyOf(group))" :size="18" aria-hidden="true" /><ChevronDown v-else :size="18" aria-hidden="true" />
        </button>
        <div v-if="openKeys.has(keyOf(group))" :id="`wrong-group-${keyOf(group)}`">
          <SkeletonList v-if="previews[keyOf(group)]?.loading" role="status" variant="row" :rows="3" class="wrong-preview-loading" />
          <div v-else-if="previews[keyOf(group)]?.error" class="learning-error wrong-preview-loading" role="alert"><span>预览加载失败。</span><button type="button" class="learning-button is-outline" data-testid="wrong-preview-retry" @click="loadPreview(group)">重试预览</button></div>
          <div v-else class="wrong-preview-table-wrap">
            <table class="wrong-preview-table">
              <caption class="visually-hidden">{{ nameOf(group) }}：{{ resolved ? '已解决' : '待攻克' }}错题</caption>
              <thead><tr><th scope="col">题目</th><th scope="col">分类</th><th scope="col">最近出错</th><th scope="col">操作</th></tr></thead>
              <tbody>
                <tr v-for="item in previews[keyOf(group)]?.records || []" :key="item.id" :data-question-id="item.questionId">
                  <td class="wrong-preview-content">{{ item.content }}</td><td>{{ item.categoryName }}</td>
                  <td><time :datetime="item.lastWrongAt">{{ item.lastWrongAt.slice(0, 10) }}</time></td>
                  <td><RouterLink :to="destination(group, item.questionId)" class="learning-text-link" :aria-label="`查看错题：${item.content}`" data-testid="wrong-question-view">查看<ArrowRight :size="13" aria-hidden="true" /></RouterLink></td>
                </tr>
                <tr v-if="!previews[keyOf(group)]?.records.length"><td colspan="4">暂无错题</td></tr>
              </tbody>
            </table>
          </div>
          <RouterLink v-if="group.wrongCount > 5" :to="destination(group)" class="wrong-group-more">查看全部 {{ group.wrongCount }} 题<ArrowRight :size="15" aria-hidden="true" /></RouterLink>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.wrong-book-heading { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 12px 16px; margin-bottom: 20px; border-bottom: 1px solid var(--border-200); }
.wrong-book-heading .revision-tabs { margin: 0; border-bottom: 0; }
.wrong-book-heading > .learning-button { transform: translateY(-6px); }
.wrong-groups { display: grid; grid-template-columns: minmax(0, 1fr); gap: 18px; }
.wrong-group { min-width: 0; overflow: clip; }
.wrong-group-heading { display: flex; align-items: center; gap: 16px; width: 100%; padding: 20px 24px; color: var(--text-700); background: var(--bg-page); text-align: left; }
.wrong-group-heading:focus-visible { outline-offset: -3px; }
.wrong-group-icon { flex-shrink: 0; color: var(--primary-700); }
.wrong-group-name { flex: 1; min-width: 0; color: var(--text-900); font: 700 18px/1.6 var(--font-display); overflow-wrap: anywhere; }
.wrong-group-count { color: var(--text-500); font-size: 13px; font-variant-numeric: tabular-nums; white-space: nowrap; }
.wrong-preview-table-wrap { overflow-x: auto; }
.wrong-preview-table { width: 100%; border-collapse: collapse; font-size: 13px; text-align: left; }
.wrong-preview-table :is(td, th) { padding: 12px 20px; border-bottom: 1px solid var(--border-200); font-weight: 400; vertical-align: middle; }
.wrong-preview-table th { color: var(--text-500); font-size: 12px; white-space: nowrap; }
.wrong-preview-table td { color: var(--text-700); }
.wrong-preview-table td:nth-child(2) { overflow-wrap: anywhere; }
.wrong-preview-table td:nth-child(3), .wrong-preview-table td:last-child { white-space: nowrap; }
.wrong-preview-table .learning-text-link { color: var(--primary-700); font-size: 12px; }
.wrong-preview-content { width: 56%; min-width: 210px; line-height: 1.9; }
.wrong-group-more { display: flex; align-items: center; justify-content: center; gap: 10px; padding: 13px; color: var(--primary-700); font-size: 12px; text-decoration: none; }
.wrong-group-more:hover { background: var(--primary-50); }
.wrong-preview-loading { padding: 20px; margin: 0; }
.visually-hidden { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; }
@media (max-width: 1180px) { .wrong-preview-table :is(td, th) { padding-inline: 12px; } }
@media (max-width: 760px) { .wrong-group-heading { gap: 10px; padding: 16px; } .wrong-group-name { font-size: 16px; } }
</style>
