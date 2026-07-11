<script setup lang="ts">
import { reactive, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ArrowRight, CircleAlert, Eye, EyeOff, LoaderCircle, Moon, Sun } from 'lucide-vue-next'
import * as authApi from '@/api/auth'
import AuthAside from '@/components/AuthAside.vue'
import AuthTabs from '@/components/AuthTabs.vue'
import { useUserStore } from '@/stores/user'
import { usePreferenceStore } from '@/stores/preference'
import { ApiError } from '@/utils/request'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const preferenceStore = usePreferenceStore()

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
          <div class="auth-topbar-actions">
            <button
              type="button"
              class="auth-theme-toggle"
              :aria-label="preferenceStore.effectiveDark ? '切换到日间模式' : '切换到夜间模式'"
              @click="preferenceStore.toggleDark()"
            >
              <Sun v-if="preferenceStore.effectiveDark" :size="16" :stroke-width="1.75" />
              <Moon v-else :size="16" :stroke-width="1.75" />
            </button>
            <RouterLink to="/" class="auth-home-link">返回首页</RouterLink>
          </div>
        </div>

        <h1 class="auth-title font-display">欢迎回来</h1>
        <p class="auth-sub">输入您的账号信息，继续您的学习旅程。</p>

        <p v-if="formError" class="auth-alert" role="alert">
          <CircleAlert :size="16" :stroke-width="2" aria-hidden="true" />
          {{ formError }}
        </p>

        <form novalidate @submit.prevent="handleSubmit">
          <div class="auth-field">
            <label class="auth-label" for="login-username">邮箱 / 手机号 / 用户名</label>
            <input
              id="login-username"
              v-model="form.username"
              class="auth-input"
              type="text"
              placeholder="请输入您的账号信息"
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
                placeholder="请输入您的密码"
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

          <div class="auth-remember-forgot">
            <label class="remember-label">
              <input type="checkbox" class="visually-hidden" />
              <span class="remember-text">记住登录状态</span>
            </label>
            <a href="#" class="forgot-link">忘记密码?</a>
          </div>

          <button type="submit" class="auth-submit" :disabled="loading">
            <LoaderCircle v-if="loading" class="submit-spinner" :size="18" aria-hidden="true" />
            <span>立即登录</span>
            <ArrowRight v-if="!loading" :size="18" :stroke-width="2" aria-hidden="true" class="submit-arrow" />
          </button>
        </form>

        <div class="auth-divider">
          <span>或通过第三方登录</span>
        </div>

        <div class="social-login">
          <button type="button" class="social-btn" aria-label="微信登录" disabled>
            <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
              <path d="M8.691 2.188C3.891 2.188 0 5.476 0 9.53c0 2.212 1.17 4.203 3.002 5.55a.59.59 0 0 1 .213.665l-.39 1.48c-.019.07-.048.141-.048.213 0 .163.13.295.29.295a.326.326 0 0 0 .167-.054l1.903-1.114a.864.864 0 0 1 .717-.098 10.16 10.16 0 0 0 2.837.403c.276 0 .543-.027.811-.05-.857-2.578.157-4.972 1.932-6.446 1.703-1.415 3.882-1.98 5.853-1.838-.576-3.583-4.196-6.348-8.596-6.348zM5.785 5.991c.642 0 1.162.529 1.162 1.18a1.17 1.17 0 0 1-1.162 1.178A1.17 1.17 0 0 1 4.623 7.17c0-.651.52-1.18 1.162-1.18zm5.813 0c.642 0 1.162.529 1.162 1.18a1.17 1.17 0 0 1-1.162 1.178 1.17 1.17 0 0 1-1.162-1.178c0-.651.52-1.18 1.162-1.18zm5.34 2.867c-1.797-.052-3.746.512-5.28 1.786-1.72 1.428-2.687 3.72-1.78 6.22.942 2.453 3.666 4.229 6.884 4.229.826 0 1.622-.12 2.361-.336a.722.722 0 0 1 .598.082l1.584.926a.272.272 0 0 0 .14.047c.134 0 .24-.111.24-.248 0-.06-.023-.12-.038-.177l-.327-1.233a.582.582 0 0 1-.023-.156.49.49 0 0 1 .201-.398C23.024 18.48 24 16.82 24 14.98c0-3.21-2.931-5.837-6.656-6.088V8.89c-.135-.01-.27-.027-.407-.03zm-2.53 3.274c.535 0 .969.44.969.982a.976.976 0 0 1-.969.983.976.976 0 0 1-.969-.983c0-.542.434-.982.969-.982zm4.844 0c.535 0 .969.44.969.982a.976.976 0 0 1-.969.983.976.976 0 0 1-.969-.983c0-.542.434-.982.969-.982z"/>
            </svg>
          </button>
          <button type="button" class="social-btn" aria-label="QQ登录" disabled>
            <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
              <path d="M21.395 15.035a39.548 39.548 0 0 0-.803-2.264l-1.079-2.695c.001-.032.014-.562.014-.836C19.526 4.632 17.351 0 12 0S4.474 4.632 4.474 9.241c0 .274.013.804.014.836l-1.08 2.695a38.97 38.97 0 0 0-.802 2.264c-1.021 3.283-.69 4.643.438 4.673.617.043 1.444-.404 2.297-1.075-.174.833-.15 1.534.127 1.916.468.645 1.865 1.45 6.532 1.45s6.064-.805 6.532-1.45c.277-.382.301-1.083.127-1.916.853.671 1.68 1.118 2.297 1.075 1.128-.03 1.459-1.39.438-4.673zM8.5 14a1.5 1.5 0 1 1 0-3 1.5 1.5 0 0 1 0 3zm7 0a1.5 1.5 0 1 1 0-3 1.5 1.5 0 0 1 0 3z"/>
            </svg>
          </button>
          <button type="button" class="social-btn" aria-label="微博登录" disabled>
            <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
              <path d="M10.098 20.323c-3.977.391-7.414-1.406-7.672-4.02-.259-2.609 2.759-5.047 6.74-5.441 3.979-.394 7.413 1.404 7.671 4.018.259 2.6-2.759 5.049-6.737 5.443h-.002zm8.859-4.892c-.305-.131-.459-.245-.318-.574.436-.901.478-1.686.009-2.243-.866-1.015-3.211-.954-5.898.174 0 0-.836.353-.621-.288.416-1.278.452-2.35.009-2.973-1.022-1.439-3.794-.135-6.201 2.914-1.786 2.265-2.828 4.675-2.828 6.798 0 3.982 5.086 6.414 10.058 6.414 6.531 0 10.873-3.794 10.873-6.808 0-1.82-1.525-2.854-2.85-3.434l-.233.02zm4.095-8.199c-.861-1.018-2.156-1.427-3.432-1.218l-.293.056c-.424.089-.708.492-.634.902.076.406.48.685.902.635l.274-.061c.738-.129 1.499.116 1.993.711.492.596.613 1.394.377 2.12-.173.533.108 1.124.632 1.305a1 1 0 0 0 1.287-.676c.419-1.259.233-2.693-.821-3.774h-.285zm-3.287-4.95C17.776.571 15.363-.241 13.098.12c-.558.085-.93.542-.833 1.1.096.556.557.91 1.111.824 1.481-.237 3.033.217 4.126 1.415 1.093 1.198 1.488 2.844 1.177 4.354-.106.512.227.998.739 1.107a.958.958 0 0 0 1.096-.748c.476-2.228-.044-4.555-1.668-6.16l.029-.029z"/>
            </svg>
          </button>
        </div>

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
  background: var(--bg-surface);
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

.auth-topbar-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.auth-theme-toggle {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 50%;
  color: var(--text-500);
  transition: all var(--dur-fast) var(--ease-out);
}

.auth-theme-toggle:hover {
  color: var(--primary-600);
  background: var(--primary-50);
}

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
  background: var(--danger-50);
  border: 1px solid var(--danger-200);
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
  border-radius: 12px;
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

/* ---------- 记住密码与忘记密码 ---------- */
.auth-remember-forgot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: -8px;
  margin-bottom: 8px;
  font-size: 13px;
}

.remember-label {
  display: flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  color: var(--text-700);
}

.remember-text {
  user-select: none;
}

.forgot-link {
  color: var(--primary-600);
  font-weight: 500;
  transition: opacity var(--dur-fast);
}

.forgot-link:hover {
  opacity: 0.75;
}

/* ---------- 青绿主按钮 ---------- */
.auth-submit {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  width: 100%;
  height: 52px;
  margin-top: 24px;
  border-radius: 12px;
  background: linear-gradient(135deg, var(--ink-800) 0%, var(--primary-600) 55%, var(--primary-500) 100%);
  color: #fff;
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.08em;
  box-shadow: 0 8px 20px rgba(16, 56, 52, 0.28);
  transition: transform var(--dur-fast) var(--ease-out),
    box-shadow var(--dur-fast) var(--ease-out),
    filter var(--dur-fast) var(--ease-out);
}

.auth-submit:hover:not(:disabled) {
  transform: translateY(-1px);
  filter: brightness(1.06);
  box-shadow: 0 12px 28px rgba(16, 56, 52, 0.34);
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

/* ---------- 第三方登录分隔与按钮 ---------- */
.auth-divider {
  display: flex;
  align-items: center;
  gap: 16px;
  margin: 28px 0 20px;
  font-size: 13px;
  color: var(--text-500);
}

.auth-divider::before,
.auth-divider::after {
  content: '';
  flex: 1;
  height: 1px;
  background: var(--border-200);
}

.social-login {
  display: flex;
  justify-content: center;
  gap: 14px;
}

.social-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 48px;
  height: 48px;
  border-radius: 50%;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  color: var(--text-700);
  transition: all var(--dur-fast) var(--ease-out);
}

.social-btn svg {
  width: 22px;
  height: 22px;
}

.social-btn:hover:not(:disabled) {
  background: var(--primary-50);
  border-color: var(--primary-600);
  color: var(--primary-600);
  transform: translateY(-2px);
}

.social-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.auth-switch {
  margin-top: 24px;
  text-align: center;
  font-size: 14px;
  color: var(--text-500);
}

.auth-switch a {
  font-weight: 500;
  color: var(--primary-600);
}

@media (max-width: 768px) {
  .auth-panel { padding: 40px 20px; }
  .auth-topbar { margin-bottom: 36px; }
}
</style>
