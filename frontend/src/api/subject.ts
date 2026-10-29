import { get, post, put, del } from '@/utils/request'
import type { CategoryVO, QuestionDetailVO, QuestionSetVO } from '@/types/api'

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
  questionSetCount: number
  resourceCount: number
  createdAt: string
  updatedAt: string
}

export interface CreateSubjectRequest {
  name: string
  description?: string
  sort?: number
}

export interface SubjectCoverRequest {
  storedFileId: number | null
  reason: string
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
 * 查询学科题库：该学科下全部题目（含答案/解析），供「学科中心 → 题库」整页展示
 */
export const getSubjectQuestions = (id: number) =>
  get<QuestionDetailVO[]>(`/api/subjects/${id}/questions`)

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

/** 管理员受控绑定、替换或撤销学科封面。 */
export const updateSubjectCover = (id: number, data: SubjectCoverRequest) =>
  put<SubjectVO>(`/api/admin/subjects/${id}/cover`, data)

/**
 * 学科套题列表
 */
export const getSubjectSets = (id: number) =>
  get<QuestionSetVO[]>(`/api/subjects/${id}/question-sets`)

/**
 * 学科随机练习抽题（practice 模式）
 */
export const getSubjectRandom = (id: number, params: { count?: number; types?: string }) =>
  get<QuestionDetailVO[]>(`/api/subjects/${id}/random`, params)
