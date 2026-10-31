<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { Plus, Search } from 'lucide-vue-next'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import LearningPagination from '@/components/LearningPagination.vue'
import ConfirmModal from '@/components/ConfirmModal.vue'
import { getSubjectSets } from '@/api/subject'
import { useSetLaunch } from '@/composables/useSetLaunch'
import type { QuestionSetVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const subjectId = computed(() => Number(route.params.subjectId))
const sets = ref<QuestionSetVO[]>([])
const loading = ref(true)
const loadError = ref('')
const search = ref('')
const page = ref(1)
const size = 10
const listStart = ref<HTMLElement | null>(null)
async function changePage(value: number) {
  page.value = value
  await nextTick()
  listStart.value?.scrollIntoView({ block: 'start' })
  listStart.value?.focus({ preventScroll: true })
}
const filtered = computed(() => sets.value.filter(set => set.name.toLocaleLowerCase().includes(search.value.trim().toLocaleLowerCase())))
const questionTotal = computed(() => filtered.value.reduce((sum, set) => sum + set.questionCount, 0))
const visible = computed(() => filtered.value.slice((page.value - 1) * size, page.value * size))
const { pending, running, busy, error, launch, confirm, cancel } = useSetLaunch()
let loadVersion = 0
async function loadSets() {
  const current = ++loadVersion
  loading.value = true
  loadError.value = ''
  try {
    const data = await getSubjectSets(subjectId.value)
    if (current === loadVersion) sets.value = data
  } catch (cause) {
    if (current === loadVersion) loadError.value = cause instanceof Error ? cause.message : '加载套题失败，请重试'
  } finally {
    if (current === loadVersion) loading.value = false
  }
}
watch(subjectId, () => { page.value = 1; search.value = ''; sets.value = []; cancel(); loadSets() }, { immediate: true })
watch(search, () => { page.value = 1 })
function target(set: QuestionSetVO) { return { taskId: set.taskId, title: set.name, subjectId: subjectId.value } }
function random(set: QuestionSetVO) { router.push({ path: `/subjects/${subjectId.value}/practice`, query: { setId: String(set.taskId) } }) }
function upload() { router.push({ path: '/import/upload', query: { subjectId: String(subjectId.value), importType: 'QUESTION_BANK' } }) }
</script>

<template>
  <div class="subject-questions-view" data-testid="subject-questions-page" :data-state="loading ? 'loading' : loadError ? 'error' : filtered.length ? 'ready' : 'empty'">
    <LearningPageHeader title="学科题库" />
    <div class="set-toolbar">
      <label class="learning-field set-search"><Search :size="18" aria-hidden="true" /><input v-model="search" type="search" aria-label="搜索套题" placeholder="搜索套题" /></label>
      <button type="button" class="learning-button" @click="upload"><Plus :size="17" aria-hidden="true" />上传题库</button>
    </div>
    <p v-if="error && !pending" role="alert" class="learning-error">{{ error }}</p>
    <div v-if="loading" class="set-loading" role="status" aria-label="加载学科题库"><el-skeleton v-for="i in 3" :key="i" :rows="2" animated /></div>
    <div v-else-if="loadError" class="learning-error" role="alert">{{ loadError }}<button type="button" class="learning-button is-outline" @click="loadSets">重新加载</button></div>
    <template v-else>
      <p class="set-overview" role="status">{{ filtered.length }} 套 · 共 {{ questionTotal }} 道</p>
      <ul v-if="visible.length" ref="listStart" tabindex="-1" class="set-list">
        <li v-for="set in visible" :key="set.taskId" class="set-row" :data-set-id="set.taskId">
          <div class="set-copy">
            <h2><RouterLink :to="{ path: `/subjects/${subjectId}/sets/${set.taskId}`, query: { name: set.name } }">{{ set.name }}</RouterLink></h2>
            <p><span>{{ set.questionCount }} 题</span></p>
          </div>
          <div class="set-actions" :aria-label="set.name">
            <button type="button" class="learning-button is-outline" :disabled="busy" @click="launch(target(set))">{{ running?.taskId === set.taskId && running?.mode === 'practice' ? '准备中…' : '完整练习' }}</button>
            <button type="button" class="set-text-action" :disabled="busy" @click="random(set)">随机练习</button>
            <button type="button" class="set-text-action" :disabled="busy" @click="launch(target(set), 'review')">{{ running?.taskId === set.taskId && running?.mode === 'review' ? '加载中…' : '查看答案' }}</button>
          </div>
        </li>
      </ul>
      <div v-else class="set-empty"><p>{{ search.trim() ? '未找到匹配套题' : '暂无套题' }}</p><button v-if="search.trim()" type="button" class="learning-button is-outline" @click="search = ''">清除搜索</button><button v-else type="button" class="learning-button" @click="upload">上传题库</button></div>
      <LearningPagination :page="page" :total="filtered.length" :size="size" unit="套" @update:page="changePage" />
    </template>
    <ConfirmModal :open="!!pending" title="替换当前练习？" confirm-text="继续" :loading="busy" @confirm="confirm" @cancel="cancel"><p>当前练习尚未完成，继续将替换已有进度。</p><p v-if="error" class="launch-error" role="alert">{{ error }}</p></ConfirmModal>
  </div>
</template>

<style scoped>
.set-overview { margin: 0 0 16px; color: var(--text-500); font-size: 13px; font-variant-numeric: tabular-nums; }
.learning-error { color: var(--text-900); }
.subject-questions-view { min-width: 0; }
.set-toolbar { display: flex; align-items: center; gap: 12px; margin-bottom: 24px; }
.set-search { max-width: 560px; flex: 1; }
.set-search svg { flex-shrink: 0; }
.set-toolbar > button { margin-left: auto; }
.set-list { scroll-margin-top: 96px; list-style: none; padding: 0; margin: 0; border-top: 1px solid var(--border-200); }
.set-row { display: flex; align-items: center; justify-content: space-between; gap: 24px; padding: 24px 0; border-bottom: 1px solid var(--border-200); }
.set-copy { min-width: 0; flex: 1; }
.set-copy h2 { margin: 0; font-size: 17px; font-weight: 600; line-height: 1.6; overflow-wrap: anywhere; }
.set-copy h2 a { color: var(--text-900); text-decoration: none; }
.set-copy h2 a:hover { color: var(--primary-700); text-decoration: underline; text-underline-offset: 4px; }
.set-copy p { display: flex; flex-wrap: wrap; gap: 8px 20px; margin: 10px 0 0; color: var(--text-500); font-size: 13px; }
.set-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.set-actions .learning-button { padding-inline: 16px; }
.set-text-action { min-height: 42px; padding: 8px 10px; background: transparent; color: var(--primary-700); font-size: 14px; }
.set-text-action:hover:not(:disabled) { background: var(--primary-50); border-radius: 6px; }
.set-text-action:disabled { opacity: .55; cursor: wait; }
.set-loading { display: grid; gap: 32px; padding-top: 12px; }
.set-empty { padding: 56px 16px; text-align: center; color: var(--text-500); }
.set-empty p { margin-bottom: 20px; }
.launch-error { margin-top: 16px; padding: 12px; color: var(--text-900); background: var(--danger-50); border: 1px solid var(--danger-200); border-radius: 6px; }
@media (max-width: 1100px) { .set-row { align-items: flex-start; flex-direction: column; gap: 16px; } }
@media (max-width: 880px) { .set-toolbar > button { padding-inline: 14px; } }
.set-list { border: 1px solid var(--border-200); border-radius: 10px; background: var(--bg-surface); }
.set-row { padding: 20px 24px; }
.set-row:last-child { border-bottom: 0; }
.set-copy h2 { font-size: 16px; }
@media (max-width: 1180px) { .set-row { padding: 18px; } }
</style>
