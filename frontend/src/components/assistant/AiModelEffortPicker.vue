<template>
  <div ref="wrapRef" class="ai-picker-wrap">
    <div
      v-if="open && activeSelection"
      class="anchored-dropup"
      :class="mode === 'models' ? 'model-list-card' : 'effort-card'"
      role="dialog"
      aria-label="模型与思考强度选择器"
      @mousedown.stop
      @click.stop
    >
      <!-- 视图 1：思考强度平滑滑条 -->
      <template v-if="mode === 'effort'">
        <div class="effort-card-head">
          <span class="effort-head-spacer" aria-hidden="true" />
          <div class="effort-head-center">
            <div class="effort-value-label">{{ displayEffortLabel }}</div>
            <button
              type="button"
              class="effort-model-drill"
              title="按供应商切换模型"
              @click="mode = 'models'"
            >
              <span>{{ activeSelection.model }}</span>
              <ChevronRight :size="12" :stroke-width="2.2" aria-hidden="true" />
            </button>
          </div>
          <button
            type="button"
            class="effort-head-icon"
            title="恢复默认（高）"
            aria-label="恢复默认思考强度"
            @click="chooseEffort('high')"
          >
            <RotateCcw :size="15" aria-hidden="true" />
          </button>
        </div>

        <div
          ref="sliderRef"
          class="effort-slider-shell"
          :class="{ 'is-dragging': dragging }"
          :style="{ '--t': String(displayRatio) }"
          role="slider"
          tabindex="0"
          aria-label="推理强度滑块"
          :aria-valuemin="0"
          :aria-valuemax="3"
          :aria-valuenow="currentIndex"
          :aria-valuetext="displayEffortLabel"
          @pointerdown="onSliderPointerDown"
          @keydown="onSliderKeydown"
        >
          <div class="effort-slider-fill" />
          <div class="effort-slider-dots" aria-hidden="true">
            <span
              v-for="(tier, idx) in EFFORT_TIERS"
              :key="tier.value"
              class="effort-notch"
              :class="{
                'is-passed': idx <= displayIndex,
                'is-current': idx === displayIndex,
              }"
              :style="{ left: notchLeft(idx) }"
            />
          </div>
          <div class="effort-thumb" aria-hidden="true" />
        </div>

        <div class="effort-scale-captions">
          <button
            v-for="(tier, idx) in EFFORT_TIERS"
            :key="tier.value"
            type="button"
            :class="{ 'is-current': idx === displayIndex }"
            :style="{ left: notchLeft(idx) }"
            @click="chooseEffort(tier.value)"
          >
            {{ tier.label }}
          </button>
        </div>
      </template>

      <!-- 视图 2：按供应商分组选择模型（选完自动回到思考强度） -->
      <template v-else>
        <div class="model-list-head">
          <button type="button" class="model-list-back" @click="mode = 'effort'">
            <ChevronLeft :size="13" aria-hidden="true" />
            思考强度
          </button>
          <span class="model-list-caption">选择模型</span>
        </div>

        <div class="model-list-scroll" role="listbox" aria-label="已启用供应商与模型列表">
          <div v-for="prov in enabledProviders" :key="prov.id" class="model-group">
            <div class="model-group-label">
              <span>{{ prov.name }}</span>
              <span class="proto-tag" :class="prov.protocol === 'anthropic' ? 'is-anthropic' : 'is-openai'">
                {{ prov.protocol === 'anthropic' ? 'Anthropic' : 'OpenAI' }}
              </span>
            </div>
            <button
              v-for="modelId in prov.models"
              :key="`${prov.id}-${modelId}`"
              type="button"
              class="model-list-item"
              :class="{
                'is-current': activeSelection.provider.id === prov.id && activeSelection.model === modelId,
              }"
              role="option"
              :aria-selected="activeSelection.provider.id === prov.id && activeSelection.model === modelId"
              @click="onPickModel(prov.id, modelId)"
            >
              <span class="model-item-name">{{ modelId }}</span>
              <Check
                v-if="activeSelection.provider.id === prov.id && activeSelection.model === modelId"
                class="model-item-check"
                :size="14"
                :stroke-width="2.4"
                aria-hidden="true"
              />
            </button>
          </div>
        </div>

        <div class="model-list-foot">
          <span class="model-foot-count">{{ enabledProviders.length }} 家供应商</span>
          <button type="button" class="model-manage-btn" @click="onManageProviders">
            管理供应商…
          </button>
        </div>
      </template>
    </div>

    <button
      type="button"
      class="unified-pill-trigger"
      :class="{ 'is-warn': !activeSelection, 'is-open': open }"
      :aria-expanded="open"
      :title="activeSelection ? `${activeSelection.provider.name} / ${activeSelection.model}` : '请先配置模型'"
      @click="onTriggerClick"
    >
      <template v-if="!activeSelection">
        <span class="unified-pill-model">请先配置模型</span>
      </template>
      <template v-else-if="open && mode === 'effort'">
        <span class="unified-pill-effort">选择推理强度</span>
      </template>
      <template v-else>
        <span class="unified-pill-model">{{ activeSelection.model }}</span>
        <span class="unified-pill-effort">{{ currentEffortLabel }}</span>
      </template>
      <ChevronDown class="unified-pill-chevron" :size="12" aria-hidden="true" />
    </button>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Check, ChevronDown, ChevronLeft, ChevronRight, RotateCcw } from 'lucide-vue-next'
import type { UserAiProviderVO } from '@/api/aiConfig'
import { EFFORT_TIERS, effortLabelOf, type ReasoningEffort } from '@/utils/aiProvider'

const props = defineProps<{
  enabledProviders: UserAiProviderVO[]
  activeSelection: { provider: UserAiProviderVO; model: string } | null
  effort: ReasoningEffort
}>()

const emit = defineEmits<{
  selectEffort: [effort: ReasoningEffort]
  selectModel: [providerId: number, model: string]
  openConfig: []
}>()

const wrapRef = ref<HTMLElement | null>(null)
const sliderRef = ref<HTMLElement | null>(null)
const open = ref(false)
const mode = ref<'effort' | 'models'>('effort')
const dragging = ref(false)
const dragRatio = ref(0.666667)
const dragIndex = ref(2)
let suppressNextOutsideClick = false

const currentIndex = computed(() =>
  Math.max(0, EFFORT_TIERS.findIndex((t) => t.value === props.effort)),
)
const displayIndex = computed(() => (dragging.value ? dragIndex.value : currentIndex.value))
const displayRatio = computed(() =>
  dragging.value ? dragRatio.value : currentIndex.value / (EFFORT_TIERS.length - 1),
)
const currentEffortLabel = computed(() => effortLabelOf(props.effort))
const displayEffortLabel = computed(() => EFFORT_TIERS[displayIndex.value]?.label ?? '高')

watch(
  () => props.activeSelection,
  (sel) => {
    if (!sel) open.value = false
  },
)

function notchLeft(idx: number): string {
  return `calc(14px + (100% - 28px) * ${(idx / (EFFORT_TIERS.length - 1)).toFixed(6)})`
}

function onTriggerClick(): void {
  if (!props.activeSelection) {
    open.value = false
    emit('openConfig')
    return
  }
  if (open.value) {
    open.value = false
  } else {
    mode.value = 'effort'
    open.value = true
  }
}

function chooseEffort(effort: ReasoningEffort): void {
  if (effort !== props.effort) {
    emit('selectEffort', effort)
  }
}

function onPickModel(providerId: number, model: string): void {
  emit('selectModel', providerId, model)
  // 选完模型后直接返回思考强度滑条视图，方便继续微调或确认
  mode.value = 'effort'
}

function onManageProviders(): void {
  open.value = false
  emit('openConfig')
}

function ratioFromClientX(clientX: number): { ratio: number; nearestIndex: number } {
  const el = sliderRef.value
  if (!el) return { ratio: displayRatio.value, nearestIndex: currentIndex.value }
  const rect = el.getBoundingClientRect()
  const usable = Math.max(1, rect.width - 28)
  const raw = (clientX - rect.left - 14) / usable
  const ratio = Math.max(0, Math.min(1, raw))
  const nearestIndex = Math.round(ratio * (EFFORT_TIERS.length - 1))
  return { ratio, nearestIndex }
}

function onSliderPointerDown(e: PointerEvent): void {
  if (e.button !== 0 && e.pointerType === 'mouse') return
  e.preventDefault()
  const { ratio, nearestIndex } = ratioFromClientX(e.clientX)
  dragging.value = true
  dragRatio.value = ratio
  dragIndex.value = nearestIndex
  window.addEventListener('pointermove', onWindowPointerMove)
  window.addEventListener('pointerup', onWindowPointerUp)
  window.addEventListener('pointercancel', onWindowPointerUp)
}

function onWindowPointerMove(e: PointerEvent): void {
  if (!dragging.value) return
  const { ratio, nearestIndex } = ratioFromClientX(e.clientX)
  dragRatio.value = ratio
  dragIndex.value = nearestIndex
}

function onWindowPointerUp(e: PointerEvent): void {
  if (!dragging.value) return
  const { nearestIndex } = ratioFromClientX(e.clientX)
  dragging.value = false
  suppressNextOutsideClick = true
  window.setTimeout(() => {
    suppressNextOutsideClick = false
  }, 0)
  removeDragListeners()
  const chosen = EFFORT_TIERS[nearestIndex]?.value
  if (chosen && chosen !== props.effort) {
    emit('selectEffort', chosen)
  }
}

function removeDragListeners(): void {
  window.removeEventListener('pointermove', onWindowPointerMove)
  window.removeEventListener('pointerup', onWindowPointerUp)
  window.removeEventListener('pointercancel', onWindowPointerUp)
}

function onSliderKeydown(e: KeyboardEvent): void {
  let nextIdx = currentIndex.value
  if (e.key === 'ArrowRight' || e.key === 'ArrowUp') {
    nextIdx = Math.min(EFFORT_TIERS.length - 1, nextIdx + 1)
  } else if (e.key === 'ArrowLeft' || e.key === 'ArrowDown') {
    nextIdx = Math.max(0, nextIdx - 1)
  } else if (e.key === 'Home') {
    nextIdx = 0
  } else if (e.key === 'End') {
    nextIdx = EFFORT_TIERS.length - 1
  } else {
    return
  }
  e.preventDefault()
  chooseEffort(EFFORT_TIERS[nextIdx].value)
}

function onOutsidePointerDown(e: PointerEvent): void {
  if (!open.value || dragging.value || suppressNextOutsideClick) return
  const target = e.target as Node | null
  const path = typeof e.composedPath === 'function' ? e.composedPath() : []
  if (wrapRef.value && !path.includes(wrapRef.value) && (!target || !wrapRef.value.contains(target))) {
    open.value = false
  }
}

function onDocumentKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape' && open.value) {
    open.value = false
  }
}

onMounted(() => {
  document.addEventListener('pointerdown', onOutsidePointerDown)
  document.addEventListener('keydown', onDocumentKeydown)
})

onBeforeUnmount(() => {
  removeDragListeners()
  document.removeEventListener('pointerdown', onOutsidePointerDown)
  document.removeEventListener('keydown', onDocumentKeydown)
})
</script>

<style scoped>
.ai-picker-wrap {
  --picker-card-fill: var(--workspace-card-fill, var(--bg-surface));
  --picker-card-border: var(--workspace-card-border, var(--border-200));
  --picker-shadow: 0 14px 36px -12px rgba(15, 23, 21, 0.16), 0 2px 6px rgba(15, 23, 21, 0.06);
  --muted-fg: #6b7271;
  --slider-track: #e6e8e8;
  --notch-passed-bg: rgba(255, 255, 255, 0.85);
  --notch-passed-opacity: 0.9;
  --proto-openai-bg: #f1f6f4;
  --proto-openai-fg: #19685f;
  --proto-anthropic-bg: #f7f3eb;
  --proto-anthropic-fg: #7a5819;
  --warn-surface: #faf6ec;
  --warn-border: #e5d8b8;
  --warn-text: #7a5819;
  position: relative;
  display: inline-flex;
  align-items: center;
}

:global(html.dark .ai-picker-wrap) {
  --muted-fg: #8b9391;
  --picker-shadow: 0 20px 50px -10px rgba(0, 0, 0, 0.72);
  --slider-track: #262b2a;
  --notch-passed-bg: #0a1412;
  --notch-passed-opacity: 0.72;
  --proto-openai-bg: #172724;
  --proto-openai-fg: #6fd3c1;
  --proto-anthropic-bg: #292319;
  --proto-anthropic-fg: #e2c283;
  --warn-surface: #242119;
  --warn-border: #4d4024;
  --warn-text: #dfbe7b;
}

.unified-pill-trigger {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 32px;
  max-width: 230px;
  padding: 0 10px;
  border-radius: 999px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--muted-fg);
  font-size: 12.5px;
  font-weight: 500;
  transition: background-color 140ms ease, border-color 140ms ease, color 140ms ease;
}

.unified-pill-trigger:hover,
.unified-pill-trigger.is-open {
  background: var(--surface-sunken);
  color: var(--text-900);
}

.unified-pill-trigger.is-warn {
  background: var(--warn-surface);
  color: var(--warn-text);
  border: 1px solid var(--warn-border);
}

.unified-pill-model {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 136px;
  font-weight: 500;
  color: inherit;
}

.unified-pill-trigger.is-warn .unified-pill-model {
  color: var(--warn-text);
}

.unified-pill-effort {
  color: var(--muted-fg);
  white-space: nowrap;
}

.unified-pill-chevron {
  flex-shrink: 0;
  color: var(--muted-fg);
  transition: transform 160ms ease;
}

.unified-pill-trigger.is-open .unified-pill-chevron {
  transform: rotate(180deg);
}

/* 紧贴触发胶囊正上方 6px 展开 */
.anchored-dropup {
  position: absolute;
  bottom: calc(100% + 6px);
  right: 0;
  z-index: 35;
  border-radius: 16px;
  background: var(--picker-card-fill);
  border: 1px solid var(--picker-card-border);
  box-shadow: var(--picker-shadow);
  display: flex;
  flex-direction: column;
  animation: dropup-in 150ms cubic-bezier(.22, 1, .36, 1);
}

@keyframes dropup-in {
  from {
    opacity: 0;
    transform: translateY(4px) scale(0.985);
  }
  to {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}

.effort-card {
  width: 286px;
  padding: 14px 16px 15px;
  gap: 12px;
}

.effort-card-head {
  display: grid;
  grid-template-columns: 30px minmax(0, 1fr) 30px;
  align-items: start;
  gap: 6px;
}

.effort-head-spacer {
  width: 28px;
  height: 28px;
}

.effort-head-icon {
  width: 28px;
  height: 28px;
  border-radius: 999px;
  display: grid;
  place-items: center;
  color: var(--muted-fg);
  transition: background-color 130ms ease, color 130ms ease;
}

.effort-head-icon:hover {
  background: var(--surface-sunken);
  color: var(--primary-700);
}

.effort-head-center {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 2px;
}

.effort-value-label {
  font-size: 16px;
  font-weight: 700;
  color: var(--primary-600);
  line-height: 1.25;
}

.effort-model-drill {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  max-width: 185px;
  padding: 2px 7px;
  border-radius: 6px;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--text-700);
  transition: background-color 120ms ease, color 120ms ease;
}

.effort-model-drill:hover {
  background: var(--surface-sunken);
  color: var(--primary-700);
}

.effort-model-drill span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.effort-slider-shell {
  --t: 0.666667;
  position: relative;
  height: 28px;
  border-radius: 999px;
  background: var(--slider-track);
  user-select: none;
  touch-action: none;
  cursor: pointer;
}

.effort-slider-fill {
  position: absolute;
  left: 2px;
  top: 2px;
  bottom: 2px;
  width: calc(24px + (100% - 28px) * var(--t));
  border-radius: 999px;
  background: var(--primary-600);
  transition: width 220ms cubic-bezier(.22, 1, .36, 1);
  pointer-events: none;
}

.effort-slider-dots {
  position: absolute;
  inset: 0;
  z-index: 2;
  pointer-events: none;
}

.effort-notch {
  position: absolute;
  top: 50%;
  width: 4px;
  height: 4px;
  border-radius: 50%;
  transform: translate(-50%, -50%);
  background: var(--muted-fg);
  opacity: 0.65;
  transition: opacity 140ms ease, background-color 140ms ease;
}

.effort-notch.is-passed {
  background: var(--notch-passed-bg);
  opacity: var(--notch-passed-opacity);
}

.effort-notch.is-current {
  opacity: 0;
}

.effort-thumb {
  position: absolute;
  top: 2px;
  left: calc(14px + (100% - 28px) * var(--t));
  z-index: 3;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: #ffffff;
  border: 2px solid var(--primary-600);
  box-shadow: 0 2px 6px rgba(11, 36, 34, 0.22);
  transform: translateX(-50%);
  transition: left 220ms cubic-bezier(.22, 1, .36, 1), transform 140ms ease;
  pointer-events: none;
}

.effort-slider-shell:hover .effort-thumb {
  transform: translateX(-50%) scale(1.05);
}

.effort-slider-shell.is-dragging .effort-slider-fill,
.effort-slider-shell.is-dragging .effort-thumb {
  transition: none !important;
}

.effort-slider-shell.is-dragging .effort-thumb {
  transform: translateX(-50%) scale(1.08);
}

.effort-scale-captions {
  position: relative;
  height: 18px;
  margin-top: -3px;
}

.effort-scale-captions button {
  position: absolute;
  top: 0;
  transform: translateX(-50%);
  font-size: 11px;
  line-height: 18px;
  color: var(--muted-fg);
  padding: 0 4px;
  border-radius: 4px;
  white-space: nowrap;
  transition: color 140ms ease;
}

.effort-scale-captions button:hover {
  color: var(--text-900);
}

.effort-scale-captions button.is-current {
  color: var(--primary-700);
  font-weight: 700;
}

/* 模型列表视图 */
.model-list-card {
  width: 292px;
  max-height: min(360px, 52svh);
}

.model-list-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 14px 6px;
}

.model-list-caption {
  font-size: 12px;
  color: var(--muted-fg);
  font-weight: 500;
}

.model-list-back {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 2px 7px;
  border-radius: 6px;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--primary-700);
}

.model-list-back:hover {
  background: var(--primary-50);
}

.model-list-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 2px 6px 8px;
}

.model-group + .model-group {
  margin-top: 6px;
  padding-top: 6px;
  border-top: 1px solid var(--border-100);
}

.model-group-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  padding: 4px 8px 3px;
  font-size: 11px;
  font-weight: 600;
  color: var(--muted-fg);
}

.proto-tag {
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 10px;
  font-weight: 600;
  line-height: 1.5;
}

.proto-tag.is-openai {
  background: var(--proto-openai-bg);
  color: var(--proto-openai-fg);
}

.proto-tag.is-anthropic {
  background: var(--proto-anthropic-bg);
  color: var(--proto-anthropic-fg);
}

.model-list-item {
  width: 100%;
  min-height: 33px;
  padding: 5px 10px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  text-align: left;
  font-size: 13px;
  color: var(--text-900);
  transition: background-color 120ms ease;
}

.model-list-item:hover {
  background: var(--surface-sunken);
}

.model-list-item.is-current {
  font-weight: 600;
  color: var(--primary-700);
  background: var(--primary-50);
}

.model-item-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.model-item-check {
  flex-shrink: 0;
  color: var(--primary-600);
}

.model-list-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 12px;
  border-top: 1px solid var(--border-100);
}

.model-foot-count {
  font-size: 11px;
  color: var(--muted-fg);
}

.model-manage-btn {
  padding: 4px 8px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--primary-700);
}

.model-manage-btn:hover {
  background: var(--primary-50);
}

@media (prefers-reduced-motion: reduce) {
  .anchored-dropup,
  .effort-slider-fill,
  .effort-thumb {
    animation: none;
    transition: none;
  }
}
</style>
