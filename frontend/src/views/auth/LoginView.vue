<script setup lang="ts">
import { reactive, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { CircleAlert, Eye, EyeOff, GraduationCap } from 'lucide-vue-next'
import * as authApi from '@/api/auth'
import AppButton from '@/components/AppButton.vue'
import AuthAside from '@/components/AuthAside.vue'
import { useUserStore } from '@/stores/user'
import { ApiError } from '@/utils/request'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const form = reactive({ username: '', password: '' })
const fieldErrors = reactive({ username: '', password: '' })
const formError = ref('')
const showPassword = ref(false)
const loading = ref(false)

function validateUsername(): boolean {
  fieldErrors.username = form.username.trim() ? '' : '请输入用户名'
  return !fieldErrors.username
}

function validatePassword(): boolean {
  fieldErrors.password = form.password ? '' : '请输入密码'
  return !fieldErrors.password
}

async function handleSubmit() {
  formError.value = ''
  const ok = [validateUsername(), validatePassword()].every(Boolean)
  if (!ok) return

  loading.value = true
  try {
    const result = await authApi.login({
      username: form.username.trim(),
      password: form.password,
    })
    userStore.setAuth(result)

    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    if (redirect && redirect.startsWith('/')) {
      router.push(redirect)
    } else {
      router.push(result.user.role === 'ROLE_ADMIN' ? '/admin' : '/study')
    }
  } catch (error) {
    if (error instanceof ApiError) {
      formError.value =
        error.code === 40100
          ? '用户名或密码不正确，请重试。'
          : error.message || '登录失败，请稍后重试。'
    } else {
      formError.value = '网络异常，请稍后重试。'
    }
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <!-- 左：深色品牌面板（共享组件） -->
    <AuthAside
      :quote-lines="['“学问之道无他，', '求其放心而已矣。”']"
      source="《孟子 · 告子上》"
      tone="teal"
    />

    <!-- 右：表单 -->
    <main class="auth-panel">
      <div class="auth-form-wrap">
        <RouterLink to="/" class="auth-brand" aria-label="返回首页">
          <span class="brand-mark"><GraduationCap :size="20" :stroke-width="1.75" aria-hidden="true" /></span>
          <span class="brand-text font-display">精英学院</span>
        </RouterLink>

        <h1 class="auth-title font-display">欢迎回来</h1>
        <p class="auth-sub">登录以继续您的学习旅程。</p>

        <p v-if="formError" class="auth-alert" role="alert">
          <CircleAlert :size="16" :stroke-width="2" aria-hidden="true" />
          {{ formError }}
        </p>

        <form novalidate @submit.prevent="handleSubmit">
          <div class="ea-field">
            <label class="ea-label" for="login-username">用户名</label>
            <input
              id="login-username"
              v-model="form.username"
              class="ea-input"
              type="text"
              autocomplete="username"
              :aria-invalid="fieldErrors.username ? 'true' : 'false'"
              @blur="validateUsername"
            />
            <p v-if="fieldErrors.username" class="ea-error-text" role="alert">{{ fieldErrors.username }}</p>
          </div>

          <div class="ea-field">
            <label class="ea-label" for="login-password">密码</label>
            <div class="password-wrap">
              <input
                id="login-password"
                v-model="form.password"
                class="ea-input"
                :type="showPassword ? 'text' : 'password'"
                autocomplete="current-password"
                :aria-invalid="fieldErrors.password ? 'true' : 'false'"
                @blur="validatePassword"
              />
              <button
                type="button"
                class="password-toggle"
                :aria-label="showPassword ? '隐藏密码' : '显示密码'"
                @click="showPassword = !showPassword"
              >
                <EyeOff v-if="showPassword" :size="18" :stroke-width="1.75" />
                <Eye v-else :size="18" :stroke-width="1.75" />
              </button>
            </div>
            <p v-if="fieldErrors.password" class="ea-error-text" role="alert">{{ fieldErrors.password }}</p>
          </div>

          <AppButton type="submit" block :loading="loading">登 录</AppButton>
        </form>

        <p class="auth-switch">
          还没有账号？
          <RouterLink to="/register">免费注册</RouterLink>
        </p>
      </div>
    </main>
  </div>
</template>

<style scoped>
.auth-page {
  display: flex;
  min-height: 100vh;
}

/* ---------- 右侧表单 ---------- */
.auth-panel {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--bg-surface);
  padding: 48px 24px;
}

.auth-form-wrap {
  width: 100%;
  max-width: 380px;
}

.auth-brand {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 40px;
  color: var(--text-900);
}

.brand-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border-radius: 10px;
  background: var(--ink-900);
  color: var(--accent-500);
}

.brand-text {
  font-size: 18px;
  font-weight: 900;
}

.auth-title {
  font-size: 30px;
  font-weight: 900;
  margin-bottom: 8px;
}

.auth-sub {
  font-size: 14px;
  color: var(--text-500);
  margin-bottom: 28px;
}

.auth-alert {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 14px;
  margin-bottom: 20px;
  border-radius: var(--radius-sm);
  background: #FBF0EF;
  border: 1px solid #EFD2CF;
  color: var(--danger-600);
  font-size: 14px;
}

.password-wrap {
  position: relative;
}

.password-wrap .ea-input {
  padding-right: 46px;
}

.password-toggle {
  position: absolute;
  right: 6px;
  top: 50%;
  transform: translateY(-50%);
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: var(--radius-sm);
  color: var(--text-500);
}

.password-toggle:hover { color: var(--primary-600); }

.auth-switch {
  margin-top: 24px;
  text-align: center;
  font-size: 14px;
  color: var(--text-500);
}

.auth-switch a { font-weight: 500; }
</style>
