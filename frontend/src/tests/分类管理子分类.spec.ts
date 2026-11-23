import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import AdminCategoriesView from '@/views/admin/AdminCategoriesView.vue'
import { getAdminWorkspace, type AdminWorkspaceSnapshot } from '@/api/adminWorkspace'

vi.mock('vue-router', () => ({
  RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' },
}))

vi.mock('@/api/adminWorkspace', () => ({
  getAdminWorkspace: vi.fn(),
}))

vi.mock('@/api/admin', () => ({
  createCategory: vi.fn(),
  updateCategory: vi.fn(),
  deleteCategory: vi.fn(),
  renameQuestionSet: vi.fn(),
  deleteQuestionSet: vi.fn(),
}))

vi.mock('@/api/resource', () => ({
  updateResource: vi.fn(),
  deleteResource: vi.fn(),
}))

const mockSnapshot = (): AdminWorkspaceSnapshot => ({
  courses: [
    {
      id: 5,
      name: '操作系统',
      description: '进程与内存管理',
      sort: 1,
      status: 1,
      questionCount: 0,
      rootCategoryId: 2,
      resourceCount: 1,
      questionSetCount: 0,
      chapters: [
        { id: 3, name: '第一章-操作系统概述', parentId: 2, sort: 0, questionCount: 0, children: [] },
      ],
      resources: [
        {
          resourceId: 1,
          subjectId: 5,
          categoryId: 3,
          title: '第一章 操作系统概述',
          blockCount: 17,
          createdAt: '2026-11-22 22:00:00',
        },
      ],
      questionSets: [],
    },
    {
      id: 1,
      name: '计算机网络原理',
      description: '五层协议体系',
      sort: 2,
      status: 1,
      questionCount: 38,
      rootCategoryId: null,
      resourceCount: 0,
      questionSetCount: 1,
      chapters: [
        { id: 1, name: '第一章', parentId: null, sort: 0, questionCount: 38, children: [] },
      ],
      resources: [],
      questionSets: [
        {
          taskId: 1,
          subjectId: 1,
          categoryId: 1,
          name: '第1章 概述 习题答案及解析.pdf',
          questionCount: 38,
          createdAt: '2026-11-20 10:00:00',
        },
      ],
    },
  ],
  unassignedCategories: [],
  pendingImportCount: 0,
  recentImports: [],
})

describe('分类管理章节「讲义 / 套题」子分类', () => {
  afterEach(() => vi.clearAllMocks())

  it('左侧目录展示讲义/套题真实计数，章节右侧去掉重复大标题并提供平滑切换的讲义与套题子分类', async () => {
    vi.mocked(getAdminWorkspace).mockResolvedValue(mockSnapshot())

    const wrapper = mount(AdminCategoriesView, {
      global: {
        plugins: [ElementPlus],
        stubs: {
          teleport: true,
          RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' },
        },
      },
    })
    await flushPromises()

    // 左侧目录保持纯净（不渲染尾随讲义/套题计数角标，避免挤压章节名）
    expect(wrapper.find('.category-node-count').exists()).toBe(false)
    const dirText = wrapper.get('.category-directory').text()
    expect(dirText).not.toContain('1 讲义')
    expect(dirText).not.toContain('1 套题')

    // 点击「操作系统」下的「第一章-操作系统概述」章节
    const osChapterNode = wrapper.findAll('.category-folder-node').find((n) => n.text().includes('第一章-操作系统概述'))!
    await osChapterNode.trigger('click')
    await flushPromises()

    // 章节右侧不渲染冗余的 .course-title 大标题，且不再渲染旧「下级分类」标题
    expect(wrapper.find('.course-title').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('下级分类')

    // 自动停留在「讲义」子分类并展示上传的讲义
    const resTab = wrapper.get('[data-testid="subcat-tab-resources"]')
    const setTab = wrapper.get('[data-testid="subcat-tab-sets"]')
    expect(resTab.attributes('aria-selected')).toBe('true')
    expect(wrapper.find('.subcat-slider').classes()).not.toContain('is-right')
    expect(wrapper.text()).toContain('第一章 操作系统概述')
    expect(wrapper.text()).toContain('17 个板块')
    expect(wrapper.get('.material-link').attributes('href')).toBe('/subjects/5/resources/1')

    // 切换到「套题」子分类，滑块平滑右移并展示对应空态
    await setTab.trigger('click')
    await flushPromises()
    expect(setTab.attributes('aria-selected')).toBe('true')
    expect(wrapper.find('.subcat-slider').classes()).toContain('is-right')
    expect(wrapper.text()).toContain('当前章节暂无套题')

    // 切换到「计算机网络原理 -> 第一章」：智能默认选中「套题」并列出套题资料
    const cnChapterNode = wrapper.findAll('.category-folder-node').find((n) => n.find('.category-node-name').text().trim() === '第一章')!
    await cnChapterNode.trigger('click')
    await flushPromises()

    expect(wrapper.get('[data-testid="subcat-tab-sets"]').attributes('aria-selected')).toBe('true')
    expect(wrapper.text()).toContain('第1章 概述 习题答案及解析.pdf')
    expect(wrapper.text()).toContain('38 题')
    expect(wrapper.get('.material-link').attributes('href')).toBe('/subjects/1/sets/1')

    wrapper.unmount()
  })
})
