<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { BookOpen, Bot, Clock, FileText } from 'lucide-vue-next'
import { useAmbientMotion } from '@/composables/useAmbientMotion'
import asideBgLight from '@/assets/auth-aside-light.jpg'
import asideBgDark from '@/assets/auth-aside-dark.jpg'

const props = withDefaults(defineProps<{ mode?: 'login' | 'register' }>(), {
  mode: 'login',
})

const root = ref<HTMLElement | null>(null)
const { motionActive } = useAmbientMotion(root)

const asideStyle = {
  '--aside-bg-light': `url("${asideBgLight}")`,
  '--aside-bg-dark': `url("${asideBgDark}")`,
}

const copy = computed(() =>
  props.mode === 'register'
    ? {
        line1: '创建学习空间，',
        line2Prefix: '开启你的',
        accent: '长期记忆库',
        desc: '支持邮箱验证码与手机号双方式注册，完成后即可同步管理全部学科讲义、练习进度与错题队列。',
      }
    : {
        line1: '系统沉淀知识，',
        line2Prefix: '让每一次练习',
        accent: '都有回响',
        desc: '将讲义解析、套题训练、错题归档与遗忘曲线复习统一在一间纯粹安静的桌面工作区中。',
      },
)

const pills = [
  { icon: FileText, label: 'AI 讲义与题库拆解', delay: '0s' },
  { icon: Clock, label: 'SM-2 遗忘曲线复习', delay: '-2.1s' },
  { icon: Bot, label: '讲义溯源 AI 助教', delay: '-4.2s' },
] as const
</script>

<template>
  <aside
    ref="root"
    class="auth-aside"
    :class="{ 'is-active': motionActive }"
    :style="asideStyle"
    aria-label="精英学院简介与核心特性"
  >
    <RouterLink to="/" class="brand-lockup" aria-label="精英学院首页">
      <span class="brand-seal" aria-hidden="true">
        <BookOpen :size="16" :stroke-width="2" />
      </span>
      <strong>精英学院</strong>
    </RouterLink>

    <div class="aside-body">
      <h2 class="sculpt-title">
        {{ copy.line1 }}<br />{{ copy.line2Prefix }}<span class="accent-word">{{ copy.accent }}</span>
      </h2>
      <p class="aside-desc">{{ copy.desc }}</p>
      <div class="beam-pills" role="list" aria-label="三大核心学习特性">
        <span
          v-for="pill in pills"
          :key="pill.label"
          role="listitem"
          class="beam-pill"
          :style="{ '--beam-delay': pill.delay }"
        >
          <span class="beam-pill-in">
            <component :is="pill.icon" :size="14" :stroke-width="2" aria-hidden="true" />
            <span>{{ pill.label }}</span>
          </span>
        </span>
      </div>
    </div>

    <div class="aside-foot">
      <span>EliteAcademy · 精密黑白工作台</span>
      <span>系统刷题 · AI 精讲 · 错题复盘</span>
    </div>
  </aside>
</template>

<style scoped>
.auth-aside {
  --pill-beam-1: #0D7A6E;
  --pill-beam-2: #52525B;
  position: relative;
  isolation: isolate;
  overflow: hidden;
  min-width: 0;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: clamp(32px, 4.5vw, 56px);
  border-right: 1px solid var(--ring-subtle);
  background-color: #EFEFF2;
  background-image:
    linear-gradient(138deg, rgba(255, 255, 255, 0.86) 0%, rgba(250, 250, 252, 0.66) 46%, rgba(244, 247, 246, 0.32) 100%),
    var(--aside-bg-light);
  background-size: cover;
  background-position: center;
  color: var(--text-900);
}

html.dark .auth-aside {
  --pill-beam-1: #2DD4BF;
  --pill-beam-2: #A1A1AA;
  background-color: #09090B;
  background-image:
    linear-gradient(138deg, rgba(9, 9, 12, 0.84) 0%, rgba(11, 11, 15, 0.6) 48%, rgba(10, 16, 16, 0.28) 100%),
    var(--aside-bg-dark);
  border-right-color: var(--ring-subtle);
  color: var(--text-900);
}

.brand-lockup {
  position: relative;
  z-index: 1;
  display: inline-flex;
  align-items: center;
  gap: 10px;
  align-self: flex-start;
  text-decoration: none;
  color: var(--text-900);
}

.brand-lockup:focus-visible {
  outline: 2px solid var(--primary-600);
  outline-offset: 4px;
  border-radius: 8px;
}

.brand-seal {
  position: relative;
  width: 32px;
  height: 32px;
  border-radius: 9px;
  display: grid;
  place-items: center;
  background: var(--btn-primary-bg);
  color: var(--btn-primary-fg);
  box-shadow: var(--btn-primary-shadow);
}

.brand-seal::after {
  content: '';
  position: absolute;
  top: 5px;
  right: 5px;
  width: 4.5px;
  height: 4.5px;
  border-radius: 99px;
  background: var(--jade-500);
  box-shadow: 0 0 6px var(--jade-glow);
}

.brand-lockup strong {
  font-family: var(--font-display);
  font-size: 19px;
  font-weight: 800;
  letter-spacing: -0.01em;
  color: var(--text-900);
}

.aside-body {
  position: relative;
  z-index: 1;
  max-width: 480px;
  margin: auto 0;
}

.sculpt-title {
  margin: 0 0 16px;
  font-family: var(--font-body);
  font-size: clamp(32px, 3.2vw, 44px);
  font-weight: 900;
  letter-spacing: -0.035em;
  line-height: 1.18;
  color: var(--text-900);
}

.sculpt-title .accent-word {
  color: var(--jade-600);
}

.aside-desc {
  margin: 0 0 28px;
  font-size: 15px;
  line-height: 1.75;
  color: var(--text-700);
}

.beam-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.beam-pill {
  position: relative;
  border-radius: 999px;
  padding: 1.5px;
  overflow: hidden;
  display: inline-flex;
  background: var(--ring-default);
}

.beam-pill::before {
  content: '';
  position: absolute;
  top: 50%;
  left: 50%;
  width: 220px;
  height: 220px;
  background: conic-gradient(
    from 0deg,
    transparent 280deg,
    var(--pill-beam-1) 330deg,
    var(--pill-beam-2) 350deg,
    transparent 360deg
  );
  animation: spinRim 6.5s linear infinite;
  animation-delay: var(--beam-delay, 0s);
  animation-play-state: paused;
  will-change: transform;
}

.auth-aside.is-active .beam-pill::before {
  animation-play-state: running;
}

.beam-pill-in {
  position: relative;
  z-index: 1;
  padding: 7px 14px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.88);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 12.5px;
  line-height: 1.5;
  font-weight: 600;
  color: var(--text-900);
  white-space: nowrap;
}

html.dark .beam-pill-in {
  background: rgba(11, 11, 14, 0.86);
}

.beam-pill-in svg {
  color: var(--jade-600);
  flex-shrink: 0;
}

.aside-foot {
  position: relative;
  z-index: 1;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  font-size: 12px;
  color: var(--text-500);
}

@keyframes spinRim {
  from {
    transform: translate(-50%, -50%) rotate(0deg);
  }
  to {
    transform: translate(-50%, -50%) rotate(360deg);
  }
}

@media (max-height: 700px) {
  .auth-aside {
    padding: 24px clamp(28px, 3.8vw, 44px);
  }
  .sculpt-title {
    font-size: clamp(28px, 2.9vw, 38px);
    margin-bottom: 12px;
  }
  .aside-desc {
    font-size: 14px;
    margin-bottom: 20px;
  }
}

@media (max-height: 540px) {
  .auth-aside {
    overflow-y: auto;
  }
}

@media (prefers-reduced-motion: reduce) {
  .beam-pill::before {
    animation: none !important;
  }
}
</style>
