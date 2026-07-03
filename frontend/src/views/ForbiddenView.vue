<script setup lang="ts">
import { ArrowLeft, House, ShieldAlert } from 'lucide-vue-next'
import { useRouter } from 'vue-router'
import AppButton from '@/components/AppButton.vue'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const userStore = useUserStore()

function goBack() {
  if (window.history.length > 1) router.back()
  else goHome()
}

function goHome() {
  if (!userStore.isLoggedIn) router.push('/')
  else router.push(userStore.isAdmin ? '/admin' : '/study')
}
</script>

<template>
  <div class="forbidden-page">
    <div class="forbidden-texture" aria-hidden="true" />
    <div class="forbidden-content">
      <!-- 印章式徽标：金环 + 盾形警示，喻示"此门有禁" -->
      <div class="seal" aria-hidden="true">
        <span class="seal-ring" />
        <span class="seal-ring seal-ring--inner" />
        <ShieldAlert :size="44" :stroke-width="1.5" class="seal-icon" />
      </div>
      <p class="forbidden-code font-display">403</p>
      <h1 class="forbidden-title font-display">此门尚未向您敞开</h1>
      <p class="forbidden-desc">
        这里是需要更高权限的区域。若您认为应当拥有访问资格，
        请联系平台管理员为您的账号授权。
      </p>
      <div class="forbidden-actions">
        <AppButton variant="gold" @click="goBack">
          <ArrowLeft :size="16" :stroke-width="1.75" aria-hidden="true" /> 返回上一页
        </AppButton>
        <AppButton variant="ghost" @click="goHome">
          <House :size="16" :stroke-width="1.75" aria-hidden="true" /> 回到首页
        </AppButton>
      </div>
    </div>
  </div>
</template>

<style scoped>
.forbidden-page {
  position: relative;
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background:
    radial-gradient(760px 420px at 30% 8%, rgba(201, 152, 69, 0.22), transparent 70%),
    radial-gradient(900px 480px at 80% 100%, rgba(42, 128, 116, 0.35), transparent 72%),
    var(--ink-900);
  overflow: hidden;
  padding: 24px;
}

/* 与 404 的竖向书架纹理区分：403 用斜向栅格，暗示"围栏" */
.forbidden-texture {
  position: absolute;
  inset: 0;
  background:
    repeating-linear-gradient(135deg, rgba(242, 247, 245, 0.045) 0 2px, transparent 2px 56px),
    repeating-linear-gradient(45deg, rgba(242, 247, 245, 0.03) 0 2px, transparent 2px 56px);
  mask-image: linear-gradient(180deg, rgba(0, 0, 0, 0.9), rgba(0, 0, 0, 0.3));
  pointer-events: none;
}

.forbidden-content {
  position: relative;
  text-align: center;
  color: var(--on-dark);
  max-width: 480px;
  display: flex;
  flex-direction: column;
  align-items: center;
}

/* 印章徽标：双金环 + 缓慢呼吸光晕 */
.seal {
  position: relative;
  width: 116px;
  height: 116px;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 28px;
  color: var(--accent-500);
}

.seal-ring {
  position: absolute;
  inset: 0;
  border-radius: 50%;
  border: 2px solid rgba(201, 152, 69, 0.75);
  animation: seal-breathe 3.2s ease-in-out infinite;
}

.seal-ring--inner {
  inset: 12px;
  border-width: 1px;
  border-style: dashed;
  border-color: rgba(201, 152, 69, 0.45);
  animation: none;
}

@keyframes seal-breathe {
  0%,
  100% {
    box-shadow: 0 0 0 0 rgba(201, 152, 69, 0.25);
  }
  50% {
    box-shadow: 0 0 0 14px rgba(201, 152, 69, 0);
  }
}

@media (prefers-reduced-motion: reduce) {
  .seal-ring {
    animation: none;
  }
}

.forbidden-code {
  font-size: 96px;
  line-height: 1;
  font-weight: 900;
  color: var(--accent-500);
  letter-spacing: 0.06em;
  margin-bottom: 14px;
}

.forbidden-title {
  font-size: 28px;
  font-weight: 700;
  color: var(--on-dark);
  margin-bottom: 14px;
}

.forbidden-desc {
  font-size: 15px;
  line-height: 26px;
  color: var(--on-dark-muted);
  margin-bottom: 32px;
}

.forbidden-actions {
  display: flex;
  justify-content: center;
  gap: 16px;
  flex-wrap: wrap;
}
</style>
