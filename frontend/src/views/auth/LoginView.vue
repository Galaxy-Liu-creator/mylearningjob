<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import {
  ArrowRight,
  CircleAlert,
  Eye,
  EyeOff,
  KeyRound,
  LoaderCircle,
  Mail,
  Moon,
  Sun,
  X,
} from 'lucide-vue-next'
import { ElMessage } from 'element-plus'
import * as authApi from '@/api/auth'
import AuthAside from '@/components/AuthAside.vue'
import AuthTabs from '@/components/AuthTabs.vue'
import PasswordStrengthMeter from '@/components/auth/PasswordStrengthMeter.vue'
import { PASSWORD_CHARACTER_RULE_TEXT, usePasswordStrength } from '@/composables/usePasswordStrength'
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
const rememberLogin = ref(false)

type ResetStep = 'email' | 'code' | 'password'

const resetDrawerOpen = ref(false)
const resetStep = ref<ResetStep>('email')
const resetLoading = ref(false)
const resetError = ref('')
const resetEmailInput = ref<HTMLInputElement | null>(null)
const resetCodeInput = ref<HTMLInputElement | null>(null)
const resetPasswordInput = ref<HTMLInputElement | null>(null)
const showResetPassword = ref(false)
const resetForm = reactive({ email: '', code: '', ticket: '', newPassword: '', confirmPassword: '' })
const resetFieldErrors = reactive({ email: '', code: '', newPassword: '', confirmPassword: '' })
const resetPasswordStrength = usePasswordStrength(
  computed(() => resetForm.newPassword),
  computed(() => [resetForm.email]),
)
const resetStepIndex = computed(() => ({ email: 1, code: 2, password: 3 })[resetStep.value])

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
    userStore.setAuth(result, rememberLogin.value)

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

function clearResetErrors() {
  resetError.value = ''
  resetFieldErrors.email = ''
  resetFieldErrors.code = ''
  resetFieldErrors.newPassword = ''
  resetFieldErrors.confirmPassword = ''
}

function openResetDrawer() {
  resetStep.value = 'email'
  resetForm.email = form.username.includes('@') ? form.username.trim() : ''
  resetForm.code = ''
  resetForm.ticket = ''
  resetForm.newPassword = ''
  resetForm.confirmPassword = ''
  showResetPassword.value = false
  clearResetErrors()
  resetDrawerOpen.value = true
  void nextTick(() => resetEmailInput.value?.focus())
}

function closeResetDrawer() {
  if (resetLoading.value) return
  resetDrawerOpen.value = false
}

function validateResetEmail(): boolean {
  const value = resetForm.email.trim()
  if (!value) resetFieldErrors.email = '请输入绑定的邮箱'
  else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)) resetFieldErrors.email = '请输入有效的邮箱地址'
  else resetFieldErrors.email = ''
  return !resetFieldErrors.email
}

async function requestResetCode() {
  resetError.value = ''
  if (!validateResetEmail()) return

  resetLoading.value = true
  try {
    await authApi.requestPasswordReset(resetForm.email.trim())
    resetStep.value = 'code'
    void nextTick(() => resetCodeInput.value?.focus())
  } catch (error) {
    resetError.value = error instanceof ApiError
      ? error.message || '暂时无法提交申请，请稍后重试。'
      : '网络异常，请稍后重试。'
  } finally {
    resetLoading.value = false
  }
}

function validateResetCode(): boolean {
  resetFieldErrors.code = /^\d{6}$/.test(resetForm.code.trim()) ? '' : '请输入 6 位数字验证码'
  return !resetFieldErrors.code
}

async function verifyResetCode() {
  resetError.value = ''
  if (!validateResetCode()) return
  resetLoading.value = true
  try {
    const result = await authApi.verifyPasswordResetCode(resetForm.email.trim(), resetForm.code.trim())
    resetForm.ticket = result.ticket
    resetStep.value = 'password'
    void nextTick(() => resetPasswordInput.value?.focus())
  } catch (error) {
    resetError.value = error instanceof ApiError
      ? error.message || '验证码错误或已失效，请重新获取。'
      : '网络异常，请稍后重试。'
  } finally {
    resetLoading.value = false
  }
}

function validateResetPassword(): boolean {
  if (!resetForm.newPassword) resetFieldErrors.newPassword = '请输入新密码'
  else if (resetPasswordStrength.characterCount.value < resetPasswordStrength.minLength) {
    resetFieldErrors.newPassword = `密码至少需要 ${resetPasswordStrength.minLength} 个字符`
  } else if (resetPasswordStrength.characterCount.value > resetPasswordStrength.maxLength) {
    resetFieldErrors.newPassword = `密码不能超过 ${resetPasswordStrength.maxLength} 个字符`
  } else if (!resetPasswordStrength.characterSetOk.value) {
    resetFieldErrors.newPassword = PASSWORD_CHARACTER_RULE_TEXT
  } else if (!resetPasswordStrength.accountInfoOk.value) {
    resetFieldErrors.newPassword = '密码不能包含账号信息'
  } else if (resetPasswordStrength.score.value === null || resetPasswordStrength.evaluating.value) {
    resetFieldErrors.newPassword = '正在检测密码强度，请稍候'
  } else if (!resetPasswordStrength.meetsRequirement.value) {
    resetFieldErrors.newPassword = '密码强度不足，请根据下方建议调整'
  } else resetFieldErrors.newPassword = ''
  return !resetFieldErrors.newPassword
}

function validateResetConfirm(): boolean {
  if (!resetForm.confirmPassword) resetFieldErrors.confirmPassword = '请再次输入新密码'
  else if (resetForm.confirmPassword !== resetForm.newPassword) {
    resetFieldErrors.confirmPassword = '两次输入的密码不一致'
  } else resetFieldErrors.confirmPassword = ''
  return !resetFieldErrors.confirmPassword
}

async function confirmResetPassword() {
  resetError.value = ''
  await resetPasswordStrength.evaluateNow()
  const ok = [validateResetPassword(), validateResetConfirm()].every(Boolean)
  if (!ok) return

  resetLoading.value = true
  try {
    await authApi.confirmPasswordReset(
      resetForm.ticket,
      resetForm.newPassword,
      resetForm.confirmPassword,
    )
    userStore.clear()
    form.username = ''
    form.password = ''
    fieldErrors.username = ''
    fieldErrors.password = ''
    formError.value = ''
    rememberLogin.value = false
    resetDrawerOpen.value = false
    await router.replace({ name: 'login' })
    ElMessage.success('密码重置成功，请使用新密码登录')
  } catch (error) {
    resetError.value = error instanceof ApiError
      ? error.message || '重置令牌无效或已过期，请重新申请。'
      : '网络异常，请稍后重试。'
  } finally {
    resetLoading.value = false
  }
}

watch(
  () => resetForm.newPassword,
  () => {
    if (resetFieldErrors.newPassword) resetFieldErrors.newPassword = ''
    if (resetForm.confirmPassword && resetFieldErrors.confirmPassword) validateResetConfirm()
  },
)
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
              <input v-model="rememberLogin" type="checkbox" class="remember-checkbox" />
              <span class="remember-text">记住登录状态</span>
            </label>
            <button type="button" class="forgot-link" @click="openResetDrawer">忘记密码？</button>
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

    <Teleport to="body">
      <Transition name="reset-drawer">
        <div v-if="resetDrawerOpen" class="reset-overlay" role="presentation" @mousedown.self="closeResetDrawer">
          <aside
            class="reset-drawer"
            role="dialog"
            aria-modal="true"
            aria-labelledby="reset-drawer-title"
            @keydown.esc="closeResetDrawer"
          >
            <header class="reset-header">
              <div class="reset-icon" aria-hidden="true">
                <KeyRound v-if="resetStep === 'password'" :size="24" :stroke-width="1.8" />
                <Mail v-else :size="24" :stroke-width="1.8" />
              </div>
              <button type="button" class="reset-close" aria-label="关闭找回密码抽屉" @click="closeResetDrawer">
                <X :size="20" :stroke-width="1.8" aria-hidden="true" />
              </button>
            </header>

            <p class="reset-kicker">安全找回 · {{ resetStepIndex }}/3</p>
            <h2 id="reset-drawer-title" class="reset-title font-display">
              {{ resetStep === 'email' ? '通过邮箱找回' : resetStep === 'code' ? '验证邮箱验证码' : '设置新密码' }}
            </h2>
            <p class="reset-description">
              {{ resetStep === 'email'
                ? '输入账号已绑定并验证的邮箱，我们会发送一封验证码邮件。'
                : resetStep === 'code'
                  ? `验证码已发送至 ${resetForm.email}，10 分钟内有效。`
                  : '设置一个全新的强密码，成功后所有旧登录会话都会失效。' }}
            </p>

            <ol class="reset-steps" aria-label="找回密码进度">
              <li v-for="(label, index) in ['邮箱', '验证', '新密码']" :key="label" :class="{ active: resetStepIndex === index + 1, complete: resetStepIndex > index + 1 }">
                <span>{{ index + 1 }}</span>{{ label }}
              </li>
            </ol>

            <p v-if="resetError" class="auth-alert reset-alert" role="alert">
              <CircleAlert :size="16" aria-hidden="true" />{{ resetError }}
            </p>

            <form v-if="resetStep === 'email'" novalidate @submit.prevent="requestResetCode">
              <div class="auth-field">
                <label class="auth-label" for="reset-email">绑定邮箱</label>
                <input
                  id="reset-email"
                  ref="resetEmailInput"
                  v-model="resetForm.email"
                  class="auth-input"
                  type="email"
                  autocomplete="email"
                  placeholder="name@example.com"
                  :aria-invalid="resetFieldErrors.email ? 'true' : 'false'"
                  @blur="validateResetEmail"
                />
                <p v-if="resetFieldErrors.email" class="ea-error-text" role="alert">{{ resetFieldErrors.email }}</p>
              </div>
              <p class="reset-privacy">为保护账号安全，无论邮箱是否存在，申请结果都保持一致。</p>
              <button type="submit" class="auth-submit reset-submit" :disabled="resetLoading">
                <LoaderCircle v-if="resetLoading" class="submit-spinner" :size="18" aria-hidden="true" />
                <span>发送邮箱验证码</span>
                <ArrowRight v-if="!resetLoading" :size="18" aria-hidden="true" />
              </button>
            </form>

            <form v-else-if="resetStep === 'code'" novalidate @submit.prevent="verifyResetCode">
              <div class="auth-field">
                <label class="auth-label" for="reset-code">6 位验证码</label>
                <input
                  id="reset-code"
                  ref="resetCodeInput"
                  v-model="resetForm.code"
                  class="auth-input reset-code-input"
                  type="text"
                  inputmode="numeric"
                  autocomplete="one-time-code"
                  maxlength="6"
                  placeholder="000000"
                  :aria-invalid="resetFieldErrors.code ? 'true' : 'false'"
                  @input="resetForm.code = resetForm.code.replace(/\D/g, '').slice(0, 6)"
                  @blur="validateResetCode"
                />
                <p v-if="resetFieldErrors.code" class="ea-error-text" role="alert">{{ resetFieldErrors.code }}</p>
              </div>
              <div class="reset-actions">
                <button type="button" class="reset-secondary" :disabled="resetLoading" @click="resetStep = 'email'">修改邮箱</button>
                <button type="submit" class="auth-submit reset-submit" :disabled="resetLoading">
                  <LoaderCircle v-if="resetLoading" class="submit-spinner" :size="18" aria-hidden="true" />
                  <span>验证并继续</span>
                </button>
              </div>
            </form>

            <form v-else novalidate @submit.prevent="confirmResetPassword">
              <div class="auth-field reset-compact-field">
                <label class="auth-label" for="reset-password">新密码</label>
                <div class="password-wrap">
                  <input
                    id="reset-password"
                    ref="resetPasswordInput"
                    v-model="resetForm.newPassword"
                    class="auth-input"
                    :type="showResetPassword ? 'text' : 'password'"
                    autocomplete="new-password"
                    placeholder="至少 12 个字符"
                    maxlength="128"
                    pattern="[A-Za-z0-9#&amp;_]+"
                    :aria-invalid="resetFieldErrors.newPassword ? 'true' : 'false'"
                    @blur="validateResetPassword"
                  />
                  <button type="button" class="password-toggle" :aria-label="showResetPassword ? '隐藏新密码' : '显示新密码'" @click="showResetPassword = !showResetPassword">
                    <EyeOff v-if="showResetPassword" :size="18" aria-hidden="true" />
                    <Eye v-else :size="18" aria-hidden="true" />
                  </button>
                </div>
                <p v-if="resetFieldErrors.newPassword" class="ea-error-text" role="alert">{{ resetFieldErrors.newPassword }}</p>
                <PasswordStrengthMeter
                  :score="resetPasswordStrength.score.value"
                  :level="resetPasswordStrength.level.value"
                  :feedback="resetPasswordStrength.feedback.value"
                  :evaluating="resetPasswordStrength.evaluating.value"
                  :length-ok="resetPasswordStrength.lengthOk.value"
                  :character-set-ok="resetPasswordStrength.characterSetOk.value"
                  :account-info-ok="resetPasswordStrength.accountInfoOk.value"
                  :character-count="resetPasswordStrength.characterCount.value"
                />
              </div>

              <div class="auth-field reset-compact-field">
                <label class="auth-label" for="reset-confirm-password">再次输入新密码</label>
                <input
                  id="reset-confirm-password"
                  v-model="resetForm.confirmPassword"
                  class="auth-input"
                  :type="showResetPassword ? 'text' : 'password'"
                  autocomplete="new-password"
                  placeholder="请再次输入新密码"
                  maxlength="128"
                  :aria-invalid="resetFieldErrors.confirmPassword ? 'true' : 'false'"
                  @blur="validateResetConfirm"
                />
                <p v-if="resetFieldErrors.confirmPassword" class="ea-error-text" role="alert">{{ resetFieldErrors.confirmPassword }}</p>
              </div>

              <div class="reset-actions">
                <button type="button" class="reset-secondary" :disabled="resetLoading" @click="resetStep = 'code'">返回验证</button>
                <button type="submit" class="auth-submit reset-submit" :disabled="resetLoading">
                  <LoaderCircle v-if="resetLoading" class="submit-spinner" :size="18" aria-hidden="true" />
                  <span>确认重置密码</span>
                </button>
              </div>
            </form>
          </aside>
        </div>
      </Transition>
    </Teleport>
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
  display: inline-flex;
  align-items: center;
  gap: 7px;
  cursor: pointer;
  color: var(--text-700);
}

.remember-checkbox {
  width: 13px;
  height: 13px;
  margin: 0;
  border-radius: 3px;
  accent-color: var(--primary-600);
  cursor: pointer;
}

.remember-checkbox:focus-visible {
  outline: 3px solid var(--primary-100);
  outline-offset: 2px;
}

.remember-text {
  display: block;
  line-height: 13px;
  font-weight: 600;
  user-select: none;
}

.forgot-link {
  padding: 3px 0;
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

.reset-overlay {
  position: fixed;
  z-index: 1000;
  inset: 0;
  display: flex;
  justify-content: flex-end;
  background: rgba(8, 27, 26, 0.48);
  backdrop-filter: blur(4px);
}

.reset-drawer {
  position: relative;
  width: min(100%, 540px);
  height: 100dvh;
  overflow-y: auto;
  padding: 38px 42px 44px;
  border-left: 1px solid var(--border-200);
  background:
    radial-gradient(420px 220px at 92% -50px, var(--primary-100), transparent 72%),
    var(--bg-surface);
  color: var(--text-900);
  box-shadow: -28px 0 80px rgba(5, 24, 22, 0.22);
}

.reset-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 28px;
}

.reset-close {
  display: grid;
  width: 36px;
  height: 36px;
  place-items: center;
  border-radius: 50%;
  color: var(--text-500);
  transition: color var(--dur-fast), background-color var(--dur-fast);
}

.reset-close:hover { color: var(--text-900); background: var(--bg-page); }

.reset-icon {
  display: grid;
  width: 48px;
  height: 48px;
  place-items: center;
  border: 1px solid var(--primary-200);
  border-radius: 16px;
  background: var(--primary-50);
  color: var(--primary-600);
}

.reset-kicker { margin-bottom: 7px; color: var(--primary-600); font-size: 12px; font-weight: 700; letter-spacing: 0.12em; }
.reset-title { margin: 0 0 9px; font-size: 30px; font-weight: 900; }
.reset-description { min-height: 48px; margin-bottom: 22px; color: var(--text-500); font-size: 13px; line-height: 1.75; }
.reset-steps {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin: 0 0 30px;
  padding: 0;
  list-style: none;
}

.reset-steps li {
  display: flex;
  align-items: center;
  gap: 7px;
  padding-top: 9px;
  border-top: 2px solid var(--border-200);
  color: var(--text-500);
  font-size: 12px;
  font-weight: 600;
}

.reset-steps li span {
  display: inline-flex;
  flex: 0 0 20px;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  width: 20px;
  height: 20px;
  padding: 0;
  border: 1px solid currentColor;
  border-radius: 50%;
  font-size: 10px;
  line-height: 1;
  text-align: center;
  font-variant-numeric: tabular-nums;
}

.reset-steps li.active,
.reset-steps li.complete { border-color: var(--primary-600); color: var(--primary-600); }
.reset-steps li.complete span { background: var(--primary-600); color: #fff; }
.reset-alert { margin-bottom: 18px; }
.reset-submit { margin-top: 8px; }
.reset-compact-field { margin-bottom: 16px; }
.reset-code-input { font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 21px; letter-spacing: 0.34em; text-align: center; }
.reset-privacy { margin-top: -7px; color: var(--text-500); font-size: 11px; line-height: 1.6; }
.reset-actions { display: grid; grid-template-columns: minmax(130px, 0.72fr) minmax(210px, 1.28fr); gap: 12px; }

.reset-secondary {
  height: 52px;
  margin-top: 8px;
  border: 1px solid var(--border-200);
  border-radius: 12px;
  color: var(--text-700);
  font-size: 13px;
  font-weight: 600;
  transition: border-color var(--dur-fast), color var(--dur-fast), background-color var(--dur-fast);
}

.reset-secondary:hover:not(:disabled) { border-color: var(--primary-600); color: var(--primary-600); background: var(--primary-50); }
.reset-secondary:disabled { cursor: not-allowed; opacity: 0.55; }

.reset-drawer-enter-active,
.reset-drawer-leave-active { transition: background-color 210ms var(--ease-out), backdrop-filter 210ms var(--ease-out); }
.reset-drawer-enter-active .reset-drawer,
.reset-drawer-leave-active .reset-drawer { transition: transform 240ms var(--ease-out); }
.reset-drawer-enter-from,
.reset-drawer-leave-to { background: transparent; backdrop-filter: blur(0); }
.reset-drawer-enter-from .reset-drawer,
.reset-drawer-leave-to .reset-drawer { transform: translateX(100%); }

@media (max-width: 768px) {
  .auth-panel { padding: 40px 20px; }
  .auth-topbar { margin-bottom: 36px; }
  .reset-drawer { width: 100%; padding: 26px 20px 34px; border-left: 0; }
  .reset-actions { grid-template-columns: 1fr; gap: 2px; }
  .reset-secondary { order: 2; }
  .auth-remember-forgot { align-items: flex-start; }
}

@media (prefers-reduced-motion: reduce) {
  .reset-drawer-enter-active,
  .reset-drawer-leave-active,
  .reset-drawer-enter-active .reset-drawer,
  .reset-drawer-leave-active .reset-drawer { transition: none; }
}
</style>
