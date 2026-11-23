import { get, post } from '@/utils/request'
import type {
  CategoryVO,
  Page,
  QuestionBriefVO,
  QuestionDetailVO,
  QuestionQueryParams,
  RandomPracticeParams,
  QuestionTypeCountVO,
  SubmitAnswerDTO,
  SubmitResultVO,
} from '@/types/api'

/** 3.1 分类树（公开；传入 subjectId 时仅返回该学科下可用于导入归档的分类） */
export function getCategories(subjectId?: number): Promise<CategoryVO[]> {
  return get<CategoryVO[]>('/api/categories', subjectId ? { subjectId } : undefined)
}

/** 3.1b 新建分类（仅管理员；上传资料的新分类请走 import-uploads 的 newCategoryName） */
export function createCategory(name: string, parentId?: number): Promise<{ id: number }> {
  return post<{ id: number }>('/api/categories', { name, parentId })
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

/** 3.7 AI答案解析（SSE 流式端点，配合 useSseStream 消费） */
export function aiExplanationStreamUrl(questionId: number): string {
  return `/api/questions/${questionId}/ai-explanation/stream`
}

/** 套题题目（practice 不含答案；view 含答案/解析） */
export function getSetQuestions(
  taskId: number,
  mode: 'practice' | 'view' = 'practice',
): Promise<QuestionDetailVO[]> {
  return get<QuestionDetailVO[]>(`/api/question-sets/${taskId}/questions`, { mode })
}

/** 套题内各题型可练习数量（不返回题目内容或答案）。 */
export function getSetQuestionTypeCounts(taskId: number): Promise<QuestionTypeCountVO[]> {
  return get<QuestionTypeCountVO[]>(`/api/question-sets/${taskId}/question-type-counts`)
}

/** 从指定套题内按题量与题型随机抽题（practice 模式，不返回答案）。 */
export function getRandomSetQuestions(
  taskId: number,
  params: { count: number; types: string },
): Promise<QuestionDetailVO[]> {
  return get<QuestionDetailVO[]>(`/api/question-sets/${taskId}/random`, params)
}
