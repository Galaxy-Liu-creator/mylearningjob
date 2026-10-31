<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { BookOpen, House, Moon, Sun, UserRound } from 'lucide-vue-next'
import UserMenu from '@/components/UserMenu.vue'
import WorkspaceDate from '@/components/WorkspaceDate.vue'
import { useUserStore } from '@/stores/user'
import { usePreferenceStore } from '@/stores/preference'

withDefaults(defineProps<{ returnHome?: boolean }>(), { returnHome: false })
const userStore = useUserStore()
const preferences = usePreferenceStore()
const route = useRoute()
const workspace = computed(() => !['/', '/login', '/register'].includes(route.path))
</script>

<template>
  <header class="entry-header" :class="{ 'is-workspace': workspace }">
    <div class="entry-header-inner">
      <RouterLink to="/" class="entry-brand" aria-label="精英学院首页">
        <span class="entry-brand-mark"><BookOpen :size="26" :stroke-width="1.6" aria-hidden="true" /></span>
        <strong class="font-display">精英学院</strong>
        <span class="entry-brand-en">EliteAcademy</span>
      </RouterLink>
      <nav class="entry-nav" aria-label="主导航">
        <RouterLink to="/subjects">学科中心</RouterLink>
        <RouterLink to="/study/dashboard">学习总览</RouterLink>
        <RouterLink to="/import/upload">资料入库</RouterLink>
      </nav>
      <div class="entry-header-actions">
        <span id="header-page-context" class="entry-header-context" />
        <WorkspaceDate v-if="workspace" />
        <button type="button" class="entry-theme" :aria-label="preferences.effectiveDark ? '切换到日间模式' : '切换到夜间模式'" @click="preferences.toggleDark()">
          <Sun v-if="preferences.effectiveDark" :size="18" aria-hidden="true" />
          <Moon v-else :size="18" aria-hidden="true" />
        </button>
        <RouterLink v-if="returnHome" to="/" class="entry-home"><House :size="17" aria-hidden="true" /><span>返回首页</span></RouterLink>
        <UserMenu v-else-if="userStore.isLoggedIn" logout-to="/" />
        <RouterLink v-else to="/login" class="entry-login"><UserRound :size="18" aria-hidden="true" />登录</RouterLink>
      </div>
    </div>
  </header>
</template>

<style scoped>
.entry-header { --text-500: #58716b; }
html.dark .entry-header { --text-500: #89a19b; }
.entry-header { position: relative; z-index: 20; background: var(--bg-surface); border-bottom: 1px solid var(--border-200); }
.entry-header-inner { min-height: 76px; max-width: 1600px; margin-inline: auto; padding: 12px clamp(24px, 4vw, 64px); display: flex; align-items: center; justify-content: space-between; gap: 24px; }
.entry-brand { display: inline-flex; align-items: center; gap: 12px; color: var(--text-900); flex-shrink: 0; text-decoration: none; }
.entry-brand-mark { width: 40px; height: 40px; display: grid; place-items: center; color: #f4f8f6; background: #0c302c; border-radius: 9px; }
.entry-brand strong { font-size: 23px; font-weight: 800; letter-spacing: .02em; white-space: nowrap; }
.entry-brand-en { padding: 1px 10px; color: #795814; background: var(--accent-100); border-radius: 20px; font: 600 12px/1.5 var(--font-mono); }
.entry-nav { display: flex; gap: clamp(26px, 3vw, 48px); margin-left: auto; margin-right: auto; }
.entry-nav a { color: var(--text-500); font-size: 15px; white-space: nowrap; text-decoration: none; transition: color 160ms ease; }
.entry-nav a:hover { color: var(--primary-600); }
.entry-header-actions { display: flex; align-items: center; gap: 14px; flex-shrink: 0; }
.entry-header-context { display: inline-flex; align-items: center; }
.entry-header-context:empty { display: none; }
.entry-theme { display: grid; place-items: center; width: 40px; height: 40px; color: var(--text-500); border-radius: 8px; }
.entry-theme:hover { background: var(--primary-50); color: var(--primary-600); }
.entry-home, .entry-login { display: inline-flex; align-items: center; justify-content: center; gap: 8px; min-height: 40px; padding: 8px 18px; border-radius: 10px; font-size: 14px; font-weight: 600; text-decoration: none; white-space: nowrap; }
.entry-home { border: 1px solid var(--border-200); color: var(--text-700); }
.entry-home:hover { border-color: var(--primary-600); color: var(--primary-600); }
.entry-login { background: var(--primary-600); color: #fff; }
.entry-login:hover { background: var(--primary-700); }
.entry-header :is(a, button):focus-visible { outline: 2px solid var(--primary-600); outline-offset: 4px; }
.entry-brand-mark { color: var(--primary-700); background: transparent; border-radius: 0; }
html.dark .entry-brand-mark { color: var(--accent-700); }
.is-workspace .entry-header-inner { max-width: none; min-height: 64px; padding: 10px 24px; gap: 20px; }
.is-workspace .entry-brand { gap: 8px; }
.is-workspace .entry-brand strong { font-size: 21px; }
.is-workspace .entry-brand-mark { width: 30px; height: 32px; }
.is-workspace .entry-brand-en { padding: 0; background: transparent; border-radius: 0; color: var(--workspace-gold, var(--accent-700)); font: 12px var(--font-body); }
.is-workspace .entry-nav a { position: relative; padding-block: 11px; font-size: 14px; }
.is-workspace .entry-header-actions { gap: 12px; }
.is-workspace .entry-theme { width: 34px; height: 34px; }
@media (max-width: 1180px) { .is-workspace .entry-header-inner { padding-inline: 18px; gap: 14px; } .is-workspace .entry-nav { gap: 20px; } }
@media (max-width: 880px) { .is-workspace .entry-header-inner { flex-wrap: wrap; } .is-workspace .entry-header-actions { margin-left: auto; } .is-workspace .entry-nav { order: 3; flex-basis: 100%; display: flex; justify-content: center; } }
html.dark .entry-brand-en { color: var(--accent-700); }
html.dark .entry-login { color: var(--ink-900); }
@media (max-width: 1050px) { .entry-brand-en { display: none; } .entry-nav { gap: 24px; } }
@media (max-width: 760px) { .entry-header-inner { min-height: 68px; padding: 12px 20px; gap: 12px; } .entry-nav { display: none; } .entry-brand { gap: 9px; } .entry-brand strong { font-size: 20px; } .entry-brand-mark { width: 36px; height: 36px; } .entry-header-actions { gap: 8px; } .entry-home, .entry-login { padding-inline: 12px; } }
@media (max-width: 360px) { .entry-header-inner { padding-inline: 14px; } .entry-home span { display: none; } }
</style>
