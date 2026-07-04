import { get, post } from '@/utils/request'
import type { QuestionDetailVO } from '@/types/api'

/** 今日复习队列项：卡片 id + 题目详情（practice 模式，不含答案） */
export interface ReviewCardVO {
  cardId: number
  question: QuestionDetailVO
}

/** 未来到期分布项 */
export interface DueCountVO {
  date: string
  count: number
}

/** 今日复习队列（含逾期） */
export function getTodayReview(): Promise<ReviewCardVO[]> {
  return get<ReviewCardVO[]>('/api/review/today')
}

/** 未来 days 天（含今天）到期分布 */
export function getUpcomingReview(days = 7): Promise<DueCountVO[]> {
  return get<DueCountVO[]>('/api/review/upcoming', { days })
}

/** 复习评分：quality 5=太简单 / 4=答对 / 3=模糊 / 1=忘了或答错 */
export function gradeReview(cardId: number, quality: number): Promise<null> {
  return post<null>(`/api/review/${cardId}/grade`, { quality })
}
