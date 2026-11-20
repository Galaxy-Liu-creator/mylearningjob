import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import PreferenceSettings from '@/views/settings/PreferenceSettings.vue'
import { usePreferenceStore } from '@/stores/preference'

const mocks = vi.hoisted(() => ({
  getWrongQuestions: vi.fn(),
  getRecords: vi.fn(),
  downloadCsv: vi.fn(),
  info: vi.fn(),
  success: vi.fn(),
}))

vi.mock('@/api/study', () => ({
  getWrongQuestions: mocks.getWrongQuestions,
  getRecords: mocks.getRecords,
}))

vi.mock('@/utils/csv', () => ({
  downloadCsv: mocks.downloadCsv,
}))

vi.mock('element-plus', () => ({
  ElMessage: {
    info: mocks.info,
    success: mocks.success,
  },
}))

let wrapper: VueWrapper

function mountPreference() {
  const pinia = createPinia()
  setActivePinia(pinia)
  const store = usePreferenceStore()
  store.apply()
  wrapper = mount(PreferenceSettings, {
    attachTo: document.body,
    global: { plugins: [pinia] },
  })
  return store
}

beforeEach(() => {
  vi.clearAllMocks()
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    value: vi.fn().mockImplementation((query: string) => ({
      matches: false,
      media: query,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    })),
  })
})

afterEach(() => {
  wrapper?.unmount()
  localStorage.clear()
  document.documentElement.classList.remove('dark')
  document.documentElement.style.removeProperty('--ea-zoom')
})

describe('偏好设置（Scheme B 单栏精简版）', () => {
  it('不显示多余的可见页面标题，仅保留无障碍 h1 地标', () => {
    mountPreference()
    const h1 = wrapper.get('h1')
    expect(h1.text()).toBe('偏好设置')
    expect(h1.classes()).toContain('visually-hidden')
    expect(wrapper.find('h2').text()).toBe('外观与显示')
  })

  it('主题、字号与练习偏好即时生效并同步联动状态', async () => {
    const store = mountPreference()

    await wrapper.get('input[name="theme"][value="dark"]').setValue()
    expect(store.theme).toBe('dark')
    expect(document.documentElement.classList.contains('dark')).toBe(true)

    await wrapper.get('input[name="font-scale"][value="xl"]').setValue()
    expect(wrapper.get('output.scale-value').text()).toBe('特大 · 120%')
    expect(document.documentElement.style.getPropertyValue('--ea-zoom')).toBe('1.2')

    await wrapper.get('input[name="practice-count"][value="30"]').setValue()
    await wrapper.get('input[name="daily-goal"][value="50"]').setValue()
    expect(wrapper.text()).toContain('按当前默认 30 题，每天约完成 2 组即可达标')

    const toggle = wrapper.get('button[role="switch"][aria-label="答对自动跳题"]')
    expect(toggle.attributes('aria-checked')).toBe('false')
    await toggle.trigger('click')
    expect(toggle.attributes('aria-checked')).toBe('true')
    expect(wrapper.text()).toContain('已开启，答对后立即跳转下一题')
  })

  it('错题本导出失败时给出明确错误与重试按钮，恢复后可成功导出', async () => {
    mountPreference()
    mocks.getWrongQuestions.mockRejectedValueOnce(new Error('network error'))

    await wrapper.get('[data-testid="export-wrong"]').trigger('click')
    await flushPromises()

    expect(wrapper.get('[role="alert"]').text()).toContain('错题本导出失败，请重试。')
    expect(wrapper.get('[data-testid="export-wrong"]').text()).toContain('重试导出错题本')

    mocks.getWrongQuestions.mockResolvedValueOnce({
      total: 1,
      records: [
        {
          content: '测试题目',
          type: 'SINGLE',
          categoryName: '密码学',
          wrongCount: 2,
          lastWrongAt: '2026-11-20 12:00:00',
          resolved: 0,
        },
      ],
    })
    await wrapper.get('[data-testid="export-wrong"]').trigger('click')
    await flushPromises()

    expect(mocks.downloadCsv).toHaveBeenCalledOnce()
    expect(mocks.success).toHaveBeenCalledWith('已导出 1 条错题')
    expect(wrapper.find('[role="alert"]').exists()).toBe(false)
  })
})
