<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ArrowRight, BookMarked, CalendarClock, Camera, Check, CircleX, History, LoaderCircle, ShieldCheck, UserRound } from 'lucide-vue-next'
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
const dirty = computed(() => form.nickname !== (user.value?.nickname ?? '') || form.bio !== (user.value?.bio ?? ''))
const joinedDays = computed(() => {
  const joined = Date.parse(user.value?.createdAt ?? '')
  return Number.isFinite(joined) ? Math.max(1, Math.floor((Date.now() - joined) / 86400000) + 1) : null
})
const roleName = computed(() => user.value?.role === 'ROLE_ADMIN' ? '管理员' : '学员')
const learningMetrics = computed(() => stats.value ? [
  { value: stats.value.totalAnswered, label: '累计答题', unit: '题' },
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
  <div class="profile-page">
    <section class="identity-banner" aria-label="个人资料与学习概览">
      <div class="identity-person">
        <div class="avatar-wrap"><AuthenticatedImage v-if="user?.avatar && !avatarLoadFailed" :src="user.avatar" alt="当前头像" class="avatar-img" @error="avatarLoadFailed = true" /><span v-else class="avatar-fallback font-display" aria-hidden="true">{{ userStore.displayName.slice(0, 1) }}</span><button type="button" class="avatar-edit" :aria-label="avatarUploading ? '头像上传中' : '更换头像'" :disabled="avatarUploading" @click="pickAvatar"><LoaderCircle v-if="avatarUploading" :size="15" class="is-spinning" /><Camera v-else :size="15" /></button><input ref="avatarInput" type="file" accept="image/jpeg,image/png,image/webp" class="visually-hidden" tabindex="-1" aria-label="上传头像文件" @change="onAvatarChange" /></div>
        <div class="identity-copy"><div class="identity-title"><h1 class="font-display">{{ userStore.displayName }}</h1><span class="role-badge">{{ roleName }}</span></div><p class="identity-username font-mono">@{{ user?.username || '—' }}</p><p class="identity-bio">{{ user?.bio || '写一句自我介绍，记录你的学习方向。' }}</p><span class="avatar-hint">点击相机更换头像 · JPG / PNG / WebP，≤ 2 MB</span></div>
      </div>
      <section class="learning-rail" aria-label="学习概览" :aria-busy="statsLoading">
        <dl class="identity-metrics">
          <div v-if="joinedDays !== null" class="learning-metric joined-days"><dt>加入天数</dt><dd>{{ joinedDays }}<span>天</span></dd></div>
          <template v-if="stats"><div v-for="metric in learningMetrics" :key="metric.label" class="learning-metric"><dt>{{ metric.label }}</dt><dd>{{ metric.value.toLocaleString('zh-CN') }}<span>{{ metric.unit }}</span></dd></div></template>
        </dl>
        <p v-if="!stats && statsLoading" class="stats-message" role="status">正在读取学习概览…</p>
        <p v-else-if="!stats" class="stats-message" role="status">{{ statsFailed ? '学习概览加载失败' : '暂无学习概览' }}<button type="button" @click="loadStats">重新加载</button></p>
      </section>
    </section>
    <div class="profile-grid">
      <div class="profile-details">
        <section class="profile-section"><div class="section-heading"><h2 class="font-display">基本资料</h2><span class="font-mono">PROFILE DETAILS</span></div><p class="section-description">让老师与同学更好地认识你。</p>
          <form id="profile-form" class="section-form" @submit.prevent="save"><div class="ea-field"><label class="ea-label" for="profile-nickname">展示昵称 <span>选填</span></label><input id="profile-nickname" v-model="form.nickname" class="ea-input" type="text" maxlength="50" placeholder="展示用昵称" :disabled="saving" /><p class="field-hint">选填，最多 50 个字符；留空时显示用户名。</p></div><div class="ea-field"><label class="ea-label" for="profile-bio">个人简介</label><textarea id="profile-bio" v-model="form.bio" class="ea-input bio-input" maxlength="200" rows="4" placeholder="介绍你的学习方向、兴趣，或近期目标…" :disabled="saving" /><p class="bio-footer"><span>一句自我介绍，也是一份学习宣言。</span><span class="font-mono">{{ form.bio.length }} / 200</span></p></div><div class="form-actions"><AppButton type="submit" :loading="saving"><Check :size="16" />保存资料</AppButton><AppButton variant="secondary" :disabled="saving || !dirty" @click="resetForm">取消修改</AppButton><span v-if="dirty" class="unsaved-label" role="status">有未保存的修改</span></div></form>
        </section>
        <section class="profile-section account-section"><div class="section-heading"><h2 class="font-display">账号档案</h2><span class="font-mono">ACCOUNT RECORD</span></div><dl class="account-list"><div><dt>用户标识</dt><dd class="font-mono">{{ user?.id ?? '—' }}</dd></div><div><dt>用户名</dt><dd class="font-mono">@{{ user?.username || '—' }}</dd></div><div><dt>账号角色</dt><dd>{{ roleName }}</dd></div><div><dt>加入学院</dt><dd class="font-mono">{{ user?.createdAt?.slice(0, 10) || '—' }}</dd></div></dl></section>
      </div>
      <aside class="profile-aside" aria-label="学习与账号快捷入口"><section class="wrong-action"><h2><CircleX :size="18" />待攻克错题行动</h2><div class="wrong-action-body"><div><strong class="font-display">{{ stats?.wrongCount ?? '—' }} <small>题待攻克</small></strong><p>从错题中找到下一步方向</p></div><RouterLink to="/study/wrong-book">去攻坚<ArrowRight :size="14" /></RouterLink></div></section><section class="quick-section"><h3>快捷学习入口</h3><RouterLink to="/study/review"><CalendarClock :size="17" /><span>前往今日复习</span><ArrowRight :size="14" /></RouterLink><RouterLink to="/study/favorites"><BookMarked :size="17" /><span>我的收藏</span><ArrowRight :size="14" /></RouterLink><RouterLink to="/study/wrong-book"><CircleX :size="17" /><span>待攻克错题</span><span v-if="stats" class="quick-count font-mono">{{ stats.wrongCount }}</span><ArrowRight :size="14" /></RouterLink><RouterLink to="/study/records"><History :size="17" /><span>学习记录</span><ArrowRight :size="14" /></RouterLink></section><section class="security-note"><ShieldCheck :size="18" /><div><h3>账号与安全</h3><p>管理密码、绑定信息与登录记录。</p><RouterLink to="/settings/security">前往安全设置<ArrowRight :size="13" /></RouterLink></div></section></aside>
    </div>
    <footer class="profile-footer"><span>求知有径，成长无界。</span><span class="font-mono">ELITE ACADEMY · PERSONAL ARCHIVE</span></footer>
  </div>
</template>

<style scoped>
.profile-page { max-width: 1600px; padding: 48px clamp(40px, 4.5vw, 86px) 26px; margin: 0 auto; }
.profile-heading { padding-bottom: 27px; border-bottom: 1px solid var(--border-200); }
.eyebrow { color: var(--primary-600); letter-spacing: .17em; font-size: 10px; font-weight: 700; margin-bottom: 9px; }
h1 { font-size: 34px; color: var(--text-900); font-weight: 900; line-height: 1.4; }
.profile-heading > p:last-child { color: var(--text-500); font-size: 13px; margin-top: 10px; }
.identity-banner { display: flex; align-items: center; gap: 25px; padding: 33px 0; }
.avatar-wrap { position: relative; flex-shrink: 0; }
.avatar-img, .avatar-fallback { width: 88px; height: 88px; border-radius: 50%; }
.avatar-img { object-fit: cover; }
.avatar-fallback { display: grid; place-items: center; background: var(--primary-100); color: var(--primary-700); font-size: 34px; font-weight: 900; border: 4px solid var(--bg-page); }
.avatar-edit { position: absolute; right: 0; bottom: 0; display: grid; place-items: center; width: 29px; height: 29px; border-radius: 50%; background: var(--primary-600); color: var(--on-dark); border: 3px solid var(--bg-surface); }
.avatar-edit:disabled { opacity: .6; cursor: default; }
.identity-copy { min-width: 0; flex: 1; }
.identity-title { display: flex; gap: 13px; align-items: center; }
.identity-title h2 { font-size: 25px; font-weight: 800; color: var(--text-900); overflow-wrap: anywhere; }
.role-badge { flex-shrink: 0; padding: 2px 9px; border-radius: 4px; background: var(--accent-100); color: var(--text-700); font-size: 10px; }
.identity-username { color: var(--text-500); font-size: 11px; margin-top: 3px; overflow-wrap: anywhere; }
.identity-bio { font-size: 12px; color: var(--text-700); margin-top: 8px; line-height: 1.8; overflow-wrap: anywhere; white-space: pre-wrap; }
.avatar-hint { display: block; font-size: 9px; color: var(--text-500); margin-top: 7px; }
.stats-message { grid-column: 1 / -1; text-align: center; font-size: 12px; color: var(--text-500); padding: 16px; }
.stats-message button { color: var(--primary-600); text-decoration: underline; margin-left: 10px; }
.profile-grid { display: grid; grid-template-columns: minmax(0, 1fr) 270px; gap: clamp(40px, 5vw, 90px); margin-top: 39px; }
.profile-section { padding-bottom: 30px; border-bottom: 1px solid var(--border-200); }
.section-heading { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.section-heading h2 { font-size: 20px; color: var(--text-900); font-weight: 800; }
.section-heading > span { color: var(--text-500); font-size: 9px; letter-spacing: .08em; }
.section-description { margin: 9px 0 23px; font-size: 12px; color: var(--text-500); }
.ea-label { font-size: 12px; margin-bottom: 9px; }
.ea-label > span { font-weight: 400; color: var(--text-500); margin-left: 10px; font-size: 10px; }
.ea-input { border-radius: 6px; background: var(--bg-page); min-height: 44px; }
.ea-input:disabled { opacity: .65; }
.field-hint { font-size: 10px; margin-top: 7px; color: var(--text-500); }
.bio-input { padding: 12px 14px; height: auto; resize: vertical; line-height: 1.8; font-family: var(--font-body); min-height: 118px; }
.bio-footer { display: flex; justify-content: space-between; gap: 10px; margin-top: 7px; font-size: 10px; color: var(--text-500); }
.form-actions { display: flex; align-items: center; gap: 15px; margin-top: 25px; flex-wrap: wrap; }
.profile-page :deep(.app-btn) { border-radius: 6px; }
.unsaved-label { font-size: 10px; color: var(--accent-700); }
.account-section { padding-top: 26px; border-bottom: none; }
.account-list { display: grid; grid-template-columns: 1fr 1fr; column-gap: 30px; margin-top: 15px; }
.account-list > div { display: flex; gap: 15px; padding: 13px 0; border-bottom: 1px solid var(--border-200); font-size: 11px; }
.account-list dt { color: var(--text-500); min-width: 56px; }
.account-list dd { color: var(--text-700); overflow-wrap: anywhere; }
.continue-panel { background: var(--primary-50); padding: 25px; border-radius: 9px; border: 1px solid var(--border-200); }
.panel-icon { display: block; color: var(--primary-600); margin-bottom: 23px; }
.continue-panel .eyebrow { font-size: 9px; }
.continue-panel h2 { font-size: 21px; line-height: 1.6; font-weight: 800; color: var(--primary-700); }
.continue-panel > p:not(.eyebrow) { font-size: 12px; line-height: 1.9; color: var(--text-500); margin-top: 12px; }
.continue-link { display: flex; justify-content: space-between; align-items: center; border-radius: 6px; background: var(--primary-600); color: var(--on-dark); padding: 12px 15px; font-size: 12px; margin-top: 24px; }
.continue-link:hover { background: var(--primary-700); }
.quick-section { margin-top: 28px; }
.quick-section h3 { color: var(--text-700); font-size: 12px; font-weight: 700; margin-bottom: 12px; }
.quick-section > a { display: flex; align-items: center; gap: 11px; font-size: 11px; color: var(--text-500); padding: 13px 0; border-bottom: 1px solid var(--border-200); }
.quick-section > a > span:first-of-type { flex: 1; }
.quick-section > a:hover { color: var(--primary-600); }
.quick-count { color: var(--accent-700); }
.security-note { display: flex; gap: 12px; margin-top: 26px; color: var(--text-500); }
.security-note > svg { flex-shrink: 0; }
.security-note h3 { color: var(--text-700); font-size: 12px; font-weight: 700; }
.security-note p { font-size: 10px; margin-top: 7px; line-height: 1.8; }
.security-note a { display: flex; align-items: center; gap: 5px; font-size: 10px; color: var(--primary-600); margin-top: 10px; }
.profile-footer { display: flex; justify-content: space-between; gap: 20px; padding-top: 18px; border-top: 1px solid var(--border-200); color: var(--text-500); font-size: 10px; margin-top: 10px; }
.profile-footer .font-mono { font-size: 9px; letter-spacing: .04em; }
.is-spinning { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (max-width: 1400px) { .profile-page { padding-top: 36px; } .profile-grid { grid-template-columns: minmax(0, 1fr) 235px; gap: 36px; } .continue-panel { padding: 21px; } }

/* 参考稿的连续身份横幅、指标带与分栏工作区。 */
.profile-page { --profile-on-action: #fff; max-width: none; padding: 0; }
.identity-banner { display: grid; grid-template-columns: minmax(260px, .9fr) minmax(0, 1.3fr); gap: 40px; padding: 36px clamp(36px, 3.5vw, 68px); background: var(--bg-page); border-bottom: 1px solid var(--border-200); }
.identity-person { display: flex; align-items: center; gap: 24px; min-width: 0; }
.learning-rail { min-width: 0; padding-left: 32px; border-left: 1px solid var(--border-200); }
.identity-metrics { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 24px 28px; margin: 0; }
.learning-metric { min-width: 0; }
.learning-metric dt { margin-bottom: 6px; color: var(--text-500); font-size: 13px; }
.learning-metric dd { margin: 0; color: var(--text-900); font-size: 26px; font-weight: 600; line-height: 1.4; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
.learning-metric dd > span { margin-left: 4px; font-size: 12px; font-weight: 400; color: var(--text-500); }
.joined-days dd { color: var(--primary-700); }
.identity-title h1 { font-size: 28px; line-height: 1.5; font-weight: 800; color: var(--text-900); overflow-wrap: anywhere; }
.identity-username { font-size: 13px; }
.identity-bio { font-size: 14px; }
.avatar-hint { font-size: 11px; }
.role-badge { font-size: 12px; }
.profile-grid { margin: 0; grid-template-columns: minmax(0, 1fr) minmax(275px, 29%); gap: 0; }
.profile-details { padding: 38px clamp(32px, 3.5vw, 68px); min-width: 0; }
.profile-aside { padding: 38px 28px; background: var(--bg-page); border-left: 1px solid var(--border-200); }
.section-heading h2 { font-size: 20px; }
.section-heading > span { font-size: 10px; }
.section-description { font-size: 13px; }
.ea-label { font-size: 14px; }
.ea-label > span, .field-hint, .bio-footer { font-size: 12px; }
.account-list { grid-template-columns: 1fr; }
.account-list > div { justify-content: space-between; padding: 18px 0; font-size: 14px; border-bottom-style: dashed; }
.account-list dd { text-align: right; }
.quick-section { margin-top: 32px; }
.quick-section h3, .wrong-action h2 { display: flex; align-items: center; gap: 8px; font-size: 16px; font-weight: 700; color: var(--text-900); margin-bottom: 17px; }
.quick-section > a { background: var(--bg-surface); border: 1px solid var(--border-200); border-radius: 6px; padding: 14px; margin-bottom: 10px; font-size: 13px; }
.wrong-action-body { display: flex; justify-content: space-between; align-items: center; gap: 10px; padding: 18px 14px; border-radius: 7px; border: 1px solid color-mix(in srgb, var(--danger-600) 25%, var(--bg-surface)); background: color-mix(in srgb, var(--danger-600) 6%, var(--bg-surface)); }
.wrong-action-body strong { color: var(--danger-600); font-size: 24px; }
.wrong-action-body small { font-size: 16px; }
.wrong-action-body p { font-size: 11px; margin-top: 6px; color: var(--text-700); line-height: 1.6; }
.wrong-action-body a { flex-shrink: 0; display: flex; align-items: center; gap: 5px; background: var(--danger-600); color: var(--profile-on-action); padding: 9px; border-radius: 5px; font-size: 12px; }
.security-note { margin-top: 30px; }
.security-note h3 { font-size: 14px; }.security-note p, .security-note a { font-size: 12px; }
.profile-footer { margin: 0; padding: 20px clamp(36px, 3.5vw, 68px); font-size: 11px; }
@media (max-width: 1400px) { .identity-banner { padding: 32px 36px; } .profile-grid { grid-template-columns: minmax(0, 1fr) 280px; gap: 0; } .profile-page { padding: 0; } .profile-aside { padding: 35px 22px; } }
.profile-page :deep(.app-btn.is-primary) { color: var(--profile-on-action); }
:global(html.dark .profile-page) { --profile-on-action: var(--ink-900); }
@media (max-width: 1100px) { .identity-banner { grid-template-columns: minmax(240px, .85fr) minmax(0, 1fr); gap: 24px; padding-inline: 28px; } .identity-person { gap: 16px; } .learning-rail { padding-left: 24px; } .identity-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 18px 16px; } }
@media (max-width: 800px) { .identity-banner { grid-template-columns: minmax(0, 1fr); } .learning-rail { padding: 24px 0 0; border-left: 0; border-top: 1px solid var(--border-200); } .identity-metrics { grid-template-columns: repeat(3, minmax(0, 1fr)); } .profile-grid { grid-template-columns: minmax(0, 1fr); } .profile-aside { border-left: 0; border-top: 1px solid var(--border-200); } }
</style>
