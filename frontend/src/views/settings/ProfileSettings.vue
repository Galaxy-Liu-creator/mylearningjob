<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ArrowRight, BookMarked, Camera, Check, CircleX, History, LoaderCircle, ShieldCheck, Upload, UserRound } from 'lucide-vue-next'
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
  if (file.size > 10 * 1024 * 1024) {
    ElMessage.warning('头像不能超过 10MB')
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
const dirty = computed(() => form.nickname !== (user.value?.nickname ?? '') || form.bio !== (user.value?.bio ?? ''))
const joinedDays = computed(() => {
  const joined = Date.parse(user.value?.createdAt ?? '')
  return Number.isFinite(joined) ? Math.max(1, Math.floor((Date.now() - joined) / 86400000) + 1) : null
})
const roleName = computed(() => user.value?.role === 'ROLE_ADMIN' ? '管理员' : '学员')
const learningMetrics = computed(() => stats.value ? [
  { value: stats.value.totalAnswered, label: '累计答题', unit: '题' },
  { value: stats.value.totalResourcesRead ?? 0, label: '已读讲义', unit: '份' },
  { value: stats.value.accuracy, label: '答题正确率', unit: '%' },
  { value: stats.value.streakDays, label: '连续学习', unit: '天' },
  { value: stats.value.favoriteCount, label: '收藏题目', unit: '题' },
  { value: stats.value.wrongCount, label: '待攻克错题', unit: '题' },
] : [])
function resetForm() {
  form.nickname = user.value?.nickname ?? ''
  form.bio = user.value?.bio ?? ''
}


async function save() {
  if (saving.value) return
  saving.value = true
  try {
    const updated = await userApi.updateMe({
      nickname: form.nickname.trim() || undefined,
      bio: form.bio.trim(),
    })
    userStore.setUser(updated)
    resetForm()
    ElMessage.success('资料已保存')
  } catch {
    // 拦截器已 Toast
  } finally {
    saving.value = false
  }
}

/* ---------- 学习概览 ---------- */
const stats = ref<StudyStatsVO | null>(null)
const statsLoading = ref(true)
const statsFailed = ref(false)

async function loadStats() {
  statsLoading.value = true
  statsFailed.value = false
  try {
    stats.value = await studyApi.getStudyStats()
  } catch {
    statsFailed.value = true
  } finally {
    statsLoading.value = false
  }
}
onMounted(loadStats)
</script>

<template>
  <div class="profile-page" data-testid="profile-page">
    <section class="identity-banner" aria-label="个人资料与学习概览">
      <div class="identity-person">
        <div class="avatar-wrap">
          <AuthenticatedImage v-if="user?.avatar && !avatarLoadFailed" :src="user.avatar" alt="当前头像" class="avatar-img" @error="avatarLoadFailed = true" />
          <span v-else class="avatar-fallback" aria-hidden="true"><UserRound :size="36" :stroke-width="1.5" /></span>
          <button type="button" class="avatar-edit" :aria-label="avatarUploading ? '头像上传中' : '更换头像'" :disabled="avatarUploading" title="JPG / PNG / WebP，最大 10 MB" @click="pickAvatar"><LoaderCircle v-if="avatarUploading" :size="15" class="is-spinning" aria-hidden="true" /><Camera v-else :size="15" aria-hidden="true" /></button>
          <input ref="avatarInput" type="file" accept="image/jpeg,image/png,image/webp" class="visually-hidden" tabindex="-1" aria-label="上传头像文件" @change="onAvatarChange" />
        </div>
        <div class="identity-copy"><h1 class="font-display">{{ userStore.displayName }}</h1><p class="identity-username">@{{ user?.username || '—' }}</p></div>
      </div>
      <section class="learning-rail" aria-label="学习概览" :aria-busy="statsLoading">
        <dl class="identity-metrics">
          <div v-if="joinedDays !== null" class="learning-metric"><dt>加入天数</dt><dd>{{ joinedDays }}<span>天</span></dd></div>
          <template v-if="stats"><div v-for="metric in learningMetrics" :key="metric.label" class="learning-metric"><dt>{{ metric.label }}</dt><dd>{{ metric.value.toLocaleString('zh-CN') }}<span>{{ metric.unit }}</span></dd></div></template>
        </dl>
        <p v-if="!stats && statsLoading" class="stats-message" role="status">正在读取学习概览…</p>
        <p v-else-if="!stats" class="stats-message" role="status">{{ statsFailed ? '学习概览加载失败' : '暂无学习概览' }}<button type="button" @click="loadStats">重新加载</button></p>
      </section>
    </section>
    <div class="profile-grid">
      <section class="profile-details learning-panel glass-surface" aria-labelledby="profile-details-title">
        <h2 id="profile-details-title" class="font-display">基本资料</h2>
        <form id="profile-form" @submit.prevent="save">
          <div class="ea-field"><label class="ea-label" for="profile-nickname">展示昵称</label><input id="profile-nickname" v-model="form.nickname" class="ea-input" type="text" maxlength="50" placeholder="展示用昵称" :disabled="saving" aria-describedby="nickname-hint" /><p id="nickname-hint" class="field-hint">选填，最多 50 个字符；留空时显示用户名。</p></div>
          <div class="ea-field"><label class="ea-label" for="profile-bio">个人简介</label><textarea id="profile-bio" v-model="form.bio" class="ea-textarea" maxlength="200" rows="4" placeholder="介绍你的学习方向或兴趣" :disabled="saving" aria-describedby="bio-count" /><p id="bio-count" class="bio-footer">{{ form.bio.length }} / 200</p></div>
          <div class="form-actions"><AppButton type="submit" :loading="saving"><Check :size="16" aria-hidden="true" />保存资料</AppButton><AppButton variant="secondary" :disabled="saving || !dirty" @click="resetForm">取消修改</AppButton><span v-if="dirty" class="unsaved-label" role="status">有未保存的修改</span></div>
        </form>
      </section>
      <aside class="profile-aside" aria-label="学习与账号快捷入口">
        <section class="quick-section learning-panel glass-surface"><h2>快捷入口</h2><RouterLink to="/study/favorites"><BookMarked :size="17" aria-hidden="true" /><span>我的收藏</span><ArrowRight :size="14" aria-hidden="true" /></RouterLink><RouterLink to="/study/wrong-book"><CircleX :size="17" aria-hidden="true" /><span>错题本</span><span v-if="stats" class="quick-count">{{ stats.wrongCount }}</span><ArrowRight :size="14" aria-hidden="true" /></RouterLink><RouterLink to="/study/records"><History :size="17" aria-hidden="true" /><span>学习记录</span><ArrowRight :size="14" aria-hidden="true" /></RouterLink><RouterLink to="/import/upload"><Upload :size="17" aria-hidden="true" /><span>资料入库</span><ArrowRight :size="14" aria-hidden="true" /></RouterLink></section>
        <section class="security-note learning-panel glass-surface"><h2><ShieldCheck :size="18" aria-hidden="true" />账号与安全</h2><dl><div><dt>账号角色</dt><dd>{{ roleName }}</dd></div><div><dt>邮箱绑定</dt><dd>{{ user?.email ? '已绑定' : '未绑定' }}</dd></div></dl><RouterLink to="/settings/security">管理账号安全<ArrowRight :size="14" aria-hidden="true" /></RouterLink><details><summary>账号信息</summary><dl><div><dt>用户标识</dt><dd>{{ user?.id ?? '—' }}</dd></div><div><dt>用户名</dt><dd>@{{ user?.username || '—' }}</dd></div></dl></details></section>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.profile-page { padding: 24px clamp(24px, 2.7vw, 48px) 40px; max-width: 1480px; margin-inline: auto; }
.identity-banner { overflow: hidden; border: 1px solid var(--border-200); border-radius: 10px; background: var(--bg-surface); }
.identity-person { display: flex; align-items: center; gap: 24px; min-height: 178px; padding: 32px; background: linear-gradient(90deg, rgba(248, 248, 250, 0.88), rgba(244, 244, 246, 0.36)), url('/profile-art/mountains.png') center 46% / cover; }
:global(html.dark .identity-person) { background-image: linear-gradient(90deg, rgba(9, 9, 11, 0.84), rgba(14, 14, 17, 0.44)), url('/profile-art/mountains.png'); }
.avatar-wrap { position: relative; width: 84px; height: 84px; flex-shrink: 0; }
.avatar-img, .avatar-fallback { display: block; width: 84px; height: 84px; border-radius: 50%; border: 4px solid var(--bg-surface); }
.avatar-img { object-fit: cover; }
.avatar-fallback { display: grid; place-items: center; color: var(--text-500); background: var(--bg-surface); }
.avatar-edit { position: absolute; bottom: 0; right: 0; display: grid; place-items: center; width: 28px; height: 28px; border: 2px solid var(--bg-surface); border-radius: 50%; color: var(--btn-primary-fg); background: var(--btn-primary-bg); box-shadow: var(--btn-primary-shadow); }
.avatar-edit:disabled { opacity: .6; cursor: wait; }
.identity-copy { min-width: 0; }
.identity-copy h1 { font-size: 28px; overflow-wrap: anywhere; }
.identity-username { margin-top: 6px; color: var(--text-700); font-size: 13px; overflow-wrap: anywhere; }
:global(html.dark .identity-copy) { color: #fff; }
:global(html.dark .identity-copy h1) { color: #fff; }
:global(html.dark .identity-username) { color: #e7f0ed; }
.learning-rail { padding: 22px 12px; }
.identity-metrics { display: grid; grid-template-columns: repeat(7, minmax(0, 1fr)); }
.learning-metric { display: flex; flex-direction: column-reverse; gap: 6px; min-width: 0; text-align: center; padding-inline: 10px; border-left: 1px solid var(--border-200); }
.learning-metric:first-child { border: 0; }
.learning-metric dt { color: var(--text-700); font-size: 12px; }
.learning-metric dd { color: var(--text-900); font: 600 25px/1.3 var(--font-display); overflow-wrap: anywhere; font-variant-numeric: tabular-nums; }
.learning-metric dd span { margin-left: 4px; font: 12px var(--font-body); }
.stats-message { text-align: center; font-size: 13px; padding: 12px; }
.stats-message button { margin-left: 10px; color: var(--primary-700); text-decoration: underline; }
.profile-grid { display: grid; grid-template-columns: minmax(0, 1fr) minmax(250px, 29%); gap: 20px; margin-top: 20px; align-items: stretch; }
.profile-details { display: flex; flex-direction: column; padding: 26px; min-width: 0; }
.profile-details form { display: flex; flex-direction: column; flex: 1; }
.profile-details .ea-field:has(textarea) { flex: 1; display: flex; flex-direction: column; }
.profile-details textarea { flex: 1; min-height: 120px; }
.profile-details h2 { font-size: 19px; margin-bottom: 24px; }
.profile-details .ea-input, .profile-details .ea-textarea { background: var(--bg-surface); }
.profile-details .ea-field { margin-bottom: 22px; }
.field-hint, .bio-footer { font-size: 12px; color: var(--text-500); margin-top: 7px; }
.bio-footer { text-align: right; }
.form-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; margin-top: auto; }
.unsaved-label { font-size: 12px; color: var(--workspace-gold); }
.profile-aside { display: grid; grid-template-rows: minmax(min-content, 1fr) auto; gap: 18px; min-width: 0; }
.quick-section, .security-note { padding: 22px; }
.profile-aside h2 { display: flex; align-items: center; gap: 10px; font-size: 16px; margin-bottom: 12px; }
.quick-section > a { display: flex; align-items: center; gap: 10px; padding-block: 12px; border-bottom: 1px solid var(--border-200); font-size: 13px; color: var(--text-700); }
.quick-section > a:last-child { border: 0; }
.quick-section > a > span:first-of-type { flex: 1; }
.quick-section > a:hover { color: var(--primary-700); }
.quick-count { color: var(--workspace-gold); font-variant-numeric: tabular-nums; }
.security-note dl > div { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; padding-block: 7px; font-size: 12px; }
.security-note dt { color: var(--text-500); flex-shrink: 0; }
.security-note dd { overflow-wrap: anywhere; text-align: right; }
.security-note > a { display: inline-flex; align-items: center; gap: 8px; margin-block: 12px; font-size: 13px; }
.security-note details { border-top: 1px solid var(--border-200); padding-top: 12px; font-size: 12px; }
.security-note summary { cursor: pointer; }
.is-spinning { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (max-width: 1180px) { .profile-page { padding-inline: 24px; } .profile-grid { grid-template-columns: minmax(0, 1fr) 240px; } .profile-details, .quick-section, .security-note { padding: 20px; } .learning-metric dd { font-size: 22px; } }
@media (max-width: 880px) { .identity-person { padding: 24px; } .identity-metrics { grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 20px 0; } .learning-metric:nth-child(4) { border: 0; } .profile-grid { grid-template-columns: minmax(0, 1fr); } .profile-aside { grid-template-columns: repeat(2, minmax(0, 1fr)); grid-template-rows: auto; } }
@media (max-width: 620px) { .profile-aside { grid-template-columns: minmax(0, 1fr); } }
@media (prefers-reduced-motion: reduce) { .is-spinning { animation: none; } }
</style>
