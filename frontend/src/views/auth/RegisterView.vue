<script setup lang="ts">
import { reactive, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { CircleAlert, Eye, EyeOff, GraduationCap } from 'lucide-vue-next'
import * as authApi from '@/api/auth'
import AppButton from '@/components/AppButton.vue'
import AuthAside from '@/components/AuthAside.vue'
import { ApiError } from '@/utils/request'

const router = useRouter()

const form = reactive({ username: '', password: '', confirm: '', nickname: '' })
const fieldErrors = reactive({ username: '', password: '', confirm: '' })
const formError = ref('')
const showPassword = ref(false)
const loading = ref(false)

function validateUsername(): boolean {
  const value = form.username.trim()
  if (!value) fieldErrors.username = '请输入用户名'
  else if (!/^[A-Za-z0-9]{4,20}$/.test(value)) fieldErrors.username = '4-20 位字母或数字'
  else fieldErrors.username = ''
  return !fieldErrors.username
}

function validatePassword(): boolean {
  if (!form.password) fieldErrors.password = '请输入密码'
  else if (form.password.length < 6 || form.password.length > 32) fieldErrors.password = '密码长度 6-32 位'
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
  const ok = [validateUsername(), validatePassword(), validateConfirm()].every(Boolean)
  if (!ok) return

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
      :quote-lines="['“不积跬步，', '无以至千里。”']"
      source="《荀子 · 劝学》"
      tone="gold"
    />

    <main class="auth-panel">
      <div class="auth-form-wrap">
        <RouterLink to="/" class="auth-brand" aria-label="返回首页">
          <span class="brand-mark"><GraduationCap :size="20" :stroke-width="1.75" aria-hidden="true" /></span>
          <span class="brand-text font-display">精英学院</span>
        </RouterLink>

        <h1 class="auth-title font-display">创建账号</h1>
        <p class="auth-sub">加入精英学院，开始体系化练习。</p>

        <p v-if="formError" class="auth-alert" role="alert">
          <CircleAlert :size="16" :stroke-width="2" aria-hidden="true" />
          {{ formError }}
        </p>

        <form novalidate @submit.prevent="handleSubmit">
          <div class="ea-field">
            <label class="ea-label" for="reg-username">用户名</label>
            <input
              id="reg-username"
              v-model="form.username"
              class="ea-input"
              type="text"
              autocomplete="username"
              placeholder="4-20 位字母或数字"
              :aria-invalid="fieldErrors.username ? 'true' : 'false'"
              @blur="validateUsername"
            />
            <p v-if="fieldErrors.username" class="ea-error-text" role="alert">{{ fieldErrors.username }}</p>
          </div>

          <div class="ea-field">
            <label class="ea-label" for="reg-nickname">昵称（可选）</label>
            <input
              id="reg-nickname"
              v-model="form.nickname"
              class="ea-input"
              type="text"
              autocomplete="nickname"
            />
          </div>

          <div class="ea-field">
            <label class="ea-label" for="reg-password">密码</label>
            <div class="password-wrap">
              <input
                id="reg-password"
                v-model="form.password"
                class="ea-input"
                :type="showPassword ? 'text' : 'password'"
                autocomplete="new-password"
                placeholder="6-32 位"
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

          <div class="ea-field">
            <label class="ea-label" for="reg-confirm">确认密码</label>
            <input
              id="reg-confirm"
              v-model="form.confirm"
              class="ea-input"
              :type="showPassword ? 'text' : 'password'"
              autocomplete="new-password"
              :aria-invalid="fieldErrors.confirm ? 'true' : 'false'"
              @blur="validateConfirm"
            />
            <p v-if="fieldErrors.confirm" class="ea-error-text" role="alert">{{ fieldErrors.confirm }}</p>
          </div>

          <AppButton type="submit" block :loading="loading">注 册</AppButton>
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
  margin-bottom: 36px;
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

.password-wrap { position: relative; }
.password-wrap .ea-input { padding-right: 46px; }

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
