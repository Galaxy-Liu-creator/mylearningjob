import type { AxiosRequestConfig } from 'axios'
import { del, download, get, post, put, saveBlobResponse, upload } from '@/utils/request'
import type {
  AdminOverviewVO,
  AdminQuestionQueryParams,
  AdminQuestionSetVO,
  AdminQuestionVO,
  AdminUserQueryParams,
  AdminUserVO,
  CategoryUpsertDTO,
  ImportResultVO,
  Page,
  QuestionUpsertDTO,
  ResetPasswordResultVO,
  Role,
  TopWrongVO,
  TrendVO,
} from '@/types/api'

/* ---------- 5.1 题目 & 分类 ---------- */

/** 5.1.1 题目分页（管理） */
export function getAdminQuestions(params: AdminQuestionQueryParams): Promise<Page<AdminQuestionVO>> {
  return get<Page<AdminQuestionVO>>('/api/admin/questions', params)
}

/** 5.1.2 题目详情（管理，answer 等始终返回） */
export function getAdminQuestion(id: number): Promise<AdminQuestionVO> {
  return get<AdminQuestionVO>(`/api/admin/questions/${id}`)
}

/** 5.1.3 新增题目 */
export function createQuestion(data: QuestionUpsertDTO): Promise<{ id: number }> {
  return post<{ id: number }>('/api/admin/questions', data)
}

/** 5.1.4 更新题目 */
export function updateQuestion(id: number, data: QuestionUpsertDTO): Promise<null> {
  return put<null>(`/api/admin/questions/${id}`, data)
}

/** 5.1.5 删除题目（软删） */
export function deleteQuestion(id: number): Promise<null> {
  return del<null>(`/api/admin/questions/${id}`)
}

/** 5.1.6 Excel 导入（可指定归入的套题 setId） */
export function importQuestions(file: File, setId?: number): Promise<ImportResultVO> {
  const form = new FormData()
  form.append('file', file)
  const url = setId ? `/api/admin/questions/import?setId=${setId}` : '/api/admin/questions/import'
  return upload<ImportResultVO>(url, form)
}

/** admin 套题选择器：全部已发布题库套题 */
export function getAdminQuestionSets(): Promise<AdminQuestionSetVO[]> {
  return get<AdminQuestionSetVO[]>('/api/admin/question-sets')
}

/** admin 重命名套题 */
export function renameQuestionSet(taskId: number, name: string): Promise<null> {
  return put<null>(`/api/admin/question-sets/${taskId}`, { name })
}

/** admin 删除套题（deleteQuestions=true 连同题目一起软删） */
export function deleteQuestionSet(taskId: number, deleteQuestions: boolean): Promise<null> {
  return del<null>(`/api/admin/question-sets/${taskId}?deleteQuestions=${deleteQuestions}`)
}

/** 5.1.7 Excel 导出（blob 触发下载） */
export async function exportQuestions(categoryId?: number): Promise<void> {
  const response = await download('/api/admin/questions/export', categoryId ? { categoryId } : undefined)
  saveBlobResponse(response, '题库导出.xlsx')
}

/** 5.1.8 新增分类 */
export function createCategory(data: CategoryUpsertDTO): Promise<{ id: number }> {
  return post<{ id: number }>('/api/admin/categories', data)
}

/** 5.1.9 更新分类 */
export function updateCategory(id: number, data: { name?: string; sort?: number }): Promise<null> {
  return put<null>(`/api/admin/categories/${id}`, data)
}

/** 5.1.10 删除分类 */
export function deleteCategory(id: number): Promise<null> {
  return del<null>(`/api/admin/categories/${id}`)
}

/* ---------- 5.2 用户 ---------- */

/** 5.2.1 用户分页 */
export function getAdminUsers(params: AdminUserQueryParams): Promise<Page<AdminUserVO>> {
  return get<Page<AdminUserVO>>('/api/admin/users', params)
}

/** 5.2.2 修改用户状态（封禁/解封） */
export function updateUserStatus(id: number, status: 0 | 1): Promise<null> {
  return put<null>(`/api/admin/users/${id}/status`, { status })
}

/** 5.2.3 修改用户角色 */
export function updateUserRole(id: number, role: Role): Promise<null> {
  return put<null>(`/api/admin/users/${id}/role`, { role })
}

/** 5.2.4 重置密码（随机8位，仅此次返回） */
export function resetUserPassword(id: number): Promise<ResetPasswordResultVO> {
  return put<ResetPasswordResultVO>(`/api/admin/users/${id}/password-reset`)
}

/* ---------- 5.3 统计 ---------- */

/** 5.3.1 总览 KPI */
export function getStatsOverview(config?: AxiosRequestConfig): Promise<AdminOverviewVO> {
  return get<AdminOverviewVO>('/api/admin/stats/overview', undefined, config)
}

/** 5.3.2 注册&答题趋势 */
export function getStatsTrend(days = 30, config?: AxiosRequestConfig): Promise<TrendVO> {
  return get<TrendVO>('/api/admin/stats/trend', { days }, config)
}

/** 5.3.3 高频错题 Top */
export function getTopWrong(limit = 10, config?: AxiosRequestConfig): Promise<TopWrongVO[]> {
  return get<TopWrongVO[]>('/api/admin/stats/top-wrong', { limit }, config)
}
