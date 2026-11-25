<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { ArrowLeft, ArrowRight, Bookmark, ChevronDown, Download, Pencil, Search, X, ZoomIn } from 'lucide-vue-next'
import {
  renderReaderMarkdown,
  renderReaderMarkdownWithOutline,
  type ReaderSubheading,
} from '@/utils/readerMarkdown'
import { buildBlockContentFlow, type ContentFlowSegment } from '@/utils/readerContentFlow'
import { renderWorkedSolution } from '@/utils/workedSolution'
import ConfirmModal from '@/components/ConfirmModal.vue'
import AuthenticatedImage from '@/components/AuthenticatedImage.vue'
import {
  downloadResourceSource,
  getResourceDetail,
  recordResourceRead,
  recordResourceReadKeepalive,
  updateResource,
  type ResourceBlockImageVO,
  type ResourceBlockVO,
  type ResourceReadingBookmarkVO,
  type ResourceVO,
} from '@/api/resource'
import { saveBlobResponse } from '@/utils/request'

interface RichSegment {
  type: 'lead' | 'code' | 'text'
  text: string
}

interface IndexedBlock {
  block: ResourceBlockVO
  order: number
}

const INLINE_RICH_RE =
  /`([^`]+)`|\*\*([^*]+)\*\*|(\b[a-zA-Z_][a-zA-Z0-9_]*\(\)|\b(?:GRUB|UEFI|BIOS|systemd|init|POSIX|MBR|GPT|syscall|fork|exec|open|read|write|mmap|HTTP|HTTPS|TCP|UDP|DNS|SQL|CPU|OS|API)\b)/g

function parseRichSegments(raw: string): RichSegment[] {
  const segments: RichSegment[] = []
  let rest = raw
  const colonIdx = rest.indexOf('：')
  if (colonIdx > 0 && colonIdx <= 18 && !rest.slice(0, colonIdx).includes('`') && !rest.slice(0, colonIdx).includes('**')) {
    segments.push({ type: 'lead', text: rest.slice(0, colonIdx + 1) })
    rest = rest.slice(colonIdx + 1)
  }

  let lastIndex = 0
  INLINE_RICH_RE.lastIndex = 0
  let match: RegExpExecArray | null
  while ((match = INLINE_RICH_RE.exec(rest)) !== null) {
    if (match.index > lastIndex) {
      segments.push({ type: 'text', text: rest.slice(lastIndex, match.index) })
    }
    if (match[1] !== undefined) {
      segments.push({ type: 'code', text: match[1] })
    } else if (match[2] !== undefined) {
      segments.push({ type: 'lead', text: match[2] })
    } else if (match[3] !== undefined) {
      segments.push({ type: 'code', text: match[3] })
    }
    lastIndex = match.index + match[0].length
  }
  if (lastIndex < rest.length) {
    segments.push({ type: 'text', text: rest.slice(lastIndex) })
  }
  return segments.length ? segments : [{ type: 'text', text: raw }]
}

function renderSafeMarkdown(markdown: string): string {
  return renderReaderMarkdown(markdown)
}

function renderSafeWorkedSolution(solution: string): string {
  return renderWorkedSolution(solution)
}

function prefersReducedMotion(): boolean {
  return typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
}

const route = useRoute()
const resourceId = computed(() => Number(route.params.resourceId))
const subjectId = computed(() => Number(route.params.subjectId))

const resource = ref<ResourceVO | null>(null)
const loading = ref(true)
const loadError = ref('')
const actionError = ref('')
const downloading = ref(false)

const expanded = ref<Set<number>>(new Set())
const revealedSolutions = ref<Set<string>>(new Set())
const failedImages = ref<Set<number>>(new Set())
const lightboxImage = ref<ResourceBlockImageVO | null>(null)

const searchQuery = ref('')
const keyPointsOnly = ref(false)
const activeBlockId = ref<number | null>(null)
const activeHeadingId = ref<string | null>(null)
const scrollProgress = ref(0)
const resumeBookmark = ref<ResourceReadingBookmarkVO | null>(null)
const highlightedBlockId = ref<number | null>(null)

const scrollContainerRef = ref<HTMLElement | null>(null)
const sectionRefs = new Map<number, HTMLElement>()

const editVisible = ref(false)
const saving = ref(false)
const editError = ref('')
const editForm = reactive({ title: '', summary: '' })

let loadVersion = 0
let scrollRaf = 0
let tocJumpLockUntil = 0
let trackedResourceId: number | null = null
let readingStartMs = 0
let currentBlockOrder = 0
let deepestBlockOrder = 0
let lastReportedBlockOrder = 0
let lastReportedScrollRatio = -1
let reachedEnd = false
let reportedCompletion = false
let awaitingBookmarkDecision = false
let highlightTimer: ReturnType<typeof setTimeout> | null = null
let heartbeatTimer: ReturnType<typeof setInterval> | null = null

const sortedBlocks = computed<ResourceBlockVO[]>(() =>
  [...(resource.value?.blocks ?? [])].sort((a, b) => a.sort - b.sort),
)

const isRawMarkdown = computed(() => Boolean(resource.value?.rawMarkdown))

const renderedBlockData = computed(() => {
  const flows = new Map<number, ContentFlowSegment[]>()
  const subheadings = new Map<number, ReaderSubheading[]>()
  const rawMode = isRawMarkdown.value

  for (const block of sortedBlocks.value) {
    if (rawMode && !(block.images?.length)) {
      const { html, subheadings: subs } = renderReaderMarkdownWithOutline(
        block.contentMarkdown ?? '',
        { rawMarkdown: true, headingIdPrefix: `md-b-${block.id}-h` },
      )
      flows.set(block.id, html ? [{ type: 'markdown', html }] : [])
      if (subs.length) {
        subheadings.set(block.id, subs)
      }
    } else {
      flows.set(
        block.id,
        buildBlockContentFlow(block.contentMarkdown, block.images, block.pageRange, {
          rawMarkdown: rawMode,
          headingIdPrefix: rawMode ? `md-b-${block.id}-h` : undefined,
        }),
      )
    }
  }
  return { flows, subheadings }
})

function contentFlowOf(block: ResourceBlockVO): ContentFlowSegment[] {
  return renderedBlockData.value.flows.get(block.id) ?? []
}

function subheadingsOf(blockId: number): ReaderSubheading[] {
  return renderedBlockData.value.subheadings.get(blockId) ?? []
}

const indexedBlocks = computed<IndexedBlock[]>(() =>
  sortedBlocks.value.map((block, idx) => ({ block, order: idx + 1 })),
)

const filteredBlocks = computed<IndexedBlock[]>(() => {
  const kw = searchQuery.value.trim().toLowerCase()
  if (!kw) return indexedBlocks.value
  return indexedBlocks.value.filter(({ block }) => {
    if (block.title.toLowerCase().includes(kw)) return true
    if ((block.summary ?? '').toLowerCase().includes(kw)) return true
    if ((block.contentMarkdown ?? '').toLowerCase().includes(kw)) return true
    if ((block.keyPoints ?? []).some((p) => p.toLowerCase().includes(kw))) return true
    if ((block.examples ?? []).some((e) => e.toLowerCase().includes(kw))) return true
    if (
      (block.workedExamples ?? []).some(
        (w) =>
          (w.title ?? '').toLowerCase().includes(kw) ||
          w.prompt.toLowerCase().includes(kw) ||
          (w.solution ?? '').toLowerCase().includes(kw) ||
          (w.answer ?? '').toLowerCase().includes(kw),
      )
    ) {
      return true
    }
    if ((block.images ?? []).some((img) => (img.caption ?? '').toLowerCase().includes(kw))) {
      return true
    }
    return false
  })
})

const allExpanded = computed(
  () => sortedBlocks.value.length > 0 && sortedBlocks.value.every((block) => expanded.value.has(block.id)),
)

const totalKeyPoints = computed(() =>
  sortedBlocks.value.reduce((sum, block) => sum + (block.keyPoints?.length ?? 0), 0),
)

const totalWorkedExamples = computed(() =>
  sortedBlocks.value.reduce((sum, block) => sum + (block.workedExamples?.length ?? 0), 0),
)

const totalImages = computed(() =>
  sortedBlocks.value.reduce((sum, block) => sum + (block.images?.length ?? 0), 0),
)

const estimatedMinutes = computed(() => {
  const totalChars = sortedBlocks.value.reduce((sum, block) => {
    const titleLen = block.title?.length ?? 0
    const summaryLen = block.summary?.length ?? 0
    const mdLen = block.contentMarkdown?.length ?? 0
    const kpLen = (block.keyPoints ?? []).reduce((s, p) => s + p.length, 0)
    const exLen = (block.examples ?? []).reduce((s, e) => s + e.length, 0)
    const weLen = (block.workedExamples ?? []).reduce(
      (s, w) => s + (w.title?.length ?? 0) + w.prompt.length + (w.solution?.length ?? 0) + (w.answer?.length ?? 0),
      0,
    )
    return sum + titleLen + summaryLen + mdLen + kpLen + exLen + weLen
  }, resource.value?.summary?.length ?? 0)
  return Math.max(1, Math.round(totalChars / 320))
})

const activeEntry = computed<IndexedBlock | null>(() => {
  if (!filteredBlocks.value.length) return null
  const found = filteredBlocks.value.find((item) => item.block.id === activeBlockId.value)
  return found ?? filteredBlocks.value[0]
})

const bookmarkTargetEntry = computed<IndexedBlock | null>(() => {
  const bm = resumeBookmark.value
  if (!bm || !indexedBlocks.value.length) return null
  const clamped = Math.max(1, Math.min(bm.blockSort || 1, indexedBlocks.value.length))
  return indexedBlocks.value[clamped - 1] ?? indexedBlocks.value[0]
})

const bookmarkPercent = computed(() => {
  const bm = resumeBookmark.value
  if (!bm) return 0
  if (bm.scrollRatio > 0) return Math.min(99, Math.max(1, Math.round(bm.scrollRatio * 100)))
  const total = bm.totalBlocks || indexedBlocks.value.length
  if (total > 0 && bm.blockSort > 0) {
    return Math.min(99, Math.max(1, Math.round((bm.blockSort / total) * 100)))
  }
  return 0
})

const currentBreadcrumbLabel = computed(() => {
  if (activeEntry.value && scrollProgress.value > 0.03) {
    return activeEntry.value.block.title
  }
  return resource.value?.title || '学习资源详情'
})

function pad2(num: number): string {
  return String(num).padStart(2, '0')
}

function setSectionRef(id: number, el: unknown): void {
  if (el instanceof HTMLElement) {
    sectionRefs.set(id, el)
  } else {
    sectionRefs.delete(id)
  }
}

function syncScrollState(): void {
  const container = scrollContainerRef.value
  if (!container) return
  const maxScroll = Math.max(0, container.scrollHeight - container.clientHeight)
  scrollProgress.value = maxScroll > 0 ? Math.min(1, Math.max(0, container.scrollTop / maxScroll)) : 0
  if (awaitingBookmarkDecision && container.scrollTop > 120) {
    awaitingBookmarkDecision = false
    resumeBookmark.value = null
  }
  if (!awaitingBookmarkDecision && maxScroll > 40 && scrollProgress.value >= 0.94) {
    reachedEnd = true
    if (!reportedCompletion && trackedResourceId !== null) {
      reportedCompletion = true
      flushReadingProgress(false, false, true)
    }
  }

  const entries = filteredBlocks.value
  if (!entries.length) {
    activeBlockId.value = null
    activeHeadingId.value = null
    return
  }

  if (Date.now() < tocJumpLockUntil) {
    return
  }

  if (maxScroll > 0 && container.scrollTop + container.clientHeight >= container.scrollHeight - 24) {
    const lastBlockId = entries[entries.length - 1].block.id
    activeBlockId.value = lastBlockId
    if (isRawMarkdown.value) {
      const lastSubs = subheadingsOf(lastBlockId)
      activeHeadingId.value = lastSubs.length ? lastSubs[lastSubs.length - 1].id : null
    } else {
      activeHeadingId.value = null
    }
    return
  }

  const containerTop = container.getBoundingClientRect().top
  let currentId = entries[0].block.id
  for (const entry of entries) {
    const el = sectionRefs.get(entry.block.id)
    if (!el) continue
    if (el.getBoundingClientRect().top - containerTop <= 96) {
      currentId = entry.block.id
    } else {
      break
    }
  }
  activeBlockId.value = currentId

  if (isRawMarkdown.value) {
    const subs = subheadingsOf(currentId)
    let matchedHeading: string | null = null
    for (const sub of subs) {
      const headingEl = document.getElementById(sub.id)
      if (!headingEl) continue
      if (headingEl.getBoundingClientRect().top - containerTop <= 112) {
        matchedHeading = sub.id
      } else {
        break
      }
    }
    activeHeadingId.value = matchedHeading
  } else {
    activeHeadingId.value = null
  }
}

function handleScroll(): void {
  if (scrollRaf) return
  scrollRaf = window.requestAnimationFrame(() => {
    scrollRaf = 0
    syncScrollState()
  })
}

function solutionKey(blockId: number, idx: number): string {
  return `${blockId}:${idx}`
}

function toggleSolution(blockId: number, idx: number): void {
  const key = solutionKey(blockId, idx)
  const next = new Set(revealedSolutions.value)
  if (next.has(key)) next.delete(key)
  else next.add(key)
  revealedSolutions.value = next
}

function markImageFailed(storedFileId: number): void {
  const next = new Set(failedImages.value)
  next.add(storedFileId)
  failedImages.value = next
}

function openLightbox(img: ResourceBlockImageVO): void {
  if (failedImages.value.has(img.storedFileId)) return
  lightboxImage.value = img
}

function closeLightbox(): void {
  lightboxImage.value = null
}

function handleKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape' && lightboxImage.value) {
    closeLightbox()
  }
}

function buildReadPayload(elapsed: number, forcePreserve: boolean) {
  const blockToSave = currentBlockOrder > 0 ? currentBlockOrder : deepestBlockOrder
  const ratio = Number(scrollProgress.value.toFixed(4))
  return {
    deltaSeconds: elapsed,
    lastBlockSort: blockToSave,
    scrollRatio: ratio,
    completed: reachedEnd,
    opened: false,
    preserveBookmark: forcePreserve,
  }
}

function flushReadingProgress(finalFlush = false, useKeepalive = false, forceSend = false): void {
  if (trackedResourceId === null) return
  const targetId = trackedResourceId
  const now = Date.now()
  const elapsed = readingStartMs > 0 ? Math.min(300, Math.floor((now - readingStartMs) / 1000)) : 0
  readingStartMs = !finalFlush && document.visibilityState === 'visible' ? now : 0

  const blockToSave = currentBlockOrder > 0 ? currentBlockOrder : deepestBlockOrder
  const ratio = Number(scrollProgress.value.toFixed(4))
  const moved = !awaitingBookmarkDecision && (
    blockToSave !== lastReportedBlockOrder ||
    Math.abs(ratio - lastReportedScrollRatio) >= 0.03
  )
  if (!forceSend && elapsed <= 0 && !moved) return

  if (!awaitingBookmarkDecision) {
    lastReportedBlockOrder = blockToSave
    lastReportedScrollRatio = ratio
  }
  const payload = buildReadPayload(elapsed, awaitingBookmarkDecision)
  if (useKeepalive) {
    recordResourceReadKeepalive(targetId, payload)
  } else {
    void recordResourceRead(targetId, payload).catch(() => {})
  }
}

function stopReadingTracker(useKeepalive = false): void {
  flushReadingProgress(true, useKeepalive)
  if (heartbeatTimer !== null) {
    clearInterval(heartbeatTimer)
    heartbeatTimer = null
  }
  if (highlightTimer !== null) {
    clearTimeout(highlightTimer)
    highlightTimer = null
  }
  trackedResourceId = null
  readingStartMs = 0
  currentBlockOrder = 0
  deepestBlockOrder = 0
  lastReportedBlockOrder = 0
  lastReportedScrollRatio = -1
  reachedEnd = false
  reportedCompletion = false
  awaitingBookmarkDecision = false
}

function shouldOfferBookmark(bm: ResourceReadingBookmarkVO | null | undefined, blockCount: number): boolean {
  if (!bm || bm.completed || blockCount <= 0) return false
  return bm.blockSort >= 2 || bm.scrollRatio >= 0.08
}

function startReadingTracker(data: ResourceVO, blockCount: number): void {
  stopReadingTracker(false)
  if (data.status !== 'PUBLISHED' && data.status !== '已发布') return
  trackedResourceId = data.id
  currentBlockOrder = blockCount > 0 ? 1 : 0
  deepestBlockOrder = currentBlockOrder
  lastReportedBlockOrder = currentBlockOrder
  lastReportedScrollRatio = 0
  reachedEnd = false
  reportedCompletion = false

  const offer = shouldOfferBookmark(data.readingBookmark, blockCount)
  resumeBookmark.value = offer ? data.readingBookmark! : null
  awaitingBookmarkDecision = offer

  readingStartMs = typeof document === 'undefined' || document.visibilityState === 'visible' ? Date.now() : 0
  void recordResourceRead(data.id, {
    deltaSeconds: 0,
    lastBlockSort: currentBlockOrder,
    scrollRatio: 0,
    completed: false,
    opened: true,
    preserveBookmark: offer,
  }).catch(() => {})
  heartbeatTimer = setInterval(() => {
    if (document.visibilityState === 'visible') {
      flushReadingProgress(false)
    }
  }, 30_000)
}

async function resumeFromBookmark(): Promise<void> {
  const bm = resumeBookmark.value
  const entry = bookmarkTargetEntry.value
  resumeBookmark.value = null
  awaitingBookmarkDecision = false
  if (!bm || !entry) return

  if (!expanded.value.has(entry.block.id)) {
    const next = new Set(expanded.value)
    next.add(entry.block.id)
    expanded.value = next
    await nextTick()
  }

  const container = scrollContainerRef.value
  const el = sectionRefs.get(entry.block.id)
  const behavior: ScrollBehavior = prefersReducedMotion() ? 'auto' : 'smooth'
  if (bm.blockSort >= 2 && container && el) {
    const targetTop = Math.max(0, el.getBoundingClientRect().top - container.getBoundingClientRect().top + container.scrollTop - 20)
    if (typeof container.scrollTo === 'function') container.scrollTo({ top: targetTop, behavior })
    else container.scrollTop = targetTop
  } else if (container && bm.scrollRatio > 0) {
    const maxScroll = Math.max(0, container.scrollHeight - container.clientHeight)
    const targetTop = Math.round(maxScroll * bm.scrollRatio)
    if (typeof container.scrollTo === 'function') container.scrollTo({ top: targetTop, behavior })
    else container.scrollTop = targetTop
  }

  activeBlockId.value = entry.block.id
  currentBlockOrder = entry.order
  deepestBlockOrder = Math.max(deepestBlockOrder, entry.order)
  highlightedBlockId.value = entry.block.id
  if (highlightTimer !== null) clearTimeout(highlightTimer)
  highlightTimer = setTimeout(() => {
    highlightedBlockId.value = null
    highlightTimer = null
  }, 2200)
}

function restartFromTop(): void {
  resumeBookmark.value = null
  awaitingBookmarkDecision = false
  reachedEnd = false
  reportedCompletion = false
  currentBlockOrder = sortedBlocks.value.length > 0 ? 1 : 0
  scrollProgress.value = 0
  const container = scrollContainerRef.value
  if (container) {
    if (typeof container.scrollTo === 'function') container.scrollTo({ top: 0, behavior: prefersReducedMotion() ? 'auto' : 'smooth' })
    else container.scrollTop = 0
  }
  flushReadingProgress(false, false, true)
}

function dismissBookmark(): void {
  resumeBookmark.value = null
  awaitingBookmarkDecision = false
}

function handleVisibilityChange(): void {
  if (trackedResourceId === null) return
  if (document.visibilityState === 'hidden') {
    flushReadingProgress(false, true)
  } else if (readingStartMs === 0) {
    readingStartMs = Date.now()
  }
}

function handlePageHide(): void {
  if (trackedResourceId !== null) {
    flushReadingProgress(true, true)
  }
}

onMounted(() => {
  window.addEventListener('keydown', handleKeydown)
  window.addEventListener('pagehide', handlePageHide)
  document.addEventListener('visibilitychange', handleVisibilityChange)
})

async function loadResource(): Promise<void> {
  stopReadingTracker()
  const current = ++loadVersion
  loading.value = true
  loadError.value = ''
  actionError.value = ''
  resource.value = null
  editVisible.value = false
  lightboxImage.value = null
  searchQuery.value = ''
  keyPointsOnly.value = false
  scrollProgress.value = 0
  resumeBookmark.value = null
  highlightedBlockId.value = null
  activeBlockId.value = null
  activeHeadingId.value = null
  revealedSolutions.value = new Set()
  failedImages.value = new Set()
  sectionRefs.clear()

  try {
    const data = await getResourceDetail(resourceId.value)
    if (current !== loadVersion) return
    resource.value = data
    const ordered = [...(data.blocks ?? [])].sort((a, b) => a.sort - b.sort)
    expanded.value = new Set(ordered.map((block) => block.id))
    activeBlockId.value = ordered[0]?.id ?? null
    await nextTick()
    if (scrollContainerRef.value) {
      scrollContainerRef.value.scrollTop = 0
    }
    syncScrollState()
    startReadingTracker(data, ordered.length)
  } catch (cause) {
    if (current === loadVersion) {
      loadError.value = cause instanceof Error ? cause.message : '加载资源失败，请重试'
    }
  } finally {
    if (current === loadVersion) loading.value = false
  }
}

watch(resourceId, loadResource, { immediate: true })

watch(activeEntry, (entry) => {
  if (!entry) return
  if (!awaitingBookmarkDecision) {
    currentBlockOrder = entry.order
  }
  if (entry.order > deepestBlockOrder) {
    deepestBlockOrder = entry.order
  }
})

watch(filteredBlocks, async () => {
  await nextTick()
  syncScrollState()
})

onBeforeUnmount(() => {
  stopReadingTracker(true)
  window.removeEventListener('keydown', handleKeydown)
  window.removeEventListener('pagehide', handlePageHide)
  document.removeEventListener('visibilitychange', handleVisibilityChange)
  if (scrollRaf) {
    window.cancelAnimationFrame(scrollRaf)
    scrollRaf = 0
  }
  sectionRefs.clear()
})

function toggleBlock(id: number): void {
  const next = new Set(expanded.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  expanded.value = next
}

function toggleAll(): void {
  expanded.value = allExpanded.value ? new Set() : new Set(sortedBlocks.value.map((block) => block.id))
}

async function jumpToBlock(id: number): Promise<void> {
  if (!expanded.value.has(id)) {
    const next = new Set(expanded.value)
    next.add(id)
    expanded.value = next
    await nextTick()
  }
  activeBlockId.value = id
  activeHeadingId.value = null
  tocJumpLockUntil = Date.now() + 650
  const target = sectionRefs.get(id)
  target?.scrollIntoView?.({
    behavior: prefersReducedMotion() ? 'auto' : 'smooth',
    block: 'start',
  })
}

async function jumpToSubheading(blockId: number, headingId: string): Promise<void> {
  if (!expanded.value.has(blockId)) {
    const next = new Set(expanded.value)
    next.add(blockId)
    expanded.value = next
    await nextTick()
  }
  activeBlockId.value = blockId
  activeHeadingId.value = headingId
  tocJumpLockUntil = Date.now() + 650
  const target = document.getElementById(headingId) ?? sectionRefs.get(blockId)
  target?.scrollIntoView?.({
    behavior: prefersReducedMotion() ? 'auto' : 'smooth',
    block: 'start',
  })
}

function scrollToTop(): void {
  scrollContainerRef.value?.scrollTo?.({
    top: 0,
    behavior: prefersReducedMotion() ? 'auto' : 'smooth',
  })
}

async function downloadSource(): Promise<void> {
  if (downloading.value || !resource.value?.canDownloadSource || !resource.value.sourceStoredFileId) return
  const current = loadVersion
  const source = resource.value
  downloading.value = true
  actionError.value = ''
  try {
    const response = await downloadResourceSource(source.sourceStoredFileId!)
    saveBlobResponse(response, `${source.title}.bin`)
  } catch (cause) {
    if (current === loadVersion) {
      actionError.value = cause instanceof Error ? cause.message : '下载失败，请重试'
    }
  } finally {
    downloading.value = false
  }
}

function openEdit(): void {
  if (!resource.value?.canEdit || saving.value) return
  editForm.title = resource.value.title
  editForm.summary = resource.value.summary ?? ''
  editError.value = ''
  editVisible.value = true
}

async function saveEdit(): Promise<void> {
  if (!resource.value?.canEdit || saving.value) return
  if (!editForm.title.trim()) {
    editError.value = '请输入资源标题'
    return
  }
  const current = loadVersion
  const id = resource.value.id
  saving.value = true
  editError.value = ''
  try {
    const data = await updateResource(id, {
      title: editForm.title.trim(),
      summary: editForm.summary.trim() || undefined,
    })
    if (current === loadVersion) {
      resource.value = data
      editVisible.value = false
    }
  } catch (cause) {
    if (current === loadVersion) {
      editError.value = cause instanceof Error ? cause.message : '保存失败，请重试'
    }
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div
    id="resource-document-top"
    class="reader-shell"
    data-testid="resource-detail-page"
    :data-state="loading ? 'loading' : loadError ? 'error' : 'ready'"
  >
    <h1 v-if="!resource" class="sr-only">学习资源详情</h1>

    <!-- 顶部常驻半透明阅读栏 + 2px 翡翠进度线 -->
    <div class="reader-topbar">
      <div class="reader-crumb">
        <RouterLink :to="`/subjects/${subjectId}/resources`" class="reader-back-link">
          <ArrowLeft :size="15" :stroke-width="1.8" aria-hidden="true" />
          <span>资源列表</span>
        </RouterLink>
        <span class="reader-crumb-sep" aria-hidden="true">/</span>
        <span class="reader-crumb-current" :title="currentBreadcrumbLabel">
          {{ currentBreadcrumbLabel }}
        </span>
      </div>

      <div v-if="resource" class="reader-tools">
        <button
          v-if="sortedBlocks.length && totalKeyPoints > 0"
          type="button"
          class="reader-btn-ghost"
          :class="{ 'is-on': keyPointsOnly }"
          :aria-pressed="keyPointsOnly"
          @click="keyPointsOnly = !keyPointsOnly"
        >
          只看关键点
        </button>
        <button
          v-if="sortedBlocks.length"
          type="button"
          class="reader-btn-ghost"
          :aria-expanded="allExpanded"
          @click="toggleAll"
        >
          {{ allExpanded ? '全部收起' : '全部展开' }}
        </button>
        <button
          v-if="resource.canEdit"
          type="button"
          class="reader-btn-outline"
          @click="openEdit"
        >
          <Pencil :size="14" :stroke-width="1.8" aria-hidden="true" />
          <span>编辑信息</span>
        </button>
        <button
          v-if="resource.canDownloadSource && resource.sourceStoredFileId"
          type="button"
          class="reader-btn-primary"
          :disabled="downloading"
          @click="downloadSource"
        >
          <Download :size="14" :stroke-width="1.8" aria-hidden="true" />
          <span>{{ downloading ? '下载中…' : '下载原文件' }}</span>
        </button>
      </div>

      <div
        v-if="resource && sortedBlocks.length"
        class="reader-progress-line"
        aria-hidden="true"
        :style="{ transform: `scaleX(${scrollProgress})` }"
      />
    </div>

    <!-- 独立阅读滚动视区 -->
    <div ref="scrollContainerRef" class="reader-scroll" @scroll="handleScroll">
      <div v-if="loading" class="reader-state-wrap">
        <div class="reader-sheet">
          <el-skeleton :rows="10" animated aria-label="加载学习资源" />
        </div>
      </div>

      <div v-else-if="loadError" class="reader-state-wrap">
        <div class="reader-error-banner" role="alert">
          <span>{{ loadError }}</span>
          <button type="button" class="reader-btn-outline" @click="loadResource">重新加载</button>
        </div>
      </div>

      <template v-else-if="resource">
        <div v-if="actionError" class="reader-action-alert-wrap">
          <div class="reader-error-banner" role="alert">
            <span>{{ actionError }}</span>
            <button
              type="button"
              class="reader-btn-outline"
              :disabled="downloading"
              @click="downloadSource"
            >
              重试下载
            </button>
          </div>
        </div>

        <div class="reader-layout" :class="{ 'is-single': !sortedBlocks.length }">
          <!-- 左侧精排长卷纸面 -->
          <article class="reader-sheet" :class="{ 'is-kp-only': keyPointsOnly }">
            <Transition name="reader-bm">
              <div
                v-if="resumeBookmark && bookmarkTargetEntry"
                class="reader-bookmark-bar"
                role="region"
                aria-label="继续阅读书签提示"
                data-testid="reading-bookmark-prompt"
              >
                <div class="reader-bookmark-info">
                  <Bookmark class="reader-bookmark-icon" :size="16" :stroke-width="2" aria-hidden="true" />
                  <p class="reader-bookmark-copy">
                    <span class="reader-bookmark-prefix">上次阅读至</span>
                    <strong class="reader-bookmark-title">
                      {{ pad2(bookmarkTargetEntry.order) }} {{ bookmarkTargetEntry.block.title }}
                    </strong>
                    <span v-if="bookmarkPercent > 0" class="reader-bookmark-pct">{{ bookmarkPercent }}%</span>
                  </p>
                </div>
                <div class="reader-bookmark-actions">
                  <button
                    type="button"
                    class="reader-btn-primary reader-bm-btn"
                    data-testid="bookmark-resume"
                    @click="resumeFromBookmark"
                  >
                    从上次位置继续
                  </button>
                  <button
                    type="button"
                    class="reader-btn-outline reader-bm-btn"
                    data-testid="bookmark-restart"
                    @click="restartFromTop"
                  >
                    从头开始
                  </button>
                  <button
                    type="button"
                    class="reader-bm-close"
                    aria-label="关闭书签提示"
                    @click="dismissBookmark"
                  >
                    <X :size="14" :stroke-width="2" aria-hidden="true" />
                  </button>
                </div>
              </div>
            </Transition>

            <header class="reader-masthead">
              <h1 class="reader-title">{{ resource.title }}</h1>
              <div class="reader-meta">
                <template v-if="isRawMarkdown">
                  <span class="reader-meta-tag">Markdown 原文</span>
                  <span class="reader-meta-dot" aria-hidden="true" />
                  <span>{{ sortedBlocks.length }} 个章节</span>
                </template>
                <span v-else>{{ sortedBlocks.length }} 个知识板块</span>
                <template v-if="totalKeyPoints">
                  <span class="reader-meta-dot" aria-hidden="true" />
                  <span>{{ totalKeyPoints }} 条关键点</span>
                </template>
                <template v-if="totalWorkedExamples">
                  <span class="reader-meta-dot" aria-hidden="true" />
                  <span>{{ totalWorkedExamples }} 道例题</span>
                </template>
                <template v-if="totalImages">
                  <span class="reader-meta-dot" aria-hidden="true" />
                  <span>{{ totalImages }} 张配图</span>
                </template>
                <template v-if="sortedBlocks.length">
                  <span class="reader-meta-dot" aria-hidden="true" />
                  <span>预计阅读 {{ estimatedMinutes }} 分钟</span>
                </template>
              </div>
              <p v-if="resource.summary" class="reader-summary">{{ resource.summary }}</p>
            </header>

            <div v-if="filteredBlocks.length" class="reader-sections">
              <section
                v-for="{ block, order } in filteredBlocks"
                :key="block.id"
                :ref="(el) => setSectionRef(block.id, el)"
                class="reader-section"
                :class="{ 'is-collapsed': !expanded.has(block.id), 'is-bookmark-target': highlightedBlockId === block.id }"
                :data-block-id="block.id"
              >
                <button
                  type="button"
                  class="reader-sec-head"
                  :aria-expanded="expanded.has(block.id)"
                  :aria-controls="`resource-block-${block.id}`"
                  @click="toggleBlock(block.id)"
                >
                  <span class="reader-sec-num">{{ pad2(order) }}</span>
                  <h2 class="reader-sec-title">{{ block.title }}</h2>
                  <span v-if="block.pageRange" class="reader-page-chip">P.{{ block.pageRange }}</span>
                  <ChevronDown class="reader-sec-chev" :size="17" :stroke-width="1.8" aria-hidden="true" />
                </button>

                <div
                  v-show="expanded.has(block.id)"
                  :id="`resource-block-${block.id}`"
                  class="reader-sec-body"
                >
                  <!-- 导读摘要 -->
                  <p v-if="block.summary" class="reader-sec-summary">
                    <template v-for="(seg, sIdx) in parseRichSegments(block.summary)" :key="sIdx">
                      <span v-if="seg.type === 'lead'" class="reader-lead-term">{{ seg.text }}</span>
                      <code v-else-if="seg.type === 'code'" class="reader-inline-code">{{ seg.text }}</code>
                      <template v-else>{{ seg.text }}</template>
                    </template>
                  </p>

                  <!-- 精讲正文图文混排流（配图按对应段落就地内嵌渲染，Markdown 经 DOMPurify 白名单消毒） -->
                  <div v-if="contentFlowOf(block).length" class="reader-flow">
                    <template v-for="(segment, segIdx) in contentFlowOf(block)" :key="`${block.id}-seg-${segIdx}`">
                      <!-- eslint-disable-next-line vue/no-v-html -- 经 DOMPurify 白名单消毒 -->
                      <div
                        v-if="segment.type === 'markdown'"
                        class="reader-markdown"
                        v-html="segment.html"
                      />
                      <div v-else class="reader-inline-figures">
                        <div
                          class="reader-figure-grid"
                          :class="{ 'is-multi': segment.images.length > 1 }"
                        >
                          <figure
                            v-for="img in segment.images"
                            :key="img.storedFileId"
                            class="reader-figure"
                          >
                            <button
                              v-if="!failedImages.has(img.storedFileId)"
                              type="button"
                              class="reader-figure-trigger"
                              :aria-label="`放大查看：${img.caption || '讲义配图'}`"
                              @click="openLightbox(img)"
                            >
                              <AuthenticatedImage
                                :src="img.url"
                                :alt="img.caption || '讲义配图'"
                                class="reader-figure-img"
                                @error="markImageFailed(img.storedFileId)"
                              />
                              <span class="reader-figure-zoom" aria-hidden="true">
                                <ZoomIn :size="14" :stroke-width="1.8" />
                              </span>
                            </button>
                            <div v-else class="reader-figure-fallback" role="status">
                              配图加载失败
                            </div>
                            <figcaption class="reader-figcaption">
                              <span>{{ img.caption || '讲义配图' }}</span>
                              <span v-if="img.pageNo" class="reader-page-chip">P.{{ img.pageNo }}</span>
                            </figcaption>
                          </figure>
                        </div>
                      </div>
                    </template>
                  </div>

                  <!-- 核心要点（始终在「只看关键点」模式保留） -->
                  <div v-if="block.keyPoints?.length" class="reader-kp-wrap">
                    <h3 class="reader-subhead">关键点</h3>
                    <ul class="reader-kp-list">
                      <li v-for="(point, pIdx) in block.keyPoints" :key="pIdx">
                        <template v-for="(seg, sIdx) in parseRichSegments(point)" :key="sIdx">
                          <span v-if="seg.type === 'lead'" class="reader-lead-term">{{ seg.text }}</span>
                          <code v-else-if="seg.type === 'code'" class="reader-inline-code">{{ seg.text }}</code>
                          <template v-else>{{ seg.text }}</template>
                        </template>
                      </li>
                    </ul>
                  </div>

                  <!-- 示例与场景 -->
                  <div v-if="block.examples?.length" class="reader-ex-box">
                    <h3 class="reader-subhead">示例与场景</h3>
                    <ul class="reader-ex-list">
                      <li v-for="(example, eIdx) in block.examples" :key="eIdx">
                        <template v-for="(seg, sIdx) in parseRichSegments(example)" :key="sIdx">
                          <span v-if="seg.type === 'lead'" class="reader-lead-term">{{ seg.text }}</span>
                          <code v-else-if="seg.type === 'code'" class="reader-inline-code">{{ seg.text }}</code>
                          <template v-else>{{ seg.text }}</template>
                        </template>
                      </li>
                    </ul>
                  </div>

                  <!-- 典型例题（默认折叠解析，支持先思考再核对） -->
                  <div v-if="block.workedExamples?.length" class="reader-worked-wrap">
                    <h3 class="reader-subhead">典型例题</h3>
                    <div class="reader-worked-list">
                      <div
                        v-for="(item, wIdx) in block.workedExamples"
                        :key="wIdx"
                        class="reader-worked-item"
                      >
                        <div class="reader-worked-head">
                          <span class="reader-worked-idx">例题 {{ wIdx + 1 }}</span>
                          <span v-if="item.title" class="reader-worked-title">{{ item.title }}</span>
                        </div>
                        <!-- eslint-disable-next-line vue/no-v-html -- 经 DOMPurify 白名单消毒 -->
                        <div
                          class="reader-worked-prompt reader-markdown-compact"
                          v-html="renderSafeMarkdown(item.prompt)"
                        />
                        <div v-if="item.solution || item.answer" class="reader-worked-actions">
                          <button
                            type="button"
                            class="reader-worked-toggle"
                            :aria-expanded="revealedSolutions.has(solutionKey(block.id, wIdx))"
                            @click="toggleSolution(block.id, wIdx)"
                          >
                            <span>{{ revealedSolutions.has(solutionKey(block.id, wIdx)) ? '收起解析与答案' : '查看解析与答案' }}</span>
                            <ChevronDown
                              class="reader-worked-chev"
                              :class="{ 'is-open': revealedSolutions.has(solutionKey(block.id, wIdx)) }"
                              :size="14"
                              :stroke-width="1.8"
                              aria-hidden="true"
                            />
                          </button>
                        </div>
                        <div
                          v-if="(item.solution || item.answer) && revealedSolutions.has(solutionKey(block.id, wIdx))"
                          class="reader-worked-solution"
                        >
                          <!-- eslint-disable-next-line vue/no-v-html -- 经 DOMPurify 白名单消毒 -->
                          <div
                            v-if="item.solution"
                            class="reader-markdown-compact reader-worked-steps"
                            v-html="renderSafeWorkedSolution(item.solution)"
                          />
                          <div v-if="item.answer" class="reader-worked-answer">
                            <span class="reader-worked-answer-label">结论</span>
                            <span class="reader-worked-answer-text">{{ item.answer }}</span>
                          </div>
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
              </section>
            </div>

            <div v-else-if="sortedBlocks.length" class="reader-empty" role="status">
              <p>未找到包含「{{ searchQuery.trim() }}」的知识板块</p>
              <button type="button" class="reader-btn-outline" @click="searchQuery = ''">清空筛选</button>
            </div>

            <p v-else class="reader-empty" role="status">暂无知识板块</p>

            <footer v-if="filteredBlocks.length > 2" class="reader-sheet-foot">
              <button type="button" class="reader-btn-ghost" @click="scrollToTop">返回顶部</button>
            </footer>
          </article>

          <!-- 右侧常驻目录栏 -->
          <aside v-if="sortedBlocks.length" class="reader-toc" aria-label="本讲目录">
            <div class="reader-toc-head">
              <span>本讲目录</span>
              <span class="reader-toc-counter">
                {{ activeEntry ? activeEntry.order : 0 }} / {{ sortedBlocks.length }}
              </span>
            </div>

            <div class="reader-toc-search-wrap">
              <Search class="reader-toc-search-icon" :size="14" :stroke-width="1.8" aria-hidden="true" />
              <input
                v-model="searchQuery"
                type="search"
                class="reader-toc-search"
                :placeholder="isRawMarkdown ? `筛选 ${sortedBlocks.length} 个章节…` : `筛选 ${sortedBlocks.length} 个知识板块…`"
                aria-label="筛选知识板块"
              />
            </div>

            <nav aria-label="讲义大纲导航" class="reader-toc-nav">
              <ul v-if="filteredBlocks.length" class="reader-toc-list">
                <li v-for="{ block, order } in filteredBlocks" :key="block.id" class="reader-toc-item">
                  <button
                    type="button"
                    class="reader-toc-link"
                    :class="{ 'is-active': activeEntry?.block.id === block.id && !activeHeadingId }"
                    :aria-current="activeEntry?.block.id === block.id && !activeHeadingId ? 'location' : undefined"
                    @click="jumpToBlock(block.id)"
                  >
                    <span class="reader-toc-title">{{ pad2(order) }} {{ block.title }}</span>
                    <span v-if="block.pageRange" class="reader-toc-pg">P.{{ block.pageRange }}</span>
                  </button>
                  <ul v-if="isRawMarkdown && subheadingsOf(block.id).length" class="reader-toc-sublist">
                    <li v-for="sub in subheadingsOf(block.id)" :key="sub.id">
                      <button
                        type="button"
                        class="reader-toc-sublink"
                        :class="{ 'is-depth-4': sub.level === 4, 'is-active': activeHeadingId === sub.id }"
                        :aria-current="activeHeadingId === sub.id ? 'location' : undefined"
                        @click="jumpToSubheading(block.id, sub.id)"
                      >
                        {{ sub.text }}
                      </button>
                    </li>
                  </ul>
                </li>
              </ul>
              <p v-else class="reader-toc-empty" role="status">{{ isRawMarkdown ? '无匹配章节' : '无匹配板块' }}</p>
            </nav>

            <RouterLink :to="`/subjects/${subjectId}/assistant`" class="reader-toc-ai">
              <span>向 AI 助教提问本讲义</span>
              <ArrowRight :size="14" :stroke-width="1.8" aria-hidden="true" />
            </RouterLink>
          </aside>
        </div>
      </template>
    </div>

    <!-- 配图大图查看层 -->
    <Teleport to="body">
      <div
        v-if="lightboxImage"
        class="reader-lightbox"
        role="dialog"
        aria-modal="true"
        :aria-label="lightboxImage.caption || '查看讲义配图'"
        @click.self="closeLightbox"
      >
        <div class="reader-lightbox-panel">
          <div class="reader-lightbox-head">
            <span class="reader-lightbox-caption">
              {{ lightboxImage.caption || '讲义配图' }}
              <template v-if="lightboxImage.pageNo"> · P.{{ lightboxImage.pageNo }}</template>
            </span>
            <button
              type="button"
              class="reader-lightbox-close"
              aria-label="关闭大图预览"
              @click="closeLightbox"
            >
              <X :size="18" :stroke-width="1.8" aria-hidden="true" />
            </button>
          </div>
          <div class="reader-lightbox-body">
            <AuthenticatedImage
              :src="lightboxImage.url"
              :alt="lightboxImage.caption || '讲义配图'"
              class="reader-lightbox-img"
            />
          </div>
        </div>
      </div>
    </Teleport>

    <ConfirmModal
      :open="editVisible"
      title="编辑资源信息"
      confirm-text="保存"
      :loading="saving"
      @confirm="saveEdit"
      @cancel="editVisible = false"
    >
      <form class="resource-edit-form" @submit.prevent="saveEdit">
        <p v-if="editError" class="edit-error" role="alert">{{ editError }}</p>
        <label for="resource-edit-title">标题</label>
        <input
          id="resource-edit-title"
          v-model="editForm.title"
          :disabled="saving"
          maxlength="255"
          required
          autocomplete="off"
        />
        <span class="field-count">{{ editForm.title.length }} / 255</span>
        <label for="resource-edit-summary">摘要</label>
        <textarea
          id="resource-edit-summary"
          v-model="editForm.summary"
          :disabled="saving"
          maxlength="2000"
          rows="5"
        />
        <span class="field-count">{{ editForm.summary.length }} / 2000</span>
      </form>
    </ConfirmModal>
  </div>
</template>

<style scoped>
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
  border: 0;
}

.reader-shell {
  --reader-code-bg: #F1F2F5;
  --reader-code-fg: var(--jade-700);
  --reader-example-bg: #F6F7F9;
  --reader-table-stripe: rgba(15, 23, 21, 0.02);
  --reader-table-empty: rgba(15, 23, 21, 0.014);

  flex: 1 1 auto;
  min-width: 0;
  min-height: 0;
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--bg-page);
  color: var(--text-900);
}

:global(html.dark) .reader-shell {
  --reader-code-bg: #23232C;
  --reader-code-fg: var(--jade-700);
  --reader-example-bg: #1B1B22;
  --reader-table-stripe: rgba(255, 255, 255, 0.028);
  --reader-table-empty: rgba(255, 255, 255, 0.016);
}

/* ===== Sticky Top Bar ===== */
.reader-topbar {
  position: relative;
  flex-shrink: 0;
  min-height: 54px;
  padding: 10px 28px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  background: var(--surface-glass);
  backdrop-filter: blur(12px);
  border-bottom: 1px solid var(--border-200);
  z-index: 10;
}

.reader-progress-line {
  position: absolute;
  left: 0;
  right: 0;
  bottom: -1px;
  height: 2px;
  background: var(--jade-600);
  transform-origin: left center;
  will-change: transform;
  transition: transform 110ms linear;
}

.reader-crumb {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  flex: 1 1 auto;
  font-size: 13px;
  color: var(--text-500);
}

.reader-back-link {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 8px 5px 4px;
  border-radius: 7px;
  color: var(--text-500);
  text-decoration: none;
  white-space: nowrap;
  flex-shrink: 0;
  transition: background-color 140ms ease, color 140ms ease;
}

.reader-back-link:hover {
  color: var(--text-900);
  background: var(--surface-hover);
}

.reader-crumb-sep {
  color: var(--border-200);
  flex-shrink: 0;
}

.reader-crumb-current {
  color: var(--text-900);
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  min-width: 0;
}

.reader-tools {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

/* ===== Buttons ===== */
.reader-btn-primary,
.reader-btn-outline,
.reader-btn-ghost {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  border: 0;
  font-family: var(--font-body);
  font-size: 13px;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 140ms ease, border-color 140ms ease, color 140ms ease, opacity 140ms ease;
}

.reader-btn-primary {
  height: 34px;
  padding: 0 14px;
  border-radius: 8px;
  font-weight: 500;
  background: var(--btn-primary-bg);
  color: var(--btn-primary-fg);
  box-shadow: var(--btn-primary-shadow);
}

.reader-btn-primary:hover:not(:disabled) {
  opacity: 0.92;
}

.reader-btn-primary:disabled,
.reader-btn-outline:disabled {
  opacity: 0.56;
  cursor: not-allowed;
}

.reader-btn-outline {
  height: 34px;
  padding: 0 12px;
  border-radius: 8px;
  font-weight: 500;
  color: var(--text-900);
  background: var(--btn-outline-bg);
  border: 1px solid var(--border-200);
  box-shadow: var(--btn-outline-shadow);
}

.reader-btn-outline:hover:not(:disabled) {
  border-color: var(--primary-500);
}

.reader-btn-ghost {
  height: 32px;
  padding: 0 10px;
  border-radius: 7px;
  background: transparent;
  color: var(--text-500);
}

.reader-btn-ghost:hover {
  color: var(--text-900);
  background: var(--surface-hover);
}

.reader-btn-ghost.is-on {
  color: var(--jade-700);
  background: var(--jade-soft);
  font-weight: 500;
}

/* ===== Reading Scroll Canvas ===== */
.reader-scroll {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding: 24px clamp(18px, 2.4vw, 32px) 64px;
  scrollbar-width: thin;
  scrollbar-color: var(--border-200) transparent;
}

.reader-state-wrap,
.reader-action-alert-wrap {
  max-width: 960px;
  margin: 0 auto 18px;
}

.reader-error-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 18px;
  border-radius: 12px;
  border: 1px solid var(--danger-200);
  background: var(--danger-50);
  color: var(--danger-600);
  font-size: 14px;
}

.reader-layout {
  max-width: 1340px;
  margin: 0 auto;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 252px;
  gap: 28px;
  align-items: start;
}

.reader-layout.is-single {
  max-width: 960px;
  grid-template-columns: minmax(0, 1fr);
}

/* ===== Unified Editorial Paper Sheet ===== */
.reader-sheet {
  min-width: 0;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: 14px;
  box-shadow: var(--shadow-card);
  padding: 38px clamp(28px, 3.6vw, 48px) 48px;
}

/* ===== Resume Reading Bookmark Prompt ===== */
.reader-bookmark-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px 16px;
  margin-bottom: 24px;
  padding: 12px 14px 12px 16px;
  border-radius: 10px;
  border: 1px solid var(--border-200);
  background: var(--surface-raised);
}

.reader-bookmark-info {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  flex: 1 1 280px;
}

.reader-bookmark-icon {
  color: var(--jade-600);
  flex-shrink: 0;
}

.reader-bookmark-copy {
  margin: 0;
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
  font-size: 13.5px;
  line-height: 1.5;
  color: var(--text-700);
}

.reader-bookmark-prefix {
  color: var(--text-500);
  white-space: nowrap;
}

.reader-bookmark-title {
  color: var(--text-900);
  font-weight: 600;
  overflow-wrap: anywhere;
}

.reader-bookmark-pct {
  font-family: var(--font-mono);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  color: var(--jade-700, var(--jade-600));
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  padding: 1px 7px;
  border-radius: 999px;
  white-space: nowrap;
}

.reader-bookmark-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.reader-bm-btn {
  height: 30px;
  padding: 0 11px;
  font-size: 12.5px;
  border-radius: 7px;
}

.reader-bm-close {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--text-500);
  cursor: pointer;
  transition: background-color 120ms ease, color 120ms ease;
}

.reader-bm-close:hover {
  background: var(--surface-hover);
  color: var(--text-900);
}

.reader-bm-enter-active,
.reader-bm-leave-active {
  transition: opacity 180ms ease, transform 180ms ease;
}

.reader-bm-enter-from,
.reader-bm-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}

.reader-section.is-bookmark-target {
  border-radius: 10px;
  background: color-mix(in srgb, var(--jade-600) 7%, transparent);
  padding-inline: 14px;
  margin-inline: -14px;
  transition: background-color 420ms ease;
}

.reader-masthead {
  padding-bottom: 28px;
  border-bottom: 1px solid var(--border-200);
}

.reader-title {
  margin: 0;
  font-family: var(--font-display);
  font-size: 30px;
  line-height: 1.3;
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--text-900);
  text-wrap: balance;
}

.reader-meta {
  margin-top: 12px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  font-size: 13px;
  color: var(--text-500);
  font-variant-numeric: tabular-nums;
}

.reader-meta-dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--border-200);
}

.reader-meta-tag {
  font-family: var(--font-mono);
  font-size: 11.5px;
  font-weight: 600;
  color: var(--jade-600);
  background: var(--jade-soft);
  padding: 2px 8px;
  border-radius: 999px;
}

.reader-summary {
  margin-top: 16px;
  font-size: 15px;
  line-height: 1.85;
  color: var(--text-700);
}

/* ===== Seamless Knowledge Sections ===== */
.reader-section {
  padding: 32px 0;
  border-bottom: 1px solid var(--border-100);
  scroll-margin-top: 24px;
}

.reader-section:last-child {
  border-bottom: 0;
  padding-bottom: 8px;
}

.reader-sec-head {
  width: 100%;
  display: flex;
  align-items: baseline;
  gap: 12px;
  padding: 2px 0;
  border: 0;
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.reader-sec-num {
  font-family: var(--font-mono);
  font-size: 12.5px;
  font-weight: 600;
  color: var(--jade-600);
  font-variant-numeric: tabular-nums;
  flex-shrink: 0;
  width: 22px;
}

.reader-sec-title {
  flex: 1;
  min-width: 0;
  margin: 0;
  font-family: var(--font-display);
  font-size: 20px;
  line-height: 1.4;
  font-weight: 700;
  color: var(--text-900);
}

.reader-page-chip {
  font-family: var(--font-mono);
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
  color: var(--text-500);
  background: var(--surface-raised);
  border: 1px solid var(--border-100);
  padding: 2px 8px;
  border-radius: 999px;
  white-space: nowrap;
  flex-shrink: 0;
}

.reader-sec-chev {
  color: var(--text-500);
  flex-shrink: 0;
  align-self: center;
  transition: transform 160ms var(--ease-out);
}

.reader-section.is-collapsed .reader-sec-chev {
  transform: rotate(-90deg);
}

.reader-sec-body {
  margin-top: 14px;
  padding-left: 34px;
}

.reader-sec-summary {
  margin: 0;
  font-size: 15.5px;
  line-height: 1.88;
  color: var(--text-700);
}

/* ===== Rich Markdown Prose ===== */
.reader-markdown {
  margin-top: 16px;
  font-size: 15px;
  line-height: 1.88;
  color: var(--text-700);
  word-break: break-word;
}

.reader-markdown-compact {
  font-size: 14.5px;
  line-height: 1.82;
  color: var(--text-700);
  word-break: break-word;
}

.reader-markdown :deep(h3),
.reader-markdown-compact :deep(h3) {
  margin: 22px 0 8px;
  font-family: var(--font-display);
  font-size: 16.5px;
  line-height: 1.45;
  font-weight: 700;
  color: var(--text-900);
  scroll-margin-top: 24px;
}

.reader-markdown :deep(h4),
.reader-markdown-compact :deep(h4) {
  margin: 18px 0 6px;
  font-family: var(--font-display);
  font-size: 15px;
  line-height: 1.45;
  font-weight: 700;
  color: var(--text-900);
  scroll-margin-top: 24px;
}

.reader-markdown :deep(h5),
.reader-markdown :deep(h6),
.reader-markdown-compact :deep(h5),
.reader-markdown-compact :deep(h6) {
  margin: 14px 0 6px;
  font-family: var(--font-display);
  font-size: 14.5px;
  font-weight: 600;
  color: var(--text-700);
}

.reader-markdown :deep(h3:first-child),
.reader-markdown :deep(h4:first-child),
.reader-markdown :deep(h5:first-child),
.reader-markdown :deep(h6:first-child),
.reader-markdown :deep(p:first-child),
.reader-markdown-compact :deep(p:first-child) {
  margin-top: 0;
}

.reader-markdown :deep(a),
.reader-markdown-compact :deep(a) {
  color: var(--jade-600);
  text-decoration: underline;
  text-underline-offset: 3px;
}

.reader-markdown :deep(a:hover),
.reader-markdown-compact :deep(a:hover) {
  opacity: 0.82;
}

.reader-markdown :deep(hr),
.reader-markdown-compact :deep(hr) {
  border: 0;
  border-top: 1px solid var(--border-100);
  margin: 20px 0;
}

.reader-markdown :deep(p),
.reader-markdown-compact :deep(p) {
  margin: 10px 0;
}

.reader-markdown :deep(p:last-child),
.reader-markdown-compact :deep(p:last-child) {
  margin-bottom: 0;
}

.reader-markdown :deep(strong),
.reader-markdown-compact :deep(strong) {
  color: var(--text-900);
  font-weight: 600;
}

.reader-markdown :deep(ul),
.reader-markdown-compact :deep(ul) {
  margin: 10px 0;
  padding-left: 22px;
  list-style: disc;
}

.reader-markdown :deep(ul ul),
.reader-markdown-compact :deep(ul ul) {
  margin: 4px 0;
  list-style: circle;
}

.reader-markdown :deep(ol),
.reader-markdown-compact :deep(ol) {
  margin: 10px 0;
  padding-left: 24px;
  list-style: decimal;
}

.reader-markdown :deep(li),
.reader-markdown-compact :deep(li) {
  margin: 5px 0;
  padding-left: 2px;
}

.reader-markdown :deep(li::marker),
.reader-markdown-compact :deep(li::marker) {
  color: var(--text-500);
}

.reader-markdown :deep(code),
.reader-markdown-compact :deep(code) {
  font-family: var(--font-mono);
  font-size: 0.87em;
  padding: 1px 5px;
  border-radius: 5px;
  background: var(--reader-code-bg);
  color: var(--reader-code-fg);
}

.reader-markdown :deep(pre),
.reader-markdown-compact :deep(pre) {
  margin: 14px 0;
  padding: 14px 16px;
  border-radius: 10px;
  background: var(--reader-example-bg);
  overflow-x: auto;
  font-family: var(--font-mono);
  font-size: 13px;
  line-height: 1.65;
}

.reader-markdown :deep(pre code),
.reader-markdown-compact :deep(pre code) {
  padding: 0;
  background: transparent;
  color: var(--text-900);
  font-size: inherit;
}

.reader-markdown :deep(blockquote),
.reader-markdown-compact :deep(blockquote) {
  margin: 14px 0;
  padding: 4px 0 4px 14px;
  border-left: 1px solid var(--border-200);
  color: var(--text-500);
}

.reader-markdown :deep(.reader-table-wrap),
.reader-markdown-compact :deep(.reader-table-wrap) {
  width: 100%;
  margin: 14px 0 18px;
  border: 1px solid var(--border-200);
  border-radius: 10px;
  background: var(--bg-surface);
  overflow-x: auto;
}

.reader-markdown :deep(.reader-table-wrap:last-child),
.reader-markdown-compact :deep(.reader-table-wrap:last-child) {
  margin-bottom: 0;
}

.reader-markdown :deep(table),
.reader-markdown-compact :deep(table) {
  display: table;
  width: 100%;
  margin: 0;
  border-collapse: collapse;
  font-size: 14px;
  line-height: 1.68;
  font-variant-numeric: tabular-nums;
}

.reader-markdown :deep(th),
.reader-markdown :deep(td),
.reader-markdown-compact :deep(th),
.reader-markdown-compact :deep(td) {
  padding: 10px 14px;
  border-right: 1px solid var(--border-100);
  border-bottom: 1px solid var(--border-100);
  text-align: left;
  vertical-align: top;
}

.reader-markdown :deep(th:last-child),
.reader-markdown :deep(td:last-child),
.reader-markdown-compact :deep(th:last-child),
.reader-markdown-compact :deep(td:last-child) {
  border-right: 0;
}

.reader-markdown :deep(tbody tr:last-child td),
.reader-markdown-compact :deep(tbody tr:last-child td) {
  border-bottom: 0;
}

.reader-markdown :deep(th),
.reader-markdown-compact :deep(th) {
  background: var(--surface-raised);
  color: var(--text-900);
  font-size: 13.5px;
  font-weight: 600;
  border-bottom: 1px solid var(--border-200);
}

.reader-markdown :deep(.reader-md-table tbody tr:nth-child(even) td),
.reader-markdown-compact :deep(.reader-md-table tbody tr:nth-child(even) td) {
  background: var(--reader-table-stripe);
}

/* Auto-framed Key-Value Table */
.reader-markdown :deep(.reader-kv-table .reader-kv-key),
.reader-markdown-compact :deep(.reader-kv-table .reader-kv-key) {
  width: 24%;
  min-width: 116px;
  background: var(--surface-raised);
  color: var(--text-900);
  font-weight: 600;
  border-right: 1px solid var(--border-200);
}

.reader-markdown :deep(.reader-kv-table .reader-kv-val),
.reader-markdown-compact :deep(.reader-kv-table .reader-kv-val) {
  color: var(--text-700);
}

.reader-markdown :deep(.reader-kv-table .reader-kv-full),
.reader-markdown-compact :deep(.reader-kv-table .reader-kv-full) {
  color: var(--text-700);
}

/* Auto-framed Multi-Column Enumeration Table */
.reader-markdown :deep(.reader-enum-table),
.reader-markdown-compact :deep(.reader-enum-table) {
  table-layout: fixed;
}

.reader-markdown :deep(.reader-enum-table .reader-enum-cell),
.reader-markdown-compact :deep(.reader-enum-table .reader-enum-cell) {
  color: var(--text-700);
  overflow-wrap: break-word;
}

.reader-markdown :deep(.reader-enum-table tbody tr:nth-child(even) .reader-enum-cell),
.reader-markdown-compact :deep(.reader-enum-table tbody tr:nth-child(even) .reader-enum-cell) {
  background: var(--reader-table-stripe);
}

.reader-markdown :deep(.reader-enum-table .reader-enum-empty),
.reader-markdown-compact :deep(.reader-enum-table .reader-enum-empty) {
  background: var(--reader-table-empty);
}

.reader-markdown :deep(.reader-enum-inner),
.reader-markdown-compact :deep(.reader-enum-inner) {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.reader-markdown :deep(.reader-enum-idx),
.reader-markdown-compact :deep(.reader-enum-idx) {
  font-family: var(--font-mono);
  font-size: 12px;
  color: var(--text-500);
  flex-shrink: 0;
  min-width: 18px;
}

.reader-markdown :deep(.reader-enum-body),
.reader-markdown-compact :deep(.reader-enum-body) {
  min-width: 0;
  flex: 1;
}

/* ===== Key Points ===== */
.reader-kp-wrap {
  margin-top: 22px;
}

.reader-subhead {
  margin: 0 0 10px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.06em;
  color: var(--text-500);
}

.reader-kp-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.reader-kp-list li {
  position: relative;
  padding-left: 18px;
  font-size: 15px;
  line-height: 1.82;
  color: var(--text-700);
}

.reader-kp-list li::before {
  content: '';
  position: absolute;
  left: 2px;
  top: 11px;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--jade-600);
}

/* ===== Inline & Extracted Important Figures ===== */
.reader-flow {
  display: flex;
  flex-direction: column;
}

.reader-flow > .reader-markdown + .reader-inline-figures,
.reader-flow > .reader-inline-figures + .reader-markdown {
  margin-top: 18px;
}

.reader-inline-figures {
  margin-block: 6px;
}

.reader-figures-wrap {
  margin-top: 24px;
}

.reader-figure-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 16px;
}

.reader-figure-grid.is-multi {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.reader-figure {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.reader-figure-trigger {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  padding: 12px;
  border: 1px solid var(--border-100);
  border-radius: 10px;
  background: var(--reader-example-bg);
  cursor: zoom-in;
  overflow: hidden;
  transition: border-color 140ms ease;
}

.reader-figure-trigger:hover {
  border-color: var(--jade-600);
}

.reader-figure-img {
  display: block;
  max-width: 100%;
  max-height: 440px;
  width: auto;
  height: auto;
  border-radius: 6px;
  object-fit: contain;
}

.reader-figure-grid.is-multi .reader-figure-img {
  max-height: 340px;
}

.reader-figure-zoom {
  position: absolute;
  right: 10px;
  bottom: 10px;
  width: 28px;
  height: 28px;
  border-radius: 7px;
  display: grid;
  place-items: center;
  background: var(--surface-glass);
  color: var(--text-700);
  border: 1px solid var(--border-200);
  opacity: 0;
  transition: opacity 140ms ease;
}

.reader-figure-trigger:hover .reader-figure-zoom,
.reader-figure-trigger:focus-visible .reader-figure-zoom {
  opacity: 1;
}

.reader-figure-fallback {
  padding: 28px 16px;
  border-radius: 10px;
  background: var(--reader-example-bg);
  color: var(--text-500);
  font-size: 13px;
  text-align: center;
}

.reader-figcaption {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  padding: 0 2px;
  font-size: 13px;
  line-height: 1.55;
  color: var(--text-500);
}

/* ===== Examples ===== */
.reader-ex-box {
  margin-top: 22px;
  padding: 16px 20px;
  border-radius: 10px;
  background: var(--reader-example-bg);
}

.reader-ex-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.reader-ex-list li {
  font-size: 14px;
  line-height: 1.78;
  color: var(--text-700);
}

.reader-ex-list li + li {
  padding-top: 8px;
  border-top: 1px dashed var(--border-200);
}

/* ===== Worked Examples (例题) ===== */
.reader-worked-wrap {
  margin-top: 24px;
}

.reader-worked-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.reader-worked-item {
  padding: 18px 20px;
  border-radius: 10px;
  background: var(--reader-example-bg);
}

.reader-worked-head {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}

.reader-worked-idx {
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 600;
  color: var(--jade-700);
  font-variant-numeric: tabular-nums;
}

.reader-worked-title {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--text-900);
}

.reader-worked-actions {
  margin-top: 12px;
}

.reader-worked-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border-radius: 7px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  color: var(--text-700);
  font-family: var(--font-body);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: border-color 140ms ease, color 140ms ease;
}

.reader-worked-toggle:hover {
  border-color: var(--jade-600);
  color: var(--text-900);
}

.reader-worked-chev {
  transition: transform 160ms var(--ease-out);
}

.reader-worked-chev.is-open {
  transform: rotate(180deg);
}

.reader-worked-solution {
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px dashed var(--border-200);
}

.reader-markdown-compact.reader-worked-steps :deep(h4) {
  margin: 14px 0 8px;
  font-size: 14px;
  font-weight: 700;
  color: var(--text-900);
}

.reader-markdown-compact.reader-worked-steps :deep(h4:first-child) {
  margin-top: 0;
}

.reader-markdown-compact.reader-worked-steps :deep(ul) {
  margin: 8px 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 0;
}

.reader-markdown-compact.reader-worked-steps :deep(ul > li) {
  position: relative;
  margin: 0;
  padding: 8px 0 8px 16px;
  line-height: 1.78;
  border-top: 1px solid var(--border-100);
}

.reader-markdown-compact.reader-worked-steps :deep(ul > li:first-child) {
  padding-top: 2px;
  border-top: 0;
}

.reader-markdown-compact.reader-worked-steps :deep(ul > li::before) {
  content: '';
  position: absolute;
  left: 2px;
  top: 18px;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--jade-600);
}

.reader-markdown-compact.reader-worked-steps :deep(ul > li:first-child::before) {
  top: 12px;
}

.reader-markdown-compact.reader-worked-steps :deep(ol) {
  margin: 8px 0;
  padding-left: 22px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.reader-markdown-compact.reader-worked-steps :deep(ol > li) {
  margin: 0;
  padding: 2px 0 8px 4px;
  line-height: 1.78;
  border-bottom: 1px solid var(--border-100);
}

.reader-markdown-compact.reader-worked-steps :deep(ol > li:last-child) {
  padding-bottom: 0;
  border-bottom: 0;
}

.reader-markdown-compact.reader-worked-steps :deep(ol > li::marker) {
  font-family: var(--font-mono);
  font-weight: 600;
  color: var(--jade-700);
}

.reader-markdown-compact.reader-worked-steps :deep(p) {
  margin: 8px 0;
}

.reader-worked-answer {
  margin: 12px 0 0;
  padding-top: 10px;
  border-top: 1px solid var(--border-100);
  display: flex;
  align-items: baseline;
  gap: 10px;
  font-size: 14px;
  line-height: 1.7;
  color: var(--text-900);
  font-weight: 500;
}

.reader-worked-answer-text {
  white-space: pre-line;
  min-width: 0;
}

.reader-worked-answer-label {
  flex-shrink: 0;
  font-size: 11.5px;
  font-weight: 600;
  padding: 1px 7px;
  border-radius: 5px;
  background: var(--jade-soft);
  color: var(--jade-700);
}

/* 只看关键点速览模式 */
.reader-sheet.is-kp-only .reader-sec-summary,
.reader-sheet.is-kp-only .reader-flow,
.reader-sheet.is-kp-only .reader-markdown,
.reader-sheet.is-kp-only .reader-inline-figures,
.reader-sheet.is-kp-only .reader-figures-wrap,
.reader-sheet.is-kp-only .reader-ex-box,
.reader-sheet.is-kp-only .reader-worked-wrap {
  display: none;
}

.reader-lead-term {
  font-weight: 600;
  color: var(--text-900);
}

.reader-inline-code {
  font-family: var(--font-mono);
  font-size: 0.87em;
  padding: 1px 5px;
  border-radius: 5px;
  background: var(--reader-code-bg);
  color: var(--reader-code-fg);
}

.reader-empty {
  padding: 44px 0 12px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  text-align: center;
  color: var(--text-500);
  font-size: 14px;
}

.reader-sheet-foot {
  margin-top: 28px;
  padding-top: 18px;
  border-top: 1px solid var(--border-100);
  display: flex;
  justify-content: flex-end;
}

/* ===== Sticky Right TOC Rail ===== */
.reader-toc {
  position: sticky;
  top: 4px;
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-height: calc(100vh - 96px);
}

.reader-toc-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 4px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-500);
}

.reader-toc-counter {
  font-family: var(--font-mono);
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
}

.reader-toc-search-wrap {
  position: relative;
  display: flex;
  align-items: center;
}

.reader-toc-search-icon {
  position: absolute;
  left: 10px;
  color: var(--text-500);
  pointer-events: none;
}

.reader-toc-search {
  width: 100%;
  height: 34px;
  padding: 0 10px 0 30px;
  border-radius: 8px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  color: var(--text-900);
  font-family: var(--font-body);
  font-size: 12.5px;
  transition: border-color 140ms ease;
}

.reader-toc-search::placeholder {
  color: var(--text-500);
}

.reader-toc-search:focus {
  outline: none;
  border-color: var(--jade-600);
}

.reader-toc-nav {
  min-height: 0;
  overflow-y: auto;
  scrollbar-width: thin;
  scrollbar-color: var(--border-200) transparent;
}

.reader-toc-list {
  margin: 0;
  padding: 0 4px 0 0;
  list-style: none;
  border-left: 1px solid var(--border-200);
}

.reader-toc-link {
  position: relative;
  width: 100%;
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 8px 6px 14px;
  border: 0;
  border-radius: 0 6px 6px 0;
  background: transparent;
  text-align: left;
  font-family: var(--font-body);
  font-size: 12.5px;
  line-height: 1.45;
  color: var(--text-500);
  cursor: pointer;
  transition: color 140ms ease, background-color 140ms ease;
}

.reader-toc-link:hover {
  color: var(--text-900);
  background: var(--surface-hover);
}

.reader-toc-link.is-active {
  color: var(--text-900);
  font-weight: 600;
  background: var(--jade-soft);
}

.reader-toc-link.is-active::before {
  content: '';
  position: absolute;
  left: -1px;
  top: 4px;
  bottom: 4px;
  width: 2px;
  border-radius: 2px;
  background: var(--jade-600);
}

.reader-toc-title {
  min-width: 0;
}

.reader-toc-pg {
  font-family: var(--font-mono);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  color: var(--text-500);
  flex-shrink: 0;
}

.reader-toc-sublist {
  margin: 2px 0 6px;
  padding: 0;
  list-style: none;
}

.reader-toc-sublink {
  position: relative;
  width: 100%;
  display: block;
  padding: 4px 8px 4px 26px;
  border: 0;
  border-radius: 0 6px 6px 0;
  background: transparent;
  text-align: left;
  font-family: var(--font-body);
  font-size: 12px;
  line-height: 1.45;
  color: var(--text-500);
  cursor: pointer;
  transition: color 140ms ease, background-color 140ms ease;
}

.reader-toc-sublink.is-depth-4 {
  padding-left: 36px;
  font-size: 11.5px;
}

.reader-toc-sublink:hover {
  color: var(--text-900);
  background: var(--surface-hover);
}

.reader-toc-sublink.is-active {
  color: var(--jade-600);
  font-weight: 600;
  background: var(--jade-soft);
}

.reader-toc-sublink.is-active::before {
  content: '';
  position: absolute;
  left: -1px;
  top: 4px;
  bottom: 4px;
  width: 2px;
  border-radius: 2px;
  background: var(--jade-600);
}

.reader-toc-empty {
  margin: 12px 0;
  padding-left: 14px;
  font-size: 12.5px;
  color: var(--text-500);
}

.reader-toc-ai {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  color: var(--text-700);
  font-size: 12.5px;
  text-decoration: none;
  transition: border-color 140ms ease, color 140ms ease;
}

.reader-toc-ai:hover {
  border-color: var(--jade-600);
  color: var(--text-900);
}

/* ===== Lightbox Modal ===== */
.reader-lightbox {
  position: fixed;
  inset: 0;
  z-index: 2000;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 28px;
  background: rgba(9, 9, 11, 0.72);
  backdrop-filter: blur(4px);
}

.reader-lightbox-panel {
  max-width: min(1040px, 92vw);
  max-height: 90vh;
  display: flex;
  flex-direction: column;
  border-radius: 14px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  box-shadow: var(--shadow-float);
  overflow: hidden;
}

.reader-lightbox-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 18px;
  border-bottom: 1px solid var(--border-200);
}

.reader-lightbox-caption {
  font-size: 13.5px;
  font-weight: 500;
  color: var(--text-900);
}

.reader-lightbox-close {
  width: 32px;
  height: 32px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--text-500);
  display: grid;
  place-items: center;
  cursor: pointer;
}

.reader-lightbox-close:hover {
  background: var(--surface-hover);
  color: var(--text-900);
}

.reader-lightbox-body {
  padding: 20px;
  overflow: auto;
  display: flex;
  align-items: center;
  justify-content: center;
}

.reader-lightbox-img {
  display: block;
  max-width: 100%;
  max-height: 76vh;
  object-fit: contain;
  border-radius: 6px;
}

/* ===== Edit Modal Form ===== */
.resource-edit-form {
  display: grid;
  gap: 8px;
}

.resource-edit-form label {
  color: var(--text-700);
  font-size: 14px;
  font-weight: 500;
}

.resource-edit-form input,
.resource-edit-form textarea {
  width: 100%;
  padding: 10px 12px;
  border: 1px solid var(--border-200);
  border-radius: 8px;
  background: var(--bg-surface);
  color: var(--text-900);
  font: inherit;
}

.resource-edit-form textarea {
  resize: vertical;
}

.field-count {
  justify-self: end;
  color: var(--text-500);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.edit-error {
  margin: 0;
  color: var(--danger-600);
  font-size: 13px;
}

/* ===== Desktop Responsive Adaptations ===== */
@media (max-width: 1240px) {
  .reader-topbar {
    padding: 10px 18px;
  }
  .reader-scroll {
    padding: 20px 18px 56px;
  }
  .reader-layout {
    grid-template-columns: minmax(0, 1fr) 216px;
    gap: 20px;
  }
  .reader-sheet {
    padding: 28px 26px 36px;
  }
}

@media (max-width: 1080px) {
  .reader-figure-grid.is-multi {
    grid-template-columns: minmax(0, 1fr);
  }
  .reader-markdown :deep(.reader-kv-table .reader-kv-key),
  .reader-markdown-compact :deep(.reader-kv-table .reader-kv-key) {
    width: 30%;
    min-width: 96px;
  }
}

@media (max-width: 960px) {
  .reader-layout {
    grid-template-columns: minmax(0, 1fr);
  }
  .reader-toc {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .reader-progress-line,
  .reader-sec-chev,
  .reader-worked-chev,
  .reader-back-link,
  .reader-btn-primary,
  .reader-btn-outline,
  .reader-btn-ghost,
  .reader-toc-link,
  .reader-toc-sublink,
  .reader-toc-ai,
  .reader-toc-search,
  .reader-figure-trigger,
  .reader-figure-zoom,
  .reader-worked-toggle,
  .reader-bm-close,
  .reader-bm-enter-active,
  .reader-bm-leave-active,
  .reader-section.is-bookmark-target {
    transition: none !important;
  }
}
</style>
