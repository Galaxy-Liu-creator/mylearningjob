<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { Bot, ChevronLeft, ChevronRight, FolderUp, History, PenLine, RefreshCw } from 'lucide-vue-next'
import { useUserStore } from '@/stores/user'
import { usePreferenceStore } from '@/stores/preference'
import { getSubjects, type SubjectVO } from '@/api/subject'
import { resolveSubjectVisual } from '@/utils/subjectVisual'

interface ShowcaseSlide {
  key: 'overview' | 'practice' | 'review' | 'preview' | 'assistant'
  tab: string
  title: string
  desc: string
  alt: string
}

const AUTO_ADVANCE_MS = 2000

const SLIDES: readonly ShowcaseSlide[] = [
  {
    key: 'overview',
    tab: '学习总览',
    title: '学习总览 · 366 天学习轨迹与每日目标',
    desc: '累计答题、正确率、连续打卡、学习月历与 7/30 天活跃走势一览无余。',
    alt: '精英学院学习总览工作区：含四项统计卡片、学习月历每日题量、今日目标进度环与活动走势图',
  },
  {
    key: 'practice',
    tab: '套题练习',
    title: '套题与随机练习 · 连贯长卷、答题卡与 AI 解析',
    desc: '整套题目纵向无缝铺陈，支持自由滚动与右侧答题卡双向定位，随时展开每题内联流式 AI 解析。',
    alt: '精英学院新版套题练习长卷工作区：含全题连贯铺陈、即时判题、内联 AI 答案解析及右侧实时答题卡',
  },
  {
    key: 'review',
    tab: '错题复习',
    title: 'SM-2 今日复习 · 四档记忆反馈调度',
    desc: '按遗忘曲线推送待巩固题目，作答后依据重来、困难、良好、简单四档动态排期。',
    alt: '精英学院 SM-2 错题复习工作区：含多选题提交批改反馈与四档掌握程度评分按钮',
  },
  {
    key: 'preview',
    tab: '资料入库',
    title: 'AI 资料入库 · 结构化预览与校核发布',
    desc: '上传 PDF 或 Word 自动提取知识板块与结构化试题，核对难易度与知识点后发布。',
    alt: '精英学院 AI 资料入库预览工作区：含章节知识点标签与结构化试题校对列表',
  },
  {
    key: 'assistant',
    tab: 'AI 助教',
    title: 'AI 学科助教 · 基于讲义溯源的流式问答',
    desc: '保留历史对话会话，AI 回答自动关联本学科已发布讲义片段并附带编号引用溯源。',
    alt: '精英学院 AI 学科助教工作区：含左侧历史会话栏、引用讲义溯源标签与多轮答疑对话',
  },
]

const CORE_CARDS = [
  {
    key: 'import',
    icon: FolderUp,
    title: 'AI 资料入库',
    desc: '上传 PDF / Word / TXT 文档，经安全查杀与后台抽取，预览校核后发布为知识板块或套题。',
    meta: '支持后台历史追踪',
    action: '上传资料 →',
    to: '/import/upload',
    slideIndex: 3,
    delay: '0ms',
  },
  {
    key: 'practice',
    icon: PenLine,
    title: '套题与随机练习',
    desc: '整套模考与按题型配比随机抽题并行，覆盖单选、多选、判断与简答，配备答题卡与 AI 逐题解析。',
    meta: '自动判分与草稿暂存',
    action: '浏览题库 →',
    to: '/subjects',
    slideIndex: 1,
    delay: '60ms',
  },
  {
    key: 'review',
    icon: History,
    title: 'SM-2 错题复习',
    desc: '错题按套题自动归档区分「待攻克 / 已解决」，依据遗忘曲线每日推送待复习队列并动态排期。',
    meta: '四档记忆反馈调节',
    action: '今日复习 →',
    to: '/study/review',
    slideIndex: 2,
    delay: '120ms',
  },
  {
    key: 'assistant',
    icon: Bot,
    title: 'AI 助教与学情档案',
    desc: '学科内引用知识块流式问答，沉淀 366 天横向学习热力图与双轴正确率曲线，支持导出 HTML 报告。',
    meta: '支持离线报告存档',
    action: '进入总览 →',
    to: '/study/dashboard',
    slideIndex: 4,
    delay: '180ms',
  },
] as const

const userStore = useUserStore()
const preferenceStore = usePreferenceStore()

const landingRef = ref<HTMLElement | null>(null)
const carouselShellRef = ref<HTMLElement | null>(null)

const subjects = ref<SubjectVO[]>([])
const contentState = ref<'loading' | 'ready' | 'error'>('loading')

const enabledSubjects = computed(() =>
  subjects.value
    .filter((subject) => subject.status === 1)
    .sort((a, b) => {
      const aHas = (a.questionCount ?? 0) + (a.resourceCount ?? 0) > 0 ? 1 : 0
      const bHas = (b.questionCount ?? 0) + (b.resourceCount ?? 0) > 0 ? 1 : 0
      if (aHas !== bHas) return bHas - aHas
      return (a.sort ?? 0) - (b.sort ?? 0) || a.id - b.id
    }),
)
const featured = computed(() => enabledSubjects.value.slice(0, 4))

// ---------- 多幕实景工作区轮播 ----------
const activeIndex = ref(0)
const progressKey = ref(0)
const skipTransition = ref<boolean[]>(SLIDES.map(() => false))
const isHovering = ref(false)
const hasFocusVisible = ref(false)
const isDocumentHidden = ref(typeof document !== 'undefined' ? document.hidden : false)
const isCarouselInView = ref(true)
const reducedMotion = ref(
  typeof window !== 'undefined' && typeof window.matchMedia === 'function'
    ? window.matchMedia('(prefers-reduced-motion: reduce)').matches
    : false,
)

let autoTimer: number | null = null
let carouselObserver: IntersectionObserver | null = null
let revealObserver: IntersectionObserver | null = null
let motionMediaQuery: MediaQueryList | null = null
const hasMotion = ref(false)

const isCarouselPaused = computed(
  () =>
    reducedMotion.value ||
    isDocumentHidden.value ||
    isHovering.value ||
    hasFocusVisible.value ||
    !isCarouselInView.value,
)

const activeSlide = computed(() => SLIDES[activeIndex.value])

function slideImageSrc(slide: ShowcaseSlide): string {
  return `/showcase/${slide.key}-${preferenceStore.effectiveDark ? 'dark' : 'light'}.jpg?v=20261122c`
}

function getRelPos(idx: number, baseIndex = activeIndex.value): number {
  const total = SLIDES.length
  let diff = (idx - baseIndex + total) % total
  if (diff > total / 2) diff -= total
  return diff
}

function slideClassName(idx: number): string[] {
  const diff = getRelPos(idx)
  const posClass =
    diff === 0
      ? 'is-center'
      : diff === -1
        ? 'is-prev'
        : diff === 1
          ? 'is-next'
          : diff < -1
            ? 'is-far-left'
            : 'is-far-right'
  return skipTransition.value[idx] ? [posClass, 'is-no-anim'] : [posClass]
}

function isPeekSlide(idx: number): boolean {
  const diff = getRelPos(idx)
  return diff === -1 || diff === 1
}

function peekBadgeText(idx: number): string {
  const diff = getRelPos(idx)
  if (diff === -1) return `← ${SLIDES[idx].tab}`
  if (diff === 1) return `${SLIDES[idx].tab} →`
  return ''
}

function slideAriaLabel(idx: number): string | undefined {
  const diff = getRelPos(idx)
  if (diff === -1) return `点击切换上一张：${SLIDES[idx].title}`
  if (diff === 1) return `点击切换下一张：${SLIDES[idx].title}`
  return undefined
}

async function setActiveSlide(nextIdx: number, userTriggered: boolean): Promise<void> {
  const total = SLIDES.length
  const prevBase = activeIndex.value
  const target = (nextIdx + total) % total
  if (target === prevBase) {
    if (userTriggered) {
      progressKey.value++
      restartAutoTimer()
    }
    return
  }

  // 若隐藏侧从最左直接翻到最右（或反向），单帧关闭过渡以免从中央划过
  const crossing = SLIDES.map((_, i) => {
    const prevDiff = getRelPos(i, prevBase)
    const nextDiff = getRelPos(i, target)
    return (prevDiff < -1 && nextDiff > 1) || (prevDiff > 1 && nextDiff < -1)
  })
  skipTransition.value = crossing
  activeIndex.value = target
  progressKey.value++

  if (crossing.some(Boolean)) {
    await nextTick()
    if (carouselShellRef.value) {
      void carouselShellRef.value.offsetWidth
    }
    skipTransition.value = SLIDES.map(() => false)
  }

  if (userTriggered) restartAutoTimer()
}

function clearAutoTimer(): void {
  if (autoTimer !== null) {
    window.clearInterval(autoTimer)
    autoTimer = null
  }
}

function restartAutoTimer(): void {
  clearAutoTimer()
  if (!isCarouselPaused.value) {
    autoTimer = window.setInterval(() => {
      void setActiveSlide(activeIndex.value + 1, false)
    }, AUTO_ADVANCE_MS)
  }
}

function handleSlideClick(idx: number): void {
  if (isPeekSlide(idx)) {
    void setActiveSlide(idx, true)
  }
}

function handleSlideKeydown(event: KeyboardEvent, idx: number): void {
  if ((event.key === 'Enter' || event.key === ' ') && isPeekSlide(idx)) {
    event.preventDefault()
    void setActiveSlide(idx, true)
  }
}

function syncFocusState(): void {
  hasFocusVisible.value = Boolean(carouselShellRef.value?.querySelector(':focus-visible'))
}

function handleFocusOut(): void {
  window.setTimeout(() => {
    syncFocusState()
  }, 0)
}

function handleVisibilityChange(): void {
  isDocumentHidden.value = document.hidden
}

function handleMotionChange(event: MediaQueryListEvent): void {
  reducedMotion.value = event.matches
  hasMotion.value = !event.matches
}

watch(isCarouselPaused, (paused) => {
  if (paused) {
    clearAutoTimer()
  } else if (autoTimer === null) {
    progressKey.value++
    restartAutoTimer()
  }
})

// ---------- 双向滚动渐出动效 ----------
function observeReveals(): void {
  const root = landingRef.value
  if (!root || reducedMotion.value || typeof window === 'undefined' || !('IntersectionObserver' in window)) {
    return
  }
  hasMotion.value = true
  revealObserver?.disconnect()
  revealObserver = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        const el = entry.target as HTMLElement
        if (entry.isIntersecting) {
          el.setAttribute('data-reveal', 'visible')
        } else {
          const aboveTop = entry.boundingClientRect.bottom < 80
          el.setAttribute('data-reveal', aboveTop ? 'up-exit' : '')
        }
      }
    },
    { threshold: [0.08], rootMargin: '-24px 0px -36px 0px' },
  )
  root.querySelectorAll('[data-reveal]').forEach((el) => revealObserver?.observe(el))
}

async function loadSubjects(): Promise<void> {
  contentState.value = 'loading'
  try {
    subjects.value = await getSubjects()
    contentState.value = 'ready'
  } catch {
    contentState.value = 'error'
  }
}

watch([contentState, () => featured.value.length], async () => {
  await nextTick()
  observeReveals()
})

onMounted(() => {
  void loadSubjects()
  document.addEventListener('visibilitychange', handleVisibilityChange)

  if (typeof window !== 'undefined' && typeof window.matchMedia === 'function') {
    motionMediaQuery = window.matchMedia('(prefers-reduced-motion: reduce)')
    reducedMotion.value = motionMediaQuery.matches
    hasMotion.value = !motionMediaQuery.matches
    motionMediaQuery.addEventListener('change', handleMotionChange)
  }

  if (typeof window !== 'undefined' && 'IntersectionObserver' in window && carouselShellRef.value) {
    carouselObserver = new IntersectionObserver(
      (entries) => {
        isCarouselInView.value = Boolean(entries[0]?.isIntersecting)
      },
      { threshold: 0.25 },
    )
    carouselObserver.observe(carouselShellRef.value)
  }

  observeReveals()
  restartAutoTimer()
})

onBeforeUnmount(() => {
  clearAutoTimer()
  carouselObserver?.disconnect()
  revealObserver?.disconnect()
  document.removeEventListener('visibilitychange', handleVisibilityChange)
  motionMediaQuery?.removeEventListener('change', handleMotionChange)
})
</script>

<template>
  <div ref="landingRef" class="landing" :class="{ 'has-motion': hasMotion }">
    <!-- A. 居中克制 Hero + 5 幕实景工作区轮播 -->
    <section id="top" class="hero-section" aria-labelledby="landing-title">
      <div class="hero-copy">
        <h1 id="landing-title" class="font-display">把学科讲义、题库与复习，收进一间<span class="hero-accent">安静书斋</span></h1>
        <p class="hero-subtitle">上传资料自动拆解知识板块与练习套题，配合套题模考、错题归集与 SM-2 记忆复习。</p>

        <div v-if="userStore.isLoggedIn" class="hero-ctas">
          <RouterLink to="/study/dashboard" class="cta-primary">进入学习总览</RouterLink>
          <RouterLink to="/import/upload" class="cta-secondary">上传资料入库</RouterLink>
        </div>
        <div v-else class="hero-ctas">
          <RouterLink to="/register" class="cta-primary">免费注册并开始</RouterLink>
          <RouterLink to="/subjects" class="cta-secondary">浏览公开学科</RouterLink>
        </div>
      </div>

      <div id="showcase" class="showcase-wrap" data-reveal="visible">
        <div
          ref="carouselShellRef"
          class="carousel-shell"
          :class="{ 'is-paused': isCarouselPaused }"
          role="region"
          aria-roledescription="carousel"
          aria-label="系统真实工作区多窗口展示"
          @mouseenter="isHovering = true"
          @mouseleave="isHovering = false"
          @focusin="syncFocusState"
          @focusout="handleFocusOut"
        >
          <div class="carousel-stage">
            <div class="stage-fade is-left" aria-hidden="true" />
            <div class="stage-fade is-right" aria-hidden="true" />
            <div class="carousel-viewport">
              <div class="carousel-spacer" aria-hidden="true" />
              <figure
                v-for="(slide, idx) in SLIDES"
                :key="slide.key"
                class="carousel-slide"
                :class="slideClassName(idx)"
                :tabindex="isPeekSlide(idx) ? 0 : -1"
                :role="isPeekSlide(idx) ? 'button' : undefined"
                :aria-label="slideAriaLabel(idx)"
                @click="handleSlideClick(idx)"
                @keydown="handleSlideKeydown($event, idx)"
              >
                <div class="slide-frame">
                  <div class="slide-clip">
                    <img
                      class="slide-img"
                      :src="slideImageSrc(slide)"
                      :alt="slide.alt"
                      width="1152"
                      height="702"
                      loading="eager"
                    />
                  </div>
                </div>
                <span v-if="isPeekSlide(idx)" class="slide-peek-badge" aria-hidden="true">
                  {{ peekBadgeText(idx) }}
                </span>
              </figure>
            </div>
          </div>

          <div class="carousel-controls">
            <div class="carousel-nav-row">
              <button
                type="button"
                class="carousel-arrow"
                aria-label="切换至上一张工作区窗口"
                @click="setActiveSlide(activeIndex - 1, true)"
              >
                <ChevronLeft :size="16" :stroke-width="2" aria-hidden="true" />
              </button>

              <div class="carousel-pills" role="tablist" aria-label="工作区真实截图导航">
                <button
                  v-for="(slide, idx) in SLIDES"
                  :key="slide.key"
                  type="button"
                  class="c-pill"
                  :class="{ 'is-on': idx === activeIndex }"
                  role="tab"
                  :aria-selected="idx === activeIndex ? 'true' : 'false'"
                  @click="setActiveSlide(idx, true)"
                >
                  <span>{{ slide.tab }}</span>
                  <span v-if="idx === activeIndex" class="slide-progress-track" aria-hidden="true">
                    <i
                      :key="progressKey"
                      class="slide-progress-fill"
                      :class="{ 'is-ticking': !reducedMotion }"
                      :style="{ '--slide-duration': AUTO_ADVANCE_MS + 'ms' }"
                    />
                  </span>
                </button>
              </div>

              <button
                type="button"
                class="carousel-arrow"
                aria-label="切换至下一张工作区窗口"
                @click="setActiveSlide(activeIndex + 1, true)"
              >
                <ChevronRight :size="16" :stroke-width="2" aria-hidden="true" />
              </button>
            </div>

            <p class="carousel-caption" aria-live="polite">
              <strong>{{ activeSlide.title }}</strong>
              <span>{{ activeSlide.desc }}</span>
            </p>
          </div>
        </div>
      </div>
    </section>

    <!-- B. 四张独立浮动卡片 -->
    <section id="core-cards" class="cards-section" aria-labelledby="core-cards-title">
      <div class="landing-wrap">
        <div class="sec-head" data-reveal>
          <div>
            <h2 id="core-cards-title" class="font-display">核心学习闭环</h2>
            <p>围绕真实备考与自学流程设计的四项核心能力，轻量直达工作区。</p>
          </div>
        </div>

        <div class="float-grid">
          <RouterLink
            v-for="card in CORE_CARDS"
            :key="card.key"
            :to="card.to"
            class="float-card"
            data-reveal
            :style="{ '--reveal-delay': card.delay }"
          >
            <div>
              <div class="card-title-row">
                <component :is="card.icon" :size="20" :stroke-width="1.8" aria-hidden="true" />
                <h3 class="font-display">{{ card.title }}</h3>
              </div>
              <p>{{ card.desc }}</p>
            </div>
            <div class="card-foot">
              <span>{{ card.meta }}</span>
              <span>{{ card.action }}</span>
            </div>
          </RouterLink>
        </div>
      </div>
    </section>

    <!-- C. 开放学科馆藏（接入真实 /api/subjects 数据） -->
    <section id="subjects" class="subjects-section" aria-labelledby="subjects-title">
      <div class="landing-wrap">
        <div class="sec-head" data-reveal>
          <div>
            <h2 id="subjects-title" class="font-display">开放学科馆藏</h2>
            <p>进入学科即可浏览学习资源、套题题库与专属 AI 助教。</p>
          </div>
          <RouterLink to="/subjects" class="sec-link">全部学科 →</RouterLink>
        </div>

        <p v-if="contentState === 'loading'" class="content-notice" role="status">正在整理开放学科内容…</p>
        <div v-else-if="contentState === 'error'" class="content-notice content-notice--error" role="status">
          <p>暂时无法获取学科内容，请稍后重试。</p>
          <button type="button" class="retry-btn" @click="loadSubjects">
            <RefreshCw :size="15" aria-hidden="true" />
            重新加载
          </button>
        </div>
        <div v-else-if="featured.length" class="subj-grid">
          <RouterLink
            v-for="(subject, idx) in featured"
            :key="subject.id"
            :to="`/subjects/${subject.id}`"
            class="subj-card"
            data-reveal
            :style="{ '--reveal-delay': `${idx * 60}ms` }"
          >
            <div class="subj-cover">
              <img :src="resolveSubjectVisual(subject).coverUrl" :alt="subject.name" loading="lazy" />
            </div>
            <div class="subj-body">
              <h3 class="font-display">{{ subject.name }}</h3>
              <p>{{ subject.description?.trim() || '进入学科即可浏览学习资源、套题题库与专属 AI 助教。' }}</p>
              <div class="subj-meta">
                <span class="mono">{{ subject.questionSetCount ?? 0 }} 套 · {{ subject.questionCount ?? 0 }} 题</span>
                <span>{{ subject.resourceCount ?? 0 }} 份资料</span>
              </div>
            </div>
          </RouterLink>
        </div>
        <p v-else class="content-notice">学科馆藏正在筹备中，请先前往学科中心查看。</p>
      </div>
    </section>
  </div>
</template>

<style scoped>
.landing {
  --ea-bg: #FFFFFF;
  --ea-surface: #FFFFFF;
  --ea-tray: #EFEFF2;
  --ea-border: rgba(9, 9, 11, 0.095);
  --ea-border-soft: rgba(9, 9, 11, 0.06);
  --ea-text-900: #09090B;
  --ea-text-700: #3F3F46;
  --ea-text-500: #63636E;
  --ea-primary-700: #0B645B;
  --ea-primary-600: #0D7A6E;
  --ea-primary-100: rgba(13, 122, 110, 0.14);
  --ea-primary-50: rgba(13, 122, 110, 0.085);
  --ea-dot-color: rgba(9, 9, 11, 0.055);
  --ea-shadow-window: inset 0 1px 0 #FFFFFF, 0 0 0 1px rgba(9, 9, 11, 0.09), 0 8px 22px rgba(9, 9, 11, 0.06), 0 28px 62px -18px rgba(9, 9, 11, 0.15);
  --ea-shadow-float: inset 0 1px 0 #FFFFFF, 0 0 0 1px rgba(9, 9, 11, 0.075), 0 2px 6px rgba(9, 9, 11, 0.035), 0 14px 30px -12px rgba(9, 9, 11, 0.09);
  --ea-shadow-float-hover: inset 0 1px 0 #FFFFFF, 0 0 0 1px rgba(9, 9, 11, 0.16), 0 8px 20px rgba(9, 9, 11, 0.08), 0 24px 46px -14px rgba(9, 9, 11, 0.14);

  position: relative;
  width: 100%;
  background-color: var(--ea-bg);
  color: var(--ea-text-900);
}

.landing::before {
  content: '';
  position: absolute;
  inset: 0 0 auto 0;
  height: 440px;
  background-image: radial-gradient(var(--ea-dot-color) 1px, transparent 1px);
  background-size: 22px 22px;
  -webkit-mask-image: linear-gradient(to bottom, rgba(0, 0, 0, 0.85), transparent 100%);
  mask-image: linear-gradient(to bottom, rgba(0, 0, 0, 0.85), transparent 100%);
  pointer-events: none;
}

html.dark .landing {
  --ea-bg: #0B0B0E;
  --ea-surface: #15151A;
  --ea-tray: #101014;
  --ea-border: rgba(255, 255, 255, 0.095);
  --ea-border-soft: rgba(255, 255, 255, 0.065);
  --ea-text-900: #FAFAFA;
  --ea-text-700: #D4D4D8;
  --ea-text-500: #9A9AA6;
  --ea-primary-700: #5EEAD4;
  --ea-primary-600: #2DD4BF;
  --ea-primary-100: rgba(45, 212, 191, 0.18);
  --ea-primary-50: rgba(45, 212, 191, 0.13);
  --ea-dot-color: rgba(255, 255, 255, 0.055);
  --ea-shadow-window: inset 0 1px 0 rgba(255, 255, 255, 0.1), 0 0 0 1px rgba(255, 255, 255, 0.09), 0 12px 28px rgba(0, 0, 0, 0.45), 0 36px 76px -18px rgba(0, 0, 0, 0.82);
  --ea-shadow-float: inset 0 1px 0 rgba(255, 255, 255, 0.08), 0 0 0 1px rgba(255, 255, 255, 0.08), 0 4px 12px rgba(0, 0, 0, 0.36), 0 16px 36px -12px rgba(0, 0, 0, 0.62);
  --ea-shadow-float-hover: inset 0 1px 0 rgba(255, 255, 255, 0.14), 0 0 0 1px rgba(255, 255, 255, 0.18), 0 10px 24px rgba(0, 0, 0, 0.52), 0 26px 52px -12px rgba(0, 0, 0, 0.8);
}

.landing-wrap {
  max-width: 1200px;
  margin-inline: auto;
  padding-inline: 32px;
}

.mono {
  font-family: var(--font-mono);
  font-variant-numeric: tabular-nums;
}

/* ==================== 双向滚动渐出动效 ==================== */
.landing.has-motion [data-reveal] {
  opacity: 0;
  transform: translateY(22px) scale(0.988);
  transition:
    opacity 540ms cubic-bezier(0.16, 1, 0.3, 1),
    transform 580ms cubic-bezier(0.16, 1, 0.3, 1);
  transition-delay: var(--reveal-delay, 0ms);
  will-change: opacity, transform;
}

.landing.has-motion [data-reveal="up-exit"] {
  opacity: 0;
  transform: translateY(-18px) scale(0.99);
}

.landing.has-motion [data-reveal="visible"] {
  opacity: 1;
  transform: translateY(0) scale(1);
}

/* ==================== A. Hero + 多幕实景工作区轮播 ==================== */
.hero-section {
  position: relative;
  z-index: 1;
  padding: 36px 0 18px;
  text-align: center;
}

.hero-copy {
  max-width: 840px;
  padding: 0 32px;
  margin-inline: auto;
}

.hero-copy h1 {
  font-size: clamp(34px, 3.2vw, 46px);
  line-height: 1.24;
  font-weight: 800;
  letter-spacing: -0.025em;
  color: var(--ea-text-900);
}

.hero-accent {
  color: var(--ea-primary-600);
}

.hero-subtitle {
  margin: 15px auto 0;
  max-width: 600px;
  font-size: 15.5px;
  line-height: 1.8;
  color: var(--ea-text-500);
}

.hero-ctas {
  margin-top: 24px;
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.cta-primary {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  height: 42px;
  padding: 0 22px;
  border-radius: 10px;
  background: var(--btn-primary-bg);
  color: var(--btn-primary-fg);
  box-shadow: var(--btn-primary-shadow);
  font-size: 14px;
  font-weight: 600;
  text-decoration: none;
  transition: transform 120ms var(--ease-out), filter 140ms ease;
}

.cta-primary:hover {
  filter: brightness(1.06);
  transform: translateY(-1px);
}

html.dark .landing .cta-primary:hover {
  filter: brightness(0.96);
}

.cta-primary:active {
  transform: translateY(1px) scale(0.985);
}

.cta-secondary {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  height: 42px;
  padding: 0 20px;
  border-radius: 10px;
  background: var(--btn-outline-bg);
  box-shadow: var(--btn-outline-shadow), 0 0 0 1px var(--ring-default);
  color: var(--ea-text-900);
  font-size: 14px;
  font-weight: 500;
  text-decoration: none;
  transition: box-shadow 150ms ease, transform 120ms var(--ease-out);
}

.cta-secondary:hover {
  box-shadow: var(--btn-outline-shadow), 0 0 0 1px var(--ring-hover);
  transform: translateY(-1px);
}

.showcase-wrap {
  max-width: 1520px;
  width: 100%;
  margin: 22px auto 0;
}

.carousel-shell {
  position: relative;
  width: 100%;
}

.carousel-stage {
  position: relative;
  width: 100%;
  overflow: hidden;
  padding: 10px 0 38px;
}

.stage-fade {
  position: absolute;
  top: 0;
  bottom: 30px;
  width: 88px;
  z-index: 6;
  pointer-events: none;
}

.stage-fade.is-left {
  left: 0;
  background: linear-gradient(90deg, var(--ea-bg) 8%, transparent 100%);
}

.stage-fade.is-right {
  right: 0;
  background: linear-gradient(270deg, var(--ea-bg) 8%, transparent 100%);
}

.carousel-viewport {
  position: relative;
  width: 100%;
}

.carousel-spacer {
  width: min(860px, 68%);
  aspect-ratio: 1152 / 702;
  margin: 0 auto;
  visibility: hidden;
  pointer-events: none;
}

.carousel-slide {
  position: absolute;
  top: 0;
  left: 50%;
  width: min(860px, 68%);
  aspect-ratio: 1152 / 702;
  margin: 0;
  transform: translateX(-50%) scale(0.76);
  transform-origin: center center;
  opacity: 0;
  z-index: 1;
  pointer-events: none;
  user-select: none;
  will-change: transform, opacity;
  transition:
    transform 560ms cubic-bezier(0.22, 1, 0.36, 1),
    opacity 420ms ease;
}

.carousel-slide.is-no-anim {
  transition: none !important;
}

.carousel-slide.is-center {
  transform: translateX(-50%) scale(1);
  opacity: 1;
  z-index: 4;
  pointer-events: auto;
}

.carousel-slide.is-prev {
  transform: translateX(calc(-50% - 95%)) scale(0.86);
  opacity: 0.72;
  z-index: 3;
  pointer-events: auto;
  cursor: pointer;
}

.carousel-slide.is-next {
  transform: translateX(calc(-50% + 95%)) scale(0.86);
  opacity: 0.72;
  z-index: 3;
  pointer-events: auto;
  cursor: pointer;
}

.carousel-slide.is-far-left {
  transform: translateX(calc(-50% - 186%)) scale(0.74);
  opacity: 0;
  z-index: 1;
}

.carousel-slide.is-far-right {
  transform: translateX(calc(-50% + 186%)) scale(0.74);
  opacity: 0;
  z-index: 1;
}

.carousel-slide.is-prev:hover,
.carousel-slide.is-next:hover {
  opacity: 0.94;
}

.carousel-slide.is-prev:hover {
  transform: translateX(calc(-50% - 93.5%)) scale(0.876);
}

.carousel-slide.is-next:hover {
  transform: translateX(calc(-50% + 93.5%)) scale(0.876);
}

.carousel-slide.is-prev:focus-visible,
.carousel-slide.is-next:focus-visible {
  outline: 2px solid var(--ea-primary-600);
  outline-offset: 4px;
  border-radius: 16px;
}

.slide-frame {
  width: 100%;
  height: 100%;
  padding: 8px;
  border-radius: 16px;
  background-color: var(--ea-tray);
  border: 0;
  box-shadow: var(--ea-shadow-window);
  transition: box-shadow 240ms ease;
}

.carousel-slide.is-prev .slide-frame,
.carousel-slide.is-next .slide-frame {
  box-shadow: var(--ea-shadow-float);
}

.carousel-slide.is-prev:hover .slide-frame,
.carousel-slide.is-next:hover .slide-frame {
  border-color: var(--ea-primary-600);
}

.slide-clip {
  width: 100%;
  height: 100%;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid var(--ea-border-soft);
  background-color: var(--ea-bg);
}

.slide-img {
  width: 100%;
  height: 100%;
  display: block;
  object-fit: cover;
  object-position: top left;
  pointer-events: none;
}

.slide-peek-badge {
  position: absolute;
  top: 50%;
  z-index: 5;
  transform: translateY(-50%);
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 7px 14px;
  border-radius: 999px;
  background-color: var(--ea-surface);
  border: 1px solid var(--ea-border);
  color: var(--ea-text-900);
  font-size: 12px;
  font-weight: 600;
  box-shadow: var(--ea-shadow-float);
  opacity: 0;
  transition: opacity 180ms ease;
  pointer-events: none;
  white-space: nowrap;
}

.carousel-slide.is-prev .slide-peek-badge {
  right: 20px;
}

.carousel-slide.is-next .slide-peek-badge {
  left: 20px;
}

.carousel-slide.is-prev:hover .slide-peek-badge,
.carousel-slide.is-next:hover .slide-peek-badge {
  opacity: 1;
}

.carousel-controls {
  margin-top: -12px;
  padding: 0 32px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.carousel-nav-row {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 8px;
}

.carousel-arrow {
  width: 34px;
  height: 34px;
  border-radius: 999px;
  border: 1px solid var(--ea-border);
  background-color: var(--ea-surface);
  color: var(--ea-text-700);
  display: grid;
  place-items: center;
  cursor: pointer;
  transition: border-color 150ms ease, color 150ms ease, background-color 150ms ease;
}

.carousel-arrow:hover {
  border-color: var(--ea-primary-600);
  color: var(--ea-primary-700);
  background-color: var(--ea-primary-50);
}

.carousel-pills {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: center;
  gap: 6px;
  padding: 4px;
  border-radius: 999px;
  border: 1px solid var(--ea-border);
  background-color: var(--ea-surface);
  box-shadow: var(--ea-shadow-float);
}

.c-pill {
  position: relative;
  overflow: hidden;
  border: 0;
  background: transparent;
  padding: 6px 14px;
  border-radius: 999px;
  font-family: inherit;
  font-size: 12px;
  font-weight: 600;
  color: var(--ea-text-500);
  cursor: pointer;
  transition: color 160ms ease, background-color 160ms ease;
}

.c-pill:hover {
  color: var(--ea-text-900);
}

.c-pill.is-on {
  background-color: var(--ea-primary-50);
  color: var(--ea-primary-700);
}

.slide-progress-track {
  position: absolute;
  left: 10px;
  right: 10px;
  bottom: 2px;
  height: 2px;
  border-radius: 2px;
  overflow: hidden;
}

.slide-progress-fill {
  display: block;
  width: 100%;
  height: 100%;
  background-color: var(--ea-primary-600);
  transform-origin: left center;
  transform: scaleX(1);
}

.slide-progress-fill.is-ticking {
  transform: scaleX(0);
  animation: ea-slide-tick var(--slide-duration, 2000ms) linear forwards;
}

.carousel-shell.is-paused .slide-progress-fill.is-ticking {
  animation-play-state: paused;
}

@keyframes ea-slide-tick {
  from { transform: scaleX(0); }
  to { transform: scaleX(1); }
}

.carousel-caption {
  font-size: 13px;
  color: var(--ea-text-500);
  line-height: 1.6;
  max-width: 680px;
}

.carousel-caption strong {
  color: var(--ea-text-900);
  font-weight: 650;
  margin-right: 8px;
}

/* ==================== B. 四张独立浮动卡片 ==================== */
.cards-section {
  padding: 64px 0 36px;
}

.sec-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 28px;
}

.sec-head h2 {
  font-size: 26px;
  font-weight: 800;
  color: var(--ea-text-900);
}

.sec-head p {
  margin-top: 6px;
  font-size: 14px;
  color: var(--ea-text-500);
}

.sec-link {
  font-size: 14px;
  font-weight: 600;
  color: var(--ea-primary-700);
  text-decoration: none;
  white-space: nowrap;
}

.sec-link:hover {
  text-decoration: underline;
  text-underline-offset: 4px;
}

.float-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 20px;
}

.float-card {
  padding: 24px 22px 22px;
  border-radius: 14px;
  background-color: var(--ea-surface);
  border: 0;
  box-shadow: var(--ea-shadow-float);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 18px;
  text-decoration: none;
  color: inherit;
  transition:
    transform 240ms cubic-bezier(0.16, 1, 0.3, 1),
    box-shadow 240ms cubic-bezier(0.16, 1, 0.3, 1);
}

.float-card:hover {
  transform: translateY(-4px);
  box-shadow: var(--ea-shadow-float-hover);
}

.card-title-row {
  display: flex;
  align-items: center;
  gap: 9px;
  color: var(--ea-primary-600);
  margin-bottom: 10px;
}

.card-title-row h3 {
  font-size: 18px;
  font-weight: 700;
  color: var(--ea-text-900);
}

.float-card p {
  font-size: 13px;
  line-height: 1.75;
  color: var(--ea-text-500);
}

.card-foot {
  padding-top: 14px;
  border-top: 1px solid var(--ea-border-soft);
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  font-weight: 600;
  color: var(--ea-primary-700);
}

/* ==================== C. 开放学科馆藏 ==================== */
.subjects-section {
  padding: 44px 0 72px;
}

.subj-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 20px;
}

.subj-card {
  border-radius: 14px;
  border: 0;
  background-color: var(--ea-surface);
  box-shadow: var(--ea-shadow-float);
  overflow: hidden;
  display: flex;
  flex-direction: column;
  text-decoration: none;
  color: inherit;
  transition:
    transform 240ms cubic-bezier(0.16, 1, 0.3, 1),
    box-shadow 240ms cubic-bezier(0.16, 1, 0.3, 1);
}

.subj-card:hover {
  transform: translateY(-4px);
  box-shadow: var(--ea-shadow-float-hover);
}

.subj-cover {
  height: 100px;
  width: 100%;
  background-color: var(--ea-tray);
  overflow: hidden;
}

.subj-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.subj-body {
  padding: 18px 20px 20px;
  display: flex;
  flex-direction: column;
  flex: 1;
}

.subj-body h3 {
  font-size: 17px;
  font-weight: 700;
  color: var(--ea-text-900);
  margin-bottom: 6px;
}

.subj-body p {
  font-size: 13px;
  line-height: 1.65;
  color: var(--ea-text-500);
  flex: 1;
}

.subj-meta {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid var(--ea-border-soft);
  font-size: 12px;
  color: var(--ea-text-700);
  display: flex;
  justify-content: space-between;
}

.content-notice {
  padding: 28px 24px;
  border-radius: 14px;
  border: 1px solid var(--ea-border);
  background-color: var(--ea-surface);
  color: var(--ea-text-500);
  font-size: 14px;
  text-align: center;
}

.content-notice--error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  text-align: left;
}

.retry-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 16px;
  border-radius: 999px;
  border: 1px solid var(--ea-border);
  background-color: var(--ea-surface);
  color: var(--ea-primary-700);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
}

.retry-btn:hover {
  border-color: var(--ea-primary-600);
  background-color: var(--ea-primary-50);
}

@media (max-width: 1100px) {
  .float-grid,
  .subj-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 860px) {
  .carousel-spacer,
  .carousel-slide {
    width: min(760px, 76%);
  }
  .stage-fade {
    width: 42px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .landing.has-motion [data-reveal],
  .landing.has-motion [data-reveal="up-exit"] {
    transform: none !important;
    transition: opacity 180ms ease !important;
  }
  .landing.has-motion [data-reveal] {
    opacity: 1;
  }
  .carousel-slide {
    transition: opacity 160ms ease;
  }
  .slide-progress-fill.is-ticking {
    animation: none !important;
    transform: scaleX(1) !important;
  }
}
</style>
