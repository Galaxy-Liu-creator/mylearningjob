import { afterEach, describe, expect, it } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import SetRandomPracticeModal from '@/components/SetRandomPracticeModal.vue'

const wrappers: VueWrapper[] = []
const typeCounts = [
  { type: 'SINGLE' as const, count: 5 }, { type: 'MULTIPLE' as const, count: 5 },
  { type: 'JUDGE' as const, count: 5 }, { type: 'ESSAY' as const, count: 5 },
]
async function open(overrides = {}) {
  const wrapper = mount(SetRandomPracticeModal, {
    attachTo: document.body,
    props: { open: false, set: { taskId: 8, name: '网络协议', questionCount: 20, createdAt: '' }, typeCounts, ...overrides },
    global: { stubs: { teleport: true, transition: false } },
  })
  wrappers.push(wrapper)
  await wrapper.setProps({ open: true })
  await flushPromises()
  return wrapper
}
afterEach(() => { wrappers.splice(0).forEach(wrapper => wrapper.unmount()) })

describe('随机练习配置', () => {
  it('默认精确抽取 10 题并包含全部可用题型', async () => {
    const wrapper = await open()
    await wrapper.findAll('button').find(button => button.text() === '开始练习')!.trigger('click')
    expect(wrapper.emitted('start')?.[0]).toEqual([{ count: 10, types: ['SINGLE', 'MULTIPLE', 'JUDGE', 'ESSAY'] }])
  })
  it('取消题型后按可用数量调整题量', async () => {
    const wrapper = await open()
    for (const input of wrapper.findAll('input[type="checkbox"]').slice(0, 3)) await input.setValue(false)
    expect((wrapper.get('input[type="number"]').element as HTMLInputElement).value).toBe('5')
    await wrapper.findAll('button').find(button => button.text() === '开始练习')!.trigger('click')
    expect(wrapper.emitted('start')?.[0]).toEqual([{ count: 5, types: ['ESSAY'] }])
  })
  it('未选择题型时阻止开始并给出恢复提示', async () => {
    const wrapper = await open()
    for (const input of wrapper.findAll('input[type="checkbox"]')) await input.setValue(false)
    const start = wrapper.findAll('button').find(button => button.text() === '开始练习')!
    expect(start.attributes('disabled')).toBeDefined()
    expect(wrapper.text()).toContain('请至少选择一种题型')
  })
  it('读取与启动期间锁定开始和取消操作', async () => {
    const wrapper = await open({ loading: true })
    expect(wrapper.findAll('button').find(button => button.text() === '开始练习')!.attributes('disabled')).toBeDefined()
    await wrapper.setProps({ loading: false, starting: true })
    expect(wrapper.findAll('input').every(input => input.attributes('disabled') !== undefined)).toBe(true)
    expect(wrapper.findAll('button').find(button => button.text() === '取消')!.attributes('disabled')).toBeDefined()
  })
})
