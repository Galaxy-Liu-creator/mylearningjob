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
/* 公开首页与站内工作区统一方案 C 精雕顶栏（单色工坊印章 + 1% 翡翠微光点） */
.entry-header { position: sticky; top: 0; z-index: 30; background: var(--surface-glass); backdrop-filter: blur(14px); -webkit-backdrop-filter: blur(14px); border-bottom: 1px solid var(--ring-subtle); }
.entry-header-inner { min-height: 64px; max-width: 1600px; margin-inline: auto; padding: 10px clamp(24px, 4vw, 56px); display: flex; align-items: center; justify-content: space-between; gap: 24px; }
.entry-brand { display: inline-flex; align-items: center; gap: 10px; color: var(--text-900); flex-shrink: 0; text-decoration: none; }
.entry-brand-mark {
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
.entry-brand-mark::after {
  content: '';
  position: absolute;
  top: 4px;
  right: 4px;
  width: 4.5px;
  height: 4.5px;
  border-radius: 99px;
  background: var(--jade-500);
  box-shadow: 0 0 6px var(--jade-glow);
}
.entry-brand-mark svg { width: 16px; height: 16px; }
.entry-brand strong { font-size: 20px; font-weight: 800; letter-spacing: -0.01em; white-space: nowrap; }
.entry-brand-en { padding: 2px 8px; color: var(--text-500); background: var(--surface-raised); box-shadow: 0 0 0 1px var(--ring-subtle); border-radius: 99px; font: 500 11px/1.4 var(--font-mono); letter-spacing: 0.02em; }
.entry-nav { display: flex; gap: clamp(24px, 3vw, 40px); margin-left: auto; margin-right: auto; }
.entry-nav a { color: var(--text-500); font-size: 14.5px; font-weight: 500; white-space: nowrap; text-decoration: none; transition: color 160ms ease; }
.entry-nav a:hover { color: var(--text-900); }
.entry-header-actions { display: flex; align-items: center; gap: 12px; flex-shrink: 0; }
.entry-header-context { display: inline-flex; align-items: center; }
.entry-header-context:empty { display: none; }
.entry-theme { display: grid; place-items: center; width: 36px; height: 36px; color: var(--text-500); border-radius: 9px; transition: background-color 150ms ease, color 150ms ease; }
.entry-theme:hover { background: var(--surface-hover); color: var(--text-900); }
.entry-home, .entry-login { display: inline-flex; align-items: center; justify-content: center; gap: 7px; height: 36px; padding: 0 16px; border-radius: 10px; font-size: 13.5px; font-weight: 600; text-decoration: none; white-space: nowrap; transition: transform 110ms var(--ease-out), box-shadow 150ms ease, filter 140ms ease; }
.entry-home { background: var(--btn-outline-bg); color: var(--text-900); box-shadow: var(--btn-outline-shadow), 0 0 0 1px var(--ring-default); }
.entry-home:hover { box-shadow: var(--btn-outline-shadow), 0 0 0 1px var(--ring-hover); }
.entry-login { background: var(--btn-primary-bg); color: var(--btn-primary-fg); box-shadow: var(--btn-primary-shadow); }
.entry-login:hover { filter: brightness(1.06); }
html.dark .entry-login:hover { filter: brightness(0.96); }
.entry-login:active, .entry-home:active { transform: translateY(1px); }
.entry-header :is(a, button):focus-visible { outline: 2px solid var(--primary-600); outline-offset: 4px; }

/* 站内工作区顶栏：方案 C 精雕（单色工坊印章 + 1% 翡翠微光点） */
.is-workspace { background: var(--surface-glass); }
.is-workspace .entry-header-inner { max-width: none; min-height: 60px; padding: 8px 24px; gap: 20px; }
.is-workspace .entry-brand { gap: 10px; }
.is-workspace .entry-brand strong { font-size: 18px; font-weight: 700; letter-spacing: -0.01em; }
.is-workspace .entry-brand-mark {
  position: relative;
  width: 30px;
  height: 30px;
  border-radius: 8px;
  background: var(--btn-primary-bg);
  color: var(--btn-primary-fg);
  box-shadow: var(--btn-primary-shadow);
}
.is-workspace .entry-brand-mark::after {
  content: '';
  position: absolute;
  top: 4px;
  right: 4px;
  width: 4.5px;
  height: 4.5px;
  border-radius: 99px;
  background: var(--jade-500);
  box-shadow: 0 0 6px var(--jade-glow);
}
.is-workspace .entry-brand-mark svg { width: 16px; height: 16px; }
.is-workspace .entry-brand-en { padding: 0; background: transparent; border-radius: 0; color: var(--text-500); font: 500 11.5px var(--font-mono); letter-spacing: 0.04em; }
.is-workspace .entry-nav a { position: relative; padding-block: 11px; font-size: 14px; font-weight: 500; }
.is-workspace .entry-header-actions { gap: 12px; }
.is-workspace .entry-theme { width: 34px; height: 34px; }
.is-workspace .entry-login { background: var(--btn-primary-bg); color: var(--btn-primary-fg); box-shadow: var(--btn-primary-shadow); }
@media (max-width: 1180px) { .is-workspace .entry-header-inner { padding-inline: 18px; gap: 14px; } .is-workspace .entry-nav { gap: 20px; } }
@media (max-width: 880px) { .is-workspace .entry-header-inner { flex-wrap: wrap; } .is-workspace .entry-header-actions { margin-left: auto; } .is-workspace .entry-nav { order: 3; flex-basis: 100%; display: flex; justify-content: center; } }
@media (max-width: 1050px) { .entry-brand-en { display: none; } .entry-nav { gap: 24px; } }
@media (max-width: 760px) { .entry-header-inner { min-height: 68px; padding: 12px 20px; gap: 12px; } .entry-nav { display: none; } .entry-brand { gap: 9px; } .entry-brand strong { font-size: 20px; } .entry-brand-mark { width: 36px; height: 36px; } .entry-header-actions { gap: 8px; } .entry-home, .entry-login { padding-inline: 12px; } }
@media (max-width: 360px) { .entry-header-inner { padding-inline: 14px; } .entry-home span { display: none; } }
</style>
