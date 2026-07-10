<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import {
  FolderTree,
  GraduationCap,
  Layers,
  LayoutDashboard,
  ListChecks,
  LogOut,
  Upload,
  Users,
} from 'lucide-vue-next'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const menus = [
  { to: '/admin/dashboard', label: '数据看板', icon: LayoutDashboard },
  { to: '/admin/questions', label: '题目管理', icon: ListChecks },
  { to: '/admin/categories', label: '分类管理', icon: FolderTree },
  { to: '/admin/question-sets', label: '套题管理', icon: Layers },
  { to: '/import/upload', label: '资料导入', icon: Upload },
  { to: '/admin/users', label: '用户管理', icon: Users },
]

const currentTitle = computed(() => (route.meta.title as string | undefined) ?? '管理后台')

async function handleLogout() {
  await userStore.logout()
  router.push('/login')
}
</script>

<template>
  <div class="admin-layout admin-scope">
    <aside class="admin-sidebar" aria-label="管理后台导航">
      <RouterLink to="/admin/dashboard" class="admin-brand" aria-label="管理后台首页">
        <span class="brand-mark" aria-hidden="true"><GraduationCap :size="20" :stroke-width="1.75" /></span>
        <span class="brand-text">
          <strong class="font-display">精英学院</strong>
          <small>管理后台</small>
        </span>
      </RouterLink>

      <nav class="admin-nav">
        <RouterLink v-for="menu in menus" :key="menu.to" :to="menu.to" class="admin-nav-link">
          <component :is="menu.icon" :size="18" :stroke-width="1.75" aria-hidden="true" />
          <span>{{ menu.label }}</span>
        </RouterLink>
      </nav>

      <div class="admin-sidebar-footer">
        <RouterLink to="/" class="back-site">返回前台站点</RouterLink>
      </div>
    </aside>

    <div class="admin-main">
      <header class="admin-topbar">
        <nav class="breadcrumb" aria-label="面包屑">
          <span class="crumb-root">管理后台</span>
          <span class="crumb-sep" aria-hidden="true">/</span>
          <span class="crumb-current">{{ currentTitle }}</span>
        </nav>

        <div class="admin-user">
          <span class="admin-avatar" aria-hidden="true">{{ userStore.displayName.slice(0, 1) }}</span>
          <span class="admin-name">{{ userStore.displayName }}</span>
          <button type="button" class="logout-btn" aria-label="退出登录" @click="handleLogout">
            <LogOut :size="18" :stroke-width="1.75" />
          </button>
        </div>
      </header>

      <main class="admin-content">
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

<style>
/* Element Plus 主题变量覆盖：作用于后台容器 + teleport 到 body 的浮层 */
.admin-scope,
.el-overlay,
.el-popper,
.el-message,
.el-message-box,
.el-drawer,
.el-dialog {
  --el-color-primary: var(--primary-600);
  --el-color-primary-light-3: var(--primary-500);
  --el-color-primary-light-5: #7FB3AB;
  --el-color-primary-light-7: var(--primary-100);
  --el-color-primary-light-8: var(--primary-100);
  --el-color-primary-light-9: var(--primary-50);
  --el-color-primary-dark-2: var(--primary-700);
  --el-color-success: var(--success-600);
  --el-color-danger: var(--danger-600);
  --el-color-error: var(--danger-600);
  --el-color-warning: var(--warning-600);
  --el-text-color-primary: var(--text-900);
  --el-text-color-regular: var(--text-700);
  --el-text-color-secondary: var(--text-500);
  --el-border-color: var(--border-200);
  --el-border-color-light: var(--border-200);
  --el-border-color-lighter: var(--border-200);
  --el-border-radius-base: var(--radius-sm);
  --el-fill-color-light: var(--primary-50);
  --el-font-family: var(--font-body);
}

/* 表格规范：表头 bg-page 底 + text-500 12px 大写间隔字；行 hover primary-50 */
.admin-scope .el-table th.el-table__cell {
  background: var(--bg-page);
  color: var(--text-500);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.admin-scope .el-table .el-table__row:hover > td.el-table__cell {
  background: var(--primary-50);
}

.admin-scope .el-card,
.admin-scope .el-table {
  --el-table-border-color: var(--border-200);
  border-radius: var(--radius-lg);
}
</style>

<style scoped>
.admin-layout {
  display: flex;
  min-height: 100vh;
  background: var(--bg-page);
}

/* ---------- 深色侧栏 ---------- */
.admin-sidebar {
  display: flex;
  flex-direction: column;
  width: 232px;
  flex-shrink: 0;
  background: var(--ink-900);
  color: var(--on-dark);
  padding: 20px 14px;
}

.admin-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 10px 22px;
  color: var(--on-dark);
}

.brand-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  background: rgba(242, 247, 245, 0.08);
  color: var(--accent-500);
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.15;
}

.brand-text strong { font-size: 16px; font-weight: 900; }
.brand-text small { font-size: 11px; color: var(--on-dark-muted); }

.admin-nav {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.admin-nav-link {
  display: flex;
  align-items: center;
  gap: 12px;
  height: 44px;
  padding: 0 14px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  font-weight: 500;
  color: var(--on-dark-muted);
  transition: background-color var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out);
}

.admin-nav-link:hover {
  color: var(--on-dark);
  background: rgba(242, 247, 245, 0.08);
}

/* 选中：primary-600 底圆角块 */
.admin-nav-link.router-link-active {
  background: var(--primary-600);
  color: #fff;
  font-weight: 700;
}

.admin-sidebar-footer {
  padding: 14px 10px 4px;
  border-top: 1px solid rgba(242, 247, 245, 0.12);
}

.back-site {
  font-size: 13px;
  color: var(--on-dark-muted);
  transition: color var(--dur-fast) var(--ease-out);
}

.back-site:hover { color: var(--accent-500); }

/* ---------- 右侧主区 ---------- */
.admin-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.admin-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 60px;
  padding: 0 28px;
  background: var(--bg-surface);
  border-bottom: 1px solid var(--border-200);
}

.breadcrumb {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
}

.crumb-root { color: var(--text-500); }
.crumb-sep { color: var(--border-200); }
.crumb-current { color: var(--text-900); font-weight: 700; }

.admin-user {
  display: flex;
  align-items: center;
  gap: 10px;
}

.admin-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: var(--ink-800);
  color: var(--accent-500);
  font-size: 13px;
  font-weight: 700;
}

.admin-name { font-size: 14px; font-weight: 500; color: var(--text-900); }

.logout-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: var(--radius-sm);
  color: var(--text-500);
  transition: color var(--dur-fast) var(--ease-out), background-color var(--dur-fast) var(--ease-out);
}

.logout-btn:hover {
  color: var(--danger-600);
  background: var(--danger-50);
}

.admin-content {
  flex: 1;
  padding: 28px;
  min-width: 0;
  /* 主体与卡片同色，弱化卡片感，整体一体化 */
  background: var(--bg-surface);
}

/* 主体内容在剩余空间内居中，避免大屏下整体偏左 */
.content-inner {
  width: 100%;
  max-width: 1280px;
  margin: 0 auto;
}

@media (max-width: 1024px) {
  .admin-sidebar { width: 200px; }
  .admin-content { padding: 20px; }
}
</style>
