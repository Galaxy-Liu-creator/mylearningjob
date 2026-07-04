/**
 * 学科 AI 助教（RAG 问答）相关接口。
 * 回答走 SSE 流式（配合 useSseStream 消费），此处只提供 URL 与类型。
 */

/** 检索命中片段（sources 事件的 JSON 结构，与后端 Snippet record 对应） */
export interface SnippetVO {
  sourceType: 'BLOCK' | 'CHUNK'
  sourceId: number
  resourceId: number | null
  title: string
  text: string
  score: number
}

export interface AskHistoryItem {
  q: string
  a: string
}

/** 提问 SSE 端点（事件序列：sources → delta*n → done；0 命中：answer → done） */
export function assistantAskUrl(subjectId: number): string {
  return `/api/subjects/${subjectId}/assistant/ask`
}
