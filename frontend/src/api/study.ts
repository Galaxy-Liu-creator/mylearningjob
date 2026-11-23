import { del, get, post } from '@/utils/request'
import type {
  FavoriteItemVO,
  Page,
  RecordSetGroupVO,
  ResourceReadSummaryVO,
  StudyRecordVO,
  StudyStatsVO,
  WrongQuestionVO,
  WrongSetGroupVO,
} from '@/types/api'

/** 4.1 收藏（幂等） */
export function addFavorite(questionId: number): Promise<null> {
  return post<null>(`/api/study/favorites/${questionId}`)
}

/** 4.2 取消收藏 */
export function removeFavorite(questionId: number): Promise<null> {
  return del<null>(`/api/study/favorites/${questionId}`)
}

/** 4.3 收藏分页列表 */
export function getFavorites(page: number, size: number): Promise<Page<FavoriteItemVO>> {
  return get<Page<FavoriteItemVO>>('/api/study/favorites', { page, size })
}

/** 4.4 错题本分页列表（可按学科过滤；taskId 套题下钻 / ungrouped 散题下钻） */
export function getWrongQuestions(params: {
  page: number
  size: number
  sort?: 'recent' | 'most'
  resolved?: 0 | 1
  subjectId?: number
  taskId?: number
  ungrouped?: boolean
}): Promise<Page<WrongQuestionVO>> {
  return get<Page<WrongQuestionVO>>('/api/study/wrong-questions', params)
}

/** 4.4b 错题本按套题分组汇总 */
export function getWrongSets(params?: {
  resolved?: 0 | 1
  subjectId?: number
}): Promise<WrongSetGroupVO[]> {
  return get<WrongSetGroupVO[]>('/api/study/wrong-questions/sets', params)
}

/** 4.5 移出错题本 */
export function removeWrongQuestion(questionId: number): Promise<null> {
  return del<null>(`/api/study/wrong-questions/${questionId}`)
}

/** 4.6 答题记录分页列表（可按学科过滤；taskId 套题下钻 / ungrouped 散题下钻） */
export function getRecords(
  page: number,
  size: number,
  params?: { subjectId?: number; taskId?: number; ungrouped?: boolean },
): Promise<Page<StudyRecordVO>> {
  return get<Page<StudyRecordVO>>('/api/study/records', { page, size, ...params })
}

/** 4.6b 答题记录按套题分组汇总 */
export function getRecordSets(subjectId?: number): Promise<RecordSetGroupVO[]> {
  return get<RecordSetGroupVO[]>('/api/study/records/sets', { subjectId })
}

/** 4.6c 讲义阅读学习记录（按讲义汇总分页） */
export function getResourceReads(
  page: number,
  size: number,
  subjectId?: number,
): Promise<Page<ResourceReadSummaryVO>> {
  return get<Page<ResourceReadSummaryVO>>('/api/study/resource-reads', {
    page,
    size,
    ...(subjectId ? { subjectId } : {}),
  })
}

/** 4.7 学习统计（days可选1–366，默认30天） */
export function getStudyStats(days?: number): Promise<StudyStatsVO> {
  return get<StudyStatsVO>('/api/study/stats', days === undefined ? undefined : { days })
}
