<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowRight, CircleAlert, Eye, EyeOff, LoaderCircle } from 'lucide-vue-next'
import * as authApi from '@/api/auth'
import AuthShell from '@/components/AuthShell.vue'
import PasswordStrengthMeter from '@/components/auth/PasswordStrengthMeter.vue'
import { PASSWORD_CHARACTER_RULE_TEXT, usePasswordStrength } from '@/composables/usePasswordStrength'
import { ApiError } from '@/utils/request'

const router = useRouter()

const form = reactive({ username: '', password: '', confirm: '', nickname: '' })
const fieldErrors = reactive({ username: '', password: '', confirm: '' })
const formError = ref('')
const showPassword = ref(false)
const loading = ref(false)
const passwordInput = ref<HTMLInputElement | null>(null)
const passwordUserInputs = computed(() => [form.username, form.nickname])
const passwordStrength = usePasswordStrength(computed(() => form.password), passwordUserInputs)

function validateUsername(): boolean {
  const value = form.username.trim()
  if (!value) fieldErrors.username = '请输入用户名'
  else if (!/^[A-Za-z0-9]{4,20}$/.test(value)) fieldErrors.username = '4-20 位字母或数字'
  else fieldErrors.username = ''
  return !fieldErrors.username
}

function validatePassword(): boolean {
  if (!form.password) fieldErrors.password = '请输入密码'
  else if (passwordStrength.characterCount.value < passwordStrength.minLength) {
    fieldErrors.password = `密码至少需要 ${passwordStrength.minLength} 个字符`
  } else if (passwordStrength.characterCount.value > passwordStrength.maxLength) {
    fieldErrors.password = `密码不能超过 ${passwordStrength.maxLength} 个字符`
  } else if (!passwordStrength.characterSetOk.value) {
    fieldErrors.password = PASSWORD_CHARACTER_RULE_TEXT
  } else if (!passwordStrength.accountInfoOk.value) {
    fieldErrors.password = '密码不能包含用户名或昵称'
  } else if (passwordStrength.score.value === null || passwordStrength.evaluating.value) {
    fieldErrors.password = '正在检测密码强度，请稍候'
  } else if (!passwordStrength.meetsRequirement.value) {
    fieldErrors.password = '密码强度不足，请根据下方建议调整'
  }
  else fieldErrors.password = ''
  return !fieldErrors.password
}

function validateConfirm(): boolean {
  if (!form.confirm) fieldErrors.confirm = '请再次输入密码'
  else if (form.confirm !== form.password) fieldErrors.confirm = '两次输入的密码不一致'
  else fieldErrors.confirm = ''
  return !fieldErrors.confirm
}

async function handleSubmit() {
  formError.value = ''
  await passwordStrength.evaluateNow()
  const ok = [validateUsername(), validatePassword(), validateConfirm()].every(Boolean)
  if (!ok) {
    if (fieldErrors.password) passwordInput.value?.focus()
    return
  }

  loading.value = true
  try {
    await authApi.register({
      username: form.username.trim(),
      password: form.password,
      nickname: form.nickname.trim() || undefined,
    })
    ElMessage.success('注册成功，请登录')
    router.push('/login')
  } catch (error) {
    if (error instanceof ApiError) {
      formError.value =
        error.code === 40900
          ? '该用户名已被占用，换一个试试。'
          : error.message || '注册失败，请稍后重试。'
      if (error.code >= 40010 && error.code <= 40019) passwordInput.value?.focus()
    } else {
      formError.value = '网络异常，请稍后重试。'
    }
  } finally {
    loading.value = false
  }
}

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
  <AuthShell mode="register">
    <main class="auth-panel auth-panel--register">
      <div class="auth-form-wrap">
        <p class="auth-eyebrow">ACCOUNT // REGISTRATION</p>
        <h1 class="auth-title font-display">创建你的学习档案</h1>
        <p class="auth-sub">加入精英学院，从此刻开启你的进阶之旅。</p>

        <p v-if="formError" class="auth-alert" role="alert">
          <CircleAlert :size="16" :stroke-width="2" aria-hidden="true" />
          {{ formError }}
        </p>

        <form novalidate @submit.prevent="handleSubmit">
          <div class="auth-field">
            <label class="auth-label" for="reg-username">用户名</label>
            <input
              id="reg-username"
              v-model="form.username"
              class="auth-input"
              type="text"
              autocomplete="username"
              placeholder="设置你的专属用户名"
              aria-describedby="reg-username-hint"
              :aria-invalid="fieldErrors.username ? 'true' : 'false'"
              @blur="validateUsername"
            />
            <p id="reg-username-hint" class="field-hint">4–20 位字母或数字，用于登录账号。</p>
            <p v-if="fieldErrors.username" class="ea-error-text" role="alert">{{ fieldErrors.username }}</p>
          </div>

          <div class="auth-field">
            <label class="auth-label" for="reg-nickname">昵称 <span class="field-optional">（可选）</span></label>
            <input
              id="reg-nickname"
              v-model="form.nickname"
              class="auth-input"
              type="text"
              placeholder="您希望我们如何称呼您"
              autocomplete="nickname"
            />
          </div>

          <div class="auth-field">
            <label class="auth-label" for="reg-password">密码</label>
            <div class="password-wrap">
              <input
                id="reg-password"
                ref="passwordInput"
                v-model="form.password"
                class="auth-input"
                :type="showPassword ? 'text' : 'password'"
                autocomplete="new-password"
                placeholder="至少 12 个字符"
                maxlength="128"
                pattern="[A-Za-z0-9#&amp;_]+"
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
            <p class="field-hint">12–128 位，可使用字母、数字及 # &amp; _，请避免包含用户名或昵称。</p>
            <PasswordStrengthMeter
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
              placeholder="请再次输入密码"
              autocomplete="new-password"
              :aria-invalid="fieldErrors.confirm ? 'true' : 'false'"
              @blur="validateConfirm"
            />
            <p v-if="fieldErrors.confirm" class="ea-error-text" role="alert">{{ fieldErrors.confirm }}</p>
          </div>

          <button type="submit" class="auth-submit" :disabled="loading">
            <LoaderCircle v-if="loading" class="submit-spinner" :size="18" aria-hidden="true" />
            <span>创建我的账号</span>
            <ArrowRight v-if="!loading" :size="18" :stroke-width="2" aria-hidden="true" class="submit-arrow" />
          </button>
        </form>

        <p class="auth-switch">
          已有账号？
          <RouterLink to="/login">立即登录</RouterLink>
        </p>
      </div>
    </main>
  </AuthShell>
</template>

<style scoped src="@/styles/auth-surface.css"></style>
