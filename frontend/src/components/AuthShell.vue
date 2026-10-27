<script setup lang="ts">
import { ArrowLeft, Moon, Sun } from 'lucide-vue-next'
import { RouterLink } from 'vue-router'
import AuthAside from '@/components/AuthAside.vue'
import { usePreferenceStore } from '@/stores/preference'

defineProps<{ mode: 'login' | 'register' }>()
const preferences = usePreferenceStore()
</script>

<template>
  <div class="auth-shell" :class="`auth-shell--${mode}`">
    <div class="auth-shell-body">
      <AuthAside />
      <div class="auth-form-side">
        <div class="auth-utilities">
          <RouterLink to="/" class="auth-home"><ArrowLeft :size="16" aria-hidden="true" />返回首页</RouterLink>
          <button type="button" class="auth-theme" :aria-label="preferences.effectiveDark ? '切换到日间模式' : '切换到夜间模式'" @click="preferences.toggleDark()">
            <Sun v-if="preferences.effectiveDark" :size="19" aria-hidden="true" />
            <Moon v-else :size="19" aria-hidden="true" />
          </button>
        </div>
        <slot />
      </div>
    </div>
  </div>
</template>

<style scoped>
.auth-shell { height: 100dvh; background: var(--bg-surface); }
.auth-shell-body { display: grid; height: 100%; grid-template-columns: repeat(2, minmax(0, 1fr)); }
.auth-form-side { position: relative; min-width: 0; min-height: 0; display: grid; grid-template-rows: 88px minmax(0, 1fr); }
.auth-utilities { position: relative; z-index: 2; align-self: start; margin: 24px clamp(32px, 5.5vw, 88px) 0; display: flex; align-items: center; justify-content: space-between; pointer-events: none; }
.auth-home { display: inline-flex; align-items: center; gap: 8px; min-height: 40px; color: var(--text-700); font-size: 13px; text-decoration: none; pointer-events: auto; }
.auth-theme { display: grid; place-items: center; width: 40px; height: 40px; border: 1px solid var(--border-200); border-radius: 50%; color: var(--primary-600); background: var(--bg-surface); pointer-events: auto; }
.auth-home:hover { color: var(--primary-600); }
.auth-theme:hover { background: var(--primary-50); }
.auth-utilities :is(a, button):focus-visible { outline: 2px solid var(--primary-600); outline-offset: 4px; }
</style>
