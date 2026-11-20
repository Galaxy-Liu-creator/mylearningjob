<script setup lang="ts">
import { ArrowLeft } from 'lucide-vue-next'
import { RouterLink } from 'vue-router'
import AuthAside from '@/components/AuthAside.vue'

defineProps<{ mode: 'login' | 'register' }>()
</script>

<template>
  <div class="auth-shell" :class="`auth-shell--${mode}`">
    <div class="auth-shell-body">
      <AuthAside />
      <div class="auth-form-side">
        <div class="auth-utilities">
          <RouterLink to="/" class="auth-home"><ArrowLeft :size="16" aria-hidden="true" />返回首页</RouterLink>
        </div>
        <slot />
      </div>
    </div>
  </div>
</template>

<style scoped>
.auth-shell { position: fixed; inset: 0; background: var(--bg-surface); }
.auth-shell-body { display: grid; height: 100%; grid-template-columns: repeat(2, minmax(0, 1fr)); }
.auth-form-side { position: relative; min-width: 0; min-height: 0; display: grid; grid-template-rows: 88px minmax(0, 1fr); container: authform / size; }
.auth-utilities { position: relative; z-index: 2; align-self: start; margin: 24px clamp(32px, 5.5vw, 88px) 0; display: flex; align-items: center; pointer-events: none; }
.auth-home { display: inline-flex; align-items: center; gap: 8px; min-height: 40px; color: var(--text-700); font-size: 13px; text-decoration: none; pointer-events: auto; }
.auth-home:hover { color: var(--primary-600); }
.auth-utilities a:focus-visible { outline: 2px solid var(--primary-600); outline-offset: 4px; }
@media (max-height: 640px) {
  .auth-shell--register .auth-form-side { grid-template-rows: 48px minmax(0, 1fr); }
  .auth-shell--register .auth-utilities { margin-top: 4px; }
}
</style>
