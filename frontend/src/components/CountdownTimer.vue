<script setup lang="ts">
import { computed } from 'vue'
import { Clock } from 'lucide-vue-next'
import { formatDuration } from '@/utils/format'

const props = withDefaults(
  defineProps<{
    /** 已用秒数（正计时）或剩余秒数（倒计时） */
    seconds: number
    /** 倒计时模式下，剩余低于该秒数时 danger 脉冲 */
    dangerBelow?: number
    countdown?: boolean
  }>(),
  { dangerBelow: 0, countdown: false },
)

const isDanger = computed(
  () => props.countdown && props.dangerBelow > 0 && props.seconds < props.dangerBelow,
)
const text = computed(() => formatDuration(props.seconds))
</script>

<template>
  <div
    class="countdown-timer"
    :class="{ 'is-danger': isDanger }"
    role="timer"
    aria-label="练习用时"
  >
    <Clock :size="18" :stroke-width="1.75" aria-hidden="true" />
    <span class="timer-text font-mono">{{ text }}</span>
  </div>
</template>

<style scoped>
.countdown-timer {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--text-900);
}

.timer-text {
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.5px;
  font-variant-numeric: tabular-nums;
}

.is-danger {
  color: var(--danger-600);
  animation: timer-pulse 1.2s ease-in-out infinite;
}

@keyframes timer-pulse {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.55; }
}

@media (prefers-reduced-motion: reduce) {
  .is-danger { animation: none; }
}
</style>
