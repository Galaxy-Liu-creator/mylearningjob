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

/* 主按钮 */
.is-primary {
  background: var(--primary-600);
  color: #fff;
}
.is-primary:hover:not(:disabled) {
  background: var(--primary-700);
  transform: translateY(-1px);
  box-shadow: var(--shadow-lift);
}

/* 次按钮 */
.is-secondary {
  background: var(--bg-surface);
  color: var(--primary-600);
  border: 1px solid var(--border-200);
}
.is-secondary:hover:not(:disabled) {
  background: var(--primary-50);
  border-color: var(--primary-100);
}

/* 幽灵按钮（深底用） */
.is-ghost {
  background: transparent;
  color: var(--on-dark);
  border: 1px solid rgba(242, 247, 245, 0.4);
}
.is-ghost:hover:not(:disabled) {
  border-color: rgba(242, 247, 245, 0.85);
  background: rgba(242, 247, 245, 0.08);
}

/* 金铜按钮（交卷 / 深色卡 CTA） */
.is-gold {
  background: var(--accent-500);
  color: #2A1D05;
  font-weight: 700;
}
.is-gold:hover:not(:disabled) {
  background: #B9883A;
  transform: translateY(-1px);
  box-shadow: var(--shadow-lift);
}

/* 危险（轻量级，确认弹窗中） */
.is-danger {
  background: var(--danger-600);
  color: #fff;
}
.is-danger:hover:not(:disabled) {
  background: #A93B33;
  transform: translateY(-1px);
}

.btn-spinner {
  animation: btn-spin 0.9s linear infinite;
}

@keyframes btn-spin {
  to { transform: rotate(360deg); }
}
</style>
