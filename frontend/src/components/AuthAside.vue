<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink } from 'vue-router'
import { BookOpen, Cpu, Layers, TrendingUp } from 'lucide-vue-next'
import { useAmbientMotion } from '@/composables/useAmbientMotion'

const root = ref<HTMLElement | null>(null)
const { motionActive } = useAmbientMotion(root)

const features = [
  {
    icon: Layers,
    tag: '01',
    tone: 'emerald',
    title: '全学科章节体系化题库',
    detail: '紧扣课程脉络拆解章节难点，拒绝无头绪盲刷',
  },
  {
    icon: Cpu,
    tag: '02',
    tone: 'gold',
    title: 'AI 逐问拆解解题思路',
    detail: '精准定位每道题的思维卡点，引导理解本质推导',
  },
  {
    icon: TrendingUp,
    tag: '03',
    tone: 'emerald',
    title: '自动沉淀错题与复习轨迹',
    detail: '记录每次巩固得分波动，让阶段成长清晰可感',
  },
] as const
</script>

<template>
  <aside ref="root" class="auth-aside" :class="{ 'is-active': motionActive }" aria-label="精英学院简介与核心特性">
    <!-- 右上角与左下角：圆形流光动效 -->
    <div class="corner-orbs" aria-hidden="true">
      <div class="orb-anchor orb-tr">
        <div class="orb-glow" />
        <div class="orb-ring-wrap"><div class="orb-ring-spin" /></div>
        <div class="orb-inner-ring" />
      </div>
      <div class="orb-anchor orb-bl">
        <div class="orb-glow" />
        <div class="orb-ring-wrap"><div class="orb-ring-spin" /></div>
        <div class="orb-inner-ring" />
      </div>
    </div>

    <RouterLink to="/" class="aside-brand" aria-label="精英学院首页">
      <span class="brand-icon"><BookOpen :size="21" :stroke-width="1.8" aria-hidden="true" /></span>
      <span class="brand-copy">
        <strong>精英学院</strong>
        <small>EliteAcademy</small>
      </span>
    </RouterLink>

    <div class="aside-main">
      <div class="modern-tag">
        <span class="live-dot" aria-hidden="true" />
        <span>系统化学习与智能复盘平台</span>
      </div>

      <h2 class="display-art">
        <span class="display-heavy-top">把繁杂练习变得</span>
        <span class="display-heavy-bottom">清晰有序，<span class="display-accent">一步到位</span>。</span>
      </h2>

      <p class="display-sub">面向高效自学的现代学习工作台，从章节题库到错题闭环，全程静心专注。</p>

      <ul class="pill-stack" aria-label="三大核心学习特性">
        <li
          v-for="(feature, index) in features"
          :key="feature.tag"
          class="pill-beam"
          :data-tone="feature.tone"
          :style="{ '--beam-delay': `${index * -2.2}s` }"
        >
          <div class="pill-spinner" aria-hidden="true" />
          <div class="pill-card">
            <span class="pill-icon" aria-hidden="true">
              <component :is="feature.icon" :size="19" :stroke-width="1.8" />
            </span>
            <div class="pill-body">
              <strong>{{ feature.title }}</strong>
              <span>{{ feature.detail }}</span>
            </div>
            <span class="pill-tag">{{ feature.tag }}</span>
          </div>
        </li>
      </ul>
    </div>

    <p class="aside-foot">系统刷题 · AI 精讲 · 错题复盘</p>
  </aside>
</template>

<style scoped>
.auth-aside {
  position: relative;
  isolation: isolate;
  overflow: hidden;
  min-width: 0;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: clamp(24px, 4vh, 42px) clamp(28px, 4.6vw, 72px) clamp(24px, 4vh, 44px);
  background: radial-gradient(circle at 28% 40%, #F8FAF9 0%, #EDF3F1 68%, #E4ECE9 100%);
  border-right: 1px solid var(--border-200);
  color: #15211F;
}

/* ==================== 右上角 & 左下角：圆形流光动效 ==================== */
.corner-orbs {
  position: absolute;
  inset: 0;
  z-index: 0;
  pointer-events: none;
  overflow: hidden;
}

.orb-anchor {
  position: absolute;
  border-radius: 50%;
}

.orb-tr {
  top: -135px;
  right: -115px;
  width: 390px;
  height: 390px;
}

.orb-bl {
  bottom: -145px;
  left: -125px;
  width: 420px;
  height: 420px;
}

.orb-glow {
  position: absolute;
  inset: 0;
  border-radius: 50%;
  filter: blur(46px);
  animation: orb-breathe 12s ease-in-out infinite alternate;
  animation-play-state: paused;
  will-change: transform, opacity;
}

.orb-tr .orb-glow {
  background: radial-gradient(circle, rgba(25, 104, 95, 0.20) 0%, rgba(76, 192, 174, 0.11) 50%, transparent 74%);
}

.orb-bl .orb-glow {
  background: radial-gradient(circle, rgba(217, 172, 92, 0.24) 0%, rgba(25, 104, 95, 0.08) 50%, transparent 74%);
  animation-delay: -6s;
}

.orb-ring-wrap {
  position: absolute;
  inset: 30px;
  border-radius: 50%;
  padding: 1.5px;
  overflow: hidden;
  -webkit-mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
  -webkit-mask-composite: xor;
  mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
  mask-composite: exclude;
}

.orb-ring-spin {
  position: absolute;
  inset: -25%;
  border-radius: 50%;
  background: conic-gradient(
    from 0deg,
    rgba(25, 104, 95, 0.08) 0deg,
    rgba(25, 104, 95, 0.08) 200deg,
    rgba(25, 104, 95, 0.45) 275deg,
    rgba(183, 138, 53, 0.72) 334deg,
    rgba(25, 104, 95, 0.08) 360deg
  );
  animation: ring-rotate 10s linear infinite;
  animation-play-state: paused;
  will-change: transform;
}

.orb-bl .orb-ring-spin {
  animation-duration: 13s;
  animation-direction: reverse;
}

.orb-inner-ring {
  position: absolute;
  inset: 68px;
  border-radius: 50%;
  border: 1px dashed rgba(25, 104, 95, 0.16);
  animation: ring-rotate 26s linear infinite reverse;
  animation-play-state: paused;
}

/* ==================== 品牌顶栏 ==================== */
.aside-brand {
  position: relative;
  z-index: 2;
  display: inline-flex;
  align-items: center;
  gap: 12px;
  width: fit-content;
  color: inherit;
  text-decoration: none;
}

.aside-brand:focus-visible {
  outline: 2px solid var(--primary-600);
  outline-offset: 6px;
}

.brand-icon {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  border-radius: 11px;
  background: #FFFFFF;
  border: 1px solid var(--border-200);
  color: var(--primary-600);
}

.brand-copy {
  display: inline-flex;
  align-items: baseline;
  gap: 8px;
}

.brand-copy strong {
  font-size: 20px;
  font-weight: 800;
  letter-spacing: -0.02em;
}

.brand-copy small {
  font: 500 12px/1.4 var(--font-mono);
  opacity: 0.72;
}

/* ==================== 主视觉：全重雕塑撞色标题 ==================== */
.aside-main {
  position: relative;
  z-index: 2;
  max-width: 510px;
  margin: auto 0;
  padding: clamp(8px, 1.8vh, 20px) 0;
}

.modern-tag {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 14px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.88);
  border: 1px solid rgba(25, 104, 95, 0.18);
  font-size: 12.5px;
  font-weight: 600;
  letter-spacing: 0.03em;
  color: var(--primary-700);
  margin-bottom: clamp(12px, 2vh, 18px);
}

.live-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: var(--primary-600);
  border: 2px solid rgba(25, 104, 95, 0.28);
  background-clip: padding-box;
}

.display-art {
  font-family: var(--font-body);
  font-size: clamp(32px, 3.55vw, 52px);
  line-height: 1.18;
  font-weight: 900;
  letter-spacing: -0.04em;
}

.display-heavy-top {
  display: block;
  color: #0B2422;
}

.display-heavy-bottom {
  display: inline-block;
  margin-top: 4px;
  color: #19685F;
}

.display-accent {
  position: relative;
  display: inline-block;
  color: #14554E;
}

.display-accent::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: 4px;
  height: 6px;
  z-index: -1;
  border-radius: 3px;
  background: rgba(217, 172, 92, 0.36);
}

.display-sub {
  margin-top: clamp(10px, 1.8vh, 14px);
  font-size: clamp(14px, 1.08vw, 15.5px);
  line-height: 1.7;
  color: #4A645E;
  max-width: 440px;
}

/* ==================== 三个独立椭圆流光胶囊 ==================== */
.pill-stack {
  display: grid;
  gap: clamp(10px, 1.6vh, 14px);
  margin-top: clamp(16px, 2.8vh, 26px);
  list-style: none;
}

.pill-beam {
  position: relative;
  padding: 1.5px;
  border-radius: 999px;
  overflow: hidden;
  background: rgba(25, 104, 95, 0.14);
  box-shadow: 0 10px 26px rgba(16, 48, 43, 0.08);
  transition: transform 180ms ease;
}

.pill-beam:hover {
  transform: translateX(4px);
}

.pill-spinner {
  position: absolute;
  top: 50%;
  left: 50%;
  width: 145%;
  aspect-ratio: 1;
  transform: translate(-50%, -50%) rotate(0deg);
  background: conic-gradient(
    from 0deg,
    transparent 0deg,
    transparent 245deg,
    rgba(76, 192, 174, 0.68) 288deg,
    rgba(232, 201, 135, 0.96) 334deg,
    rgba(255, 250, 236, 0.92) 349deg,
    transparent 360deg
  );
  animation: beam-spin 6.8s linear infinite;
  animation-delay: var(--beam-delay);
  animation-play-state: paused;
  pointer-events: none;
}

.pill-card {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 13px 20px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.95);
}

.pill-icon {
  flex-shrink: 0;
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  border-radius: 50%;
  background: #EEF5F3;
  border: 1px solid #C9DFD9;
  color: #14554E;
}

.pill-beam[data-tone='gold'] .pill-icon {
  background: #FBF6EA;
  border-color: #E7D6AC;
  color: #9A7020;
}

.pill-body {
  min-width: 0;
  flex: 1;
}

.pill-body strong {
  display: block;
  font-size: 14.5px;
  font-weight: 700;
  color: #15211F;
  line-height: 1.35;
}

.pill-body span {
  display: block;
  margin-top: 2px;
  font-size: 12.5px;
  color: #4A645E;
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.pill-tag {
  flex-shrink: 0;
  padding-right: 4px;
  font: 600 12px/1 var(--font-mono);
  color: #8A6B29;
}

/* ==================== 底部签名 ==================== */
.aside-foot {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 12.5px;
  color: #58716B;
}

.aside-foot::before {
  content: '';
  width: 22px;
  height: 1px;
  background: #D9AC5C;
  opacity: 0.78;
}

/* 动效受 useAmbientMotion 控制 */
.auth-aside.is-active .orb-glow,
.auth-aside.is-active .orb-ring-spin,
.auth-aside.is-active .orb-inner-ring,
.auth-aside.is-active .pill-spinner {
  animation-play-state: running;
}

/* ==================== 夜间模式自适应 ==================== */
html.dark .auth-aside {
  background: radial-gradient(circle at 30% 45%, #0D2D2A 0%, #071A18 68%, #041110 100%);
  border-right-color: #1C3530;
  color: #F2F7F5;
}

html.dark .orb-tr .orb-glow {
  background: radial-gradient(circle, rgba(76, 192, 174, 0.34) 0%, rgba(25, 104, 95, 0.22) 45%, transparent 74%);
}

html.dark .orb-bl .orb-glow {
  background: radial-gradient(circle, rgba(232, 201, 135, 0.26) 0%, rgba(76, 192, 174, 0.16) 46%, transparent 74%);
}

html.dark .orb-ring-spin {
  background: conic-gradient(
    from 0deg,
    rgba(122, 219, 201, 0.08) 0deg,
    rgba(122, 219, 201, 0.08) 200deg,
    rgba(76, 192, 174, 0.72) 270deg,
    rgba(232, 201, 135, 0.92) 332deg,
    rgba(122, 219, 201, 0.14) 360deg
  );
}

html.dark .orb-inner-ring {
  border-color: rgba(122, 219, 201, 0.16);
}

html.dark .brand-icon {
  background: rgba(255, 255, 255, 0.06);
  border-color: rgba(122, 219, 201, 0.24);
  color: #7ADBC9;
}

html.dark .modern-tag {
  background: rgba(255, 255, 255, 0.06);
  border-color: rgba(122, 219, 201, 0.20);
  color: #7ADBC9;
}

html.dark .live-dot {
  background: #4CC0AE;
  border-color: rgba(76, 192, 174, 0.32);
}

html.dark .display-heavy-top {
  color: #FFFFFF;
}

html.dark .display-heavy-bottom {
  color: #E8C987;
}

html.dark .display-accent {
  color: #7ADBC9;
}

html.dark .display-accent::after {
  background: rgba(232, 201, 135, 0.30);
}

html.dark .display-sub {
  color: rgba(206, 224, 219, 0.80);
}

html.dark .pill-beam {
  background: rgba(122, 219, 201, 0.16);
  box-shadow: 0 12px 28px rgba(4, 15, 14, 0.28);
}

html.dark .pill-card {
  background: rgba(8, 28, 26, 0.92);
}

html.dark .pill-icon {
  background: rgba(76, 192, 174, 0.14);
  border-color: rgba(122, 219, 201, 0.28);
  color: #7ADBC9;
}

html.dark .pill-beam[data-tone='gold'] .pill-icon {
  background: rgba(232, 201, 135, 0.14);
  border-color: rgba(232, 201, 135, 0.34);
  color: #E8C987;
}

html.dark .pill-body strong {
  color: #FFFFFF;
}

html.dark .pill-body span {
  color: rgba(202, 222, 216, 0.78);
}

html.dark .pill-tag {
  color: rgba(232, 201, 135, 0.76);
}

html.dark .aside-foot {
  color: rgba(194, 210, 206, 0.68);
}

@keyframes orb-breathe {
  0% { transform: translate(0, 0) scale(0.95); opacity: 0.78; }
  100% { transform: translate(-12px, 10px) scale(1.08); opacity: 1; }
}

@keyframes ring-rotate {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

@keyframes beam-spin {
  from { transform: translate(-50%, -50%) rotate(0deg); }
  to { transform: translate(-50%, -50%) rotate(360deg); }
}

@media (max-width: 1080px) {
  .brand-copy small { display: none; }
  .pill-card { padding: 11px 16px; gap: 11px; }
  .pill-body span { font-size: 12px; }
}

@media (max-height: 740px) {
  .auth-aside { padding-block: 20px; }
  .orb-tr { width: 320px; height: 320px; top: -120px; right: -100px; }
  .orb-bl { width: 340px; height: 340px; bottom: -130px; left: -110px; }
  .display-art { font-size: clamp(28px, 3vw, 40px); }
  .display-sub { font-size: 13.5px; }
  .pill-stack { margin-top: 14px; gap: 9px; }
  .pill-card { padding: 10px 16px; }
  .pill-icon { width: 34px; height: 34px; }
}

@media (max-height: 560px) {
  .auth-aside { overflow-y: auto; }
}

@media (prefers-reduced-motion: reduce) {
  .orb-glow,
  .orb-ring-spin,
  .orb-inner-ring,
  .pill-spinner {
    animation: none !important;
  }
}
</style>
