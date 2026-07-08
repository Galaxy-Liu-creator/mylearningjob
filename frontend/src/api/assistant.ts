/**
 * 学科 AI 助教（RAG 问答）相关接口。
 * 回答走 SSE 流式（配合 useSseStream 消费），此处提供 URL、类型与附件上传。
 */
import { upload } from '@/utils/request'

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

/** 已上传附件（与后端 AttachmentUploadVO 对应） */
export interface AssistantAttachment {
  url: string
  name: string
  kind: 'image' | 'document'
  size: number
}

/** 提问 SSE 端点（事件序列：sources → delta*n → done；0 命中：answer → done） */
export function assistantAskUrl(subjectId: number): string {
  return `/api/subjects/${subjectId}/assistant/ask`
}

/** 上传提问附件（文本/文档抽取文本，图片以视觉输入交给模型） */
export function uploadAssistantAttachment(file: File): Promise<AssistantAttachment> {
  const form = new FormData()
  form.append('file', file)
  return upload<AssistantAttachment>('/api/assistant/attachments', form)
}
