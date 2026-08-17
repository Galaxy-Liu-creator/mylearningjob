<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { BadgeCheck, CircleAlert, Mail, Smartphone } from 'lucide-vue-next'
import * as userApi from '@/api/user'
import type { BindingChannel } from '@/api/user'
import type { LoginLogVO } from '@/types/api'
import AppButton from '@/components/AppButton.vue'
import { useUserStore } from '@/stores/user'
import { ApiError } from '@/utils/request'

/** 手机绑定 UI 暂隐藏（无短信供应商），后端接口保留 */
const SHOW_PHONE_BINDING = false

const router = useRouter()
const userStore = useUserStore()

/* ==================== 修改密码 ==================== */
const pwdForm = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const pwdError = ref('')
const pwdSaving = ref(false)

async function changePassword() {
  pwdError.value = ''
  if (!pwdForm.oldPassword) {
    pwdError.value = '请输入当前密码'
    return
  }
  if (pwdForm.newPassword.length < 12 || pwdForm.newPassword.length > 128) {
    pwdError.value = '新密码长度需为 12-128 位'
    return
  }
  if (!/^[A-Za-z0-9#&_]+$/.test(pwdForm.newPassword)) {
    pwdError.value = '仅允许字母、数字及特定字符#&_'
    return
  }
  if (pwdForm.newPassword !== pwdForm.confirm) {
    pwdError.value = '两次输入的新密码不一致'
    return
  }
  pwdSaving.value = true
  try {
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
      pwdError.value = '当前密码不正确'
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
    }
  } finally {
    s.sending = false
  }
}

async function confirmBind(channel: BindingChannel) {
  const s = states[channel]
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
    }
  } finally {
    s.binding = false
  }
}

async function unbind(channel: BindingChannel, label: string) {
  try {
    await ElMessageBox.confirm(`解绑后将无法通过${label}找回账号，确定解绑？`, `解绑${label}`, {
      confirmButtonText: '确定解绑',
      cancelButtonText: '取消',
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    const updated = await userApi.unbindAccount(channel)
    userStore.setUser(updated)
    ElMessage.success(`${label}已解绑`)
  } catch {
    // 拦截器已 Toast
  }
}

onUnmounted(() => {
  stopTimer(states.EMAIL)
  stopTimer(states.PHONE)
})

/* ==================== 最近登录 ==================== */
const loginLogs = ref<LoginLogVO[]>([])
const logsLoading = ref(true)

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
  const os = /Windows/.test(ua)
    ? 'Windows'
    : /Mac OS/.test(ua)
      ? 'macOS'
      : /Android/.test(ua)
        ? 'Android'
        : /iPhone|iPad/.test(ua)
          ? 'iOS'
          : /Linux/.test(ua)
            ? 'Linux'
            : '未知系统'
  return `${browser} · ${os}`
}

onMounted(async () => {
  try {
    loginLogs.value = await userApi.getLoginLogs()
  } catch {
    // 拦截器已 Toast
  } finally {
    logsLoading.value = false
  }
})

/* ==================== 危险区：注销账号 ==================== */
const deleting = ref(false)

async function deleteAccount() {
  let password: string
  try {
    const { value } = await ElMessageBox.prompt(
      '注销后账号将无法恢复，学习记录不再可访问。请输入登录密码确认注销。',
      '注销账号',
      {
        confirmButtonText: '确认注销',
        cancelButtonText: '取消',
        confirmButtonClass: 'el-button--danger',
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
  } catch {
    // 拦截器已 Toast（密码错误等）
  } finally {
    deleting.value = false
  }
}
</script>

<template>
  <div class="security-settings">
    <header class="page-head">
      <h1 class="page-title font-display">账号与安全</h1>
      <p class="page-sub">密码、绑定与登录安全管理。</p>
    </header>

    <!-- 修改密码 -->
    <section class="settings-section" aria-label="修改密码">
      <h2 class="sec-title">修改密码</h2>
      <p v-if="pwdError" class="ea-error-text" role="alert">{{ pwdError }}</p>
      <form class="section-form" novalidate @submit.prevent="changePassword">
        <div class="ea-field">
          <label class="ea-label" for="pwd-old">当前密码</label>
          <input id="pwd-old" v-model="pwdForm.oldPassword" class="ea-input" type="password" autocomplete="current-password" />
        </div>
        <div class="ea-field">
          <label class="ea-label" for="pwd-new">新密码</label>
          <input id="pwd-new" v-model="pwdForm.newPassword" class="ea-input" type="password" autocomplete="new-password" placeholder="12-128 位，仅允许字母、数字及 #&_" maxlength="128" pattern="[A-Za-z0-9#&amp;_]+" />
        </div>
        <div class="ea-field">
          <label class="ea-label" for="pwd-confirm">确认新密码</label>
          <input id="pwd-confirm" v-model="pwdForm.confirm" class="ea-input" type="password" autocomplete="new-password" />
        </div>
        <AppButton type="submit" variant="secondary" :loading="pwdSaving">更新密码</AppButton>
      </form>
    </section>

    <!-- 账号绑定 -->
    <section class="settings-section" aria-label="账号绑定">
      <h2 class="sec-title">账号绑定</h2>
      <p class="sec-sub">绑定邮箱用于账号找回，验证码将发送到您的邮箱。</p>
      <div>
        <article v-for="ch in channels" :key="ch.key" class="binding-row">
          <div class="binding-main">
            <span class="binding-icon" aria-hidden="true">
              <component :is="ch.icon" :size="18" :stroke-width="1.75" />
            </span>
            <div class="binding-info">
              <p class="binding-label">{{ ch.label }}</p>
              <template v-if="!states[ch.key].editing">
                <p v-if="ch.bound" class="binding-value font-mono">
                  {{ ch.bound }}
                  <span v-if="ch.verified" class="badge badge-ok">
                    <BadgeCheck :size="13" :stroke-width="2" aria-hidden="true" /> 已验证
                  </span>
                  <span v-else class="badge badge-warn">
                    <CircleAlert :size="13" :stroke-width="2" aria-hidden="true" /> 未验证
                  </span>
                </p>
                <p v-else class="binding-value is-empty">未绑定</p>
              </template>
            </div>
            <div v-if="!states[ch.key].editing" class="binding-actions">
              <template v-if="ch.bound">
                <button v-if="!ch.verified" type="button" class="link-btn" @click="startEdit(ch.key)">去验证</button>
                <button type="button" class="link-btn" @click="startEdit(ch.key)">更换</button>
                <button type="button" class="link-btn is-danger" @click="unbind(ch.key, ch.label)">解绑</button>
              </template>
              <AppButton v-else size="sm" variant="secondary" @click="startEdit(ch.key)">绑定</AppButton>
            </div>
          </div>

          <form v-if="states[ch.key].editing" class="binding-form" novalidate @submit.prevent="confirmBind(ch.key)">
            <p v-if="ch.bound && !ch.verified" class="binding-hint">
              出于隐私保护仅显示脱敏{{ ch.label }}，请重新输入完整{{ ch.label }}完成验证。
            </p>
            <div class="binding-form-row">
              <input
                v-model="states[ch.key].target"
                class="ea-input"
                :type="ch.inputType"
                :placeholder="ch.placeholder"
                :aria-label="ch.label"
                :disabled="states[ch.key].sent && states[ch.key].countdown > 0"
              />
              <AppButton
                size="sm"
                variant="secondary"
                :loading="states[ch.key].sending"
                :disabled="states[ch.key].countdown > 0"
                @click="sendCode(ch.key)"
              >
                {{ states[ch.key].countdown > 0 ? `${states[ch.key].countdown}s 后重发` : states[ch.key].sent ? '重新发送' : '发送验证码' }}
              </AppButton>
            </div>
            <div v-if="states[ch.key].sent" class="binding-form-row">
              <input
                v-model="states[ch.key].code"
                class="ea-input code-input"
                type="text"
                inputmode="numeric"
                maxlength="6"
                placeholder="6 位验证码"
                aria-label="验证码"
              />
              <AppButton size="sm" type="submit" :loading="states[ch.key].binding">确认绑定</AppButton>
            </div>
            <p v-if="states[ch.key].error" class="ea-error-text" role="alert">{{ states[ch.key].error }}</p>
            <button type="button" class="link-btn cancel-btn" @click="cancelEdit(ch.key)">取消</button>
          </form>
        </article>
      </div>
    </section>

    <!-- 最近登录 -->
    <section class="settings-section" aria-label="最近登录">
      <h2 class="sec-title">最近登录</h2>
      <p class="sec-sub">最近 5 次登录记录。若发现非本人登录，请立即修改密码。</p>
      <p v-if="logsLoading" class="logs-empty">加载中…</p>
      <p v-else-if="loginLogs.length === 0" class="logs-empty">暂无登录记录。</p>
      <table v-else class="logs-table">
        <thead>
          <tr>
            <th>时间</th>
            <th>IP 地址</th>
            <th>设备</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="log in loginLogs" :key="log.id">
            <td>{{ log.createdAt }}</td>
            <td class="font-mono">{{ log.ip ?? '—' }}</td>
            <td :title="log.userAgent ?? undefined">{{ summarizeUa(log.userAgent) }}</td>
          </tr>
        </tbody>
      </table>
    </section>

    <!-- 危险区 -->
    <section class="settings-section is-last danger-zone" aria-label="危险操作">
      <h2 class="sec-title is-danger">危险区</h2>
      <div class="danger-row">
        <div>
          <p class="danger-label">注销账号</p>
          <p class="danger-desc">注销后账号不可恢复，用户名与邮箱将被释放，学习数据不再可访问。</p>
        </div>
        <AppButton variant="danger" :loading="deleting" @click="deleteAccount">注销账号</AppButton>
      </div>
    </section>
  </div>
</template>

<style scoped>
.page-head { margin-bottom: 28px; }
.page-title { font-size: 26px; font-weight: 900; color: var(--text-900); }
.page-sub { margin-top: 6px; font-size: 14px; color: var(--text-500); }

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

.sec-title.is-danger { color: var(--danger-600); }

.sec-sub {
  margin: -8px 0 16px;
  font-size: 13px;
  color: var(--text-500);
}

.section-form { max-width: 420px; }

/* ---------- 绑定 ---------- */
.binding-row { padding: 14px 0; }
.binding-row + .binding-row { border-top: 1px dashed var(--border-200); }

.binding-main {
  display: flex;
  align-items: center;
  gap: 14px;
}

.binding-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  flex-shrink: 0;
  border-radius: 50%;
  background: var(--primary-50);
  color: var(--primary-600);
}

.binding-info { flex: 1; min-width: 0; }

.binding-label {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-900);
}

.binding-value {
  margin-top: 4px;
  font-size: 13px;
  color: var(--text-700);
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.binding-value.is-empty { color: var(--text-500); }

.badge {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-family: var(--font-body);
}

.badge-ok {
  background: var(--primary-100);
  color: var(--primary-600);
}

.badge-warn {
  background: var(--accent-100);
  color: var(--warning-600);
}

.binding-actions {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-shrink: 0;
}

.link-btn {
  font-size: 13px;
  color: var(--primary-600);
  transition: color var(--dur-fast) var(--ease-out);
}

.link-btn:hover { color: var(--primary-700); }
.link-btn.is-danger { color: var(--danger-600); }

.binding-form {
  margin-top: 14px;
  padding: 16px;
  border: 1px dashed var(--border-200);
  border-radius: var(--radius-md);
  max-width: 480px;
}

.binding-hint {
  margin-bottom: 10px;
  font-size: 12px;
  color: var(--text-500);
}

.binding-form-row {
  display: flex;
  gap: 10px;
  margin-bottom: 12px;
}

.binding-form-row .ea-input { flex: 1; height: 38px; }

.code-input {
  font-family: var(--font-mono);
  letter-spacing: 0.2em;
}

.cancel-btn { color: var(--text-500); }

/* ---------- 最近登录 ---------- */
.logs-empty { font-size: 13px; color: var(--text-500); }

.logs-table {
  width: 100%;
  max-width: 640px;
  border-collapse: collapse;
  font-size: 13px;
}

.logs-table th {
  text-align: left;
  padding: 8px 12px 8px 0;
  color: var(--text-500);
  font-weight: 500;
  border-bottom: 1px solid var(--border-200);
}

.logs-table td {
  padding: 10px 12px 10px 0;
  color: var(--text-700);
  border-bottom: 1px dashed var(--border-200);
}

.logs-table tr:last-child td { border-bottom: none; }

/* ---------- 危险区 ---------- */
.danger-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  padding: 16px;
  border: 1px solid var(--danger-200, var(--border-200));
  border-radius: var(--radius-md);
}

.danger-label {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-900);
}

.danger-desc {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-500);
  max-width: 460px;
}
</style>
