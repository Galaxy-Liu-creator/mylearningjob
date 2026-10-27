import * as studyApi from '@/api/study'
import { getQuestionDetail } from '@/api/question'
import { buildStudyAssessment, type AssessmentScope, type QuestionClassification } from '@/utils/studyAssessment'
import type { Page, RecordSetGroupVO, StudyRecordVO } from '@/types/api'

interface RecordScope { subjectId?: number; taskId?: number; ungrouped?: boolean }
export interface AssessmentSource {
  groups(subjectId?: number): Promise<RecordSetGroupVO[]>
  records(page: number, size: number, scope: RecordScope): Promise<Page<StudyRecordVO>>
  question(id: number): Promise<QuestionClassification>
}
export interface AssessmentProgress { stage: 'records' | 'scope' | 'questions'; completed: number; total: number }
interface AssessmentOptions { cancelled?: () => boolean; progress?: (value: AssessmentProgress) => void }
export class AssessmentCancelledError extends Error {}
const defaultSource: AssessmentSource = {
  groups: studyApi.getRecordSets,
  records: studyApi.getRecords,
  question: id => getQuestionDetail(id, 'practice'),
}
const groupName = (group: RecordSetGroupVO) => group.name ?? '散题（未归入套题）'
const changed = () => new Error('学习记录在生成过程中发生变化，请重新导出。')

export async function loadStudyAssessment(scope: AssessmentScope, options: AssessmentOptions = {}, source: AssessmentSource = defaultSource) {
  const check = () => { if (options.cancelled?.()) throw new AssessmentCancelledError() }
  const pageSize = 100
  check()
  const groups = (await source.groups(scope.subjectId)).filter(group => groupName(group).toLocaleLowerCase().includes(scope.keyword.trim().toLocaleLowerCase()))
  check()
  if (!groups.length) throw new Error('当前筛选没有可评估的学习记录。')
  if (groups.some(group => !Number.isSafeInteger(group.recordCount) || group.recordCount < 0 || group.taskId !== null && (!Number.isSafeInteger(group.taskId) || group.taskId <= 0))) throw changed()
  const expected = groups.reduce((sum, group) => sum + group.recordCount, 0)
  if (!Number.isSafeInteger(expected) || !expected) throw new Error('当前筛选没有可评估的学习记录。')
  const readPages = async (params: RecordScope, stage: 'records' | 'scope') => {
    const result: StudyRecordVO[] = []
    let total: number | undefined
    const ids = new Set<number>()
    for (let page = 1; ; page += 1) {
      check()
      const data = await source.records(page, pageSize, params)
      check()
      if (!Number.isSafeInteger(data.total) || data.total < 0 || data.page !== page || data.records.length > pageSize || total !== undefined && total !== data.total) throw changed()
      total = data.total
      for (const record of data.records) { if (ids.has(record.id)) throw changed(); ids.add(record.id); result.push(record) }
      options.progress?.({ stage, completed: result.length, total })
      if (result.length === total) break
      if (!data.records.length || result.length > total || data.records.length < pageSize) throw changed()
    }
    return result
  }
  let records: StudyRecordVO[]
  if (!scope.keyword.trim()) records = await readPages({ subjectId: scope.subjectId }, 'records')
  else {
    records = []
    for (const group of groups) {
      const list = await readPages({ subjectId: scope.subjectId, ...(group.taskId === null ? { ungrouped: true } : { taskId: group.taskId }) }, 'records')
      records.push(...list)
    }
    // 旧下钻接口优先按套题查询，因此再与学科记录 ID 取交集，保持导出范围一致。
    if (scope.subjectId) {
      const allowed = new Set((await readPages({ subjectId: scope.subjectId }, 'scope')).map(record => record.id))
      records = records.filter(record => allowed.has(record.id))
    }
  }
  check()
  if (records.length !== expected || new Set(records.map(record => record.id)).size !== records.length) throw changed()
  const questionIds = [...new Set(records.map(record => record.questionId))]
  const classifications: QuestionClassification[] = []
  let next = 0, stopped = false
  const worker = async () => {
    try {
      while (next < questionIds.length && !stopped) {
        check()
        const id = questionIds[next++]!
        const item = await source.question(id)
        check()
        if (item.id !== id) throw new Error('题目分类响应不匹配，请重试导出。')
        classifications.push(item)
        options.progress?.({ stage: 'questions', completed: classifications.length, total: questionIds.length })
      }
    } catch (error) { stopped = true; throw error }
  }
  const workers = await Promise.allSettled(Array.from({ length: Math.min(4, questionIds.length) }, worker))
  const failure = workers.find(result => result.status === 'rejected')
  if (failure?.status === 'rejected') throw failure.reason
  check()
  return buildStudyAssessment(records, classifications, scope, groups.map(groupName))
}
