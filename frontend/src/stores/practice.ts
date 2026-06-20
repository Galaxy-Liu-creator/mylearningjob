import { defineStore } from 'pinia'
import * as questionApi from '@/api/question'
import * as subjectApi from '@/api/subject'
import type { QuestionDetailVO, QuestionType } from '@/types/api'

export interface AnswerState {
  /** 草稿/已提交的作答内容 */
  userAnswer: string
  submitted: boolean
  /** true/false=客观题判分或大题自评；null=大题待自评 */
  correct: boolean | null
  recordId: number | null
  answer: string | null
  referenceAnswer: string | null
  analysis: string | null
  marked: boolean
  selfGraded: boolean
}

export interface PracticeSession {
  title: string
  questions: QuestionDetailVO[]
  answers: AnswerState[]
  currentIndex: number
  elapsedSeconds: number
  finished: boolean
  /** 重新练习时复用的来源参数（count=0表示全部题目） */
  source:
    | { categoryId?: number; types?: string; count?: number; setId?: number; subjectId?: number }
    | null
}

const STORAGE_KEY = 'ea_practice_session'

function blankAnswer(): AnswerState {
  return {
    userAnswer: '',
    submitted: false,
    correct: null,
    recordId: null,
    answer: null,
    referenceAnswer: null,
    analysis: null,
    marked: false,
    selfGraded: false,
  }
}

function restore(): PracticeSession | null {
  const raw = sessionStorage.getItem(STORAGE_KEY)
  if (!raw) return null
  try {
    const parsed = JSON.parse(raw) as PracticeSession
    if (!Array.isArray(parsed.questions) || parsed.questions.length === 0) return null
    return parsed
  } catch {
    return null
  }
}

export const usePracticeStore = defineStore('practice', {
  state: () => ({
    session: restore(),
  }),

  getters: {
    hasActiveSession: (state) => state.session !== null && !state.session.finished,

    total: (state) => state.session?.questions.length ?? 0,

    currentQuestion(state): QuestionDetailVO | null {
      if (!state.session) return null
      return state.session.questions[state.session.currentIndex] ?? null
    },

    currentAnswer(state): AnswerState | null {
      if (!state.session) return null
      return state.session.answers[state.session.currentIndex] ?? null
    },

    answeredCount: (state) =>
      state.session ? state.session.answers.filter((a) => a.submitted).length : 0,

    /** 已作答但尚未保存（有草稿、未提交） */
    unsavedCount: (state) =>
      state.session
        ? state.session.answers.filter((a) => !a.submitted && a.userAnswer.trim() !== '').length
        : 0,

    /** 完全未作答（无草稿且未提交） */
    blankCount: (state) =>
      state.session
        ? state.session.answers.filter((a) => !a.submitted && a.userAnswer.trim() === '').length
        : 0,

    unansweredCount(state): number {
      if (!state.session) return 0
      return state.session.questions.length - state.session.answers.filter((a) => a.submitted).length
    },

    correctCount: (state) =>
      state.session ? state.session.answers.filter((a) => a.correct === true).length : 0,

    wrongCount: (state) =>
      state.session ? state.session.answers.filter((a) => a.submitted && a.correct === false).length : 0,

    pendingGradeCount: (state) =>
      state.session
        ? state.session.answers.filter((a) => a.submitted && a.correct === null).length
        : 0,
  },

  actions: {
    persist() {
      if (this.session) {
        sessionStorage.setItem(STORAGE_KEY, JSON.stringify(this.session))
      } else {
        sessionStorage.removeItem(STORAGE_KEY)
      }
    },

    /** 按章节随机抽题开始练习（3.6） */
    async start(options: { categoryId?: number; types?: string; count?: number; title: string }) {
      const count = options.count ?? 0  // 默认0=全量题目
      const questions = await questionApi.getRandomPractice({
        categoryId: options.categoryId,
        types: options.types,
        count,
      })
      if (!questions.length) {
        throw new Error('该章节暂无可练习的题目')
      }
      this.session = {
        title: options.title,
        questions,
        answers: questions.map(() => blankAnswer()),
        currentIndex: 0,
        elapsedSeconds: 0,
        finished: false,
        source: { categoryId: options.categoryId, types: options.types, count },
      }
      this.persist()
    },

    /** 单题重做（错题本/收藏“重做”入口） */
    async startSingle(questionId: number, title: string) {
      const question = await questionApi.getQuestionDetail(questionId, 'practice')
      this.session = {
        title,
        questions: [question],
        answers: [blankAnswer()],
        currentIndex: 0,
        elapsedSeconds: 0,
        finished: false,
        source: null,
      }
      this.persist()
    },

    /** 开始一套题练习：加载该套题全部题目 */
    async startSet(taskId: number, title: string) {
      const questions = await questionApi.getSetQuestions(taskId, 'practice')
      if (!questions.length) {
        throw new Error('该套题暂无可练习的题目')
      }
      this.session = {
        title,
        questions,
        answers: questions.map(() => blankAnswer()),
        currentIndex: 0,
        elapsedSeconds: 0,
        finished: false,
        source: { setId: taskId },
      }
      this.persist()
    },

    /** 学科随机练习 */
    async startSubjectRandom(subjectId: number, options: { count?: number; types?: string; title: string }) {
      const count = options.count ?? 10
      const questions = await subjectApi.getSubjectRandom(subjectId, { count, types: options.types })
      if (!questions.length) {
        throw new Error('该学科暂无可练习的题目')
      }
      this.session = {
        title: options.title,
        questions,
        answers: questions.map(() => blankAnswer()),
        currentIndex: 0,
        elapsedSeconds: 0,
        finished: false,
        source: { subjectId, types: options.types, count },
      }
      this.persist()
    },

    setIndex(index: number) {
      if (!this.session) return
      if (index < 0 || index >= this.session.questions.length) return
      this.session.currentIndex = index
      this.persist()
    },

    updateDraft(value: string) {
      const session = this.session
      if (!session) return
      const answer = session.answers[session.currentIndex]
      if (!answer || answer.submitted) return
      answer.userAnswer = value
      this.persist()
    },

    toggleMark() {
      const session = this.session
      if (!session) return
      const answer = session.answers[session.currentIndex]
      if (!answer) return
      answer.marked = !answer.marked
      this.persist()
    },

    tick() {
      if (!this.session || this.session.finished) return
      this.session.elapsedSeconds += 1
      // 每 5 秒落一次 sessionStorage，避免高频序列化
      if (this.session.elapsedSeconds % 5 === 0) this.persist()
    },

    /** 提交当前题（3.4） */
    async submitCurrent(timeSpent?: number) {
      return this.submitAt(this.session?.currentIndex ?? -1, timeSpent)
    },

    /** 提交指定序号的题目（保存即判分；已提交或无作答则跳过） */
    async submitAt(index: number, timeSpent?: number) {
      if (!this.session) return null
      const question = this.session.questions[index]
      const answer = this.session.answers[index]
      if (!question || !answer || answer.submitted || !answer.userAnswer.trim()) return null

      const result = await questionApi.submitAnswer(question.id, {
        userAnswer: answer.userAnswer,
        timeSpent,
      })
      answer.submitted = true
      answer.correct = result.correct
      answer.recordId = result.recordId
      answer.answer = result.answer
      answer.referenceAnswer = result.referenceAnswer
      answer.analysis = result.analysis
      answer.userAnswer = result.userAnswer
      this.persist()
      return result
    },

    /** 交卷前批量提交所有"已作答未保存"的草稿，确保计入判分 */
    async submitAllDrafts() {
      if (!this.session) return
      const tasks: Promise<unknown>[] = []
      this.session.answers.forEach((a, i) => {
        if (!a.submitted && a.userAnswer.trim() !== '') {
          tasks.push(this.submitAt(i))
        }
      })
      await Promise.allSettled(tasks)
    },

    /** 大题自评（3.5） */
    async gradeCurrent(correct: boolean) {
      const session = this.session
      if (!session) return
      const answer = session.answers[session.currentIndex]
      if (!answer || !answer.recordId || answer.selfGraded) return
      await questionApi.selfGrade(answer.recordId, correct)
      answer.correct = correct
      answer.selfGraded = true
      this.persist()
    },

    finish() {
      if (!this.session) return
      this.session.finished = true
      this.persist()
    },

    clear() {
      this.session = null
      this.persist()
    },
  },
})

export type { QuestionType }
