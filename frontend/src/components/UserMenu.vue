<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { ChevronDown, LayoutDashboard, LogOut, Settings } from 'lucide-vue-next'
import AuthenticatedImage from '@/components/AuthenticatedImage.vue'
import { useUserStore } from '@/stores/user'

/** 顶栏头像下拉：昵称/@用户名 + 个人设置 + 退出登录（点外/Esc 关闭） */
const props = withDefaults(defineProps<{ logoutTo?: string }>(), { logoutTo: '/login' })

const router = useRouter()
const userStore = useUserStore()
const open = ref(false)
const rootRef = ref<HTMLElement | null>(null)
const avatarLoadFailed = ref(false)

watch(() => userStore.userInfo?.avatar, () => {
  avatarLoadFailed.value = false
})

function onDocClick(e: MouseEvent) {
  if (open.value && rootRef.value && !rootRef.value.contains(e.target as Node)) {
    open.value = false
  }
}

function onKeydown(e: KeyboardEvent) {
  if (e.key === 'Escape') open.value = false
}

onMounted(() => {
  document.addEventListener('click', onDocClick)
  document.addEventListener('keydown', onKeydown)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick)
  document.removeEventListener('keydown', onKeydown)
})

async function handleLogout() {
  open.value = false
  await userStore.logout()
  router.push(props.logoutTo)
}
</script>

<template>
  <div ref="rootRef" class="user-menu">
    <button
      type="button"
      class="user-chip"
      aria-haspopup="menu"
      :aria-expanded="open"
      @click="open = !open"
    >
      <AuthenticatedImage
        v-if="userStore.userInfo?.avatar && !avatarLoadFailed"
        :src="userStore.userInfo.avatar"
        alt=""
        class="user-avatar-img"
        @error="avatarLoadFailed = true"
      />
      <span v-else class="user-avatar" aria-hidden="true">{{ userStore.displayName.slice(0, 1) }}</span>
      <span class="user-name">{{ userStore.displayName }}</span>
      <ChevronDown :size="14" :stroke-width="2" class="chevron" :class="{ 'is-open': open }" aria-hidden="true" />
    </button>

    <Transition name="dropdown">
      <div v-if="open" class="dropdown" role="menu" aria-label="账号菜单">
        <div class="dropdown-head">
          <p class="dd-nick">{{ userStore.displayName }}</p>
          <p class="dd-username font-mono">@{{ userStore.userInfo?.username }}</p>
        </div>
        <RouterLink class="dd-item" role="menuitem" to="/settings/profile" @click="open = false">
          <Settings :size="15" :stroke-width="1.75" aria-hidden="true" />
          个人设置
        </RouterLink>
        <RouterLink
          v-if="userStore.isAdmin"
          class="dd-item"
          role="menuitem"
          to="/admin"
          @click="open = false"
        >
          <LayoutDashboard :size="15" :stroke-width="1.75" aria-hidden="true" />
          管理后台
        </RouterLink>
        <div class="dd-divider" role="separator" />
        <button type="button" class="dd-item is-danger" role="menuitem" @click="handleLogout">
          <LogOut :size="15" :stroke-width="1.75" aria-hidden="true" />
          退出登录
        </button>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.user-menu { position: relative; }

.user-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 10px 4px 4px;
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
  flex-shrink: 0;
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

.chevron {
  color: var(--text-500);
  transition: transform var(--dur-fast) var(--ease-out);
}

.chevron.is-open { transform: rotate(180deg); }

.dropdown {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  min-width: 200px;
  padding: 6px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lift);
  z-index: 30;
}

.dropdown-head {
  padding: 10px 12px;
  border-bottom: 1px solid var(--border-200);
  margin-bottom: 6px;
}

.dd-nick {
  font-size: 14px;
  font-weight: 700;
  color: var(--text-900);
}

.dd-username {
  margin-top: 2px;
  font-size: 12px;
  color: var(--text-500);
}

.dd-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  height: 36px;
  padding: 0 12px;
  border-radius: var(--radius-sm);
  font-size: 13px;
  color: var(--text-700);
  transition: background-color var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out);
}

.dd-item:hover {
  background: var(--primary-50);
  color: var(--primary-600);
}

.dd-item.is-danger { color: var(--danger-600); }

.dd-item.is-danger:hover {
  background: var(--danger-50);
  color: var(--danger-600);
}

.dd-divider {
  height: 1px;
  margin: 6px 0;
  background: var(--border-200);
}

.dropdown-enter-active,
.dropdown-leave-active {
  transition: opacity var(--dur-fast) var(--ease-out), transform var(--dur-fast) var(--ease-out);
}

.dropdown-enter-from,
.dropdown-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}
</style>
