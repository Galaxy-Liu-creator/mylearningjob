<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { BadgeCheck, CircleAlert, Eye, EyeOff, KeyRound, Mail, Monitor, Plus, Smartphone } from 'lucide-vue-next'
import * as userApi from '@/api/user'
import type { BindingChannel } from '@/api/user'
import type { LoginLogVO } from '@/types/api'
import AppButton from '@/components/AppButton.vue'
import PasswordStrengthMeter from '@/components/auth/PasswordStrengthMeter.vue'
import { usePasswordStrength } from '@/composables/usePasswordStrength'
import { useUserStore } from '@/stores/user'
import { ApiError } from '@/utils/request'
import '@/styles/learning-feedback.css'

/** 手机绑定 UI 暂隐藏（无短信供应商），后端接口保留 */
const SHOW_PHONE_BINDING = false

const router = useRouter()
const userStore = useUserStore()

/* ==================== 修改密码 ==================== */
const pwdForm = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const pwdError = ref('')
const pwdSaving = ref(false)
const pwdField = ref<'old' | 'new' | 'confirm' | null>(null)
const privilegedPassword = computed(() => ['ROLE_ADMIN', 'ROLE_REVIEWER'].includes(userStore.userInfo?.role ?? ''))
const passwordUserInputs = computed(() => [
  userStore.userInfo?.username ?? '',
  userStore.userInfo?.nickname ?? '',
  userStore.userInfo?.email?.split('@')[0] ?? '',
  'Learning', 'EliteAcademy', 'LearningPlatform',
])
const passwordStrength = usePasswordStrength(
  computed(() => pwdForm.newPassword),
  passwordUserInputs,
  () => privilegedPassword.value ? 50 : 35,
)
watch(() => pwdForm.newPassword, () => {
  if (pwdField.value === 'new') {
    pwdError.value = ''
    pwdField.value = null
  }
})
const passwordVisible = reactive({ old: false, new: false, confirm: false })
const passwordFields = [
  { key: 'old' as const, name: 'oldPassword' as const, label: '当前密码', autocomplete: 'current-password' },
  { key: 'new' as const, name: 'newPassword' as const, label: '新密码', autocomplete: 'new-password' },
  { key: 'confirm' as const, name: 'confirm' as const, label: '确认新密码', autocomplete: 'new-password' },
]
function passwordError(message: string, field: typeof pwdField.value = null) {
  pwdError.value = message
  pwdField.value = field
  void nextTick(() => document.getElementById(field ? `pwd-${field}` : 'password-error')?.focus())
}

async function changePassword() {
  if (pwdSaving.value) return
  pwdError.value = ''
  pwdField.value = null
  if (!pwdForm.oldPassword) {
    passwordError('请输入当前密码', 'old')
    return
  }
  if (pwdForm.newPassword.length < 12 || pwdForm.newPassword.length > 128) {
    passwordError('新密码长度需为 12-128 位', 'new')
    return
  }
  if (!/^[A-Za-z0-9#&_]+$/.test(pwdForm.newPassword)) {
    passwordError('仅允许字母、数字及特定字符#&_', 'new')
    return
  }
  if (pwdForm.newPassword !== pwdForm.confirm) {
    passwordError('两次输入的新密码不一致', 'confirm')
    return
  }
  pwdSaving.value = true
  try {
    await passwordStrength.evaluateNow()
    if (!passwordStrength.accountInfoOk.value) {
      passwordError('密码中包含账号或产品信息，请换用无关的组合', 'new')
      return
    }
    if (!passwordStrength.evaluationFailed.value && !passwordStrength.meetsRequirement.value) {
      passwordError(privilegedPassword.value ? '当前账号需达到“很强”，请按健壮性建议调整新密码' : '请按健壮性建议调整新密码，至少达到“强”', 'new')
      return
    }
    await userApi.changePassword({
      oldPassword: pwdForm.oldPassword,
      newPassword: pwdForm.newPassword,
    })
    ElMessage.success('密码已修改，请使用新密码重新登录')
    pwdForm.oldPassword = ''
    pwdForm.newPassword = ''
    pwdForm.confirm = ''
    userStore.clear()
    await router.replace('/login')
  } catch (err) {
    if (err instanceof ApiError && err.code === 40000) {
      passwordError('当前密码不正确', 'old')
    } else if (err instanceof ApiError && err.code >= 40010 && err.code <= 40016) {
      passwordError(err.message, 'new')
    } else {
      passwordError(err instanceof Error ? err.message : '密码修改失败，请重试。')
    }
  } finally {
    pwdSaving.value = false
  }
}

/* ==================== 账号绑定 ==================== */
interface ChannelState {
  editing: boolean
  target: string
  code: string
  sent: boolean
  countdown: number
  timer: number | null
  sending: boolean
  binding: boolean
  error: string
}

function initialState(): ChannelState {
  return {
    editing: false,
    target: '',
    code: '',
    sent: false,
    countdown: 0,
    timer: null,
    sending: false,
    binding: false,
    error: '',
  }
}

const states = reactive<Record<BindingChannel, ChannelState>>({
  EMAIL: initialState(),
  PHONE: initialState(),
})

const channels = computed(() => {
  const user = userStore.userInfo
  return [
    {
      key: 'EMAIL' as BindingChannel,
      label: '邮箱',
      icon: Mail,
      inputType: 'email',
      placeholder: '请输入邮箱地址',
      bound: user?.email ?? null,
      verified: user?.emailVerified ?? false,
    },
    {
      key: 'PHONE' as BindingChannel,
      label: '手机号',
      icon: Smartphone,
      inputType: 'tel',
      placeholder: '请输入 11 位手机号',
      bound: user?.phone ?? null,
      verified: user?.phoneVerified ?? false,
    },
  ].filter((ch) => ch.key !== 'PHONE' || SHOW_PHONE_BINDING)
})

function startEdit(channel: BindingChannel) {
  const s = states[channel]
  stopTimer(s)
  Object.assign(s, initialState())
  s.editing = true
}

function cancelEdit(channel: BindingChannel) {
  const s = states[channel]
  stopTimer(s)
  Object.assign(s, initialState())
}

function stopTimer(s: ChannelState) {
  if (s.timer !== null) {
    window.clearInterval(s.timer)
    s.timer = null
  }
}

function startCountdown(s: ChannelState) {
  s.countdown = 60
  s.timer = window.setInterval(() => {
    s.countdown -= 1
    if (s.countdown <= 0) stopTimer(s)
  }, 1000)
}

async function sendCode(channel: BindingChannel) {
  const s = states[channel]
  if (s.sending || s.binding || s.countdown > 0) return
  s.error = ''
  const target = s.target.trim()
  if (!target) {
    s.error = channel === 'EMAIL' ? '请输入邮箱地址' : '请输入手机号'
    return
  }
  s.sending = true
  try {
    await userApi.sendVerifyCode({ channel, target })
    s.sent = true
    startCountdown(s)
    ElMessage.success('验证码已发送，请查收邮件')
  } catch (err) {
    if (err instanceof ApiError) {
      if (err.code === 42900) {
        s.error = '发送过于频繁，请稍后再试'
        s.sent = true
        startCountdown(s)
      } else {
        s.error = err.message
      }
    } else { s.error = '验证码发送失败，请重试。' }
  } finally {
    s.sending = false
  }
}

async function confirmBind(channel: BindingChannel) {
  const s = states[channel]
  if (s.binding || s.sending) return
  s.error = ''
  if (!s.code.trim()) {
    s.error = '请输入验证码'
    return
  }
  s.binding = true
  try {
    const updated = await userApi.bindAccount({
      channel,
      target: s.target.trim(),
      code: s.code.trim(),
    })
    userStore.setUser(updated)
    stopTimer(s)
    Object.assign(s, initialState())
    ElMessage.success(channel === 'EMAIL' ? '邮箱绑定成功' : '手机号绑定成功')
  } catch (err) {
    if (err instanceof ApiError) {
      s.error = err.code === 40003 ? '验证码错误或已失效' : err.message
    } else { s.error = '绑定失败，请重试。' }
  } finally {
    s.binding = false
  }
}

const unbinding = ref<BindingChannel | null>(null)
async function unbind(channel: BindingChannel, label: string) {
  if (unbinding.value) return
  unbinding.value = channel
  states[channel].error = ''
  try {
    try {
      await ElMessageBox.confirm(`解绑后将无法通过${label}找回账号，确定解绑？`, `解绑${label}`, {
        confirmButtonText: '确定解绑', cancelButtonText: '取消', type: 'warning', customClass: 'security-confirmation',
      })
    } catch { return }
    try {
      const updated = await userApi.unbindAccount(channel)
      userStore.setUser(updated)
      ElMessage.success(`${label}已解绑`)
    } catch (err) { states[channel].error = err instanceof Error ? err.message : '解绑失败，请重试。' }
  } finally { unbinding.value = null }
}

onUnmounted(() => {
  stopTimer(states.EMAIL)
  stopTimer(states.PHONE)
})

/* ==================== 最近登录 ==================== */
const loginLogs = ref<LoginLogVO[]>([])
const logsLoading = ref(true)
const logsError = ref(false)

/** User-Agent 简易归纳：浏览器 · 操作系统 */
function summarizeUa(ua: string | null): string {
  if (!ua) return '未知设备'
  const browser = /Edg\//.test(ua)
    ? 'Edge'
    : /Chrome\//.test(ua)
      ? 'Chrome'
      : /Firefox\//.test(ua)
        ? 'Firefox'
        : /Safari\//.test(ua)
          ? 'Safari'
          : '其他浏览器'
  const os = /Windows/.test(ua) ? 'Windows'
    : /iPhone|iPad/.test(ua) ? 'iOS'
      : /Mac OS/.test(ua) ? 'macOS'
        : /Android/.test(ua) ? 'Android'
          : /Linux/.test(ua) ? 'Linux' : '未知系统'

  return `${browser} / ${os}`
}

function loginTime(value: string | null | undefined) {
  return value ? value.replace('T', ' ').slice(5, 16) : '—'
}

async function loadLogs() {
  logsLoading.value = true
  logsError.value = false
  try { loginLogs.value = await userApi.getLoginLogs() }
  catch { logsError.value = true }
  finally { logsLoading.value = false }
}
onMounted(loadLogs)

/* ==================== 危险区：注销账号 ==================== */
const deleting = ref(false)
const deleteError = ref('')

async function deleteAccount() {
  if (deleting.value) return
  deleteError.value = ''
  let password: string
  try {
    const { value } = await ElMessageBox.prompt(
      '注销后账号将无法恢复，学习记录不再可访问。请输入登录密码确认注销。',
      '注销账号',
      {
        confirmButtonText: '确认注销',
        cancelButtonText: '取消',
        confirmButtonClass: 'el-button--danger',
        customClass: 'security-confirmation',
        inputType: 'password',
        inputPlaceholder: '登录密码',
        inputValidator: (v: string) => (v ? true : '请输入密码'),
        type: 'warning',
      },
    )
    password = value
  } catch {
    return
  }
  deleting.value = true
  try {
    await userApi.deleteAccount(password)
    ElMessage.success('账号已注销')
    userStore.clear()
    router.replace('/login')
  } catch (err) {
    deleteError.value = err instanceof Error ? err.message : '注销失败，请重试。'
  } finally {
    deleting.value = false
  }
}
</script>

<template>
  <div class="learning-page security-settings" data-testid="security-page" :data-state="logsLoading ? 'loading' : logsError ? 'partial' : 'ready'">
    <h1 class="visually-hidden">账号与安全</h1>
    <div class="security-top">
    <section class="security-section password-section" aria-labelledby="password-heading">
      <div class="password-section-head"><div><h2 id="password-heading">修改密码</h2><p>修改成功后，需要重新登录。</p></div><KeyRound :size="20" aria-hidden="true" /></div>
      <form class="security-password-form" novalidate :aria-busy="pwdSaving" @submit.prevent="changePassword">
        <div v-for="field in passwordFields" :key="field.key" class="security-password-field">
          <label :for="`pwd-${field.key}`">{{ field.label }}</label>
          <div class="security-password-input">
            <input :id="`pwd-${field.key}`" v-model="pwdForm[field.name]" class="ea-input" :type="passwordVisible[field.key] ? 'text' : 'password'" :autocomplete="field.autocomplete" :maxlength="field.key === 'old' ? undefined : 128" :aria-invalid="pwdField === field.key" :aria-describedby="[field.key === 'new' ? 'password-rules password-account-policy' : '', field.key === 'new' && pwdForm.newPassword ? 'password-strength' : '', pwdError && (pwdField === field.key || !pwdField) ? 'password-error' : ''].filter(Boolean).join(' ') || undefined" :disabled="pwdSaving" required />
            <button type="button" class="password-visibility" :aria-label="`${passwordVisible[field.key] ? '隐藏' : '显示'}${field.label}`" :aria-pressed="passwordVisible[field.key]" @click="passwordVisible[field.key] = !passwordVisible[field.key]"><EyeOff v-if="passwordVisible[field.key]" :size="18" aria-hidden="true" /><Eye v-else :size="18" aria-hidden="true" /></button>
          </div>
          <p v-if="field.key === 'new'" id="password-rules" class="security-field-help">12–128 位，仅允许字母、数字及 #&amp;_</p>
          <PasswordStrengthMeter
            v-if="field.key === 'new'"
            id="password-strength"
            class="security-password-strength"
            :score="passwordStrength.score.value"
            :level="passwordStrength.level.value"
            :feedback="passwordStrength.feedback.value"
            :evaluating="passwordStrength.evaluating.value"
            :unavailable="passwordStrength.evaluationFailed.value"
            :length-ok="passwordStrength.lengthOk.value"
            :character-set-ok="passwordStrength.characterSetOk.value"
            :account-info-ok="passwordStrength.accountInfoOk.value"
            :character-count="passwordStrength.characterCount.value"
          />
        </div>
        <p v-if="pwdError" id="password-error" class="security-form-error" role="alert" tabindex="-1">{{ pwdError }}</p>
        <div class="password-form-actions"><p id="password-account-policy" class="security-field-help">{{ privilegedPassword ? '管理员与审核员需达到“很强”' : '密码健壮性需达到“强”' }}</p><AppButton type="submit" :loading="pwdSaving" data-testid="password-save">保存新密码</AppButton></div>
      </form>
    </section>
      <aside class="password-policy" aria-labelledby="password-policy-heading">
        <h2 id="password-policy-heading">密码安全要求</h2>
        <dl><div><dt>长度与可用字符</dt><dd>12–128 位，可使用大小写英文字母、数字及 #&amp;_，不接受空格或其他字符。</dd></div><div><dt>避免关联账号信息</dt><dd>不要包含用户名、昵称、邮箱前缀或 EliteAcademy 等产品信息。</dd></div><div><dt>达到健壮性等级</dt><dd>管理员与审核员需达到“很强”；普通账号至少达到“强”。</dd></div><div><dt>检查已泄露密码</dt><dd>提交时由服务端进行泄露密码检查，本地强度结果不替代服务端校验。</dd></div></dl>
      </aside>
    </div>
    <section class="security-section binding-section" aria-labelledby="binding-heading">
      <h2 id="binding-heading">邮箱绑定</h2>
      <div class="security-binding-list">
        <article v-for="ch in channels" :key="ch.key" class="binding-row" :data-channel="ch.key">
          <div class="binding-main">
            <component :is="ch.icon" :size="22" class="binding-icon" aria-hidden="true" />
            <div class="binding-info"><div class="binding-title"><h3>{{ ch.label }}</h3><span v-if="ch.bound" class="binding-status" :class="ch.verified ? 'is-verified' : 'is-unverified'"><BadgeCheck v-if="ch.verified" :size="14" aria-hidden="true" /><CircleAlert v-else :size="14" aria-hidden="true" />{{ ch.verified ? '已验证' : '未验证' }}</span><span v-else class="binding-status is-unbound">未绑定</span></div><p class="binding-value">{{ ch.bound || `绑定${ch.label}后，可用于找回账号。` }}</p></div>
            <div v-if="!states[ch.key].editing" class="binding-actions"><template v-if="ch.bound"><button v-if="!ch.verified" type="button" class="learning-text-link" data-testid="binding-verify" @click="startEdit(ch.key)">去验证</button><button type="button" class="learning-text-link" data-testid="binding-change" :disabled="unbinding !== null" @click="startEdit(ch.key)">更换{{ ch.label }}</button><button type="button" class="learning-text-link binding-unbind" data-testid="binding-unbind" :disabled="unbinding !== null" @click="unbind(ch.key, ch.label)">{{ unbinding === ch.key ? '处理中…' : '解绑' }}</button></template><AppButton v-else size="sm" variant="secondary" data-testid="binding-start" @click="startEdit(ch.key)"><Plus :size="15" aria-hidden="true" />绑定{{ ch.label }}</AppButton></div>
          </div>
          <form v-if="states[ch.key].editing" class="binding-form" novalidate :aria-busy="states[ch.key].binding || states[ch.key].sending" @submit.prevent="confirmBind(ch.key)">
            <label :for="`binding-target-${ch.key}`">完整{{ ch.label }}地址</label>
            <div class="binding-form-row"><input :id="`binding-target-${ch.key}`" v-model="states[ch.key].target" class="ea-input" :type="ch.inputType" :autocomplete="ch.key === 'EMAIL' ? 'email' : 'tel'" :placeholder="ch.placeholder" :aria-describedby="states[ch.key].error ? `binding-error-${ch.key}` : undefined" :disabled="states[ch.key].sent && states[ch.key].countdown > 0 || states[ch.key].binding" required /><AppButton size="sm" variant="secondary" :loading="states[ch.key].sending" :disabled="states[ch.key].countdown > 0 || states[ch.key].binding" data-testid="binding-send-code" @click="sendCode(ch.key)">{{ states[ch.key].countdown > 0 ? `${states[ch.key].countdown}s 后重发` : states[ch.key].sent ? '重新发送' : '发送验证码' }}</AppButton></div>
            <template v-if="states[ch.key].sent"><label :for="`binding-code-${ch.key}`">验证码</label><div class="binding-form-row"><input :id="`binding-code-${ch.key}`" v-model="states[ch.key].code" class="ea-input" type="text" inputmode="numeric" autocomplete="one-time-code" maxlength="6" placeholder="6 位验证码" :aria-describedby="states[ch.key].error ? `binding-error-${ch.key}` : undefined" :disabled="states[ch.key].binding" required /><AppButton size="sm" type="submit" :loading="states[ch.key].binding" data-testid="binding-confirm">确认绑定</AppButton></div></template>
            <p v-if="states[ch.key].error" :id="`binding-error-${ch.key}`" class="security-form-error" role="alert">{{ states[ch.key].error }}</p>
            <button type="button" class="learning-text-link" data-testid="binding-cancel" :disabled="states[ch.key].binding || states[ch.key].sending" @click="cancelEdit(ch.key)">取消</button>
          </form>
          <p v-else-if="states[ch.key].error" class="security-form-error" role="alert">{{ states[ch.key].error }}</p>
        </article>
      </div>
    </section>
    <section class="security-section login-section" aria-labelledby="login-log-heading">
      <div class="login-section-head"><h2 id="login-log-heading">最近登录</h2><span>最近 5 次</span></div>
      <p v-if="logsLoading" class="security-empty" role="status">加载中…</p>
      <div v-else-if="logsError" class="learning-error" role="alert"><span>登录记录加载失败。</span><button type="button" class="learning-button is-outline" data-testid="login-logs-retry" @click="loadLogs">重新加载</button></div>
      <p v-else-if="!loginLogs.length" class="security-empty">暂无登录记录</p>
      <div v-else class="security-logs-wrap"><table class="security-logs"><caption class="security-sr-only">最近五次登录记录</caption><thead><tr><th scope="col">登录设备</th><th scope="col">IP 地址</th><th scope="col">登录时间</th></tr></thead><tbody><tr v-for="log in loginLogs" :key="log.id"><td><span class="login-device"><Monitor :size="16" aria-hidden="true" /><span>{{ summarizeUa(log.userAgent) }}</span></span></td><td>{{ log.ip ?? '—' }}</td><td><time :datetime="log.createdAt ?? undefined">{{ loginTime(log.createdAt) }}</time></td></tr></tbody></table></div>
    </section>
    <section class="security-section security-danger" aria-labelledby="delete-account-heading"><div><h2 id="delete-account-heading">注销账号</h2><p>注销后账号不可恢复，学习数据不再可访问。</p><p v-if="deleteError" class="security-form-error" role="alert">{{ deleteError }}</p></div><AppButton variant="danger" :loading="deleting" data-testid="account-delete" @click="deleteAccount">注销账号</AppButton></section>
  </div>
</template>

<style scoped>
.security-settings { --security-danger:#aa3731; --security-gold:#7a5516; max-width:none; min-height:calc(100svh - 65px); background:var(--bg-surface); }
html.dark .security-settings { --security-danger:var(--danger-600); --security-gold:var(--accent-700); }
.security-top { display:grid; grid-template-columns:minmax(0,3fr) minmax(0,2fr); border-bottom:1px solid var(--border-200); }
.security-section { padding:28px 40px; border-bottom:1px solid var(--border-200); min-width:0; }
.security-section h2, .password-policy h2 { margin:0; color:var(--text-900); font-size:16px; font-weight:700; line-height:1.6; }
.password-section { padding:30px 80px 30px 40px; border:0; }
.password-section-head { display:flex; align-items:center; justify-content:space-between; gap:20px; margin-bottom:18px; }
.password-section-head h2 { font-size:20px; }.password-section-head p { line-height:1.6; margin-top:4px; font-size:13px; color:var(--text-500); }
.password-section-head > svg { flex-shrink:0; color:var(--text-700); }
.security-password-form { display:grid; gap:16px; }
.security-password-field { display:grid; grid-template-columns:92px minmax(0,1fr); align-items:center; gap:6px 14px; }
.security-password-field > label, .binding-form > label { color:var(--text-700); font-size:14px; }
.security-password-input { position:relative; min-width:0; }.security-password-input .ea-input { padding-right:46px; height:42px; }
.password-visibility { display:grid; place-items:center; position:absolute; top:2px; right:3px; width:38px; height:38px; color:var(--text-500); border-radius:5px; }
.password-visibility:hover { color:var(--primary-700); background:var(--primary-50); }
.security-field-help { grid-column:2; color:var(--text-500); font-size:12px; line-height:1.5; }
.security-password-strength { grid-column:2; min-width:0; margin-top:0; }
.security-form-error { color:var(--security-danger); font-size:13px; line-height:1.8; }
.security-password-form > .security-form-error { margin-left:106px; }
.password-form-actions { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; gap:16px; margin:6px 0 0 106px; }
.security-password-input input[aria-invalid='true'] { border-color:var(--security-danger); }
.security-settings :deep(.app-btn) { border-radius:8px; font-size:13px; min-height:39px; height:auto; padding:10px 20px; }
html.dark .security-settings :deep(.app-btn:is(.is-primary,.is-danger)) { color:var(--ink-900); }
.password-policy { min-width:0; border-left:1px solid var(--border-200); padding:32px 36px 30px; }
.password-policy h2 { margin-bottom:16px; }
.password-policy dl { display:grid; gap:16px; }.password-policy dt { line-height:1.6; color:var(--text-700); font-size:13px; margin-bottom:5px; }.password-policy dd { color:var(--text-500); font-size:13px; line-height:1.7; }
.binding-section { display:grid; grid-template-columns:240px minmax(0,1fr); align-items:center; gap:16px; padding-block:22px; }
.binding-row + .binding-row { border-top:1px solid var(--border-200); padding-top:20px; margin-top:20px; }
.binding-main { display:flex; align-items:flex-start; flex-wrap:wrap; gap:14px; }
.binding-icon { color:var(--primary-700); flex-shrink:0; margin-top:1px; }
.binding-info { flex:1; min-width:0; }.binding-title { display:flex; align-items:center; flex-wrap:wrap; gap:14px; }
.binding-info h3 { font-size:14px; color:var(--text-900); }.binding-value { margin-top:9px; font-size:13px; color:var(--text-500); overflow-wrap:anywhere; line-height:1.7; }
.binding-status { display:inline-flex; align-items:center; gap:5px; font-size:12px; color:var(--text-500); }
.binding-status.is-verified { color:var(--success-600); }.binding-status.is-unverified { color:var(--security-gold); }.is-unbound::before { content:''; width:4px; height:4px; border-radius:50%; background:currentColor; }
.binding-actions { display:flex; align-items:center; flex-wrap:wrap; gap:20px; }.binding-actions button { font-size:13px; }.binding-unbind { color:var(--security-danger); }
.binding-form { display:grid; gap:12px; max-width:700px; margin:22px 0 0 36px; }
.binding-form-row { display:flex; align-items:center; gap:12px; }.binding-form-row input { flex:1; min-width:0; }.binding-form .learning-text-link { justify-self:start; padding-block:4px; }
.security-empty { color:var(--text-500); font-size:14px; padding-block:16px; }
.login-section { padding-top:24px; padding-bottom:16px; }.login-section-head { display:flex; align-items:center; justify-content:space-between; gap:16px; margin-bottom:18px; }.login-section-head > span { font-size:12px; color:var(--text-500); }
.security-logs-wrap { overflow-x:auto; }.security-logs { border-collapse:collapse; text-align:left; width:100%; font-size:13px; }
.security-logs :is(td,th) { padding:6px 12px; border-bottom:1px solid var(--border-200); }.security-logs th { color:var(--text-500); font-size:12px; font-weight:400; }.security-logs td { color:var(--text-500); font-variant-numeric:tabular-nums; }.security-logs td:first-child { color:var(--text-900); width:40%; }.security-logs :is(td,th):last-child { text-align:right; }.security-logs tr:last-child td { border-bottom:0; }
.login-device { display:flex; align-items:center; gap:10px; }.login-device svg { flex-shrink:0; color:var(--text-500); }
.security-danger { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; gap:20px; border:0; padding-block:20px; }.security-danger > div { display:flex; align-items:baseline; flex-wrap:wrap; gap:8px 18px; }.security-danger h2 { font-size:13px; font-weight:400; }.security-danger p { color:var(--text-500); font-size:12px; line-height:1.8; }.security-danger .security-form-error { color:var(--security-danger); flex-basis:100%; }
.security-danger :deep(.app-btn.is-danger) { border:0; background:transparent; box-shadow:none; color:var(--security-danger); padding:8px 12px; min-height:36px; }.security-danger :deep(.app-btn.is-danger:hover) { background:var(--danger-50); }
html.dark .security-danger :deep(.app-btn.is-danger) { color:var(--security-danger); }
.security-sr-only { position:absolute; width:1px; height:1px; overflow:hidden; clip-path:inset(50%); white-space:nowrap; }
@media (max-width:1180px) { .password-section { padding:30px 24px; }.password-policy { padding:30px 24px; }.security-section:not(.password-section) { padding-inline:24px; }.binding-section { grid-template-columns:160px minmax(0,1fr); }.password-form-actions { margin-left:0; } }
@media (max-width:960px) { .security-top { grid-template-columns:minmax(0,1fr); }.password-policy { border-left:0; border-top:1px solid var(--border-200); }.password-policy dl { grid-template-columns:repeat(2,minmax(0,1fr)); }.binding-section { grid-template-columns:minmax(0,1fr); }.binding-form { margin-left:0; } }
@media (max-width:700px) { .security-password-field { grid-template-columns:minmax(0,1fr); gap:8px; }.security-field-help, .security-password-strength { grid-column:1; }.security-password-form > .security-form-error { margin-left:0; }.password-policy dl { grid-template-columns:minmax(0,1fr); }.binding-form-row { flex-wrap:wrap; }.binding-form-row input { flex-basis:100%; }.security-logs { min-width:400px; } }
</style>
