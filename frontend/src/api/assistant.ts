/**
 * 学科 AI 助教（RAG 问答）相关接口。
 * 回答走 SSE 流式（配合 useSseStream 消费），此处提供 URL、类型、附件上传与会话管理。
 */
import { del, get, put, upload } from '@/utils/request'

/** 检索命中片段（sources 事件的 JSON 结构，与后端 Snippet record 对应） */
export interface SnippetVO {
  sourceType: 'BLOCK' | 'CHUNK' | 'QUESTION'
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
  id: number
  url: string
  name: string
  kind: 'image' | 'document'
  size: number
}

/** 「@」引用目标类型：讲义（RESOURCE）或题库套题（QUESTION_SET） */
export type AssistantReferenceType = 'RESOURCE' | 'QUESTION_SET'

/** 提问请求体中携带的显式引用项 */
export interface AskContextRef {
  type: AssistantReferenceType
  id: number
}

/** 前端展示用的可引用讲义/题库条目 */
export interface AssistantReferenceItem {
  type: AssistantReferenceType
  id: number
  title: string
  /** 讲义为知识板块数，题库为题目数 */
  count: number
}

/** 后端返回的当前学科可供「@」引用的讲义与题库清单 */
export interface AssistantReferenceOptionsVO {
  resources: Array<{ id: number; title: string; blockCount: number }>
  questionSets: Array<{ id: number; title: string; questionCount: number }>
}

/** 历史会话（rag_qa_session），列表按最近活跃倒序 */
export interface QaSessionVO {
  id: number
  title: string
  createdAt: string
  updatedAt: string
}

/** 会话内消息项（rag_qa_log） */
export interface QaHistoryItem {
  id: number
  question: string
  answer: string
  sources: SnippetVO[]
  createdAt: string
  modelLabel?: string | null
}

/** 提问 SSE 端点（事件序列：session → sources（零命中不发）→ delta*n → done） */
export function assistantAskUrl(subjectId: number): string {
  return `/api/subjects/${subjectId}/assistant/ask`
}

/** 上传提问附件（文本/文档抽取文本，图片以视觉输入交给模型；传 subjectId 绑定所属学科） */
export function uploadAssistantAttachment(file: File, subjectId?: number): Promise<AssistantAttachment> {
  const form = new FormData()
  form.append('file', file)
  if (subjectId != null) {
    form.append('subjectId', String(subjectId))
  }
  return upload<AssistantAttachment>('/api/assistant/attachments', form)
}

/** 查询当前学科可供「@」引用的已发布讲义与题库清单 */
export function fetchAssistantReferences(subjectId: number): Promise<AssistantReferenceOptionsVO> {
  return get<AssistantReferenceOptionsVO>(`/api/subjects/${subjectId}/assistant/references`)
}

/** 历史会话列表 */
export function fetchAssistantSessions(subjectId: number): Promise<QaSessionVO[]> {
  return get<QaSessionVO[]>(`/api/subjects/${subjectId}/assistant/sessions`)
}

/** 会话内消息（时间正序） */
export function fetchSessionMessages(subjectId: number, sessionId: number): Promise<QaHistoryItem[]> {
  return get<QaHistoryItem[]>(`/api/subjects/${subjectId}/assistant/sessions/${sessionId}/messages`)
}

/** 重命名会话 */
export function renameAssistantSession(subjectId: number, sessionId: number, title: string): Promise<void> {
  return put<void>(`/api/subjects/${subjectId}/assistant/sessions/${sessionId}`, { title })
}

/** 删除会话（连同其消息） */
export function deleteAssistantSession(subjectId: number, sessionId: number): Promise<void> {
  return del<void>(`/api/subjects/${subjectId}/assistant/sessions/${sessionId}`)
}
