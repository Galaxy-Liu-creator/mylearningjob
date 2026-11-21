import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  createAiProvider,
  deleteAiProvider,
  fetchAiProviders,
  testAiProvider,
  toggleAiProvider,
  updateAiPreference,
  updateAiProvider,
  type SaveAiProviderPayload,
  type TestAiProviderPayload,
  type TestAiProviderResultVO,
  type UserAiConfigSnapshotVO,
  type UserAiPreferenceVO,
  type UserAiProviderVO,
} from '@/api/aiConfig'
import type { ReasoningEffort } from '@/utils/aiProvider'
import { useUserStore } from '@/stores/user'

export const useAiConfigStore = defineStore('aiConfig', () => {
  const providers = ref<UserAiProviderVO[]>([])
  const preference = ref<UserAiPreferenceVO>({
    activeProviderId: null,
    activeModel: null,
    reasoningEffort: 'high',
  })
  const boundUserId = ref<number | null>(null)
  const loaded = ref(false)
  const loading = ref(false)
  const loadError = ref('')

  function reset(): void {
    providers.value = []
    preference.value = { activeProviderId: null, activeModel: null, reasoningEffort: 'high' }
    boundUserId.value = null
    loaded.value = false
    loading.value = false
    loadError.value = ''
  }

  function applySnapshot(snapshot: UserAiConfigSnapshotVO): void {
    providers.value = snapshot.providers
    preference.value = snapshot.preference
    loaded.value = true
    loadError.value = ''
  }

  function syncAccountScope(): number | null {
    const userStore = useUserStore()
    const currentId = userStore.userInfo?.id ?? null
    if (boundUserId.value !== currentId) {
      reset()
      boundUserId.value = currentId
    }
    return currentId
  }

  const enabledProviders = computed(() =>
    providers.value.filter((p) => p.enabled && p.models.length > 0),
  )

  const activeSelection = computed(() => {
    const list = enabledProviders.value
    if (!list.length) return null
    const prov = list.find((p) => p.id === preference.value.activeProviderId) ?? list[0]
    const model =
      preference.value.activeModel && prov.models.includes(preference.value.activeModel)
        ? preference.value.activeModel
        : prov.models[0]
    return { provider: prov, model }
  })

  const isConfigured = computed(() => activeSelection.value !== null)
  const totalModelsCount = computed(() =>
    enabledProviders.value.reduce((acc, p) => acc + p.models.length, 0),
  )

  async function refresh(): Promise<void> {
    const userId = syncAccountScope()
    const userStore = useUserStore()
    if (!userStore.isLoggedIn) {
      reset()
      return
    }
    loading.value = true
    loadError.value = ''
    try {
      const snap = await fetchAiProviders()
      if (boundUserId.value === userId) {
        applySnapshot(snap)
      }
    } catch (cause) {
      if (boundUserId.value === userId) {
        loadError.value = cause instanceof Error ? cause.message : '加载个人模型配置失败'
      }
    } finally {
      loading.value = false
    }
  }

  async function ensureLoaded(): Promise<void> {
    syncAccountScope()
    if (loaded.value || loading.value) return
    await refresh()
  }

  async function saveProvider(id: number | null, payload: SaveAiProviderPayload): Promise<UserAiConfigSnapshotVO> {
    const snap = id == null ? await createAiProvider(payload) : await updateAiProvider(id, payload)
    applySnapshot(snap)
    return snap
  }

  async function toggle(id: number): Promise<void> {
    const snap = await toggleAiProvider(id)
    applySnapshot(snap)
  }

  async function remove(id: number): Promise<void> {
    const snap = await deleteAiProvider(id)
    applySnapshot(snap)
  }

  async function selectPreference(
    activeProviderId: number | null,
    activeModel: string | null,
    reasoningEffort: ReasoningEffort,
  ): Promise<void> {
    const prev = { ...preference.value }
    preference.value = { activeProviderId, activeModel, reasoningEffort }
    try {
      const updated = await updateAiPreference({
        activeProviderId,
        activeModel,
        reasoningEffort,
      })
      preference.value = updated
    } catch (cause) {
      preference.value = prev
      throw cause
    }
  }

  async function runConnectivityTest(payload: TestAiProviderPayload): Promise<TestAiProviderResultVO> {
    const res = await testAiProvider(payload)
    if (payload.providerId != null && res.ok) {
      const idx = providers.value.findIndex((p) => p.id === payload.providerId)
      if (idx >= 0) {
        providers.value[idx] = {
          ...providers.value[idx],
          lastLatencyMs: Math.round(res.latencyMs),
        }
      }
    }
    return res
  }

  return {
    providers,
    preference,
    loaded,
    loading,
    loadError,
    enabledProviders,
    activeSelection,
    isConfigured,
    totalModelsCount,
    refresh,
    ensureLoaded,
    saveProvider,
    toggle,
    remove,
    selectPreference,
    runConnectivityTest,
    reset,
  }
})
