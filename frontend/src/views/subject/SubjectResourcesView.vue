<script setup lang="ts">
import { computed, inject, ref, watch, type Ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ArrowRight, BookOpen, Plus, Search } from 'lucide-vue-next'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import AppButton from '@/components/AppButton.vue'
import AuthenticatedImage from '@/components/AuthenticatedImage.vue'
import type { SubjectVO } from '@/api/subject'
import { getResourcesBySubject, type ResourceVO } from '@/api/resource'

const subject = inject<Ref<SubjectVO | null>>('subjectInfo', ref(null))
const blockCount = computed(() => resources.value.reduce((sum, item) => sum + item.blocks.length, 0))
const route = useRoute()
const router = useRouter()
const subjectId = computed(() => Number(route.params.subjectId))
const loading = ref(true)
const error = ref('')
const resources = ref<ResourceVO[]>([])
const search = ref('')
const filteredResources = computed(() => {
  const query = search.value.trim().toLocaleLowerCase()
  return resources.value.filter(resource => !query || `${resource.title} ${resource.summary ?? ''}`.toLocaleLowerCase().includes(query))
})
let requestId = 0
async function loadResources() {
  const current = ++requestId
  loading.value = true
  error.value = ''
  try {
    const data = await getResourcesBySubject(subjectId.value)
    if (current === requestId) resources.value = data
  } catch (cause) {
    if (current === requestId) error.value = cause instanceof Error ? cause.message : '加载资源失败'
  } finally {
    if (current === requestId) loading.value = false
  }
}
watch(subjectId, () => { search.value = ''; resources.value = []; loadResources() }, { immediate: true })
function upload() { router.push({ path: '/import/upload', query: { subjectId: String(subjectId.value), importType: 'LEARNING_RESOURCE' } }) }
</script>

<template>
  <div class="subject-resources-view" data-testid="subject-resources-page">
    <LearningPageHeader title="学科学习资源" />
    <div class="resource-toolbar">
      <label class="learning-field resource-search"><Search :size="18" aria-hidden="true" /><input v-model="search" type="search" aria-label="搜索学习资源" placeholder="搜索资源" /></label>
      <AppButton @click="upload"><Plus :size="17" aria-hidden="true" />上传资料</AppButton>
    </div>
    <div class="resources-grid"><div class="resources-main">
    <div v-if="loading" class="resource-loading" role="status" aria-label="加载学习资源"><el-skeleton v-for="i in 3" :key="i" :rows="2" animated /></div>
    <div v-else-if="error" class="learning-error" role="alert">{{ error }}<AppButton variant="secondary" @click="loadResources">重新加载</AppButton></div>
    <template v-else>
      <p class="resource-count" role="status">{{ search.trim() ? `找到 ${filteredResources.length} / ${resources.length} 份资源` : `共 ${resources.length} 份资源` }}</p>
      <ul v-if="filteredResources.length" class="resource-list">
        <li v-for="resource in filteredResources" :key="resource.id" class="resource-row">
          <div class="resource-copy">
            <h2><RouterLink :to="`/subjects/${subjectId}/resources/${resource.id}`">{{ resource.title }}</RouterLink></h2>
            <p v-if="resource.summary" class="resource-summary">{{ resource.summary }}</p>
            <p class="resource-meta"><span>{{ resource.blocks.length }} 个知识板块</span></p>
          </div>
          <RouterLink :to="`/subjects/${subjectId}/resources/${resource.id}`" class="resource-open" :aria-label="`打开 ${resource.title}`">打开<ArrowRight :size="17" aria-hidden="true" /></RouterLink>
        </li>
      </ul>
      <div v-else class="resource-empty">
        <p>{{ search.trim() ? '未找到匹配资源' : '暂无学习资源' }}</p>
        <AppButton v-if="search.trim()" variant="secondary" @click="search = ''">清除搜索</AppButton>
        <AppButton v-else @click="upload">上传资料</AppButton>
      </div>
    </template>
    </div><aside v-if="subject" class="resource-overview learning-panel glass-surface" aria-labelledby="resource-overview-title"><h2 id="resource-overview-title">学科概览</h2><AuthenticatedImage v-if="subject.coverUrl" :src="subject.coverUrl" alt="" class="subject-cover" /><BookOpen v-else :size="36" :stroke-width="1.4" aria-hidden="true" /><h3 class="font-display">{{ subject.name }}</h3><p v-if="subject.description">{{ subject.description }}</p><dl><div><dt>学习资源</dt><dd>{{ loading || error ? '—' : resources.length }}<small>篇</small></dd></div><div><dt>知识板块</dt><dd>{{ loading || error ? '—' : blockCount }}<small>个</small></dd></div><div><dt>题目数量</dt><dd>{{ subject.questionCount }}<small>道</small></dd></div></dl></aside></div>
  </div>
</template>

<style scoped>
.subject-resources-view { min-width: 0; }
.resource-toolbar { display: flex; gap: 12px; align-items: center; }
.resource-search { flex: 1; max-width: 560px; }
:global(html.dark .subject-resources-view .resource-toolbar .app-btn.is-primary) { color: var(--ink-900); }
.resource-search svg { flex-shrink: 0; }
.resource-toolbar :deep(.app-btn) { margin-left: auto; }
.resource-count { margin: 24px 0 0; padding-bottom: 12px; font-size: 13px; color: var(--text-500); border-bottom: 1px solid var(--border-200); }
.resource-list { list-style: none; margin: 0; padding: 0; }
.resource-row { display: flex; align-items: center; gap: 32px; padding: 24px 0; border-bottom: 1px solid var(--border-200); }
.resource-copy { flex: 1; min-width: 0; }
.resource-copy h2 { margin: 0 0 8px; font-size: 17px; font-weight: 600; line-height: 1.6; overflow-wrap: anywhere; }
.resource-copy h2 a { color: var(--text-900); text-decoration: none; }
.resource-copy h2 a:hover { color: var(--primary-700); text-decoration: underline; text-underline-offset: 4px; }
.resource-summary { margin: 0; max-width: 72ch; font-size: 14px; line-height: 1.8; color: var(--text-700); overflow-wrap: anywhere; }
.resource-meta { display: flex; flex-wrap: wrap; gap: 8px 20px; margin: 12px 0 0; font-size: 13px; color: var(--text-500); }
.resource-open { flex-shrink: 0; display: inline-flex; align-items: center; gap: 10px; min-height: 42px; padding: 8px 12px; color: var(--primary-700); font-size: 14px; text-decoration: none; }
.resource-open:hover { background: var(--primary-50); border-radius: 6px; }
.resource-empty { padding: 60px 16px; text-align: center; color: var(--text-500); }
.resource-empty p { margin-bottom: 20px; }
.resource-loading { display: grid; gap: 32px; padding-top: 32px; }
.learning-error { margin-top: 24px; }
@media (max-width: 880px) { .resource-row { gap: 12px; } .resource-open { padding-inline: 4px; } }
.resources-grid { display: grid; grid-template-columns: minmax(0,1fr) 250px; gap: 20px; margin-top: 24px; align-items: start; }
.resources-main { min-width: 0; }
.resource-count { margin: 0; padding: 12px 18px; border: 1px solid var(--border-200); border-radius: 8px 8px 0 0; background: var(--bg-surface); }
.resource-list { border: 1px solid var(--border-200); border-top: 0; border-radius: 0 0 8px 8px; background: var(--bg-surface); }
.resource-row { padding: 20px 18px; gap: 16px; }
.resource-row:last-child { border: 0; }
.resource-copy h2 { font-size: 16px; }
.resource-summary { font-size: 13px; }
.resource-meta { margin-top: 8px; font-size: 12px; }
.resource-overview { padding: 22px; }
.resource-overview > svg { margin-block: 24px; color: var(--primary-600); }
.resource-overview h2 { font-size: 16px; margin-bottom: 18px; }
.resource-overview h3 { font-size: 19px; margin-bottom: 10px; overflow-wrap: anywhere; }
.resource-overview p { font-size: 13px; color: var(--text-500); overflow-wrap: anywhere; }
.resource-overview .subject-cover { width: 100%; height: 120px; object-fit: cover; border-radius: 6px; margin-bottom: 16px; }
.resource-overview dl { margin-top: 22px; }
.resource-overview dl > div { display: flex; justify-content: space-between; gap: 12px; padding: 12px 0; border-top: 1px solid var(--border-200); font-size: 13px; }
.resource-overview dd { color: var(--primary-700); font-weight: 600; font-variant-numeric: tabular-nums; }
.resource-overview small { margin-left: 6px; font-size: 12px; font-weight: 400; }
@media (max-width: 1180px) { .resources-grid { grid-template-columns: minmax(0,1fr) 210px; gap: 16px; } .resource-overview { padding: 18px; } }
@media (max-width: 880px) { .resources-grid { grid-template-columns: minmax(0,1fr); } }
</style>
