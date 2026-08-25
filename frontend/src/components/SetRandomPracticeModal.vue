<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import AppButton from '@/components/AppButton.vue'
import type { QuestionSetVO, QuestionType, QuestionTypeCountVO } from '@/types/api'

const props = withDefaults(
  defineProps<{
    open: boolean
    set: QuestionSetVO | null
    typeCounts: QuestionTypeCountVO[]
    loading?: boolean
    starting?: boolean
  }>(),
  { loading: false, starting: false },
)

const emit = defineEmits<{
  close: []
  start: [config: { count: number; types: QuestionType[] }]
}>()

const TYPE_LABELS: Record<QuestionType, string> = {
  SINGLE: '单选题',
  MULTIPLE: '多选题',
  JUDGE: '判断题',
  ESSAY: '简答题',
}

const count = ref(10)
const selectedTypes = ref<QuestionType[]>([])

const selectableTypes = computed(() => props.typeCounts.filter((item) => item.count > 0))
const availableCount = computed(() =>
  props.typeCounts
    .filter((item) => selectedTypes.value.includes(item.type))
    .reduce((sum, item) => sum + item.count, 0),
)
const minCount = computed(() => Math.max(selectedTypes.value.length, 1))
const quickCounts = computed(() => {
  const maximum = Math.min(availableCount.value, 50)
  return [...new Set([10, 20, 30, 40, maximum])]
    .filter((item) => item >= minCount.value && item > 0 && item <= maximum)
    .sort((a, b) => a - b)
})
const canStart = computed(() =>
  selectedTypes.value.length > 0
  && count.value >= minCount.value
  && count.value <= availableCount.value
  && count.value <= 50,
)
const validationText = computed(() => {
  if (selectedTypes.value.length === 0) return '请至少选择一种题型。'
  if (count.value < minCount.value) return `题量至少为 ${minCount.value}，以保证每种已选题型都能参与抽取。`
  if (count.value > availableCount.value) return `所选题型共 ${availableCount.value} 题，无法组成 ${count.value} 题练习。`
  return `系统将从当前套题的所选题型中随机抽取 ${count.value} 题；多选题型时会先为每种题型分配随机名额，合计保持为 ${count.value} 题。`
})

function clampCount() {
  const maximum = Math.min(availableCount.value, 50)
  if (maximum === 0) {
    count.value = 1
    return
  }
  count.value = Math.min(Math.max(Number(count.value) || minCount.value, minCount.value), maximum)
}

function resetForm() {
  selectedTypes.value = selectableTypes.value.map((item) => item.type)
  const total = Math.min(availableCount.value, 50)
  count.value = total >= 10 ? 10 : Math.max(minCount.value, total)
  clampCount()
}

function toggleType(type: QuestionType) {
  if (selectedTypes.value.includes(type)) {
    selectedTypes.value = selectedTypes.value.filter((item) => item !== type)
  } else {
    selectedTypes.value = [...selectedTypes.value, type]
  }
  clampCount()
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape' && !props.starting) emit('close')
}

function submit() {
  if (!canStart.value) return
  emit('start', { count: count.value, types: selectedTypes.value })
}

watch(
  () => [props.open, props.loading, props.typeCounts] as const,
  ([open, loading]) => {
    if (open && !loading) resetForm()
    document.body.style.overflow = open ? 'hidden' : ''
  },
  { immediate: true, deep: true },
)

onBeforeUnmount(() => {
  document.body.style.overflow = ''
})
</script>

<template>
  <Teleport to="body">
    <Transition name="set-random-modal">
      <div
        v-if="open"
        class="modal-mask"
        role="dialog"
        aria-modal="true"
        aria-labelledby="set-random-title"
        tabindex="-1"
        @keydown="onKeydown"
        @click.self="!starting && emit('close')"
      >
        <section class="modal-panel">
          <header class="modal-head">
            <p class="eyebrow">套题随机练习</p>
            <h2 id="set-random-title" class="font-display">{{ set?.name || '配置本次练习' }}</h2>
            <p class="modal-intro">只从当前套题中抽题。题量和题型会在开始前一起校验。</p>
          </header>

          <div v-if="loading" class="modal-loading" aria-live="polite">正在读取套题中的题型分布…</div>

          <div v-else class="config-layout">
            <section class="config-section" aria-labelledby="count-heading">
              <div class="section-heading">
                <p id="count-heading" class="section-label">题量</p>
                <span class="available-total">当前可选 {{ availableCount }} 题</span>
              </div>
              <div class="count-choices" role="group" aria-label="选择题量">
                <button
                  v-for="option in quickCounts"
                  :key="option"
                  type="button"
                  class="count-choice font-mono"
                  :class="{ 'is-selected': count === option }"
                  :aria-pressed="count === option"
                  @click="count = option"
                >
                  {{ option }} 题
                </button>
              </div>
              <label class="count-input-label" for="set-random-count">
                自定义题量
                <input
                  id="set-random-count"
                  v-model.number="count"
                  class="count-input font-mono"
                  type="number"
                  :min="minCount"
                  :max="Math.min(availableCount, 50)"
                  inputmode="numeric"
                  @change="clampCount"
                  @blur="clampCount"
                />
              </label>
            </section>

            <section class="config-section types-section" aria-labelledby="type-heading">
              <div class="section-heading">
                <p id="type-heading" class="section-label">题型</p>
                <span class="available-total">可多选</span>
              </div>
              <div class="type-list">
                <label
                  v-for="item in typeCounts"
                  :key="item.type"
                  class="type-choice"
                  :class="{ 'is-selected': selectedTypes.includes(item.type), 'is-unavailable': item.count === 0 }"
                >
                  <input
                    type="checkbox"
                    :checked="selectedTypes.includes(item.type)"
                    :disabled="item.count === 0"
                    @change="toggleType(item.type)"
                  />
                  <span class="type-name">{{ TYPE_LABELS[item.type] }}</span>
                  <span class="type-count font-mono">{{ item.count }} 题</span>
                </label>
              </div>
            </section>
          </div>

          <p class="allocation-tip" :class="{ 'is-invalid': !canStart }" role="status">
            {{ validationText }}
          </p>

          <footer class="modal-actions">
            <AppButton variant="secondary" :disabled="starting" @click="emit('close')">取消</AppButton>
            <AppButton :loading="starting" :disabled="loading || !canStart" @click="submit">
              开始 {{ count }} 题随机练习
            </AppButton>
          </footer>
        </section>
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
  width: min(760px, 100%);
  max-height: min(720px, calc(100vh - 48px));
  overflow: auto;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-lift);
}

.modal-head { padding: 28px 32px 22px; border-bottom: 1px solid var(--border-200); }
.eyebrow { margin: 0 0 6px; color: var(--primary-600); font-size: 12px; font-weight: 700; letter-spacing: .12em; }
.modal-head h2 { margin: 0; color: var(--text-900); font-size: 26px; line-height: 1.35; }
.modal-intro { margin: 10px 0 0; color: var(--text-500); font-size: 14px; line-height: 22px; }
.modal-loading { padding: 48px 32px; color: var(--text-500); text-align: center; }

.config-layout { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1.15fr); }
.config-section { padding: 28px 32px; }
.types-section { border-left: 1px solid var(--border-200); }
.section-heading { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; margin-bottom: 16px; }
.section-label { margin: 0; color: var(--text-900); font-size: 16px; font-weight: 700; }
.available-total { color: var(--text-500); font-size: 12px; }

.count-choices { display: flex; flex-wrap: wrap; gap: 8px; }
.count-choice {
  min-width: 70px;
  height: 44px;
  padding: 0 14px;
  border: 1px solid var(--border-200);
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-700);
  transition: color var(--dur-fast) var(--ease-out), border-color var(--dur-fast) var(--ease-out), background-color var(--dur-fast) var(--ease-out);
}
.count-choice:hover { border-color: var(--primary-500); color: var(--primary-700); }
.count-choice.is-selected { border-color: var(--primary-600); background: var(--primary-50); color: var(--primary-700); font-weight: 700; }
.count-input-label { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-top: 16px; padding-top: 16px; border-top: 1px solid var(--border-200); color: var(--text-700); font-size: 13px; }
.count-input { width: 88px; height: 40px; padding: 0 10px; border: 1px solid var(--border-200); border-radius: var(--radius-sm); color: var(--text-900); text-align: right; }
.count-input:focus { outline: 2px solid var(--primary-600); outline-offset: 2px; border-color: var(--primary-600); }

.type-list { border-top: 1px solid var(--border-200); }
.type-choice { display: grid; grid-template-columns: 18px 1fr auto; align-items: center; gap: 10px; min-height: 48px; border-bottom: 1px solid var(--border-200); color: var(--text-700); cursor: pointer; }
.type-choice input { width: 16px; height: 16px; accent-color: var(--primary-600); }
.type-choice.is-selected .type-name { color: var(--primary-700); font-weight: 700; }
.type-choice.is-unavailable { color: var(--text-500); cursor: not-allowed; }
.type-count { color: var(--text-500); font-size: 12px; }

.allocation-tip { margin: 0; padding: 18px 32px; border-top: 1px solid var(--border-200); color: var(--text-500); font-size: 13px; line-height: 22px; }
.allocation-tip.is-invalid { color: var(--danger-600); }
.modal-actions { display: flex; justify-content: flex-end; gap: 12px; padding: 18px 32px 28px; }

.set-random-modal-enter-active { transition: opacity var(--dur-base) var(--ease-out); }
.set-random-modal-leave-active { transition: opacity var(--dur-fast) var(--ease-out); }
.set-random-modal-enter-active .modal-panel { transition: transform var(--dur-base) var(--ease-out); }
.set-random-modal-enter-from, .set-random-modal-leave-to { opacity: 0; }
.set-random-modal-enter-from .modal-panel { transform: translateY(8px) scale(.985); }

@media (max-width: 640px) {
  .modal-mask { padding: 12px; align-items: flex-end; }
  .modal-panel { max-height: calc(100vh - 24px); }
  .modal-head, .config-section, .allocation-tip, .modal-actions { padding-inline: 20px; }
  .config-layout { grid-template-columns: 1fr; }
  .types-section { border-top: 1px solid var(--border-200); border-left: none; }
  .modal-actions { flex-direction: column-reverse; }
  .modal-actions :deep(.app-btn) { width: 100%; }
}
</style>
