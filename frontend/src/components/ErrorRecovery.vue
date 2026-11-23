<script setup lang="ts">
import { useRouter } from 'vue-router'
import { ArrowLeft, House, Library } from 'lucide-vue-next'
import LearningWorkspace from '@/components/LearningWorkspace.vue'
import PublicHeader from '@/components/PublicHeader.vue'
import { useUserStore } from '@/stores/user'
defineProps<{ code:403 | 404 }>()
const user=useUserStore(),router=useRouter()
function home() { router.push(user.isLoggedIn ? user.isAdmin ? '/admin/dashboard' : '/study/dashboard' : '/') }
function back() { if(window.history.length>1)router.back();else home() }
</script>
<template>
  <component :is="user.isLoggedIn ? LearningWorkspace : 'div'" class="recovery-shell">
    <PublicHeader v-if="!user.isLoggedIn" />
    <component :is="user.isLoggedIn ? 'section' : 'main'" class="recovery-content" :data-testid="code === 403 ? 'forbidden-page' : 'not-found-page'">
      <p class="recovery-code">{{ code }}</p><h1>{{ code === 403 ? '无权访问' : '页面不存在' }}</h1>
      <p class="recovery-message">{{ code === 403 ? '当前账号没有访问权限，需要授权时请联系管理员。' : '页面地址可能已变更，请从菜单重新进入。' }}</p>
      <div class="recovery-actions"><button v-if="code === 403" type="button" class="learning-button is-outline" @click="back"><ArrowLeft :size="16" aria-hidden="true" />返回上一页</button><button type="button" class="learning-button" @click="home"><House :size="16" aria-hidden="true" />回到首页</button><button v-if="code === 404" type="button" class="learning-button is-outline" @click="router.push('/subjects')"><Library :size="16" aria-hidden="true" />学科中心</button></div>
    </component>
  </component>
</template>
<style scoped>
.recovery-shell { min-height: 100svh; color: var(--text-700); background: var(--bg-page); }
.recovery-content {
  width: min(100%, 600px);
  margin: 64px auto;
  padding: 40px 42px;
  border: 1px solid var(--border-200);
  border-radius: 14px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-card);
}
.recovery-code {
  display: inline-block;
  margin: 0 0 18px;
  padding-bottom: 8px;
  border-bottom: 2px solid var(--jade-600);
  color: var(--text-900);
  font: 800 42px/1 var(--font-mono);
  letter-spacing: -0.04em;
  font-variant-numeric: tabular-nums;
}
h1 { margin: 0 0 12px; font-family: var(--font-display); font-size: 24px; line-height: 1.4; font-weight: 700; color: var(--text-900); }
.recovery-message { margin: 0; font-size: 14.5px; line-height: 1.85; color: var(--text-500); }
.recovery-content :is(button, a):focus-visible { outline: 2px solid var(--primary-600); outline-offset: 4px; }
.recovery-actions { display: flex; flex-wrap: wrap; gap: 12px; margin-top: 28px; }
@media (max-height: 650px) { .recovery-content { margin-top: 28px; padding: 28px 32px; } }
</style>
