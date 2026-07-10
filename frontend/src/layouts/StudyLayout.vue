<script setup lang="ts">
import { RouterLink, RouterView, useRouter } from 'vue-router'
import {
  BookMarked,
  CalendarClock,
  CircleX,
  GraduationCap,
  Grid,
  History,
  LayoutDashboard,
  LogOut,
  Moon,
  Settings,
  Sun,
  Upload,
} from 'lucide-vue-next'
import { useUserStore } from '@/stores/user'
import { usePreferenceStore } from '@/stores/preference'

const router = useRouter()
const userStore = useUserStore()
const preferenceStore = usePreferenceStore()

const menus = [
  { to: '/study/dashboard', label: '学习总览', icon: LayoutDashboard },
  { to: '/study/favorites', label: '我的收藏', icon: BookMarked },
  { to: '/study/wrong-book', label: '错题本', icon: CircleX },
  { to: '/study/review', label: '今日复习', icon: CalendarClock },
  { to: '/study/records', label: '学习记录', icon: History },
  { to: '/import/upload', label: '上传题库', icon: Upload },
  { to: '/study/profile', label: '个人设置', icon: Settings },
]

async function handleLogout() {
  await userStore.logout()
  router.push('/login')
}
</script>

<template>
  <div class="study-layout">
    <header class="study-topbar">
      <div class="topbar-inner">
        <RouterLink to="/" class="brand" aria-label="精英学院 首页">
          <span class="brand-mark" aria-hidden="true"><GraduationCap :size="18" :stroke-width="1.75" /></span>
          <strong class="font-display">精英学院</strong>
        </RouterLink>

        <nav class="topbar-nav" aria-label="顶部导航">
          <RouterLink to="/subjects" class="topbar-link">
            <Grid :size="16" :stroke-width="1.75" aria-hidden="true" />
            学科中心
          </RouterLink>
        </nav>

        <div class="topbar-user">
          <button
            type="button"
            class="theme-toggle"
            :aria-label="preferenceStore.effectiveDark ? '切换到日间模式' : '切换到夜间模式'"
            @click="preferenceStore.toggleDark()"
          >
            <Sun v-if="preferenceStore.effectiveDark" :size="18" :stroke-width="1.75" />
            <Moon v-else :size="18" :stroke-width="1.75" />
          </button>
          <RouterLink to="/study/profile" class="user-chip">
            <img
              v-if="userStore.userInfo?.avatar"
              :src="userStore.userInfo.avatar"
              alt=""
              class="user-avatar-img"
            />
            <span v-else class="user-avatar" aria-hidden="true">{{ userStore.displayName.slice(0, 1) }}</span>
            <span class="user-name">{{ userStore.displayName }}</span>
          </RouterLink>
          <button type="button" class="logout-btn" aria-label="退出登录" @click="handleLogout">
            <LogOut :size="18" :stroke-width="1.75" />
          </button>
        </div>
      </div>
    </header>

    <div class="study-body">
      <aside class="study-sidebar" aria-label="学习中心导航">
        <nav class="sidebar-nav">
          <RouterLink
            v-for="menu in menus"
            :key="menu.to"
            :to="menu.to"
            class="sidebar-link"
          >
            <component :is="menu.icon" :size="18" :stroke-width="1.75" aria-hidden="true" />
            <span>{{ menu.label }}</span>
          </RouterLink>
        </nav>
      </aside>

      <main class="study-content">
        <div class="content-inner">
          <RouterView v-slot="{ Component }">
            <Transition name="page" mode="out-in">
              <component :is="Component" />
            </Transition>
          </RouterView>
        </div>
      </main>
    </div>
  </div>
</template>

<style scoped>
.study-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background: var(--bg-page);
}

/* ---------- 顶栏 ---------- */
.study-topbar {
  position: sticky;
  top: 0;
  z-index: 10;
  background: var(--bg-surface);
  border-bottom: 1px solid var(--border-200);
}

.topbar-inner {
  display: flex;
  align-items: center;
  gap: 28px;
  height: 60px;
  padding: 0 24px;
}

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

.topbar-nav { flex: 1; display: flex; }

.topbar-link {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 500;
  color: var(--text-700);
  padding: 8px 12px;
  border-radius: var(--radius-sm);
  transition: color var(--dur-fast) var(--ease-out), background-color var(--dur-fast) var(--ease-out);
}

.topbar-link:hover {
  color: var(--primary-600);
  background: var(--primary-50);
}

.topbar-user {
  display: flex;
  align-items: center;
  gap: 12px;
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

.user-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 12px 4px 4px;
  border-radius: 999px;
  border: 1px solid var(--border-200);
  color: var(--text-900);
  transition: background-color var(--dur-fast) var(--ease-out);
}

.user-chip:hover { background: var(--primary-50); }

.user-avatar,
.user-avatar-img {
  width: 30px;
  height: 30px;
  border-radius: 50%;
}

.user-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--primary-600);
  color: #fff;
  font-size: 13px;
  font-weight: 700;
}

.user-avatar-img { object-fit: cover; }

.user-name { font-size: 14px; font-weight: 500; }

.logout-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border-radius: var(--radius-sm);
  color: var(--text-500);
  transition: color var(--dur-fast) var(--ease-out), background-color var(--dur-fast) var(--ease-out);
}

.logout-btn:hover {
  color: var(--danger-600);
  background: var(--danger-50);
}

/* ---------- 主体两栏 ---------- */
.study-body {
  flex: 1;
  display: flex;
  align-items: stretch;
}

.study-sidebar {
  width: 240px;
  flex-shrink: 0;
  background: var(--bg-surface);
  border-right: 1px solid var(--border-200);
  padding: 24px 12px;
}

.sidebar-nav {
  position: sticky;
  top: 84px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.sidebar-link {
  position: relative;
  display: flex;
  align-items: center;
  gap: 12px;
  height: 44px;
  padding: 0 16px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  font-weight: 500;
  color: var(--text-700);
  transition: background-color var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out);
}

.sidebar-link:hover {
  background: var(--primary-50);
  color: var(--primary-600);
}

/* 选中态：primary-100 底 + 左侧 4px 主色竖条 */
.sidebar-link.router-link-active {
  background: var(--primary-100);
  color: var(--primary-700);
  font-weight: 700;
}

.sidebar-link.router-link-active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 8px;
  bottom: 8px;
  width: 4px;
  border-radius: 2px;
  background: var(--primary-600);
}

.study-content {
  flex: 1;
  min-width: 0;
  padding: 32px;
  /* 主体与卡片同色，弱化卡片感，整体一体化 */
  background: var(--bg-surface);
}

/* 主体内容在剩余空间内居中，避免大屏下整体偏左 */
.content-inner {
  width: 100%;
  max-width: 1080px;
  margin: 0 auto;
}

@media (max-width: 1024px) {
  .study-content { padding: 24px 20px; }
}

@media (max-width: 768px) {
  .study-body { flex-direction: column; }

  .study-sidebar {
    width: 100%;
    border-right: none;
    border-bottom: 1px solid var(--border-200);
    padding: 8px 12px;
  }

  .sidebar-nav {
    position: static;
    flex-direction: row;
    overflow-x: auto;
  }

  .sidebar-link { flex-shrink: 0; }
  .sidebar-link.router-link-active::before { display: none; }
}
</style>
