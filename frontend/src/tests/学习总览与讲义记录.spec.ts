import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import DashboardView from '@/views/study/DashboardView.vue'
import RecordsView from '@/views/study/RecordsView.vue'
import * as studyApi from '@/api/study'
import * as questionApi from '@/api/question'
import * as reviewApi from '@/api/review'
import * as subjectApi from '@/api/subject'

vi.mock('vue-router', () => ({
  RouterLink: { props: ['to'], template: '<a :href="typeof to === \'string\' ? to : to.path"><slot /></a>' },
  useRouter: () => ({ push: vi.fn() }),
}))

vi.mock('@/components/EChart.vue', () => ({
  default: { props: ['option', 'height'], template: '<div class="stub-echart" />' },
}))

vi.mock('@/api/study', () => ({
  getStudyStats: vi.fn(),
  getRecords: vi.fn(),
  getRecordSets: vi.fn(),
  getResourceReads: vi.fn(),
}))

vi.mock('@/api/question', () => ({
  getCategories: vi.fn(),
}))

vi.mock('@/api/review', () => ({
  getTodayReview: vi.fn(),
  getUpcomingReview: vi.fn(),
}))

vi.mock('@/api/subject', () => ({
  getSubjects: vi.fn(),
}))

describe('学习总览与学习记录纳入讲义阅读', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    Object.defineProperty(window, 'matchMedia', {
      writable: true,
      value: vi.fn().mockImplementation(() => ({
        matches: false,
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
      })),
    })
  })

  afterEach(() => vi.clearAllMocks())

  it('学习总览展示已读讲义指标、每日数据讲义列，并在最近学习合并展示讲义与答题记录', async () => {
    const today = new Date()
    const todayKey = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`
    vi.mocked(studyApi.getStudyStats).mockResolvedValue({
      totalAnswered: 12,
      totalCorrect: 10,
      accuracy: 83.3,
      todayAnswered: 2,
      streakDays: 3,
      favoriteCount: 1,
      wrongCount: 2,
      totalResourcesRead: 3,
      todayResourcesRead: 1,
      totalReadSeconds: 420,
      daily: [{ date: todayKey, count: 2, correct: 2, resourceCount: 1 }],
    })
    vi.mocked(studyApi.getRecords).mockResolvedValue({
      records: [
        {
          id: 101,
          questionId: 50,
          type: 'SINGLE',
          content: 'TCP 三次握手过程',
          correct: true,
          userAnswer: 'A',
          timeSpent: 15,
          createdAt: '2026-11-23T10:00:00',
        },
      ],
      total: 1,
      page: 1,
      size: 4,
    })
    vi.mocked(studyApi.getResourceReads).mockResolvedValue({
      records: [
        {
          resourceId: 2,
          subjectId: 5,
          subjectName: '操作系统',
          title: '第一章 操作系统概述',
          totalReadSeconds: 240,
          readDays: 2,
          maxBlockSort: 10,
          totalBlocks: 25,
          lastReadAt: '2026-11-23T11:30:00',
        },
      ],
      total: 1,
      page: 1,
      size: 4,
    })
    vi.mocked(questionApi.getCategories).mockResolvedValue([])
    vi.mocked(reviewApi.getTodayReview).mockResolvedValue([])
    vi.mocked(reviewApi.getUpcomingReview).mockResolvedValue([])

    const wrapper = mount(DashboardView)
    await flushPromises()

    expect(wrapper.get('[data-testid="stat-resources"]').text()).toContain('3')
    expect(wrapper.get('[data-testid="stat-resources"]').text()).toContain('今日 1 份')
    expect(wrapper.get('[data-testid="stat-resources"]').text()).toContain('7 分钟')

    // 每日数据表包含阅读讲义列
    expect(wrapper.get('[data-testid="activity-data"]').text()).toContain('阅读讲义')
    expect(wrapper.get('[data-testid="activity-data"]').text()).toContain('1 份')

    // 最近学习合并排序：讲义阅读排在更新的答题记录前，直达讲义详情页
    const rows = wrapper.findAll('.recent-row')
    expect(rows).toHaveLength(2)
    expect(rows[0].text()).toContain('第一章 操作系统概述')
    expect(rows[0].text()).toContain('讲义阅读')
    expect(rows[0].text()).toContain('已读 10/25 板块')
    expect(rows[0].attributes('href')).toBe('/subjects/5/resources/2')
    expect(rows[1].text()).toContain('TCP 三次握手过程')

    wrapper.unmount()
  })

  it('学习记录页支持在答题记录与讲义阅读之间切换并展示已读讲义', async () => {
    vi.mocked(studyApi.getRecordSets).mockResolvedValue([
      { taskId: 1, name: '计网第一章套题', recordCount: 10, correctCount: 9, lastAt: '2026-11-22 10:00:00' },
    ])
    vi.mocked(studyApi.getResourceReads).mockResolvedValue({
      records: [
        {
          resourceId: 2,
          subjectId: 5,
          subjectName: '操作系统',
          title: '第一章 操作系统概述',
          totalReadSeconds: 300,
          readDays: 2,
          maxBlockSort: 12,
          totalBlocks: 25,
          lastReadAt: '2026-11-23T11:30:00',
        },
      ],
      total: 1,
      page: 1,
      size: 100,
    })
    vi.mocked(subjectApi.getSubjects).mockResolvedValue([
      { id: 5, name: '操作系统', description: '', sort: 1, status: 1 } as never,
    ])

    const wrapper = mount(RecordsView)
    await flushPromises()

    expect(wrapper.text()).toContain('计网第一章套题')
    await wrapper.get('[data-testid="records-tab-resources"]').trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('第一章 操作系统概述')
    expect(wrapper.text()).toContain('12 / 25')
    expect(wrapper.text()).toContain('5 分钟')
    expect(wrapper.get('[data-testid="record-resource-open"]').attributes('href')).toBe('/subjects/5/resources/2')

    wrapper.unmount()
  })
})
