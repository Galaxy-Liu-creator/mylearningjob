<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { ArrowRight, BookOpen, Play, Search } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import { getSubjects, type SubjectVO } from '@/api/subject'
import EmptyState from '@/components/EmptyState.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import '@/styles/revision-workspace.css'
import type { WrongSetGroupVO } from '@/types/api'

const loading = ref(true)
const groupError = ref(false)
const subjectError = ref(false)
const groups = ref<Record<0 | 1, WrongSetGroupVO[]>>({ 0: [], 1: [] })
const subjects = ref<SubjectVO[]>([])
const resolved = ref<0 | 1>(0)
const subjectId = ref<number | ''>('')
const keyword = ref('')
let version = 0

const keyOf = (group: WrongSetGroupVO) => String(group.taskId ?? 'none')
const nameOf = (group: WrongSetGroupVO) => group.name ?? '散题（未归入套题）'
const counts = computed(() => ({
  0: groups.value[0].reduce((sum, g) => sum + g.wrongCount, 0),
  1: groups.value[1].reduce((sum, g) => sum + g.wrongCount, 0),
}))
const visibleGroups = computed(() =>
  groups.value[resolved.value].filter((g) =>
    nameOf(g).toLocaleLowerCase().includes(keyword.value.trim().toLocaleLowerCase()),
  ),
)
const destination = (group: WrongSetGroupVO) => ({
  path: `/study/wrong-book/set/${group.taskId ?? 'none'}`,
  query: {
    name: nameOf(group),
    resolved: String(resolved.value),
    ...(subjectId.value ? { subjectId: String(subjectId.value) } : {}),
  },
})

async function loadSubjects() {
  subjectError.value = false
  try {
    subjects.value = (await getSubjects()).filter((s) => s.status === 1)
  } catch {
    subjectError.value = true
  }
}

async function load() {
  const requestVersion = ++version
  loading.value = true
  groupError.value = false
  try {
    const [pending, completed] = await Promise.all([
      studyApi.getWrongSets({ resolved: 0, subjectId: subjectId.value || undefined }),
      studyApi.getWrongSets({ resolved: 1, subjectId: subjectId.value || undefined }),
    ])
    if (requestVersion !== version) return
    groups.value = { 0: pending, 1: completed }
  } catch {
    if (requestVersion === version) groupError.value = true
  } finally {
    if (requestVersion === version) loading.value = false
  }
}

watch([resolved, subjectId], load)
onMounted(() => {
  void load()
  void loadSubjects()
})
</script>

<template>
  <div
    class="learning-page revision-surface wrong-book-page"
    data-testid="wrong-book-page"
    :data-state="loading ? 'loading' : groupError ? 'error' : subjectError ? 'partial' : visibleGroups.length ? 'ready' : 'empty'"
  >
    <LearningPageHeader title="错题本" />
    <div class="wrong-book-heading" data-testid="wrong-book-heading">
      <div class="revision-tabs" role="group" aria-label="错题状态">
        <button type="button" :aria-pressed="resolved === 0" data-testid="wrong-status-pending" @click="resolved = 0">
          待攻克<span>{{ loading || groupError ? '—' : counts[0] }}</span>
        </button>
        <button type="button" :aria-pressed="resolved === 1" data-testid="wrong-status-resolved" @click="resolved = 1">
          已解决<span>{{ loading || groupError ? '—' : counts[1] }}</span>
        </button>
      </div>
      <RouterLink to="/study/review" class="learning-button" data-testid="wrong-start-review">
        <Play :size="16" aria-hidden="true" />开始复习<ArrowRight :size="16" aria-hidden="true" />
      </RouterLink>
    </div>

    <div class="revision-toolbar">
      <label class="learning-field">
        <Search :size="18" aria-hidden="true" />
        <input v-model="keyword" type="search" aria-label="搜索套题名称" placeholder="搜索套题" />
      </label>
      <label class="revision-select">
        <span class="visually-hidden">学科</span>
        <select v-model="subjectId" aria-label="学科" :disabled="subjectError">
          <option value="">全部学科</option>
          <option v-for="subject in subjects" :key="subject.id" :value="subject.id">{{ subject.name }}</option>
        </select>
      </label>
    </div>

    <div v-if="subjectError" class="learning-error" role="alert">
      <span>学科筛选加载失败。</span>
      <button type="button" class="learning-button is-outline" @click="loadSubjects">重试筛选</button>
    </div>
    <div v-if="groupError" class="learning-error" role="alert">
      <span>错题加载失败。</span>
      <button type="button" class="learning-button is-outline" data-testid="wrong-book-retry" @click="load">重新加载</button>
    </div>
    <SkeletonList v-else-if="loading" role="status" variant="row" :rows="4" />
    <EmptyState
      v-else-if="!visibleGroups.length"
      :title="keyword ? '未找到套题' : resolved === 0 ? '暂无待攻克错题' : '暂无已解决错题'"
    >
      <template #action>
        <button v-if="keyword" type="button" class="learning-button is-outline" @click="keyword = ''">清除搜索</button>
        <RouterLink v-else to="/subjects" class="learning-button">
          浏览学科<ArrowRight :size="16" aria-hidden="true" />
        </RouterLink>
      </template>
    </EmptyState>

    <!-- 直接点击进入对应套题错题详情（不展开/收起手风琴） -->
    <div v-else class="wrong-groups">
      <RouterLink
        v-for="group in visibleGroups"
        :key="keyOf(group)"
        :to="destination(group)"
        class="wrong-group-card learning-panel glass-surface"
        :data-group-id="keyOf(group)"
        data-testid="wrong-group-link"
      >
        <span class="wrong-group-icon" aria-hidden="true"><BookOpen :size="19" /></span>
        <div class="wrong-group-main">
          <strong class="wrong-group-name">{{ nameOf(group) }}</strong>
          <span class="wrong-group-meta">{{ resolved === 0 ? '待攻克套题错题' : '已解决套题错题' }}</span>
        </div>
        <span class="wrong-group-count" :class="{ 'is-pending': resolved === 0 }">
          {{ group.wrongCount }} 题
        </span>
        <span class="wrong-group-enter">
          进入错题
          <ArrowRight :size="15" aria-hidden="true" />
        </span>
      </RouterLink>
    </div>
  </div>
</template>

<style scoped>
.wrong-book-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px 16px;
  margin-bottom: 20px;
  border-bottom: 1px solid var(--border-200);
}
.wrong-book-heading .revision-tabs { margin: 0; border-bottom: 0; }
.wrong-book-heading > .learning-button { transform: translateY(-6px); }

.wrong-groups {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
}

.wrong-group-card {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 20px 24px;
  text-decoration: none;
  color: var(--text-700);
  transition: transform 160ms var(--ease-out), border-color 160ms ease, box-shadow 160ms ease;
}

.wrong-group-card:hover {
  transform: translateY(-1px);
  border-color: var(--ring-hover);
  box-shadow: var(--shadow-lift);
}

.wrong-group-card:focus-visible {
  outline: 2px solid var(--primary-600);
  outline-offset: 2px;
}

.wrong-group-icon {
  width: 40px;
  height: 40px;
  border-radius: 10px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  background: var(--surface-raised);
  border: 1px solid var(--border-200);
  color: var(--text-900);
}

.wrong-group-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.wrong-group-name {
  color: var(--text-900);
  font: 700 16.5px/1.5 var(--font-display);
  overflow-wrap: anywhere;
}

.wrong-group-meta {
  font-size: 12px;
  color: var(--text-500);
}

.wrong-group-count {
  padding: 3px 10px;
  border-radius: 6px;
  background: var(--surface-raised);
  border: 1px solid var(--border-200);
  color: var(--text-700);
  font-family: var(--font-mono);
  font-size: 12.5px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.wrong-group-count.is-pending {
  background: var(--danger-50);
  border-color: var(--danger-200);
  color: var(--danger-600);
}

.wrong-group-enter {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-500);
  white-space: nowrap;
  transition: color 150ms ease, transform 150ms var(--ease-out);
}

.wrong-group-card:hover .wrong-group-enter {
  color: var(--text-900);
  transform: translateX(2px);
}

.visually-hidden {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
}

@media (max-width: 760px) {
  .wrong-group-card { gap: 12px; padding: 16px; }
  .wrong-group-enter { display: none; }
}
</style>
