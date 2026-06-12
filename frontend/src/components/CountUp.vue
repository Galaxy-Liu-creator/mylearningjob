<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'

const props = withDefaults(
  defineProps<{
    end: number
    duration?: number
    decimals?: number
    prefix?: string
    suffix?: string
  }>(),
  { duration: 1400, decimals: 0, prefix: '', suffix: '' },
)

const el = ref<HTMLElement | null>(null)
const display = ref('0')
let observer: IntersectionObserver | null = null
let rafId = 0
let started = false

function fmt(value: number): string {
  return value.toLocaleString('zh-CN', {
    minimumFractionDigits: props.decimals,
    maximumFractionDigits: props.decimals,
  })
}

function animate() {
  if (started) return
  started = true

  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  if (reduced) {
    display.value = fmt(props.end)
    return
  }

  const startTime = performance.now()
  const step = (now: number) => {
    const t = Math.min(1, (now - startTime) / props.duration)
    // ease-out cubic
    const eased = 1 - Math.pow(1 - t, 3)
    display.value = fmt(props.end * eased)
    if (t < 1) {
      rafId = requestAnimationFrame(step)
    }
  }
  rafId = requestAnimationFrame(step)
}

onMounted(() => {
  if (!el.value) return
  observer = new IntersectionObserver(
    (entries) => {
      if (entries.some((e) => e.isIntersecting)) {
        animate()
        observer?.disconnect()
      }
    },
    { threshold: 0.4 },
  )
  observer.observe(el.value)
})

onBeforeUnmount(() => {
  observer?.disconnect()
  cancelAnimationFrame(rafId)
})
</script>

<template>
  <span ref="el" class="count-up">{{ prefix }}{{ display }}{{ suffix }}</span>
</template>
