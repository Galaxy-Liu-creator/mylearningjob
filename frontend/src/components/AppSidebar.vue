<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import {
  Bookmark, CircleX, Clock3, FileCheck2, FolderTree, History, Layers, LayoutDashboard,
  LayoutGrid, ListChecks, ShieldCheck, SlidersHorizontal, Upload, UserRound, Users,
} from 'lucide-vue-next'
import { useUserStore } from '@/stores/user'

const userStore = useUserStore()
const route = useRoute()
const scrollArea = ref<HTMLDivElement | null>(null)
function isActive(path: string) {
  return route.path === path || route.path.startsWith(`${path}/`) ||
    (path === '/import/upload' && route.path.startsWith('/import/')) ||
    (path === '/subjects' && route.path.startsWith('/practice'))
}
async function revealActiveLink() {
  await nextTick()
  const area = scrollArea.value
  const active = area?.querySelector<HTMLElement>('.is-active')
  if (!area || !active) return
  const top = active.offsetTop
  if (top < area.scrollTop) area.scrollTop = top
  else if (top + active.offsetHeight > area.scrollTop + area.clientHeight) {
    area.scrollTop = top + active.offsetHeight - area.clientHeight
  }
}
watch(() => route.path, revealActiveLink)
onMounted(revealActiveLink)
const learningLinks = [
  { to: '/subjects', label: '学科中心', icon: LayoutGrid },
  { to: '/study/dashboard', label: '学习总览', icon: LayoutDashboard },
  { to: '/study/favorites', label: '我的收藏', icon: Bookmark },
  { to: '/study/wrong-book', label: '错题本', icon: CircleX },
  { to: '/study/review', label: '今日复习', icon: Clock3 },
  { to: '/study/records', label: '学习记录', icon: History },
  { to: '/import/upload', label: '资料入库', icon: Upload },
]
const settingLinks = [
  { to: '/settings/profile', label: '个人资料', icon: UserRound },
  { to: '/settings/security', label: '账号与安全', icon: ShieldCheck },
  { to: '/settings/preference', label: '偏好设置', icon: SlidersHorizontal },
]
const adminLinks = [
  { to: '/admin/dashboard', label: '数据看板', icon: LayoutDashboard },
  { to: '/admin/questions', label: '题目管理', icon: ListChecks },
  { to: '/admin/categories', label: '分类管理', icon: FolderTree },
  { to: '/admin/question-sets', label: '套题管理', icon: Layers },
  { to: '/admin/import-reviews', label: '导入审核', icon: FileCheck2 },
  { to: '/admin/users', label: '用户管理', icon: Users },
]
</script>

<template>
  <aside class="app-sidebar" aria-label="全站菜单">
    <div ref="scrollArea" class="app-sidebar-scroll">
      <nav class="app-sidebar-group" aria-label="学习空间">
        <RouterLink v-for="link in learningLinks" :key="link.to" :to="link.to" class="app-sidebar-link" :class="{ 'is-active': isActive(link.to) }" :aria-current="isActive(link.to) ? 'page' : undefined">
          <component :is="link.icon" :size="19" :stroke-width="1.7" aria-hidden="true" />
          <span>{{ link.label }}</span>
        </RouterLink>
      </nav>
      <nav class="app-sidebar-group is-secondary" aria-labelledby="sidebar-settings-title">
        <p id="sidebar-settings-title" class="app-sidebar-caption">账户设置</p>
        <RouterLink v-for="link in settingLinks" :key="link.to" :to="link.to" class="app-sidebar-link" :class="{ 'is-active': isActive(link.to) }" :aria-current="isActive(link.to) ? 'page' : undefined">
          <component :is="link.icon" :size="19" :stroke-width="1.7" aria-hidden="true" />
          <span>{{ link.label }}</span>
        </RouterLink>
      </nav>
      <nav v-if="userStore.isAdmin" class="app-sidebar-group is-secondary" aria-labelledby="sidebar-admin-title">
        <p id="sidebar-admin-title" class="app-sidebar-caption">管理后台</p>
        <RouterLink v-for="link in adminLinks" :key="link.to" :to="link.to" class="app-sidebar-link" :class="{ 'is-active': isActive(link.to) }" :aria-current="isActive(link.to) ? 'page' : undefined">
          <component :is="link.icon" :size="19" :stroke-width="1.7" aria-hidden="true" />
          <span>{{ link.label }}</span>
        </RouterLink>
      </nav>
    </div>
  </aside>
</template>

<style scoped>
.app-sidebar {
  --sidebar-text: var(--text-500);
  width: var(--workspace-sidebar-width, 224px);
  flex: 0 0 var(--workspace-sidebar-width, 224px);
  padding: 20px 12px;
  border-right: 1px solid var(--border-200);
  background: var(--bg-page);
}
html.dark .app-sidebar { --sidebar-text: var(--text-500); }
.app-sidebar-scroll {
  position: sticky;
  top: 84px;
  max-height: calc(100svh - 104px);
  overflow-y: auto;
  overflow-x: hidden;
  scrollbar-width: thin;
  scrollbar-color: var(--border-200) transparent;
  padding: 4px;
  margin: -4px;
}
.app-sidebar-group { display: flex; flex-direction: column; gap: 3px; }
.app-sidebar-link {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 38px;
  padding: 7px 14px;
  border-radius: 8px;
  color: var(--sidebar-text);
  font-size: 13px;
  line-height: 24px;
  text-decoration: none;
  transition: color 160ms ease, background-color 160ms ease;
}
.app-sidebar-link svg { flex-shrink: 0; }
.app-sidebar-link:hover { color: var(--primary-700); background: var(--surface-hover); }
.app-sidebar-link.is-active { color: var(--primary-700); background: var(--primary-100); font-weight: 600; }
.app-sidebar-link:focus-visible { outline: 2px solid var(--primary-600); outline-offset: 2px; }
.app-sidebar-group.is-secondary { margin-top: 16px; padding-top: 14px; border-top: 1px solid var(--border-200); }
.app-sidebar-caption { margin: 0 16px 4px; color: var(--sidebar-text); font-size: 11px; line-height: 20px; }
@media (max-width: 1180px) { .app-sidebar { padding-inline: 12px; } .app-sidebar-link { gap: 10px; padding-inline: 12px; } }
@media (max-width: 880px) { .app-sidebar { padding-inline: 8px; } .app-sidebar-link { gap: 8px; padding-inline: 10px; font-size: 13px; } }
@media (max-width: 620px) {
  .app-sidebar { width: 100%; flex-basis: auto; padding: 10px; border-right: 0; border-bottom: 1px solid var(--border-200); }
  .app-sidebar-scroll { position: static; max-height: 210px; }
  .app-sidebar-group { flex-direction: row; flex-wrap: wrap; gap: 4px; }
  .app-sidebar-link { min-height: 36px; padding: 6px 10px; }
  .app-sidebar-group.is-secondary { margin-top: 10px; padding-top: 10px; }
  .app-sidebar-caption { flex-basis: 100%; margin-left: 10px; }
}
@media (prefers-reduced-motion: reduce) { .app-sidebar-link { transition: none; } }
</style>
