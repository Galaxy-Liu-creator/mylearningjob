<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Check, ChevronLeft, CircleHelp, X } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import AppPagination from '@/components/AppPagination.vue'
import EmptyState from '@/components/EmptyState.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import { humanDuration } from '@/utils/format'
import type { StudyRecordVO } from '@/types/api'

const route = useRoute()
const router = useRouter()

const ungrouped = computed(() => route.params.taskId === 'none')
const taskId = computed(() => (ungrouped.value ? undefined : Number(route.params.taskId)))
const subjectId = computed(() =>
  route.params.subjectId ? Number(route.params.subjectId) : undefined,
)
const title = computed(
  () => (route.query.name as string) || (ungrouped.value ? '散题（未归入套题）' : '套题记录'),
)
const backTo = computed(() =>
  subjectId.value ? `/subjects/${subjectId.value}/records` : '/study/records',
)

const loading = ref(true)
const records = ref<StudyRecordVO[]>([])
const total = ref(0)
const page = ref(1)
const size = 10

async function load() {
  loading.value = true
  try {
    const result = await studyApi.getRecords(page.value, size, {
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
onMounted(load)
</script>

<template>
  <div class="records-page">
    <header class="page-head">
      <button type="button" class="back-btn" @click="router.push(backTo)">
        <ChevronLeft :size="16" :stroke-width="2" aria-hidden="true" /> 返回
      </button>
      <h1 class="page-title font-display">{{ title }}</h1>
      <p class="page-sub">本套题下的答题足迹。</p>
    </header>

    <SkeletonList v-if="loading" variant="row" :rows="6" />

    <EmptyState
      v-else-if="records.length === 0"
      title="暂无答题记录"
      description="这套题目还没有作答记录。"
    />

    <template v-else>
      <ul class="record-list">
        <li v-for="record in records" :key="record.id" class="record-row">
          <span
            class="result-icon"
            :class="record.correct === null ? 'is-pending' : record.correct ? 'is-correct' : 'is-wrong'"
            :aria-label="record.correct === null ? '待自评' : record.correct ? '答对' : '答错'"
          >
            <CircleHelp v-if="record.correct === null" :size="18" :stroke-width="2" aria-hidden="true" />
            <Check v-else-if="record.correct" :size="18" :stroke-width="2.5" aria-hidden="true" />
            <X v-else :size="18" :stroke-width="2.5" aria-hidden="true" />
          </span>

          <div class="record-main">
            <div class="record-badges">
              <QuestionTypeBadge :type="record.type" />
              <span class="record-time font-mono">{{ record.createdAt }}</span>
            </div>
            <p class="record-content clamp-2">{{ record.content }}</p>
            <p class="record-meta">
              我的作答：<span class="font-mono answer-text">{{ record.userAnswer || '—' }}</span>
              <span class="meta-dot" aria-hidden="true">·</span>
              用时 {{ humanDuration(record.timeSpent) }}
            </p>
          </div>
        </li>
      </ul>
      <AppPagination v-model:page="page" :total="total" :size="size" />
    </template>
  </div>
</template>

<style scoped>
.records-page { max-width: 880px; }

.page-head { margin-bottom: 24px; }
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

.record-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
  margin-bottom: 24px;
}

.record-row {
  display: flex;
  gap: 16px;
  padding: 20px 0;
  background: transparent;
  border-bottom: 1px solid var(--border-200);
}

.record-row:last-child { border-bottom: none; }

.result-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  flex-shrink: 0;
  border-radius: 50%;
}

.result-icon.is-correct { background: var(--success-50); color: var(--success-600); }
.result-icon.is-wrong { background: var(--danger-50); color: var(--danger-600); }
.result-icon.is-pending { background: var(--accent-100); color: var(--accent-700); }

.record-main { flex: 1; min-width: 0; }

.record-badges {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}

.record-time { font-size: 12px; color: var(--text-500); }

.record-content {
  font-size: 15px;
  line-height: 24px;
  font-weight: 500;
  color: var(--text-900);
}

.record-meta {
  margin-top: 8px;
  font-size: 13px;
  color: var(--text-500);
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.answer-text {
  max-width: 280px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: inline-block;
  vertical-align: bottom;
  color: var(--text-700);
}

.meta-dot { color: var(--border-200); }
</style>
