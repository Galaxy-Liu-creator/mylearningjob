<script setup lang="ts">
import { RouterLink } from 'vue-router'

defineProps<{
  /** 当前激活页：login | register */
  active: 'login' | 'register'
}>()
</script>

<template>
  <nav class="auth-tabs" aria-label="登录注册切换">
    <RouterLink to="/login" class="auth-tab" :class="{ 'is-active': active === 'login' }">
      <span class="tab-cn">登录</span>
      <span class="tab-en font-display">Sign In</span>
    </RouterLink>
    <RouterLink to="/register" class="auth-tab" :class="{ 'is-active': active === 'register' }">
      <span class="tab-cn">注册</span>
      <span class="tab-en font-display">Create</span>
    </RouterLink>
  </nav>
</template>

<style scoped>
.auth-tabs {
  display: inline-flex;
  align-items: stretch;
  gap: 4px;
  padding: 5px;
  border-radius: 999px;
  background: var(--bg-page);
  border: 1px solid var(--border-200);
}

.auth-tab {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-width: 108px;
  padding: 8px 26px;
  border-radius: 999px;
  line-height: 1.2;
  color: var(--text-500);
  transition:
    background-color var(--dur-fast) var(--ease-out),
    color var(--dur-fast) var(--ease-out),
    box-shadow var(--dur-fast) var(--ease-out);
}

.auth-tab:hover { color: var(--primary-700); }

.tab-cn {
  font-size: 15px;
  font-weight: 700;
}

.tab-en {
  font-size: 11px;
  font-style: italic;
  opacity: 0.75;
}

/* 选中：墨绿渐变胶囊 + 金色英文 */
.auth-tab.is-active {
  background: linear-gradient(135deg, var(--ink-800), var(--primary-600));
  color: #fff;
  box-shadow: 0 6px 18px rgba(16, 56, 52, 0.28);
}

.auth-tab.is-active .tab-en { color: var(--accent-500); opacity: 1; }
</style>
