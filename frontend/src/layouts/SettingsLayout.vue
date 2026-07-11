<script setup lang="ts">
import { RouterLink, RouterView, useRouter } from 'vue-router'
import { ArrowLeft, GraduationCap, Moon, ShieldCheck, SlidersHorizontal, Sun, UserRound } from 'lucide-vue-next'
import UserMenu from '@/components/UserMenu.vue'
import { usePreferenceStore } from '@/stores/preference'

const router = useRouter()
const preferenceStore = usePreferenceStore()

const sections = [
  { to: '/settings/profile', label: '个人资料', icon: UserRound },
  { to: '/settings/security', label: '账号与安全', icon: ShieldCheck },
  { to: '/settings/preference', label: '偏好设置', icon: SlidersHorizontal },
]

function goBack() {
  if (window.history.state?.back) {
    router.back()
  } else {
    router.push('/study/dashboard')
  }
}
</script>

<template>
  <div class="settings-layout">
    <header class="settings-topbar">
      <div class="topbar-inner">
        <RouterLink to="/" class="brand" aria-label="精英学院 首页">
          <span class="brand-mark" aria-hidden="true"><GraduationCap :size="18" :stroke-width="1.75" /></span>
          <strong class="font-display">精英学院</strong>
        </RouterLink>
        <div class="topbar-spacer" />
        <button
          type="button"
          class="theme-toggle"
          :aria-label="preferenceStore.effectiveDark ? '切换到日间模式' : '切换到夜间模式'"
          @click="preferenceStore.toggleDark()"
        >
          <Sun v-if="preferenceStore.effectiveDark" :size="18" :stroke-width="1.75" />
          <Moon v-else :size="18" :stroke-width="1.75" />
        </button>
        <UserMenu />
      </div>
    </header>

    <div class="settings-body">
      <button type="button" class="back-btn" @click="goBack">
        <ArrowLeft :size="16" :stroke-width="1.75" aria-hidden="true" />
        返回
      </button>

      <div class="settings-columns">
        <nav class="settings-nav" aria-label="设置分区">
          <RouterLink v-for="s in sections" :key="s.to" :to="s.to" class="settings-nav-link">
            <component :is="s.icon" :size="17" :stroke-width="1.75" aria-hidden="true" />
            <span>{{ s.label }}</span>
          </RouterLink>
        </nav>

        <main class="settings-content">
          <RouterView v-slot="{ Component }">
            <Transition name="page" mode="out-in">
              <component :is="Component" />
            </Transition>
          </RouterView>
        </main>
      </div>
    </div>
  </div>
</template>

<style scoped>
.settings-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background: var(--bg-surface);
}

.settings-topbar {
  position: sticky;
  top: 0;
  z-index: 10;
  background: var(--bg-surface);
  border-bottom: 1px solid var(--border-200);
}

.topbar-inner {
  display: flex;
  align-items: center;
  gap: 12px;
  height: 60px;
  padding: 0 24px;
}

.topbar-spacer { flex: 1; }

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  color: var(--text-900);
}

.brand strong { font-size: 17px; font-weight: 900; }

.brand-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: var(--ink-900);
  color: var(--accent-500);
}

.theme-toggle {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  color: var(--text-500);
  transition: all var(--dur-fast) var(--ease-out);
}

.theme-toggle:hover {
  color: var(--primary-600);
  background: var(--primary-50);
}

.settings-body {
  flex: 1;
  width: 100%;
  max-width: 1080px;
  margin: 0 auto;
  padding: 28px 24px 64px;
}

.back-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-500);
  padding: 6px 10px;
  margin-left: -10px;
  border-radius: var(--radius-sm);
  transition: color var(--dur-fast) var(--ease-out), background-color var(--dur-fast) var(--ease-out);
}

.back-btn:hover {
  color: var(--primary-600);
  background: var(--primary-50);
}

.settings-columns {
  display: flex;
  gap: 48px;
  margin-top: 20px;
  align-items: flex-start;
}

.settings-nav {
  width: 220px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
  position: sticky;
  top: 88px;
}

.settings-nav-link {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 40px;
  padding: 0 12px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  color: var(--text-700);
  transition: background-color var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out);
}

.settings-nav-link:hover {
  background: var(--primary-50);
  color: var(--primary-600);
}

.settings-nav-link.router-link-active {
  background: var(--primary-100);
  color: var(--primary-700);
  font-weight: 600;
}

.settings-content {
  flex: 1;
  min-width: 0;
}

@media (max-width: 768px) {
  .settings-columns { flex-direction: column; gap: 24px; }

  .settings-nav {
    position: static;
    width: 100%;
    flex-direction: row;
    overflow-x: auto;
  }

  .settings-nav-link { flex-shrink: 0; }
}
</style>
