<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { BookmarkX, Play } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import AppPagination from '@/components/AppPagination.vue'
import DifficultyStars from '@/components/DifficultyStars.vue'
import EmptyState from '@/components/EmptyState.vue'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import { usePracticeStore } from '@/stores/practice'
import type { FavoriteItemVO } from '@/types/api'

const router = useRouter()
const practiceStore = usePracticeStore()

const loading = ref(true)
const records = ref<FavoriteItemVO[]>([])
const total = ref(0)
const page = ref(1)
const size = 10
const busyId = ref<number | null>(null)

async function load() {
  loading.value = true
  try {
    const result = await studyApi.getFavorites(page.value, size)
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

async function redo(item: FavoriteItemVO) {
  busyId.value = item.questionId
  try {
    await practiceStore.startSingle(item.questionId, '收藏题重做')
    router.push('/practice')
  } finally {
    busyId.value = null
  }
}

async function remove(item: FavoriteItemVO) {
  busyId.value = item.questionId
  try {
    await studyApi.removeFavorite(item.questionId)
    ElMessage.success('已移出收藏')
    if (records.value.length === 1 && page.value > 1) page.value -= 1
    else await load()
  } finally {
    busyId.value = null
  }
}
</script>

<template>
  <div class="favorites-page">
    <header class="page-head">
      <h1 class="page-title font-display">我的收藏</h1>
      <p class="page-sub">珍藏的好题，值得反复咀嚼。</p>
    </header>

    <SkeletonList v-if="loading" variant="row" :rows="5" />

    <EmptyState
      v-else-if="records.length === 0"
      title="还没有收藏题目"
      description="练习时点亮收藏，把值得回味的好题放进口袋。"
    >
      <template #action>
        <button type="button" class="empty-cta" @click="router.push('/bank')">去题库逛逛</button>
      </template>
    </EmptyState>

    <template v-else>
      <ul class="item-list">
        <li v-for="item in records" :key="item.id" class="item-row">
          <div class="row-main">
            <div class="row-badges">
              <QuestionTypeBadge :type="item.type" />
              <DifficultyStars :value="item.difficulty" />
            </div>
            <p class="row-content clamp-2">{{ item.content }}</p>
            <p class="row-meta">{{ item.categoryName }} · 收藏于 {{ item.createdAt }}</p>
          </div>
          <div class="row-actions">
            <button type="button" class="action-btn is-primary" :disabled="busyId === item.questionId" @click="redo(item)">
              <Play :size="14" :stroke-width="2" aria-hidden="true" /> 重做
            </button>
            <button type="button" class="action-btn is-muted" :disabled="busyId === item.questionId" @click="remove(item)">
              <BookmarkX :size="14" :stroke-width="2" aria-hidden="true" /> 移出
            </button>
          </div>
        </li>
      </ul>
      <AppPagination v-model:page="page" :total="total" :size="size" />
    </template>
  </div>
</template>

<style scoped>
.favorites-page { max-width: 880px; }

.page-head { margin-bottom: 24px; }
.page-title { font-size: 28px; font-weight: 900; }
.page-sub { margin-top: 6px; font-size: 14px; color: var(--text-500); }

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
  padding: 20px 24px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  transition: transform var(--dur-base) var(--ease-out), box-shadow var(--dur-base) var(--ease-out);
}

.item-row:hover {
  transform: translateY(-2px);
  box-shadow: var(--shadow-lift);
}

.row-main { flex: 1; min-width: 0; }

.row-badges {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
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
.action-btn.is-muted:hover:not(:disabled) { background: #FBF0EF; border-color: var(--danger-600); color: var(--danger-600); }

.action-btn:disabled { opacity: 0.5; cursor: wait; }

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

@media (max-width: 768px) {
  .item-row { flex-direction: column; align-items: stretch; }
  .row-actions { flex-direction: row; }
}
</style>
