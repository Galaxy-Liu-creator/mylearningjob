import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import ResourceDetailView from '@/views/resource/ResourceDetailView.vue'
import { downloadResourceSource, getResourceDetail } from '@/api/resource'
import { saveBlobResponse } from '@/utils/request'
import type { AxiosResponse } from 'axios'

vi.mock('vue-router', () => ({
  RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' },
  useRoute: () => ({ params: { resourceId: '1', subjectId: '2' } }),
  useRouter: () => ({ back: vi.fn() }),
}))

vi.mock('@/api/resource', () => ({
  downloadResourceSource: vi.fn(),
  getResourceDetail: vi.fn(),
  updateResource: vi.fn(),
}))

vi.mock('@/utils/request', () => ({
  saveBlobResponse: vi.fn(),
}))

vi.mock('element-plus', async (importOriginal) => {
  const actual = await importOriginal<typeof import('element-plus')>()
  return {
    ...actual,
    ElMessage: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
  }
})

const resource = (overrides = {}) => ({
  id: 1,
  subjectId: 2,
  title: '高等数学第一章',
  summary: '极限与连续',
  sourceStoredFileId: 88,
  canEdit: false,
  canDownloadSource: false,
  status: '已发布',
  blocks: [],
  createdAt: '2026-08-26 10:00:00',
  updatedAt: '2026-08-26 10:00:00',
  ...overrides,
})

describe('资源详情权限可见性', () => {
  afterEach(() => vi.clearAllMocks())

  it('按服务端能力分别显示编辑和原文件下载入口', async () => {
    vi.mocked(getResourceDetail).mockResolvedValue(resource({
      canEdit: true,
      canDownloadSource: true,
      sourceStoredFileId: 88,
    }))
    const wrapper = mount(ResourceDetailView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()

    const buttonTexts = wrapper.findAll('button').map((button) => button.text().trim())
    expect(buttonTexts).toContain('编辑信息')
    expect(buttonTexts).toContain('下载原文件')
    wrapper.unmount()
  })

  it('不向无源文件下载能力的用户显示源文件入口', async () => {
    vi.mocked(getResourceDetail).mockResolvedValue(resource({
      canEdit: true,
      canDownloadSource: false,
      sourceStoredFileId: undefined,
    }))
    const wrapper = mount(ResourceDetailView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()

    const buttonTexts = wrapper.findAll('button').map((button) => button.text().trim())
    expect(buttonTexts).toContain('编辑信息')
    expect(buttonTexts).not.toContain('下载原文件')
    wrapper.unmount()
  })

  it('未获授权的详情不展示编辑或下载入口', async () => {
    vi.mocked(getResourceDetail).mockResolvedValue(resource({
      canEdit: false,
      canDownloadSource: false,
      sourceStoredFileId: undefined,
    }))
    const wrapper = mount(ResourceDetailView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()

    const buttonTexts = wrapper.findAll('button').map((button) => button.text().trim())
    expect(buttonTexts).not.toContain('编辑信息')
    expect(buttonTexts).not.toContain('下载原文件')
    wrapper.unmount()
  })

  it('下载按钮只传递服务端给出的受控 storedFileId', async () => {
    vi.mocked(getResourceDetail).mockResolvedValue(resource({
      canDownloadSource: true,
      sourceStoredFileId: 88,
    }))
    const response = {
      data: new Blob(['source']),
      headers: {},
    } as unknown as AxiosResponse<Blob>
    vi.mocked(downloadResourceSource).mockResolvedValue(response)
    const wrapper = mount(ResourceDetailView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()

    const downloadButton = wrapper.findAll('button').find((button) => button.text().trim() === '下载原文件')
    expect(downloadButton).toBeTruthy()
    await downloadButton!.trigger('click')
    await flushPromises()

    expect(downloadResourceSource).toHaveBeenCalledWith(88)
    expect(saveBlobResponse).toHaveBeenCalledWith(response, '高等数学第一章.bin')
    wrapper.unmount()
  })
})
