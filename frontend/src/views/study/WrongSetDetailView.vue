<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ChevronLeft, CircleCheck, Play, Trash2 } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import AppPagination from '@/components/AppPagination.vue'
import EmptyState from '@/components/EmptyState.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import { usePracticeStore } from '@/stores/practice'
import type { WrongQuestionVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()

const ungrouped = computed(() => route.params.taskId === 'none')
const taskId = computed(() => (ungrouped.value ? undefined : Number(route.params.taskId)))
const subjectId = computed(() =>
  route.params.subjectId ? Number(route.params.subjectId) : undefined,
)
const title = computed(
  () => (route.query.name as string) || (ungrouped.value ? '散题（未归入套题）' : '套题错题'),
)
const backTo = computed(() =>
  subjectId.value ? `/subjects/${subjectId.value}/wrong-book` : '/study/wrong-book',
)

const loading = ref(true)
const records = ref<WrongQuestionVO[]>([])
const total = ref(0)
const page = ref(1)
const size = 10
const resolved = ref<0 | 1>(route.query.resolved === '1' ? 1 : 0)
const sort = ref<'recent' | 'most'>('recent')
const busyId = ref<number | null>(null)

async function load() {
  loading.value = true
  try {
    const result = await studyApi.getWrongQuestions({
      page: page.value,
      size,
      sort: sort.value,
      resolved: resolved.value,
      taskId: taskId.value,
      ungrouped: ungrouped.value,
      subjectId: subjectId.value,
    })
    records.value = result.records
    total.value = result.total
  } catch {
    records.value = []
  } finally {
    loading.value = false
  }
}

watch(page, load)
watch([resolved, sort], () => {
  page.value = 1
  load()
})
onMounted(load)

async function redo(item: WrongQuestionVO) {
  busyId.value = item.questionId
  try {
    await practiceStore.startSingle(item.questionId, '错题重做')
    router.push('/practice')
  } finally {
    busyId.value = null
  }
}

async function remove(item: WrongQuestionVO) {
  busyId.value = item.questionId
  try {
    await studyApi.removeWrongQuestion(item.questionId)
    ElMessage.success('已移出错题本')
    if (records.value.length === 1 && page.value > 1) page.value -= 1
    else await load()
  } finally {
    busyId.value = null
  }
}
</script>

<template>
  <div class="wrong-page">
    <header class="page-head">
      <button type="button" class="back-btn" @click="router.push(backTo)">
        <ChevronLeft :size="16" :stroke-width="2" aria-hidden="true" /> 返回
      </button>
      <h1 class="page-title font-display">{{ title }}</h1>
      <p class="page-sub">攻克这套题里的每一道错题。</p>
    </header>

    <div class="toolbar">
      <div class="tabs" role="tablist" aria-label="错题状态">
        <button
          type="button"
          role="tab"
          class="tab"
          :class="{ 'is-active': resolved === 0 }"
          :aria-selected="resolved === 0"
          @click="resolved = 0"
        >
          待攻克
        </button>
        <button
          type="button"
          role="tab"
          class="tab"
          :class="{ 'is-active': resolved === 1 }"
          :aria-selected="resolved === 1"
          @click="resolved = 1"
        >
          已解决
        </button>
      </div>

      <div class="sort-group" role="radiogroup" aria-label="排序">
        <button
          type="button"
          class="sort-btn"
          :class="{ 'is-active': sort === 'recent' }"
          @click="sort = 'recent'"
        >
          最近出错
        </button>
        <button
          type="button"
          class="sort-btn"
          :class="{ 'is-active': sort === 'most' }"
          @click="sort = 'most'"
        >
          错误最多
        </button>
      </div>
    </div>

    <SkeletonList v-if="loading" variant="row" :rows="5" />

    <EmptyState
      v-else-if="records.length === 0"
      :title="resolved === 0 ? '这套题没有待攻克的错题' : '这套题还没有已解决的错题'"
      description="错题重做答对后会自动归入「已解决」。"
    />

    <template v-else>
      <ul class="item-list">
        <li v-for="item in records" :key="item.id" class="item-row">
          <div class="row-main">
            <div class="row-badges">
              <QuestionTypeBadge :type="item.type" />
              <span class="wrong-count">错误 {{ item.wrongCount }} 次</span>
              <span v-if="item.resolved === 1" class="resolved-tag">
                <CircleCheck :size="13" :stroke-width="2" aria-hidden="true" /> 已解决
              </span>
            </div>
            <p class="row-content clamp-2">{{ item.content }}</p>
            <p class="row-meta">{{ item.categoryName }} · 最近出错 {{ item.lastWrongAt }}</p>
          </div>
          <div class="row-actions">
            <button type="button" class="action-btn is-primary" :disabled="busyId === item.questionId" @click="redo(item)">
              <Play :size="14" :stroke-width="2" aria-hidden="true" /> 重做
            </button>
            <button type="button" class="action-btn is-muted" :disabled="busyId === item.questionId" @click="remove(item)">
              <Trash2 :size="14" :stroke-width="2" aria-hidden="true" /> 移出
            </button>
          </div>
        </li>
      </ul>
      <AppPagination v-model:page="page" :total="total" :size="size" />
    </template>
  </div>
</template>

<style scoped>
.wrong-page { max-width: 880px; }

.page-head { margin-bottom: 20px; }
.back-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-bottom: 12px;
  font-size: 13px;
  color: var(--text-500);
  transition: color var(--dur-fast) var(--ease-out);
}
.back-btn:hover { color: var(--primary-600); }
.page-title { font-size: 26px; font-weight: 900; }
.page-sub { margin-top: 6px; font-size: 14px; color: var(--text-500); }

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
  flex-wrap: wrap;
}

.tabs {
  display: inline-flex;
  padding: 4px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-md);
}

.tab {
  height: 36px;
  padding: 0 18px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  color: var(--text-700);
  transition: all var(--dur-fast) var(--ease-out);
}

.tab.is-active {
  background: var(--primary-600);
  color: #fff;
  font-weight: 700;
}

.sort-group { display: flex; gap: 8px; }

.sort-btn {
  height: 34px;
  padding: 0 14px;
  border-radius: 999px;
  border: 1px solid var(--border-200);
  font-size: 13px;
  color: var(--text-500);
  transition: all var(--dur-fast) var(--ease-out);
}

.sort-btn:hover { color: var(--primary-600); border-color: var(--primary-500); }

.sort-btn.is-active {
  background: var(--primary-100);
  border-color: var(--primary-100);
  color: var(--primary-700);
  font-weight: 500;
}

.item-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
  margin-bottom: 24px;
}

.item-row {
  display: flex;
  align-items: center;
  gap: 20px;
  padding: 20px 0;
  background: transparent;
  border-bottom: 1px solid var(--border-200);
}

.item-row:last-child { border-bottom: none; }

.row-main { flex: 1; min-width: 0; }

.row-badges {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}

.wrong-count {
  font-size: 13px;
  font-weight: 700;
  color: var(--danger-600);
}

.resolved-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--success-600);
}

.row-content {
  font-size: 15px;
  line-height: 24px;
  font-weight: 500;
  color: var(--text-900);
}

.row-meta {
  margin-top: 8px;
  font-size: 12px;
  color: var(--text-500);
}

.row-actions {
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex-shrink: 0;
}

.action-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 34px;
  padding: 0 16px;
  border-radius: var(--radius-sm);
  font-size: 13px;
  font-weight: 500;
  border: 1px solid var(--border-200);
  transition: all var(--dur-fast) var(--ease-out);
}

.action-btn.is-primary { color: var(--primary-600); }
.action-btn.is-primary:hover:not(:disabled) { background: var(--primary-50); border-color: var(--primary-500); }

.action-btn.is-muted { color: var(--text-500); }
.action-btn.is-muted:hover:not(:disabled) { background: var(--danger-50); border-color: var(--danger-600); color: var(--danger-600); }

.action-btn:disabled { opacity: 0.5; cursor: wait; }

@media (max-width: 768px) {
  .item-row { flex-direction: column; align-items: stretch; }
  .row-actions { flex-direction: row; }
}
</style>
