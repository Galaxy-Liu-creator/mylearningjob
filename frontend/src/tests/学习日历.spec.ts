import { afterEach, describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { nextTick } from 'vue'
import StudyCalendar from '@/components/StudyCalendar.vue'
import type { DailyStatVO } from '@/types/api'

let wrapper: VueWrapper | undefined
const today = new Date(2026, 9, 31, 12)
function windowDays(end = today, count = 30): DailyStatVO[] {
  return Array.from({ length: count }, (_, index) => {
    const date = new Date(end); date.setDate(date.getDate() - count + index + 1)
    const key = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
    return { date: key, count: index === count - 1 ? 8 : 0, correct: index === count - 1 ? 6 : 0 }
  })
}
function open(daily: DailyStatVO[] | null = windowDays(), date = today) {
  wrapper = mount(StudyCalendar, { attachTo: document.body, props: { daily, today: date }, global: { stubs: { RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' } } } })
  return wrapper
}
afterEach(() => { wrapper?.unmount(); wrapper = undefined })

describe('学习日历日期、数据与交互', () => {
  it('按周一开列，显示真实月份和当天详情，摘要只统计已载入数据', () => {
    const view = open()
    expect(view.get('.month-navigation span').text()).toBe('2026年10月')
    expect(view.findAll('.month-grid button')).toHaveLength(35)
    expect(view.findAll('.month-grid button')[0]!.attributes('data-date')).toBe('2026-09-28')
    expect(view.get('[data-date="2026-10-31"]').attributes('aria-current')).toBe('date')
    expect(view.get('.selected-count').text()).toBe('8 题')
    expect(view.get('.day-statistics dl').text()).toContain('75%')
    expect(view.get('.calendar-summary').text()).toContain('学习 1 天')
    expect(view.get('.calendar-summary').text()).toContain('答题 8 题')
    expect(view.get('.calendar-range').text()).toBe('10.02—10.31统计')
    expect(view.get('.calendar-continue').attributes('href')).toBe('/subjects')
  })
  it('未知日期和未来日期禁用，不将缺失数据冒充零题', () => {
    const view = open()
    expect(view.get('[data-date="2026-10-01"]').attributes('disabled')).toBeDefined()
    expect(view.get('[data-date="2026-10-01"]').attributes('aria-label')).toContain('未提供统计')
    expect(view.get('[data-date="2026-10-01"]').attributes('aria-label')).not.toContain('答题0题')
    expect(view.get('[data-date="2026-11-01"]').attributes('aria-label')).toContain('未来日期')
    expect(view.get('[aria-label="上个月"]').attributes('disabled')).toBeDefined()
    expect(view.get('[aria-label="下个月"]').attributes('disabled')).toBeDefined()
  })
  it('已知零值日期可选择，正确率用破折号表达', async () => {
    const view = open()
    await view.get('[data-date="2026-10-20"]').trigger('click')
    expect(view.get('.selected-date h3').text()).toBe('10月20日 周二')
    expect(view.get('.selected-count').text()).toBe('0 题')
    expect(view.get('.day-statistics dl').text()).toContain('—')
    expect(view.find('.today-badge').exists()).toBe(false)
    expect(view.get('[data-date="2026-10-31"]').attributes('aria-current')).toBe('date')
  })
  it('只在实际有数据的月份间导航，跨月同步详情与摘要', async () => {
    const view = open(windowDays(new Date(2026, 9, 15, 12)))
    await view.get('[aria-label="上个月"]').trigger('click')
    expect(view.get('.month-navigation span').text()).toBe('2026年9月')
    expect(view.get('.selected-date h3').text()).toBe('9月30日 周三')
    expect(view.get('.calendar-range').text()).toBe('09.16—09.30统计')
    expect(view.get('[aria-label="上个月"]').attributes('disabled')).toBeDefined()
    await view.get('[aria-label="下个月"]').trigger('click')
    expect(view.get('.selected-date h3').text()).toBe('10月15日 周四')
  })
  it('月历支持方向键、周首尾键与单一Tab入口，焦点移动保留已选日期', async () => {
    const view = open(), day = view.get('[data-date="2026-10-31"]')
    ;(day.element as HTMLButtonElement).focus()
    await day.trigger('keydown', { key: 'ArrowLeft' }); await nextTick()
    expect(document.activeElement?.getAttribute('data-date')).toBe('2026-10-30')
    expect(view.get('.selected-count').text()).toBe('8 题')
    await view.get('[data-date="2026-10-30"]').trigger('keydown', { key: 'Home' }); await nextTick()
    expect(document.activeElement?.getAttribute('data-date')).toBe('2026-10-26')
    expect(view.findAll('.month-grid button[tabindex="0"]')).toHaveLength(1)
  })
  it('热力图仅使用真实数据范围，保留选中日期与键盘方向', async () => {
    const view = open()
    await view.get('[data-date="2026-10-20"]').trigger('click')
    await view.findAll('.calendar-modes button')[1]!.trigger('click')
    expect(view.get('.heat-period').text()).toBe('近12个月')
    expect(view.findAll('.heat-months span')).toHaveLength(12)
    expect(view.findAll('.heat-grid button:not(:disabled)')).toHaveLength(30)
    expect(view.get('.heat-grid [data-date="2026-10-20"]').attributes('aria-pressed')).toBe('true')
    await view.get('.heat-grid [data-date="2026-10-20"]').trigger('keydown', { key: 'ArrowRight' }); await nextTick()
    expect(document.activeElement?.getAttribute('data-date')).toBe('2026-10-27')
    await view.findAll('.calendar-modes button')[0]!.trigger('click')
    expect(view.get('.selected-date h3').text()).toBe('10月20日 周二')
  })
  it('年度图按近12个自然月横向排布，补齐周边但只开放范围内的真实数据', async () => {
    const view = open(windowDays(today,366))
    await view.findAll('.calendar-modes button')[1]!.trigger('click')
    expect(view.findAll('.heat-grid button')).toHaveLength(371)
    expect(view.findAll('.heat-grid button:not(:disabled)')).toHaveLength(365)
    expect(view.findAll('.heat-months span').map(item => item.text())).toEqual(['11月','12月','1月','2月','3月','4月','5月','6月','7月','8月','9月','10月'])
    expect(view.get('.heat-grid [data-date="2025-10-31"]').attributes('disabled')).toBeDefined()
    expect(view.get('.heat-grid [data-date="2025-10-31"]').attributes('aria-hidden')).toBe('true')
    expect(view.get('.heat-grid [data-date="2025-11-01"]').attributes('disabled')).toBeUndefined()
    expect(view.get('.heat-grid [data-date="2026-10-31"]').text()).toBe('')
    expect(view.get('.calendar-range').text()).toBe('2025.11.01—2026.10.31统计')
    expect(view.get('.calendar-content').classes()).toContain('is-heat')
    expect(view.find('.month-navigation').exists()).toBe(false)
  })
  it('年度旧日期可通过键盘选择，切回月历仍定位到该日期', async () => {
    const view = open(windowDays(today,366))
    await view.findAll('.calendar-modes button')[1]!.trigger('click')
    await view.get('.heat-grid [data-date="2025-11-20"]').trigger('click')
    expect(view.get('.selected-date h3').text()).toBe('11月20日 周四')
    await view.get('.heat-grid [data-date="2025-11-20"]').trigger('keydown',{key:'ArrowRight'});await nextTick()
    expect(document.activeElement?.getAttribute('data-date')).toBe('2025-11-27')
    await view.findAll('.calendar-modes button')[0]!.trigger('click')
    expect(view.get('.month-navigation span').text()).toBe('2025年11月')
    expect(view.get('[data-date="2025-11-20"]').attributes('aria-pressed')).toBe('true')
  })
  it('年度范围保留闰日，首尾月不足一周时月份标签也在合法列内', async () => {
    const leapToday=new Date(2024,2,1,12),view=open(windowDays(leapToday,366),leapToday)
    await view.findAll('.calendar-modes button')[1]!.trigger('click')
    expect(view.get('.heat-grid [data-date="2024-02-29"]').attributes('disabled')).toBeUndefined()
    expect(view.findAll('.heat-months span')).toHaveLength(12)
    expect(view.get('.heat-period').text()).toBe('近12个月')
    const end=view.findAll('.heat-months span').at(-1)!
    const [first,last]=end.attributes('style')!.match(/grid-column: (\d+) \/ (\d+)/)!.slice(1).map(Number)
    expect(last!).toBeGreaterThan(first!)
  })
  it('闰年29日、六行月份与跨年窗口按本地日期生成', async () => {
    const view = open(windowDays(new Date(2024, 1, 29, 12)), new Date(2024, 1, 29, 12))
    expect(view.get('[data-date="2024-02-29"]').text()).toContain('29')
    await view.setProps({ daily: windowDays(new Date(2026, 7, 31, 12)), today: new Date(2026, 7, 31, 12) })
    expect(view.findAll('.month-grid button')).toHaveLength(42)
    await view.setProps({ daily: windowDays(new Date(2027, 0, 5, 12)), today: new Date(2027, 0, 5, 12) })
    await view.get('[aria-label="上个月"]').trigger('click')
    expect(view.get('.month-navigation span').text()).toBe('2026年12月')
  })
  it('统计更新后移除过期选择，加载失败与空数据有明确状态', async () => {
    const view = open()
    await view.setProps({ daily: [{ date:'2026-10-30',count:3,correct:1 }] })
    expect(view.get('.selected-date h3').text()).toBe('10月30日 周五')
    expect(view.get('.day-statistics dl').text()).toContain('33.3%')
    await view.setProps({ daily: null })
    expect(view.get('[role="status"]').text()).toContain('加载失败')
    expect(view.find('.selected-count').exists()).toBe(false)
    await view.setProps({ daily: [] })
    expect(view.get('[role="status"]').text()).toContain('暂无每日统计')
  })

  it('将讲义阅读纳入活跃天数、月历标记、日详情与摘要统计', async () => {
    const days = windowDays().map((item) =>
      item.date === '2026-10-20' ? { ...item, count: 0, correct: 0, resourceCount: 2 } : item,
    )
    const view = open(days)
    expect(view.get('.calendar-summary').text()).toContain('学习 2 天')
    expect(view.get('.calendar-summary').text()).toContain('讲义 2 份')
    expect(view.get('[data-date="2026-10-20"]').classes()).toContain('has-activity')
    expect(view.get('[data-date="2026-10-20"]').text()).toContain('2讲')
    await view.get('[data-date="2026-10-20"]').trigger('click')
    expect(view.get('.selected-count').text()).toBe('2 份')
    expect(view.get('.detail-label').text()).toBe('当日讲义')
    expect(view.get('.day-statistics dl').text()).toContain('2 份')
  })
})
