<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { ArrowRight, Search } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import LearningPagination from '@/components/LearningPagination.vue'
import type { RecordSetGroupVO, WrongSetGroupVO } from '@/types/api'

const props = defineProps<{ mode: 'wrong' | 'records' }>()
const route = useRoute()
const subjectId = computed(() => Number(route.params.subjectId))
const loading = ref(true)
const error = ref('')
const search = ref('')
const resolved = ref<0 | 1>(0)
const page = ref(1)
const groups = ref<Array<WrongSetGroupVO | RecordSetGroupVO>>([])
let version = 0

async function load(): Promise<void> {
  const current = ++version
  loading.value = true
  error.value = ''
  try {
    const data = props.mode === 'wrong'
      ? await studyApi.getWrongSets({ subjectId: subjectId.value, resolved: resolved.value })
      : await studyApi.getRecordSets(subjectId.value)
    if (current === version) groups.value = data
  } catch (cause) {
    if (current === version) error.value = cause instanceof Error ? cause.message : '加载失败，请重试'
  } finally {
    if (current === version) loading.value = false
  }
}

watch(
  [subjectId, resolved],
  () => {
    page.value = 1
    void load()
  },
  { immediate: true },
)

watch(search, () => {
  page.value = 1
})

const filtered = computed(() =>
  groups.value.filter((group) =>
    (group.name || '散题').toLocaleLowerCase().includes(search.value.trim().toLocaleLowerCase()),
  ),
)
const visible = computed(() => filtered.value.slice((page.value - 1) * 10, page.value * 10))

const recordSummary = computed(() => {
  if (props.mode !== 'records') return null
  const total = filtered.value.reduce((s, g) => s + (g as RecordSetGroupVO).recordCount, 0)
  const correct = filtered.value.reduce((s, g) => s + (g as RecordSetGroupVO).correctCount, 0)
  const rate = total > 0 ? Math.round((correct / total) * 100) : 0
  return { total, correct, rate }
})

function accuracyOf(group: RecordSetGroupVO): number {
  return group.recordCount > 0 ? Math.round((group.correctCount / group.recordCount) * 100) : 0
}

function link(group: WrongSetGroupVO | RecordSetGroupVO) {
  const base = props.mode === 'wrong' ? 'wrong-book' : 'records'
  return {
    path: `/subjects/${subjectId.value}/${base}/set/${group.taskId ?? 'none'}`,
    query: { name: group.name || '散题（未归入套题）' },
  }
}
</script>

<template>
  <div
    class="subject-history"
    :data-testid="mode === 'wrong' ? 'subject-wrong-page' : 'subject-records-page'"
    :data-state="loading ? 'loading' : error ? 'error' : visible.length ? 'ready' : 'empty'"
  >
    <LearningPageHeader :title="mode === 'wrong' ? '学科错题本' : '学科学习记录'" />

    <div class="action-bar">
      <div v-if="mode === 'wrong'" class="status-tabs" role="group" aria-label="错题状态">
        <button
          v-for="state in ([0, 1] as const)"
          :key="state"
          type="button"
          class="s-tab"
          :class="{ 'is-on': resolved === state }"
          :aria-pressed="resolved === state"
          @click="resolved = state"
        >
          {{ state ? '已解决' : '待攻克' }}
        </button>
      </div>

      <label class="search-box">
        <Search :size="17" aria-hidden="true" />
        <input v-model="search" type="search" aria-label="搜索套题" placeholder="搜索套题" />
      </label>

      <div v-if="mode === 'records' && !loading && !error && recordSummary" class="bar-actions">
        <span class="bar-meta" role="status">
          累计 {{ recordSummary.total }} 条 · 正确率 {{ recordSummary.rate }}%
        </span>
      </div>
    </div>

    <div v-if="loading" class="card-stack" role="status" aria-label="加载套题记录" aria-busy="true">
      <div v-for="i in 3" :key="i" class="floating-card hist-skeleton">
        <el-skeleton :rows="2" animated />
      </div>
    </div>

    <div v-else-if="error" class="learning-error" role="alert">
      <span>{{ error }}</span>
      <button class="learning-button is-outline" type="button" @click="load">重新加载</button>
    </div>

    <template v-else>
      <div v-if="visible.length" class="card-stack">
        <RouterLink
          v-for="group in visible"
          :key="group.taskId ?? 'none'"
          :to="link(group)"
          class="floating-card hist-card"
        >
          <div class="hist-copy">
            <h2>{{ group.name || '散题（未归入套题）' }}</h2>
          </div>

          <template v-if="mode === 'wrong'">
            <span class="state-tag" :class="resolved ? 'is-done' : 'is-pending'">
              {{ (group as WrongSetGroupVO).wrongCount }} 题{{ resolved ? '已解决' : '待攻克' }}
            </span>
          </template>
          <template v-else>
            <span class="hist-stat">
              <span>
                {{ (group as RecordSetGroupVO).recordCount }} 条 · 答对 {{ (group as RecordSetGroupVO).correctCount }} 次
              </span>
              <span class="state-tag is-done">{{ accuracyOf(group as RecordSetGroupVO) }}%</span>
            </span>
          </template>

          <span class="hist-enter">
            {{ mode === 'wrong' ? '查看' : '详情' }}
            <ArrowRight :size="15" aria-hidden="true" />
          </span>
        </RouterLink>
      </div>

      <div v-else class="floating-card history-empty" role="status">
        {{
          search.trim()
            ? '未找到匹配套题'
            : mode === 'wrong'
              ? '本学科暂无错题'
              : '本学科暂无学习记录'
        }}
      </div>

      <LearningPagination :page="page" :total="filtered.length" :size="10" unit="套" @update:page="page = $event" />
    </template>
  </div>
</template>

<style scoped>
.subject-history { min-width: 0; }

.action-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: clamp(10px, 1.2vw, 16px);
  min-height: 44px;
  margin-bottom: 24px;
}

.status-tabs {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.s-tab {
  height: 44px;
  padding: 0 16px;
  border-radius: 10px;
  border: 1px solid var(--cw-border, var(--border-200));
  background: var(--cw-card, var(--bg-surface));
  box-shadow: var(--cw-control-shadow, none);
  font-size: 14px;
  font-weight: 500;
  color: var(--text-700);
  cursor: pointer;
  transition: border-color 150ms ease, background-color 150ms ease, color 150ms ease;
}

.s-tab:hover {
  background: var(--cw-sunken, var(--surface-sunken));
  border-color: var(--cw-border-hover, var(--border-200));
  color: var(--text-900);
}

.s-tab.is-on {
  border-color: #18181b;
  background: #18181b;
  color: #ffffff;
  font-weight: 600;
}

html.dark .s-tab.is-on {
  border-color: #f4f4f5;
  background: #f4f4f5;
  color: #18181b;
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

.bar-actions { margin-left: auto; }
.bar-meta {
  font-size: clamp(13px, 0.92vw, 14px);
  color: var(--cw-text-muted, var(--text-500));
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.card-stack {
  display: flex;
  flex-direction: column;
  gap: clamp(14px, 1.5vw, 18px);
}

.floating-card {
  background: var(--cw-card, var(--bg-surface));
  border: 1px solid var(--cw-border, var(--border-200));
  border-radius: 16px;
  box-shadow: var(--cw-card-shadow, var(--shadow-card));
}

.hist-card {
  padding: clamp(18px, 1.7vw, 24px) clamp(22px, 2.1vw, 30px);
  display: grid;
  grid-template-columns: minmax(220px, 1.4fr) auto auto;
  align-items: center;
  gap: 14px clamp(20px, 2.5vw, 40px);
  text-decoration: none;
  color: var(--text-700);
  transition: transform 200ms cubic-bezier(0.22, 1, 0.36, 1), box-shadow 200ms cubic-bezier(0.22, 1, 0.36, 1), border-color 180ms ease;
}

.hist-card:hover {
  transform: translateY(-3px);
  box-shadow: var(--cw-card-shadow-hover, var(--shadow-lift));
  border-color: var(--cw-border-hover, var(--border-200));
}

.hist-copy { min-width: 0; }
.hist-copy h2 {
  margin: 0;
  font-size: clamp(15.5px, 1.1vw, 17px);
  font-weight: 600;
  line-height: 1.55;
  color: var(--text-900);
  overflow-wrap: anywhere;
  transition: color 150ms ease;
}

.hist-card:hover .hist-copy h2 { color: var(--text-900); }

.hist-stat {
  font-size: 14px;
  color: var(--text-700);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  display: inline-flex;
  align-items: center;
  gap: 12px;
}

.state-tag {
  padding: 4px 11px;
  border-radius: 999px;
  font-size: 12.5px;
  font-weight: 600;
  white-space: nowrap;
}

.state-tag.is-pending { background: var(--danger-50); color: var(--danger-600); }
.state-tag.is-done { background: var(--cw-sunken, var(--surface-sunken)); color: var(--text-700); }

.hist-enter {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--text-900);
  white-space: nowrap;
}

.hist-skeleton { padding: 20px 24px; }

.history-empty {
  padding: 56px 24px;
  text-align: center;
  color: var(--cw-text-muted, var(--text-500));
  font-size: 14.5px;
}

@media (max-width: 900px) {
  .hist-card { grid-template-columns: minmax(0, 1fr) auto; }
  .hist-enter { display: none; }
}

@media (prefers-reduced-motion: reduce) {
  .hist-card { transition: none !important; }
  .hist-card:hover { transform: none; }
}
</style>
