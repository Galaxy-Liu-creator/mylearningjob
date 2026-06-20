import { del, get, post } from '@/utils/request'
import type {
  FavoriteItemVO,
  Page,
  StudyRecordVO,
  StudyStatsVO,
  WrongQuestionVO,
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

/** 4.4 错题本分页列表（可按学科过滤） */
export function getWrongQuestions(params: {
  page: number
  size: number
  sort?: 'recent' | 'most'
  resolved?: 0 | 1
  subjectId?: number
}): Promise<Page<WrongQuestionVO>> {
  return get<Page<WrongQuestionVO>>('/api/study/wrong-questions', params)
}

/** 4.5 移出错题本 */
export function removeWrongQuestion(questionId: number): Promise<null> {
  return del<null>(`/api/study/wrong-questions/${questionId}`)
}

/** 4.6 答题记录分页列表（可按学科过滤） */
export function getRecords(page: number, size: number, subjectId?: number): Promise<Page<StudyRecordVO>> {
  return get<Page<StudyRecordVO>>('/api/study/records', { page, size, subjectId })
}

/** 4.7 学习统计 */
export function getStudyStats(): Promise<StudyStatsVO> {
  return get<StudyStatsVO>('/api/study/stats')
}
