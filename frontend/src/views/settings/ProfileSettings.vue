<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Camera } from 'lucide-vue-next'
import * as userApi from '@/api/user'
import * as studyApi from '@/api/study'
import type { StudyStatsVO } from '@/types/api'
import AppButton from '@/components/AppButton.vue'
import AuthenticatedImage from '@/components/AuthenticatedImage.vue'
import { useUserStore } from '@/stores/user'

const userStore = useUserStore()
const user = computed(() => userStore.userInfo)

/* ---------- 头像 ---------- */
const avatarInput = ref<HTMLInputElement | null>(null)
const avatarUploading = ref(false)
const avatarLoadFailed = ref(false)

watch(() => user.value?.avatar, () => {
  avatarLoadFailed.value = false
})

function pickAvatar() {
  avatarInput.value?.click()
}

async function onAvatarChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (!/^image\/(jpeg|png|webp)$/.test(file.type)) {
    ElMessage.warning('仅支持 jpg / png / webp 格式')
    return
  }
  if (file.size > 2 * 1024 * 1024) {
    ElMessage.warning('头像不能超过 2MB')
    return
  }
  avatarUploading.value = true
  try {
    const { url } = await userApi.uploadAvatar(file)
    if (userStore.userInfo) {
      userStore.setUser({ ...userStore.userInfo, avatar: url })
    }
    ElMessage.success('头像已更新')
  } catch {
    // 拦截器已 Toast
  } finally {
    avatarUploading.value = false
  }
}

/* ---------- 昵称 + 简介 ---------- */
const form = reactive({
  nickname: user.value?.nickname ?? '',
  bio: user.value?.bio ?? '',
})
const saving = ref(false)

async function save() {
  saving.value = true
  try {
    const updated = await userApi.updateMe({
      nickname: form.nickname.trim() || undefined,
      bio: form.bio.trim(),
    })
    userStore.setUser(updated)
    ElMessage.success('资料已保存')
  } catch {
    // 拦截器已 Toast
  } finally {
    saving.value = false
  }
}

/* ---------- 学习概览 ---------- */
const stats = ref<StudyStatsVO | null>(null)

onMounted(async () => {
  try {
    stats.value = await studyApi.getStudyStats()
  } catch {
    // 拦截器已 Toast
  }
})
</script>

<template>
  <div class="profile-settings">
    <header class="page-head">
      <h1 class="page-title font-display">个人资料</h1>
      <p class="page-sub">维护您的学术身份信息。</p>
    </header>

    <!-- 头像 -->
    <section class="settings-section" aria-label="头像">
      <h2 class="sec-title">头像</h2>
      <div class="avatar-row">
        <div class="avatar-wrap">
          <AuthenticatedImage
            v-if="user?.avatar && !avatarLoadFailed"
            :src="user.avatar"
            alt="当前头像"
            class="avatar-img"
            @error="avatarLoadFailed = true"
          />
          <span v-else class="avatar-fallback" aria-hidden="true">{{ userStore.displayName.slice(0, 1) }}</span>
          <button
            type="button"
            class="avatar-edit"
            aria-label="更换头像"
            :disabled="avatarUploading"
            @click="pickAvatar"
          >
            <Camera :size="14" :stroke-width="2" />
          </button>
          <input
            ref="avatarInput"
            type="file"
            accept="image/jpeg,image/png,image/webp"
            class="visually-hidden"
            @change="onAvatarChange"
          />
        </div>
        <p class="avatar-hint">支持 jpg / png / webp，不超过 2MB。</p>
      </div>
    </section>

    <!-- 昵称 + 简介 -->
    <section class="settings-section" aria-label="基本资料">
      <h2 class="sec-title">基本资料</h2>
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
        <div class="ea-field">
          <label class="ea-label" for="profile-bio">个人简介</label>
          <textarea
            id="profile-bio"
            v-model="form.bio"
            class="ea-input bio-input"
            maxlength="200"
            rows="4"
            placeholder="一句话介绍自己（选填）"
          />
          <p class="bio-count">{{ form.bio.length }}/200</p>
        </div>
        <AppButton type="submit" :loading="saving">保存资料</AppButton>
      </form>
    </section>

    <!-- 账号信息（只读） -->
    <section class="settings-section" aria-label="账号信息">
      <h2 class="sec-title">账号信息</h2>
      <dl class="info-list">
        <div class="info-row">
          <dt>用户名</dt>
          <dd class="font-mono">@{{ user?.username }}</dd>
        </div>
        <div class="info-row">
          <dt>角色</dt>
          <dd>{{ user?.role === 'ROLE_ADMIN' ? '管理员' : '学员' }}</dd>
        </div>
        <div class="info-row">
          <dt>注册时间</dt>
          <dd>{{ user?.createdAt?.slice(0, 10) }}</dd>
        </div>
      </dl>
    </section>

    <!-- 学习概览 -->
    <section class="settings-section is-last" aria-label="学习概览">
      <h2 class="sec-title">学习概览</h2>
      <div v-if="stats" class="stats-grid">
        <div class="stat-item">
          <p class="stat-value font-display">{{ stats.totalAnswered }}</p>
          <p class="stat-label">累计答题</p>
        </div>
        <div class="stat-item">
          <p class="stat-value font-display">{{ stats.accuracy }}%</p>
          <p class="stat-label">正确率</p>
        </div>
        <div class="stat-item">
          <p class="stat-value font-display">{{ stats.streakDays }}</p>
          <p class="stat-label">连续学习（天）</p>
        </div>
        <div class="stat-item">
          <p class="stat-value font-display">{{ stats.favoriteCount }}</p>
          <p class="stat-label">收藏题目</p>
        </div>
        <div class="stat-item">
          <p class="stat-value font-display">{{ stats.wrongCount }}</p>
          <p class="stat-label">待攻克错题</p>
        </div>
      </div>
      <p v-else class="stats-loading">统计加载中…</p>
    </section>
  </div>
</template>

<style scoped>
.page-head { margin-bottom: 28px; }
.page-title { font-size: 26px; font-weight: 900; color: var(--text-900); }
.page-sub { margin-top: 6px; font-size: 14px; color: var(--text-500); }

/* 去卡片化：分区之间仅用 1px 分隔线 */
.settings-section {
  padding: 28px 0;
  border-bottom: 1px solid var(--border-200);
}

.settings-section:first-of-type { padding-top: 0; }
.settings-section.is-last { border-bottom: none; }

.sec-title {
  font-size: 16px;
  font-weight: 700;
  color: var(--text-900);
  margin-bottom: 16px;
}

.avatar-row {
  display: flex;
  align-items: center;
  gap: 20px;
}

.avatar-wrap { position: relative; }

.avatar-img,
.avatar-fallback {
  width: 72px;
  height: 72px;
  border-radius: 50%;
}

.avatar-img { object-fit: cover; }

.avatar-fallback {
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--primary-600);
  color: #fff;
  font-size: 28px;
  font-weight: 700;
  font-family: var(--font-display);
}

.avatar-edit {
  position: absolute;
  right: -2px;
  bottom: -2px;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: var(--ink-800);
  color: var(--on-dark);
  border: 2px solid var(--bg-surface);
  transition: background-color var(--dur-fast) var(--ease-out);
}

.avatar-edit:hover:not(:disabled) { background: var(--primary-600); }

.avatar-hint { font-size: 12px; color: var(--text-500); }

.section-form { max-width: 480px; }

.bio-input {
  height: auto;
  padding: 10px 12px;
  resize: vertical;
  line-height: 22px;
  font-family: var(--font-body);
}

.bio-count {
  margin-top: 4px;
  text-align: right;
  font-size: 12px;
  color: var(--text-500);
}

.info-list { max-width: 480px; }

.info-row {
  display: flex;
  align-items: center;
  padding: 12px 0;
  border-bottom: 1px dashed var(--border-200);
  font-size: 14px;
}

.info-row:last-child { border-bottom: none; }

.info-row dt {
  width: 100px;
  flex-shrink: 0;
  color: var(--text-500);
}

.info-row dd { color: var(--text-900); }

.stats-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(120px, 1fr));
  gap: 16px;
  max-width: 640px;
}

.stat-item { text-align: left; }

.stat-value {
  font-size: 24px;
  font-weight: 900;
  color: var(--text-900);
}

.stat-label {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-500);
}

.stats-loading { font-size: 13px; color: var(--text-500); }
</style>
