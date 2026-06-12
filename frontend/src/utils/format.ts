import type { QuestionType } from '@/types/api'

/** 秒 → HH:MM:SS（mono 计时器展示） */
export function formatDuration(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds))
  const hh = String(Math.floor(s / 3600)).padStart(2, '0')
  const mm = String(Math.floor((s % 3600) / 60)).padStart(2, '0')
  const ss = String(s % 60).padStart(2, '0')
  return `${hh}:${mm}:${ss}`
}

/** 秒 → 人读时长，如 1分25秒 */
export function humanDuration(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds))
  if (s < 60) return `${s} 秒`
  const m = Math.floor(s / 60)
  if (m < 60) return `${m} 分 ${s % 60} 秒`
  return `${Math.floor(m / 60)} 小时 ${m % 60} 分`
}

export const QUESTION_TYPE_LABEL: Record<QuestionType, string> = {
  SINGLE: '单选题',
  MULTIPLE: '多选题',
  JUDGE: '判断题',
  ESSAY: '简答大题',
}

export function questionTypeLabel(type: QuestionType): string {
  return QUESTION_TYPE_LABEL[type] ?? type
}

/** 按时段返回问候语 */
export function greeting(): string {
  const h = new Date().getHours()
  if (h < 6) return '夜深了'
  if (h < 12) return '早上好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
}

/** 中文数字章节序号（题型分组标题用） */
export function cnIndex(n: number): string {
  const cn = ['一', '二', '三', '四', '五', '六', '七', '八', '九', '十']
  return cn[n - 1] ?? String(n)
}
