import type { AxiosRequestConfig } from 'axios'
import { get } from '@/utils/request'
import type { CategoryVO } from '@/types/api'

export interface CourseResourceItem {
  resourceId: number
  subjectId: number
  categoryId: number | null
  title: string
  blockCount: number
  createdAt: string
}

export interface CourseQuestionSetItem {
  taskId: number
  subjectId: number
  categoryId: number | null
  name: string
  questionCount: number
  createdAt: string
}

export interface CourseCategories {
  id: number
  name: string
  description: string | null
  sort: number
  status: number
  questionCount: number
  chapters: CategoryVO[]
  rootCategoryId?: number | null
  resourceCount?: number
  questionSetCount?: number
  resources?: CourseResourceItem[]
  questionSets?: CourseQuestionSetItem[]
}

export interface AdminWorkspaceSnapshot {
  courses: CourseCategories[]
  unassignedCategories: CategoryVO[]
  pendingImportCount: number
  recentImports: { taskId: number; fileName: string; subjectId: number | null; status: string; importType: string; questionCount: number | null }[]
}

export const getAdminWorkspace = (config?: AxiosRequestConfig) =>
  get<AdminWorkspaceSnapshot>('/api/admin/workspace', undefined, config)
