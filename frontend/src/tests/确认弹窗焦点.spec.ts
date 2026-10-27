import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { nextTick } from 'vue'
import ConfirmModal from '@/components/ConfirmModal.vue'

describe('确认弹窗键盘与滚动恢复', () => {
  let wrapper: VueWrapper
  let trigger: HTMLButtonElement
  let host: HTMLDivElement

  beforeEach(() => {
    trigger = document.createElement('button')
    trigger.textContent = '打开确认'
    document.body.append(trigger)
    host = document.createElement('div')
    document.body.append(host)
    document.body.style.overflow = 'auto'
    wrapper = mount(ConfirmModal, {
      attachTo: host,
      props: { open: false, title: '确认交卷？' },
    })
    trigger.focus()
  })

  afterEach(() => {
    wrapper.unmount()
    trigger.remove()
    host.remove()
    document.body.style.overflow = ''
  })

  async function open() {
    await wrapper.setProps({ open: true })
    await nextTick()
    return document.querySelector<HTMLElement>('[role="dialog"]')!
  }

  it('打开时将焦点移入具名弹窗并锁定背景滚动', async () => {
    const dialog = await open()
    expect(document.activeElement).toBe(dialog)
    expect(document.getElementById(dialog.getAttribute('aria-labelledby')!)?.textContent).toBe('确认交卷？')
    expect(document.body.style.overflow).toBe('hidden')
  })

  it('正向和反向 Tab 在操作按钮之间循环', async () => {
    const dialog = await open()
    const buttons = dialog.querySelectorAll('button')
    dialog.dispatchEvent(new KeyboardEvent('keydown', { key: 'Tab', shiftKey: true, bubbles: true, cancelable: true }))
    expect(document.activeElement).toBe(buttons[buttons.length - 1])
    dialog.dispatchEvent(new KeyboardEvent('keydown', { key: 'Tab', bubbles: true, cancelable: true }))
    expect(document.activeElement).toBe(buttons[0])
    dialog.dispatchEvent(new KeyboardEvent('keydown', { key: 'Tab', shiftKey: true, bubbles: true, cancelable: true }))
    expect(document.activeElement).toBe(buttons[buttons.length - 1])
  })

  it('处理中禁止 Escape 和遮罩取消，空闲时允许 Escape', async () => {
    const dialog = await open()
    await wrapper.setProps({ loading: true })
    dialog.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    dialog.click()
    expect(wrapper.emitted('cancel')).toBeUndefined()
    expect(dialog.querySelector<HTMLButtonElement>('.is-cancel')?.disabled).toBe(true)
    await wrapper.setProps({ loading: false })
    dialog.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    expect(wrapper.emitted('cancel')).toHaveLength(1)
  })

  it('关闭后恢复触发按钮焦点与原有滚动设置', async () => {
    await open()
    await wrapper.setProps({ open: false })
    expect(document.activeElement).toBe(trigger)
    expect(document.body.style.overflow).toBe('auto')
  })

  it('打开期间卸载也释放滚动锁和焦点', async () => {
    await open()
    wrapper.unmount()
    expect(document.body.style.overflow).toBe('auto')
    expect(document.activeElement).toBe(trigger)
  })
})
