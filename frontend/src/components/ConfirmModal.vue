<script setup lang="ts">
import { watch } from 'vue'

const props = withDefaults(
  defineProps<{
    open: boolean
    title: string
    confirmText?: string
    cancelText?: string
    danger?: boolean
    loading?: boolean
  }>(),
  { confirmText: '确认', cancelText: '取消', danger: false, loading: false },
)

const emit = defineEmits<{ confirm: []; cancel: [] }>()

watch(
  () => props.open,
  (open) => {
    document.body.style.overflow = open ? 'hidden' : ''
  },
)

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape') emit('cancel')
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="open"
        class="modal-mask"
        role="dialog"
        aria-modal="true"
        :aria-label="title"
        tabindex="-1"
        @keydown="onKeydown"
        @click.self="emit('cancel')"
      >
        <div class="modal-panel">
          <h3 class="modal-title font-display">{{ title }}</h3>
          <div class="modal-body">
            <slot />
          </div>
          <div class="modal-actions">
            <slot name="actions">
              <button type="button" class="modal-btn is-cancel" @click="emit('cancel')">
                {{ cancelText }}
              </button>
              <button
                type="button"
                class="modal-btn"
                :class="danger ? 'is-danger' : 'is-confirm'"
                :disabled="loading"
                @click="emit('confirm')"
              >
                {{ loading ? '处理中…' : confirmText }}
              </button>
            </slot>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.modal-mask {
  position: fixed;
  inset: 0;
  z-index: 50;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: rgba(11, 36, 34, 0.5);
}

.modal-panel {
  width: 100%;
  max-width: 420px;
  padding: 28px;
  background: var(--bg-surface);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-lift);
}

.modal-title {
  font-size: 20px;
  font-weight: 700;
  margin-bottom: 12px;
}

.modal-body {
  font-size: 15px;
  line-height: 24px;
  color: var(--text-700);
}

.modal-actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 24px;
}

.modal-btn {
  height: 40px;
  padding: 0 20px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  font-weight: 500;
  transition:
    background-color var(--dur-fast) var(--ease-out),
    transform var(--dur-fast) var(--ease-out);
}

.modal-btn:active { transform: scale(0.98); }

.is-cancel {
  background: var(--bg-page);
  color: var(--text-700);
  border: 1px solid var(--border-200);
}

.is-cancel:hover { background: var(--primary-50); }

.is-confirm {
  background: var(--primary-600);
  color: #fff;
}

.is-confirm:hover:not(:disabled) { background: var(--primary-700); }

.is-danger {
  background: var(--danger-600);
  color: #fff;
}

.is-danger:hover:not(:disabled) { background: #A93B33; }

.modal-btn:disabled { opacity: 0.6; cursor: not-allowed; }

/* 面板 scale(.96)+fade 进入 */
.modal-enter-active {
  transition: opacity var(--dur-base) var(--ease-out);
}
.modal-leave-active {
  transition: opacity 160ms var(--ease-out);
}
.modal-enter-active .modal-panel {
  transition: transform var(--dur-base) var(--ease-out);
}
.modal-enter-from,
.modal-leave-to {
  opacity: 0;
}
.modal-enter-from .modal-panel {
  transform: scale(0.96);
}
</style>
