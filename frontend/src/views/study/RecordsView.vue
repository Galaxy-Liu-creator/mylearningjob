<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Check, CircleHelp, X } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import AppPagination from '@/components/AppPagination.vue'
import EmptyState from '@/components/EmptyState.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import { humanDuration } from '@/utils/format'
import type { StudyRecordVO } from '@/types/api'

const router = useRouter()

const loading = ref(true)
const records = ref<StudyRecordVO[]>([])
const total = ref(0)
const page = ref(1)
const size = 10

async function load() {
  loading.value = true
  try {
    const result = await studyApi.getRecords(page.value, size)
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
      <h1 class="page-title font-display">学习记录</h1>
      <p class="page-sub">您走过的每一步，都有迹可循。</p>
    </header>

    <SkeletonList v-if="loading" variant="row" :rows="6" />

    <EmptyState
      v-else-if="records.length === 0"
      title="还没有答题记录"
      description="完成第一道题，就能在这里看到学习足迹。"
    >
      <template #action>
        <button type="button" class="empty-cta" @click="router.push('/bank')">开始第一题</button>
      </template>
    </EmptyState>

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
.page-title { font-size: 28px; font-weight: 900; }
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
  padding: 20px 24px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
}

.result-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  flex-shrink: 0;
  border-radius: 50%;
}

.result-icon.is-correct { background: #EDF6F1; color: var(--success-600); }
.result-icon.is-wrong { background: #FBF0EF; color: var(--danger-600); }
.result-icon.is-pending { background: var(--accent-100); color: #8A6519; }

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

.empty-cta {
  height: 44px;
  padding: 0 22px;
  border-radius: var(--radius-md);
  background: var(--primary-600);
  color: #fff;
  font-size: 14px;
  font-weight: 500;
  transition: background-color var(--dur-fast) var(--ease-out);
}

.empty-cta:hover { background: var(--primary-700); }
</style>
