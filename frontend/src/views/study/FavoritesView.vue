<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowDownUp, ArrowRight, Play, Search, Star, X } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import { getQuestionDetail } from '@/api/question'
import AppPagination from '@/components/AppPagination.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import DifficultyStars from '@/components/DifficultyStars.vue'
import EmptyState from '@/components/EmptyState.vue'
import MarkdownStream from '@/components/MarkdownStream.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import { usePracticeStore } from '@/stores/practice'
import type { FavoriteItemVO, QuestionDetailVO, QuestionType } from '@/types/api'

const router = useRouter()
const practiceStore = usePracticeStore()
const loading = ref(true)
const loadError = ref(false)
const operationError = ref('')
const records = ref<FavoriteItemVO[]>([])
const total = ref(0)
const page = ref(1)
const size = 6
const totalPages = computed(() => Math.ceil(total.value / size))
const busyId = ref<number | null>(null)
const category = ref('')
const questionType = ref<QuestionType | ''>('')
const searchInput = ref('')
const keyword = ref('')
const newestFirst = ref(true)
const expandedId = ref<number | null>(null)
const detail = ref<QuestionDetailVO | null>(null)
const detailLoading = ref(false)
const detailError = ref(false)
let loadVersion = 0
let detailVersion = 0
const categories = computed(() => [...new Set(records.value.map(item => item.categoryName))])
const filtered = computed(() => records.value.filter(item =>
  (!category.value || item.categoryName === category.value) &&
  (!questionType.value || item.type === questionType.value) &&
  `${item.content} ${item.categoryName}`.toLocaleLowerCase().includes(keyword.value.toLocaleLowerCase()),
).sort((a, b) => newestFirst.value ? b.createdAt.localeCompare(a.createdAt) : a.createdAt.localeCompare(b.createdAt)))
const hasFilter = computed(() => Boolean(category.value || questionType.value || keyword.value))
function resetFilters() { category.value = ''; questionType.value = ''; searchInput.value = ''; keyword.value = '' }
function closeDetail() { detailVersion += 1; expandedId.value = null; detail.value = null; detailLoading.value = false; detailError.value = false }

async function load() {
  const version = ++loadVersion
  loading.value = true
  loadError.value = false
  closeDetail()
  try {
    const result = await studyApi.getFavorites(page.value, size)
    if (version !== loadVersion) return
    records.value = result.records
    total.value = result.total
    if (category.value && !categories.value.includes(category.value)) category.value = ''
  } catch {
    if (version === loadVersion) loadError.value = true
  } finally { if (version === loadVersion) loading.value = false }
}
watch(page, () => { resetFilters(); load() })
onMounted(load)

async function view(item: FavoriteItemVO, retry = false) {
  if (expandedId.value === item.questionId && !retry) { closeDetail(); return }
  const version = ++detailVersion
  expandedId.value = item.questionId
  detail.value = null
  detailLoading.value = true
  detailError.value = false
  try {
    const result = await getQuestionDetail(item.questionId, 'view')
    if (version === detailVersion) detail.value = result
  } catch { if (version === detailVersion) detailError.value = true }
  finally { if (version === detailVersion) detailLoading.value = false }
}
async function redo(item: FavoriteItemVO) {
  if (busyId.value !== null) return
  busyId.value = item.questionId
  operationError.value = ''
  try { await practiceStore.startSingle(item.questionId, '收藏题重做'); await router.push('/practice') }
  catch { operationError.value = '重做失败，请重试。' }
  finally { busyId.value = null }
}
async function remove(item: FavoriteItemVO) {
  if (busyId.value !== null) return
  busyId.value = item.questionId
  operationError.value = ''
  try {
    await studyApi.removeFavorite(item.questionId)
    ElMessage.success('已取消收藏')
    if (records.value.length === 1 && page.value > 1) page.value -= 1
    else await load()
  } catch { operationError.value = '取消收藏失败，请重试。' }
  finally { busyId.value = null }
}
</script>

<template>
  <div class="learning-page favorites-page" data-testid="favorites-page" :data-state="loading ? 'loading' : loadError ? 'error' : filtered.length ? 'ready' : 'empty'">
    <LearningPageHeader title="我的收藏" />
    <form class="favorites-filters" role="search" aria-label="筛选本页收藏" @submit.prevent="keyword = searchInput.trim()">
      <label class="learning-field favorites-search">
        <Search :size="19" aria-hidden="true" />
        <input v-model="searchInput" type="search" aria-label="搜索本页收藏题目" placeholder="搜索本页题目" :disabled="loading || loadError" />
      </label>
      <label class="favorites-select">
        <span class="visually-hidden">本页分类</span>
        <select v-model="category" aria-label="本页分类" :disabled="loading || loadError">
          <option value="">全部分类</option><option v-for="name in categories" :key="name" :value="name">{{ name }}</option>
        </select>
      </label>
      <label class="favorites-select">
        <span class="visually-hidden">本页题型</span>
        <select v-model="questionType" aria-label="本页题型" :disabled="loading || loadError">
          <option value="">全部题型</option><option value="SINGLE">单选题</option><option value="MULTIPLE">多选题</option><option value="JUDGE">判断题</option><option value="ESSAY">大题</option>
        </select>
      </label>

      <button type="submit" class="learning-button" :disabled="loading || loadError">搜索</button>
        <button type="button" :aria-label="newestFirst ? '收藏顺序：从新到旧，点击切换' : '收藏顺序：从旧到新，点击切换'" data-testid="favorites-sort" @click="newestFirst = !newestFirst">收藏顺序<ArrowDownUp :size="13" aria-hidden="true" /></button>
    </form>
    <div v-if="hasFilter" class="favorites-filter-result">
      <output>{{ filtered.length }} 题</output>
      <button type="button" data-testid="favorites-clear-filters" @click="resetFilters"><X :size="14" aria-hidden="true" />清除筛选</button>
    </div>
    <div v-if="operationError" class="learning-error" role="alert">{{ operationError }}</div>
    <div v-if="loadError" class="learning-error" role="alert">
      <span>收藏加载失败。</span><button type="button" class="learning-button is-outline" data-testid="favorites-retry" @click="load">重新加载</button>
    </div>
    <SkeletonList v-else-if="loading" role="status" variant="row" :rows="6" />
    <EmptyState v-else-if="!records.length" title="暂无收藏">
      <template #action><RouterLink to="/subjects" class="learning-button">浏览学科<ArrowRight :size="16" aria-hidden="true" /></RouterLink></template>
    </EmptyState>
    <template v-else>
      <div class="favorites-list-heading">
        <span>题目</span>

        <span>操作</span>
      </div>
      <ul class="favorites-list">
        <li v-for="item in filtered" :key="item.id" class="favorite-row" :data-question-id="item.questionId">
          <div class="favorite-summary">
            <div class="favorite-content">
              <div class="favorite-meta"><QuestionTypeBadge :type="item.type" /><span>{{ item.categoryName }}</span></div>
              <p>{{ item.content }}</p>
            </div>

            <div class="favorite-actions">
              <button type="button" class="learning-button is-outline" :aria-expanded="expandedId === item.questionId" :aria-controls="`favorite-detail-${item.id}`" data-testid="favorite-view" @click="view(item)">{{ expandedId === item.questionId ? '收起' : '查看题目' }}</button>
              <button type="button" class="favorite-remove" :disabled="busyId !== null" data-testid="favorite-remove" @click="remove(item)"><Star :size="18" fill="currentColor" aria-hidden="true" />{{ busyId === item.questionId ? '处理中…' : '取消收藏' }}</button>
            </div>
          </div>
          <section v-if="expandedId === item.questionId" :id="`favorite-detail-${item.id}`" class="favorite-detail" aria-label="题目详情" :aria-busy="detailLoading">
            <SkeletonList v-if="detailLoading" role="status" variant="row" :rows="2" />
            <div v-else-if="detailError" class="learning-error" role="alert"><span>题目加载失败。</span><button type="button" class="learning-button is-outline" data-testid="favorite-detail-retry" @click="view(item, true)">重试</button></div>
            <template v-else-if="detail">
              <MarkdownStream :text="detail.content" />
              <ul v-if="detail.options?.length" class="favorite-options"><li v-for="option in detail.options" :key="option.label"><strong>{{ option.label }}.</strong> {{ option.content }}</li></ul>
              <div class="favorite-answer">
                <h3>参考答案</h3><MarkdownStream :text="detail.referenceAnswer || detail.answer || '暂无参考答案'" />
                <template v-if="detail.analysis"><h3>解析</h3><MarkdownStream :text="detail.analysis" /></template>
              </div>
              <div class="favorite-detail-footer">
                <DifficultyStars :value="detail.difficulty" />
                <button type="button" class="learning-button" :disabled="busyId !== null" data-testid="favorite-redo" @click="redo(item)"><Play :size="15" aria-hidden="true" />{{ busyId === item.questionId ? '准备中…' : '重做' }}</button>
              </div>
            </template>
          </section>
        </li>
      </ul>
      <EmptyState v-if="!filtered.length" title="本页无匹配题目">
        <template #action><button type="button" class="learning-button is-outline" @click="resetFilters">清除筛选</button></template>
      </EmptyState>
    </template>
    <footer v-if="!loading && !loadError" class="favorites-pagination">
      <p class="favorites-pagination-summary" aria-live="polite" data-testid="favorites-pagination-summary">共 {{ total }} 题 · 每页 {{ size }} 题 · 共 {{ totalPages }} 页<span v-if="totalPages > 0"> · 第 {{ page }} 页</span></p>
      <AppPagination v-model:page="page" :total="total" :size="size" />
    </footer>
  </div>
</template>

<style scoped>
.favorites-page { max-width: 1280px; }
.favorites-filters { display: grid; grid-template-columns: minmax(200px, 1.5fr) minmax(120px, .7fr) minmax(120px, .7fr) auto auto; align-items: center; gap: 12px; margin-bottom: 22px; }
.favorites-select { display: flex; flex-direction: column; gap: 7px; min-width: 0; color: var(--text-700); font-size: 12px; }
.favorites-select select { min-width: 0; width: 100%; height: 44px; padding: 0 12px; border: 1px solid var(--border-200); border-radius: 7px; color: var(--text-700); background: var(--bg-surface); font: 14px var(--font-body); cursor: pointer; }
.favorites-select select:disabled { opacity: .6; cursor: wait; }
.favorites-filters .learning-button { min-height: 44px; }
.favorites-filter-result { display: flex; align-items: center; gap: 16px; margin: -8px 0 18px; color: var(--text-500); font-size: 12px; }
.favorites-filter-result button { display: inline-flex; align-items: center; gap: 5px; color: var(--primary-700); font-size: 12px; }
.favorites-list-heading, .favorite-summary { display: grid; grid-template-columns: minmax(0, 1fr) 190px; gap: 20px; align-items: center; }
.favorites-list-heading { padding: 10px 14px; border-block: 1px solid var(--border-200); color: var(--text-500); background: var(--bg-page); font-size: 12px; }
.favorites-filters > button[data-testid="favorites-sort"] { min-height: 44px; display: inline-flex; align-items: center; justify-content: center; gap: 6px; font-size: 12px; color: var(--primary-700); }
.favorites-list-heading button { display: flex; align-items: center; gap: 6px; color: var(--text-500); font: inherit; }
.favorites-list-heading > span:last-child { text-align: center; }
.favorites-list { list-style: none; }
.favorite-row { border-bottom: 1px solid var(--border-200); }
.favorite-summary { padding: 20px 14px; min-height: 100px; }
.favorite-content { min-width: 0; }
.favorite-meta { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; margin-bottom: 8px; color: var(--text-500); font-size: 12px; }
.favorite-meta :deep(.type-badge[class]) { height: auto; padding: 0; color: var(--primary-700); background: transparent; border-radius: 0; line-height: 20px; }
.favorite-content > p { color: var(--text-900); font-size: 14px; line-height: 1.8; overflow-wrap: anywhere; }
.favorite-time { display: flex; flex-direction: column; color: var(--text-500); font-size: 12px; line-height: 1.8; font-variant-numeric: tabular-nums; }
.favorite-actions { display: flex; align-items: center; justify-content: flex-end; gap: 16px; }
.favorite-actions .learning-button { min-height: 36px; padding: 6px 12px; font-size: 12px; }
.favorite-remove { display: inline-flex; align-items: center; gap: 6px; color: var(--workspace-gold); font-size: 12px; white-space: nowrap; padding-block: 8px; }
.favorite-remove:hover:not(:disabled) { color: var(--danger-600); }
.favorite-remove:disabled { opacity: .5; cursor: wait; }
.favorite-detail { margin: 0 14px 20px; padding: 20px; border: 1px solid var(--border-200); border-radius: 8px; background: var(--bg-page); overflow-wrap: anywhere; }
.favorite-options { display: grid; gap: 8px; list-style: none; margin-block: 16px; color: var(--text-700); font-size: 14px; }
.favorite-answer { margin-top: 18px; padding-top: 16px; border-top: 1px solid var(--border-200); }
.favorite-answer h3 { margin: 14px 0 6px; color: var(--primary-700); font-size: 13px; }
.favorite-answer h3:first-child { margin-top: 0; }
.favorite-detail-footer { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; margin-top: 18px; gap: 12px; }
.favorites-pagination { display: flex; align-items: center; justify-content: flex-end; flex-wrap: wrap; gap: 8px 20px; padding-top: 14px; }
.favorites-pagination-summary { color: var(--text-500); font-size: 12px; line-height: 1.8; font-variant-numeric: tabular-nums; }
.favorites-pagination :deep(.pagination) { flex-wrap: wrap; }
html.dark .favorites-pagination :deep(.page-btn.is-active) { color: var(--ink-900); }
@media (max-width: 1000px) { .favorites-filters { grid-template-columns: repeat(2, minmax(0, 1fr)); } .favorites-list-heading, .favorite-summary { grid-template-columns: minmax(0, 1fr) 130px; gap: 12px; } .favorite-actions { flex-direction: column; gap: 4px; } }
@media (max-width: 760px) { .favorites-list-heading, .favorite-summary { grid-template-columns: minmax(0, 1fr) 94px; } .favorite-time { grid-column: 1; grid-row: 2; } .favorite-actions { grid-column: 2; grid-row: 1 / 3; } .favorites-list-heading > button { grid-column: 1; grid-row: 2; } .favorites-list-heading > span:last-child { grid-column: 2; grid-row: 1 / 3; } .favorite-summary { gap: 8px; } }
.favorites-list-heading { border: 1px solid var(--border-200); border-radius: 8px 8px 0 0; background: var(--bg-surface); }
.favorites-list { border: 1px solid var(--border-200); border-top: 0; border-radius: 0 0 8px 8px; background: var(--bg-surface); }
.favorite-row:last-child { border-bottom: 0; }
</style>
