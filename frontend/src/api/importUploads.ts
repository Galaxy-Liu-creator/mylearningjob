import type { AxiosRequestConfig } from 'axios'
import { del, get, post } from '@/utils/request'
import type { ImportType, Page } from '@/types/api'

export type SubjectReviewStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export interface ImportTargetFields {
  subjectId?: number
  newSubjectName?: string
  categoryId?: number
  newCategoryName?: string
}

export interface ImportUploadRecord {
  id: number
  requestId: string
  fileName: string
  sizeBytes: number
  importType: ImportType
  subjectId: number | null
  subjectName: string
  categoryId: number | null
  status: string
  phase: string
  taskId: number | null
  canPreview: boolean
  errorMessage: string | null
  failureStage: string | null
  createdAt: string
  updatedAt: string
  subjectApplicationId?: number | null
  subjectReviewStatus?: SubjectReviewStatus | null
  requestedCategoryName?: string | null
  reviewReason?: string | null
}

export interface StartImportUpload extends ImportTargetFields {
  requestId: string
  fileName: string
  sizeBytes: number
  importType: ImportType
}

export interface UploadHistoryQuery {
  page: number
  size: number
  keyword: string
  subjectId?: number
  group: 'ALL' | 'ACTIVE' | 'DONE' | 'FAILED'
}

/**
 * 将表单中的学科与分类值规整为后端契约要求的互斥字段：
 * - subjectId 与 newSubjectName 二选一；
 * - categoryId 与 newCategoryName 至多传一项；
 * - 新学科（newSubjectName）不能引用已有 categoryId；
 * - 所有新名称去除首尾空白后须为 1–50 个字符，绝不静默截断或丢弃。
 */
export function resolveImportTarget(
  subject: number | string | undefined,
  category: number | string | undefined,
): ImportTargetFields {
  const target: ImportTargetFields = {}

  if (typeof subject === 'number' && Number.isInteger(subject) && subject > 0) {
    target.subjectId = subject
  } else if (typeof subject === 'string' && subject.trim()) {
    const name = subject.trim()
    if (name.length > 50) throw new Error('学科名称须为 1–50 个字符')
    target.newSubjectName = name
  } else {
    throw new Error('请选择已有学科或输入新学科名称')
  }

  if (typeof category === 'number' && Number.isInteger(category) && category > 0) {
    if (target.newSubjectName) {
      throw new Error('新学科不能关联已有分类，请留空或输入新分类名称')
    }
    target.categoryId = category
  } else if (typeof category === 'string' && category.trim()) {
    const name = category.trim()
    if (name.length > 50) throw new Error('资料分类名称须为 1–50 个字符')
    target.newCategoryName = name
  }

  return target
}

const quiet = { silent: true }
export const startImportUpload = (data: StartImportUpload) => post<ImportUploadRecord>('/api/import-uploads', data, quiet)
export const sendImportUpload = (id: number, file: File, config: AxiosRequestConfig = {}) => {
  const data = new FormData()
  data.append('file', file)
  return post<ImportUploadRecord>(`/api/import-uploads/${id}/file`, data, { timeout: 300_000, silent: true, ...config })
}
export interface RetryImportUploadRequest {
  fileName?: string
  sizeBytes?: number
}

export const reportInterruptedUpload = (id: number) => post<ImportUploadRecord>(`/api/import-uploads/${id}/interrupted`, undefined, quiet)
export const retryImportUpload = (id: number, data?: RetryImportUploadRequest) =>
  post<ImportUploadRecord>(`/api/import-uploads/${id}/retry`, data ?? {}, quiet)
export const deleteImportUpload = (id: number) => del<null>(`/api/import-uploads/${id}`, quiet)
export const getUploadHistory = (params: UploadHistoryQuery) => get<Page<ImportUploadRecord>>('/api/import-uploads', params, quiet)
