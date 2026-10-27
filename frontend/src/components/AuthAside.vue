<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink } from 'vue-router'
import { BookOpen, ChartNoAxesCombined, GraduationCap, Sparkles } from 'lucide-vue-next'
import { useAmbientMotion } from '@/composables/useAmbientMotion'

const root = ref<HTMLElement | null>(null)
const { motionActive } = useAmbientMotion(root)
const features = [
  { icon: BookOpen, title: '系统化学习资源', detail: '从学科到章节，让知识逐步成体系。' },
  { icon: Sparkles, title: '智能学习工具', detail: '借助 AI 梳理思路，深入理解每一题。' },
  { icon: ChartNoAxesCombined, title: '看得见的成长', detail: '记录练习与错题，让每一次积累都有迹可循。' },
]
</script>

<template>
  <aside ref="root" class="auth-aside" :class="{ 'is-active': motionActive }" aria-label="精英学院学习介绍">
    <img class="aside-library" src="/entry-art/library-light.png" alt="" width="1086" height="1448" />
    <img class="aside-campus" src="/entry-art/campus-watercolor.png" alt="" width="1536" height="1024" />
    <div class="aside-wash" aria-hidden="true" />
    <RouterLink to="/" class="aside-brand" aria-label="精英学院首页">
      <span><GraduationCap :size="25" :stroke-width="1.6" aria-hidden="true" /></span>
      <strong class="font-display">精英学院</strong><small>EliteAcademy</small>
    </RouterLink>
    <div class="aside-content">
      <p class="aside-eyebrow">LEARN // GROW // ACHIEVE</p>
      <h2 class="aside-title font-display">让知识，<br />成为更好的自己。</h2>
      <div class="aside-rule" aria-hidden="true" />
      <p class="aside-intro">在知识的世界里持续前行，<br />让每一步探索，都成为成长的力量。</p>
      <ul class="aside-features">
        <li v-for="(feature, index) in features" :key="feature.title">
          <span class="aside-feature-icon" :style="{ '--icon-delay': `${index * -3}s` }"><component :is="feature.icon" :size="25" :stroke-width="1.6" aria-hidden="true" /></span>
          <div><h3>{{ feature.title }}</h3><p>{{ feature.detail }}</p></div>
        </li>
      </ul>
      <p class="aside-signoff">KNOWLEDGE · DISCIPLINE · A BRIGHTER TOMORROW</p>
    </div>
  </aside>
</template>

<style scoped>
.auth-aside { position: relative; isolation: isolate; overflow: hidden; min-width: 0; min-height: 0; height: 100%; background: #edf4f2; }
.aside-library { position: absolute; inset: 0; z-index: -3; width: 100%; height: 100%; object-fit: cover; object-position: 65% center; opacity: .35; }
.aside-campus { position: absolute; z-index: -2; bottom: -2px; left: 0; width: 100%; height: auto; opacity: .62; }
.aside-wash { position: absolute; z-index: -1; inset: 0; background: linear-gradient(90deg, #edf4f2 0%, #edf4f2ed 22%, #edf4f2ba 62%, #edf4f240 100%); }
.aside-brand { position: absolute; top: 30px; left: clamp(32px, 5vw, 80px); display: flex; align-items: center; gap: 12px; color: #173b32; text-decoration: none; }
.aside-brand > span { display: grid; place-items: center; width: 42px; height: 42px; border: 1px solid #bdcec6; border-radius: 12px; }
.aside-brand strong { font-size: 23px; }
.aside-brand small { color: #536f68; font: 500 11px/1.5 var(--font-mono); }
.aside-brand:focus-visible { outline: 2px solid var(--primary-600); outline-offset: 6px; }
.aside-content { height: 100%; display: flex; flex-direction: column; justify-content: center; padding: 114px clamp(32px, 6.5vw, 104px) 68px; }
.aside-eyebrow { margin-bottom: 22px; color: #456b63; font: 600 10px/1.9 var(--font-mono); letter-spacing: .19em; }
.aside-title { color: #142c27; font-size: clamp(31px, 3.55vw, 56px); line-height: 1.45; font-weight: 800; letter-spacing: -.02em; white-space: nowrap; }
.aside-rule { flex-shrink: 0; width: 34px; height: 2px; margin-top: 22px; background: #b78a35; }
.aside-intro { margin-top: 22px; font-size: clamp(14px, 1.25vw, 18px); line-height: 1.9; color: #47655b; }
.aside-features { display: grid; gap: 23px; margin-top: 30px; list-style: none; }
.aside-features li { display: flex; align-items: center; gap: 17px; }
.aside-feature-icon { position: relative; isolation: isolate; display: grid; flex: 0 0 53px; width: 53px; height: 53px; place-items: center; border-radius: 50%; color: #175c53; background: #e0ebe5; }
.aside-feature-icon::before { content: ''; position: absolute; inset: -2px; border-radius: 50%; background: conic-gradient(from 0deg, #77b6a1, #e7d6a7 24%, #87c5ad 50%, #d4af63 75%, #77b6a1); mask: radial-gradient(transparent 64%, #000 66%); animation: icon-colour 10s linear infinite; animation-delay: var(--icon-delay); animation-play-state: paused; }
.aside-feature-icon svg { position: relative; }
.aside-features h3 { margin-bottom: 4px; color: #213c35; font-size: 15px; font-weight: 650; line-height: 1.6; }
.aside-features p { color: #49685d; font-size: 13px; line-height: 1.8; }
.aside-signoff { margin-top: 37px; font: 500 8px/2 var(--font-mono); letter-spacing: .13em; color: #476d5d; }
.is-active .aside-feature-icon::before { animation-play-state: running; }
html.dark .auth-aside { background: var(--primary-50); }
html.dark .aside-library { opacity: .15; }
html.dark .aside-campus { opacity: .25; }
html.dark .aside-wash { background: linear-gradient(90deg, var(--primary-50), #12312c8c); }
html.dark .aside-brand, html.dark .aside-title, html.dark .aside-features h3 { color: var(--text-900); }
html.dark .aside-brand small, html.dark .aside-eyebrow, html.dark .aside-intro, html.dark .aside-features p, html.dark .aside-signoff { color: var(--text-700); }
html.dark .aside-feature-icon { color: var(--primary-600); background: var(--primary-100); }
@keyframes icon-colour { to { transform: rotate(360deg); } }
@media (max-width: 1050px) { .aside-brand small { display: none; } .aside-content { padding-inline: 36px; } .aside-title { font-size: clamp(29px, 3.55vw, 38px); } .aside-features li { gap: 13px; } .aside-features p { font-size: 12px; } .aside-signoff { letter-spacing: .04em; } }
@media (max-height: 740px) { .aside-content { padding-top: 94px; padding-bottom: 28px; } .aside-eyebrow { margin-bottom: 12px; } .aside-title { font-size: clamp(29px, 3vw, 43px); line-height: 1.35; } .aside-rule { margin-top: 15px; } .aside-intro { margin-top: 15px; font-size: 14px; } .aside-features { margin-top: 22px; gap: 15px; } .aside-signoff { margin-top: 20px; } }
@media (max-height: 560px) { .aside-content { height: calc(100% - 88px); margin-top: 88px; padding: 18px 32px 28px; justify-content: flex-start; overflow-y: auto; } .aside-content > * { flex-shrink: 0; } .aside-brand { top: 22px; } }
@media (prefers-reduced-motion: reduce) { .aside-feature-icon::before { animation: none; } }
</style>
