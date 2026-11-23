<script setup lang="ts">
import { Check, X } from 'lucide-vue-next'

const props = withDefaults(
  defineProps<{
    label: string
    content: string
    selected?: boolean
    multiple?: boolean
    disabled?: boolean
    /** idle=作答中；correct=正确答案；wrong=选错的项 */
    state?: 'idle' | 'correct' | 'wrong'
    pop?: boolean
    /** 答案查看模式：用主色标识参考答案，避免与正式判分混淆。 */
    review?: boolean
  }>(),
  { selected: false, multiple: false, disabled: false, state: 'idle', pop: false, review: false },
)

const emit = defineEmits<{ toggle: [] }>()

function onClick() {
  if (props.disabled) return
  emit('toggle')
}
</script>

<template>
  <button
    class="option-item"
    :class="[
      { 'is-selected': selected, 'is-disabled': disabled, 'pop-correct': pop, 'is-review-answer': review && state === 'correct' },
      state !== 'idle' ? `is-${state}` : '',
    ]"
    type="button"
    :role="multiple ? 'checkbox' : 'radio'"
    :aria-checked="selected"
    :disabled="disabled"
    @click="onClick"
  >
    <span class="option-marker" :class="{ 'is-square': multiple }" aria-hidden="true">
      <Check v-if="selected && state === 'idle'" :size="14" :stroke-width="3" />
      <Check v-else-if="state === 'correct'" :size="14" :stroke-width="3" />
      <X v-else-if="state === 'wrong'" :size="14" :stroke-width="3" />
      <template v-else>{{ label }}</template>
    </span>
    <span class="option-label" aria-hidden="true">{{ label }}.</span>
    <span class="option-content">{{ content }}</span>
    <span v-if="state === 'correct'" class="option-state-text">{{ review ? '正确选项' : '正确答案' }}</span>
    <span v-else-if="state === 'wrong'" class="option-state-text">已选错误</span>
  </button>
</template>

<style scoped>
.option-item {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  width: 100%;
  padding: 16px 8px 16px 16px;
  background: transparent;
  border: 0;
  border-bottom: 1px solid var(--border-200);
  border-left: 3px solid transparent;
  text-align: left;
  font-size: 15px;
  line-height: 24px;
  color: var(--text-700);
  transition:
    background-color var(--dur-fast) var(--ease-out),
    border-color var(--dur-fast) var(--ease-out),
    color var(--dur-fast) var(--ease-out);
}

.option-item:hover:not(.is-disabled):not(.is-correct):not(.is-wrong) {
  background: var(--primary-50);
  border-left-color: var(--primary-500);
}

.option-marker {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  flex-shrink: 0;
  margin-top: -1px;
  border-radius: 50%;
  border: 1.5px solid var(--border-200);
  background: var(--bg-page);
  font-size: 13px;
  font-weight: 700;
  font-family: var(--font-mono);
  color: var(--text-500);
  transition: all var(--dur-fast) var(--ease-out);
}

.option-marker.is-square {
  border-radius: 6px;
}

.option-label {
  display: none;
}

.option-content {
  flex: 1;
}

.option-state-text {
  flex-shrink: 0;
  align-self: center;
  font-size: 12px;
  font-weight: 500;
}

/* 选中态 */
.is-selected {
  background: transparent;
  border-left-color: var(--primary-600);
  color: var(--text-900);
}

.is-selected .option-marker {
  background: var(--primary-600);
  border-color: var(--primary-600);
  color: var(--btn-primary-fg);
}

/* 判分：正确 */
.is-correct {
  background: transparent;
  border-left-color: var(--success-600);
  color: var(--text-900);
  cursor: default;
}

.is-correct .option-marker {
  background: var(--success-600);
  border-color: var(--success-600);
  color: #fff;
}

.is-correct .option-state-text {
  color: var(--success-600);
}

/* 判分：错误 */
.is-wrong {
  background: transparent;
  border-left-color: var(--danger-600);
  cursor: default;
}

.is-wrong .option-marker {
  background: var(--danger-600);
  border-color: var(--danger-600);
  color: #fff;
}

.is-wrong .option-state-text {
  color: var(--danger-600);
}

/* 答案查看参考标识：采用 1% 翡翠信号区分 */
.is-review-answer {
  border-left-color: var(--jade-600);
}

.is-review-answer .option-marker {
  background: var(--jade-600);
  border-color: var(--jade-600);
  color: #fff;
}

.is-review-answer .option-state-text {
  color: var(--jade-700);
}

.is-disabled {
  cursor: default;
}
</style>
