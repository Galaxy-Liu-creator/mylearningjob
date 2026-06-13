import { get, post, put, del } from '@/utils/request'
import type { CategoryVO } from '@/types/api'

/**
 * 学科相关接口
 */

export interface SubjectVO {
  id: number
  name: string
  description?: string
  coverUrl?: string
  sort: number
  status: number
  questionCount: number
  resourceCount: number
  createdAt: string
  updatedAt: string
}

export interface CreateSubjectRequest {
  name: string
  description?: string
  coverUrl?: string
  sort?: number
}

// 导出 CategoryVO 以供其他模块使用
export type { CategoryVO }

/**
 * 查询所有学科
 */
export const getSubjects = () =>
  get<SubjectVO[]>('/api/subjects')

/**
 * 查询学科详情
 */
export const getSubjectDetail = (id: number) =>
  get<SubjectVO>(`/api/subjects/${id}`)

/**
 * 创建学科
 */
export const createSubject = (data: CreateSubjectRequest) =>
  post<SubjectVO>('/api/subjects', data)

/**
 * 更新学科
 */
export const updateSubject = (id: number, data: CreateSubjectRequest) =>
  put<SubjectVO>(`/api/subjects/${id}`, data)

/**
 * 删除学科
 */
export const deleteSubject = (id: number) =>
  del<void>(`/api/subjects/${id}`)

/**
 * 启用/禁用学科
 */
export const toggleSubjectStatus = (id: number) =>
  put<void>(`/api/subjects/${id}/toggle-status`)
