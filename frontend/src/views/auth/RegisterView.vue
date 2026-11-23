<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  CircleAlert,
  Eye,
  EyeOff,
  LoaderCircle,
  ShieldCheck,
  X,
} from 'lucide-vue-next'
import * as authApi from '@/api/auth'
import AuthShell from '@/components/AuthShell.vue'
import SliderCaptcha from '@/components/auth/SliderCaptcha.vue'
import PasswordStrengthMeter from '@/components/auth/PasswordStrengthMeter.vue'
import { PASSWORD_CHARACTER_RULE_TEXT, usePasswordStrength } from '@/composables/usePasswordStrength'
import { ApiError } from '@/utils/request'

const router = useRouter()
type RegistrationMethod = 'email' | 'phone'
const method = ref<RegistrationMethod>('email')
const phoneEnabled = ref(false)
const sliderProof = ref('')
const sliderExpiresAt = ref(0)
const sliderError = ref('')
const sliderModalOpen = ref(false)
const showNickname = ref(false)
const submitButton = ref<HTMLButtonElement | null>(null)
const sliderCloseBtn = ref<HTMLButtonElement | null>(null)

const registrationMethods = [
  { value: 'email' as const, label: '邮箱注册' },
  { value: 'phone' as const, label: '手机号注册' },
]
const usesPhoneSlider = computed(() => method.value === 'phone' && !phoneEnabled.value)
const form = reactive({ username: '', phone: '', email: '', code: '', password: '', confirm: '', nickname: '' })
const fieldErrors = reactive({ username: '', email: '', phone: '', code: '', password: '', confirm: '' })
const formError = ref('')
const sendError = ref('')
const showPassword = ref(false)
const loading = ref(false)
const sending = ref(false)
const passwordInput = ref<HTMLInputElement | null>(null)
const normalizedEmail = computed(() => form.email.trim().toLowerCase())
const passwordUserInputs = computed(() => [
  form.username,
  form.phone,
  normalizedEmail.value,
  normalizedEmail.value.split('@')[0] || '',
  form.nickname,
])
const passwordStrength = usePasswordStrength(computed(() => form.password), passwordUserInputs)
const normalizedContact = computed(() => (method.value === 'email' ? normalizedEmail.value : form.phone.trim()))
const deliveries = reactive({
  email: { target: '', resendAt: 0, expiresAt: 0, verificationId: '' },
  phone: { target: '', resendAt: 0, expiresAt: 0, verificationId: '' },
})
const delivery = computed(() => deliveries[method.value === 'phone' ? 'phone' : 'email'])
const now = ref(Date.now())
const requestId = ref(crypto.randomUUID())
const cooldown = computed(() =>
  delivery.value.target === normalizedContact.value
    ? Math.max(0, Math.ceil((delivery.value.resendAt - now.value) / 1000))
    : 0,
)
const codeStatus = computed(() => {
  if (delivery.value.target !== normalizedContact.value || !delivery.value.expiresAt) return ''
  const seconds = Math.max(0, Math.ceil((delivery.value.expiresAt - now.value) / 1000))
  return seconds
    ? `验证码已发送，${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')} 内有效。`
    : '验证码已过期，请重新获取。'
})

let ticker: ReturnType<typeof setInterval> | undefined
let disposed = false
onMounted(() => {
  ticker = setInterval(() => {
    now.value = Date.now()
  }, 1000)
  void authApi
    .registrationOptions()
    .then((options) => {
      if (!disposed) phoneEnabled.value = options.phoneRegistrationEnabled === true
    })
    .catch(() => {
      if (!disposed) formError.value = '注册选项加载失败，请刷新页面重试。'
    })
})
onUnmounted(() => {
  disposed = true
  if (ticker) clearInterval(ticker)
})

function validateUsername(): boolean {
  fieldErrors.username = !form.username.trim()
    ? '请输入用户名'
    : !/^[A-Za-z0-9]{4,20}$/.test(form.username.trim())
      ? '用户名须为4–20位字母或数字'
      : ''
  return !fieldErrors.username
}

function switchMethod(value: RegistrationMethod) {
  if (loading.value || sending.value || method.value === value) return
  method.value = value
  sliderProof.value = ''
  sliderError.value = ''
  sliderModalOpen.value = false
  form.code = ''
  formError.value = ''
  sendError.value = ''
  Object.keys(fieldErrors).forEach((key) => {
    fieldErrors[key as keyof typeof fieldErrors] = ''
  })
}

function navigateMethods(event: KeyboardEvent) {
  if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return
  event.preventDefault()
  const methods = registrationMethods.map((item) => item.value)
  const index = methods.indexOf(method.value)
  const value =
    event.key === 'Home'
      ? methods[0]!
      : event.key === 'End'
        ? methods[methods.length - 1]!
        : methods[(index + (event.key === 'ArrowLeft' ? -1 : 1) + methods.length) % methods.length]!
  switchMethod(value)
  void nextTick(() => document.getElementById(`registration-tab-${method.value}`)?.focus())
}

function validateEmail(): boolean {
  const email = normalizedEmail.value
  fieldErrors.email = !email
    ? '请输入邮箱'
    : email.length > 100 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)
      ? '请输入有效的邮箱地址'
      : ''
  return !fieldErrors.email
}

function validatePhone(): boolean {
  fieldErrors.phone = !/^1[3-9][0-9]{9}$/.test(form.phone.trim()) ? '请输入有效的11位中国大陆手机号' : ''
  return !fieldErrors.phone
}

function validateCode(): boolean {
  fieldErrors.code = !/^[0-9]{6}$/.test(form.code.trim())
    ? '请输入6位数字验证码'
    : method.value === 'phone' && (delivery.value.target !== normalizedContact.value || !delivery.value.verificationId)
      ? '请先获取当前手机号的验证码'
      : delivery.value.target === normalizedContact.value && delivery.value.expiresAt <= Date.now()
        ? '验证码已过期，请重新获取'
        : ''
  return !fieldErrors.code
}

async function sendCode() {
  if (
    usesPhoneSlider.value ||
    sending.value ||
    loading.value ||
    cooldown.value ||
    !(method.value === 'email' ? validateEmail() : validatePhone())
  ) {
    return
  }
  const selected = method.value
  const target = normalizedContact.value
  sending.value = true
  sendError.value = ''
  try {
    const result =
      selected === 'email' ? await authApi.requestRegistrationCode(target) : await authApi.requestPhoneRegistrationCode(target)
    if (disposed || selected !== method.value || target !== normalizedContact.value) return
    now.value = Date.now()
    Object.assign(deliveries[selected], {
      target,
      resendAt: now.value + result.retryAfter * 1000,
      expiresAt: now.value + result.expiresIn * 1000,
      verificationId: 'verificationId' in result ? result.verificationId : '',
    })
    form.code = ''
    fieldErrors.code = ''
  } catch (error) {
    if (!disposed && selected === method.value && target === normalizedContact.value) {
      sendError.value =
        error instanceof ApiError
          ? error.message
          : selected === 'email'
            ? '邮件发送失败，请稍后重试。'
            : '短信发送失败，请稍后重试。'
    }
  } finally {
    sending.value = false
  }
}

function validatePassword(): boolean {
  if (!form.password) fieldErrors.password = '请输入密码'
  else if (!passwordStrength.lengthOk.value) fieldErrors.password = '密码长度须为12–128个字符'
  else if (!passwordStrength.characterSetOk.value) fieldErrors.password = PASSWORD_CHARACTER_RULE_TEXT
  else if (!passwordStrength.accountInfoOk.value) fieldErrors.password = '密码不能包含用户名、联系方式或昵称'
  else if (passwordStrength.evaluating.value || passwordStrength.score.value === null) fieldErrors.password = '正在检测密码强度，请稍候'
  else if (!passwordStrength.meetsRequirement.value) fieldErrors.password = '密码强度不足，请根据下方建议调整'
  else fieldErrors.password = ''
  return !fieldErrors.password
}

function validateConfirm(): boolean {
  fieldErrors.confirm = !form.confirm ? '请再次输入密码' : form.confirm !== form.password ? '两次输入的密码不一致' : ''
  return !fieldErrors.confirm
}

function closeSliderModal() {
  if (loading.value) return
  sliderModalOpen.value = false
  void nextTick(() => submitButton.value?.focus())
}

function trapModalFocus(event: KeyboardEvent) {
  const dialog = event.currentTarget as HTMLElement
  const controls = [
    ...dialog.querySelectorAll<HTMLElement>('button:not(:disabled), input:not(:disabled), a[href], [tabindex="0"]'),
  ]
  const first = controls[0]
  const last = controls[controls.length - 1]
  if (event.shiftKey && document.activeElement === first) {
    event.preventDefault()
    last?.focus()
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault()
    first?.focus()
  }
}

async function performRegisterSubmit() {
  if (loading.value || sending.value) return
  loading.value = true
  requestSubmitted = true
  const email = normalizedEmail.value
  try {
    const common = {
      username: form.username.trim(),
      code: form.code.trim(),
      password: form.password,
      nickname: form.nickname.trim() || undefined,
      requestId: requestId.value,
    }
    if (usesPhoneSlider.value) {
      await authApi.registerAccount({
        username: common.username,
        password: common.password,
        nickname: common.nickname,
        requestId: common.requestId,
        challengeId: sliderProof.value,
        phone: form.phone.trim(),
      })
    } else if (method.value === 'email') {
      await authApi.register({ ...common, email })
    } else {
      await authApi.registerPhone({ ...common, phone: form.phone.trim(), verificationId: delivery.value.verificationId })
    }
    if (disposed) return
    ElMessage.success('注册成功，请登录')
    await router.push({ path: '/login', query: { username: form.username.trim() } })
  } catch (error) {
    if (disposed) return
    if (error instanceof ApiError) {
      formError.value = error.message || '注册失败，请稍后重试。'
      if (error.code === 40003) {
        if (usesPhoneSlider.value) {
          requestSubmitted = false
          sliderProof.value = ''
          requestId.value = crypto.randomUUID()
          sliderError.value = error.message || '滑块验证已失效，请重新验证。'
        } else {
          fieldErrors.code = error.message
        }
      }
      if (error.code >= 40010 && error.code <= 40019) passwordInput.value?.focus()
    } else {
      formError.value = '网络异常，请稍后重试。'
    }
  } finally {
    loading.value = false
  }
}

async function handleSubmit() {
  if (loading.value || sending.value) return
  formError.value = ''
  sliderError.value = ''
  await passwordStrength.evaluateNow()
  if (loading.value || sending.value) return
  if (
    ![
      validateUsername(),
      method.value === 'email' ? validateEmail() : validatePhone(),
      usesPhoneSlider.value || validateCode(),
      validatePassword(),
      validateConfirm(),
    ].every(Boolean)
  ) {
    if (fieldErrors.password) passwordInput.value?.focus()
    return
  }
  if (usesPhoneSlider.value && sliderProof.value && sliderExpiresAt.value && Date.now() >= sliderExpiresAt.value) {
    sliderProof.value = ''
    sliderExpiresAt.value = 0
    requestId.value = crypto.randomUUID()
    sliderError.value = '安全验证已过期，请重新完成滑块验证。'
  }
  if (usesPhoneSlider.value && !sliderProof.value) {
    sliderModalOpen.value = true
    void nextTick(() => sliderCloseBtn.value?.focus())
    return
  }
  await performRegisterSubmit()
}

async function onSliderVerified(challengeId: string) {
  sliderProof.value = challengeId
  sliderExpiresAt.value = Date.now() + 120_000
  sliderModalOpen.value = false
  await performRegisterSubmit()
}

// Keep the challenge stable while entering the remaining fields. Once a request has
// been submitted, editing its payload starts a fresh attempt for safe HTTP retries.
let requestSubmitted = false
function newAttempt() {
  requestSubmitted = false
  requestId.value = crypto.randomUUID()
  sliderProof.value = ''
  sliderExpiresAt.value = 0
  sliderError.value = ''
  sliderModalOpen.value = false
}
watch(() => [method.value, normalizedContact.value], newAttempt)
watch(
  () => [form.username, form.code, form.password, form.nickname],
  () => {
    if (!usesPhoneSlider.value || requestSubmitted) newAttempt()
  },
)
watch(normalizedContact, () => {
  form.code = ''
  fieldErrors.code = ''
  fieldErrors.email = ''
  fieldErrors.phone = ''
  sendError.value = ''
})
watch(
  () => form.password,
  () => {
    if (fieldErrors.password) fieldErrors.password = ''
    if (form.confirm && fieldErrors.confirm) validateConfirm()
  },
)
watch(
  () => passwordStrength.evaluating.value,
  (evaluating, wasEvaluating) => {
    if (wasEvaluating && !evaluating && fieldErrors.password) validatePassword()
  },
)
</script>

<template>
  <AuthShell mode="register" :inert="sliderModalOpen">
    <main class="auth-panel auth-panel--register">
      <div class="auth-form-wrap">
        <h1 class="auth-title">注册<span class="auth-title-accent">新账号</span></h1>

        <div class="line-tabs" role="tablist" aria-label="注册方式" @keydown="navigateMethods">
          <button
            v-for="item in registrationMethods"
            :id="`registration-tab-${item.value}`"
            :key="item.value"
            type="button"
            role="tab"
            class="line-tab"
            :aria-selected="method === item.value"
            aria-controls="registration-panel"
            :tabindex="method === item.value ? 0 : -1"
            :disabled="loading || sending"
            @click="switchMethod(item.value)"
          >
            {{ item.label }}
          </button>
        </div>

        <p v-if="formError" class="auth-alert" role="alert">
          <CircleAlert :size="16" :stroke-width="2" aria-hidden="true" />
          {{ formError }}
        </p>

        <form
          id="registration-panel"
          class="field-stack"
          role="tabpanel"
          :aria-labelledby="`registration-tab-${method}`"
          novalidate
          @submit.prevent="handleSubmit"
        >
          <div class="auth-field">
            <label class="auth-label" for="reg-username">用户名</label>
            <input
              id="reg-username"
              v-model="form.username"
              class="auth-input"
              type="text"
              autocomplete="username"
              autocapitalize="none"
              :spellcheck="false"
              maxlength="20"
              placeholder="4–20 位字母或数字"
              :disabled="loading"
              :aria-invalid="fieldErrors.username ? 'true' : 'false'"
              @blur="validateUsername"
            />
            <p v-if="fieldErrors.username" class="ea-error-text" role="alert">{{ fieldErrors.username }}</p>
          </div>

          <div v-if="method === 'email'" class="auth-field">
            <label class="auth-label" for="reg-email">电子邮箱与验证码</label>
            <div class="verification-row">
              <input
                id="reg-email"
                v-model="form.email"
                class="auth-input"
                type="email"
                autocomplete="email"
                autocapitalize="none"
                :spellcheck="false"
                maxlength="100"
                placeholder="name@example.com"
                :disabled="sending || loading"
                :aria-invalid="fieldErrors.email ? 'true' : 'false'"
                @blur="validateEmail"
              />
              <button
                type="button"
                class="verification-send"
                :disabled="sending || loading || cooldown > 0"
                @click="sendCode"
              >
                {{ sending ? '发送中…' : cooldown ? `${cooldown}秒后重发` : '发送验证码' }}
              </button>
            </div>
            <p v-if="fieldErrors.email" class="ea-error-text" role="alert">{{ fieldErrors.email }}</p>
            <input
              id="reg-code"
              v-model="form.code"
              class="auth-input verification-code-sub"
              type="text"
              inputmode="numeric"
              autocomplete="one-time-code"
              maxlength="6"
              aria-label="邮箱验证码"
              placeholder="输入 6 位邮箱验证码"
              :disabled="loading || sending"
              :aria-describedby="fieldErrors.code || sendError ? undefined : 'reg-code-status'"
              :aria-invalid="fieldErrors.code ? 'true' : 'false'"
              @blur="validateCode"
            />
            <p v-if="fieldErrors.code || sendError" class="ea-error-text" role="alert">{{ fieldErrors.code || sendError }}</p>
            <p v-if="!fieldErrors.code && !sendError && codeStatus" id="reg-code-status" class="field-hint" role="status">
              {{ codeStatus }}
            </p>
          </div>

          <div v-else class="auth-field">
            <label class="auth-label" for="reg-phone">{{ usesPhoneSlider ? '手机号' : '手机号与验证码' }}</label>
            <div v-if="!usesPhoneSlider" class="verification-row">
              <input
                id="reg-phone"
                v-model="form.phone"
                class="auth-input"
                type="tel"
                autocomplete="tel-national"
                inputmode="tel"
                maxlength="11"
                placeholder="请输入 11 位中国大陆手机号"
                :disabled="sending || loading"
                :aria-invalid="fieldErrors.phone ? 'true' : 'false'"
                @blur="validatePhone"
              />
              <button
                type="button"
                class="verification-send"
                :disabled="sending || loading || cooldown > 0"
                @click="sendCode"
              >
                {{ sending ? '发送中…' : cooldown ? `${cooldown}秒后重发` : '发送验证码' }}
              </button>
            </div>
            <input
              v-else
              id="reg-phone"
              v-model="form.phone"
              class="auth-input"
              type="tel"
              autocomplete="tel-national"
              inputmode="tel"
              maxlength="11"
              placeholder="11 位手机号（提交时弹出滑块验证）"
              :disabled="sending || loading"
              :aria-invalid="fieldErrors.phone ? 'true' : 'false'"
              @blur="validatePhone"
            />
            <p v-if="fieldErrors.phone" class="ea-error-text" role="alert">{{ fieldErrors.phone }}</p>
            <template v-if="!usesPhoneSlider">
              <input
                id="reg-sms-code"
                v-model="form.code"
                class="auth-input verification-code-sub"
                type="text"
                inputmode="numeric"
                autocomplete="one-time-code"
                maxlength="6"
                aria-label="短信验证码"
                placeholder="输入 6 位短信验证码"
                :disabled="loading || sending"
                :aria-describedby="fieldErrors.code || sendError ? undefined : 'reg-code-status'"
                :aria-invalid="fieldErrors.code ? 'true' : 'false'"
                @blur="validateCode"
              />
              <p v-if="fieldErrors.code || sendError" class="ea-error-text" role="alert">{{ fieldErrors.code || sendError }}</p>
              <p v-if="!fieldErrors.code && !sendError && codeStatus" id="reg-code-status" class="field-hint" role="status">
                {{ codeStatus }}
              </p>
            </template>
          </div>

          <div class="auth-field">
            <label class="auth-label" for="reg-password">登录密码</label>
            <div class="password-wrap">
              <input
                id="reg-password"
                ref="passwordInput"
                v-model="form.password"
                class="auth-input"
                :type="showPassword ? 'text' : 'password'"
                autocomplete="new-password"
                placeholder="12–128 位字母、数字及 #&amp;_"
                maxlength="128"
                pattern="[A-Za-z0-9#&amp;_]+"
                :disabled="loading"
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
            <PasswordStrengthMeter
              v-if="!formError"
              compact
              :score="passwordStrength.score.value"
              :level="passwordStrength.level.value"
              :feedback="passwordStrength.feedback.value"
              :evaluating="passwordStrength.evaluating.value"
              :length-ok="passwordStrength.lengthOk.value"
              :character-set-ok="passwordStrength.characterSetOk.value"
              :account-info-ok="passwordStrength.accountInfoOk.value"
              :character-count="passwordStrength.characterCount.value"
            />
          </div>

          <div class="auth-field">
            <label class="auth-label" for="reg-confirm">确认密码</label>
            <input
              id="reg-confirm"
              v-model="form.confirm"
              class="auth-input"
              :type="showPassword ? 'text' : 'password'"
              autocomplete="new-password"
              placeholder="请再次输入登录密码"
              :disabled="loading"
              :aria-invalid="fieldErrors.confirm ? 'true' : 'false'"
              @blur="validateConfirm"
            />
            <p v-if="fieldErrors.confirm" class="ea-error-text" role="alert">{{ fieldErrors.confirm }}</p>
          </div>

          <button
            id="reg-nickname-toggle"
            type="button"
            class="inline-toggle"
            :aria-expanded="showNickname ? 'true' : 'false'"
            @click="showNickname = !showNickname"
          >
            {{ showNickname ? '− 收起昵称' : '+ 添加昵称（选填）' }}
          </button>

          <div v-show="showNickname" class="auth-field">
            <label class="auth-label" for="reg-nickname">展示昵称 <span class="field-optional">（选填）</span></label>
            <input
              id="reg-nickname"
              v-model="form.nickname"
              class="auth-input"
              type="text"
              autocomplete="nickname"
              maxlength="50"
              placeholder="用于工作区右上角展示"
              :disabled="loading"
            />
          </div>

          <button ref="submitButton" type="submit" class="auth-submit" :disabled="loading || sending">
            <LoaderCircle v-if="loading" class="submit-spinner" :size="16" aria-hidden="true" />
            <span>完成注册</span>
          </button>
        </form>

        <div class="auth-foot-row">
          <span>已有账号？<RouterLink class="text-link" to="/login">返回登录</RouterLink></span>
        </div>
      </div>
    </main>
  </AuthShell>

  <Transition name="captcha-modal">
    <div
      v-if="sliderModalOpen"
      class="captcha-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="slider-modal-title"
      @keydown.esc="closeSliderModal"
      @click.self="closeSliderModal"
    >
      <div class="captcha-modal-card" @keydown.tab="trapModalFocus">
        <div class="captcha-modal-head">
          <h2 id="slider-modal-title" class="captcha-modal-title">
            <ShieldCheck :size="18" aria-hidden="true" />
            <span>请完成安全验证</span>
          </h2>
          <button
            ref="sliderCloseBtn"
            type="button"
            class="captcha-modal-close"
            aria-label="关闭安全验证弹窗"
            :disabled="loading"
            @click="closeSliderModal"
          >
            <X :size="18" aria-hidden="true" />
          </button>
        </div>
        <SliderCaptcha
          v-model="sliderProof"
          :request-id="requestId"
          :disabled="loading"
          auto-load
          @verified="onSliderVerified"
        />
        <p v-if="sliderError && !sliderProof" class="ea-error-text captcha-modal-error" role="alert">{{ sliderError }}</p>
      </div>
    </div>
  </Transition>
</template>

<style scoped src="@/styles/auth-surface.css"></style>
