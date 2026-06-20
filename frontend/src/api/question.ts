import { get, post } from '@/utils/request'
import type {
  CategoryVO,
  Page,
  QuestionBriefVO,
  QuestionDetailVO,
  QuestionQueryParams,
  RandomPracticeParams,
  SubmitAnswerDTO,
  SubmitResultVO,
  AiExplanationVO,
} from '@/types/api'

/** 3.1 分类树（公开） */
export function getCategories(): Promise<CategoryVO[]> {
  return get<CategoryVO[]>('/api/categories')
}

/** 3.2 题目分页列表 */
export function getQuestions(params: QuestionQueryParams): Promise<Page<QuestionBriefVO>> {
  return get<Page<QuestionBriefVO>>('/api/questions', params)
}

/** 3.3 题目详情（practice 模式不含答案；view 模式含答案解析） */
export function getQuestionDetail(
  id: number,
  mode: 'practice' | 'view' = 'practice',
): Promise<QuestionDetailVO> {
  return get<QuestionDetailVO>(`/api/questions/${id}`, { mode })
}

/** 3.4 提交单题答案 */
export function submitAnswer(id: number, data: SubmitAnswerDTO): Promise<SubmitResultVO> {
  return post<SubmitResultVO>(`/api/questions/${id}/submit`, data)
}

/** 3.5 大题自评 */
export function selfGrade(recordId: number, correct: boolean): Promise<null> {
  return post<null>(`/api/records/${recordId}/self-grade`, { correct })
}

/** 3.6 随机抽题（章节练习） */
export function getRandomPractice(params: RandomPracticeParams): Promise<QuestionDetailVO[]> {
  return get<QuestionDetailVO[]>('/api/practice/random', params)
}

/** 3.7 AI答案解析 */
export function getAiExplanation(questionId: number, data: {
  userAnswer: string
  recordId?: number
}): Promise<AiExplanationVO> {
  return post<AiExplanationVO>(`/api/questions/${questionId}/ai-explanation`, data)
}

/** 套题题目（practice 不含答案；view 含答案/解析） */
export function getSetQuestions(
  taskId: number,
  mode: 'practice' | 'view' = 'practice',
): Promise<QuestionDetailVO[]> {
  return get<QuestionDetailVO[]>(`/api/question-sets/${taskId}/questions`, { mode })
}
