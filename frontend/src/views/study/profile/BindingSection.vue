<script setup lang="ts">
import { computed, onUnmounted, reactive } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { BadgeCheck, CircleAlert, Mail, Smartphone } from 'lucide-vue-next'
import * as userApi from '@/api/user'
import type { BindingChannel } from '@/api/user'
import AppButton from '@/components/AppButton.vue'
import { useUserStore } from '@/stores/user'
import { ApiError } from '@/utils/request'

const userStore = useUserStore()

/* ---------- 每通道独立状态机：view ⇄ edit(待验证) ---------- */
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
  ]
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
    ElMessage.success('验证码已发送——演示环境请在后端日志查看验证码')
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
</script>

<template>
  <section aria-label="账号绑定">
    <header class="section-head">
      <h2 class="section-title">账号绑定</h2>
      <p class="section-sub">绑定邮箱或手机号用于账号找回。演示环境验证码不会真实发送，请在后端日志中查看。</p>
    </header>

    <div class="ea-row-list">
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
              <button v-if="!ch.verified" type="button" class="link-btn" @click="startEdit(ch.key)">
                去验证
              </button>
              <button type="button" class="link-btn" @click="startEdit(ch.key)">更换</button>
              <button type="button" class="link-btn is-danger" @click="unbind(ch.key, ch.label)">解绑</button>
            </template>
            <AppButton v-else size="sm" variant="secondary" @click="startEdit(ch.key)">绑定</AppButton>
          </div>
        </div>

        <!-- 编辑态：输入目标 → 发码 → 填码确认 -->
        <form
          v-if="states[ch.key].editing"
          class="binding-form"
          novalidate
          @submit.prevent="confirmBind(ch.key)"
        >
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
</template>

<style scoped>
.section-head {
  padding-bottom: 16px;
  margin-bottom: 8px;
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

.binding-row { padding: 20px 0; }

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
</style>
