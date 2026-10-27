<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { ArrowRight, BookOpen, Bot, ChartNoAxesCombined, CircleCheck, Layers3, NotebookPen, RefreshCw, Sparkles } from 'lucide-vue-next'
import { useUserStore } from '@/stores/user'
import { getSubjects } from '@/api/subject'
import HeroJourneyArt from '@/components/HeroJourneyArt.vue'

const router = useRouter()
const userStore = useUserStore()
const subjects = ref<Awaited<ReturnType<typeof getSubjects>>>([])
const contentState = ref<'loading' | 'ready' | 'error'>('loading')
const enabledSubjects = computed(() => subjects.value.filter(subject => subject.status === 1))
const featured = computed(() => enabledSubjects.value
  .filter(subject => (subject.questionCount ?? 0) > 0 || (subject.resourceCount ?? 0) > 0)
  .sort((a, b) => (b.questionCount ?? 0) - (a.questionCount ?? 0))
  .slice(0, 3))
const questionCount = computed(() => enabledSubjects.value.reduce((sum, subject) => sum + (subject.questionCount ?? 0), 0))
const resourceCount = computed(() => enabledSubjects.value.reduce((sum, subject) => sum + (subject.resourceCount ?? 0), 0))
const tutorPath = computed(() => featured.value[0] ? `/subjects/${featured.value[0].id}/assistant` : '/subjects')
const learningFeatures = computed(() => [
  { icon: NotebookPen, index: '01', label: 'QUESTION BANK', title: '结构化题库', text: '按学科与章节组织知识，结合答案解析与针对性练习，把重点学得更扎实。', action: '探索题库资源', to: '/subjects' },
  { icon: Bot, index: '02', label: 'AI TUTOR', title: 'AI 助教', text: '在学习中随时提问，梳理知识要点、拆解解题思路，让每一次探索都有回应。', action: '体验 AI 助教', to: tutorPath.value },
  { icon: ChartNoAxesCombined, index: '03', label: 'PROGRESS', title: '复习与进步', text: '记录你的学习轨迹，整理错题、回顾练习，在持续积累中看见自己的成长。', action: '查看学习总览', to: '/study/dashboard' },
])

async function loadSubjects() {
  contentState.value = 'loading'
  try {
    subjects.value = await getSubjects()
    contentState.value = 'ready'
  } catch {
    contentState.value = 'error'
  }
}
onMounted(loadSubjects)
function formatCount(value: number) { return contentState.value === 'ready' ? value.toLocaleString('zh-CN') : contentState.value === 'loading' ? '…' : '—' }
function startJourney() { router.push(userStore.isLoggedIn ? '/subjects' : '/register') }
</script>

<template>
  <div class="landing">
    <section class="landing-hero" aria-labelledby="landing-title">
      <HeroJourneyArt class="hero-art" />
      <div class="hero-inner">
        <div class="hero-copy">
          <p class="hero-eyebrow">LEARN <span>//</span> GROW <span>//</span> ACHIEVE</p>
          <h1 id="landing-title" class="font-display">提升您的智慧，<br /><em>掌握您的未来</em></h1>
          <p class="hero-description">精英学院致力于为学习者提供高质量的学科资源、智能化的学习工具与系统化的题库训练，帮助您在专业学习与考试中建立扎实的知识体系，稳步迈向更广阔的未来。</p>
          <div class="hero-actions">
            <button type="button" class="landing-button landing-button--primary" @click="startJourney"><Sparkles :size="22" :stroke-width="1.6" aria-hidden="true" />立即开始学习<ArrowRight :size="19" aria-hidden="true" /></button>
            <RouterLink to="/subjects" class="landing-button landing-button--secondary"><BookOpen :size="22" :stroke-width="1.6" aria-hidden="true" />浏览题库</RouterLink>
          </div>
          <ul class="hero-benefits" aria-label="学习特色">
            <li><CircleCheck :size="19" aria-hidden="true" />学科体系题库</li>
            <li><BookOpen :size="19" aria-hidden="true" />智能学习工具</li>
            <li><ChartNoAxesCombined :size="19" aria-hidden="true" />清晰的学习进度</li>
          </ul>
        </div>
      </div>
    </section>

    <section class="learning-features" aria-label="从学习到成长">
      <article v-for="feature in learningFeatures" :key="feature.index" class="learning-feature">
        <div class="feature-index"><span>{{ feature.index }}</span><i aria-hidden="true" /><small>{{ feature.label }}</small></div>
        <div class="feature-content">
          <span class="feature-icon"><component :is="feature.icon" :size="34" :stroke-width="1.65" aria-hidden="true" /></span>
          <div class="feature-copy"><h2 class="font-display">{{ feature.title }}</h2><p>{{ feature.text }}</p><RouterLink :to="feature.to">{{ feature.action }}<ArrowRight :size="16" aria-hidden="true" /></RouterLink></div>
        </div>
      </article>
    </section>

    <section class="learning-stats" aria-label="已开放的学习内容" :aria-busy="contentState === 'loading'">
      <div class="learning-stat"><Layers3 :size="30" :stroke-width="1.6" aria-hidden="true" /><div><strong class="font-display">{{ formatCount(enabledSubjects.length) }}</strong><span>学科方向</span></div></div>
      <div class="learning-stat"><NotebookPen :size="30" :stroke-width="1.6" aria-hidden="true" /><div><strong class="font-display">{{ formatCount(questionCount) }}</strong><span>题目储备</span></div></div>
      <div class="learning-stat"><BookOpen :size="30" :stroke-width="1.6" aria-hidden="true" /><div><strong class="font-display">{{ formatCount(resourceCount) }}</strong><span>学习资源</span></div></div>
      <div class="learning-stat"><RefreshCw :size="30" :stroke-width="1.6" aria-hidden="true" /><div><strong class="stat-word font-display">练习 · 复习</strong><span>让知识成为积累</span></div></div>
    </section>

    <section class="subject-preview" aria-labelledby="subject-preview-title">
      <header class="subject-preview-heading"><div><h2 id="subject-preview-title" class="font-display">从一门学科，开启探索。</h2><p>循序渐进，让每一次学习都更进一步。</p></div><RouterLink to="/subjects">全部学科<ArrowRight :size="16" aria-hidden="true" /></RouterLink></header>
      <p v-if="contentState === 'loading'" class="content-notice" role="status">正在整理学习内容…</p>
      <div v-else-if="contentState === 'error'" class="content-notice content-notice--error" role="status"><p>暂时无法获取学科内容，请稍后重试。</p><button type="button" @click="loadSubjects"><RefreshCw :size="15" aria-hidden="true" />重新加载</button></div>
      <div v-else-if="featured.length" class="subject-preview-grid">
        <RouterLink v-for="(subject, index) in featured" :key="subject.id" :to="`/subjects/${subject.id}`" class="subject-preview-link">
          <span class="subject-position">{{ String(index + 1).padStart(2, '0') }}</span><div><h3>{{ subject.name }}</h3><p>{{ subject.description?.trim() || '从知识理解到练习巩固，沿着自己的节奏深入学习。' }}</p><span class="subject-content-count">{{ subject.questionCount ?? 0 }} 道题目<span aria-hidden="true"> · </span>{{ subject.resourceCount ?? 0 }} 份资料</span></div><ArrowRight :size="20" aria-hidden="true" />
        </RouterLink>
      </div>
      <p v-else class="content-notice">学习内容正在准备中，稍后再来看看。</p>
    </section>
  </div>
</template>

<style scoped>
.landing { --text-500: #58716b; }
html.dark .landing { --text-500: #89a19b; }
.landing { background: var(--bg-surface); color: var(--text-900); }
.landing-hero { position: relative; isolation: isolate; overflow: hidden; min-height: 575px; background: #f6f9f8; }
.hero-inner { position: relative; z-index: 2; max-width: 1440px; margin-inline: auto; padding: 48px clamp(40px, 7vw, 102px) 43px; pointer-events: none; }
.hero-copy { width: 540px; max-width: 48%; pointer-events: auto; }
.hero-eyebrow { margin-bottom: 21px; color: var(--primary-700); font: 600 11px/1.8 var(--font-mono); letter-spacing: .07em; }
.hero-eyebrow span { margin-inline: 10px; }
.hero-copy h1 { color: var(--text-900); font-size: clamp(42px, 4.85vw, 70px); line-height: 1.28; font-weight: 800; letter-spacing: -.025em; white-space: nowrap; }
.hero-copy h1 em { font-style: normal; color: var(--primary-700); }
.hero-description { max-width: 515px; margin-top: 24px; color: var(--text-500); font-size: 16px; line-height: 1.9; text-wrap: pretty; }
.hero-actions { display: flex; gap: 14px; margin-top: 32px; }
.landing-button { display: inline-flex; align-items: center; justify-content: center; min-height: 56px; gap: 13px; padding: 13px 25px; border-radius: 8px; font-size: 17px; font-weight: 650; text-decoration: none; white-space: nowrap; transition: background-color 180ms ease, transform 180ms ease; }
.landing-button--primary { color: #fff; background: var(--primary-600); }
.landing-button--primary:hover { background: var(--primary-700); transform: translateY(-2px); }
.landing-button--secondary { color: var(--text-900); border: 1px solid var(--border-200); background: var(--bg-surface); }
.landing-button--secondary:hover { background: var(--primary-50); border-color: var(--primary-600); }
.hero-benefits { display: flex; gap: 26px; list-style: none; margin-top: 37px; color: var(--text-500); font-size: 12px; white-space: nowrap; }
.hero-benefits li { display: inline-flex; align-items: center; gap: 9px; }
.hero-benefits svg { color: var(--primary-600); }
.hero-art { position: absolute; z-index: 1; bottom: 0; right: 0; width: min(62%, 940px); aspect-ratio: 1.5; }
.learning-features { max-width: 1440px; margin-inline: auto; padding: 38px clamp(32px, 4.4vw, 64px) 35px; display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); }
.learning-feature { padding: 0 32px 0 0; }
.learning-feature + .learning-feature { padding-left: 38px; border-left: 1px solid var(--border-200); }
.feature-index { display: flex; align-items: center; gap: 14px; margin-bottom: 24px; color: var(--primary-600); font: 500 12px/1.5 var(--font-mono); }
.feature-index > span { font-size: 14px; }
.feature-index > i { height: 1px; width: 48px; background: #a5c4bc; }
.feature-index small { color: var(--text-500); font-size: 11px; }
.feature-content { display: flex; align-items: flex-start; gap: 25px; }
.feature-icon { display: grid; place-items: center; width: 72px; height: 72px; flex-shrink: 0; color: var(--primary-600); background: var(--primary-50); border-radius: 50%; }
.feature-copy h2 { margin: 2px 0 12px; font-size: 27px; line-height: 1.4; font-weight: 750; color: var(--text-900); }
.feature-copy > p { color: var(--text-500); font-size: 13px; line-height: 1.8; text-wrap: pretty; }
.feature-copy > a { display: inline-flex; align-items: center; gap: 12px; margin-top: 23px; color: var(--primary-700); font-size: 14px; font-weight: 650; text-decoration: none; }
.feature-copy > a:hover, .subject-preview-heading > a:hover { text-decoration: underline; text-underline-offset: 4px; }
.learning-stats { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); max-width: 1360px; margin: 0 auto 0; padding: 28px 0; border: 1px solid var(--border-200); border-radius: 13px; background: var(--bg-page); }
.learning-stat { display: flex; align-items: center; justify-content: center; gap: 22px; padding-inline: 16px; color: var(--primary-600); }
.learning-stat + .learning-stat { border-left: 1px solid var(--border-200); }
.learning-stat > div { display: grid; gap: 3px; }
.learning-stat strong { color: var(--text-900); font-size: 28px; line-height: 1.4; font-weight: 700; font-variant-numeric: tabular-nums; }
.learning-stat strong.stat-word { font-size: 24px; }
.learning-stat span { color: var(--text-500); font-size: 13px; }
.subject-preview { max-width: 1360px; margin: 0 auto; padding: 56px 0 64px; }
.subject-preview-heading { display: flex; align-items: center; justify-content: space-between; gap: 24px; margin-bottom: 28px; }
.subject-preview-heading h2 { font-size: 28px; line-height: 1.5; font-weight: 750; }
.subject-preview-heading p { color: var(--text-500); font-size: 13px; margin-top: 8px; }
.subject-preview-heading > a { display: inline-flex; align-items: center; gap: 9px; color: var(--primary-700); font-size: 14px; white-space: nowrap; }
.subject-preview-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); border-block: 1px solid var(--border-200); }
.subject-preview-link { display: flex; align-items: flex-start; gap: 17px; padding: 25px 25px 25px 0; color: var(--text-900); text-decoration: none; }
.subject-preview-link + .subject-preview-link { padding-left: 25px; border-left: 1px solid var(--border-200); }
.subject-preview-link > svg { margin-left: auto; margin-top: 6px; color: var(--primary-600); flex-shrink: 0; }
.subject-position { color: var(--primary-600); font: 500 12px/2 var(--font-mono); }
.subject-preview-link h3 { margin-bottom: 9px; font-size: 17px; line-height: 1.6; }
.subject-preview-link p { color: var(--text-500); font-size: 13px; line-height: 1.8; }
.subject-content-count { display: block; margin-top: 16px; color: var(--primary-700); font-size: 12px; }
.content-notice { padding: 25px 20px; color: var(--text-500); background: var(--bg-page); border-radius: 10px; font-size: 14px; }
.content-notice--error { display: flex; align-items: center; justify-content: space-between; gap: 20px; }
.content-notice--error button { display: inline-flex; align-items: center; gap: 7px; color: var(--primary-600); font-size: 13px; min-height: 36px; }
.landing :is(a, button):focus-visible { outline: 2px solid var(--primary-600); outline-offset: 5px; }
html.dark .landing-hero { background: var(--bg-page); }
html.dark .landing-button--primary { color: var(--ink-900); }
@media (min-width: 1600px) { .hero-inner { padding-top: 66px; padding-bottom: 64px; } .landing-hero { min-height: 650px; } .hero-art { right: calc((100vw - 1600px) / 2); } }
@media (max-width: 1450px) { .learning-stats, .subject-preview { margin-inline: 40px; } }
@media (max-width: 1100px) { .hero-inner { padding-inline: 50px; } .hero-copy { max-width: 51%; } .hero-copy h1 { font-size: 49px; } .hero-description { font-size: 14px; } .landing-button { font-size: 15px; padding-inline: 18px; } .hero-benefits { gap: 15px; font-size: 11px; } .hero-art { width: 58%; } .learning-features { padding-inline: 36px; } .learning-feature { padding-right: 20px; } .learning-feature + .learning-feature { padding-left: 22px; } .feature-content { flex-direction: column; gap: 14px; } .feature-icon { width: 55px; height: 55px; } .feature-copy h2 { font-size: 25px; } .learning-stat { gap: 13px; } .learning-stat strong { font-size: 23px; } .learning-stat strong.stat-word { font-size: 20px; } }
@media (max-width: 800px) { .landing-hero { min-height: 0; display: flex; flex-direction: column; } .hero-inner { order: 0; width: 100%; } .hero-art { order: 1; } .hero-inner { padding: 38px 24px 0; } .hero-copy { width: auto; max-width: 100%; } .hero-copy h1 { font-size: clamp(36px, 7.5vw, 57px); line-height: 1.3; } .hero-description { max-width: 520px; font-size: 15px; margin-top: 20px; } .hero-eyebrow { margin-bottom: 18px; font-size: 10px; } .hero-actions { gap: 12px; margin-top: 26px; } .landing-button { font-size: 15px; min-height: 51px; padding-inline: 19px; gap: 10px; } .hero-benefits { gap: 17px; margin-top: 26px; flex-wrap: wrap; } .hero-art { position: relative; width: 100%; height: auto; aspect-ratio: 1.5; margin-top: -4px; } .learning-features { grid-template-columns: 1fr; padding: 26px 24px 16px; } .learning-feature, .learning-feature + .learning-feature { padding: 25px 0; border-left: 0; border-top: 1px solid var(--border-200); } .learning-feature:first-child { border-top: 0; padding-top: 9px; } .feature-index { margin-bottom: 16px; } .feature-content { flex-direction: row; gap: 18px; } .feature-copy h2 { font-size: 25px; margin-top: 0; margin-bottom: 9px; } .feature-copy > a { margin-top: 15px; } .feature-copy > p { font-size: 14px; } .learning-stats { grid-template-columns: repeat(2, minmax(0, 1fr)); margin-inline: 24px; padding: 0 16px; } .learning-stat { padding: 22px 8px; justify-content: flex-start; gap: 14px; } .learning-stat:nth-child(3) { border-left: 0; } .learning-stat:nth-child(n+3) { border-top: 1px solid var(--border-200); } .learning-stat strong { font-size: 24px; } .learning-stat strong.stat-word { font-size: 20px; } .learning-stat span { font-size: 12px; } .learning-stat > svg { width: 25px; height: 25px; flex-shrink: 0; } .subject-preview { margin-inline: 24px; padding-block: 40px; } .subject-preview-heading h2 { font-size: 24px; } .subject-preview-heading { align-items: flex-start; } .subject-preview-grid { grid-template-columns: 1fr; } .subject-preview-link, .subject-preview-link + .subject-preview-link { padding: 22px 0; border-left: 0; } .subject-preview-link + .subject-preview-link { border-top: 1px solid var(--border-200); } .content-notice--error { align-items: flex-start; flex-direction: column; gap: 8px; } }
@media (max-width: 380px) { .hero-inner { padding-inline: 20px; } .hero-copy h1 { font-size: 35px; } .landing-button { padding-inline: 14px; font-size: 14px; gap: 8px; } .hero-benefits { gap: 12px; font-size: 10px; } .hero-art { height: auto; } .learning-stats { margin-inline: 20px; } .subject-preview { margin-inline: 20px; } }
@media (prefers-reduced-motion: reduce) { .landing-button { transition: none; } .landing-button--primary:hover { transform: none; } }
</style>
