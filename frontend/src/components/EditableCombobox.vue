<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Check, ChevronDown, LoaderCircle, X } from 'lucide-vue-next'

export interface ComboboxOption {
  id: number
  label: string
  fillValue?: string
}

const props = withDefaults(
  defineProps<{
    modelValue: string
    options: ComboboxOption[]
    selectedId?: number | null
    placeholder?: string
    ariaLabel?: string
    maxlength?: number
    disabled?: boolean
    loading?: boolean
    newValueHint?: string
  }>(),
  {
    selectedId: null,
    placeholder: '',
    ariaLabel: '',
    maxlength: 50,
    disabled: false,
    loading: false,
    newValueHint: '',
  },
)

const emit = defineEmits<{
  'update:modelValue': [value: string]
  select: [option: ComboboxOption]
  clear: []
}>()

const rootRef = ref<HTMLElement | null>(null)
const inputRef = ref<HTMLInputElement | null>(null)
const open = ref(false)
const filtering = ref(false)
const activeIndex = ref(-1)
const listId = `combobox-list-${Math.random().toString(36).slice(2, 9)}`

const trimmedValue = computed(() => props.modelValue.trim())

const visibleOptions = computed(() => {
  if (!filtering.value || !trimmedValue.value) {
    return props.options
  }
  const q = trimmedValue.value.toLocaleLowerCase()
  return props.options.filter(
    (opt) =>
      opt.label.toLocaleLowerCase().includes(q) ||
      (opt.fillValue ?? '').toLocaleLowerCase().includes(q),
  )
})

const hasDropdownContent = computed(() => props.loading || visibleOptions.value.length > 0 || Boolean(props.newValueHint && trimmedValue.value && props.selectedId == null))

function openBrowse() {
  if (props.disabled) return
  filtering.value = false
  activeIndex.value = -1
  open.value = true
}

function toggleDropdown() {
  if (props.disabled) return
  if (open.value && !filtering.value) {
    open.value = false
    return
  }
  filtering.value = false
  activeIndex.value = -1
  open.value = true
  inputRef.value?.focus()
}

function handleFocus() {
  if (props.disabled) return
  if (props.options.length > 0 || props.loading) {
    openBrowse()
  }
}

function handleInput(event: Event) {
  const value = (event.target as HTMLInputElement).value
  emit('update:modelValue', value)
  filtering.value = true
  activeIndex.value = -1
  if (props.options.length > 0 || props.loading || (props.newValueHint && value.trim())) {
    open.value = true
  }
}

function chooseOption(option: ComboboxOption) {
  const fill = option.fillValue ?? option.label
  emit('update:modelValue', fill)
  emit('select', option)
  open.value = false
  filtering.value = false
  activeIndex.value = -1
  inputRef.value?.focus()
}

function clearValue() {
  if (props.disabled) return
  emit('update:modelValue', '')
  emit('clear')
  filtering.value = false
  activeIndex.value = -1
  if (props.options.length > 0) {
    open.value = true
  }
  inputRef.value?.focus()
}

function handleKeydown(event: KeyboardEvent) {
  if (props.disabled) return
  if (event.key === 'ArrowDown') {
    event.preventDefault()
    if (!open.value) {
      openBrowse()
      activeIndex.value = visibleOptions.value.length > 0 ? 0 : -1
      return
    }
    if (visibleOptions.value.length > 0) {
      activeIndex.value = (activeIndex.value + 1) % visibleOptions.value.length
    }
  } else if (event.key === 'ArrowUp') {
    event.preventDefault()
    if (!open.value) {
      openBrowse()
      activeIndex.value = visibleOptions.value.length - 1
      return
    }
    if (visibleOptions.value.length > 0) {
      activeIndex.value =
        activeIndex.value <= 0 ? visibleOptions.value.length - 1 : activeIndex.value - 1
    }
  } else if (event.key === 'Enter' && open.value && activeIndex.value >= 0) {
    const target = visibleOptions.value[activeIndex.value]
    if (target) {
      event.preventDefault()
      chooseOption(target)
    }
  } else if (event.key === 'Escape' && open.value) {
    event.preventDefault()
    open.value = false
    activeIndex.value = -1
  }
}

function handleOutsidePointer(event: PointerEvent) {
  if (!open.value) return
  const target = event.target as Node | null
  if (rootRef.value && target && !rootRef.value.contains(target)) {
    open.value = false
    filtering.value = false
    activeIndex.value = -1
  }
}

watch(
  () => props.disabled,
  (isDisabled) => {
    if (isDisabled) open.value = false
  },
)

onMounted(() => {
  document.addEventListener('pointerdown', handleOutsidePointer)
})

onBeforeUnmount(() => {
  document.removeEventListener('pointerdown', handleOutsidePointer)
})
</script>

<template>
  <div ref="rootRef" class="editable-combobox" :class="{ 'is-open': open, 'is-disabled': disabled }">
    <div class="combo-control">
      <input
        ref="inputRef"
        type="text"
        class="combo-input"
        role="combobox"
        autocomplete="off"
        :value="modelValue"
        :placeholder="placeholder"
        :aria-label="ariaLabel"
        :aria-expanded="open && hasDropdownContent"
        :aria-controls="listId"
        aria-autocomplete="list"
        :maxlength="maxlength"
        :disabled="disabled"
        @focus="handleFocus"
        @input="handleInput"
        @keydown="handleKeydown"
      />
      <div class="combo-actions">
        <button
          v-if="modelValue && !disabled"
          type="button"
          class="combo-icon-btn combo-clear"
          aria-label="清空输入"
          tabindex="-1"
          @mousedown.prevent
          @click="clearValue"
        >
          <X :size="14" :stroke-width="2" aria-hidden="true" />
        </button>
        <button
          v-if="options.length > 0 || loading"
          type="button"
          class="combo-icon-btn combo-toggle"
          :aria-label="open ? '收起选项列表' : '展开选项列表'"
          :disabled="disabled"
          tabindex="-1"
          @mousedown.prevent
          @click="toggleDropdown"
        >
          <LoaderCircle v-if="loading" :size="15" class="is-spinning" aria-hidden="true" />
          <ChevronDown v-else :size="15" :stroke-width="2" class="combo-chev" :class="{ 'is-open': open }" aria-hidden="true" />
        </button>
      </div>
    </div>

    <div
      v-if="open && hasDropdownContent"
      :id="listId"
      class="combo-dropdown"
      role="listbox"
      :aria-label="`${ariaLabel || '选项'}列表`"
    >
      <p v-if="loading" class="combo-state">正在加载选项…</p>
      <template v-else>
        <button
          v-for="(option, index) in visibleOptions"
          :key="option.id"
          type="button"
          role="option"
          class="combo-option"
          :class="{
            'is-selected': selectedId === option.id,
            'is-active': activeIndex === index,
          }"
          :aria-selected="selectedId === option.id"
          @mousedown.prevent
          @mouseenter="activeIndex = index"
          @click="chooseOption(option)"
        >
          <span class="combo-option-label">{{ option.label }}</span>
          <Check v-if="selectedId === option.id" :size="14" :stroke-width="2.2" class="combo-check" aria-hidden="true" />
        </button>
        <p v-if="newValueHint && trimmedValue && selectedId == null" class="combo-new-hint">
          {{ newValueHint }}
        </p>
      </template>
    </div>
  </div>
</template>

<style scoped>
.editable-combobox {
  position: relative;
  width: 100%;
}

.combo-control {
  display: flex;
  align-items: center;
  width: 100%;
  min-height: 44px;
  padding: 0 8px 0 12px;
  border-radius: 7px;
  border: 1px solid var(--border-200);
  background: var(--bg-page);
  transition: border-color 140ms ease, background-color 140ms ease;
}

.editable-combobox:focus-within .combo-control,
.editable-combobox.is-open .combo-control {
  border-color: var(--primary-600);
}

.editable-combobox.is-disabled .combo-control {
  opacity: 0.6;
  cursor: not-allowed;
}

.combo-input {
  flex: 1 1 auto;
  min-width: 0;
  height: 42px;
  border: 0;
  padding: 0;
  background: transparent;
  color: var(--text-900);
  font-size: 14px;
  line-height: 1.5;
  outline: none;
}

.combo-input::placeholder {
  color: var(--text-500);
}

.combo-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}

.combo-icon-btn {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: var(--text-500);
  cursor: pointer;
  transition: background-color 120ms ease, color 120ms ease;
}

.combo-icon-btn:hover:not(:disabled) {
  background: var(--surface-hover, var(--primary-50));
  color: var(--text-900);
}

.combo-chev {
  transition: transform 150ms ease;
}

.combo-chev.is-open {
  transform: rotate(180deg);
}

.is-spinning {
  animation: combo-spin 1s linear infinite;
}

@keyframes combo-spin {
  to { transform: rotate(360deg); }
}

.combo-dropdown {
  position: absolute;
  top: calc(100% + 6px);
  left: 0;
  right: 0;
  z-index: 60;
  max-height: 248px;
  overflow-y: auto;
  padding: 5px;
  border-radius: 8px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  box-shadow: var(--shadow-float, 0 10px 26px rgba(15, 23, 21, 0.12));
}

.combo-option {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-height: 36px;
  padding: 7px 10px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--text-700);
  font-size: 13.5px;
  line-height: 1.45;
  text-align: left;
  cursor: pointer;
  transition: background-color 110ms ease, color 110ms ease;
}

.combo-option:hover,
.combo-option.is-active {
  background: var(--surface-hover, var(--primary-50));
  color: var(--text-900);
}

.combo-option.is-selected {
  color: var(--primary-700);
  font-weight: 600;
  background: var(--primary-50);
}

.combo-option-label {
  min-width: 0;
  overflow-wrap: anywhere;
}

.combo-check {
  flex-shrink: 0;
  color: var(--primary-600);
}

.combo-state,
.combo-new-hint {
  margin: 0;
  padding: 8px 10px;
  font-size: 12.5px;
  color: var(--text-500);
  line-height: 1.5;
}

.combo-new-hint {
  border-top: 1px solid var(--border-100, var(--border-200));
  margin-top: 4px;
}

.combo-new-hint:first-child {
  border-top: 0;
  margin-top: 0;
}

@media (prefers-reduced-motion: reduce) {
  .combo-control,
  .combo-icon-btn,
  .combo-chev,
  .combo-option {
    transition: none !important;
  }
  .is-spinning {
    animation: none !important;
  }
}
</style>
