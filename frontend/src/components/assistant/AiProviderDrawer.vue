<template>
  <Teleport to="body">
    <div
      v-if="open"
      class="provider-drawer-backdrop"
      role="presentation"
      @click.self="closeDrawer"
    >
      <div
        ref="drawerRef"
        class="provider-drawer"
        role="dialog"
        aria-modal="true"
        :aria-label="view === 'list' ? 'API 与多供应商配置' : editingId == null ? '添加供应商' : '编辑供应商'"
        tabindex="-1"
      >
        <div class="drawer-head">
          <div class="drawer-title-group">
            <button
              v-if="view === 'edit'"
              type="button"
              class="drawer-back-btn"
              @click="returnToList"
            >
              <ChevronLeft :size="15" aria-hidden="true" />
              返回列表
            </button>
            <h2 class="drawer-title">
              {{ view === 'list' ? 'API 与多供应商配置' : editingId == null ? '添加供应商' : '编辑供应商' }}
            </h2>
          </div>
          <button
            type="button"
            class="drawer-close-btn"
            aria-label="关闭配置抽屉"
            @click="closeDrawer"
          >
            <X :size="16" aria-hidden="true" />
          </button>
        </div>

        <div class="drawer-body">
          <div class="drawer-security-note">
            <ShieldCheck :size="15" aria-hidden="true" />
            <span>个人 API 密钥经服务端 AES-256 加密存储并拦截内网地址，界面仅回显掩码尾号；未配置时不会调用其他人的全局密钥。</span>
          </div>

          <div v-if="store.loadError" class="drawer-alert is-err" role="alert">
            <span>{{ store.loadError }}</span>
            <button type="button" class="inline-retry-btn" @click="store.refresh()">重试</button>
          </div>

          <!-- 列表视图：按协议筛选 + 供应商卡片 -->
          <template v-if="view === 'list'">
            <div class="cc-toolbar">
              <div class="cc-filter-tabs" role="tablist" aria-label="按协议筛选供应商">
                <button
                  type="button"
                  class="cc-filter-btn"
                  :class="{ 'is-active': filterProto === 'all' }"
                  role="tab"
                  :aria-selected="filterProto === 'all'"
                  @click="filterProto = 'all'"
                >
                  全部 ({{ store.providers.length }})
                </button>
                <button
                  type="button"
                  class="cc-filter-btn"
                  :class="{ 'is-active': filterProto === 'openai' }"
                  role="tab"
                  :aria-selected="filterProto === 'openai'"
                  @click="filterProto = 'openai'"
                >
                  OpenAI 兼容
                </button>
                <button
                  type="button"
                  class="cc-filter-btn"
                  :class="{ 'is-active': filterProto === 'anthropic' }"
                  role="tab"
                  :aria-selected="filterProto === 'anthropic'"
                  @click="filterProto = 'anthropic'"
                >
                  Anthropic
                </button>
              </div>
              <button type="button" class="btn-primary" @click="startCreate">
                <Plus :size="14" aria-hidden="true" />
                添加供应商
              </button>
            </div>

            <div v-if="store.loading && !store.loaded" class="drawer-empty" role="status">
              正在读取个人配置…
            </div>

            <div v-else-if="!filteredProviders.length" class="drawer-empty">
              <p>暂无{{ filterProto === 'all' ? '' : filterProto === 'openai' ? ' OpenAI 兼容' : ' Anthropic' }}供应商配置</p>
              <button type="button" class="btn-primary" @click="startCreate">
                <Plus :size="14" aria-hidden="true" />
                添加第一个供应商
              </button>
            </div>

            <div v-else class="cc-card-list">
              <article
                v-for="p in filteredProviders"
                :key="p.id"
                class="cc-card"
                :class="{
                  'is-active-provider': activeProviderId === p.id,
                  'is-disabled': !p.enabled,
                }"
              >
                <div class="cc-card-top">
                  <div class="cc-provider-id">
                    <span class="cc-provider-avatar">{{ deriveProviderShort(p.name) }}</span>
                    <div class="cc-provider-meta">
                      <div class="cc-provider-title-row">
                        <span class="cc-provider-name">{{ p.name }}</span>
                        <span
                          class="proto-badge"
                          :class="p.protocol === 'anthropic' ? 'is-anthropic' : 'is-openai'"
                        >
                          {{ p.protocol === 'anthropic' ? 'Anthropic' : 'OpenAI' }}
                        </span>
                      </div>
                      <div class="cc-provider-url" :title="p.baseUrl">{{ p.baseUrl }}</div>
                    </div>
                  </div>

                  <button
                    type="button"
                    class="cc-switch"
                    role="switch"
                    :aria-checked="p.enabled"
                    :aria-label="`${p.enabled ? '停用' : '启用'} ${p.name}`"
                    :disabled="mutating"
                    @click="handleToggle(p)"
                  >
                    <span class="cc-switch-knob" />
                  </button>
                </div>

                <div class="cc-model-chips">
                  <button
                    v-for="m in p.models"
                    :key="m"
                    type="button"
                    class="cc-model-chip"
                    :class="{ 'is-current': activeProviderId === p.id && activeModel === m }"
                    :disabled="!p.enabled || mutating"
                    @click="handleActivateModel(p, m)"
                  >
                    <Check
                      v-if="activeProviderId === p.id && activeModel === m"
                      :size="11"
                      :stroke-width="2.6"
                      aria-hidden="true"
                    />
                    {{ m }}
                  </button>
                </div>

                <div class="cc-card-foot">
                  <div class="cc-card-telemetry">
                    <span class="cc-key-mask">{{ p.apiKeyHint }}</span>
                    <span v-if="p.lastLatencyMs != null" class="cc-latency-pill">
                      {{ p.lastLatencyMs }} ms
                    </span>
                  </div>

                  <div class="cc-card-actions">
                    <button
                      type="button"
                      class="btn-outline"
                      :disabled="testingProviderId === p.id"
                      @click="handleCardTest(p)"
                    >
                      {{ testingProviderId === p.id ? '测试中…' : '测试连通性' }}
                    </button>
                    <button type="button" class="btn-outline" @click="startEdit(p)">编辑</button>
                    <button
                      type="button"
                      class="btn-outline is-danger"
                      :disabled="mutating"
                      @click="handleDelete(p)"
                    >
                      删除
                    </button>
                  </div>
                </div>

                <div
                  v-if="cardTestFeedback[p.id]"
                  class="card-test-note"
                  :class="cardTestFeedback[p.id].ok ? 'is-ok' : 'is-err'"
                  role="status"
                >
                  {{ cardTestFeedback[p.id].message }}
                </div>
              </article>
            </div>
          </template>

          <!-- 编辑 / 新增表单（纯手填，零预设模板） -->
          <template v-else>
            <div class="api-form">
              <div class="form-field">
                <label class="form-label" for="byok-provider-name">供应商名称</label>
                <div class="input-shell">
                  <input
                    id="byok-provider-name"
                    v-model="draft.name"
                    type="text"
                    maxlength="80"
                    placeholder="例如：DeepSeek / Claude 中转 / 个人 API"
                  />
                </div>
              </div>

              <div class="form-field">
                <div class="form-label-row">
                  <span class="form-label">接入协议</span>
                  <span class="form-sub-hint">
                    {{ draft.protocol === 'anthropic' ? '/v1/messages' : '/chat/completions' }}
                  </span>
                </div>
                <div class="proto-segmented" role="radiogroup" aria-label="接口协议">
                  <button
                    type="button"
                    class="proto-btn"
                    :class="{ 'is-active': draft.protocol === 'openai' }"
                    role="radio"
                    :aria-checked="draft.protocol === 'openai'"
                    @click="draft.protocol = 'openai'"
                  >
                    OpenAI 兼容
                  </button>
                  <button
                    type="button"
                    class="proto-btn"
                    :class="{ 'is-active': draft.protocol === 'anthropic' }"
                    role="radio"
                    :aria-checked="draft.protocol === 'anthropic'"
                    @click="draft.protocol = 'anthropic'"
                  >
                    Anthropic
                  </button>
                </div>
              </div>

              <div class="form-field">
                <label class="form-label" for="byok-base-url">Base URL</label>
                <div class="input-shell">
                  <input
                    id="byok-base-url"
                    v-model="draft.baseUrl"
                    class="is-mono"
                    type="url"
                    maxlength="500"
                    :placeholder="draft.protocol === 'anthropic' ? 'https://api.anthropic.com' : 'https://api.openai.com/v1'"
                  />
                </div>
                <div class="endpoint-preview">
                  端点预览：<strong>POST {{ endpointPreview }}</strong>
                </div>
              </div>

              <div class="form-field">
                <div class="form-label-row">
                  <label class="form-label" for="byok-api-key">API Key</label>
                  <span v-if="editingId != null && editingHint" class="form-sub-hint">
                    当前尾号 {{ editingHint }}（留空保留原密钥）
                  </span>
                </div>
                <div class="input-shell">
                  <input
                    id="byok-api-key"
                    v-model="draft.apiKey"
                    class="is-mono"
                    :type="showKey ? 'text' : 'password'"
                    maxlength="512"
                    autocomplete="off"
                    :placeholder="editingId != null
                      ? '留空保持当前已加密密钥，或输入新密钥覆盖'
                      : draft.protocol === 'anthropic'
                        ? 'sk-ant-...'
                        : 'sk-...'"
                  />
                  <button
                    type="button"
                    class="input-eye-btn"
                    :aria-label="showKey ? '隐藏 API Key' : '显示 API Key'"
                    @click="showKey = !showKey"
                  >
                    <EyeOff v-if="showKey" :size="15" aria-hidden="true" />
                    <Eye v-else :size="15" aria-hidden="true" />
                  </button>
                </div>
              </div>

              <div class="form-field">
                <div class="form-label-row">
                  <label class="form-label" for="byok-new-model">模型列表</label>
                  <span class="form-sub-hint">输入模型 ID 后回车或点击添加</span>
                </div>

                <div class="model-editor-row">
                  <div class="input-shell model-input-grow">
                    <input
                      id="byok-new-model"
                      v-model="newModelInput"
                      class="is-mono"
                      type="text"
                      maxlength="120"
                      :placeholder="draft.protocol === 'anthropic' ? '如：claude-3-7-sonnet-20250219' : '如：deepseek-chat'"
                      @keydown.enter.prevent="appendModelInput"
                    />
                  </div>
                  <button type="button" class="btn-outline" @click="appendModelInput">
                    <Plus :size="13" aria-hidden="true" />
                    添加
                  </button>
                </div>

                <div v-if="draft.models.length" class="form-model-tags">
                  <span v-for="(m, idx) in draft.models" :key="m" class="form-model-tag">
                    <span>{{ m }}</span>
                    <button
                      type="button"
                      class="tag-remove-btn"
                      :aria-label="`移除模型 ${m}`"
                      @click="draft.models.splice(idx, 1)"
                    >
                      <X :size="12" aria-hidden="true" />
                    </button>
                  </span>
                </div>
              </div>

              <div v-if="formError" class="drawer-alert is-err" role="alert">
                {{ formError }}
              </div>
              <div
                v-if="formTestResult"
                class="drawer-alert"
                :class="formTestResult.ok ? 'is-ok' : 'is-err'"
                role="status"
              >
                {{ formTestResult.message }}
              </div>
            </div>
          </template>
        </div>

        <footer v-if="view === 'edit'" class="drawer-foot">
          <button
            type="button"
            class="btn-outline"
            :disabled="formTesting || saving"
            @click="handleFormTest"
          >
            {{ formTesting ? '正在测速…' : '测试连通性' }}
          </button>
          <div class="drawer-foot-right">
            <button type="button" class="btn-outline" :disabled="saving" @click="returnToList">
              取消
            </button>
            <button type="button" class="btn-primary" :disabled="saving" @click="handleFormSave">
              {{ saving ? '保存中…' : '保存配置' }}
            </button>
          </div>
        </footer>
      </div>
    </div>
  </Teleport>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Check, ChevronLeft, Eye, EyeOff, Plus, ShieldCheck, X } from 'lucide-vue-next'
import type { UserAiProviderVO } from '@/api/aiConfig'
import { useAiConfigStore } from '@/stores/aiConfig'
import {
  deriveProviderShort,
  previewAiEndpoint,
  type AiProtocol,
} from '@/utils/aiProvider'

const props = defineProps<{
  open: boolean
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const store = useAiConfigStore()
const drawerRef = ref<HTMLElement | null>(null)
const view = ref<'list' | 'edit'>('list')
const filterProto = ref<'all' | AiProtocol>('all')
const editingId = ref<number | null>(null)
const editingHint = ref('')
const showKey = ref(false)
const newModelInput = ref('')
const saving = ref(false)
const mutating = ref(false)
const formTesting = ref(false)
const testingProviderId = ref<number | null>(null)
const formError = ref('')
const formTestResult = ref<{ ok: boolean; message: string } | null>(null)
const cardTestFeedback = reactive<Record<number, { ok: boolean; message: string }>>({})

const draft = reactive<{
  name: string
  protocol: AiProtocol
  baseUrl: string
  apiKey: string
  models: string[]
  enabled: boolean
}>({
  name: '',
  protocol: 'openai',
  baseUrl: '',
  apiKey: '',
  models: [],
  enabled: true,
})

const activeProviderId = computed(() => store.activeSelection?.provider.id ?? null)
const activeModel = computed(() => store.activeSelection?.model ?? null)

const filteredProviders = computed(() => {
  if (filterProto.value === 'all') return store.providers
  return store.providers.filter((p) => p.protocol === filterProto.value)
})

const endpointPreview = computed(() => previewAiEndpoint(draft.baseUrl, draft.protocol))

watch(
  () => props.open,
  async (val) => {
    if (!val) return
    view.value = 'list'
    formError.value = ''
    formTestResult.value = null
    await store.ensureLoaded()
    await nextTick()
    drawerRef.value?.focus()
  },
)

function closeDrawer(): void {
  emit('update:open', false)
}

function returnToList(): void {
  view.value = 'list'
  formError.value = ''
  formTestResult.value = null
}

function startCreate(): void {
  editingId.value = null
  editingHint.value = ''
  draft.name = ''
  draft.protocol = 'openai'
  draft.baseUrl = ''
  draft.apiKey = ''
  draft.models = []
  draft.enabled = true
  showKey.value = false
  newModelInput.value = ''
  formError.value = ''
  formTestResult.value = null
  view.value = 'edit'
}

function startEdit(provider: UserAiProviderVO): void {
  editingId.value = provider.id
  editingHint.value = provider.apiKeyHint
  draft.name = provider.name
  draft.protocol = provider.protocol
  draft.baseUrl = provider.baseUrl
  draft.apiKey = ''
  draft.models = [...provider.models]
  draft.enabled = provider.enabled
  showKey.value = false
  newModelInput.value = ''
  formError.value = ''
  formTestResult.value = null
  view.value = 'edit'
}

function appendModelInput(): void {
  const parts = newModelInput.value
    .split(/[\n,，]+/)
    .map((x) => x.trim())
    .filter(Boolean)
  if (!parts.length) return
  for (const m of parts) {
    if (!draft.models.includes(m)) {
      draft.models.push(m)
    }
  }
  newModelInput.value = ''
}

function validateFormDraft(requireKey: boolean): boolean {
  appendModelInput()
  formError.value = ''
  if (!draft.name.trim()) {
    formError.value = '请填写供应商名称'
    return false
  }
  if (!draft.baseUrl.trim()) {
    formError.value = '请填写 API Base URL'
    return false
  }
  if (requireKey && editingId.value == null && !draft.apiKey.trim()) {
    formError.value = '请填写 API Key'
    return false
  }
  if (!draft.models.length) {
    formError.value = '请至少添加一个模型 ID'
    return false
  }
  return true
}

async function handleFormSave(): Promise<void> {
  if (!validateFormDraft(true) || saving.value) return
  saving.value = true
  try {
    await store.saveProvider(editingId.value, {
      name: draft.name.trim(),
      protocol: draft.protocol,
      baseUrl: draft.baseUrl.trim(),
      apiKey: draft.apiKey.trim() || undefined,
      models: [...draft.models],
      enabled: draft.enabled,
    })
    ElMessage.success(editingId.value == null ? '供应商已添加' : '供应商配置已更新')
    returnToList()
  } catch (cause) {
    formError.value = cause instanceof Error ? cause.message : '保存供应商配置失败'
  } finally {
    saving.value = false
  }
}

async function handleFormTest(): Promise<void> {
  appendModelInput()
  formError.value = ''
  formTestResult.value = null
  if (!draft.baseUrl.trim()) {
    formError.value = '请先填写 Base URL'
    return
  }
  if (editingId.value == null && !draft.apiKey.trim()) {
    formError.value = '请先填写 API Key'
    return
  }
  if (!draft.models.length) {
    formError.value = '请至少添加一个模型 ID 再测试'
    return
  }
  formTesting.value = true
  try {
    const res = await store.runConnectivityTest({
      providerId: editingId.value,
      protocol: draft.protocol,
      baseUrl: draft.baseUrl.trim(),
      apiKey: draft.apiKey.trim() || undefined,
      model: draft.models[0],
    })
    formTestResult.value = { ok: true, message: res.message }
  } catch (cause) {
    formTestResult.value = {
      ok: false,
      message: cause instanceof Error ? cause.message : '连通性测试失败',
    }
  } finally {
    formTesting.value = false
  }
}

async function handleCardTest(provider: UserAiProviderVO): Promise<void> {
  if (testingProviderId.value != null) return
  testingProviderId.value = provider.id
  delete cardTestFeedback[provider.id]
  try {
    const model =
      activeProviderId.value === provider.id && activeModel.value
        ? activeModel.value
        : provider.models[0] ?? ''
    const res = await store.runConnectivityTest({
      providerId: provider.id,
      protocol: provider.protocol,
      baseUrl: provider.baseUrl,
      model,
    })
    cardTestFeedback[provider.id] = { ok: true, message: res.message }
  } catch (cause) {
    cardTestFeedback[provider.id] = {
      ok: false,
      message: cause instanceof Error ? cause.message : '连通性测试失败',
    }
  } finally {
    testingProviderId.value = null
  }
}

async function handleToggle(provider: UserAiProviderVO): Promise<void> {
  if (mutating.value) return
  mutating.value = true
  try {
    await store.toggle(provider.id)
  } catch {
    // 失败提示由 request 拦截器展示
  } finally {
    mutating.value = false
  }
}

async function handleActivateModel(provider: UserAiProviderVO, model: string): Promise<void> {
  if (!provider.enabled || mutating.value) return
  mutating.value = true
  try {
    await store.selectPreference(provider.id, model, store.preference.reasoningEffort)
    ElMessage.success(`已切换默认模型：${model}`)
  } catch {
    // 失败提示由 request 拦截器展示
  } finally {
    mutating.value = false
  }
}

async function handleDelete(provider: UserAiProviderVO): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确定删除「${provider.name}」吗？删除后对应已加密密钥将从服务端清除。`,
      '删除供应商配置',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  mutating.value = true
  try {
    await store.remove(provider.id)
    delete cardTestFeedback[provider.id]
    ElMessage.success('已删除供应商')
  } catch {
    // 失败提示由 request 拦截器展示
  } finally {
    mutating.value = false
  }
}

function onKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape' && props.open) {
    closeDrawer()
  }
}

onMounted(() => document.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => document.removeEventListener('keydown', onKeydown))
</script>

<style scoped>
.provider-drawer-backdrop {
  --drawer-surface: var(--bg-surface);
  --drawer-sunken: var(--surface-sunken);
  --drawer-border: var(--border-200);
  --muted-fg: #546c67;
  --btn-primary-fg: #ffffff;
  --proto-openai-bg: #eaf5f0;
  --proto-openai-fg: #1c5e44;
  --proto-anthropic-bg: #f7efe2;
  --proto-anthropic-fg: #845916;
  --switch-off-bg: #cdd8d4;
  position: fixed;
  inset: 0;
  z-index: 90;
  background: rgba(11, 36, 34, 0.34);
  backdrop-filter: blur(2px);
  display: flex;
  justify-content: flex-end;
}

:global(html.dark .provider-drawer-backdrop) {
  --drawer-surface: #152825;
  --drawer-sunken: #1c342f;
  --drawer-border: #26433d;
  --muted-fg: #9ab1aa;
  --btn-primary-fg: var(--ink-900);
  --proto-openai-bg: #143b2e;
  --proto-openai-fg: #7be0b7;
  --proto-anthropic-bg: #3b2d19;
  --proto-anthropic-fg: #eac27b;
  --switch-off-bg: #26433d;
  background: rgba(2, 10, 8, 0.56);
}

.provider-drawer {
  width: min(500px, 94vw);
  height: 100%;
  background: var(--drawer-surface);
  border-left: 1px solid var(--drawer-border);
  box-shadow: -16px 0 40px -12px rgba(11, 36, 34, 0.2);
  display: flex;
  flex-direction: column;
  outline: none;
}

.drawer-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 20px;
  border-bottom: 1px solid var(--drawer-border);
  flex-shrink: 0;
}

.drawer-title-group {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.drawer-back-btn {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 4px 8px;
  border-radius: 7px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--primary-700);
}

.drawer-back-btn:hover {
  background: var(--primary-50);
}

.drawer-title {
  font-size: 15.5px;
  font-weight: 700;
  color: var(--text-900);
}

.drawer-close-btn {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  color: var(--muted-fg);
}

.drawer-close-btn:hover {
  background: var(--drawer-sunken);
  color: var(--text-900);
}

.drawer-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 18px 20px 24px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.drawer-security-note {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--primary-50);
  color: var(--primary-700);
  font-size: 12px;
  line-height: 1.55;
}

.drawer-security-note svg {
  flex-shrink: 0;
  margin-top: 2px;
}

.drawer-alert {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 9px 12px;
  border-radius: 9px;
  font-size: 12.5px;
  line-height: 1.5;
}

.drawer-alert.is-err {
  background: var(--danger-50);
  border: 1px solid var(--danger-200);
  color: var(--danger-600);
}

.drawer-alert.is-ok {
  background: var(--success-50);
  border: 1px solid color-mix(in srgb, var(--success-600) 35%, transparent);
  color: var(--success-600);
}

.inline-retry-btn {
  font-size: 12px;
  font-weight: 600;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.cc-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
}

.cc-filter-tabs {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 3px;
  border-radius: 9px;
  background: var(--drawer-sunken);
  border: 1px solid var(--drawer-border);
}

.cc-filter-btn {
  min-height: 28px;
  padding: 3px 10px;
  border-radius: 6px;
  font-size: 12px;
  color: var(--muted-fg);
}

.cc-filter-btn.is-active {
  background: var(--drawer-surface);
  color: var(--primary-700);
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(11, 36, 34, 0.08);
}

.btn-primary {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 34px;
  padding: 6px 13px;
  border-radius: 8px;
  background: var(--primary-600);
  color: var(--btn-primary-fg);
  font-size: 12.5px;
  font-weight: 600;
}

.btn-primary:hover:not(:disabled) {
  background: var(--primary-700);
}

.btn-primary:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.btn-outline {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  min-height: 30px;
  padding: 4px 10px;
  border-radius: 7px;
  border: 1px solid var(--drawer-border);
  background: var(--drawer-surface);
  color: var(--text-700);
  font-size: 12px;
  font-weight: 500;
}

.btn-outline:hover:not(:disabled) {
  background: var(--primary-50);
  border-color: var(--primary-500);
  color: var(--primary-700);
}

.btn-outline.is-danger:hover:not(:disabled) {
  background: var(--danger-50);
  border-color: var(--danger-200);
  color: var(--danger-600);
}

.btn-outline:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.drawer-empty {
  padding: 34px 18px;
  border-radius: 12px;
  border: 1px dashed var(--drawer-border);
  text-align: center;
  color: var(--muted-fg);
  font-size: 13px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.cc-card-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.cc-card {
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid var(--drawer-border);
  background: var(--workspace-card-fill, var(--drawer-surface));
  display: flex;
  flex-direction: column;
  gap: 11px;
  transition: border-color 140ms ease, opacity 140ms ease;
}

.cc-card.is-active-provider {
  border-color: var(--primary-500);
}

.cc-card.is-disabled {
  opacity: 0.65;
}

.cc-card-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.cc-provider-id {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.cc-provider-avatar {
  width: 34px;
  height: 34px;
  border-radius: 9px;
  flex-shrink: 0;
  background: var(--primary-50);
  color: var(--primary-700);
  display: grid;
  place-items: center;
  font-size: 12px;
  font-weight: 700;
}

.cc-provider-meta {
  min-width: 0;
}

.cc-provider-title-row {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.cc-provider-name {
  font-size: 14px;
  font-weight: 700;
  color: var(--text-900);
}

.proto-badge {
  padding: 1px 6px;
  border-radius: 5px;
  font-size: 10.5px;
  font-weight: 600;
}

.proto-badge.is-openai {
  background: var(--proto-openai-bg);
  color: var(--proto-openai-fg);
}

.proto-badge.is-anthropic {
  background: var(--proto-anthropic-bg);
  color: var(--proto-anthropic-fg);
}

.cc-provider-url {
  margin-top: 2px;
  font-family: var(--font-mono);
  font-size: 11.5px;
  color: var(--muted-fg);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 320px;
}

.cc-switch {
  position: relative;
  width: 38px;
  height: 22px;
  border-radius: 999px;
  background: var(--switch-off-bg);
  padding: 2px;
  flex-shrink: 0;
  transition: background-color 150ms ease;
}

.cc-switch[aria-checked='true'] {
  background: var(--primary-600);
}

.cc-switch-knob {
  display: block;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: #ffffff;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.25);
  transition: transform 150ms cubic-bezier(.22, 1, .36, 1);
}

.cc-switch[aria-checked='true'] .cc-switch-knob {
  transform: translateX(16px);
}

.cc-model-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.cc-model-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 9px;
  border-radius: 7px;
  border: 1px solid var(--drawer-border);
  background: var(--drawer-sunken);
  font-family: var(--font-mono);
  font-size: 11.5px;
  color: var(--text-700);
}

.cc-model-chip:hover:not(:disabled) {
  border-color: var(--primary-500);
  color: var(--primary-700);
}

.cc-model-chip.is-current {
  border-color: var(--primary-600);
  background: var(--primary-50);
  color: var(--primary-700);
  font-weight: 600;
}

.cc-card-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 8px;
  border-top: 1px solid var(--border-100);
}

.cc-card-telemetry {
  display: flex;
  align-items: center;
  gap: 8px;
}

.cc-key-mask {
  font-family: var(--font-mono);
  font-size: 11.5px;
  color: var(--muted-fg);
}

.cc-latency-pill {
  padding: 1px 6px;
  border-radius: 999px;
  background: var(--success-50);
  color: var(--success-600);
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 600;
}

.cc-card-actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.card-test-note {
  font-size: 11.5px;
  padding: 5px 9px;
  border-radius: 7px;
}

.card-test-note.is-ok {
  background: var(--success-50);
  color: var(--success-600);
}

.card-test-note.is-err {
  background: var(--danger-50);
  color: var(--danger-600);
}

/* 表单样式 */
.api-form {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.form-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.form-label-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.form-label {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-900);
}

.form-sub-hint {
  font-family: var(--font-mono);
  font-size: 11px;
  color: var(--muted-fg);
}

.input-shell {
  display: flex;
  align-items: center;
  gap: 6px;
  min-height: 38px;
  padding: 0 11px;
  border-radius: 9px;
  border: 1px solid var(--drawer-border);
  background: var(--drawer-surface);
}

.input-shell:focus-within {
  border-color: var(--primary-600);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--primary-600) 14%, transparent);
}

.input-shell input {
  width: 100%;
  min-width: 0;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--text-900);
  font-size: 13px;
}

.input-shell input.is-mono {
  font-family: var(--font-mono);
  font-size: 12.5px;
}

.input-eye-btn {
  width: 28px;
  height: 28px;
  border-radius: 6px;
  display: grid;
  place-items: center;
  color: var(--muted-fg);
  flex-shrink: 0;
}

.input-eye-btn:hover {
  background: var(--drawer-sunken);
  color: var(--text-900);
}

.proto-segmented {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 4px;
  padding: 3px;
  border-radius: 9px;
  background: var(--drawer-sunken);
  border: 1px solid var(--drawer-border);
}

.proto-btn {
  min-height: 32px;
  border-radius: 7px;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--muted-fg);
}

.proto-btn.is-active {
  background: var(--drawer-surface);
  color: var(--primary-700);
  font-weight: 600;
  box-shadow: 0 1px 3px rgba(11, 36, 34, 0.08);
}

.endpoint-preview {
  padding: 6px 10px;
  border-radius: 7px;
  background: var(--drawer-sunken);
  font-size: 11.5px;
  color: var(--muted-fg);
  word-break: break-all;
}

.endpoint-preview strong {
  font-family: var(--font-mono);
  color: var(--text-900);
  font-weight: 600;
}

.model-editor-row {
  display: flex;
  align-items: stretch;
  gap: 8px;
}

.model-input-grow {
  flex: 1;
}

.form-model-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 2px;
}

.form-model-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 9px;
  border-radius: 7px;
  background: var(--primary-50);
  color: var(--primary-700);
  font-family: var(--font-mono);
  font-size: 12px;
}

.tag-remove-btn {
  display: inline-grid;
  place-items: center;
  width: 16px;
  height: 16px;
  border-radius: 4px;
  color: var(--primary-700);
}

.tag-remove-btn:hover {
  background: color-mix(in srgb, var(--primary-600) 18%, transparent);
}

.drawer-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 13px 20px;
  border-top: 1px solid var(--drawer-border);
  background: var(--drawer-surface);
  flex-shrink: 0;
}

.drawer-foot-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

@media (prefers-reduced-motion: reduce) {
  .cc-switch-knob {
    transition: none;
  }
}
</style>
