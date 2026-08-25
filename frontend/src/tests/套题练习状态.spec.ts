import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import type { QuestionDetailVO } from '@/types/api'

vi.mock('@/api/question', () => ({
  getQuestionDetail: vi.fn(),
  getRandomPractice: vi.fn(),
  getRandomSetQuestions: vi.fn(),
  getSetQuestions: vi.fn(),
  selfGrade: vi.fn(),
  submitAnswer: vi.fn(),
}))

vi.mock('@/api/subject', () => ({
  getSubjectRandom: vi.fn(),
}))

import * as questionApi from '@/api/question'
import { usePracticeStore } from '@/stores/practice'

const singleQuestion: QuestionDetailVO = {
  id: 11,
  categoryId: 1,
  categoryName: '模拟卷',
  type: 'SINGLE',
  content: '单选题',
  options: [
    { label: 'A', content: '正确项' },
    { label: 'B', content: '错误项' },
  ],
  difficulty: 2,
  favorite: false,
  answer: 'A',
  referenceAnswer: null,
  analysis: '解析',
}

const essayQuestion: QuestionDetailVO = {
  id: 12,
  categoryId: 1,
  categoryName: '模拟卷',
  type: 'ESSAY',
  content: '简答题',
  options: [],
  difficulty: 3,
  favorite: false,
  answer: null,
  referenceAnswer: '参考答案',
  analysis: '解析',
}

describe('套题练习状态', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    sessionStorage.removeItem('ea_practice_session')
    vi.clearAllMocks()
  })

  it('答案查看预选客观题正确项，且不会提交答题记录', async () => {
    vi.mocked(questionApi.getSetQuestions).mockResolvedValue([singleQuestion, essayQuestion])
    const store = usePracticeStore()

    await store.startSetAnswerReview(8, '期末模拟卷', 3)

    expect(questionApi.getSetQuestions).toHaveBeenCalledWith(8, 'view')
    expect(store.session?.mode).toBe('ANSWER_REVIEW')
    expect(store.session?.answers[0]).toMatchObject({ userAnswer: 'A', submitted: false, answer: 'A', analysis: '解析' })
    expect(store.session?.answers[1]).toMatchObject({ userAnswer: '', submitted: false, referenceAnswer: '参考答案', analysis: '解析' })

    await store.submitAt(0)
    expect(questionApi.submitAnswer).not.toHaveBeenCalled()
  })

  it('按套题随机练习从同一份套题题目中精确抽取所选题型，并保留来源', async () => {
    const multipleQuestion: QuestionDetailVO = {
      ...singleQuestion,
      id: 13,
      type: 'MULTIPLE',
      content: '多选题',
      answer: null,
      analysis: null,
    }
    vi.mocked(questionApi.getSetQuestions).mockResolvedValue([
      { ...singleQuestion, answer: null, analysis: null },
      { ...singleQuestion, id: 12, answer: null, analysis: null },
      multipleQuestion,
      { ...multipleQuestion, id: 14 },
    ])
    const store = usePracticeStore()

    await store.startSetRandom(8, {
      count: 3,
      types: 'SINGLE,MULTIPLE',
      title: '期末模拟卷 · 随机练习',
      subjectId: 3,
    })

    expect(questionApi.getSetQuestions).toHaveBeenCalledWith(8, 'practice')
    expect(questionApi.getRandomSetQuestions).not.toHaveBeenCalled()
    expect(store.session?.questions).toHaveLength(3)
    expect(new Set(store.session?.questions.map((question) => question.type))).toEqual(new Set(['SINGLE', 'MULTIPLE']))
    expect(store.session?.source).toEqual({
      setId: 8,
      subjectId: 3,
      types: 'SINGLE,MULTIPLE',
      count: 3,
    })
    expect(store.session?.mode).toBe('PRACTICE')
  })
})
