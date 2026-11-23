import { get, patch, post } from '@/utils/request'
import type { ImportType, Page } from '@/types/api'
import type { ImportTargetFields, SubjectReviewStatus } from '@/api/importUploads'

/**
 * 导入任务与导入审核相关接口
 */

export type { ImportType, SubjectReviewStatus }

export type ImportTaskStatus =
  | 'UPLOADED'
  | 'PARSING'
  | 'AI_EXTRACTING'
  | 'REVIEWING'
  | 'REJECTED'
  | 'PUBLISHED'
  | 'ARCHIVED'
  | 'FAILED'

export interface CreateImportTaskRequest {
  fileName: string
  storedFileId: number
  importType: ImportType
  subjectId: number
  categoryId?: number
}

export interface ImportTaskVO {
  id: number
  ownerUserId: number
  reviewerUserId?: number
  storedFileId?: number
  fileName: string
  fileType?: string
  importType: ImportType
  subjectId: number | null
  categoryId?: number | null
  status: ImportTaskStatus
  errorMessage?: string | null
  aiResult?: string | null
  version: number
  canEdit: boolean
  canPublish: boolean
  legacyFrozen: boolean
  publishedAt?: string | null
  createdAt: string
  updatedAt: string
  subjectApplicationId?: number | null
  subjectName?: string | null
  subjectReviewStatus?: SubjectReviewStatus | null
  requestedCategoryName?: string | null
  reviewReason?: string | null
  canResubmit?: boolean
}

export interface ImportReviewVO {
  taskId: number
  ownerUserId: number
  fileName: string
  importType: ImportType
  subjectId: number | null
  subjectName: string | null
  subjectApplicationId: number | null
  subjectReviewStatus: SubjectReviewStatus | null
  categoryId: number | null
  requestedCategoryName: string | null
  status: ImportTaskStatus
  reviewReason: string | null
  version: number
  createdAt: string
}

export interface ImportReviewQuery {
  page: number
  size: number
  status?: ImportTaskStatus | ''
  importType?: ImportType | ''
  keyword?: string
}

export interface ReviewImportRequest {
  version: number
  subjectId?: number
}

export interface RejectImportRequest {
  version: number
  reason: string
}

export interface ResubmitImportRequest extends ImportTargetFields {
  version: number
}

export interface SubjectApplicationVO {
  id: number
  ownerUserId: number
  name: string
  status: SubjectReviewStatus
  subjectId: number | null
  reviewerUserId: number | null
  reason: string | null
  reviewedAt: string | null
  version: number
  createdAt: string
  updatedAt: string
}

export const createImportTask = (data: CreateImportTaskRequest) =>
  post<ImportTaskVO>('/api/import-tasks', data)

export const parseDocument = (taskId: number) =>
  post<ImportTaskVO>(`/api/import-tasks/${taskId}/parse`)

export const aiExtract = (taskId: number) =>
  post<ImportTaskVO>(`/api/import-tasks/${taskId}/ai-extract`)

export const getTaskPreview = (taskId: number) =>
  get<ImportTaskVO>(`/api/import-tasks/${taskId}/preview`)

export const updateTaskPreview = (taskId: number, aiResult: string, version: number) =>
  patch<ImportTaskVO>(`/api/import-tasks/${taskId}/preview`, { aiResult, version })

export const publishTask = (taskId: number) =>
  post<void>(`/api/import-tasks/${taskId}/publish`)

export const resubmitImportTask = (taskId: number, data: ResubmitImportRequest) =>
  post<ImportReviewVO>(`/api/import-tasks/${taskId}/resubmit`, data)

export const getTasksBySubject = (subjectId: number) =>
  get<ImportTaskVO[]>('/api/import-tasks', { subjectId })

export const getSubjectApplication = (id: number) =>
  get<SubjectApplicationVO>(`/api/subject-applications/${id}`)

export const getAdminImportReviews = (params: ImportReviewQuery) => {
  const query: Record<string, string | number> = { page: params.page, size: params.size }
  if (params.status) query.status = params.status
  if (params.importType) query.importType = params.importType
  if (params.keyword?.trim()) query.keyword = params.keyword.trim()
  return get<Page<ImportReviewVO>>('/api/admin/import-reviews', query)
}

export const approveImportReview = (taskId: number, data: ReviewImportRequest) =>
  post<ImportReviewVO>(`/api/admin/import-reviews/${taskId}/approve`, data)

export const rejectImportReview = (taskId: number, data: RejectImportRequest) =>
  post<ImportReviewVO>(`/api/admin/import-reviews/${taskId}/reject`, data)
