<script setup lang="ts">
import { reactive, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ArrowRight, CircleAlert, Eye, EyeOff, LoaderCircle } from 'lucide-vue-next'
import * as authApi from '@/api/auth'
import AuthAside from '@/components/AuthAside.vue'
import AuthTabs from '@/components/AuthTabs.vue'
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
    <!-- 左：深色品牌面板（共享组件，占 50%） -->
    <AuthAside
      :quote-lines="['“学问之道无他，', '求其放心而已矣。”']"
      source="《孟子 · 告子上》"
      tone="teal"
    />

    <!-- 右：表单（占 50%） -->
    <main class="auth-panel">
      <div class="auth-form-wrap">
        <div class="auth-topbar">
          <AuthTabs active="login" />
          <RouterLink to="/" class="auth-home-link">返回首页</RouterLink>
        </div>

        <h1 class="auth-title font-display">欢迎回来</h1>
        <p class="auth-sub">输入您的账号信息，继续您的学习旅程。</p>

        <p v-if="formError" class="auth-alert" role="alert">
          <CircleAlert :size="16" :stroke-width="2" aria-hidden="true" />
          {{ formError }}
        </p>

        <form novalidate @submit.prevent="handleSubmit">
          <div class="auth-field">
            <label class="auth-label" for="login-username">用户名</label>
            <input
              id="login-username"
              v-model="form.username"
              class="auth-input"
              type="text"
              placeholder="请输入用户名"
              autocomplete="username"
              :aria-invalid="fieldErrors.username ? 'true' : 'false'"
              @blur="validateUsername"
            />
            <p v-if="fieldErrors.username" class="ea-error-text" role="alert">{{ fieldErrors.username }}</p>
          </div>

          <div class="auth-field">
            <label class="auth-label" for="login-password">登录密码</label>
            <div class="password-wrap">
              <input
                id="login-password"
                v-model="form.password"
                class="auth-input"
                :type="showPassword ? 'text' : 'password'"
                placeholder="请输入密码"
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

          <button type="submit" class="auth-submit" :disabled="loading">
            <LoaderCircle v-if="loading" class="submit-spinner" :size="18" aria-hidden="true" />
            <span>立即登录</span>
            <ArrowRight v-if="!loading" :size="18" :stroke-width="2" aria-hidden="true" class="submit-arrow" />
          </button>
        </form>

        <p class="auth-switch">
          还没有账号？
          <RouterLink to="/register">立即注册</RouterLink>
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

/* ---------- 右侧表单：与左侧品牌面板各占 50% ---------- */
.auth-panel {
  flex: 1 1 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  background:
    radial-gradient(640px 320px at 88% -60px, var(--primary-50), transparent 72%),
    var(--bg-surface);
  padding: 48px 32px;
}

.auth-form-wrap {
  width: 100%;
  max-width: 420px;
}

.auth-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 44px;
}

.auth-home-link {
  font-size: 13px;
  color: var(--text-500);
  transition: color var(--dur-fast) var(--ease-out);
}

.auth-home-link:hover { color: var(--primary-600); }

.auth-title {
  font-size: 34px;
  font-weight: 900;
  letter-spacing: 0.02em;
  margin-bottom: 10px;
}

.auth-sub {
  font-size: 14px;
  color: var(--text-500);
  margin-bottom: 32px;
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

/* ---------- 大圆角输入（参考稿风格：柔和底 + 大圆角） ---------- */
.auth-field { margin-bottom: 22px; }

.auth-label {
  display: block;
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 500;
  color: var(--text-700);
}

.auth-input {
  width: 100%;
  height: 52px;
  padding: 0 18px;
  background: var(--bg-page);
  border: 1px solid var(--border-200);
  border-radius: 14px;
  font-size: 15px;
  color: var(--text-900);
  transition: border-color var(--dur-fast) var(--ease-out),
    background-color var(--dur-fast) var(--ease-out),
    box-shadow var(--dur-fast) var(--ease-out);
}

.auth-input::placeholder { color: var(--text-500); }

.auth-input:focus {
  outline: none;
  background: var(--bg-surface);
  border-color: var(--primary-600);
  box-shadow: 0 0 0 3px var(--primary-100);
}

.auth-input[aria-invalid='true'] { border-color: var(--danger-600); }

.password-wrap { position: relative; }
.password-wrap .auth-input { padding-right: 52px; }

.password-toggle {
  position: absolute;
  right: 9px;
  top: 50%;
  transform: translateY(-50%);
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  color: var(--text-500);
}

.password-toggle:hover { color: var(--primary-600); }

/* ---------- 渐变主按钮（参考稿右侧 CTA 风格） ---------- */
.auth-submit {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  width: 100%;
  height: 52px;
  margin-top: 30px;
  border-radius: 14px;
  background: linear-gradient(135deg, var(--ink-800) 0%, var(--primary-600) 55%, var(--primary-500) 100%);
  color: #fff;
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.12em;
  box-shadow: 0 10px 24px rgba(16, 56, 52, 0.28);
  transition: transform var(--dur-fast) var(--ease-out),
    box-shadow var(--dur-fast) var(--ease-out),
    filter var(--dur-fast) var(--ease-out);
}

.auth-submit:hover:not(:disabled) {
  transform: translateY(-1px);
  filter: brightness(1.06);
  box-shadow: 0 14px 30px rgba(16, 56, 52, 0.34);
}

.auth-submit:active:not(:disabled) { transform: scale(0.985); }

.auth-submit:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

.submit-arrow {
  transition: transform var(--dur-fast) var(--ease-out);
}

.auth-submit:hover:not(:disabled) .submit-arrow { transform: translateX(4px); }

.submit-spinner { animation: auth-spin 0.9s linear infinite; }

@keyframes auth-spin {
  to { transform: rotate(360deg); }
}

.auth-switch {
  margin-top: 26px;
  text-align: center;
  font-size: 14px;
  color: var(--text-500);
}

.auth-switch a { font-weight: 500; }

@media (max-width: 768px) {
  .auth-panel { padding: 40px 20px; }
  .auth-topbar { margin-bottom: 36px; }
}
</style>
