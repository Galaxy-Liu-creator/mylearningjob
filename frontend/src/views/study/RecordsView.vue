<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import * as studyApi from '@/api/study'
import EmptyState from '@/components/EmptyState.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import QuestionSetGroupList from '@/components/QuestionSetGroupList.vue'
import type { RecordSetGroupVO, WrongSetGroupVO } from '@/types/api'

const router = useRouter()

const loading = ref(true)
const groups = ref<RecordSetGroupVO[]>([])

async function load() {
  loading.value = true
  try {
    groups.value = await studyApi.getRecordSets()
  } catch {
    groups.value = []
  } finally {
    loading.value = false
  }
}

function open(group: RecordSetGroupVO | WrongSetGroupVO) {
  router.push({
    path: `/study/records/set/${group.taskId ?? 'none'}`,
    query: { name: group.name ?? '散题（未归入套题）' },
  })
}

onMounted(load)
</script>

<template>
  <div class="records-page">
    <header class="page-head">
      <h1 class="page-title font-display">学习记录</h1>
      <p class="page-sub">按套题归类，点开任意一套查看具体作答。</p>
    </header>

    <SkeletonList v-if="loading" variant="row" :rows="5" />

    <EmptyState
      v-else-if="groups.length === 0"
      title="还没有答题记录"
      description="完成第一道题，就能在这里看到学习足迹。"
    >
      <template #action>
        <button type="button" class="empty-cta" @click="router.push('/subjects')">开始第一题</button>
      </template>
    </EmptyState>

    <QuestionSetGroupList v-else mode="records" :groups="groups" @open="open" />
  </div>
</template>

<style scoped>
.records-page { max-width: 880px; }

.page-head { margin-bottom: 24px; }
.page-title { font-size: 28px; font-weight: 900; }
.page-sub { margin-top: 6px; font-size: 14px; color: var(--text-500); }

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
