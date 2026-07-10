<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import * as userApi from '@/api/user'
import AppButton from '@/components/AppButton.vue'
import { useUserStore } from '@/stores/user'

const userStore = useUserStore()

const form = reactive({
  nickname: userStore.userInfo?.nickname ?? '',
})
const saving = ref(false)

async function save() {
  saving.value = true
  try {
    const updated = await userApi.updateMe({
      nickname: form.nickname.trim() || undefined,
    })
    userStore.setUser(updated)
    ElMessage.success('资料已保存')
  } catch {
    // 拦截器已 Toast
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <section aria-label="基本资料">
    <header class="section-head">
      <h2 class="section-title">基本资料</h2>
      <p class="section-sub">昵称将显示在顶栏与学习记录中；头像在左侧点击相机角标更换。</p>
    </header>
    <form class="section-form" novalidate @submit.prevent="save">
      <div class="ea-field">
        <label class="ea-label" for="profile-nickname">昵称</label>
        <input
          id="profile-nickname"
          v-model="form.nickname"
          class="ea-input"
          type="text"
          maxlength="50"
          placeholder="展示用昵称"
        />
      </div>
      <AppButton type="submit" :loading="saving">保存资料</AppButton>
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
