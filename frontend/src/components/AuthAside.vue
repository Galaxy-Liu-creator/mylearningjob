<script setup lang="ts">
import { BookOpenCheck, ChartLine, GraduationCap, RotateCcw } from 'lucide-vue-next'

withDefaults(
  defineProps<{
    /** 衬线大引言，每个元素为一行（两行内） */
    quoteLines: string[]
    /** 引言出处 / 署名 */
    source: string
    /** 背景光晕：teal=青绿（登录），gold=金铜（注册） */
    tone?: 'teal' | 'gold'
  }>(),
  { tone: 'teal' },
)

const features = [
  { icon: BookOpenCheck, text: '千题题库 · 智能判分' },
  { icon: RotateCcw, text: '错题自动归档 · 循环巩固' },
  { icon: ChartLine, text: '学习数据全程可视化' },
]
</script>

<template>
  <aside class="auth-aside" :class="`tone-${tone}`">
    <div class="aside-texture" aria-hidden="true" />

    <!-- 装饰层：虚线圆环轨道（呼应落地页虚线流动意象） -->
    <svg class="orbit orbit-tr" viewBox="0 0 440 440" aria-hidden="true">
      <circle class="orbit-ring ring-a" cx="220" cy="220" r="206" pathLength="360" />
      <circle class="orbit-ring ring-b" cx="220" cy="220" r="152" pathLength="360" />
    </svg>
    <svg class="orbit orbit-bl" viewBox="0 0 360 360" aria-hidden="true">
      <circle class="orbit-ring ring-a" cx="180" cy="180" r="168" pathLength="360" />
      <circle class="orbit-ring ring-c" cx="180" cy="180" r="120" pathLength="360" />
    </svg>

    <div class="aside-vignette" aria-hidden="true" />

    <div class="aside-content">
      <!-- ① 品牌区 -->
      <div class="aside-brand">
        <span class="aside-brand-mark" aria-hidden="true">
          <GraduationCap :size="22" :stroke-width="1.75" />
        </span>
        <span class="aside-brand-text">
          <span class="aside-brand-name font-display">精英学院</span>
          <span class="aside-brand-claim">以学术的克制，成就专业的深度</span>
        </span>
      </div>

      <!-- ② 衬线大引言 + 署名 -->
      <blockquote class="aside-quote-block">
        <p class="aside-quote font-display">
          <template v-for="(line, index) in quoteLines" :key="index">
            {{ line }}<br v-if="index < quoteLines.length - 1" />
          </template>
        </p>
        <p class="aside-source">—— {{ source }}</p>
      </blockquote>

      <!-- ③ 特性条目 -->
      <ul class="aside-features">
        <li v-for="feature in features" :key="feature.text" class="aside-feature">
          <span class="feature-icon" aria-hidden="true">
            <component :is="feature.icon" :size="18" :stroke-width="1.75" />
          </span>
          <span class="feature-text">{{ feature.text }}</span>
        </li>
      </ul>

      <!-- ⑤ 版权 -->
      <p class="aside-copyright">© 2026 精英学院 EliteAcademy</p>
    </div>
  </aside>
</template>

<style scoped>
.auth-aside {
  position: relative;
  flex: 0 0 50%;
  width: 50%;
  color: var(--on-dark);
  overflow: hidden;
}

.tone-teal {
  background:
    linear-gradient(180deg, rgba(11, 36, 34, 0.5), rgba(11, 36, 34, 0.94)),
    radial-gradient(900px 480px at 70% 10%, rgba(42, 128, 116, 0.55), transparent 70%),
    var(--ink-900);
}

.tone-gold {
  background:
    linear-gradient(180deg, rgba(11, 36, 34, 0.5), rgba(11, 36, 34, 0.94)),
    radial-gradient(900px 480px at 30% 14%, rgba(201, 152, 69, 0.28), transparent 70%),
    var(--ink-900);
}

.aside-texture {
  position: absolute;
  inset: 0;
  background:
    repeating-linear-gradient(90deg, rgba(242, 247, 245, 0.05) 0 2px, transparent 2px 92px),
    radial-gradient(560px 300px at 50% -80px, rgba(242, 247, 245, 0.06), transparent 70%);
  pointer-events: none;
}

/* ---- 虚线圆环轨道：pathLength 归一化为 360，dashoffset 流动一周无缝循环 ---- */
.orbit {
  position: absolute;
  pointer-events: none;
}

.orbit-tr {
  top: -150px;
  right: -130px;
  width: 440px;
  height: 440px;
}

.orbit-bl {
  bottom: -130px;
  left: -110px;
  width: 360px;
  height: 360px;
}

.orbit-ring {
  fill: none;
  stroke-width: 1.5;
  stroke-linecap: round;
}

.ring-a {
  stroke: rgba(255, 255, 255, 0.16);
  stroke-dasharray: 3 9;
  animation: ea-orbit 10s linear infinite;
}

.ring-b {
  stroke: var(--primary-500);
  stroke-opacity: 0.5;
  stroke-dasharray: 5 10;
  animation: ea-orbit 7s linear infinite reverse;
}

.ring-c {
  stroke: var(--accent-500);
  stroke-opacity: 0.38;
  stroke-dasharray: 5 10;
  animation: ea-orbit 8s linear infinite reverse;
}

@keyframes ea-orbit {
  to {
    stroke-dashoffset: -360;
  }
}

/* ---- 渐变 vignette：保证上下文字可读 ---- */
.aside-vignette {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    180deg,
    rgba(11, 36, 34, 0.4),
    transparent 28%,
    transparent 58%,
    rgba(11, 36, 34, 0.62)
  );
  pointer-events: none;
}

/* ---- 内容层 ---- */
.aside-content {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  height: 100%;
  padding: 56px 64px 36px;
}

.aside-brand {
  display: flex;
  align-items: center;
  gap: 14px;
}

.aside-brand-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: var(--radius-md);
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.14);
  color: var(--accent-500);
}

.aside-brand-text {
  display: flex;
  flex-direction: column;
}

.aside-brand-name {
  font-size: 20px;
  line-height: 26px;
  font-weight: 900;
  color: var(--on-dark);
}

.aside-brand-claim {
  margin-top: 2px;
  font-size: 12px;
  color: var(--on-dark-muted);
}

.aside-quote-block {
  margin-top: auto;
}

.aside-quote {
  font-size: 32px;
  line-height: 1.55;
  font-weight: 700;
  color: var(--on-dark);
}

.aside-source {
  margin-top: 16px;
  font-size: 14px;
  color: var(--on-dark-muted);
}

.aside-features {
  display: flex;
  flex-direction: column;
  gap: 18px;
  margin-top: 44px;
}

.aside-feature {
  display: flex;
  align-items: center;
  gap: 14px;
}

.feature-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.08);
  color: var(--on-dark);
}

.feature-text {
  font-size: 15px;
  letter-spacing: 0.01em;
  color: var(--on-dark);
}

.aside-copyright {
  margin-top: auto;
  padding-top: 40px;
  font-size: 12px;
  color: var(--on-dark-muted);
}

@media (prefers-reduced-motion: reduce) {
  .orbit-ring {
    animation: none;
  }
}

@media (max-width: 768px) {
  .auth-aside {
    display: none;
  }
}
</style>
