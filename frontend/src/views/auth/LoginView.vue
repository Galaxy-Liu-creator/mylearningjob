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
  X,
} from 'lucide-vue-next'
import { ElMessage } from 'element-plus'
import * as authApi from '@/api/auth'
import AuthShell from '@/components/AuthShell.vue'
import PasswordStrengthMeter from '@/components/auth/PasswordStrengthMeter.vue'
import { PASSWORD_CHARACTER_RULE_TEXT, usePasswordStrength } from '@/composables/usePasswordStrength'
import { useUserStore } from '@/stores/user'
import { ApiError } from '@/utils/request'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const form = reactive({ username: typeof route.query.username === 'string' ? route.query.username : typeof route.query.email === 'string' ? route.query.email : '', password: '' })
const fieldErrors = reactive({ username: '', password: '' })
const formError = ref('')
const showPassword = ref(false)
const loading = ref(false)
const rememberLogin = ref(false)

type ResetStep = 'email' | 'code' | 'password'

const resetDrawerOpen = ref(false)
const resetTrigger = ref<HTMLButtonElement | null>(null)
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
  fieldErrors.username = form.username.trim() ? '' : '请输入用户名 / 邮箱 / 手机号'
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
          ? '账号或密码不正确，请重试。'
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
  void nextTick(() => resetTrigger.value?.focus())
}

function trapResetFocus(event: KeyboardEvent) {
  const dialog = event.currentTarget as HTMLElement
  const controls = [...dialog.querySelectorAll<HTMLElement>('button:not(:disabled), input:not(:disabled), a[href], [tabindex="0"]')]
  const first = controls[0]
  const last = controls[controls.length - 1]
  if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus() }
  else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus() }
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
  <AuthShell mode="login" :inert="resetDrawerOpen">
    <main class="auth-panel auth-panel--login">
      <div class="auth-form-wrap">
        <h1 class="auth-title">登录<span class="auth-title-accent">精英学院</span></h1>

        <p v-if="formError" class="auth-alert" role="alert">
          <CircleAlert :size="16" :stroke-width="2" aria-hidden="true" />
          {{ formError }}
        </p>

        <form class="field-stack" novalidate @submit.prevent="handleSubmit">
          <div class="auth-field">
            <label class="auth-label" for="login-username">账号</label>
            <input
              id="login-username"
              v-model="form.username"
              class="auth-input"
              type="text"
              placeholder="用户名 / 已验证邮箱 / 手机号"
              autocomplete="username"
              :aria-invalid="fieldErrors.username ? 'true' : 'false'"
              @blur="validateUsername"
            />
            <p v-if="fieldErrors.username" class="ea-error-text" role="alert">{{ fieldErrors.username }}</p>
          </div>

          <div class="auth-field">
            <label class="auth-label" for="login-password">密码</label>
            <div class="password-wrap">
              <input
                id="login-password"
                v-model="form.password"
                class="auth-input"
                :type="showPassword ? 'text' : 'password'"
                placeholder="请输入登录密码"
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
                <EyeOff v-if="showPassword" :size="16" :stroke-width="1.8" />
                <Eye v-else :size="16" :stroke-width="1.8" />
              </button>
            </div>
            <p v-if="fieldErrors.password" class="ea-error-text" role="alert">{{ fieldErrors.password }}</p>
          </div>

          <div class="auth-remember-row">
            <label class="remember-label">
              <input v-model="rememberLogin" type="checkbox" class="remember-checkbox" />
              <span>记住登录状态</span>
            </label>
          </div>

          <button type="submit" class="auth-submit" :disabled="loading">
            <LoaderCircle v-if="loading" class="submit-spinner" :size="16" aria-hidden="true" />
            <span>登录</span>
          </button>
        </form>

        <div class="auth-foot-row">
          <button ref="resetTrigger" type="button" class="inline-toggle" @click="openResetDrawer">忘记密码？</button>
          <span>还没有账号？<RouterLink to="/register" class="text-link">立即注册</RouterLink></span>
        </div>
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
            @keydown.esc.stop.prevent="closeResetDrawer"
            @keydown.tab="trapResetFocus"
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
  </AuthShell>
</template>

<style scoped src="@/styles/auth-surface.css"></style>

<style scoped>
.reset-overlay {
  position: fixed;
  z-index: 1000;
  inset: 0;
  display: flex;
  justify-content: flex-end;
  background: rgba(9, 9, 11, 0.52);
  backdrop-filter: blur(5px);
}

.reset-drawer {
  position: relative;
  width: min(100%, 480px);
  height: 100dvh;
  overflow-y: auto;
  padding: 36px 38px 42px;
  border-left: 1px solid var(--ring-subtle);
  background: var(--bg-surface);
  color: var(--text-900);
  box-shadow: -24px 0 64px rgba(9, 9, 11, 0.22);
}

.reset-drawer .auth-field {
  margin-bottom: 16px;
}

.reset-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 24px;
}

.reset-close {
  display: grid;
  width: 34px;
  height: 34px;
  place-items: center;
  border-radius: 9px;
  color: var(--text-500);
  transition: color var(--dur-fast), background-color var(--dur-fast);
}

.reset-close:hover { color: var(--text-900); background: var(--surface-hover); }

.reset-icon {
  display: grid;
  width: 44px;
  height: 44px;
  place-items: center;
  border: 1px solid var(--ring-default);
  border-radius: 12px;
  background: var(--surface-raised);
  color: var(--jade-600);
}

.reset-kicker { margin-bottom: 6px; color: var(--jade-600); font-size: 12px; font-weight: 700; letter-spacing: 0.1em; }
.reset-title { margin: 0 0 8px; font-family: var(--font-body); font-size: 26px; font-weight: 900; letter-spacing: -0.03em; }
.reset-description { min-height: 44px; margin-bottom: 20px; color: var(--text-500); font-size: 13px; line-height: 1.7; }
.reset-steps {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin: 0 0 26px;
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
.reset-steps li.complete { border-color: var(--jade-600); color: var(--jade-600); }
.reset-steps li.complete span { background: var(--jade-600); color: #fff; }
html.dark .reset-steps li.complete span { color: #09090B; }
.reset-alert { margin-bottom: 16px; }
.reset-submit { margin-top: 8px; }
.reset-compact-field { margin-bottom: 15px; }
.reset-code-input { font-family: var(--font-mono); font-size: 20px; letter-spacing: 0.34em; text-align: center; }
.reset-privacy { margin-top: -6px; margin-bottom: 8px; color: var(--text-500); font-size: 12px; line-height: 1.6; }
.reset-actions { display: grid; grid-template-columns: minmax(118px, 0.72fr) minmax(190px, 1.28fr); gap: 10px; }

.reset-secondary {
  height: 46px;
  margin-top: 8px;
  border: 0;
  border-radius: 10px;
  background: var(--btn-outline-bg);
  color: var(--text-900);
  box-shadow: var(--btn-outline-shadow), 0 0 0 1px var(--ring-default);
  font-size: 14.5px;
  font-weight: 500;
  transition: box-shadow 140ms ease, opacity 140ms ease;
}

.reset-secondary:hover:not(:disabled) { box-shadow: var(--btn-outline-shadow), 0 0 0 1px var(--ring-hover); }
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
  .reset-drawer { width: 100%; padding: 26px 20px 34px; border-left: 0; }
  .reset-actions { grid-template-columns: 1fr; gap: 2px; }
  .reset-secondary { order: 2; }
}

@media (prefers-reduced-motion: reduce) {
  .reset-drawer-enter-active,
  .reset-drawer-leave-active,
  .reset-drawer-enter-active .reset-drawer,
  .reset-drawer-leave-active .reset-drawer { transition: none; }
}
</style>
