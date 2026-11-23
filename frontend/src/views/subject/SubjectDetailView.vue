<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, provide, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  ArrowLeft,
  BookOpen,
  CircleX,
  History,
  House,
  LayoutDashboard,
  ListChecks,
  LogOut,
  MessageCircle,
  Moon,
  PanelLeftClose,
  PanelLeftOpen,
  Settings,
  Sun,
} from 'lucide-vue-next'
import AuthenticatedImage from '@/components/AuthenticatedImage.vue'
import { getSubjectDetail } from '@/api/subject'
import type { SubjectVO } from '@/api/subject'
import { useUserStore } from '@/stores/user'
import { usePreferenceStore } from '@/stores/preference'
import '@/styles/learning-workspace.css'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const preferences = usePreferenceStore()

const subject = ref<SubjectVO | null>(null)
const loading = ref(false)
const subjectError = ref('')
let detailRequestVersion = 0

// 向学科子视图共享当前学科信息
provide('subjectInfo', subject)

const subjectId = computed(() => Number(route.params.subjectId))
const isAssistantRoute = computed(() => route.name === 'subject-assistant')
const isFlushMainRoute = computed(
  () => route.name === 'subject-assistant' || route.name === 'subject-resource-detail',
)

const manualRailOverride = ref<boolean | null>(null)
const isRailCollapsed = computed(() =>
  manualRailOverride.value !== null ? manualRailOverride.value : isAssistantRoute.value,
)

// 模块切换时恢复自然自动收展：进入 AI 助教自然回收为 Icon Rail，切回其余模块自动舒展
watch(
  () => route.name,
  () => {
    manualRailOverride.value = null
  },
)

function toggleRail(): void {
  manualRailOverride.value = !isRailCollapsed.value
}

const primaryNavigation = computed(() => [
  { to: `/subjects/${subjectId.value}/resources`, label: '学习资源', icon: BookOpen },
  { to: `/subjects/${subjectId.value}/questions`, label: '题库', icon: ListChecks },
  { to: `/subjects/${subjectId.value}/wrong-book`, label: '错题本', icon: CircleX },
  { to: `/subjects/${subjectId.value}/records`, label: '学习记录', icon: History },
])

const assistantNav = computed(() => ({
  to: `/subjects/${subjectId.value}/assistant`,
  label: 'AI 助教',
  icon: MessageCircle,
}))

const activeMenu = computed(() => {
  if (route.name === 'subject-resource-detail') return `/subjects/${subjectId.value}/resources`
  if (route.name === 'subject-set-browse') return `/subjects/${subjectId.value}/questions`
  if (route.name === 'subject-wrong-set') return `/subjects/${subjectId.value}/wrong-book`
  if (route.name === 'subject-record-set') return `/subjects/${subjectId.value}/records`
  return route.path
})

function isNavActive(target: string): boolean {
  return activeMenu.value === target || activeMenu.value.startsWith(`${target}/`)
}

async function fetchSubjectDetail(): Promise<void> {
  if (!subjectId.value || Number.isNaN(subjectId.value)) {
    subjectError.value = '学科 ID 无效'
    ElMessage.error(subjectError.value)
    return
  }

  const version = ++detailRequestVersion
  loading.value = true
  subjectError.value = ''
  try {
    const data = await getSubjectDetail(subjectId.value)
    if (version === detailRequestVersion) {
      subject.value = data
    }
  } catch (error: any) {
    if (version === detailRequestVersion) {
      subjectError.value = error?.message || '获取学科详情失败'
      ElMessage.error(subjectError.value)
      subject.value = null
    }
  } finally {
    if (version === detailRequestVersion) {
      loading.value = false
    }
  }
}

watch(
  () => route.params.subjectId,
  (newId) => {
    if (newId) void fetchSubjectDetail()
  },
  { immediate: true },
)

// ---- 底部用户菜单 ----
const userMenuOpen = ref(false)
const userMenuRef = ref<HTMLElement | null>(null)
const avatarLoadFailed = ref(false)

watch(
  () => userStore.userInfo?.avatar,
  () => {
    avatarLoadFailed.value = false
  },
)

function onDocClick(e: MouseEvent): void {
  if (userMenuOpen.value && userMenuRef.value && !userMenuRef.value.contains(e.target as Node)) {
    userMenuOpen.value = false
  }
}

function onDocKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape' && userMenuOpen.value) {
    userMenuOpen.value = false
  }
}

onMounted(() => {
  document.addEventListener('click', onDocClick)
  document.addEventListener('keydown', onDocKeydown)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick)
  document.removeEventListener('keydown', onDocKeydown)
})

async function handleLogout(): Promise<void> {
  userMenuOpen.value = false
  await userStore.logout()
  void router.push('/')
}
</script>

<template>
  <div
    class="course-workspace"
    data-testid="subject-workspace"
    :class="{ 'is-rail': isRailCollapsed, 'is-ai-active': isAssistantRoute }"
    :data-sidebar-state="isRailCollapsed ? 'rail' : 'expanded'"
  >
    <aside class="course-sidebar" aria-label="课程导航">
      <div class="sb-head">
        <RouterLink
          to="/subjects"
          class="sb-back"
          data-tip="返回学科中心"
          aria-label="返回学科中心"
        >
          <span class="sb-back-icon" aria-hidden="true">
            <ArrowLeft class="icon-arrow" :size="18" :stroke-width="1.85" />
            <House class="icon-home" :size="19" :stroke-width="1.85" />
          </span>
          <span class="sb-text">学科中心</span>
        </RouterLink>

        <p v-if="subject" class="sb-course-title" :title="subject.name">{{ subject.name }}</p>
        <p v-else-if="loading" class="sb-course-title is-muted" role="status">加载课程…</p>
        <p v-else class="sb-course-title is-muted">课程工作区</p>
      </div>

      <nav class="sb-nav" aria-label="课程功能">
        <RouterLink
          v-for="item in primaryNavigation"
          :key="item.to"
          :to="item.to"
          class="sb-link"
          :class="{ 'is-active': isNavActive(item.to) }"
          :aria-current="isNavActive(item.to) ? 'page' : undefined"
          :aria-label="item.label"
          :data-tip="item.label"
        >
          <component :is="item.icon" :size="19" :stroke-width="1.7" aria-hidden="true" />
          <span class="sb-text">{{ item.label }}</span>
        </RouterLink>

        <div class="sb-divider" aria-hidden="true" />

        <RouterLink
          :to="assistantNav.to"
          class="sb-link"
          :class="{ 'is-active': isNavActive(assistantNav.to) }"
          :aria-current="isNavActive(assistantNav.to) ? 'page' : undefined"
          :aria-label="assistantNav.label"
          :data-tip="assistantNav.label"
        >
          <component :is="assistantNav.icon" :size="19" :stroke-width="1.7" aria-hidden="true" />
          <span class="sb-text">{{ assistantNav.label }}</span>
        </RouterLink>
      </nav>

      <div class="sb-foot">
        <div ref="userMenuRef" class="sb-user-wrap">
          <button
            type="button"
            class="sb-user"
            aria-haspopup="menu"
            :aria-expanded="userMenuOpen"
            :aria-label="`${userStore.displayName} · 账户菜单`"
            :data-tip="`${userStore.displayName} · 账户菜单`"
            @click="userMenuOpen = !userMenuOpen"
          >
            <AuthenticatedImage
              v-if="userStore.userInfo?.avatar && !avatarLoadFailed"
              :src="userStore.userInfo.avatar"
              alt=""
              class="avatar-img"
              @error="avatarLoadFailed = true"
            />
            <span v-else class="avatar-dot" aria-hidden="true">
              {{ userStore.displayName.slice(0, 1) || '学' }}
            </span>
            <span class="sb-user-name">{{ userStore.displayName }}</span>
          </button>

          <Transition name="sb-pop">
            <div v-if="userMenuOpen" class="sb-user-popover" role="menu" aria-label="账号快捷菜单">
              <div class="sb-pop-head">
                <p class="sb-pop-nick">{{ userStore.displayName }}</p>
                <p v-if="userStore.userInfo?.username" class="sb-pop-user">
                  @{{ userStore.userInfo.username }}
                </p>
              </div>
              <RouterLink class="sb-pop-item" role="menuitem" to="/study/dashboard" @click="userMenuOpen = false">
                <LayoutDashboard :size="15" :stroke-width="1.75" aria-hidden="true" />
                学习总览
              </RouterLink>
              <RouterLink class="sb-pop-item" role="menuitem" to="/settings/profile" @click="userMenuOpen = false">
                <Settings :size="15" :stroke-width="1.75" aria-hidden="true" />
                个人设置
              </RouterLink>
              <RouterLink
                v-if="userStore.isAdmin"
                class="sb-pop-item"
                role="menuitem"
                to="/admin"
                @click="userMenuOpen = false"
              >
                <LayoutDashboard :size="15" :stroke-width="1.75" aria-hidden="true" />
                管理后台
              </RouterLink>
              <div class="sb-pop-sep" role="separator" />
              <button type="button" class="sb-pop-item is-danger" role="menuitem" @click="handleLogout">
                <LogOut :size="15" :stroke-width="1.75" aria-hidden="true" />
                退出登录
              </button>
            </div>
          </Transition>
        </div>

        <div class="sb-foot-actions">
          <button
            type="button"
            class="quiet-icon-btn"
            :aria-label="preferences.effectiveDark ? '切换到日间模式' : '切换到夜间模式'"
            :data-tip="preferences.effectiveDark ? '切换到日间模式' : '切换到夜间模式'"
            @click="preferences.toggleDark()"
          >
            <Sun v-if="preferences.effectiveDark" :size="17" :stroke-width="1.75" aria-hidden="true" />
            <Moon v-else :size="17" :stroke-width="1.75" aria-hidden="true" />
          </button>

          <button
            type="button"
            class="quiet-icon-btn sb-rail-toggle"
            :title="isRailCollapsed ? '展开课程导航' : '收起课程导航'"
            :aria-label="isRailCollapsed ? '展开课程导航' : '收起课程导航'"
            :data-tip="isRailCollapsed ? '展开课程导航' : '收起课程导航'"
            :aria-expanded="!isRailCollapsed"
            @click="toggleRail"
          >
            <PanelLeftOpen v-if="isRailCollapsed" :size="17" :stroke-width="1.75" aria-hidden="true" />
            <PanelLeftClose v-else :size="17" :stroke-width="1.75" aria-hidden="true" />
          </button>
        </div>
      </div>
    </aside>

    <main class="course-main">
      <div v-if="isFlushMainRoute" class="course-main-flush">
        <router-view />
      </div>

      <div v-else class="course-main-scroll">
        <div class="course-main-inner">
          <div v-if="subjectError" class="learning-error" role="alert">
            <span>{{ subjectError }}</span>
            <button type="button" class="learning-button is-outline" @click="fetchSubjectDetail">
              重新加载
            </button>
          </div>
          <router-view />
        </div>
      </div>
    </main>
  </div>
</template>

<style scoped>
.course-workspace {
  /* 与全站方案 C 精雕版 100% 同源三层物理明度阶梯 */
  --cw-canvas: var(--bg-page);
  --cw-sidebar: var(--bg-tray);
  --cw-rail: var(--bg-tray);
  --cw-card: var(--bg-surface);
  --cw-sunken: var(--surface-raised);
  --cw-nav-hover: var(--surface-hover);
  --cw-nav-active: var(--bg-surface);
  --cw-border: var(--border-200);
  --cw-border-hover: var(--ring-hover);
  --cw-border-soft: var(--border-100);
  --cw-text-muted: var(--text-500);

  --cw-card-shadow: var(--shadow-card);
  --cw-card-shadow-hover: var(--shadow-lift);
  --cw-control-shadow: var(--btn-outline-shadow);
  --cw-pop-shadow: var(--shadow-float);
  --cw-rail-ease: cubic-bezier(0.22, 1, 0.36, 1);

  width: 100%;
  height: 100svh;
  display: flex;
  overflow: hidden;
  background: var(--cw-canvas);
  color: var(--text-900);
}

.course-workspace :deep(:is(a, button, select):focus-visible) {
  outline: 2px solid var(--text-900);
  outline-offset: 2px;
}

.course-workspace :deep(:is(input, textarea):focus),
.course-workspace :deep(:is(input, textarea):focus-visible) {
  outline: none;
  box-shadow: none;
}

.course-workspace :deep(::selection) {
  background: var(--cw-nav-active);
  color: var(--text-900);
}

/* ==================== 左侧课程专属侧边栏 ==================== */
.course-sidebar {
  --sb-w: clamp(220px, 16vw, 250px);
  width: var(--sb-w);
  flex: 0 0 var(--sb-w);
  height: 100%;
  background: var(--cw-sidebar);
  border-right: 1px solid var(--cw-border-soft);
  padding: 16px 12px 14px;
  display: flex;
  flex-direction: column;
  position: relative;
  z-index: 30;
  transition:
    width 260ms var(--cw-rail-ease),
    flex-basis 260ms var(--cw-rail-ease),
    padding 260ms var(--cw-rail-ease),
    background-color 220ms ease,
    border-color 220ms ease;
}

.course-workspace.is-rail .course-sidebar {
  width: 56px;
  flex-basis: 56px;
  padding: 14px 9px 14px;
  background: var(--cw-rail);
}

.sb-head {
  padding: 0 0 11px;
  margin-bottom: 10px;
  border-bottom: 1px solid var(--cw-border-soft);
  display: flex;
  flex-direction: column;
  gap: 6px;
  transition:
    padding 260ms var(--cw-rail-ease),
    margin 260ms var(--cw-rail-ease),
    gap 260ms var(--cw-rail-ease),
    border-color 200ms ease;
}

.course-workspace.is-rail .sb-head {
  padding: 0 0 8px;
  margin-bottom: 8px;
  gap: 0;
  border-bottom-color: transparent;
}

.sb-back {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  min-width: 38px;
  height: 36px;
  padding: 0 9.5px;
  margin-left: 0;
  border-radius: 9px;
  font-size: 13px;
  font-weight: 500;
  color: var(--cw-text-muted);
  text-decoration: none;
  white-space: nowrap;
  transition:
    background-color 150ms ease,
    color 150ms ease,
    height 240ms var(--cw-rail-ease),
    padding 240ms var(--cw-rail-ease),
    gap 240ms var(--cw-rail-ease),
    border-radius 240ms var(--cw-rail-ease);
}

.sb-back:hover {
  background: var(--cw-nav-hover);
  color: var(--text-900);
}

.sb-back-icon {
  position: relative;
  width: 19px;
  height: 19px;
  flex-shrink: 0;
  display: inline-grid;
  place-items: center;
}

.sb-back-icon svg {
  grid-area: 1 / 1;
  transition: opacity 180ms ease, transform 220ms var(--cw-rail-ease);
}

.sb-back .icon-arrow {
  opacity: 1;
  transform: scale(1);
}

.sb-back .icon-home {
  opacity: 0;
  transform: scale(0.85);
}

.course-workspace.is-rail .sb-back {
  width: 100%;
  height: 38px;
  padding: 0 9.5px;
  gap: 0;
  border-radius: 10px;
  color: var(--text-900);
}

.course-workspace.is-rail .sb-back .icon-arrow {
  opacity: 0;
  transform: scale(0.85);
}

.course-workspace.is-rail .sb-back .icon-home {
  opacity: 1;
  transform: scale(1);
}

.sb-course-title {
  margin: 0;
  padding: 0 8px;
  max-height: 28px;
  max-width: 220px;
  opacity: 1;
  font-family: var(--font-display);
  font-size: 18.5px;
  font-weight: 700;
  line-height: 28px;
  letter-spacing: -0.01em;
  color: var(--text-900);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition:
    max-height 240ms var(--cw-rail-ease),
    max-width 240ms var(--cw-rail-ease),
    opacity 160ms ease,
    padding 240ms var(--cw-rail-ease);
}

.sb-course-title.is-muted {
  color: var(--cw-text-muted);
  font-weight: 500;
  font-size: 15px;
}

.course-workspace.is-rail .sb-course-title {
  max-height: 0;
  max-width: 0;
  padding-inline: 0;
  opacity: 0;
  pointer-events: none;
}

.sb-text,
.sb-user-name {
  display: inline-block;
  max-width: 160px;
  opacity: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  transition:
    max-width 240ms var(--cw-rail-ease),
    opacity 160ms ease,
    transform 220ms var(--cw-rail-ease);
}

.course-workspace.is-rail .sb-text,
.course-workspace.is-rail .sb-user-name {
  max-width: 0;
  opacity: 0;
  transform: translateX(-4px);
  pointer-events: none;
}

.sb-nav {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
  overflow: visible;
  scrollbar-width: none;
  transition: gap 240ms var(--cw-rail-ease);
}

.sb-nav::-webkit-scrollbar {
  display: none;
}

.course-workspace.is-rail .sb-nav {
  gap: 8px;
}

.sb-link {
  position: relative;
  width: 100%;
  min-width: 38px;
  height: 40px;
  padding: 0 9.5px;
  border-radius: 9px;
  display: flex;
  align-items: center;
  gap: 11px;
  font-size: 14.5px;
  font-weight: 500;
  color: var(--cw-text-muted);
  text-decoration: none;
  white-space: nowrap;
  transition:
    background-color 150ms ease,
    color 150ms ease,
    height 240ms var(--cw-rail-ease),
    padding 240ms var(--cw-rail-ease),
    gap 240ms var(--cw-rail-ease),
    border-radius 240ms var(--cw-rail-ease);
}

.sb-link svg { flex-shrink: 0; }

.sb-link:hover {
  background: var(--cw-nav-hover);
  color: var(--text-900);
}

.sb-link.is-active {
  background: var(--cw-nav-active);
  color: var(--text-900);
  font-weight: 600;
  box-shadow: var(--shadow-pill);
}

.sb-link.is-active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 8px;
  bottom: 8px;
  width: 2.5px;
  border-radius: 0 3px 3px 0;
  background: var(--jade-600);
  box-shadow: 0 0 8px var(--jade-glow);
}

.course-workspace.is-rail .sb-link {
  width: 100%;
  height: 38px;
  padding: 0 9.5px;
  gap: 0;
  border-radius: 10px;
}

.course-workspace.is-rail .sb-link.is-active::before {
  top: 9px;
  bottom: 9px;
}

.sb-divider {
  height: 1px;
  background: var(--cw-border-soft);
  margin: 10px 8px;
  flex-shrink: 0;
  transition: margin 240ms var(--cw-rail-ease), width 240ms var(--cw-rail-ease);
}

.course-workspace.is-rail .sb-divider {
  width: 22px;
  margin: 4px auto;
}

/* ==================== 底部账户与工具区 ==================== */
.sb-foot {
  flex-shrink: 0;
  padding-top: 14px;
  margin-top: 8px;
  border-top: 1px solid var(--cw-border-soft);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  transition:
    padding 240ms var(--cw-rail-ease),
    gap 240ms var(--cw-rail-ease),
    border-color 200ms ease;
}

.course-workspace.is-rail .sb-foot {
  flex-direction: column-reverse;
  gap: 10px;
  padding-top: 10px;
  border-top-color: transparent;
}

.sb-user-wrap {
  position: relative;
  min-width: 0;
}

.sb-user {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  height: 36px;
  max-width: 100%;
  padding: 0 10px 0 4px;
  border: 0;
  border-radius: 999px;
  background: transparent;
  color: var(--text-900);
  font-size: 13.5px;
  font-weight: 500;
  cursor: pointer;
  transition:
    background-color 150ms ease,
    padding 240ms var(--cw-rail-ease),
    gap 240ms var(--cw-rail-ease);
}

.sb-user:hover { background: var(--cw-sunken); }

.course-workspace.is-rail .sb-user {
  width: 36px;
  height: 36px;
  padding: 0 4px;
  gap: 0;
}

.avatar-dot,
.avatar-img {
  width: 28px;
  height: 28px;
  border-radius: 999px;
  flex-shrink: 0;
}

.avatar-dot {
  background: #27272A;
  color: #FFFFFF;
  font-size: 12px;
  font-weight: 700;
  display: grid;
  place-items: center;
}

html.dark .avatar-dot {
  background: #32323A;
  color: #F4F4F5;
}

.avatar-img { object-fit: cover; }

.sb-user-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sb-user-popover {
  position: absolute;
  left: 0;
  bottom: calc(100% + 10px);
  min-width: 204px;
  padding: 6px;
  border-radius: 12px;
  border: 1px solid var(--cw-border);
  background: var(--cw-card);
  box-shadow: var(--cw-pop-shadow);
  z-index: 90;
}

.sb-pop-head {
  padding: 8px 10px 10px;
  border-bottom: 1px solid var(--cw-border-soft);
  margin-bottom: 4px;
}

.sb-pop-nick {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-900);
}

.sb-pop-user {
  margin: 2px 0 0;
  font-family: var(--font-mono);
  font-size: 12px;
  color: var(--cw-text-muted);
}

.sb-pop-item {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 8px 10px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--text-700);
  font-size: 13.5px;
  text-decoration: none;
  text-align: left;
  cursor: pointer;
  transition: background-color 140ms ease, color 140ms ease;
}

.sb-pop-item:hover {
  background: var(--cw-nav-hover);
  color: var(--text-900);
}

.sb-pop-item.is-danger { color: var(--danger-600); }
.sb-pop-item.is-danger:hover { background: var(--danger-50); color: var(--danger-600); }

.sb-pop-sep {
  height: 1px;
  background: var(--cw-border-soft);
  margin: 4px 0;
}

.sb-pop-enter-active,
.sb-pop-leave-active {
  transition: opacity 150ms ease, transform 150ms var(--cw-rail-ease);
}

.sb-pop-enter-from,
.sb-pop-leave-to {
  opacity: 0;
  transform: translateY(6px);
}

.sb-foot-actions {
  display: flex;
  align-items: center;
  gap: 2px;
}

.course-workspace.is-rail .sb-foot-actions {
  flex-direction: column-reverse;
  gap: 6px;
}

.quiet-icon-btn {
  width: 34px;
  height: 34px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  display: grid;
  place-items: center;
  color: var(--cw-text-muted);
  cursor: pointer;
  transition: background-color 150ms ease, color 150ms ease;
}

.quiet-icon-btn:hover {
  background: var(--cw-nav-hover);
  color: var(--text-900);
}

/* Icon Rail 悬浮 Tooltip */
.course-workspace.is-rail [data-tip] {
  position: relative;
}

.course-workspace.is-rail [data-tip]::after {
  content: attr(data-tip);
  position: absolute;
  left: calc(100% + 10px);
  top: 50%;
  transform: translateY(-50%) translateX(-4px);
  padding: 6px 10px;
  border-radius: 7px;
  background: #18181B;
  color: #FAFAFA;
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
  pointer-events: none;
  opacity: 0;
  z-index: 80;
  box-shadow: 0 8px 22px rgba(0, 0, 0, 0.22);
  transition: opacity 130ms ease, transform 140ms var(--cw-rail-ease);
}

html.dark .course-workspace.is-rail [data-tip]::after {
  background: #F4F4F5;
  color: #18181B;
}

.course-workspace.is-rail [data-tip]:hover::after,
.course-workspace.is-rail [data-tip]:focus-visible::after {
  opacity: 1;
  transform: translateY(-50%) translateX(0);
}

/* ==================== 右侧主视区 ==================== */
.course-main {
  flex: 1 1 auto;
  min-width: 0;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--cw-canvas);
}

.course-workspace.is-ai-active .course-main {
  background: var(--cw-canvas);
}

.course-main-flush {
  flex: 1 1 auto;
  min-height: 0;
  width: 100%;
  height: 100%;
  display: flex;
  overflow: hidden;
}

.course-main-scroll {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding: 24px clamp(32px, 3.8vw, 58px) clamp(48px, 5.5vh, 68px);
}

.course-main-inner {
  width: 100%;
  max-width: 1640px;
  margin-inline: auto;
}

/* 让嵌套详情子视图（资源阅读、套题浏览、套题错题/记录）在课程工作区内自动承接独立浮动卡片质感 */
.course-main-inner :deep(:is(.resource-document, .resource-block, .question-list, .toolbar-card, .learning-panel)) {
  border: 1px solid var(--cw-border);
  border-radius: 16px;
  background: var(--cw-card);
  box-shadow: var(--cw-card-shadow);
}

.course-main-inner :deep(.resource-document) {
  padding: clamp(22px, 2vw, 30px);
}

.course-main-inner :deep(.resource-block) {
  margin-top: 16px;
  padding-inline: clamp(20px, 2vw, 28px);
}

.course-main-inner :deep(.question-list) {
  padding-inline: clamp(20px, 2vw, 28px);
}

@media (max-width: 880px) {
  .course-sidebar { --sb-w: 196px; padding: 18px 12px 14px; }
  .course-main-scroll { padding: 20px 18px 36px; }
}

@media (prefers-reduced-motion: reduce) {
  .course-sidebar,
  .sb-head,
  .sb-course-title,
  .sb-nav,
  .sb-link,
  .sb-back,
  .sb-back-icon svg,
  .sb-text,
  .sb-user-name,
  .sb-divider,
  .sb-foot,
  .sb-user,
  .quiet-icon-btn,
  .sb-pop-enter-active,
  .sb-pop-leave-active {
    transition: none !important;
  }
}
</style>
