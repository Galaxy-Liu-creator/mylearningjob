import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, disposePinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus, { ElMessage } from 'element-plus'
import { renderReaderMarkdownWithOutline } from '@/utils/readerMarkdown'
import ResourceDetailView from '@/views/resource/ResourceDetailView.vue'
import ImportUploadView from '@/views/import/ImportUploadView.vue'
import { getResourceDetail, type ResourceVO } from '@/api/resource'
import * as importUploadsApi from '@/api/importUploads'
import * as subjectApi from '@/api/subject'
import * as questionApi from '@/api/question'
import { useUserStore } from '@/stores/user'

vi.mock('vue-router', () => ({
  RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' },
  useRoute: () => ({ params: { subjectId: '5', resourceId: '18' }, query: { importType: 'LEARNING_RESOURCE' } }),
  useRouter: () => ({ push: vi.fn() }),
}))

vi.mock('@/api/resource', () => ({
  getResourceDetail: vi.fn(),
  updateResource: vi.fn(),
  downloadResourceSource: vi.fn(),
  recordResourceRead: vi.fn().mockResolvedValue(null),
  recordResourceReadKeepalive: vi.fn(),
}))

vi.mock('@/api/importUploads', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/importUploads')>()
  return {
    ...actual,
    startImportUpload: vi.fn(),
    sendImportUpload: vi.fn(),
    reportInterruptedUpload: vi.fn(),
    retryImportUpload: vi.fn(),
    deleteImportUpload: vi.fn(),
    getUploadHistory: vi.fn().mockResolvedValue({ records: [], total: 0, page: 1, size: 10 }),
  }
})

vi.mock('@/api/subject', () => ({
  getSubjects: vi.fn().mockResolvedValue([
    {
      id: 5, name: '操作系统', sort: 0, status: 1,
      questionCount: 0, questionSetCount: 0, resourceCount: 5,
      createdAt: '2026-11-20 00:00:00', updatedAt: '2026-11-20 00:00:00',
    },
  ]),
}))

vi.mock('@/api/question', () => ({
  getCategories: vi.fn().mockResolvedValue([]),
}))

vi.mock('element-plus', async (importOriginal) => {
  const actual = await importOriginal<typeof import('element-plus')>()
  return {
    ...actual,
    ElMessage: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
    ElMessageBox: { confirm: vi.fn().mockResolvedValue(undefined) },
  }
})

function markdownResource(overrides: Partial<ResourceVO> = {}): ResourceVO {
  return {
    id: 18,
    subjectId: 5,
    title: '第四章 内存管理',
    summary: undefined,
    sourceStoredFileId: 90,
    canEdit: true,
    canDownloadSource: true,
    status: 'PUBLISHED',
    rawMarkdown: true,
    blocks: [
      {
        id: 201,
        resourceId: 18,
        sort: 0,
        title: '4.1 内存管理基础',
        contentMarkdown: [
          '核心目标：',
          '- **地址重定位**：逻辑地址映射到物理地址',
          '- **内存保护**：防止越界访问',
          '- **内存共享**：多个进程共享只读代码段',
          '- **内存扩充**：借助虚拟存储突破容量限制',
          '',
          '### 逻辑地址与物理地址',
          'CPU 生成逻辑地址，MMU 转换为物理地址。',
          '',
          '#### 静态与动态重定位',
          '详见 [OSDev Wiki](https://wiki.osdev.org/Paging) 与 [非法脚本](javascript:alert(1))。',
        ].join('\n'),
        keyPoints: [],
        examples: [],
      },
      {
        id: 202,
        resourceId: 18,
        sort: 1,
        title: '4.2 分页存储管理',
        contentMarkdown: [
          '| 概念 | 说明 |',
          '| --- | --- |',
          '| 页面 | 逻辑地址空间等分块 |',
          '| 页框 | 物理内存等分块 |',
          '',
          '### 页表结构',
          '```c',
          'struct PTE { int frame; int valid; };',
          '```',
        ].join('\n'),
        keyPoints: [],
        examples: [],
      },
    ],
    createdAt: '2026-11-25T09:00:00',
    updatedAt: '2026-11-25T09:00:00',
    ...overrides,
  }
}

describe('Markdown 讲义原文直通与右侧目录导航', () => {
  let pinia: ReturnType<typeof createPinia>

  beforeEach(() => {
    vi.clearAllMocks()
    pinia = createPinia()
    setActivePinia(pinia)
    const userStore = useUserStore()
    userStore.userInfo = {
      id: 1, username: 'admin', nickname: '系统管理员', role: 'ROLE_ADMIN',
      email: null, avatar: null, phone: null, emailVerified: false, phoneVerified: false, bio: null,
      mustChangePassword: false, createdAt: '2026-11-01 00:00:00',
    }
  })

  afterEach(() => {
    disposePinia(pinia)
  })

  it('rawMarkdown 渲染保留原始列表、多级标题层级、安全外链与子标题大纲，并阻断 XSS', () => {
    const md = [
      '## 节内二级标题',
      '- **并发**：多个事件宏观同时发生',
      '- **共享**：资源供并发进程共同使用',
      '- **虚拟**：一变多',
      '- **异步**：推进速度不可预知',
      '',
      '### 节内三级标题',
      '访问 [MDN](https://developer.mozilla.org) 或 [危险链接](javascript:alert(1))',
      '<script>evil()</script><img src=x onerror=alert(1)>',
    ].join('\n')

    const { html, subheadings } = renderReaderMarkdownWithOutline(md, {
      rawMarkdown: true,
      headingIdPrefix: 'md-b-1-h',
    })

    const container = document.createElement('div')
    container.innerHTML = html

    // 原样保留 ul，绝不自动转换成 kv 表格
    expect(container.querySelector('ul')).not.toBeNull()
    expect(container.querySelector('.reader-kv-table')).toBeNull()

    // 标题层级按统一偏移量映射到 h3 / h4，保持两级区分
    expect(subheadings).toEqual([
      { id: 'md-b-1-h-0', text: '节内二级标题', level: 3 },
      { id: 'md-b-1-h-1', text: '节内三级标题', level: 4 },
    ])
    expect(container.querySelector('#md-b-1-h-0')?.tagName).toBe('H3')
    expect(container.querySelector('#md-b-1-h-1')?.tagName).toBe('H4')

    // 仅放行 https 链接并带安全 rel，剥离 javascript: 链接与危险标签
    const links = Array.from(container.querySelectorAll('a'))
    expect(links).toHaveLength(1)
    expect(links[0].getAttribute('href')).toBe('https://developer.mozilla.org')
    expect(links[0].getAttribute('rel')).toContain('noopener')
    expect(container.textContent).toContain('危险链接')
    expect(container.querySelector('script')).toBeNull()
    expect(container.querySelector('img')).toBeNull()
  })

  it('阅读台对 Markdown 原文讲义原样展示、隐藏无关键点开关并保留右侧嵌套目录导航', async () => {
    vi.mocked(getResourceDetail).mockResolvedValue(markdownResource())
    const wrapper = mount(ResourceDetailView, {
      attachTo: document.body,
      global: { plugins: [ElementPlus], stubs: { teleport: true } },
    })
    await flushPromises()

    // 顶部显示 Markdown 原文标记且不显示「只看关键点」按钮（避免点成空白）
    expect(wrapper.find('.reader-meta-tag').text()).toBe('Markdown 原文')
    const buttonTexts = wrapper.findAll('button').map((b) => b.text().trim())
    expect(buttonTexts).not.toContain('只看关键点')

    // 原样保留无序列表，仅原生 Markdown 表格渲染为表格
    expect(wrapper.findAll('.reader-markdown ul').length).toBe(1)
    expect(wrapper.find('.reader-kv-table').exists()).toBe(false)
    expect(wrapper.findAll('.reader-markdown table.reader-md-table').length).toBe(1)

    // 右侧常驻目录同时呈现顶级章节与节内嵌套子标题
    expect(wrapper.find('.reader-toc').exists()).toBe(true)
    const chapterLinks = wrapper.findAll('.reader-toc-link').map((el) => el.text().trim())
    expect(chapterLinks).toEqual(['01 4.1 内存管理基础', '02 4.2 分页存储管理'])

    const subLinks = wrapper.findAll('.reader-toc-sublink')
    expect(subLinks.map((el) => el.text().trim())).toEqual([
      '逻辑地址与物理地址',
      '静态与动态重定位',
      '页表结构',
    ])
    expect(subLinks[1].classes()).toContain('is-depth-4')

    // 收起全部后点击右侧子标题，自动展开所属章节并滚动到对应标题元素
    const toggleAllBtn = wrapper.findAll('button').find((b) => b.text().trim() === '全部收起')!
    await toggleAllBtn.trigger('click')
    expect(wrapper.findAll('.reader-section.is-collapsed')).toHaveLength(2)

    const targetEl = document.getElementById('md-b-202-h-0')
    expect(targetEl).not.toBeNull()
    const scrollSpy = vi.fn()
    targetEl!.scrollIntoView = scrollSpy

    await subLinks[2].trigger('click')
    await flushPromises()
    expect(wrapper.findAll('.reader-section.is-collapsed')).toHaveLength(1)
    expect(scrollSpy).toHaveBeenCalledTimes(1)
    expect(subLinks[2].classes()).toContain('is-active')

    wrapper.unmount()
  })

  it('上传页在学习资源模式下支持选择 .md 讲义，切回题库时清空并提示', async () => {
    const wrapper = mount(ImportUploadView, {
      global: { plugins: [pinia, ElementPlus] },
    })
    await flushPromises()

    const fileInput = wrapper.get('input[type="file"][aria-label="选择资料文件"]')
    expect(fileInput.attributes('accept')).toContain('.md')
    expect(fileInput.attributes('accept')).toContain('.markdown')
    expect(wrapper.text()).toContain('Markdown (.md)')

    // 选择 .md 文件成功并显示跳过 AI 抽取提示
    const mdFile = new File(['# 第四章\n\n## 4.1 概念\n原文'], '第四章 内存管理.md', { type: 'text/markdown' })
    Object.defineProperty(fileInput.element, 'files', { value: [mdFile], configurable: true })
    await fileInput.trigger('change')
    await flushPromises()

    expect(wrapper.text()).toContain('第四章 内存管理.md')
    expect(wrapper.text()).toContain('跳过 AI 抽取')
    expect(wrapper.text()).toContain('开始直接导入')

    // 切换回题库资料时自动清空已选 .md 并提示用户
    const qbRadio = wrapper.get('input[type="radio"][value="QUESTION_BANK"]')
    await qbRadio.setValue(true)
    await flushPromises()
    expect(ElMessage.warning).toHaveBeenCalled()
    expect(wrapper.get('input[type="file"][aria-label="选择资料文件"]').attributes('accept')).not.toContain('.md')

    // 题库模式下拒绝选择 .md
    Object.defineProperty(fileInput.element, 'files', { value: [mdFile], configurable: true })
    await fileInput.trigger('change')
    await flushPromises()
    expect(ElMessage.error).toHaveBeenCalledWith(expect.stringContaining('学习资源'))

    wrapper.unmount()
  })
})
