import { describe, expect, it, vi } from 'vitest'
import { buildStudyAssessment, type AssessmentScope } from '@/utils/studyAssessment'
import { studyAssessmentHtml } from '@/utils/studyAssessmentReport'
import { AssessmentCancelledError, loadStudyAssessment, type AssessmentSource } from '@/services/studyAssessment'
import type { StudyRecordVO } from '@/types/api'
const scope: AssessmentScope = { subjectName: '计算机网络', keyword: '', owner: '测试用户' }
const record = (id: number, questionId = id, correct: boolean | null = true, createdAt = '2026-10-27T12:00:00'): StudyRecordVO => ({ id, questionId, correct, createdAt, type: correct === null ? 'ESSAY' : 'SINGLE', content: '题干', userAnswer: 'A', timeSpent: 30 })
const classification = (id: number, categoryId = 1) => ({ id, categoryId, categoryName: '路由选择' })
const build = (records: StudyRecordVO[], classes = [...new Set(records.map(r => r.questionId))].map(id => classification(id))) => buildStudyAssessment(records, classes, scope, ['套题一'], new Date('2026-10-27T12:00:00+08:00'))
function sourceFor(records: StudyRecordVO[]): AssessmentSource {
  return { groups: vi.fn(async () => [{ taskId: 1, name: '套题一', recordCount: records.length, correctCount: records.filter(r => r.correct).length, lastAt: null }]), records: vi.fn(async (page, size) => ({ records: records.slice((page - 1) * size, page * size), total: records.length, page, size })), question: vi.fn(async id => classification(id)) }
}

describe('学习评估口径', () => {
  it('全部作答计数且待自评不进入正确率分母', () => {
    const report = build([record(1, 1, false), record(2, 1, true), record(3, 2, null)])
    expect(report).toMatchObject({ answered: 3, correct: 1, wrong: 1, pending: 1, graded: 2, accuracy: 50, uniqueQuestions: 2 })
    expect(report.knowledge[0]).toMatchObject({ questions: 2, correct: 1, pending: 1, graded: 1, accuracy: 100, level: 'limited' })
  })
  it('最新时间优先，同时间选择较大记录 ID，保留最新待自评状态', () => {
    const report = build([record(9, 1, false, '2026-10-27T11:00:00'), record(2, 1), record(3, 1, null)])
    expect(report.knowledge[0]).toMatchObject({ questions: 1, graded: 0, pending: 1, accuracy: null, level: 'pending' })
    expect(report.from).toBe('2026-10-27T11:00:00')
  })
  it('同名不同分类 ID 不会合并', () => expect(build([record(1), record(2)], [classification(1), classification(2, 2)]).knowledge).toHaveLength(2))
  it.each([[17, 'strong', 85], [12, 'consolidate', 60], [11, 'improve', 55]] as const)('20 题答对 %i 题时采用公开的掌握规则', (correct, level, accuracy) => {
    expect(build(Array.from({ length: 20 }, (_, i) => record(i + 1, i + 1, i < correct))).knowledge[0]).toMatchObject({ level, accuracy, graded: 20 })
  })
  it('少量全对仍标为样本较少，并建议补足不同题目', () => { const item = build([record(1), record(2)]).knowledge[0]!; expect(item.level).toBe('limited'); expect(item.direction).toContain('再练 3 道不同题目') })
  it('全部待自评使用空正确率并给出自评方向', () => { const report = build([record(1, 1, null)]); expect(report.accuracy).toBeNull(); expect(report.knowledge[0]?.direction).toContain('自评') })
  it('薄弱分类优先列出', () => { const records = Array.from({ length: 10 }, (_, i) => record(i + 1, i + 1, i < 5)); expect(build(records, records.map(r => classification(r.questionId, r.id < 6 ? 1 : 2))).knowledge[0]).toMatchObject({ categoryId: 2, wrong: 5, level: 'improve' }) })
  it('缺少分类、重复记录及非法时间显式失败', () => {
    expect(() => build([record(1)], [])).toThrow('缺少分类信息')
    expect(() => build([record(1), record(1)])).toThrow('数据不完整')
    expect(() => build([record(1, 1, true, 'bad-date')])).toThrow('数据不完整')
  })
})

describe('读取范围与完整性', () => {
  it('跨越所有记录页，同题只读取一次分类', async () => {
    const source = sourceFor(Array.from({ length: 205 }, (_, i) => record(i + 1, i % 3 + 1)))
    expect((await loadStudyAssessment(scope, {}, source)).answered).toBe(205)
    expect(source.records).toHaveBeenCalledTimes(3); expect(source.question).toHaveBeenCalledTimes(3)
  })
  it('分类请求并发最多四个', async () => {
    const source = sourceFor(Array.from({ length: 15 }, (_, i) => record(i + 1))); let active = 0, max = 0
    source.question = vi.fn(async id => { active++; max = Math.max(max, active); await new Promise(resolve => setTimeout(resolve, 1)); active--; return classification(id) })
    await loadStudyAssessment(scope, {}, source); expect(max).toBe(4)
  })
  it('套题搜索与学科范围取交集，不夹带同套题其他学科记录', async () => {
    const source = sourceFor([record(1)])
    source.groups = vi.fn(async () => [{ taskId: 8, name: 'TCP 练习', recordCount: 1, correctCount: 1, lastAt: null }, { taskId: 9, name: '其他练习', recordCount: 9, correctCount: 1, lastAt: null }])
    source.records = vi.fn(async (page, size, params) => ({ records: params.taskId ? [record(1), record(2)] : [record(1)], total: params.taskId ? 2 : 1, page, size }))
    const report = await loadStudyAssessment({ ...scope, subjectId: 3, keyword: 'tcp' }, {}, source)
    expect(report.answered).toBe(1); expect(report.groups).toEqual(['TCP 练习']); expect(source.question).not.toHaveBeenCalledWith(2)
  })
  it('散题搜索使用 ungrouped 参数', async () => {
    const source = sourceFor([record(1)]); source.groups = vi.fn(async () => [{ taskId: null, name: null, recordCount: 1, correctCount: 1, lastAt: null }])
    await loadStudyAssessment({ ...scope, keyword: '散题' }, {}, source)
    expect(source.records).toHaveBeenCalledWith(1, 100, { subjectId: undefined, ungrouped: true })
  })
  it('总数变化、重复页及空缺页均不生成报告', async () => {
    const records = Array.from({ length: 101 }, (_, i) => record(i + 1)), source = sourceFor(records)
    source.records = vi.fn(async (page, size) => ({ records: records.slice((page - 1) * size, page * size), total: page === 1 ? 101 : 102, page, size }))
    await expect(loadStudyAssessment(scope, {}, source)).rejects.toThrow('发生变化')
    source.records = vi.fn(async (page, size) => ({ records: page === 1 ? records.slice(0, 100) : [records[0]!], total: 101, page, size }))
    await expect(loadStudyAssessment(scope, {}, source)).rejects.toThrow('发生变化')
    source.records = vi.fn(async (page, size) => ({ records: [], total: 101, page, size }))
    await expect(loadStudyAssessment(scope, {}, source)).rejects.toThrow('发生变化')
  })
  it('任一题目信息加载失败时不输出部分结果', async () => {
    const source = sourceFor([record(1), record(2)]); source.question = vi.fn(async id => { if (id === 2) throw new Error('题目不可用'); return classification(id) })
    await expect(loadStudyAssessment(scope, {}, source)).rejects.toThrow('题目不可用')
  })
  it('取消后停止后续读取', async () => {
    let cancelled = false; const source = sourceFor([record(1)])
    source.groups = vi.fn(async () => { cancelled = true; return [{ taskId: 1, name: '套题', recordCount: 1, correctCount: 1, lastAt: null }] })
    await expect(loadStudyAssessment(scope, { cancelled: () => cancelled }, source)).rejects.toBeInstanceOf(AssessmentCancelledError)
    expect(source.records).not.toHaveBeenCalled(); expect(source.question).not.toHaveBeenCalled()
  })
})

describe('离线报告', () => {
  it('包含指标、知识点、精进方向、口径及打印能力', () => {
    const html = studyAssessmentHtml(build([record(1), record(2, 2, false), record(3, 3, null)]))
    expect(html).toContain('data-metric="answered" data-value="3"'); expect(html).toContain('data-metric="accuracy" data-value="50"')
    for (const text of ['知识点掌握程度', '需要精进的方向', '已评少于 5 道题', '@media print', 'window.print()']) expect(html).toContain(text)
    expect(html).not.toMatch(/https?:\/\//)
  })
  it('所有用户文本转义，报告没有外部资源请求', () => {
    const report = build([record(1)], [{ ...classification(1), categoryName: '</td><img src=x onerror=alert(1)>' }])
    report.scope = { ...scope, owner: '<script>alert(2)</script>', keyword: '"><iframe src=x>', subjectName: '<b>学科</b>' }; report.groups = ['</p><script>alert(3)</script>']
    const html = studyAssessmentHtml(report)
    expect(html).not.toContain('<img src='); expect(html).not.toContain('<iframe'); expect(html).not.toContain('<script>alert')
    expect(html).toContain('&lt;script&gt;alert(2)&lt;/script&gt;'); expect(html).toContain("default-src 'none'")
  })
})
