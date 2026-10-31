import type { AxiosRequestConfig } from 'axios'
import { get } from '@/utils/request'
import type { CategoryVO } from '@/types/api'

export interface CourseCategories {
  id: number; name: string; description: string | null; sort: number; status: number
  questionCount: number; chapters: CategoryVO[]
}
export interface AdminWorkspaceSnapshot {
  courses: CourseCategories[]
  unassignedCategories: CategoryVO[]
  pendingImportCount: number
  recentImports: { taskId: number; fileName: string; subjectId: number | null; status: string; importType: string; questionCount: number | null }[]
}
export const getAdminWorkspace = (config?: AxiosRequestConfig) => get<AdminWorkspaceSnapshot>('/api/admin/workspace', undefined, config)
