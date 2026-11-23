import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import ResourceDetailView from '@/views/resource/ResourceDetailView.vue'
import { downloadResourceSource, getResourceDetail, recordResourceRead } from '@/api/resource'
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
  recordResourceRead: vi.fn().mockResolvedValue(null),
  recordResourceReadKeepalive: vi.fn(),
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

  it('渲染精排长卷、右侧目录、只看关键点与安全富文本分段（防 HTML 注入）', async () => {
    vi.mocked(getResourceDetail).mockResolvedValue(resource({
      title: '第一章 操作系统概述',
      summary: '系统概述摘要',
      blocks: [
        {
          id: 11,
          resourceId: 1,
          sort: 1,
          title: '操作系统的基本概念',
          summary: '提供用户与硬件接口',
          keyPoints: ['核心职责：管理 CPU 与内存资源', '使用 `fseek()` 和 **文件指针** 定位', '防止注入：<script>alert(1)</script>'],
          examples: ['C 语言中 fopen() 通过 syscall 访问文件'],
          pageRange: '1-15',
        },
        {
          id: 12,
          resourceId: 1,
          sort: 2,
          title: '系统引导流程',
          summary: '启动内核并初始化环境',
          keyPoints: ['BIOS 或 UEFI 加载 GRUB 引导程序'],
          examples: [],
          pageRange: '16-20',
        },
      ],
    }))
    const wrapper = mount(ResourceDetailView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()

    expect(wrapper.findAll('.reader-section')).toHaveLength(2)
    expect(wrapper.findAll('.reader-toc-link')).toHaveLength(2)
    expect(wrapper.find('.reader-lead-term').text()).toBe('核心职责：')
    expect(wrapper.findAll('.reader-inline-code').map((el) => el.text())).toContain('fopen()')
    expect(wrapper.findAll('.reader-inline-code').map((el) => el.text())).toContain('GRUB')
    expect(wrapper.findAll('.reader-inline-code').map((el) => el.text())).toContain('fseek()')
    expect(wrapper.findAll('.reader-lead-term').map((el) => el.text())).toContain('文件指针')
    expect(wrapper.text()).not.toContain('`fseek()`')
    expect(wrapper.text()).not.toContain('**文件指针**')
    expect(wrapper.find('script').exists()).toBe(false)
    expect(wrapper.text()).toContain('<script>alert(1)</script>')
    expect(wrapper.get('.reader-toc-ai').attributes('href')).toBe('/subjects/2/assistant')

    // 只看关键点切换
    const kpBtn = wrapper.findAll('button').find((b) => b.text().trim() === '只看关键点')!
    await kpBtn.trigger('click')
    expect(wrapper.get('.reader-sheet').classes()).toContain('is-kp-only')
    expect(kpBtn.attributes('aria-pressed')).toBe('true')

    // 目录关键词筛选并保持原章节序号
    await wrapper.get('input[aria-label="筛选知识板块"]').setValue('GRUB')
    expect(wrapper.findAll('.reader-section')).toHaveLength(1)
    expect(wrapper.get('.reader-sec-num').text()).toBe('02')

    // 全部收起后点击目录项自动展开该板块
    await wrapper.get('input[aria-label="筛选知识板块"]').setValue('')
    const toggleAllBtn = wrapper.findAll('button').find((b) => b.text().trim() === '全部收起')!
    await toggleAllBtn.trigger('click')
    expect(wrapper.findAll('.reader-section.is-collapsed')).toHaveLength(2)
    await wrapper.findAll('.reader-toc-link')[1].trigger('click')
    expect(wrapper.findAll('.reader-section.is-collapsed')).toHaveLength(1)
    wrapper.unmount()
  })

  it('渲染富内容精讲 Markdown、可展开典型例题、受控配图画廊并过滤不安全标签', async () => {
    vi.mocked(getResourceDetail).mockResolvedValue(resource({
      title: '第二章 进程管理',
      blocks: [
        {
          id: 21,
          resourceId: 1,
          sort: 1,
          title: '进程状态转换',
          summary: '三态与五态模型概述',
          contentMarkdown: '### 状态对比\n\n| 状态 | 说明 |\n| --- | --- |\n| 运行 | 占用 CPU |\n\n<img src=x onerror=alert(1)><script>evil()</script>',
          keyPoints: ['单核同一时刻最多 1 个进程处于运行态'],
          examples: ['磁盘 I/O 请求导致运行态转入阻塞态'],
          workedExamples: [
            {
              title: '例 2.1 状态分析',
              prompt: '系统有 4 个进程，单核 CPU，最多几个处于就绪态？',
              solution: '运行态最少 0 个，最多 4 个均在就绪队列等待。',
              answer: '4 个',
            },
          ],
          images: [
            {
              storedFileId: 501,
              url: '/api/files/501/download?inline=true',
              caption: '进程五态转换示意图',
              pageNo: 12,
              width: 800,
              height: 500,
            },
          ],
          pageRange: '10-14',
        },
      ],
    }))

    const wrapper = mount(ResourceDetailView, {
      global: {
        plugins: [ElementPlus],
        stubs: {
          teleport: true,
          AuthenticatedImage: { props: ['src', 'alt'], template: '<img class="stub-auth-img" :data-src="src" :alt="alt" />' },
        },
      },
    })
    await flushPromises()

    // 标题栏显示真实例题与配图计数
    expect(wrapper.text()).toContain('1 道例题')
    expect(wrapper.text()).toContain('1 张配图')

    // Markdown 表格正常渲染，注入的 script 与 raw img 被 DOMPurify 清除
    expect(wrapper.find('.reader-markdown table').exists()).toBe(true)
    expect(wrapper.find('.reader-markdown script').exists()).toBe(false)
    expect(wrapper.find('.reader-markdown img').exists()).toBe(false)

    // 受控配图走 AuthenticatedImage 与 /api/files/{id}/download?inline=true
    const figImg = wrapper.get('.reader-figure .stub-auth-img')
    expect(figImg.attributes('data-src')).toBe('/api/files/501/download?inline=true')
    expect(wrapper.get('.reader-figcaption').text()).toContain('进程五态转换示意图')

    // 点击配图打开大图预览并可关闭
    await wrapper.get('.reader-figure-trigger').trigger('click')
    expect(wrapper.find('.reader-lightbox').exists()).toBe(true)
    await wrapper.get('.reader-lightbox-close').trigger('click')
    expect(wrapper.find('.reader-lightbox').exists()).toBe(false)

    // 典型例题默认折叠解析，点击后展开解析与结论
    expect(wrapper.find('.reader-worked-solution').exists()).toBe(false)
    await wrapper.get('.reader-worked-toggle').trigger('click')
    expect(wrapper.get('.reader-worked-solution').text()).toContain('4 个')

    // 目录搜索支持命中例题或图注
    await wrapper.get('input[aria-label="筛选知识板块"]').setValue('五态转换示意图')
    expect(wrapper.findAll('.reader-section')).toHaveLength(1)
    wrapper.unmount()
  })

  it('自动将键值对列表与大篇幅列举框成边框表格，并保留普通步骤/嵌套列表及防 XSS', async () => {
    vi.mocked(getResourceDetail).mockResolvedValue(resource({
      title: '第一章 操作系统概述',
      blocks: [
        {
          id: 31,
          resourceId: 1,
          sort: 1,
          title: '课程考核与操作系统产品概览',
          summary: '课程考核比例与主流操作系统列表',
          contentMarkdown: [
            '## 考核方式',
            '- **平时成绩**：10%',
            '- **作业成绩**：10%',
            '- **测试**：20%',
            '- **期末考试**：60%',
            '',
            '## 操作系统产品',
            '1. OS/360（IBM为系列机360配备的操作系统）',
            '2. CTSS（Compatible Time Sharing System）',
            '3. MULTICS（MULTiplexed Information and Computer Service）',
            '4. UNIX（BSD, Solaris, SVR4, AIX, HPUX）',
            '5. Linux',
            '6. CP/M',
            '7. 鸿蒙<script>alert(1)</script><img src=x onerror=alert(2)>',
            '',
            '## 读取过程',
            '1. 用户程序调用 `fopen()` 库函数。',
            '2. 库函数通过系统调用进入内核。',
            '3. 文件系统完成地址转换。',
            '4. 驱动程序发出 I/O 请求。',
            '',
            '## 批处理分类',
            '- 单道批处理：',
            '  - 联机批处理',
            '  - 脱机批处理',
            '- 多道批处理',
            '- 分时系统',
            '- 实时系统',
            '- 分布式系统',
            '',
            '[文档图片 IMG_13 | 第42页 | 240x333]',
          ].join('\n'),
          keyPoints: ['操作系统负责管理软硬件资源'],
          examples: [],
          pageRange: '1-7',
        },
      ],
    }))

    const wrapper = mount(ResourceDetailView, {
      global: { plugins: [ElementPlus], stubs: { teleport: true } },
    })
    await flushPromises()

    const md = wrapper.get('.reader-markdown')

    // ## 子标题被保留并归并为 h3（而非被白名单剥离）
    const h3Texts = md.findAll('h3').map((el) => el.text().trim())
    expect(h3Texts).toEqual(['考核方式', '操作系统产品', '读取过程', '批处理分类'])

    // 4 条考核方式键值对 -> .reader-kv-table（4 行，左右键/值分栏）
    const kvTable = md.get('table.reader-kv-table')
    expect(kvTable.findAll('tbody tr')).toHaveLength(4)
    expect(kvTable.findAll('.reader-kv-key').map((el) => el.text().trim())).toEqual([
      '平时成绩',
      '作业成绩',
      '测试',
      '期末考试',
    ])
    expect(kvTable.findAll('.reader-kv-val').map((el) => el.text().trim())).toEqual([
      '10%',
      '10%',
      '20%',
      '60%',
    ])

    // 7 条操作系统产品长列举 -> 双列 .reader-enum-table（4 行，7 项 + 1 个补齐空位）
    const enumTable = md.get('table.reader-enum-table')
    expect(enumTable.findAll('tbody tr')).toHaveLength(4)
    expect(enumTable.findAll('.reader-enum-cell')).toHaveLength(7)
    expect(enumTable.findAll('.reader-enum-empty')).toHaveLength(1)
    expect(enumTable.findAll('.reader-enum-idx').map((el) => el.text())).toEqual(['1', '2', '3', '4', '5', '6', '7'])

    // 4 步普通有序流程保持 <ol>、嵌套列表保持 <ul>，不被误转表格
    expect(md.findAll('ol')).toHaveLength(1)
    expect(md.find('ol')!.findAll('li')).toHaveLength(4)
    expect(md.findAll('ul').length).toBeGreaterThanOrEqual(2)

    // 残留内部图片占位标记被清除，XSS 标签完全剥离
    expect(md.text()).not.toContain('IMG_13')
    expect(md.find('script').exists()).toBe(false)
    expect(md.find('img').exists()).toBe(false)

    wrapper.unmount()
  })

  it('未读完的讲义打开时展示续读书签提示，支持继续阅读与从头开始；已读完的讲义不弹出提示', async () => {
    const blocksFixture = [
      { id: 41, resourceId: 1, sort: 1, title: '操作系统概述', summary: '概览', keyPoints: ['A'], examples: [] },
      { id: 42, resourceId: 1, sort: 2, title: '进程与线程管理', summary: '进程', keyPoints: ['B'], examples: [] },
      { id: 43, resourceId: 1, sort: 3, title: '内存分配机制', summary: '内存', keyPoints: ['C'], examples: [] },
    ]
    vi.mocked(getResourceDetail).mockResolvedValueOnce(resource({
      title: '操作系统核心讲义',
      blocks: blocksFixture,
      readingBookmark: {
        blockSort: 2,
        totalBlocks: 3,
        scrollRatio: 0.45,
        completed: false,
        lastReadAt: '2026-11-23T11:30:00',
      },
    }))

    const wrapper = mount(ResourceDetailView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()

    const prompt = wrapper.get('[data-testid="reading-bookmark-prompt"]')
    expect(prompt.text()).toContain('02 进程与线程管理')
    expect(prompt.text()).toContain('45%')
    // 打开未读完讲义时，初始记录上报需保留原书签（preserveBookmark: true）
    expect(recordResourceRead).toHaveBeenCalledWith(1, expect.objectContaining({ opened: true, preserveBookmark: true }))

    // 点击「从上次位置继续」：隐藏提示条并高亮定位到第 2 板块
    await wrapper.get('[data-testid="bookmark-resume"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="reading-bookmark-prompt"]').exists()).toBe(false)
    expect(wrapper.findAll('.reader-section')[1].classes()).toContain('is-bookmark-target')
    wrapper.unmount()

    // 再次打开未读完讲义并点击「从头开始」：重置保存位置到第 1 板块
    vi.clearAllMocks()
    vi.mocked(getResourceDetail).mockResolvedValueOnce(resource({
      title: '操作系统核心讲义',
      blocks: blocksFixture,
      readingBookmark: {
        blockSort: 2,
        totalBlocks: 3,
        scrollRatio: 0.45,
        completed: false,
        lastReadAt: '2026-11-23T11:30:00',
      },
    }))
    const wrapper2 = mount(ResourceDetailView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()
    await wrapper2.get('[data-testid="bookmark-restart"]').trigger('click')
    await flushPromises()
    expect(wrapper2.find('[data-testid="reading-bookmark-prompt"]').exists()).toBe(false)
    expect(recordResourceRead).toHaveBeenCalledWith(1, expect.objectContaining({
      lastBlockSort: 1,
      scrollRatio: 0,
      completed: false,
      preserveBookmark: false,
    }))
    wrapper2.unmount()

    // 已读完（completed: true）的讲义再次打开时不弹出续读书签
    vi.clearAllMocks()
    vi.mocked(getResourceDetail).mockResolvedValueOnce(resource({
      title: '操作系统核心讲义',
      blocks: blocksFixture,
      readingBookmark: {
        blockSort: 3,
        totalBlocks: 3,
        scrollRatio: 1.0,
        completed: true,
        lastReadAt: '2026-11-23T12:00:00',
      },
    }))
    const wrapper3 = mount(ResourceDetailView, { global: { plugins: [ElementPlus], stubs: { teleport: true } } })
    await flushPromises()
    expect(wrapper3.find('[data-testid="reading-bookmark-prompt"]').exists()).toBe(false)
    wrapper3.unmount()
  })
})
