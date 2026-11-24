<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ArrowRight, Plus, Search } from 'lucide-vue-next'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import { getResourcesBySubject, type ResourceVO } from '@/api/resource'
import { sortByChapterOrder } from '@/utils/chapterSort'

const route = useRoute()
const router = useRouter()
const subjectId = computed(() => Number(route.params.subjectId))

const loading = ref(true)
const error = ref('')
const resources = ref<ResourceVO[]>([])
const search = ref('')

const filteredResources = computed(() => {
  const query = search.value.trim().toLocaleLowerCase()
  if (!query) return resources.value
  return resources.value.filter((resource) => {
    const blockTitles = resource.blocks.map((b) => b.title).join(' ')
    return `${resource.title} ${resource.summary ?? ''} ${blockTitles}`.toLocaleLowerCase().includes(query)
  })
})

const totalBlockCount = computed(() =>
  filteredResources.value.reduce((sum, item) => sum + item.blocks.length, 0),
)

let requestId = 0

async function loadResources(): Promise<void> {
  const current = ++requestId
  loading.value = true
  error.value = ''
  try {
    const data = await getResourcesBySubject(subjectId.value)
    if (current === requestId) {
      resources.value = sortByChapterOrder(
        data,
        (item) => item.title,
        (item) => item.createdAt,
        (item) => item.id,
      )
    }
  } catch (cause) {
    if (current === requestId) error.value = cause instanceof Error ? cause.message : '加载资源失败，请重试'
  } finally {
    if (current === requestId) loading.value = false
  }
}

watch(
  subjectId,
  () => {
    search.value = ''
    resources.value = []
    void loadResources()
  },
  { immediate: true },
)

function previewBlocks(resource: ResourceVO) {
  return [...resource.blocks].sort((a, b) => a.sort - b.sort || a.id - b.id).slice(0, 3)
}

function formatDate(iso?: string): string {
  if (!iso || iso.length < 10) return ''
  return iso.slice(5, 10)
}

function upload(): void {
  void router.push({
    path: '/import/upload',
    query: { subjectId: String(subjectId.value), importType: 'LEARNING_RESOURCE' },
  })
}
</script>

<template>
  <div
    class="subject-resources-view"
    data-testid="subject-resources-page"
    :data-state="loading ? 'loading' : error ? 'error' : filteredResources.length ? 'ready' : 'empty'"
  >
    <LearningPageHeader title="学科学习资源" />

    <div class="action-bar">
      <label class="search-box">
        <Search :size="17" aria-hidden="true" />
        <input
          v-model="search"
          type="search"
          aria-label="搜索学习资源"
          placeholder="搜索学习资源或知识板块"
        />
      </label>

      <span v-if="!loading && !error" class="bar-meta" role="status">
        {{
          search.trim()
            ? `${filteredResources.length} / ${resources.length} 份资料`
            : `${resources.length} 份资料 · ${totalBlockCount} 个知识板块`
        }}
      </span>

      <div class="bar-actions">
        <button type="button" class="btn-primary" @click="upload">
          <Plus :size="16" :stroke-width="2.1" aria-hidden="true" />
          上传讲义资料
        </button>
      </div>
    </div>

    <div
      v-if="loading"
      class="bookmark-grid"
      role="status"
      aria-label="正在加载学习资源"
      aria-busy="true"
    >
      <div v-for="i in 4" :key="i" class="floating-card bookmark-skeleton">
        <el-skeleton :rows="3" animated />
      </div>
    </div>

    <div v-else-if="error" class="learning-error" role="alert">
      <span>{{ error }}</span>
      <button type="button" class="learning-button is-outline" @click="loadResources">重新加载</button>
    </div>

    <div v-else-if="filteredResources.length" class="bookmark-grid">
      <article
        v-for="(resource, index) in filteredResources"
        :key="resource.id"
        class="floating-card bookmark-card"
        :data-resource-id="resource.id"
      >
        <div class="bm-top">
          <span class="bm-doc-mark" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span>
          <div class="bm-copy">
            <h2 class="bm-title">
              <RouterLink :to="`/subjects/${subjectId}/resources/${resource.id}`">
                {{ resource.title }}
              </RouterLink>
            </h2>
            <p v-if="resource.summary" class="bm-desc">{{ resource.summary }}</p>
            <div v-if="resource.blocks.length" class="block-preview-list" aria-label="知识板块预览">
              <span
                v-for="block in previewBlocks(resource)"
                :key="block.id"
                class="block-pill"
              >
                {{ block.title }}
              </span>
              <span v-if="resource.blocks.length > 3" class="block-pill is-more">
                +{{ resource.blocks.length - 3 }}
              </span>
            </div>
          </div>
        </div>

        <div class="bm-foot">
          <span class="bm-meta">
            {{ resource.blocks.length }} 个知识板块
            <template v-if="formatDate(resource.updatedAt || resource.createdAt)">
              · 更新于 {{ formatDate(resource.updatedAt || resource.createdAt) }}
            </template>
          </span>
          <RouterLink
            :to="`/subjects/${subjectId}/resources/${resource.id}`"
            class="bm-read-link"
            :aria-label="`阅读 ${resource.title}`"
          >
            阅读讲义
            <ArrowRight :size="15" aria-hidden="true" />
          </RouterLink>
        </div>
      </article>
    </div>

    <div v-else class="floating-card resource-empty">
      <p>{{ search.trim() ? '未找到匹配的学习资源' : '本学科暂无学习资源' }}</p>
      <button v-if="search.trim()" type="button" class="learning-button is-outline" @click="search = ''">
        清除搜索
      </button>
      <button v-else type="button" class="btn-primary" @click="upload">
        <Plus :size="16" aria-hidden="true" />
        上传资料
      </button>
    </div>
  </div>
</template>

<style scoped>
.subject-resources-view { min-width: 0; }

.action-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: clamp(10px, 1.2vw, 16px);
  min-height: 44px;
  margin-bottom: 24px;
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

.bar-meta {
  font-size: clamp(13px, 0.92vw, 14px);
  color: var(--cw-text-muted, var(--text-500));
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.bar-actions {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.btn-primary {
  height: 40px;
  padding: 0 clamp(16px, 1.4vw, 20px);
  border-radius: 9px;
  border: 1px solid var(--primary-600);
  background: var(--btn-primary-bg);
  color: var(--btn-primary-fg);
  box-shadow: var(--btn-primary-shadow);
  font-size: clamp(13.5px, 0.94vw, 14.5px);
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  white-space: nowrap;
  cursor: pointer;
  transition: transform 120ms var(--ease-out), background-color 150ms ease, box-shadow 150ms ease;
}

.btn-primary:hover {
  background: var(--primary-700);
  box-shadow: var(--shadow-lift);
}

.btn-primary:active {
  transform: translateY(1px) scale(0.985);
}

/* 版式 C：极简知识书签多列独立浮动卡片 */
.bookmark-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 440px), 1fr));
  gap: clamp(18px, 1.8vw, 24px);
  align-items: stretch;
}

.floating-card {
  background: var(--cw-card, var(--bg-surface));
  border: 1px solid var(--cw-border, var(--border-200));
  border-radius: 16px;
  box-shadow: var(--cw-card-shadow, var(--shadow-card));
}

.bookmark-card {
  padding: clamp(22px, 2vw, 28px);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 16px;
  transition: transform 200ms cubic-bezier(0.22, 1, 0.36, 1), box-shadow 200ms cubic-bezier(0.22, 1, 0.36, 1), border-color 180ms ease;
}

.bookmark-card:hover {
  transform: translateY(-3px);
  box-shadow: var(--cw-card-shadow-hover, var(--shadow-lift));
  border-color: var(--cw-border-hover, var(--border-200));
}

.bm-top {
  display: flex;
  align-items: flex-start;
  gap: 14px;
}

.bm-doc-mark {
  width: 38px;
  height: 38px;
  border-radius: 10px;
  background: var(--cw-sunken, var(--surface-sunken));
  color: var(--text-900);
  display: grid;
  place-items: center;
  flex-shrink: 0;
  font-family: var(--font-mono);
  font-size: 13px;
  font-weight: 700;
}

.bm-copy { min-width: 0; flex: 1; }

.bm-title {
  margin: 0 0 6px;
  font-size: clamp(16px, 1.12vw, 17.5px);
  font-weight: 600;
  line-height: 1.48;
  overflow-wrap: anywhere;
}

.bm-title a {
  color: var(--text-900);
  text-decoration: none;
  transition: opacity 150ms ease;
}

.bookmark-card:hover .bm-title a { color: var(--text-900); }

.bm-desc {
  margin: 0;
  font-size: 13.5px;
  line-height: 1.68;
  color: var(--text-700);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  overflow-wrap: anywhere;
}

.block-preview-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 12px;
}

.block-pill {
  max-width: 100%;
  padding: 3px 9px;
  border-radius: 6px;
  background: var(--cw-sunken, var(--surface-sunken));
  color: var(--text-700);
  font-size: 12px;
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.block-pill.is-more {
  font-family: var(--font-mono);
  color: var(--cw-text-muted, var(--text-500));
}

.bm-foot {
  padding-top: 14px;
  border-top: 1px solid var(--cw-border-soft, var(--border-100));
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.bm-meta {
  font-size: 13px;
  color: var(--cw-text-muted, var(--text-500));
  font-variant-numeric: tabular-nums;
}

.bm-read-link {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  margin-right: -10px;
  border-radius: 8px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--text-900);
  text-decoration: none;
  transition: background-color 150ms ease;
}

.bm-read-link:hover { background: var(--cw-sunken, var(--surface-sunken)); }

.bookmark-skeleton {
  padding: 24px;
}

.resource-empty {
  padding: 56px 24px;
  text-align: center;
  color: var(--cw-text-muted, var(--text-500));
}

.resource-empty p { margin: 0 0 18px; font-size: 14.5px; }

@media (prefers-reduced-motion: reduce) {
  .bookmark-card { transition: none !important; }
  .bookmark-card:hover { transform: none; }
}
</style>
