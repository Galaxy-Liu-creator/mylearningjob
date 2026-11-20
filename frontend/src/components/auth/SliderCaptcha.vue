<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { Check, RefreshCw, ShieldCheck } from 'lucide-vue-next'
import { createSliderChallenge, verifySliderChallenge, type SliderChallenge } from '@/api/auth'
import { ApiError } from '@/utils/request'

const props = defineProps<{ requestId: string; modelValue: string; disabled?: boolean; autoLoad?: boolean }>()
const emit = defineEmits<{
  'update:modelValue': [value: string]
  verified: [challengeId: string]
}>()

const challenge = ref<SliderChallenge | null>(null)
const offset = ref(0)
const state = ref<'idle' | 'loading' | 'ready' | 'checking' | 'verified' | 'error'>('idle')
const message = ref('')
let generation = 0
let expiry: ReturnType<typeof setTimeout> | undefined
let expiresAt = 0

const maxOffset = computed(() => (challenge.value ? Math.max(1, challenge.value.width - challenge.value.pieceSize) : 1))
const progressPct = computed(() => Math.min(100, Math.max(0, (Number(offset.value) / maxOffset.value) * 100)))

const errorMessage = (error: unknown) => (error instanceof ApiError ? error.message : '验证服务暂时不可用，请重试。')

function reset() {
  generation++
  if (expiry) clearTimeout(expiry)
  challenge.value = null
  offset.value = 0
  state.value = 'idle'
  message.value = ''
  emit('update:modelValue', '')
}

function scheduleExpiry(seconds: number) {
  if (expiry) clearTimeout(expiry)
  expiresAt = Date.now() + seconds * 1000
  expiry = setTimeout(() => {
    generation++
    state.value = 'error'
    message.value = '验证已过期，请换一张重新验证。'
    emit('update:modelValue', '')
  }, seconds * 1000)
}

async function load() {
  if (props.disabled || state.value === 'loading' || state.value === 'checking') return
  reset()
  const current = generation
  state.value = 'loading'
  try {
    const result = await createSliderChallenge(props.requestId)
    if (current !== generation) return
    challenge.value = result
    state.value = 'ready'
    scheduleExpiry(result.expiresIn)
  } catch (error) {
    if (current !== generation) return
    state.value = 'error'
    message.value = errorMessage(error)
  }
}

async function verify() {
  if (props.disabled || state.value !== 'ready' || !challenge.value) return
  if (Date.now() >= expiresAt) {
    state.value = 'error'
    message.value = '验证已过期，请换一张重新验证。'
    return
  }
  const current = generation
  const id = challenge.value.challengeId
  state.value = 'checking'
  try {
    await verifySliderChallenge(id, props.requestId, Number(offset.value))
    if (current !== generation) return
    state.value = 'verified'
    scheduleExpiry(120)
    emit('update:modelValue', id)
    emit('verified', id)
    message.value = '验证通过'
  } catch (error) {
    if (current !== generation) return
    state.value = 'error'
    message.value = errorMessage(error)
  }
}

function imageError() {
  if (state.value !== 'ready') return
  state.value = 'error'
  message.value = '验证图片加载失败，请换一张重试。'
}

watch(() => props.requestId, () => {
  reset()
  if (props.autoLoad) void load()
})
onMounted(() => {
  if (props.autoLoad) void load()
})
onUnmounted(() => {
  generation++
  if (expiry) clearTimeout(expiry)
})
</script>

<template>
  <div class="slider-captcha" :aria-busy="state === 'loading' || state === 'checking'">
    <div v-if="state === 'verified'" class="slider-passed" role="status">
      <Check :size="18" :stroke-width="2.3" aria-hidden="true" />
      <span>安全验证通过</span>
    </div>

    <template v-else>
      <div v-if="!challenge && autoLoad && state !== 'error'" class="slider-loading" role="status">
        正在加载安全拼图…
      </div>

      <button
        v-else-if="!challenge"
        type="button"
        class="slider-open"
        :disabled="disabled || state === 'loading'"
        @click="load"
      >
        <ShieldCheck :size="18" aria-hidden="true" />
        <span>{{ state === 'loading' ? '正在加载拼图…' : autoLoad ? '重新加载拼图' : '点击进行滑块验证' }}</span>
      </button>

      <template v-if="challenge">
        <div class="slider-picture" :style="{ aspectRatio: `${challenge.width} / ${challenge.height}` }">
          <img :src="challenge.background" alt="滑块拼图：请将拼块移入图片中的缺口" draggable="false" @error="imageError" />
          <img
            class="slider-piece"
            :src="challenge.piece"
            alt=""
            draggable="false"
            @error="imageError"
            :style="{
              width: `${(challenge.pieceSize / challenge.width) * 100}%`,
              left: `${(offset / challenge.width) * 100}%`,
              top: `${(challenge.y / challenge.height) * 100}%`,
            }"
          />
        </div>

        <label class="slider-instructions" for="registration-slider">向右拖动滑块对齐缺口，松开自动校验</label>

        <div class="slider-track-shell" :style="{ '--slider-pct': `${progressPct}%` }">
          <div class="slider-track-fill" aria-hidden="true" />
          <input
            id="registration-slider"
            v-model.number="offset"
            type="range"
            :min="0"
            :max="challenge.width - challenge.pieceSize"
            step="1"
            aria-label="滑块拼图位置"
            aria-describedby="slider-keyboard-hint"
            :disabled="disabled || state !== 'ready'"
            @pointerup="verify"
            @keyup.enter="verify"
            @keydown.enter.prevent
          />
        </div>

        <div class="slider-actions">
          <span id="slider-keyboard-hint">支持方向键微调，回车键确认</span>
          <button
            type="button"
            class="slider-refresh-btn"
            :disabled="disabled || state === 'loading' || state === 'checking'"
            @click="load"
          >
            <RefreshCw :size="14" aria-hidden="true" />
            <span>换一张</span>
          </button>
        </div>
      </template>

      <p v-if="message" class="ea-error-text slider-error-msg" role="alert">{{ message }}</p>
      <p v-if="state === 'checking'" class="field-hint slider-status-msg" role="status">正在核验拼图位置…</p>
    </template>
  </div>
</template>

<style scoped>
.slider-captcha {
  width: 100%;
}

.slider-loading {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 140px;
  border: 1px dashed var(--border-200);
  border-radius: 10px;
  color: var(--text-500);
  background: var(--bg-page);
  font-size: 13.5px;
}

.slider-open,
.slider-passed {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  min-height: 46px;
  padding: 10px 14px;
  border: 1px solid var(--border-200);
  border-radius: 10px;
  color: var(--text-900);
  background: var(--bg-surface);
  font-size: 14px;
  font-weight: 600;
}

.slider-open:hover:enabled {
  border-color: var(--primary-600);
  background: var(--primary-50);
}

.slider-open:disabled {
  cursor: wait;
}

.slider-passed {
  border-color: var(--success-600);
  background: var(--success-50);
  color: var(--success-600);
}

.slider-picture {
  position: relative;
  width: 100%;
  overflow: hidden;
  border: 1px solid var(--border-200);
  border-radius: 10px;
  background: var(--primary-50);
}

.slider-picture > img:first-child {
  display: block;
  width: 100%;
  height: 100%;
}

.slider-piece {
  position: absolute;
  height: auto;
  pointer-events: none;
  filter: drop-shadow(0 3px 8px rgba(11, 36, 34, 0.34));
}

.slider-instructions {
  display: block;
  margin-top: 12px;
  color: var(--text-700);
  font-size: 13px;
  font-weight: 500;
}

.slider-track-shell {
  position: relative;
  display: flex;
  align-items: center;
  height: 44px;
  margin-top: 8px;
  padding: 0 4px;
  border: 1px solid var(--border-200);
  border-radius: 10px;
  background: var(--bg-page);
  overflow: hidden;
}

.slider-track-fill {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  width: calc(var(--slider-pct, 0%) + 12px);
  background: var(--primary-100);
  opacity: 0.78;
  pointer-events: none;
}

input[type='range'] {
  position: relative;
  z-index: 1;
  display: block;
  width: 100%;
  height: 36px;
  margin: 0;
  appearance: none;
  background: transparent;
  cursor: grab;
  touch-action: none;
}

input[type='range']:active {
  cursor: grabbing;
}

input[type='range']:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

input[type='range']::-webkit-slider-thumb {
  appearance: none;
  width: 40px;
  height: 34px;
  border: 1px solid var(--border-200);
  border-radius: 8px;
  background: var(--bg-surface);
  box-shadow: 0 2px 6px rgba(11, 36, 34, 0.14);
  cursor: grab;
  transition: border-color 140ms ease, background-color 140ms ease;
}

input[type='range']:hover:enabled::-webkit-slider-thumb {
  border-color: var(--primary-600);
}

input[type='range']::-moz-range-thumb {
  width: 40px;
  height: 34px;
  border: 1px solid var(--border-200);
  border-radius: 8px;
  background: var(--bg-surface);
  box-shadow: 0 2px 6px rgba(11, 36, 34, 0.14);
  cursor: grab;
}

.slider-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 10px;
  color: var(--text-500);
  font-size: 12px;
}

.slider-refresh-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  min-height: 28px;
  padding: 2px 6px;
  border-radius: 6px;
  color: var(--primary-700);
  font-weight: 600;
}

.slider-refresh-btn:hover:enabled {
  background: var(--primary-50);
}

.slider-error-msg,
.slider-status-msg {
  margin-top: 8px;
}

button:focus-visible,
input:focus-visible {
  outline: 2px solid var(--primary-600);
  outline-offset: 2px;
}
</style>
