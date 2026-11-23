import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import ImportPreviewView from '@/views/import/ImportPreviewView.vue'
import { getTaskPreview, publishTask, updateTaskPreview } from '@/api/import'
import { ApiError } from '@/utils/request'

vi.mock('vue-router', () => ({
  RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' },
  useRoute: () => ({ params: { taskId: '1' } }),
  useRouter: () => ({ push: vi.fn() }),
}))

vi.mock('@/api/import', () => ({
  getTaskPreview: vi.fn(),
  publishTask: vi.fn(),
  updateTaskPreview: vi.fn(),
  approveImportReview: vi.fn(),
  rejectImportReview: vi.fn(),
  resubmitImportTask: vi.fn(),
}))

vi.mock('element-plus', async (importOriginal) => {
  const actual = await importOriginal<typeof import('element-plus')>()
  return {
    ...actual,
    ElMessage: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
    ElMessageBox: { confirm: vi.fn().mockResolvedValue(undefined) },
  }
})

const task = (overrides = {}) => ({
  id: 1,
  ownerUserId: 10,
  fileName: '测试题库.pdf',
  importType: 'QUESTION_BANK' as const,
  subjectId: 2,
  status: 'REVIEWING' as const,
  version: 5,
  canEdit: true,
  canPublish: true,
  legacyFrozen: false,
  createdAt: '2026-08-26 10:00:00',
  updatedAt: '2026-08-26 10:00:00',
  aiResult: JSON.stringify({
    subject: '测试学科',
    chapters: [{
      name: '第一章',
      knowledge_points: [],
      questions: [{
        type: 'SINGLE', content: '原题', options: [{ label: 'A', content: '选项A' }],
        answer: 'A', difficulty: 3, knowledge_points: [], analysis: '',
      }],
    }],
  }),
  ...overrides,
})

describe('导入预览即时保存', () => {
  afterEach(() => vi.clearAllMocks())

  it('按服务端 canEdit/canPublish 能力展示入口', async () => {
    vi.mocked(getTaskPreview).mockResolvedValue(task({ canEdit: false, canPublish: false }))
    const wrapper = mount(ImportPreviewView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()

    expect(wrapper.find('.questions-table').text()).toContain('原题')
    expect(wrapper.find('h1').classes()).toContain('sr-only')
    expect(wrapper.text()).not.toContain('发布到系统')
    expect(wrapper.text()).not.toContain('编辑')
    wrapper.unmount()
  })

  it.each([
    ['创建者', task({ canEdit: true, canPublish: false, legacyFrozen: false }), true, false],
    ['审核员', task({ canEdit: true, canPublish: true, legacyFrozen: false }), true, true],
    ['管理员', task({ canEdit: true, canPublish: true, legacyFrozen: false }), true, true],
    ['普通跨用户访问者', task({ canEdit: false, canPublish: false, legacyFrozen: false }), false, false],
    ['冻结历史任务', task({ canEdit: false, canPublish: false, legacyFrozen: true }), false, false],
  ])('%s 的能力组合只展示允许的编辑和发布入口', async (_role, preview, expectEdit, expectPublish) => {
    vi.mocked(getTaskPreview).mockResolvedValue(preview)
    const wrapper = mount(ImportPreviewView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()

    const buttonTexts = wrapper.findAll('button').map((button) => button.text().trim())
    expect(buttonTexts.includes('编辑')).toBe(expectEdit)
    expect(buttonTexts.some((text) => text.includes('发布到系统'))).toBe(expectPublish)
    wrapper.unmount()
  })

  it('保存题目时立即带当前 version 发送完整预览', async () => {
    const current = task()
    vi.mocked(getTaskPreview).mockResolvedValue(current)
    vi.mocked(updateTaskPreview).mockResolvedValue({ ...current, version: 6 })
    const wrapper = mount(ImportPreviewView, { attachTo: document.body, global: { plugins: [ElementPlus] } })
    await flushPromises()

    const edit = wrapper.findAll('button').find((button) => button.text().trim() === '编辑')
    expect(edit).toBeTruthy()
    await edit!.trigger('click')
    await flushPromises()
    const save = [...document.querySelectorAll('button')].find((button) => button.textContent?.includes('保存修改'))
    expect(save).toBeTruthy()
    save!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()

    expect(updateTaskPreview).toHaveBeenCalledWith(1, expect.stringContaining('原题'), 5)
    expect(publishTask).not.toHaveBeenCalled()
    wrapper.unmount()
  })

  it('遇到 409 时重新加载服务端预览并保留编辑对话框', async () => {
    vi.mocked(getTaskPreview).mockResolvedValueOnce(task()).mockResolvedValueOnce(task({ version: 6 }))
    vi.mocked(updateTaskPreview).mockRejectedValue(new ApiError(40900, '资源冲突'))
    const wrapper = mount(ImportPreviewView, { attachTo: document.body, global: { plugins: [ElementPlus] } })
    await flushPromises()

    const edit = wrapper.findAll('button').find((button) => button.text().trim() === '编辑')
    await edit!.trigger('click')
    await flushPromises()
    const save = [...document.querySelectorAll('button')].find((button) => button.textContent?.includes('保存修改'))
    save!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()

    expect(getTaskPreview).toHaveBeenCalledTimes(2)
    expect(document.body.textContent).toContain('编辑题目')
    expect(updateTaskPreview).toHaveBeenCalledTimes(1)
    wrapper.unmount()
  })

  it('损坏的预览显示错误和重试入口，并隐藏发布操作', async () => {
    vi.mocked(getTaskPreview).mockResolvedValue(task({ aiResult: '{"chapters":null}' }))
    const wrapper = mount(ImportPreviewView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()

    expect(wrapper.find('[role="alert"]').text()).toContain('预览数据格式有误')
    expect(wrapper.text()).toContain('重新加载')
    expect(wrapper.text()).not.toContain('发布到系统')
    wrapper.unmount()
  })

  it('发布只调用 publish，不补发预览 PATCH' , async () => {
    vi.mocked(getTaskPreview).mockResolvedValue(task())
    vi.mocked(publishTask).mockResolvedValue(undefined)
    const wrapper = mount(ImportPreviewView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()

    const publish = wrapper.findAll('button').find((button) => button.text().includes('发布到系统'))
    expect(publish).toBeTruthy()
    await publish!.trigger('click')
    await flushPromises()

    expect(publishTask).toHaveBeenCalledWith(1)
    expect(updateTaskPreview).not.toHaveBeenCalled()
    wrapper.unmount()
  })
})
