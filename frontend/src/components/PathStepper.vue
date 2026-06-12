<script setup lang="ts">
import { Check } from 'lucide-vue-next'

export interface StepItem {
  label: string
  status: 'done' | 'current' | 'future'
}

defineProps<{ steps: StepItem[] }>()
</script>

<template>
  <ol class="path-stepper">
    <li
      v-for="(step, i) in steps"
      :key="step.label"
      class="step"
      :class="`is-${step.status}`"
      :aria-current="step.status === 'current' ? 'step' : undefined"
    >
      <div class="step-track">
        <span v-if="i > 0" class="step-line is-before" aria-hidden="true" />
        <span class="step-node" aria-hidden="true">
          <Check v-if="step.status === 'done'" :size="13" :stroke-width="3" />
          <span v-else class="step-dot" />
        </span>
        <span v-if="i < steps.length - 1" class="step-line is-after" aria-hidden="true" />
      </div>
      <span class="step-label">{{ step.label }}</span>
    </li>
  </ol>
</template>

<style scoped>
.path-stepper {
  display: flex;
  width: 100%;
}

.step {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.step-track {
  display: flex;
  align-items: center;
  width: 100%;
}

.step-line {
  flex: 1;
  height: 2px;
  background: var(--border-200);
}

.step-node {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  flex-shrink: 0;
  border-radius: 50%;
  border: 2px solid var(--border-200);
  background: var(--bg-surface);
  color: #fff;
}

.step-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--border-200);
}

.step-label {
  font-size: 13px;
  color: var(--text-500);
  text-align: center;
}

/* 已完成 */
.is-done .step-node {
  background: var(--primary-600);
  border-color: var(--primary-600);
}

.is-done .step-line,
.is-current .step-line.is-before {
  background: var(--primary-600);
}

.is-done .step-label {
  color: var(--text-700);
}

/* 当前：主色描边 + 脉冲点 */
.is-current .step-node {
  border-color: var(--primary-600);
  animation: ea-pulse 2s var(--ease-out) infinite;
}

.is-current .step-dot {
  background: var(--primary-600);
}

.is-current .step-label {
  color: var(--primary-600);
  font-weight: 700;
}

@media (prefers-reduced-motion: reduce) {
  .is-current .step-node { animation: none; }
}
</style>
