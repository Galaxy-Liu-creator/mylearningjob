<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Camera, KeyRound, LogOut, UserRound } from 'lucide-vue-next'
import * as userApi from '@/api/user'
import AppButton from '@/components/AppButton.vue'
import { useUserStore } from '@/stores/user'
import { ApiError } from '@/utils/request'

const router = useRouter()
const userStore = useUserStore()

const user = computed(() => userStore.userInfo)

/* ---------- 头像 ---------- */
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

/* ---------- 资料 ---------- */
const profileForm = reactive({
  nickname: user.value?.nickname ?? '',
  email: user.value?.email ?? '',
})
const profileSaving = ref(false)

async function saveProfile() {
  profileSaving.value = true
  try {
    const updated = await userApi.updateMe({
      nickname: profileForm.nickname.trim() || undefined,
      email: profileForm.email.trim() || undefined,
    })
    userStore.setUser(updated)
    ElMessage.success('资料已保存')
  } catch {
    // 拦截器已 Toast
  } finally {
    profileSaving.value = false
  }
}

/* ---------- 密码 ---------- */
const passwordForm = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const passwordError = ref('')
const passwordSaving = ref(false)

async function changePassword() {
  passwordError.value = ''
  if (!passwordForm.oldPassword) {
    passwordError.value = '请输入当前密码'
    return
  }
  if (passwordForm.newPassword.length < 6 || passwordForm.newPassword.length > 32) {
    passwordError.value = '新密码长度需为 6-32 位'
    return
  }
  if (passwordForm.newPassword !== passwordForm.confirm) {
    passwordError.value = '两次输入的新密码不一致'
    return
  }
  passwordSaving.value = true
  try {
    await userApi.changePassword({
      oldPassword: passwordForm.oldPassword,
      newPassword: passwordForm.newPassword,
    })
    ElMessage.success('密码已修改，下次登录请使用新密码')
    passwordForm.oldPassword = ''
    passwordForm.newPassword = ''
    passwordForm.confirm = ''
  } catch (error) {
    if (error instanceof ApiError && error.code === 40000) {
      passwordError.value = '当前密码不正确'
    }
  } finally {
    passwordSaving.value = false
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
      <p class="page-sub">维护您的学术身份。</p>
    </header>

    <!-- 账号卡 -->
    <section class="profile-card account-card" aria-label="账号信息">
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
      <div class="account-info">
        <p class="account-name font-display">{{ userStore.displayName }}</p>
        <p class="account-meta font-mono">@{{ user?.username }}</p>
        <p class="account-meta">
          {{ user?.role === 'ROLE_ADMIN' ? '管理员' : '学员' }} · 加入于 {{ user?.createdAt }}
        </p>
      </div>
      <button type="button" class="logout-link" @click="handleLogout">
        <LogOut :size="15" :stroke-width="1.75" aria-hidden="true" /> 退出登录
      </button>
    </section>

    <div class="form-grid">
      <!-- 资料表单 -->
      <section class="profile-card" aria-label="基本资料">
        <h2 class="card-heading">
          <UserRound :size="17" :stroke-width="1.75" aria-hidden="true" /> 基本资料
        </h2>
        <form novalidate @submit.prevent="saveProfile">
          <div class="ea-field">
            <label class="ea-label" for="profile-nickname">昵称</label>
            <input id="profile-nickname" v-model="profileForm.nickname" class="ea-input" type="text" />
          </div>
          <div class="ea-field">
            <label class="ea-label" for="profile-email">邮箱</label>
            <input id="profile-email" v-model="profileForm.email" class="ea-input" type="email" />
          </div>
          <AppButton type="submit" :loading="profileSaving">保存资料</AppButton>
        </form>
      </section>

      <!-- 密码表单 -->
      <section class="profile-card" aria-label="修改密码">
        <h2 class="card-heading">
          <KeyRound :size="17" :stroke-width="1.75" aria-hidden="true" /> 修改密码
        </h2>
        <p v-if="passwordError" class="ea-error-text" role="alert">{{ passwordError }}</p>
        <form novalidate @submit.prevent="changePassword">
          <div class="ea-field">
            <label class="ea-label" for="pwd-old">当前密码</label>
            <input id="pwd-old" v-model="passwordForm.oldPassword" class="ea-input" type="password" autocomplete="current-password" />
          </div>
          <div class="ea-field">
            <label class="ea-label" for="pwd-new">新密码</label>
            <input id="pwd-new" v-model="passwordForm.newPassword" class="ea-input" type="password" autocomplete="new-password" placeholder="6-32 位" />
          </div>
          <div class="ea-field">
            <label class="ea-label" for="pwd-confirm">确认新密码</label>
            <input id="pwd-confirm" v-model="passwordForm.confirm" class="ea-input" type="password" autocomplete="new-password" />
          </div>
          <AppButton type="submit" variant="secondary" :loading="passwordSaving">更新密码</AppButton>
        </form>
      </section>
    </div>
  </div>
</template>

<style scoped>
.profile-page { max-width: 880px; }

.page-head { margin-bottom: 24px; }
.page-title { font-size: 28px; font-weight: 900; }
.page-sub { margin-top: 6px; font-size: 14px; color: var(--text-500); }

.profile-card {
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  padding: 24px;
}

/* ---------- 账号卡 ---------- */
.account-card {
  display: flex;
  align-items: center;
  gap: 20px;
  margin-bottom: 24px;
}

.avatar-wrap {
  position: relative;
  flex-shrink: 0;
}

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

.account-info { flex: 1; min-width: 0; }

.account-name {
  font-size: 22px;
  font-weight: 700;
  color: var(--text-900);
}

.account-meta {
  margin-top: 4px;
  font-size: 13px;
  color: var(--text-500);
}

.logout-link {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-500);
  padding: 8px 12px;
  border-radius: var(--radius-sm);
  transition: all var(--dur-fast) var(--ease-out);
}

.logout-link:hover {
  color: var(--danger-600);
  background: #FBF0EF;
}

/* ---------- 表单区 ---------- */
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 24px;
}

.card-heading {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  font-weight: 700;
  margin-bottom: 20px;
  color: var(--text-900);
}

@media (max-width: 768px) {
  .form-grid { grid-template-columns: 1fr; }
  .account-card { flex-direction: column; text-align: center; }
}
</style>
