<script setup lang="ts">
import { RouterLink } from 'vue-router'
import AuthAside from '@/components/AuthAside.vue'

defineProps<{ mode: 'login' | 'register' }>()
</script>

<template>
  <div class="auth-shell" :class="`auth-shell--${mode}`">
    <div class="auth-shell-body">
      <AuthAside :mode="mode" />
      <div class="auth-form-side">
        <div class="auth-panel-top">
          <RouterLink to="/" class="auth-home-btn">返回首页</RouterLink>
        </div>
        <slot />
      </div>
    </div>
  </div>
</template>

<style scoped>
.auth-shell {
  position: fixed;
  inset: 0;
  background: #FFFFFF;
}

html.dark .auth-shell {
  background: #0B0B0E;
}

.auth-shell-body {
  display: grid;
  height: 100%;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  overflow: hidden;
}

.auth-form-side {
  position: relative;
  min-width: 0;
  min-height: 0;
  height: 100%;
  overflow-y: auto;
  scrollbar-gutter: stable;
  display: flex;
  flex-direction: column;
  padding: clamp(24px, 4vw, 52px);
  background: #FFFFFF;
  container: authform / size;
}

html.dark .auth-form-side {
  background: #0B0B0E;
}

.auth-panel-top {
  flex: 0 0 auto;
  display: flex;
  justify-content: flex-end;
  margin-bottom: 20px;
}

.auth-home-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  height: 38px;
  padding: 0 16px;
  border-radius: 10px;
  background: var(--btn-outline-bg);
  color: var(--text-900);
  box-shadow: var(--btn-outline-shadow), 0 0 0 1px var(--ring-default);
  font-size: 13.5px;
  font-weight: 500;
  text-decoration: none;
  white-space: nowrap;
  transition: box-shadow 150ms ease, background-color 150ms ease, transform 110ms var(--ease-out);
}

.auth-home-btn:hover {
  box-shadow: var(--btn-outline-shadow), 0 0 0 1px var(--ring-hover);
}

.auth-home-btn:active {
  transform: translateY(1px);
}

.auth-home-btn:focus-visible {
  outline: 2px solid var(--primary-600);
  outline-offset: 3px;
}

@media (max-height: 700px) {
  .auth-form-side {
    padding: 20px clamp(24px, 3.6vw, 44px) 24px;
  }
  .auth-panel-top {
    margin-bottom: 12px;
  }
}
</style>
