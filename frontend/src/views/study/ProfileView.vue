<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Camera, CircleUserRound, KeyRound, Link2, LogOut, Settings2 } from 'lucide-vue-next'
import * as userApi from '@/api/user'
import { useUserStore } from '@/stores/user'
import BasicProfileSection from './profile/BasicProfileSection.vue'
import BindingSection from './profile/BindingSection.vue'
import SecuritySection from './profile/SecuritySection.vue'
import PreferenceSection from './profile/PreferenceSection.vue'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const user = computed(() => userStore.userInfo)

/* ---------- 分区导航（?tab= 同步 URL 可深链） ---------- */
const TABS = [
  { key: 'basic', label: '基本资料', icon: CircleUserRound, component: BasicProfileSection },
  { key: 'binding', label: '账号绑定', icon: Link2, component: BindingSection },
  { key: 'security', label: '安全 · 密码', icon: KeyRound, component: SecuritySection },
  { key: 'preference', label: '偏好设置', icon: Settings2, component: PreferenceSection },
] as const

type TabKey = (typeof TABS)[number]['key']

const activeTab = computed<TabKey>(() => {
  const t = route.query.tab
  return TABS.some((x) => x.key === t) ? (t as TabKey) : 'basic'
})

const activeComponent = computed(
  () => TABS.find((x) => x.key === activeTab.value)?.component ?? BasicProfileSection,
)

function switchTab(key: TabKey) {
  router.replace({ query: { ...route.query, tab: key } })
}

/* ---------- 头像（侧栏内更换） ---------- */
const avatarInput = ref<HTMLInputElement | null>(null)
const avatarUploading = ref(false)

function pickAvatar() {
  avatarInput.value?.click()
}

async function onAvatarChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (!/^image\/(jpeg|png|webp)$/.test(file.type)) {
    ElMessage.warning('仅支持 jpg / png / webp 格式')
    return
  }
  if (file.size > 2 * 1024 * 1024) {
    ElMessage.warning('头像不能超过 2MB')
    return
  }
  avatarUploading.value = true
  try {
    const { url } = await userApi.uploadAvatar(file)
    if (userStore.userInfo) {
      userStore.setUser({ ...userStore.userInfo, avatar: url })
    }
    ElMessage.success('头像已更新')
  } catch {
    // 拦截器已 Toast
  } finally {
    avatarUploading.value = false
  }
}

async function handleLogout() {
  await userStore.logout()
  router.push('/login')
}
</script>

<template>
  <div class="profile-page">
    <header class="page-head">
      <h1 class="page-title font-display">个人设置</h1>
      <p class="page-sub">维护您的学术身份与使用偏好。</p>
    </header>

    <div class="profile-shell">
      <!-- 侧栏：身份 + 分区导航 + 退出 -->
      <aside class="profile-aside" aria-label="设置分区导航">
        <div class="aside-identity">
          <div class="avatar-wrap">
            <img v-if="user?.avatar" :src="user.avatar" alt="当前头像" class="avatar-img" />
            <span v-else class="avatar-fallback" aria-hidden="true">{{ userStore.displayName.slice(0, 1) }}</span>
            <button
              type="button"
              class="avatar-edit"
              aria-label="更换头像"
              :disabled="avatarUploading"
              @click="pickAvatar"
            >
              <Camera :size="14" :stroke-width="2" />
            </button>
            <input
              ref="avatarInput"
              type="file"
              accept="image/jpeg,image/png,image/webp"
              class="visually-hidden"
              @change="onAvatarChange"
            />
          </div>
          <div class="identity-text">
            <p class="identity-name font-display">{{ userStore.displayName }}</p>
            <p class="identity-username font-mono">@{{ user?.username }}</p>
            <p class="identity-meta">
              <span class="role-badge" :class="{ 'is-admin': user?.role === 'ROLE_ADMIN' }">
                {{ user?.role === 'ROLE_ADMIN' ? '管理员' : '学员' }}
              </span>
              加入于 {{ user?.createdAt?.slice(0, 10) }}
            </p>
          </div>
        </div>

        <nav class="aside-nav" aria-label="设置分区">
          <button
            v-for="tab in TABS"
            :key="tab.key"
            type="button"
            class="aside-link"
            :class="{ 'is-active': activeTab === tab.key }"
            :aria-current="activeTab === tab.key ? 'page' : undefined"
            @click="switchTab(tab.key)"
          >
            <component :is="tab.icon" :size="17" :stroke-width="1.75" aria-hidden="true" />
            <span>{{ tab.label }}</span>
          </button>
        </nav>

        <button type="button" class="logout-link" @click="handleLogout">
          <LogOut :size="15" :stroke-width="1.75" aria-hidden="true" /> 退出登录
        </button>
      </aside>

      <!-- 右侧面板：当前分区 -->
      <main class="profile-panel">
        <component :is="activeComponent" />
      </main>
    </div>
  </div>
</template>

<style scoped>
.profile-page { max-width: 960px; }

.page-head { margin-bottom: 24px; }
.page-title { font-size: 28px; font-weight: 900; }
.page-sub { margin-top: 6px; font-size: 14px; color: var(--text-500); }

.profile-shell {
  display: grid;
  grid-template-columns: 240px 1fr;
  gap: 32px;
  align-items: start;
}

/* ---------- 侧栏 ---------- */
.profile-aside {
  display: flex;
  flex-direction: column;
  gap: 20px;
  padding: 24px 16px;
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  background: var(--bg-surface);
  position: sticky;
  top: 88px;
}

.aside-identity {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding-bottom: 20px;
  border-bottom: 1px solid var(--border-200);
}

.avatar-wrap { position: relative; }

.avatar-img,
.avatar-fallback {
  width: 72px;
  height: 72px;
  border-radius: 50%;
}

.avatar-img { object-fit: cover; }

.avatar-fallback {
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--primary-600);
  color: #fff;
  font-size: 28px;
  font-weight: 700;
  font-family: var(--font-display);
}

.avatar-edit {
  position: absolute;
  right: -2px;
  bottom: -2px;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: var(--ink-800);
  color: var(--on-dark);
  border: 2px solid var(--bg-surface);
  transition: background-color var(--dur-fast) var(--ease-out);
}

.avatar-edit:hover:not(:disabled) { background: var(--primary-600); }

.identity-name {
  margin-top: 12px;
  font-size: 18px;
  font-weight: 700;
  color: var(--text-900);
}

.identity-text { min-width: 0; }

.identity-username {
  margin-top: 2px;
  font-size: 12px;
  color: var(--text-500);
}

.identity-meta {
  margin-top: 8px;
  font-size: 12px;
  color: var(--text-500);
  display: flex;
  align-items: center;
  gap: 6px;
}

.role-badge {
  padding: 1px 8px;
  border-radius: 999px;
  background: var(--primary-100);
  color: var(--primary-600);
  font-size: 12px;
}

.role-badge.is-admin {
  background: var(--accent-100);
  color: var(--warning-600);
}

/* ---------- 分区菜单 ---------- */
.aside-nav {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.aside-link {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  color: var(--text-700);
  text-align: left;
  transition: all var(--dur-fast) var(--ease-out);
}

.aside-link:hover { background: var(--primary-50); color: var(--primary-600); }

.aside-link.is-active {
  background: var(--primary-100);
  color: var(--primary-600);
  font-weight: 600;
}

.logout-link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  margin-top: auto;
  padding: 10px 12px;
  border-top: 1px solid var(--border-200);
  font-size: 13px;
  color: var(--text-500);
  transition: color var(--dur-fast) var(--ease-out);
}

.logout-link:hover { color: var(--danger-600); }

/* ---------- 面板 ---------- */
.profile-panel {
  min-width: 0;
  padding: 24px 28px;
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  background: var(--bg-surface);
}

/* ---------- 响应式：<768px 侧栏折叠为顶部横向段控 ---------- */
@media (max-width: 768px) {
  .profile-shell { grid-template-columns: 1fr; gap: 20px; }

  .profile-aside {
    position: static;
    padding: 16px;
  }

  .aside-identity {
    flex-direction: row;
    text-align: left;
    gap: 14px;
    padding-bottom: 16px;
  }

  .identity-name { margin-top: 0; }

  .identity-meta { justify-content: flex-start; }

  .aside-nav {
    flex-direction: row;
    overflow-x: auto;
    gap: 6px;
  }

  .aside-link { white-space: nowrap; flex-shrink: 0; }

  .logout-link { margin-top: 4px; }

  .profile-panel { padding: 20px 16px; }
}
</style>
