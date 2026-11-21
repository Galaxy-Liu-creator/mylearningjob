import { del, get, patch, post, put } from '@/utils/request'
import type { AiProtocol, ReasoningEffort } from '@/utils/aiProvider'

export interface UserAiProviderVO {
  id: number
  name: string
  protocol: AiProtocol
  baseUrl: string
  apiKeyHint: string
  models: string[]
  enabled: boolean
  lastLatencyMs: number | null
  lastTestedAt: string | null
  updatedAt: string
}

export interface UserAiPreferenceVO {
  activeProviderId: number | null
  activeModel: string | null
  reasoningEffort: ReasoningEffort
}

export interface UserAiConfigSnapshotVO {
  providers: UserAiProviderVO[]
  preference: UserAiPreferenceVO
}

export interface SaveAiProviderPayload {
  name: string
  protocol: AiProtocol
  baseUrl: string
  apiKey?: string
  models: string[]
  enabled?: boolean
}

export interface UpdateAiPreferencePayload {
  activeProviderId: number | null
  activeModel: string | null
  reasoningEffort: ReasoningEffort
}

export interface TestAiProviderPayload {
  providerId?: number | null
  protocol: AiProtocol
  baseUrl: string
  apiKey?: string
  model: string
}

export interface TestAiProviderResultVO {
  ok: boolean
  latencyMs: number
  endpointPreview: string
  model: string
  message: string
}

export function fetchAiProviders(): Promise<UserAiConfigSnapshotVO> {
  return get<UserAiConfigSnapshotVO>('/api/ai/providers', undefined, { silent: true })
}

export function createAiProvider(payload: SaveAiProviderPayload): Promise<UserAiConfigSnapshotVO> {
  return post<UserAiConfigSnapshotVO>('/api/ai/providers', payload, { silent: true })
}

export function updateAiProvider(id: number, payload: SaveAiProviderPayload): Promise<UserAiConfigSnapshotVO> {
  return put<UserAiConfigSnapshotVO>(`/api/ai/providers/${id}`, payload, { silent: true })
}

export function toggleAiProvider(id: number): Promise<UserAiConfigSnapshotVO> {
  return patch<UserAiConfigSnapshotVO>(`/api/ai/providers/${id}/toggle`)
}

export function deleteAiProvider(id: number): Promise<UserAiConfigSnapshotVO> {
  return del<UserAiConfigSnapshotVO>(`/api/ai/providers/${id}`)
}

export function updateAiPreference(payload: UpdateAiPreferencePayload): Promise<UserAiPreferenceVO> {
  return put<UserAiPreferenceVO>('/api/ai/preference', payload)
}

export function testAiProvider(payload: TestAiProviderPayload): Promise<TestAiProviderResultVO> {
  return post<TestAiProviderResultVO>('/api/ai/providers/test', payload, { silent: true, timeout: 30000 })
}
