import type { AxiosRequestConfig } from 'axios'
import { get, post } from '@/utils/request'
import type { ImportType, Page } from '@/types/api'

export interface ImportUploadRecord {
  id: number; requestId: string; fileName: string; sizeBytes: number; importType: ImportType
  subjectId: number | null; subjectName: string; categoryId: number | null; status: string; phase: string
  taskId: number | null; canPreview: boolean; errorMessage: string | null; failureStage: string | null
  createdAt: string; updatedAt: string
}
export interface StartImportUpload {
  requestId: string; fileName: string; sizeBytes: number; importType: ImportType; subjectId: number; categoryId?: number
}
export interface UploadHistoryQuery {
  page: number; size: number; keyword: string; subjectId?: number; group: 'ALL' | 'ACTIVE' | 'DONE' | 'FAILED'
}
const quiet = { silent: true }
export const startImportUpload = (data: StartImportUpload) => post<ImportUploadRecord>('/api/import-uploads', data, quiet)
export const sendImportUpload = (id: number, file: File, config: AxiosRequestConfig = {}) => {
  const data = new FormData(); data.append('file', file)
  return post<ImportUploadRecord>(`/api/import-uploads/${id}/file`, data, { timeout: 300_000, silent: true, ...config })
}
export const reportInterruptedUpload = (id: number) => post<ImportUploadRecord>(`/api/import-uploads/${id}/interrupted`, undefined, quiet)
export const getUploadHistory = (params: UploadHistoryQuery) => get<Page<ImportUploadRecord>>('/api/import-uploads', params, quiet)
