<script setup lang="ts">
import { computed } from 'vue'
import { Check, Circle, LoaderCircle, ShieldCheck } from 'lucide-vue-next'
import type { PasswordStrengthLevel } from '@/composables/usePasswordStrength'

const props = defineProps<{
  score: 0 | 1 | 2 | 3 | 4 | null
  level: PasswordStrengthLevel | ''
  feedback: string
  evaluating: boolean
  lengthOk: boolean
  characterSetOk: boolean
  accountInfoOk: boolean
  characterCount: number
  unavailable?: boolean
  compact?: boolean
}>()

const visible = computed(() => props.characterCount > 0)
const ariaText = computed(() =>
  props.unavailable ? '密码强度检测暂不可用' : props.evaluating || props.score === null
    ? '正在检测密码强度' : `${props.level}，5 级中的第 ${props.score + 1} 级`,
)
const scoreClass = computed(() => (props.score === null ? 'score-pending' : `score-${props.score}`))
</script>

<template>
  <section v-if="visible" class="password-strength" :class="[scoreClass, { 'is-compact': compact }]" aria-label="密码健壮性检查">
    <div class="strength-heading">
      <span class="strength-caption">
        <ShieldCheck :size="15" :stroke-width="1.9" aria-hidden="true" />
        密码健壮性
      </span>
      <span class="strength-level" aria-live="polite">
        <LoaderCircle v-if="evaluating" class="strength-spinner" :size="14" aria-hidden="true" />
        {{ unavailable ? '暂不可用' : evaluating ? '检测中' : level || '待检测' }}
      </span>
    </div>

    <div
      class="strength-track"
      role="progressbar"
      aria-label="密码健壮性等级"
      aria-valuemin="0"
      aria-valuemax="4"
      :aria-valuenow="score ?? undefined"
      :aria-valuetext="ariaText"
    >
      <span
        v-for="index in 5"
        :key="index"
        class="strength-segment"
        :class="{ filled: score !== null && index - 1 <= score }"
        aria-hidden="true"
      />
    </div>

    <p class="strength-feedback" aria-live="polite">{{ feedback || '正在加载本地安全词典…' }}</p>

    <div v-if="!compact" class="strength-checks" aria-label="密码要求">
      <span :class="{ passed: lengthOk }">
        <Check v-if="lengthOk" :size="13" :stroke-width="2.4" aria-hidden="true" />
        <Circle v-else :size="11" :stroke-width="2" aria-hidden="true" />
        至少 12 个字符
      </span>
      <span :class="{ passed: accountInfoOk }">
        <Check v-if="accountInfoOk" :size="13" :stroke-width="2.4" aria-hidden="true" />
        <Circle v-else :size="11" :stroke-width="2" aria-hidden="true" />
        不含账号信息
      </span>
      <span :class="{ passed: characterSetOk }">
        <Check v-if="characterSetOk" :size="13" :stroke-width="2.4" aria-hidden="true" />
        <Circle v-else :size="11" :stroke-width="2" aria-hidden="true" />
        仅允许字母、数字及特定字符#&amp;_
      </span>
      <span class="server-check">
        <Circle :size="11" :stroke-width="2" aria-hidden="true" />
        泄露密码提交时检查
      </span>
    </div>
  </section>
</template>

<style scoped>
.password-strength {
  --strength-color: var(--danger-600);
  margin-top: 10px;
  padding: 0 2px;
}

.password-strength.score-1 { --strength-color: var(--warning-600); --strength-label-color: var(--accent-700); }
.password-strength.score-2 { --strength-color: var(--accent-500); --strength-label-color: var(--accent-700); }
.password-strength.score-3 { --strength-color: var(--primary-600); }
.password-strength.score-4 { --strength-color: var(--success-600); }
.password-strength.score-pending { --strength-color: var(--text-500); }

.strength-heading,
.strength-caption,
.strength-level,
.strength-checks span {
  display: flex;
  align-items: center;
}

.strength-heading {
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 7px;
}

.strength-caption {
  gap: 6px;
  color: var(--text-700);
  font-size: 12px;
  font-weight: 600;
}

.strength-level {
  gap: 5px;
  min-height: 18px;
  color: var(--strength-label-color, var(--strength-color));
  font-size: 12px;
  font-weight: 700;
}

.strength-track {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 5px;
}

.strength-segment {
  height: 4px;
  overflow: hidden;
  border-radius: 999px;
  background: var(--border-200);
}

.strength-segment::after {
  content: '';
  display: block;
  width: 100%;
  height: 100%;
  border-radius: inherit;
  background: var(--strength-color);
  transform: scaleX(0);
  transform-origin: left;
  transition: transform 160ms cubic-bezier(0.215, 0.61, 0.355, 1);
}

.strength-segment.filled::after { transform: scaleX(1); }

.strength-feedback {
  min-height: 18px;
  margin-top: 7px;
  color: var(--text-500);
  font-size: 12px;
  line-height: 1.5;
}

.strength-checks {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 14px;
  margin-top: 5px;
  color: var(--text-500);
  font-size: 11px;
  line-height: 1.4;
}

.strength-checks span { gap: 4px; }
.strength-checks .passed { color: var(--primary-600); }
.strength-checks .server-check { flex-basis: 100%; }
.strength-spinner { animation: strength-spin 0.8s linear infinite; }
.is-compact { margin-top: 7px; }
.is-compact .strength-heading { margin-bottom: 4px; }
.is-compact .strength-feedback { margin-top: 4px; }

@keyframes strength-spin {
  to { transform: rotate(360deg); }
}

@media (prefers-reduced-motion: reduce) {
  .strength-segment::after { transition: none; }
  .strength-spinner { animation: none; }
}
</style>
