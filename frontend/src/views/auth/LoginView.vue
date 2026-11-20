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
  LockKeyhole,
  UserRound,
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
        <p class="auth-eyebrow">WELCOME BACK</p>
        <h1 class="auth-title">登录<span class="auth-title-accent">精英学院</span></h1>
        <p class="auth-sub">继续您的学习之旅，探索更广阔的知识世界。</p>

        <p v-if="formError" class="auth-alert" role="alert">
          <CircleAlert :size="16" :stroke-width="2" aria-hidden="true" />
          {{ formError }}
        </p>

        <form novalidate @submit.prevent="handleSubmit">
          <div class="auth-field">
            <label class="auth-label" for="login-username">用户名 / 邮箱 / 手机号</label>
            <div class="input-icon-wrap">
              <UserRound class="input-leading" :size="19" aria-hidden="true" />
            <input
              id="login-username"
              v-model="form.username"
              class="auth-input"
              type="text"
              placeholder="请输入用户名 / 邮箱 / 手机号"
              autocomplete="username"
              :aria-invalid="fieldErrors.username ? 'true' : 'false'"
              @blur="validateUsername"
            />
            </div>
            <p v-if="fieldErrors.username" class="ea-error-text" role="alert">{{ fieldErrors.username }}</p>
          </div>

          <div class="auth-field">
            <label class="auth-label" for="login-password">登录密码</label>
            <div class="password-wrap input-icon-wrap">
              <LockKeyhole class="input-leading" :size="19" aria-hidden="true" />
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
            <button ref="resetTrigger" type="button" class="forgot-link" @click="openResetDrawer">忘记密码？</button>
          </div>

          <button type="submit" class="auth-submit" :disabled="loading">
            <LoaderCircle v-if="loading" class="submit-spinner" :size="18" aria-hidden="true" />
            <span>立即登录</span>
            <ArrowRight v-if="!loading" :size="18" :stroke-width="2" aria-hidden="true" class="submit-arrow" />
          </button>
        </form>

        <div class="auth-divider"><span>还没有账号？</span></div>
        <RouterLink to="/register" class="auth-secondary">注册账号</RouterLink>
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
