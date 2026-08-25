import { get, put, del, download } from '@/utils/request'

/**
 * 学习资源相关接口
 */

export interface ResourceBlockVO {
  id: number
  resourceId: number
  title: string
  summary?: string
  keyPoints: string[]
  examples: string[]
  sort: number
  pageRange?: string
}

export interface ResourceVO {
  id: number
  subjectId: number
  categoryId?: number
  title: string
  summary?: string
  sourceStoredFileId?: number
  canEdit: boolean
  canDownloadSource: boolean
  status: string
  blocks: ResourceBlockVO[]
  createdAt: string
  updatedAt: string
}

/**
 * 查询资源详情
 */
export const getResourceDetail = (id: number) =>
  get<ResourceVO>(`/api/resources/${id}`)

/**
 * 根据学科查询资源列表
 */
export const getResourcesBySubject = (subjectId: number) =>
  get<ResourceVO[]>('/api/resources', { subjectId })

/**
 * 根据分类查询资源列表
 */
export const getResourcesByCategory = (categoryId: number) =>
  get<ResourceVO[]>('/api/resources', { categoryId })

/**
 * 编辑资源基本信息（标题/摘要）
 */
export const updateResource = (id: number, data: { title: string; summary?: string }) =>
  put<ResourceVO>(`/api/resources/${id}`, data)

/**
 * 删除资源
 */
export const deleteResource = (id: number) =>
  del<void>(`/api/resources/${id}`)

/** 受保护下载资源的原始导入文件 */
export const downloadResourceSource = (storedFileId: number) =>
  download(`/api/files/${storedFileId}/download`)
