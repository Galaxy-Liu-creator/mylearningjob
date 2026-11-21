export type AiProtocol = 'openai' | 'anthropic'
export type ReasoningEffort = 'low' | 'medium' | 'high' | 'xhigh'

export const EFFORT_TIERS: ReadonlyArray<{ value: ReasoningEffort; label: string }> = [
  { value: 'low', label: '低' },
  { value: 'medium', label: '中' },
  { value: 'high', label: '高' },
  { value: 'xhigh', label: '极高' },
]

export function effortLabelOf(effort: ReasoningEffort | string | null | undefined): string {
  return EFFORT_TIERS.find((t) => t.value === effort)?.label ?? '高'
}

export function deriveProviderShort(name: string): string {
  const clean = (name || '').trim().toUpperCase().replace(/[^A-Z0-9\u4e00-\u9fa5]/g, '')
  return clean.slice(0, 2) || 'AI'
}

/**
 * 与后端 AiUrlValidator.resolveEndpoint 保持完全一致的端点拼装预览规则。
 */
export function previewAiEndpoint(rawBaseUrl: string, protocol: AiProtocol): string {
  const clean = (rawBaseUrl || '').trim().replace(/\/+$/, '')
  const fallback = protocol === 'anthropic' ? 'https://api.anthropic.com' : 'https://api.openai.com/v1'
  const candidate = clean || fallback
  let path = ''
  try {
    const parsed = new URL(candidate)
    path = parsed.pathname.replace(/\/+$/, '')
  } catch {
    const stripped = candidate.replace(/^[a-zA-Z]+:\/\/[^/]*/, '')
    path = stripped.replace(/\/+$/, '')
  }
  if (protocol === 'anthropic') {
    if (path.endsWith('/messages')) return candidate
    if (path.endsWith('/v1')) return `${candidate}/messages`
    return `${candidate}/v1/messages`
  }
  if (path.endsWith('/chat/completions')) return candidate
  if (!path) return `${candidate}/v1/chat/completions`
  return `${candidate}/chat/completions`
}
