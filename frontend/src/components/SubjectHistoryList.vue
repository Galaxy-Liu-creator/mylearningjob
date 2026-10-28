<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { Search } from 'lucide-vue-next'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import LearningPagination from '@/components/LearningPagination.vue'
import { getRecordSets, getWrongSets } from '@/api/study'
import type { RecordSetGroupVO, WrongSetGroupVO } from '@/types/api'
const props = defineProps<{ mode: 'wrong' | 'records' }>()
const route = useRoute()
const subjectId = computed(() => Number(route.params.subjectId))
const loading = ref(true), error = ref(''), search = ref(''), page = ref(1), resolved = ref<0 | 1>(0)
const groups = ref<(RecordSetGroupVO | WrongSetGroupVO)[]>([])
const filtered = computed(() => groups.value.filter(g => (g.name || '散题（未归入套题）').toLocaleLowerCase().includes(search.value.trim().toLocaleLowerCase())))
const visible = computed(() => filtered.value.slice((page.value - 1) * 10, page.value * 10))
let version = 0
async function load() {
  const current = ++version
  loading.value = true; error.value = ''
  try {
    const data = props.mode === 'wrong' ? await getWrongSets({ subjectId: subjectId.value, resolved: resolved.value }) : await getRecordSets(subjectId.value)
    if (current === version) groups.value = data
  } catch (cause) { if (current === version) error.value = cause instanceof Error ? cause.message : '读取失败，请重试' }
  finally { if (current === version) loading.value = false }
}
watch([subjectId, resolved, () => props.mode], () => { page.value = 1; groups.value = []; load() }, { immediate: true })
watch(search, () => { page.value = 1 })
function link(group: RecordSetGroupVO | WrongSetGroupVO) {
  return { path: `/subjects/${subjectId.value}/${props.mode === 'wrong' ? 'wrong-book' : 'records'}/set/${group.taskId ?? 'none'}`, query: { name: group.name ?? '散题（未归入套题）', ...(props.mode === 'wrong' ? { resolved: String(resolved.value) } : {}) } }
}
</script>
<template>
  <div class="subject-history" :data-testid="mode === 'wrong' ? 'subject-wrong-page' : 'subject-records-page'" :data-state="loading ? 'loading' : error ? 'error' : visible.length ? 'ready' : 'empty'">
    <LearningPageHeader :title="mode === 'wrong' ? '学科错题本' : '学科学习记录'" />
    <div class="history-toolbar">
      <div v-if="mode === 'wrong'" class="history-tabs" role="group" aria-label="错题状态"><button v-for="state in [0,1]" :key="state" type="button" :aria-pressed="resolved === state" @click="resolved = state as 0 | 1">{{ state ? '已解决' : '待攻克' }}</button></div>
      <label class="learning-field"><Search :size="18" aria-hidden="true" /><input v-model="search" type="search" aria-label="搜索套题" placeholder="搜索套题" /></label>
    </div>
    <el-skeleton v-if="loading" :rows="6" animated aria-label="加载套题记录" />
    <div v-else-if="error" class="learning-error" role="alert">{{ error }}<button class="learning-button is-outline" type="button" @click="load">重新加载</button></div>
    <template v-else>
      <ul v-if="visible.length" class="history-list"><li v-for="group in visible" :key="group.taskId ?? 'none'">
        <RouterLink :to="link(group)"><div class="history-copy"><h2>{{ group.name || '散题（未归入套题）' }}</h2><p>{{ mode === 'wrong' ? (group as WrongSetGroupVO).lastWrongAt : (group as RecordSetGroupVO).lastAt }}</p></div><span v-if="mode === 'wrong'">{{ (group as WrongSetGroupVO).wrongCount }} 题</span><span v-else>{{ (group as RecordSetGroupVO).recordCount }} 条 · 答对 {{ (group as RecordSetGroupVO).correctCount }} 次</span></RouterLink>
      </li></ul>
      <p v-else class="history-empty" role="status">{{ search.trim() ? '未找到匹配套题' : mode === 'wrong' ? '本学科暂无错题' : '本学科暂无学习记录' }}</p>
      <LearningPagination :page="page" :total="filtered.length" :size="10" unit="套" @update:page="page = $event" />
    </template>
  </div>
</template>
<style scoped>
.history-toolbar { display:flex; flex-wrap:wrap; align-items:center; gap:16px; margin-bottom:24px; }
.history-toolbar .learning-field { flex:1; max-width:560px; }
.history-tabs { display:flex; gap:8px; }
.history-tabs button { min-height:42px; padding:8px 18px; border:1px solid var(--border-200); border-radius:6px; background:var(--bg-surface); color:var(--text-700); font-size:14px; }
.history-tabs button[aria-pressed='true'] { background:var(--primary-50); color:var(--primary-700); border-color:var(--primary-600); }
.history-list { list-style:none; padding:0; margin:0; border-top:1px solid var(--border-200); }
.history-list a { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; gap:16px; padding:24px 0; border-bottom:1px solid var(--border-200); color:var(--text-700); text-decoration:none; font-size:14px; }
.history-copy { min-width:0; flex:1; }
.history-copy h2 { margin:0; font-size:17px; line-height:1.7; color:var(--text-900); overflow-wrap:anywhere; }
.history-copy p { margin:10px 0 0; font-size:13px; color:var(--text-500); }
.history-list a:hover h2 { color:var(--primary-700); text-decoration:underline; text-underline-offset:4px; }
.history-empty { padding:56px 0; text-align:center; color:var(--text-500); }
.learning-error { color:var(--text-900); }
</style>
