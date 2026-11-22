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
  PanelLeft,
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
          <ArrowLeft class="icon-arrow" :size="16" :stroke-width="1.85" aria-hidden="true" />
          <House class="icon-home" :size="19" :stroke-width="1.85" aria-hidden="true" />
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
            class="quiet-icon-btn sb-rail-collapse"
            title="收起课程导航"
            aria-label="收起课程导航"
            @click="toggleRail"
          >
            <PanelLeft :size="17" :stroke-width="1.75" aria-hidden="true" />
          </button>
        </div>
      </div>
    </aside>

    <main class="course-main">
      <div v-if="isAssistantRoute" class="course-main-flush">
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
  --cw-canvas: #FFFFFF;
  --cw-sidebar: #FFFFFF;
  --cw-rail: #FFFFFF;
  --cw-card: #FFFFFF;
  --cw-sunken: #F4F4F5;
  --cw-nav-hover: #F5F5F7;
  --cw-nav-active: #EFEFF2;
  --cw-border: #E8E8EC;
  --cw-border-hover: #D4D4D8;
  --cw-border-soft: #EFEFF2;
  --cw-text-muted: #52525B;

  /* 覆盖工作区内的中性令牌，彻底去除绿色偏色 */
  --bg-page: #FFFFFF;
  --bg-surface: #FFFFFF;
  --surface-sunken: #F4F4F5;
  --border-200: #E8E8EC;
  --border-100: #EFEFF2;
  --text-900: #18181B;
  --text-700: #3F3F46;
  --text-500: #52525B;

  --cw-card-shadow:
    0 1px 2px rgba(0, 0, 0, 0.04),
    0 6px 18px -2px rgba(0, 0, 0, 0.08),
    0 14px 34px -6px rgba(0, 0, 0, 0.065);
  --cw-card-shadow-hover:
    0 2px 6px rgba(0, 0, 0, 0.055),
    0 12px 28px -4px rgba(0, 0, 0, 0.12),
    0 24px 48px -8px rgba(0, 0, 0, 0.09);
  --cw-control-shadow:
    0 1px 2px rgba(0, 0, 0, 0.035),
    0 2px 6px rgba(0, 0, 0, 0.03);
  --cw-pop-shadow:
    0 16px 40px -10px rgba(0, 0, 0, 0.16),
    0 2px 8px rgba(0, 0, 0, 0.06);
  --cw-rail-ease: cubic-bezier(0.22, 1, 0.36, 1);

  width: 100%;
  height: 100svh;
  display: flex;
  overflow: hidden;
  background: var(--cw-canvas);
  color: var(--text-900);
}

html.dark .course-workspace {
  --cw-canvas: #171719;
  --cw-sidebar: #171719;
  --cw-rail: #171719;
  --cw-card: #202024;
  --cw-sunken: #27272C;
  --cw-nav-hover: #222227;
  --cw-nav-active: #2A2A31;
  --cw-border: #2F2F36;
  --cw-border-hover: #45454F;
  --cw-border-soft: #25252B;
  --cw-text-muted: #A1A1AA;

  --bg-page: #171719;
  --bg-surface: #202024;
  --surface-sunken: #27272C;
  --border-200: #2F2F36;
  --border-100: #25252B;
  --text-900: #F4F4F5;
  --text-700: #D4D4D8;
  --text-500: #A1A1AA;

  --cw-card-shadow:
    0 2px 6px rgba(0, 0, 0, 0.36),
    0 12px 28px -4px rgba(0, 0, 0, 0.52),
    inset 0 1px 0 rgba(255, 255, 255, 0.05);
  --cw-card-shadow-hover:
    0 4px 12px rgba(0, 0, 0, 0.44),
    0 20px 42px -6px rgba(0, 0, 0, 0.66),
    inset 0 1px 0 rgba(255, 255, 255, 0.08);
  --cw-control-shadow: 0 1px 3px rgba(0, 0, 0, 0.3);
  --cw-pop-shadow: 0 22px 48px -10px rgba(0, 0, 0, 0.72);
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
  padding: 20px 16px 16px;
  display: flex;
  flex-direction: column;
  position: relative;
  z-index: 30;
  transition:
    width 280ms var(--cw-rail-ease),
    flex-basis 280ms var(--cw-rail-ease),
    padding 280ms var(--cw-rail-ease),
    background-color 280ms ease,
    border-color 280ms ease;
}

.course-workspace.is-rail .course-sidebar {
  width: 56px;
  flex-basis: 56px;
  padding: 10px 8px 14px;
  background: var(--cw-rail);
}

.sb-head {
  padding: 0 4px 11px;
  margin-bottom: 12px;
  border-bottom: 1px solid var(--cw-border-soft);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.course-workspace.is-rail .sb-head {
  padding: 0 0 10px;
  margin-bottom: 10px;
  gap: 0;
  align-items: center;
  border-bottom-color: transparent;
}

.sb-back {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 28px;
  padding: 0 8px;
  margin-left: -8px;
  border-radius: 7px;
  font-size: 13px;
  font-weight: 500;
  color: var(--cw-text-muted);
  text-decoration: none;
  width: fit-content;
  transition: background-color 150ms ease, color 150ms ease;
}

.sb-back:hover {
  background: var(--cw-nav-hover);
  color: var(--text-900);
}

.sb-back svg { flex-shrink: 0; }
.sb-back .icon-home { display: none; }

.course-workspace.is-rail .sb-back {
  width: 38px;
  height: 36px;
  margin-left: 0;
  padding: 0;
  justify-content: center;
  border-radius: 10px;
  color: var(--text-900);
}

.course-workspace.is-rail .sb-back .icon-arrow { display: none; }
.course-workspace.is-rail .sb-back .icon-home { display: block; }

.sb-course-title {
  margin: 0;
  font-family: var(--font-display);
  font-size: 19px;
  font-weight: 700;
  line-height: 1.35;
  letter-spacing: -0.01em;
  color: var(--text-900);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sb-course-title.is-muted {
  color: var(--cw-text-muted);
  font-weight: 500;
  font-size: 15px;
}

.course-workspace.is-rail .sb-course-title,
.course-workspace.is-rail .sb-text,
.course-workspace.is-rail .sb-user-name,
.course-workspace.is-rail .sb-rail-collapse {
  display: none;
}

.sb-nav {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
  overflow-y: auto;
  overflow-x: visible;
}

.course-workspace.is-rail .sb-nav {
  align-items: center;
  gap: 8px;
}

.sb-link {
  height: 42px;
  padding: 0 12px;
  border-radius: 9px;
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 14.5px;
  font-weight: 500;
  color: var(--cw-text-muted);
  text-decoration: none;
  white-space: nowrap;
  transition:
    background-color 150ms ease,
    color 150ms ease,
    width 280ms var(--cw-rail-ease);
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
}

.course-workspace.is-rail .sb-link {
  width: 38px;
  height: 38px;
  padding: 0;
  justify-content: center;
  border-radius: 10px;
}

.sb-divider {
  height: 1px;
  background: var(--cw-border-soft);
  margin: 10px 8px;
  flex-shrink: 0;
}

.course-workspace.is-rail .sb-divider {
  width: 22px;
  margin: 4px 0;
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
  transition: background-color 150ms ease;
}

.sb-user:hover { background: var(--cw-sunken); }

.course-workspace.is-rail .sb-user {
  width: 36px;
  height: 36px;
  padding: 0;
  justify-content: center;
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
  .sb-link,
  .sb-back,
  .sb-user,
  .quiet-icon-btn,
  .sb-pop-enter-active,
  .sb-pop-leave-active {
    transition: none !important;
  }
}
</style>
