/* =====================================================
 * API 契约 0.5 公共对象 + 各接口 VO 的 TS 定义
 * 字段名与 docs/API契约.md 逐字一致
 * ===================================================== */

export type QuestionType = 'SINGLE' | 'MULTIPLE' | 'JUDGE' | 'ESSAY'
export type Role = 'ROLE_USER' | 'ROLE_ADMIN'

/** 统一返回体（0.1） */
export interface ApiResult<T = unknown> {
  code: number
  message: string
  data: T
}

/** 分页响应（0.3） */
export interface Page<T> {
  records: T[]
  total: number
  page: number
  size: number
}

/* ---------- 0.5 公共对象 ---------- */

export interface UserVO {
  id: number
  username: string
  nickname: string
  /** 后端脱敏返回，如 stu***@example.com */
  email: string | null
  /** 后端脱敏返回，如 138****0000 */
  phone: string | null
  emailVerified: boolean
  phoneVerified: boolean
  avatar: string | null
  /** 个人简介（≤200 字） */
  bio: string | null
  role: Role
  mustChangePassword: boolean
  createdAt: string
}

export interface OptionVO {
  label: string
  content: string
}

export interface QuestionBriefVO {
  id: number
  categoryId: number
  categoryName: string
  type: QuestionType
  content: string
  difficulty: number
  answerCount: number
  createdAt: string
}

export interface QuestionDetailVO {
  id: number
  categoryId: number
  categoryName: string
  type: QuestionType
  content: string
  options: OptionVO[]
  difficulty: number
  favorite: boolean
  answer: string | null
  referenceAnswer: string | null
  analysis: string | null
}

export interface CategoryVO {
  id: number
  name: string
  parentId: number | null
  sort: number
  questionCount: number
  children: CategoryVO[]
}

/* ---------- 1. 认证 ---------- */

export interface RegisterDTO {
  username: string
  email: string
  code: string
  password: string
  nickname?: string
  requestId: string
}

export interface LoginDTO {
  username: string
  password: string
}

export interface LoginResultVO {
  accessToken: string
  refreshToken: string
  user: UserVO
}

export interface RefreshResultVO {
  accessToken: string
  refreshToken: string
}

/* ---------- 2. 用户 ---------- */

export interface UpdateProfileDTO {
  nickname?: string
  bio?: string
}

/** 2.8 最近登录记录 */
export interface LoginLogVO {
  id: number
  ip: string | null
  userAgent: string | null
  createdAt: string
}

export interface ChangePasswordDTO {
  oldPassword: string
  newPassword: string
}

export interface AvatarResultVO {
  url: string
}

/* ---------- 3. 题库 / 练习 ---------- */

export interface QuestionQueryParams {
  categoryId?: number
  type?: QuestionType
  difficulty?: number
  keyword?: string
  sort?: 'latest' | 'hot'
  page: number
  size: number
}

export interface SubmitAnswerDTO {
  userAnswer: string
  timeSpent?: number
}

export interface SubmitResultVO {
  recordId: number
  correct: boolean | null
  answer: string | null
  referenceAnswer: string | null
  analysis: string | null
  userAnswer: string
}

export interface RandomPracticeParams {
  categoryId?: number
  types?: string
  count?: number
}

export interface QuestionSetVO {
  taskId: number
  name: string
  questionCount: number
  createdAt: string
}

/** 某套题内各题型的可练习数量，用于配置随机练习。 */
export interface QuestionTypeCountVO {
  type: QuestionType
  count: number
}

export interface AdminQuestionSetVO {
  taskId: number
  name: string
  subjectId: number | null
  subjectName: string
  questionCount: number
}

/* ---------- 4. 学习 ---------- */

export interface FavoriteItemVO {
  id: number
  questionId: number
  type: QuestionType
  content: string
  categoryName: string
  difficulty: number
  createdAt: string
}

export interface WrongQuestionVO {
  id: number
  questionId: number
  type: QuestionType
  content: string
  categoryName: string
  wrongCount: number
  lastWrongAt: string
  resolved: 0 | 1
}

export interface StudyRecordVO {
  id: number
  questionId: number
  type: QuestionType
  content: string
  correct: boolean | null
  userAnswer: string
  timeSpent: number
  createdAt: string
}

/** 学习记录按套题分组汇总项（taskId=null 表示散题） */
export interface RecordSetGroupVO {
  taskId: number | null
  name: string | null
  recordCount: number
  correctCount: number
  lastAt: string | null
}

/** 错题本按套题分组汇总项（taskId=null 表示散题） */
export interface WrongSetGroupVO {
  taskId: number | null
  name: string | null
  wrongCount: number
  lastWrongAt: string | null
}

export interface ResourceReadSummaryVO {
  resourceId: number
  subjectId: number
  subjectName: string
  title: string
  totalReadSeconds: number
  readDays: number
  maxBlockSort: number
  totalBlocks: number
  lastReadAt: string
}

export interface DailyStatVO {
  date: string
  count: number
  correct: number
  resourceCount?: number
}

export interface StudyStatsVO {
  totalAnswered: number
  totalCorrect: number
  accuracy: number
  todayAnswered: number
  streakDays: number
  favoriteCount: number
  wrongCount: number
  totalResourcesRead?: number
  todayResourcesRead?: number
  totalReadSeconds?: number
  daily: DailyStatVO[]
}

/* ---------- 导入类型 ---------- */

export type ImportType = 'QUESTION_BANK' | 'LEARNING_RESOURCE'

/* ---------- 5. 管理后台 ---------- */

export interface AdminQuestionVO {
  id: number
  categoryId: number
  categoryName: string
  type: QuestionType
  content: string
  options: OptionVO[]
  difficulty: number
  answer: string | null
  referenceAnswer: string | null
  analysis: string | null
  status: 0 | 1
  createdAt: string
  updatedAt: string
}

export interface QuestionUpsertDTO {
  categoryId: number
  type: QuestionType
  content: string
  options: OptionVO[]
  answer?: string | null
  referenceAnswer?: string | null
  analysis?: string | null
  difficulty: number
  status: 0 | 1
  setId?: number | null
}

export interface AdminQuestionQueryParams {
  categoryId?: number
  type?: QuestionType
  keyword?: string
  status?: 0 | 1
  page: number
  size: number
}

export interface ImportErrorVO {
  row: number
  message: string
}

export interface ImportResultVO {
  successCount: number
  failCount: number
  errors: ImportErrorVO[]
}

export interface CategoryUpsertDTO {
  name: string
  parentId?: number | null
  sort?: number
}

export interface AdminUserVO {
  id: number
  username: string
  nickname: string
  email: string | null
  role: Role
  status: 0 | 1
  answeredCount: number
  createdAt: string
}

export interface AdminUserQueryParams {
  keyword?: string
  status?: 0 | 1
  page: number
  size: number
}

export interface ResetPasswordResultVO {
  newPassword: string
}

export interface AdminOverviewVO {
  userCount: number
  questionCount: number
  todayActiveUsers: number
  todayAnswerCount: number
  totalAnswerCount: number
  accuracy: number
}

export interface TrendVO {
  dates: string[]
  registrations: number[]
  answers: number[]
}

export interface TopWrongVO {
  questionId: number
  content: string
  type: QuestionType
  categoryName: string
  wrongCount: number
  wrongRate: number
}

/* ---------- 6. 文件 ---------- */

export interface UploadResultVO {
  id: number
  url: string
  filename: string
}
