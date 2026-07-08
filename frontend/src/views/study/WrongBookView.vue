<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import * as studyApi from '@/api/study'
import EmptyState from '@/components/EmptyState.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import QuestionSetGroupList from '@/components/QuestionSetGroupList.vue'
import type { RecordSetGroupVO, WrongSetGroupVO } from '@/types/api'

const router = useRouter()

const loading = ref(true)
const groups = ref<WrongSetGroupVO[]>([])
const resolved = ref<0 | 1>(0)

async function load() {
  loading.value = true
  try {
    groups.value = await studyApi.getWrongSets({ resolved: resolved.value })
  } catch {
    groups.value = []
  } finally {
    loading.value = false
  }
}

watch(resolved, load)
onMounted(load)

function open(group: RecordSetGroupVO | WrongSetGroupVO) {
  router.push({
    path: `/study/wrong-book/set/${group.taskId ?? 'none'}`,
    query: { name: group.name ?? '散题（未归入套题）', resolved: String(resolved.value) },
  })
}
</script>

<template>
  <div class="wrong-page">
    <header class="page-head">
      <h1 class="page-title font-display">错题本</h1>
      <p class="page-sub">按套题归类，每一套的错题都清清楚楚。</p>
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
    </div>

    <SkeletonList v-if="loading" variant="row" :rows="5" />

    <EmptyState
      v-else-if="groups.length === 0"
      :title="resolved === 0 ? '太棒了，没有待攻克的错题' : '还没有已解决的错题'"
      :description="resolved === 0 ? '保持手感，去题库继续精进吧。' : '错题重做答对后会自动归入这里。'"
    >
      <template #action>
        <button type="button" class="empty-cta" @click="router.push('/subjects')">去题库练习</button>
      </template>
    </EmptyState>

    <QuestionSetGroupList v-else mode="wrong" :groups="groups" @open="open" />
  </div>
</template>

<style scoped>
.wrong-page { max-width: 880px; }

.page-head { margin-bottom: 20px; }
.page-title { font-size: 28px; font-weight: 900; }
.page-sub { margin-top: 6px; font-size: 14px; color: var(--text-500); }

.toolbar {
  display: flex;
  align-items: center;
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
