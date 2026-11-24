<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search, Shuffle } from 'lucide-vue-next'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import LearningPagination from '@/components/LearningPagination.vue'
import ConfirmModal from '@/components/ConfirmModal.vue'
import SetRandomPracticeConfig from '@/components/SetRandomPracticeConfig.vue'
import { getSetQuestions } from '@/api/question'
import { getSubjectSets } from '@/api/subject'
import { sortByChapterOrder } from '@/utils/chapterSort'
import { useSetLaunch } from '@/composables/useSetLaunch'
import { usePracticeStore } from '@/stores/practice'
import type { QuestionDetailVO, QuestionSetVO, QuestionType, QuestionTypeCountVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()
const subjectId = computed(() => Number(route.params.subjectId))

const sets = ref<QuestionSetVO[]>([])
const loading = ref(true)
const loadError = ref('')
const search = ref('')
const page = ref(1)
const size = 12
const listStart = ref<HTMLElement | null>(null)

const filtered = computed(() =>
  sets.value.filter((set) => set.name.toLocaleLowerCase().includes(search.value.trim().toLocaleLowerCase())),
)
const questionTotal = computed(() => filtered.value.reduce((sum, set) => sum + set.questionCount, 0))
const visible = computed(() => filtered.value.slice((page.value - 1) * size, page.value * size))

const { pending, running, busy, error, launch, confirm, cancel } = useSetLaunch()

// ---- 合并进题库的随机练习弹窗 ----
const QUESTION_TYPES: QuestionType[] = ['SINGLE', 'MULTIPLE', 'JUDGE', 'ESSAY']
const randomModalOpen = ref(false)
const randomSelectedSet = ref<QuestionSetVO | null>(null)
const randomTypeCounts = ref<QuestionTypeCountVO[]>([])
const randomTypeLoading = ref(false)
const randomTypeError = ref('')
const randomStarting = ref(false)
let randomRequestVersion = 0

function buildTypeCounts(questions: QuestionDetailVO[]): QuestionTypeCountVO[] {
  return QUESTION_TYPES.map((type) => ({
    type,
    count: questions.filter((question) => question.type === type).length,
  }))
}

async function openRandomModal(targetSet?: QuestionSetVO): Promise<void> {
  const chosen = targetSet ?? sets.value[0] ?? null
  if (!chosen) {
    ElMessage.warning('当前学科暂无可练习套题')
    return
  }
  const version = ++randomRequestVersion
  randomSelectedSet.value = chosen
  randomTypeCounts.value = []
  randomTypeError.value = ''
  randomModalOpen.value = true
  randomTypeLoading.value = true
  try {
    const questions = await getSetQuestions(chosen.taskId, 'practice')
    if (version === randomRequestVersion) {
      randomTypeCounts.value = buildTypeCounts(questions)
    }
  } catch (cause: any) {
    if (version === randomRequestVersion) {
      randomTypeError.value = cause?.message || '读取套题题型分布失败，请重试'
    }
  } finally {
    if (version === randomRequestVersion) {
      randomTypeLoading.value = false
    }
  }
}

function onSelectRandomSet(taskId: number): void {
  const target = sets.value.find((item) => item.taskId === taskId)
  if (target && !randomStarting.value) {
    void openRandomModal(target)
  }
}

function closeRandomModal(): void {
  if (randomStarting.value) return
  randomRequestVersion += 1
  randomModalOpen.value = false
  randomTypeError.value = ''
}

async function startRandomPractice(config: { count: number; types: QuestionType[] }): Promise<void> {
  const set = randomSelectedSet.value
  if (!set || randomStarting.value) return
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

  randomStarting.value = true
  try {
    await practiceStore.startSetRandom(set.taskId, {
      count: config.count,
      types: config.types.join(','),
      title: `${set.name} · 随机练习`,
      subjectId: subjectId.value,
    })
    randomModalOpen.value = false
    void router.push('/practice')
  } catch (cause: any) {
    ElMessage.error(cause?.message || '开始随机练习失败')
  } finally {
    randomStarting.value = false
  }
}

let loadVersion = 0

async function loadSets(): Promise<void> {
  const current = ++loadVersion
  loading.value = true
  loadError.value = ''
  try {
    const data = await getSubjectSets(subjectId.value)
    if (current === loadVersion) {
      sets.value = sortByChapterOrder(
        data,
        (item) => item.name,
        (item) => item.createdAt,
        (item) => item.taskId,
      )
      maybeOpenFromQuery()
    }
  } catch (cause) {
    if (current === loadVersion) loadError.value = cause instanceof Error ? cause.message : '加载套题失败，请重试'
  } finally {
    if (current === loadVersion) loading.value = false
  }
}

function maybeOpenFromQuery(): void {
  if (route.query.random !== '1' || !sets.value.length || randomModalOpen.value) return
  const querySetId = Number(route.query.setId)
  const target = sets.value.find((item) => item.taskId === querySetId) ?? sets.value[0]
  if (target) void openRandomModal(target)
}

watch(
  subjectId,
  () => {
    page.value = 1
    search.value = ''
    sets.value = []
    cancel()
    closeRandomModal()
    void loadSets()
  },
  { immediate: true },
)

watch(
  () => [route.query.random, route.query.setId] as const,
  () => {
    if (!loading.value && sets.value.length) maybeOpenFromQuery()
  },
)

watch(search, () => {
  page.value = 1
})

async function changePage(value: number): Promise<void> {
  page.value = value
  await nextTick()
  listStart.value?.scrollIntoView({ block: 'start' })
  listStart.value?.focus({ preventScroll: true })
}

function target(set: QuestionSetVO) {
  return { taskId: set.taskId, title: set.name, subjectId: subjectId.value }
}

function upload(): void {
  void router.push({
    path: '/import/upload',
    query: { subjectId: String(subjectId.value), importType: 'QUESTION_BANK' },
  })
}
</script>

<template>
  <div
    class="subject-questions-view"
    data-testid="subject-questions-page"
    :data-state="loading ? 'loading' : loadError ? 'error' : filtered.length ? 'ready' : 'empty'"
  >
    <LearningPageHeader title="学科题库" />

    <div class="action-bar">
      <label class="search-box">
        <Search :size="17" aria-hidden="true" />
        <input v-model="search" type="search" aria-label="搜索套题" placeholder="搜索套题" />
      </label>

      <span v-if="!loading && !loadError" class="bar-meta" role="status">
        {{ filtered.length }} 套 · 共 {{ questionTotal }} 道
      </span>

      <div class="bar-actions">
        <button
          type="button"
          class="btn-outline"
          data-testid="open-random-practice-btn"
          :disabled="loading || !sets.length"
          @click="openRandomModal()"
        >
          <Shuffle :size="16" :stroke-width="1.9" aria-hidden="true" />
          随机练习
        </button>
        <button type="button" class="btn-primary" @click="upload">
          <Plus :size="16" :stroke-width="2.1" aria-hidden="true" />
          上传题库
        </button>
      </div>
    </div>

    <p v-if="error && !pending" role="alert" class="learning-error">{{ error }}</p>

    <div
      v-if="loading"
      class="set-cards-grid"
      role="status"
      aria-label="加载学科题库"
      aria-busy="true"
    >
      <div v-for="i in 4" :key="i" class="floating-card set-skeleton">
        <el-skeleton :rows="2" animated />
      </div>
    </div>

    <div v-else-if="loadError" class="learning-error" role="alert">
      <span>{{ loadError }}</span>
      <button type="button" class="learning-button is-outline" @click="loadSets">重新加载</button>
    </div>

    <template v-else>
      <div v-if="visible.length" ref="listStart" tabindex="-1" class="set-cards-grid">
        <article
          v-for="set in visible"
          :key="set.taskId"
          class="floating-card set-card"
          :data-set-id="set.taskId"
        >
          <div class="set-card-head">
            <h2 class="set-name">
              <RouterLink :to="{ path: `/subjects/${subjectId}/sets/${set.taskId}`, query: { name: set.name } }">
                {{ set.name }}
              </RouterLink>
            </h2>
            <span class="set-count-chip">{{ set.questionCount }} 题</span>
          </div>

          <div class="set-card-foot" :aria-label="set.name">
            <button
              type="button"
              class="btn-outline is-compact"
              :disabled="busy"
              @click="launch(target(set))"
            >
              {{ running?.taskId === set.taskId && running?.mode === 'practice' ? '准备中…' : '完整练习' }}
            </button>
            <button
              type="button"
              class="btn-text"
              :disabled="busy"
              @click="openRandomModal(set)"
            >
              随机练习
            </button>
            <button
              type="button"
              class="btn-text"
              :disabled="busy"
              @click="launch(target(set), 'review')"
            >
              {{ running?.taskId === set.taskId && running?.mode === 'review' ? '准备中…' : '查看答案' }}
            </button>
          </div>
        </article>
      </div>

      <div v-else class="floating-card set-empty">
        <p>{{ search.trim() ? '未找到匹配套题' : '该学科暂无套题' }}</p>
        <button v-if="search.trim()" type="button" class="learning-button is-outline" @click="search = ''">
          清除搜索
        </button>
        <button v-else type="button" class="btn-primary" @click="upload">
          <Plus :size="16" aria-hidden="true" />
          上传题库
        </button>
      </div>

      <LearningPagination :page="page" :total="filtered.length" :size="size" unit="套" @update:page="changePage" />
    </template>

    <!-- 替换已有练习进度确认窗 -->
    <ConfirmModal
      :open="!!pending"
      title="替换当前练习？"
      confirm-text="继续"
      :loading="busy"
      @confirm="confirm"
      @cancel="cancel"
    >
      <p>当前练习尚未完成，继续将替换已有进度。</p>
      <p v-if="error" class="launch-error" role="alert">{{ error }}</p>
    </ConfirmModal>

    <!-- 合并进题库的随机练习配置弹窗 -->
    <ConfirmModal
      :open="randomModalOpen"
      title="随机练习配置"
      :loading="randomStarting"
      @cancel="closeRandomModal"
    >
      <div class="random-modal-body">
        <label v-if="sets.length > 1" class="random-set-picker" for="subject-random-set-select">
          <span>练习套题</span>
          <select
            id="subject-random-set-select"
            :value="randomSelectedSet?.taskId ?? ''"
            :disabled="randomStarting"
            @change="onSelectRandomSet(Number(($event.target as HTMLSelectElement).value))"
          >
            <option v-for="s in sets" :key="s.taskId" :value="s.taskId">
              {{ s.name }}（{{ s.questionCount }} 题）
            </option>
          </select>
        </label>
        <p v-else-if="randomSelectedSet" class="random-single-set">
          {{ randomSelectedSet.name }}（{{ randomSelectedSet.questionCount }} 题）
        </p>

        <div v-if="randomTypeError" class="learning-error random-modal-error" role="alert">
          <span>{{ randomTypeError }}</span>
          <button
            type="button"
            class="learning-button is-outline"
            @click="randomSelectedSet && openRandomModal(randomSelectedSet)"
          >
            重试
          </button>
        </div>

        <SetRandomPracticeConfig
          v-else
          :open="randomModalOpen"
          :set="randomSelectedSet"
          :type-counts="randomTypeCounts"
          :loading="randomTypeLoading"
          :starting="randomStarting"
          @close="closeRandomModal"
          @start="startRandomPractice"
        />
      </div>
      <template #actions><span /></template>
    </ConfirmModal>
  </div>
</template>

<style scoped>
.subject-questions-view { min-width: 0; }

.action-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: clamp(10px, 1.2vw, 16px);
  min-height: 44px;
  margin-bottom: 24px;
}

.search-box {
  flex: 1 1 280px;
  max-width: clamp(440px, 38vw, 600px);
  height: 44px;
  padding: 0 15px;
  border-radius: 10px;
  border: 1px solid var(--cw-border, var(--border-200));
  background: var(--cw-card, var(--bg-surface));
  box-shadow: var(--cw-control-shadow, none);
  display: flex;
  align-items: center;
  gap: 10px;
  color: var(--cw-text-muted, var(--text-500));
  transition: border-color 150ms ease;
}

.search-box:focus-within { border-color: var(--cw-border-hover, var(--border-200)); }
.search-box svg { flex-shrink: 0; }
.search-box input {
  width: 100%;
  min-width: 0;
  border: 0;
  outline: none;
  box-shadow: none;
  background: transparent;
  color: var(--text-900);
  font: inherit;
  font-size: clamp(14px, 0.96vw, 15px);
}
.search-box input::placeholder { color: var(--cw-text-muted, var(--text-500)); opacity: 1; }

.bar-meta {
  font-size: clamp(13px, 0.92vw, 14px);
  color: var(--cw-text-muted, var(--text-500));
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.bar-actions {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.btn-primary,
.btn-outline {
  height: 42px;
  padding: 0 clamp(16px, 1.4vw, 21px);
  border-radius: 9px;
  font-size: clamp(13.5px, 0.94vw, 14.5px);
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 150ms ease, border-color 150ms ease, color 150ms ease;
}

.btn-primary {
  background: var(--btn-primary-bg);
  border: 1px solid var(--primary-600);
  color: var(--btn-primary-fg);
  box-shadow: var(--btn-primary-shadow);
}

.btn-primary:hover:not(:disabled) {
  background: var(--primary-700);
  border-color: var(--primary-700);
  box-shadow: var(--shadow-lift);
}

.btn-outline {
  background: var(--cw-card, var(--bg-surface));
  border: 1px solid var(--cw-border, var(--border-200));
  color: var(--text-900);
  box-shadow: var(--cw-control-shadow, none);
}

.btn-outline:hover:not(:disabled) {
  background: var(--cw-sunken, var(--surface-sunken));
  border-color: var(--cw-border-hover, var(--border-200));
}

.btn-outline.is-compact {
  height: 36px;
  padding: 0 15px;
  font-size: 13.5px;
}

.btn-outline:disabled,
.btn-primary:disabled,
.btn-text:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.btn-text {
  height: 36px;
  padding: 0 12px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  font-size: 13.5px;
  font-weight: 500;
  color: var(--text-700);
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 150ms ease, color 150ms ease;
}

.btn-text:hover:not(:disabled) {
  background: var(--cw-sunken, var(--surface-sunken));
  color: var(--text-900);
}

/* 多列独立浮动套题卡片 */
.set-cards-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 440px), 1fr));
  gap: clamp(18px, 1.8vw, 24px);
  align-items: stretch;
  outline: none;
}

.floating-card {
  background: var(--cw-card, var(--bg-surface));
  border: 1px solid var(--cw-border, var(--border-200));
  border-radius: 16px;
  box-shadow: var(--cw-card-shadow, var(--shadow-card));
}

.set-card {
  padding: clamp(20px, 1.9vw, 26px) clamp(22px, 2vw, 28px);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 20px;
  transition: transform 200ms cubic-bezier(0.22, 1, 0.36, 1), box-shadow 200ms cubic-bezier(0.22, 1, 0.36, 1), border-color 180ms ease;
}

.set-card:hover {
  transform: translateY(-3px);
  box-shadow: var(--cw-card-shadow-hover, var(--shadow-lift));
  border-color: var(--cw-border-hover, var(--border-200));
}

.set-card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
}

.set-name {
  margin: 0;
  font-size: clamp(16px, 1.14vw, 18px);
  font-weight: 600;
  line-height: 1.48;
  overflow-wrap: anywhere;
}

.set-name a {
  color: var(--text-900);
  text-decoration: none;
  transition: color 150ms ease;
}

.set-card:hover .set-name a { color: var(--text-900); }

.set-count-chip {
  flex-shrink: 0;
  padding: 3px 10px;
  border-radius: 999px;
  background: var(--cw-sunken, var(--surface-sunken));
  color: var(--text-700);
  font-family: var(--font-mono);
  font-size: 12.5px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.set-card-foot {
  padding-top: 16px;
  border-top: 1px solid var(--cw-border-soft, var(--border-100));
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.set-skeleton { padding: 24px; }

.set-empty {
  padding: 56px 24px;
  text-align: center;
  color: var(--cw-text-muted, var(--text-500));
}

.set-empty p { margin: 0 0 18px; font-size: 14.5px; }

.launch-error { margin-top: 12px; color: var(--danger-600); font-size: 13px; }

/* 合并进题库的随机练习配置弹窗 */
.random-modal-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.random-set-picker {
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-700);
}

.random-set-picker select {
  width: 100%;
  min-height: 42px;
  padding: 8px 12px;
  border: 1px solid var(--border-200);
  border-radius: 9px;
  background: var(--bg-surface);
  color: var(--text-900);
  font-size: 14px;
  font-weight: 400;
}

.random-single-set {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-900);
}

.random-modal-error {
  margin-bottom: 0;
}

@media (prefers-reduced-motion: reduce) {
  .set-card { transition: none !important; }
  .set-card:hover { transform: none; }
}
</style>
