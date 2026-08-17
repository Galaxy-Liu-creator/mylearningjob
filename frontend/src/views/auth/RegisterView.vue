<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowRight, CircleAlert, Eye, EyeOff, LoaderCircle, Moon, Sun } from 'lucide-vue-next'
import * as authApi from '@/api/auth'
import AuthAside from '@/components/AuthAside.vue'
import AuthTabs from '@/components/AuthTabs.vue'
import PasswordStrengthMeter from '@/components/auth/PasswordStrengthMeter.vue'
import { PASSWORD_CHARACTER_RULE_TEXT, usePasswordStrength } from '@/composables/usePasswordStrength'
import { usePreferenceStore } from '@/stores/preference'
import { ApiError } from '@/utils/request'

const router = useRouter()
const preferenceStore = usePreferenceStore()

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
  <div class="auth-page">
    <!-- 左：深色品牌面板（共享组件，占 50%） -->
    <AuthAside
      :quote-lines="['“不积跬步，', '无以至千里。”']"
      source="《荀子 · 劝学》"
      tone="gold"
    />

    <!-- 右：表单（占 50%） -->
    <main class="auth-panel">
      <div class="auth-form-wrap">
        <div class="auth-topbar">
          <AuthTabs active="register" />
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

        <h1 class="auth-title font-display">创建账号</h1>
        <p class="auth-sub">加入精英学院，开启体系化的学习旅程。</p>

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
              placeholder="4-20 位字母或数字"
              :aria-invalid="fieldErrors.username ? 'true' : 'false'"
              @blur="validateUsername"
            />
            <p v-if="fieldErrors.username" class="ea-error-text" role="alert">{{ fieldErrors.username }}</p>
          </div>

          <div class="auth-field">
            <label class="auth-label" for="reg-nickname">昵称（可选）</label>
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
            <span>立即注册</span>
            <ArrowRight v-if="!loading" :size="18" :stroke-width="2" aria-hidden="true" class="submit-arrow" />
          </button>
        </form>

        <p class="auth-switch">
          已有账号？
          <RouterLink to="/login">直接登录</RouterLink>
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
    radial-gradient(640px 320px at 88% -60px, var(--accent-100), transparent 72%),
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
  margin-bottom: 36px;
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
  margin-bottom: 28px;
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
.auth-field { margin-bottom: 16px; }

.auth-label {
  display: block;
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 500;
  color: var(--text-700);
}

.auth-input {
  width: 100%;
  height: 50px;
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
  margin-top: 26px;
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
  margin-top: 24px;
  text-align: center;
  font-size: 14px;
  color: var(--text-500);
}

.auth-switch a { font-weight: 500; }

@media (max-width: 768px) {
  .auth-panel { padding: 40px 20px; }
  .auth-topbar { margin-bottom: 32px; }
}

@media (max-height: 920px) and (min-width: 769px) {
  .auth-panel { padding-block: 28px; }
  .auth-topbar { margin-bottom: 24px; }
  .auth-sub { margin-bottom: 20px; }
  .auth-field { margin-bottom: 13px; }
  .auth-submit { margin-top: 20px; }
  .auth-switch { margin-top: 18px; }
}
</style>
