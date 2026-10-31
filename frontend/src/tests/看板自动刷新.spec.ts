import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { defineComponent } from 'vue'
import AdminDashboardView from '@/views/admin/AdminDashboardView.vue'
import * as api from '@/api/admin'
import { getAdminWorkspace, type AdminWorkspaceSnapshot } from '@/api/adminWorkspace'
vi.mock('@/api/adminWorkspace', () => ({ getAdminWorkspace: vi.fn() }))

vi.mock('@/api/admin', () => ({ getStatsOverview: vi.fn(), getStatsTrend: vi.fn(), getTopWrong: vi.fn() }))
vi.mock('@/stores/preference', () => ({ usePreferenceStore: () => ({ effectiveDark: false }) }))
const EChart = defineComponent({ name: 'EChart', props: { option: Object, height: String, merge: Boolean }, template: '<div class="chart-stub" />' })
const stats = { userCount: 128, questionCount: 260, todayActiveUsers: 18, todayAnswerCount: 92, totalAnswerCount: 1824, accuracy: 83.5 }
const trend = { dates: ['2026-10-28'], registrations: [2], answers: [92] }
const workspace = (): AdminWorkspaceSnapshot => ({ courses: [{id:1,name:'计算机网络原理',description:null,sort:1,status:1,questionCount:38,chapters:[]}],unassignedCategories:[],pendingImportCount:3,recentImports:[{taskId:1,fileName:'网络原理.pdf',subjectId:1,status:'PUBLISHED',importType:'QUESTION_BANK',questionCount:38}] })
let wrapper: VueWrapper | undefined
const open = async () => {
  wrapper = mount(AdminDashboardView, { global: { stubs: { EChart, RouterLink: { template: '<a><slot /></a>' }, ElSkeleton: { template: '<div class="skeleton" />' } } } })
  await flushPromises()
  return wrapper
}
beforeEach(() => {
  vi.useFakeTimers()
  vi.mocked(getAdminWorkspace).mockResolvedValue(workspace())
  vi.mocked(api.getStatsOverview).mockResolvedValue({ ...stats })
  vi.mocked(api.getStatsTrend).mockResolvedValue({ ...trend })
  vi.mocked(api.getTopWrong).mockResolvedValue([])
})
afterEach(() => { wrapper?.unmount(); wrapper = undefined; vi.clearAllMocks(); vi.useRealTimers() })

describe('看板每分钟无闪动更新', () => {
  it('首次读取后每60秒更新，普通状态没有刷新按钮', async () => {
    const view = await open()
    expect(view.findAll('button')).toHaveLength(0)
    await vi.advanceTimersByTimeAsync(59_999)
    expect(api.getStatsOverview).toHaveBeenCalledTimes(1)
    await vi.advanceTimersByTimeAsync(1)
    expect(api.getStatsOverview).toHaveBeenCalledTimes(2)
    expect(api.getStatsTrend).toHaveBeenLastCalledWith(30, { silent: true })
    expect(api.getTopWrong).toHaveBeenLastCalledWith(5, { silent: true })
  })
  it('后台读取期间保留数值、图表节点和展开的明细', async () => {
    const view = await open(), chart = view.find('.chart-stub').element
    const details = view.get('details').element as HTMLDetailsElement
    details.open = true
    let finish!: (value: typeof stats) => void
    vi.mocked(api.getStatsOverview).mockReturnValueOnce(new Promise(resolve => { finish = resolve }))
    await vi.advanceTimersByTimeAsync(60_000)
    expect(view.find('.skeleton').exists()).toBe(false)
    expect(view.find('.chart-stub').element).toBe(chart)
    expect(view.get('.metric-card strong').text()).toBe('128人')
    finish({ ...stats, userCount: 129 }); await flushPromises()
    expect(view.get('.metric-card strong').text()).toBe('129人')
    expect(view.find('.chart-stub').element).toBe(chart)
    expect(details.open).toBe(true)
    expect(view.findAllComponents(EChart).every(chart => chart.props('merge'))).toBe(true)
  })
  it('数据未变化时保持原图表选项，不触发重绘', async () => {
    const view = await open(), option = view.findComponent(EChart).props('option')
    await vi.advanceTimersByTimeAsync(60_000)
    expect(view.findComponent(EChart).props('option')).toBe(option)
  })
  it('失败时保留完整上次数据，下一周期成功后移除提示', async () => {
    const view = await open()
    vi.mocked(api.getStatsOverview).mockRejectedValueOnce(new Error('网络中断'))
    vi.mocked(api.getStatsTrend).mockResolvedValueOnce({ ...trend, answers: [999] })
    await vi.advanceTimersByTimeAsync(60_000)
    expect(view.get('.metric-card strong').text()).toBe('128人')
    expect(view.get('.trend-data td:last-child').text()).toBe('92')
    expect(view.get('.refresh-status').text()).toContain('网络中断')
    expect(view.find('.skeleton').exists()).toBe(false)
    await vi.advanceTimersByTimeAsync(60_000)
    expect(view.get('.refresh-status').text()).toBe('')
  })
  it('慢请求不会重叠发起新一轮', async () => {
    await open()
    let finish!: (value: typeof stats) => void
    vi.mocked(api.getStatsOverview).mockReturnValueOnce(new Promise(resolve => { finish = resolve }))
    await vi.advanceTimersByTimeAsync(180_000)
    expect(api.getStatsOverview).toHaveBeenCalledTimes(2)
    finish(stats); await flushPromises()
    await vi.advanceTimersByTimeAsync(60_000)
    expect(api.getStatsOverview).toHaveBeenCalledTimes(3)
  })
  it('离开页面清除定时任务，迟到的请求不再更新页面', async () => {
    await open()
    let finish!: (value: typeof stats) => void
    vi.mocked(api.getStatsOverview).mockReturnValueOnce(new Promise(resolve => { finish = resolve }))
    await vi.advanceTimersByTimeAsync(60_000)
    wrapper!.unmount(); wrapper = undefined
    finish({ ...stats, userCount: 999 }); await flushPromises()
    await vi.advanceTimersByTimeAsync(180_000)
    expect(api.getStatsOverview).toHaveBeenCalledTimes(2)
    expect(vi.getTimerCount()).toBe(0)
  })
  it('真实课程题量从零增长后释放坐标上限，保留图表节点', async () => {
    const empty = workspace(); empty.courses[0]!.questionCount = 0
    vi.mocked(getAdminWorkspace).mockResolvedValueOnce(empty)
    const view = await open(), chart = view.findAllComponents(EChart)[1]!, node = chart.element
    expect(chart.props('option')?.yAxis.max).toBe(1)
    await vi.advanceTimersByTimeAsync(60_000)
    const updated = view.findAllComponents(EChart)[1]!
    expect(updated.element).toBe(node)
    expect(updated.props('option')?.yAxis.max).toBeNull()
    expect(updated.props('option')?.series[0].data).toEqual([38])
  })
  it('展示真实待处理量、课程题量和导入任务，汇总失败保留整组快照', async () => {
    const view = await open()
    expect(view.findAll('.metric-card strong').map(card => card.text())).toEqual(['128人','260题','92次','3项'])
    expect(view.get('.imports-section').text()).toContain('网络原理.pdf')
    expect(view.get('.distribution-data').text()).toContain('计算机网络原理')
    vi.mocked(getAdminWorkspace).mockRejectedValueOnce(new Error('汇总暂不可用'))
    vi.mocked(api.getStatsOverview).mockResolvedValueOnce({ ...stats, userCount:999 })
    await vi.advanceTimersByTimeAsync(60_000)
    expect(view.get('.metric-card strong').text()).toBe('128人')
    expect(view.get('.refresh-status').text()).toContain('汇总暂不可用')
    expect(view.get('.imports-section').text()).toContain('网络原理.pdf')
  })
  it('首次读取失败保留手动重试入口', async () => {
    vi.mocked(api.getStatsOverview).mockRejectedValueOnce(new Error('读取失败'))
    const view = await open()
    expect(view.findAll('.metric-card')).toHaveLength(0)
    expect(view.get('button').text()).toBe('重新加载')
    await view.get('button').trigger('click'); await flushPromises()
    expect(view.findAll('.metric-card')).toHaveLength(4)
  })
})
