import type { StudyRecordVO } from '@/types/api'

export interface AssessmentScope {
  subjectId?: number
  subjectName: string
  keyword: string
  owner: string
}
export interface QuestionClassification { id: number; categoryId: number; categoryName: string }
export type MasteryLevel = 'pending' | 'limited' | 'improve' | 'consolidate' | 'strong'
export interface KnowledgeAssessment {
  categoryId: number
  name: string
  questions: number
  graded: number
  correct: number
  wrong: number
  pending: number
  accuracy: number | null
  level: MasteryLevel
  direction: string
}
export interface StudyAssessment {
  scope: AssessmentScope
  generatedAt: Date
  groups: string[]
  answered: number
  correct: number
  wrong: number
  pending: number
  graded: number
  accuracy: number | null
  uniqueQuestions: number
  from: string
  to: string
  knowledge: KnowledgeAssessment[]
}
export const masteryLabels: Record<MasteryLevel, string> = {
  pending: '待自评', limited: '样本较少', improve: '优先提升', consolidate: '继续巩固', strong: '掌握较好',
}
const percentage = (correct: number, graded: number) => graded ? Math.round(correct / graded * 1000) / 10 : null
const timeOf = (value: string) => Date.parse(value.replace(' ', 'T'))

export function buildStudyAssessment(
  records: readonly StudyRecordVO[], classifications: readonly QuestionClassification[],
  scope: AssessmentScope, groups: string[], generatedAt = new Date(),
): StudyAssessment {
  if (!records.length) throw new Error('当前筛选没有可评估的学习记录。')
  const classificationMap = new Map(classifications.map(item => [item.id, item]))
  const latest = new Map<number, StudyRecordVO>()
  const recordIds = new Set<number>()
  let correct = 0, pending = 0
  let first = records[0]!, last = records[0]!
  for (const record of records) {
    if (!Number.isSafeInteger(record.id) || record.id <= 0 || !Number.isSafeInteger(record.questionId) || record.questionId <= 0 || recordIds.has(record.id) || !Number.isFinite(timeOf(record.createdAt)) || ![true, false, null].includes(record.correct)) {
      throw new Error('学习记录数据不完整或已发生变化，请刷新后重试。')
    }
    recordIds.add(record.id)
    const classification = classificationMap.get(record.questionId)
    if (!classification || !Number.isSafeInteger(classification.categoryId) || classification.categoryId <= 0 || typeof classification.categoryName !== 'string' || !classification.categoryName.trim()) {
      throw new Error(`题目 ${record.questionId} 缺少分类信息，无法生成完整评估。`)
    }
    if (record.correct === true) correct += 1
    if (record.correct === null) pending += 1
    if (timeOf(record.createdAt) < timeOf(first.createdAt)) first = record
    if (timeOf(record.createdAt) > timeOf(last.createdAt)) last = record
    const previous = latest.get(record.questionId)
    if (!previous || timeOf(record.createdAt) > timeOf(previous.createdAt) || timeOf(record.createdAt) === timeOf(previous.createdAt) && record.id > previous.id) latest.set(record.questionId, record)
  }
  const byCategory = new Map<number, KnowledgeAssessment>()
  for (const record of latest.values()) {
    const item = classificationMap.get(record.questionId)!
    let group = byCategory.get(item.categoryId)
    if (!group) {
      group = { categoryId: item.categoryId, name: item.categoryName.trim(), questions: 0, graded: 0, correct: 0, wrong: 0, pending: 0, accuracy: null, level: 'pending', direction: '' }
      byCategory.set(item.categoryId, group)
    }
    group.questions += 1
    if (record.correct === null) group.pending += 1
    else { group.graded += 1; if (record.correct) group.correct += 1; else group.wrong += 1 }
  }
  for (const item of byCategory.values()) {
    item.accuracy = percentage(item.correct, item.graded)
    item.level = item.graded === 0 ? 'pending' : item.graded < 5 ? 'limited' : item.accuracy! < 60 ? 'improve' : item.accuracy! < 85 ? 'consolidate' : 'strong'
    if (item.level === 'pending') item.direction = `先对照参考答案完成 ${item.pending} 道题的自评，再检查本分类的掌握情况。`
    else if (item.level === 'limited') item.direction = `目前已评 ${item.graded} 道不同题目，建议再练 ${5 - item.graded} 道不同题目补足样本${item.wrong ? `，并回看已答错的 ${item.wrong} 道题` : ''}。`
    else if (item.level === 'improve') item.direction = `优先复习本分类最近答错的 ${item.wrong} 道题，结合解析梳理概念与解题步骤，再做 5 道同类题复测。`
    else if (item.level === 'consolidate') item.direction = `针对最近答错的 ${item.wrong} 道题归纳易混淆之处，再做 5 道同类题检查是否能独立解答。`
    else item.direction = '保持间隔复习，增加不同题型与综合题练习，检查知识迁移能力。'
    if (item.pending && item.level !== 'pending') item.direction += ` 另有 ${item.pending} 道题待自评。`
  }
  const priority: Record<MasteryLevel, number> = { improve: 0, consolidate: 1, pending: 2, limited: 3, strong: 4 }
  const knowledge = [...byCategory.values()].sort((a, b) => priority[a.level] - priority[b.level] || (a.accuracy ?? -1) - (b.accuracy ?? -1) || b.wrong - a.wrong || a.categoryId - b.categoryId)
  const graded = records.length - pending
  return { scope: { ...scope }, generatedAt, groups: [...groups], answered: records.length, correct, wrong: graded - correct, pending, graded, accuracy: percentage(correct, graded), uniqueQuestions: latest.size, from: first.createdAt, to: last.createdAt, knowledge }
}
