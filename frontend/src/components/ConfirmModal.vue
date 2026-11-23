<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, useId, watch } from 'vue'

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

const dialog = ref<HTMLElement | null>(null)
const titleId = useId()
let previousFocus: HTMLElement | null = null
let previousOverflow = ''

function restorePage() {
  document.body.style.overflow = previousOverflow
  if (previousFocus?.isConnected) previousFocus.focus()
}

watch(() => props.open, async (open) => {
  if (open) {
    previousFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null
    previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    await nextTick()
    if (props.open) dialog.value?.focus()
  } else {
    restorePage()
  }
})

onBeforeUnmount(() => { if (props.open) restorePage() })

function cancel() {
  if (!props.loading) emit('cancel')
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape') {
    event.preventDefault()
    cancel()
  }
  if (event.key !== 'Tab') return
  const controls = dialog.value?.querySelectorAll<HTMLElement>('button:not(:disabled), a[href], input:not(:disabled), textarea:not(:disabled), select:not(:disabled), [tabindex="0"]')
  if (!controls?.length) { event.preventDefault(); return }
  const first = controls[0]
  const last = controls[controls.length - 1]
  const active = document.activeElement
  if (event.shiftKey && (active === first || active === dialog.value)) {
    event.preventDefault()
    last?.focus()
  } else if (!event.shiftKey && (active === last || active === dialog.value)) {
    event.preventDefault()
    first?.focus()
  }
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="open"
        ref="dialog"
        class="modal-mask"
        role="dialog"
        aria-modal="true"
        :aria-labelledby="titleId"
        :aria-busy="loading"
        tabindex="-1"
        @keydown="onKeydown"
        @click.self="cancel"
      >
        <div class="modal-panel">
          <h3 :id="titleId" class="modal-title font-display">{{ title }}</h3>
          <div class="modal-body">
            <slot />
          </div>
          <div class="modal-actions">
            <slot name="actions">
              <button type="button" class="modal-btn is-cancel" :disabled="loading" @click="cancel">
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
  background: rgba(9, 9, 11, 0.54);
  backdrop-filter: blur(4px);
}

.modal-panel {
  width: 100%;
  max-width: 460px;
  max-height: calc(100svh - 48px);
  overflow-y: auto;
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
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 24px;
}

.modal-btn {
  min-height: 40px;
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

html.dark .is-confirm, html.dark .is-danger { color: var(--ink-900); }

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
@media (prefers-reduced-motion: reduce) { .modal-mask, .modal-panel, .modal-btn { animation: none !important; transition: none !important; } }
</style>
