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
  /** ANSWER_REVIEW 仅展示套题答案，不会写入答题记录；旧 session 缺失时按普通练习处理。 */
  mode?: 'PRACTICE' | 'ANSWER_REVIEW'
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

const SET_RANDOM_TYPES: QuestionType[] = ['SINGLE', 'MULTIPLE', 'JUDGE', 'ESSAY']

function shuffle<T>(items: readonly T[]): T[] {
  const shuffled = [...items]
  for (let index = shuffled.length - 1; index > 0; index -= 1) {
    const target = Math.floor(Math.random() * (index + 1))
    ;[shuffled[index], shuffled[target]] = [shuffled[target], shuffled[index]]
  }
  return shuffled
}

/**
 * 从已经通过套题权限校验的题目集合中抽题。多选题型时先为每个题型保留一个随机名额，
 * 再从余量中随机补齐，确保所选题型均参与且最终题量精确。
 */
function pickSetRandomQuestions(
  questions: QuestionDetailVO[],
  typesCsv: string,
  count: number,
): QuestionDetailVO[] {
  const selectedTypes = Array.from(new Set(
    typesCsv
      .split(',')
      .map((type) => type.trim().toUpperCase() as QuestionType)
      .filter((type) => SET_RANDOM_TYPES.includes(type)),
  ))

  if (selectedTypes.length === 0) {
    throw new Error('请至少选择一种题型')
  }
  if (!Number.isInteger(count) || count < 1 || count > 50) {
    throw new Error('随机练习题量须在 1 到 50 之间')
  }
  if (count < selectedTypes.length) {
    throw new Error('题量不能小于所选题型数量')
  }

  const eligible = questions.filter((question) => selectedTypes.includes(question.type))
  const pools = new Map<QuestionType, QuestionDetailVO[]>()
  for (const question of eligible) {
    const pool = pools.get(question.type) ?? []
    pool.push(question)
    pools.set(question.type, pool)
  }
  if (selectedTypes.some((type) => (pools.get(type)?.length ?? 0) === 0)) {
    throw new Error('所选题型在当前套题中没有可练习题目')
  }
  if (eligible.length < count) {
    throw new Error(`所选题型在当前套题中仅有 ${eligible.length} 题，无法组成 ${count} 题练习`)
  }

  const reserved = selectedTypes.map((type) => {
    const [question] = shuffle(pools.get(type) ?? [])
    if (!question) throw new Error('所选题型在当前套题中没有可练习题目')
    return question
  })
  const reservedIds = new Set(reserved.map((question) => question.id))
  const remaining = shuffle(eligible.filter((question) => !reservedIds.has(question.id)))
    .slice(0, count - reserved.length)

  return shuffle([...reserved, ...remaining])
}

function answerReviewState(question: QuestionDetailVO): AnswerState {
  const answer = blankAnswer()
  answer.answer = question.answer
  answer.referenceAnswer = question.referenceAnswer
  answer.analysis = question.analysis
  // 只预选客观题。大题保留用户作答区为空，单独显示参考答案，避免把答案误当成用户草稿。
  if (question.type !== 'ESSAY') {
    answer.userAnswer = question.answer ?? ''
  }
  return answer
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
    hasActiveSession: (state) =>
      state.session !== null && !state.session.finished && state.session.mode !== 'ANSWER_REVIEW',

    isAnswerReview: (state) => state.session?.mode === 'ANSWER_REVIEW',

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
        mode: 'PRACTICE',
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
        mode: 'PRACTICE',
        source: null,
      }
      this.persist()
    },

    /** 开始一套题练习：加载该套题全部题目 */
    async startSet(taskId: number, title: string, subjectId?: number) {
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
        mode: 'PRACTICE',
        source: { setId: taskId, subjectId },
      }
      this.persist()
    },

    /** 从一套题中按题量和题型随机抽题；配置与抽题都基于同一份套题题目集合。 */
    async startSetRandom(
      taskId: number,
      options: { count: number; types: string; title: string; subjectId?: number },
    ) {
      const setQuestions = await questionApi.getSetQuestions(taskId, 'practice')
      const questions = pickSetRandomQuestions(setQuestions, options.types, options.count)
      this.session = {
        title: options.title,
        questions,
        answers: questions.map(() => blankAnswer()),
        currentIndex: 0,
        elapsedSeconds: 0,
        finished: false,
        mode: 'PRACTICE',
        source: {
          setId: taskId,
          subjectId: options.subjectId,
          types: options.types,
          count: options.count,
        },
      }
      this.persist()
    },

    /** 答案查看：复用练习页面，但仅预选正确客观选项，不允许提交或写入答题记录。 */
    async startSetAnswerReview(taskId: number, title: string, subjectId?: number) {
      const questions = await questionApi.getSetQuestions(taskId, 'view')
      if (!questions.length) {
        throw new Error('该套题暂无可查看的题目')
      }
      this.session = {
        title,
        questions,
        answers: questions.map(answerReviewState),
        currentIndex: 0,
        elapsedSeconds: 0,
        finished: false,
        mode: 'ANSWER_REVIEW',
        source: { setId: taskId, subjectId },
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
        mode: 'PRACTICE',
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
      this.updateDraftAt(this.session?.currentIndex ?? -1, value)
    },

    updateDraftAt(index: number, value: string) {
      const session = this.session
      if (!session || session.mode === 'ANSWER_REVIEW') return
      const answer = session.answers[index]
      if (!answer || answer.submitted) return
      answer.userAnswer = value
      this.persist()
    },

    toggleMark() {
      this.toggleMarkAt(this.session?.currentIndex ?? -1)
    },

    toggleMarkAt(index: number) {
      const session = this.session
      if (!session || session.mode === 'ANSWER_REVIEW') return
      const answer = session.answers[index]
      if (!answer) return
      answer.marked = !answer.marked
      this.persist()
    },

    tick() {
      if (!this.session || this.session.finished || this.session.mode === 'ANSWER_REVIEW') return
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
      if (!this.session || this.session.mode === 'ANSWER_REVIEW') return null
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
    async submitAllDrafts(): Promise<PromiseSettledResult<unknown>[]> {
      if (!this.session || this.session.mode === 'ANSWER_REVIEW') return []
      const tasks: Promise<unknown>[] = []
      this.session.answers.forEach((a, i) => {
        if (!a.submitted && a.userAnswer.trim() !== '') {
          tasks.push(this.submitAt(i))
        }
      })
      return Promise.allSettled(tasks)
    },

    /** 大题自评（3.5） */
    async gradeCurrent(correct: boolean) {
      return this.gradeAt(this.session?.currentIndex ?? -1, correct)
    },

    async gradeAt(index: number, correct: boolean) {
      const session = this.session
      if (!session || session.mode === 'ANSWER_REVIEW') return
      const answer = session.answers[index]
      if (!answer || !answer.recordId || answer.selfGraded) return
      await questionApi.selfGrade(answer.recordId, correct)
      answer.correct = correct
      answer.selfGraded = true
      this.persist()
    },

    finish() {
      if (!this.session || this.session.mode === 'ANSWER_REVIEW') return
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
