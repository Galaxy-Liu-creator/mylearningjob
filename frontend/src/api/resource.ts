import { get, post, put, del, download } from '@/utils/request'
import { getAccessToken } from '@/utils/auth'

/**
 * 学习资源相关接口
 */

export interface ResourceWorkedExampleVO {
  title?: string | null
  prompt: string
  solution?: string | null
  answer?: string | null
}

export interface ResourceBlockImageVO {
  storedFileId: number
  url: string
  caption?: string | null
  pageNo?: number | null
  width?: number | null
  height?: number | null
  assetKey?: string | null
}

export interface ResourceBlockVO {
  id: number
  resourceId: number
  title: string
  summary?: string
  contentMarkdown?: string | null
  keyPoints: string[]
  examples: string[]
  workedExamples?: ResourceWorkedExampleVO[]
  images?: ResourceBlockImageVO[]
  sort: number
  pageRange?: string
}

export interface ResourceReadingBookmarkVO {
  blockSort: number
  totalBlocks: number
  scrollRatio: number
  completed: boolean
  lastReadAt: string
}

export interface ResourceReadProgressPayload {
  deltaSeconds?: number
  lastBlockSort?: number
  opened?: boolean
  scrollRatio?: number
  completed?: boolean
  preserveBookmark?: boolean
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
  readingBookmark?: ResourceReadingBookmarkVO | null
  rawMarkdown?: boolean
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

/** 上报讲义阅读进度、有效时长与续读书签位置 */
export const recordResourceRead = (id: number, data: ResourceReadProgressPayload) =>
  post<null>(`/api/resources/${id}/read-progress`, data, { silent: true })

/** 页面关闭/切后台时通过 keepalive 可靠落盘最后阅读位置 */
export function recordResourceReadKeepalive(id: number, data: ResourceReadProgressPayload): void {
  const token = getAccessToken()
  if (!token || typeof fetch !== 'function') return
  try {
    void fetch(`/api/resources/${id}/read-progress`, {
      method: 'POST',
      keepalive: true,
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${token}`,
      },
      body: JSON.stringify(data),
    }).catch(() => {})
  } catch {
    // 忽略卸载期浏览器拦截
  }
}
