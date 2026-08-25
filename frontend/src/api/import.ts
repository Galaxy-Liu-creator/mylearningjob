import { get, patch, post } from '@/utils/request'
import type { ImportType } from '@/types/api'

/**
 * 导入任务相关接口
 */

// 导出 ImportType 类型
export type { ImportType }

export interface CreateImportTaskRequest {
  fileName: string
  storedFileId: number
  importType: ImportType
  /** 已有学科传 id（number）；allow-create 输入新名称时传名称（string） */
  subjectId: number | string
  /** 已有分类传 id（number）；allow-create 输入新名称时传名称（string） */
  categoryId?: number | string
}

export interface ImportTaskVO {
  id: number
  ownerUserId: number
  reviewerUserId?: number
  storedFileId?: number
  fileName: string
  fileType?: string
  importType: ImportType
  subjectId: number
  categoryId?: number
  status: 'UPLOADED' | 'PARSING' | 'AI_EXTRACTING' | 'REVIEWING' | 'PUBLISHED' | 'FAILED'
  errorMessage?: string
  aiResult?: string
  version: number
  canEdit: boolean
  canPublish: boolean
  legacyFrozen: boolean
  publishedAt?: string
  createdAt: string
  updatedAt: string
}

/**
 * 创建导入任务
 */
export const createImportTask = (data: CreateImportTaskRequest) =>
  post<ImportTaskVO>('/api/import-tasks', data)

/**
 * 解析文档
 */
export const parseDocument = (taskId: number) =>
  post<ImportTaskVO>(`/api/import-tasks/${taskId}/parse`)

/**
 * AI抽取
 */
export const aiExtract = (taskId: number) =>
  post<ImportTaskVO>(`/api/import-tasks/${taskId}/ai-extract`)

/**
 * 获取任务预览
 */
export const getTaskPreview = (taskId: number) =>
  get<ImportTaskVO>(`/api/import-tasks/${taskId}/preview`)

export const updateTaskPreview = (taskId: number, aiResult: string, version: number) =>
  patch<ImportTaskVO>(`/api/import-tasks/${taskId}/preview`, { aiResult, version })

/**
 * 发布任务
 */
export const publishTask = (taskId: number) =>
  post<void>(`/api/import-tasks/${taskId}/publish`)

/**
 * 查询学科下的任务列表
 */
export const getTasksBySubject = (subjectId: number) =>
  get<ImportTaskVO[]>('/api/import-tasks', { subjectId })
