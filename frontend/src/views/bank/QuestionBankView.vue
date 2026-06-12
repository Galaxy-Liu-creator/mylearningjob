<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ChevronDown, Play, Search, Users } from 'lucide-vue-next'
import * as questionApi from '@/api/question'
import AppPagination from '@/components/AppPagination.vue'
import DifficultyStars from '@/components/DifficultyStars.vue'
import EmptyState from '@/components/EmptyState.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import { usePracticeStore } from '@/stores/practice'
import type { CategoryVO, QuestionBriefVO, QuestionType } from '@/types/api'

const router = useRouter()
const practiceStore = usePracticeStore()

/* ---------- 筛选状态 ---------- */
const categories = ref<CategoryVO[]>([])
const filters = reactive({
  categoryId: undefined as number | undefined,
  type: undefined as QuestionType | undefined,
  difficulty: undefined as number | undefined,
  keyword: '',
  sort: 'latest' as 'latest' | 'hot',
})
const keywordInput = ref('')

const typeOptions: { value: QuestionType; label: string }[] = [
  { value: 'SINGLE', label: '单选题' },
  { value: 'MULTIPLE', label: '多选题' },
  { value: 'JUDGE', label: '判断题' },
  { value: 'ESSAY', label: '简答大题' },
]

const difficultyOptions = [1, 2, 3, 4, 5]

const hasFilter = computed(
  () =>
    filters.categoryId !== undefined ||
    filters.type !== undefined ||
    filters.difficulty !== undefined ||
    filters.keyword !== '',
)

/* ---------- 列表状态 ---------- */
const loading = ref(true)
const records = ref<QuestionBriefVO[]>([])
const total = ref(0)
const page = ref(1)
const size = 10
const startingId = ref<number | null>(null)

async function loadCategories() {
  try {
    categories.value = await questionApi.getCategories()
  } catch {
    // 拦截器已 Toast
  }
}

async function loadQuestions() {
  loading.value = true
  try {
    const result = await questionApi.getQuestions({
      categoryId: filters.categoryId,
      type: filters.type,
      difficulty: filters.difficulty,
      keyword: filters.keyword || undefined,
      sort: filters.sort,
      page: page.value,
      size,
    })
    records.value = result.records
    total.value = result.total
  } catch {
    records.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

watch(
  () => [filters.categoryId, filters.type, filters.difficulty, filters.keyword, filters.sort],
  () => {
    page.value = 1
    loadQuestions()
  },
)

watch(page, () => {
  loadQuestions()
  window.scrollTo({ top: 0 })
})

function submitSearch() {
  filters.keyword = keywordInput.value.trim()
}

function selectCategory(id: number | undefined) {
  filters.categoryId = filters.categoryId === id ? undefined : id
}

function selectType(type: QuestionType) {
  filters.type = filters.type === type ? undefined : type
}

function clearFilters() {
  filters.categoryId = undefined
  filters.type = undefined
  filters.difficulty = undefined
  filters.keyword = ''
  keywordInput.value = ''
}

/* ---------- 开始练习 ---------- */
async function startPractice(card: QuestionBriefVO) {
  if (practiceStore.hasActiveSession) {
    try {
      await ElMessageBox.confirm(
        '检测到一份未完成的练习。开始新练习将覆盖当前进度。',
        '继续还是重新开始？',
        {
          confirmButtonText: '开始新练习',
          cancelButtonText: '继续上次练习',
          type: 'warning',
        },
      )
    } catch (action) {
      if (action === 'cancel') router.push('/practice')
      return
    }
  }

  startingId.value = card.id
  try {
    await practiceStore.start({
      categoryId: card.categoryId,
      count: 10,
      title: `${card.categoryName} · 章节随机练习`,
    })
    router.push('/practice')
  } catch (error) {
    if (error instanceof Error && error.message.includes('暂无')) {
      ElMessage.warning(error.message)
    }
  } finally {
    startingId.value = null
  }
}

onMounted(() => {
  loadCategories()
  loadQuestions()
})
</script>

<template>
  <div class="bank-page">
    <!-- ============ 页头 ============ -->
    <header class="bank-hero">
      <h1 class="bank-title font-display">探索卓越之路</h1>
      <p class="bank-sub">
        甄选高质量学习题目与精编试题，逐题配以权威解析，通过刻意练习抵达专业深处。
      </p>
      <form class="bank-search" role="search" @submit.prevent="submitSearch">
        <Search class="search-icon" :size="20" :stroke-width="1.75" aria-hidden="true" />
        <label class="visually-hidden" for="bank-search-input">搜索题目关键词</label>
        <input
          id="bank-search-input"
          v-model="keywordInput"
          type="search"
          placeholder="搜索题目、知识点或章节…"
        />
        <button type="submit" class="search-btn">搜索</button>
      </form>
    </header>

    <!-- ============ 主体两栏 ============ -->
    <div class="ea-container bank-body">
      <!-- 左侧筛选 -->
      <aside class="bank-filters" aria-label="筛选条件">
        <div class="filter-head">
          <h2>筛选条件</h2>
          <button v-if="hasFilter" type="button" class="filter-clear" @click="clearFilters">
            清除筛选
          </button>
        </div>

        <section class="filter-group" aria-label="科目章节">
          <h3>科目章节</h3>
          <ul class="filter-tree">
            <li v-for="cat in categories" :key="cat.id">
              <button
                type="button"
                class="filter-item is-parent"
                :class="{ 'is-active': filters.categoryId === cat.id }"
                @click="selectCategory(cat.id)"
              >
                {{ cat.name }}
                <span class="filter-count font-mono">{{ cat.questionCount }}</span>
              </button>
              <ul v-if="cat.children?.length" class="filter-children">
                <li v-for="child in cat.children" :key="child.id">
                  <button
                    type="button"
                    class="filter-item"
                    :class="{ 'is-active': filters.categoryId === child.id }"
                    @click="selectCategory(child.id)"
                  >
                    {{ child.name }}
                    <span class="filter-count font-mono">{{ child.questionCount }}</span>
                  </button>
                </li>
              </ul>
            </li>
          </ul>
        </section>

        <section class="filter-group" aria-label="题型">
          <h3>题型</h3>
          <div class="filter-chips">
            <button
              v-for="opt in typeOptions"
              :key="opt.value"
              type="button"
              class="filter-chip"
              :class="{ 'is-active': filters.type === opt.value }"
              :aria-pressed="filters.type === opt.value"
              @click="selectType(opt.value)"
            >
              {{ opt.label }}
            </button>
          </div>
        </section>

        <section class="filter-group" aria-label="难度">
          <h3>难度</h3>
          <div class="filter-radios" role="radiogroup" aria-label="难度选择">
            <label
              v-for="d in difficultyOptions"
              :key="d"
              class="filter-radio"
              :class="{ 'is-active': filters.difficulty === d }"
            >
              <input
                v-model="filters.difficulty"
                type="radio"
                name="difficulty"
                :value="d"
                class="visually-hidden"
              />
              <DifficultyStars :value="d" />
            </label>
            <button
              v-if="filters.difficulty !== undefined"
              type="button"
              class="filter-clear"
              @click="filters.difficulty = undefined"
            >
              不限难度
            </button>
          </div>
        </section>
      </aside>

      <!-- 右侧列表 -->
      <section class="bank-list" aria-label="题目列表">
        <div class="list-toolbar">
          <p class="list-total">
            共 <strong class="font-mono">{{ total }}</strong> 题
          </p>
          <div class="sort-wrap">
            <label class="visually-hidden" for="bank-sort">排序方式</label>
            <select id="bank-sort" v-model="filters.sort" class="sort-select">
              <option value="latest">最新</option>
              <option value="hot">最热</option>
            </select>
            <ChevronDown class="sort-icon" :size="16" :stroke-width="2" aria-hidden="true" />
          </div>
        </div>

        <SkeletonList v-if="loading" variant="card" :rows="4" />

        <EmptyState
          v-else-if="records.length === 0"
          title="没有找到匹配的题目"
          description="试着放宽筛选条件，或换一个关键词搜索。"
        >
          <template #action>
            <button type="button" class="empty-action-btn" @click="clearFilters">清除全部筛选</button>
          </template>
        </EmptyState>

        <TransitionGroup v-else tag="div" name="cards" class="card-grid">
          <article v-for="(card, i) in records" :key="card.id" class="question-card" :style="{ '--stagger': `${Math.min(i, 7) * 40}ms` }">
            <div class="card-top">
              <QuestionTypeBadge :type="card.type" />
              <DifficultyStars :value="card.difficulty" />
            </div>
            <h3 class="card-content clamp-2">{{ card.content }}</h3>
            <div class="card-footer">
              <p class="card-meta">
                {{ card.categoryName }}
                <span class="meta-dot" aria-hidden="true">·</span>
                <Users :size="13" :stroke-width="1.75" aria-hidden="true" />
                {{ card.answerCount }} 人已练
              </p>
              <button
                type="button"
                class="card-start"
                :disabled="startingId === card.id"
                @click="startPractice(card)"
              >
                <Play :size="14" :stroke-width="2" aria-hidden="true" />
                {{ startingId === card.id ? '抽题中…' : '开始练习' }}
              </button>
            </div>
          </article>
        </TransitionGroup>

        <AppPagination v-model:page="page" :total="total" :size="size" />
      </section>
    </div>
  </div>
</template>

<style scoped>
/* ============ 页头 ============ */
.bank-hero {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 64px 24px 48px;
}

.bank-title {
  font-size: 38px;
  font-weight: 900;
}

.bank-sub {
  max-width: 560px;
  margin-top: 14px;
  font-size: 15px;
  line-height: 26px;
  color: var(--text-500);
}

.bank-search {
  position: relative;
  display: flex;
  align-items: center;
  width: min(640px, 100%);
  margin-top: 32px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: 999px;
  box-shadow: var(--shadow-card);
  padding: 6px 6px 6px 20px;
  transition: border-color var(--dur-fast) var(--ease-out), box-shadow var(--dur-fast) var(--ease-out);
}

.bank-search:focus-within {
  border-color: var(--primary-600);
  box-shadow: 0 0 0 3px var(--primary-100);
}

.search-icon { color: var(--text-500); flex-shrink: 0; }

.bank-search input {
  flex: 1;
  min-width: 0;
  height: 44px;
  padding: 0 12px;
  border: none;
  background: transparent;
  font-size: 15px;
  color: var(--text-900);
}

.bank-search input:focus { outline: none; }

.search-btn {
  height: 44px;
  padding: 0 26px;
  border-radius: 999px;
  background: var(--primary-600);
  color: #fff;
  font-size: 14px;
  font-weight: 500;
  transition: background-color var(--dur-fast) var(--ease-out);
}

.search-btn:hover { background: var(--primary-700); }

/* ============ 主体 ============ */
.bank-body {
  display: flex;
  gap: 28px;
  align-items: flex-start;
  padding-bottom: 72px;
}

/* ---------- 筛选侧栏 ---------- */
.bank-filters {
  width: 260px;
  flex-shrink: 0;
  position: sticky;
  top: 92px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  padding: 20px;
}

.filter-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}

.filter-head h2 { font-size: 16px; }

.filter-clear {
  font-size: 13px;
  color: var(--primary-600);
}

.filter-clear:hover { color: var(--primary-700); text-decoration: underline; }

.filter-group { margin-bottom: 22px; }
.filter-group:last-child { margin-bottom: 0; }

.filter-group h3 {
  font-size: 12px;
  letter-spacing: 0.1em;
  color: var(--text-500);
  text-transform: uppercase;
  margin-bottom: 10px;
}

.filter-tree { display: flex; flex-direction: column; gap: 2px; }
.filter-children { margin-left: 12px; display: flex; flex-direction: column; gap: 2px; }

.filter-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  color: var(--text-700);
  text-align: left;
  transition: background-color var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out);
}

.filter-item.is-parent { font-weight: 500; color: var(--text-900); }

.filter-item:hover { background: var(--primary-50); color: var(--primary-600); }

.filter-item.is-active {
  background: var(--primary-100);
  color: var(--primary-700);
  font-weight: 700;
}

.filter-count { font-size: 12px; color: var(--text-500); }

.filter-chips { display: flex; flex-wrap: wrap; gap: 8px; }

.filter-chip {
  height: 32px;
  padding: 0 14px;
  border-radius: 999px;
  border: 1px solid var(--border-200);
  font-size: 13px;
  color: var(--text-700);
  transition: all var(--dur-fast) var(--ease-out);
}

.filter-chip:hover { border-color: var(--primary-500); color: var(--primary-600); }

.filter-chip.is-active {
  background: var(--primary-600);
  border-color: var(--primary-600);
  color: #fff;
}

.filter-radios { display: flex; flex-direction: column; gap: 6px; align-items: flex-start; }

.filter-radio {
  display: flex;
  align-items: center;
  padding: 6px 10px;
  border-radius: var(--radius-sm);
  cursor: pointer;
  border: 1px solid transparent;
  transition: all var(--dur-fast) var(--ease-out);
}

.filter-radio:hover { background: var(--primary-50); }

.filter-radio.is-active {
  background: var(--primary-50);
  border-color: var(--primary-100);
}

/* ---------- 列表 ---------- */
.bank-list { flex: 1; min-width: 0; }

.list-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 18px;
}

.list-total { font-size: 14px; color: var(--text-500); }
.list-total strong { font-size: 16px; color: var(--text-900); }

.sort-wrap { position: relative; }

.sort-select {
  appearance: none;
  height: 38px;
  padding: 0 36px 0 14px;
  border: 1px solid var(--border-200);
  border-radius: var(--radius-sm);
  background: var(--bg-surface);
  font-size: 14px;
  color: var(--text-700);
  cursor: pointer;
}

.sort-select:focus {
  outline: none;
  border-color: var(--primary-600);
  box-shadow: 0 0 0 3px var(--primary-100);
}

.sort-icon {
  position: absolute;
  right: 12px;
  top: 50%;
  transform: translateY(-50%);
  color: var(--text-500);
  pointer-events: none;
}

.card-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 20px;
  margin-bottom: 28px;
}

.question-card {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 22px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  transition: transform var(--dur-base) var(--ease-out), box-shadow var(--dur-base) var(--ease-out);
  animation: ea-fade-up var(--dur-slow) var(--ease-out) both;
  animation-delay: var(--stagger, 0ms);
}

.question-card:hover {
  transform: translateY(-3px);
  box-shadow: var(--shadow-lift);
}

.card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-content {
  font-size: 16px;
  line-height: 26px;
  font-weight: 500;
  color: var(--text-900);
  min-height: 52px;
}

.card-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: auto;
  padding-top: 14px;
  border-top: 1px solid var(--border-200);
}

.card-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-500);
}

.meta-dot { color: var(--border-200); }

.card-start {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 700;
  color: var(--primary-600);
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  transition: background-color var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out);
}

.card-start:hover:not(:disabled) {
  background: var(--primary-50);
  color: var(--primary-700);
}

.card-start:disabled { opacity: 0.6; cursor: wait; }

.empty-action-btn {
  height: 44px;
  padding: 0 22px;
  border-radius: var(--radius-md);
  background: var(--primary-600);
  color: #fff;
  font-size: 14px;
  font-weight: 500;
  transition: background-color var(--dur-fast) var(--ease-out);
}

.empty-action-btn:hover { background: var(--primary-700); }

/* 筛选切换时卡片 crossfade */
.cards-enter-active { transition: opacity var(--dur-base) var(--ease-out), transform var(--dur-base) var(--ease-out); }
.cards-leave-active { display: none; }
.cards-enter-from { opacity: 0; transform: translateY(8px); }

/* ============ 响应式 ============ */
@media (max-width: 1024px) {
  .card-grid { grid-template-columns: 1fr; }
}

@media (max-width: 768px) {
  .bank-body { flex-direction: column; }
  .bank-filters { width: 100%; position: static; }
  .bank-title { font-size: 30px; }
}
</style>
