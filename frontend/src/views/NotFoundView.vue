<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Compass, House } from 'lucide-vue-next'
import AppButton from '@/components/AppButton.vue'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const code = computed(() => (route.meta.errorCode as number | undefined) ?? 404)
const is403 = computed(() => code.value === 403)

function goHome() {
  if (!userStore.isLoggedIn) router.push('/')
  else router.push(userStore.isAdmin ? '/admin' : '/study')
}
</script>

<template>
  <div class="error-page">
    <div class="error-texture" aria-hidden="true" />
    <div class="error-content">
      <p class="error-code font-display">{{ code }}</p>
      <h1 class="error-title font-display">
        {{ is403 ? '此处需要更高的权限' : '这一页迷失在书海里了' }}
      </h1>
      <p class="error-desc">
        {{
          is403
            ? '您的账号无权访问该区域。如需管理权限，请联系平台管理员。'
            : '您要找的页面不存在或已被移动。回到熟悉的地方继续学习吧。'
        }}
      </p>
      <div class="error-actions">
        <AppButton variant="gold" @click="goHome">
          <House :size="16" :stroke-width="1.75" aria-hidden="true" /> 回到首页
        </AppButton>
        <AppButton variant="ghost" @click="router.push('/subjects')">
          <Compass :size="16" :stroke-width="1.75" aria-hidden="true" /> 去题库逛逛
        </AppButton>
      </div>
    </div>
  </div>
</template>

<style scoped>
.error-page {
  position: relative;
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background:
    radial-gradient(900px 480px at 70% 10%, rgba(42, 128, 116, 0.45), transparent 70%),
    var(--ink-900);
  overflow: hidden;
  padding: 24px;
}

.error-texture {
  position: absolute;
  inset: 0;
  background:
    repeating-linear-gradient(90deg, rgba(242, 247, 245, 0.04) 0 2px, transparent 2px 88px),
    radial-gradient(560px 300px at 50% -80px, rgba(242, 247, 245, 0.06), transparent 70%);
}

.error-content {
  position: relative;
  text-align: center;
  color: var(--on-dark);
  max-width: 480px;
}

.error-code {
  font-size: 110px;
  line-height: 1;
  font-weight: 900;
  color: var(--accent-500);
  margin-bottom: 16px;
}

.error-title {
  font-size: 28px;
  font-weight: 700;
  color: var(--on-dark);
  margin-bottom: 14px;
}

.error-desc {
  font-size: 15px;
  line-height: 26px;
  color: var(--on-dark-muted);
  margin-bottom: 32px;
}

.error-actions {
  display: flex;
  justify-content: center;
  gap: 16px;
  flex-wrap: wrap;
}
</style>
