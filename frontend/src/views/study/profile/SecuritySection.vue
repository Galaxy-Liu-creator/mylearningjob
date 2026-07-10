<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import * as userApi from '@/api/user'
import AppButton from '@/components/AppButton.vue'
import { ApiError } from '@/utils/request'

const form = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const error = ref('')
const saving = ref(false)

async function changePassword() {
  error.value = ''
  if (!form.oldPassword) {
    error.value = '请输入当前密码'
    return
  }
  if (form.newPassword.length < 6 || form.newPassword.length > 32) {
    error.value = '新密码长度需为 6-32 位'
    return
  }
  if (form.newPassword !== form.confirm) {
    error.value = '两次输入的新密码不一致'
    return
  }
  saving.value = true
  try {
    await userApi.changePassword({
      oldPassword: form.oldPassword,
      newPassword: form.newPassword,
    })
    ElMessage.success('密码已修改，下次登录请使用新密码')
    form.oldPassword = ''
    form.newPassword = ''
    form.confirm = ''
  } catch (err) {
    if (err instanceof ApiError && err.code === 40000) {
      error.value = '当前密码不正确'
    }
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <section aria-label="安全与密码">
    <header class="section-head">
      <h2 class="section-title">安全 · 密码</h2>
      <p class="section-sub">定期更换密码有助于保护账号安全。</p>
    </header>
    <p v-if="error" class="ea-error-text" role="alert">{{ error }}</p>
    <form class="section-form" novalidate @submit.prevent="changePassword">
      <div class="ea-field">
        <label class="ea-label" for="pwd-old">当前密码</label>
        <input
          id="pwd-old"
          v-model="form.oldPassword"
          class="ea-input"
          type="password"
          autocomplete="current-password"
        />
      </div>
      <div class="ea-field">
        <label class="ea-label" for="pwd-new">新密码</label>
        <input
          id="pwd-new"
          v-model="form.newPassword"
          class="ea-input"
          type="password"
          autocomplete="new-password"
          placeholder="6-32 位"
        />
      </div>
      <div class="ea-field">
        <label class="ea-label" for="pwd-confirm">确认新密码</label>
        <input
          id="pwd-confirm"
          v-model="form.confirm"
          class="ea-input"
          type="password"
          autocomplete="new-password"
        />
      </div>
      <AppButton type="submit" variant="secondary" :loading="saving">更新密码</AppButton>
    </form>
  </section>
</template>

<style scoped>
.section-head {
  padding-bottom: 16px;
  margin-bottom: 24px;
  border-bottom: 1px solid var(--border-200);
}

.section-title {
  font-family: var(--font-display);
  font-size: 20px;
  font-weight: 700;
  color: var(--text-900);
}

.section-sub {
  margin-top: 6px;
  font-size: 13px;
  color: var(--text-500);
}

.section-form { max-width: 420px; }
</style>
