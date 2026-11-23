<script setup lang="ts">
import { LoaderCircle } from 'lucide-vue-next'

withDefaults(
  defineProps<{
    variant?: 'primary' | 'secondary' | 'ghost' | 'gold' | 'danger'
    size?: 'sm' | 'md' | 'lg'
    type?: 'button' | 'submit'
    loading?: boolean
    disabled?: boolean
    block?: boolean
  }>(),
  {
    variant: 'primary',
    size: 'md',
    type: 'button',
    loading: false,
    disabled: false,
    block: false,
  },
)

defineEmits<{ click: [event: MouseEvent] }>()
</script>

<template>
  <button
    class="app-btn"
    :class="[`is-${variant}`, `is-${size}`, { 'is-block': block, 'is-loading': loading }]"
    :type="type"
    :disabled="disabled || loading"
    @click="$emit('click', $event)"
  >
    <LoaderCircle v-if="loading" class="btn-spinner" :size="16" aria-hidden="true" />
    <slot />
  </button>
</template>

<style scoped>
.app-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  height: 44px;
  padding: 0 22px;
  border-radius: var(--radius-md);
  font-size: 15px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
  transition:
    background-color var(--dur-fast) var(--ease-out),
    color var(--dur-fast) var(--ease-out),
    border-color var(--dur-fast) var(--ease-out),
    transform var(--dur-fast) var(--ease-out),
    box-shadow var(--dur-fast) var(--ease-out);
}

.app-btn:active:not(:disabled) {
  transform: scale(0.98);
}

.app-btn:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}

.is-sm { height: 36px; padding: 0 16px; font-size: 14px; border-radius: var(--radius-sm); }
.is-lg { height: 50px; padding: 0 30px; font-size: 16px; }
.is-block { width: 100%; }

/* 主按钮：实体键帽质感（Bevel） */
.is-primary {
  background: var(--btn-primary-bg);
  color: var(--btn-primary-fg);
  box-shadow: var(--btn-primary-shadow);
}
.is-primary:hover:not(:disabled) {
  background: var(--primary-700);
  transform: translateY(-1px);
  box-shadow: var(--shadow-lift);
}

/* 次按钮：瓷面微高光边框 */
.is-secondary {
  background: var(--btn-outline-bg);
  color: var(--text-900);
  border: 1px solid var(--border-200);
  box-shadow: var(--btn-outline-shadow);
}
.is-secondary:hover:not(:disabled) {
  background: var(--primary-50);
  border-color: var(--ring-hover);
}

/* 幽灵按钮 */
.is-ghost {
  background: transparent;
  color: var(--text-700);
  border: 1px solid var(--border-200);
}
.is-ghost:hover:not(:disabled) {
  border-color: var(--ring-hover);
  color: var(--text-900);
  background: var(--primary-50);
}

/* 强调按钮（交卷 / 核心 CTA） */
.is-gold {
  background: var(--btn-primary-bg);
  color: var(--btn-primary-fg);
  box-shadow: var(--btn-primary-shadow);
  font-weight: 600;
}
.is-gold:hover:not(:disabled) {
  background: var(--primary-700);
  transform: translateY(-1px);
  box-shadow: var(--shadow-lift);
}

/* 危险操作按钮 */
.is-danger {
  background: var(--danger-600);
  color: #fff;
}
.is-danger:hover:not(:disabled) {
  background: #991B1B;
  transform: translateY(-1px);
}
html.dark .is-danger {
  color: #09090B;
}
html.dark .is-danger:hover:not(:disabled) {
  background: #FCA5A5;
}

.btn-spinner {
  animation: btn-spin 0.9s linear infinite;
}

@keyframes btn-spin {
  to { transform: rotate(360deg); }
}
</style>
