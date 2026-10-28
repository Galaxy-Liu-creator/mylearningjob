<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { ArrowLeft, ChevronDown, Download, Pencil } from 'lucide-vue-next'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import ConfirmModal from '@/components/ConfirmModal.vue'
import { downloadResourceSource, getResourceDetail, updateResource, type ResourceVO } from '@/api/resource'
import { saveBlobResponse } from '@/utils/request'

const route = useRoute()
const resourceId = computed(() => Number(route.params.resourceId))
const subjectId = computed(() => Number(route.params.subjectId))
const resource = ref<ResourceVO | null>(null)
const loading = ref(true)
const loadError = ref('')
const actionError = ref('')
const downloading = ref(false)
const expanded = ref(new Set<number>())
const sortedBlocks = computed(() => [...(resource.value?.blocks ?? [])].sort((a, b) => a.sort - b.sort))
const allExpanded = computed(() => sortedBlocks.value.length > 0 && sortedBlocks.value.every(block => expanded.value.has(block.id)))
const editVisible = ref(false)
const saving = ref(false)
const editError = ref('')
const editForm = reactive({ title: '', summary: '' })
let loadVersion = 0

async function loadResource() {
  const current = ++loadVersion
  loading.value = true
  loadError.value = ''
  actionError.value = ''
  resource.value = null
  editVisible.value = false
  try {
    const data = await getResourceDetail(resourceId.value)
    if (current !== loadVersion) return
    resource.value = data
    expanded.value = new Set(data.blocks.map(block => block.id))
  } catch (cause) {
    if (current === loadVersion) loadError.value = cause instanceof Error ? cause.message : '加载资源失败，请重试'
  } finally {
    if (current === loadVersion) loading.value = false
  }
}
watch(resourceId, loadResource, { immediate: true })

function toggleBlock(id: number) {
  const next = new Set(expanded.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  expanded.value = next
}
function toggleAll() {
  expanded.value = allExpanded.value ? new Set() : new Set(sortedBlocks.value.map(block => block.id))
}
async function downloadSource() {
  if (downloading.value || !resource.value?.canDownloadSource || !resource.value.sourceStoredFileId) return
  const current = loadVersion
  const source = resource.value
  downloading.value = true
  actionError.value = ''
  try {
    const response = await downloadResourceSource(source.sourceStoredFileId!)
    saveBlobResponse(response, `${source.title}.bin`)
  } catch (cause) {
    if (current === loadVersion) actionError.value = cause instanceof Error ? cause.message : '下载失败，请重试'
  } finally {
    downloading.value = false
  }
}
function openEdit() {
  if (!resource.value?.canEdit || saving.value) return
  editForm.title = resource.value.title
  editForm.summary = resource.value.summary ?? ''
  editError.value = ''
  editVisible.value = true
}
async function saveEdit() {
  if (!resource.value?.canEdit || saving.value) return
  if (!editForm.title.trim()) { editError.value = '请输入资源标题'; return }
  const current = loadVersion
  const id = resource.value.id
  saving.value = true
  editError.value = ''
  try {
    const data = await updateResource(id, { title: editForm.title.trim(), summary: editForm.summary.trim() || undefined })
    if (current === loadVersion) { resource.value = data; editVisible.value = false }
  } catch (cause) {
    if (current === loadVersion) editError.value = cause instanceof Error ? cause.message : '保存失败，请重试'
  } finally {
    saving.value = false
  }
}
function formatDate(value: string) { return value.slice(0, 10) }
</script>

<template>
  <div id="resource-document-top" class="resource-detail" data-testid="resource-detail-page" :data-state="loading ? 'loading' : loadError ? 'error' : 'ready'">
    <LearningPageHeader :title="resource?.title || '学习资源详情'" />
    <div class="resource-actions">
      <RouterLink :to="`/subjects/${subjectId}/resources`" class="learning-text-link"><ArrowLeft :size="16" aria-hidden="true" />资源列表</RouterLink>
      <div v-if="resource" class="resource-action-buttons">
        <button v-if="resource.canEdit" type="button" class="learning-button is-outline" @click="openEdit"><Pencil :size="16" aria-hidden="true" />编辑信息</button>
        <button v-if="resource.canDownloadSource && resource.sourceStoredFileId" type="button" class="learning-button" :disabled="downloading" @click="downloadSource"><Download :size="16" aria-hidden="true" />{{ downloading ? '下载中…' : '下载原文件' }}</button>
      </div>
    </div>
    <el-skeleton v-if="loading" :rows="8" animated class="resource-skeleton" aria-label="加载学习资源" />
    <div v-else-if="loadError" class="learning-error" role="alert">{{ loadError }}<button type="button" class="learning-button is-outline" @click="loadResource">重新加载</button></div>
    <template v-else-if="resource">
      <div v-if="actionError" class="learning-error" role="alert">{{ actionError }}<button type="button" class="learning-button is-outline" :disabled="downloading" @click="downloadSource">重试下载</button></div>
      <header class="resource-document">
        <h2>{{ resource.title }}</h2>
        <p class="resource-meta"><span>{{ resource.blocks.length }} 个知识板块</span><time :datetime="resource.createdAt.replace(' ', 'T')">{{ formatDate(resource.createdAt) }}</time></p>
        <p v-if="resource.summary" class="resource-summary">{{ resource.summary }}</p>
      </header>
      <div v-if="sortedBlocks.length" class="block-toolbar"><button type="button" class="block-all" :aria-expanded="allExpanded" @click="toggleAll">{{ allExpanded ? '全部收起' : '全部展开' }}</button></div>
      <section v-for="block in sortedBlocks" :key="block.id" class="resource-block" :data-block-id="block.id">
        <h3 class="block-heading">
          <button type="button" :aria-expanded="expanded.has(block.id)" :aria-controls="`resource-block-${block.id}`" @click="toggleBlock(block.id)">
            <span>{{ block.title }}</span><span v-if="block.pageRange" class="block-pages">第 {{ block.pageRange }} 页</span><ChevronDown :size="18" aria-hidden="true" />
          </button>
        </h3>
        <div v-show="expanded.has(block.id)" :id="`resource-block-${block.id}`" class="block-body">
          <p v-if="block.summary" class="block-summary">{{ block.summary }}</p>
          <section v-if="block.keyPoints?.length" class="block-section"><h4>关键点</h4><ul><li v-for="(point, index) in block.keyPoints" :key="index">{{ point }}</li></ul></section>
          <section v-if="block.examples?.length" class="block-section"><h4>示例</h4><ul><li v-for="(example, index) in block.examples" :key="index">{{ example }}</li></ul></section>
        </div>
      </section>
      <p v-if="!sortedBlocks.length" class="empty-content" role="status">暂无知识板块</p>
      <a v-if="sortedBlocks.length > 2" href="#resource-document-top" class="learning-text-link back-to-top">返回顶部</a>
    </template>
    <ConfirmModal :open="editVisible" title="编辑资源信息" confirm-text="保存" :loading="saving" @confirm="saveEdit" @cancel="editVisible = false">
      <form class="resource-edit-form" @submit.prevent="saveEdit">
        <p v-if="editError" class="edit-error" role="alert">{{ editError }}</p>
        <label for="resource-edit-title">标题</label>
        <input id="resource-edit-title" v-model="editForm.title" :disabled="saving" maxlength="255" required autocomplete="off" />
        <span class="field-count">{{ editForm.title.length }} / 255</span>
        <label for="resource-edit-summary">摘要</label>
        <textarea id="resource-edit-summary" v-model="editForm.summary" :disabled="saving" maxlength="2000" rows="5" />
        <span class="field-count">{{ editForm.summary.length }} / 2000</span>
      </form>
    </ConfirmModal>
  </div>
</template>

<style scoped>
.learning-error { color: var(--text-900); }
.resource-detail { min-width: 0; }
.resource-actions { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 16px; margin-bottom: 28px; }
.resource-action-buttons { display: flex; flex-wrap: wrap; gap: 10px; margin-left: auto; }
.resource-document { padding-bottom: 28px; border-bottom: 1px solid var(--border-200); }
.resource-document h2 { margin: 0; font-size: 20px; line-height: 1.6; font-weight: 600; color: var(--text-900); overflow-wrap: anywhere; }
.resource-meta { display: flex; flex-wrap: wrap; gap: 8px 20px; font-size: 13px; color: var(--text-500); margin: 12px 0 0; }
.resource-summary, .block-summary { margin: 16px 0 0; max-width: 72ch; font-size: 15px; line-height: 1.9; color: var(--text-700); white-space: pre-wrap; overflow-wrap: anywhere; }
.block-toolbar { display: flex; justify-content: flex-end; padding-top: 12px; }
.block-all { min-height: 40px; padding: 8px 0 8px 16px; background: transparent; color: var(--primary-700); font-size: 14px; }
.resource-block { border-bottom: 1px solid var(--border-200); }
.block-heading { margin: 0; }
.block-heading button { display: flex; align-items: center; gap: 16px; width: 100%; padding: 22px 0; border: 0; background: transparent; text-align: left; color: var(--text-900); font-size: 16px; line-height: 1.6; font-weight: 600; }
.block-heading button > span:first-child { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.block-heading svg { flex-shrink: 0; transition: transform 160ms ease; color: var(--text-500); }
.block-heading [aria-expanded='true'] svg { transform: rotate(180deg); }
.block-pages { flex-shrink: 0; color: var(--text-500); font-size: 13px; font-weight: 400; }
.block-body { padding-bottom: 28px; }
.block-body > .block-summary { margin-top: 0; }
.block-section { margin-top: 20px; max-width: 72ch; }
.block-section h4 { margin: 0 0 8px; font-size: 13px; color: var(--text-500); font-weight: 600; }
.block-section ul { margin: 0; padding-left: 20px; font-size: 15px; line-height: 1.9; color: var(--text-700); }
.block-section li { margin-block: 6px; white-space: pre-wrap; overflow-wrap: anywhere; }
.back-to-top { margin-top: 24px; min-height: 40px; }
.resource-skeleton { padding-top: 20px; }
.empty-content { padding: 40px 0; color: var(--text-500); text-align: center; }
.resource-edit-form { display: flex; flex-direction: column; gap: 8px; }
.resource-edit-form label { margin-top: 12px; font-size: 14px; color: var(--text-700); }
.resource-edit-form input, .resource-edit-form textarea { width: 100%; min-height: 42px; padding: 10px 12px; border: 1px solid var(--border-200); border-radius: 6px; background: var(--bg-surface); color: var(--text-900); font: inherit; font-size: 14px; line-height: 1.7; }
.resource-edit-form textarea { resize: vertical; max-height: 32svh; }
.resource-edit-form :is(input, textarea):focus-visible { outline: 2px solid var(--primary-600); outline-offset: 2px; }
.field-count { align-self: flex-end; color: var(--text-700); font-size: 12px; }
.edit-error { margin: 0; padding: 12px; background: var(--danger-50); color: var(--text-900); border: 1px solid var(--danger-200); border-radius: 6px; font-size: 14px; }
@media (max-width: 880px) { .resource-action-buttons .learning-button { padding-inline: 14px; } .block-heading button { flex-wrap: wrap; gap: 8px; } }
</style>
