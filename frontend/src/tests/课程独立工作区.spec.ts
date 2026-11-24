import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import SubjectDetailView from '@/views/subject/SubjectDetailView.vue'
import SubjectResourcesView from '@/views/subject/SubjectResourcesView.vue'
import SubjectQuestionsView from '@/views/subject/SubjectQuestionsView.vue'

const mocks = vi.hoisted(() => ({
  getSubjectDetail: vi.fn(),
  getResourcesBySubject: vi.fn(),
  getSubjectSets: vi.fn(),
  getSetQuestions: vi.fn(),
  msgError: vi.fn(),
  msgWarning: vi.fn(),
  confirm: vi.fn(),
}))

vi.mock('@/api/subject', () => ({
  getSubjectDetail: mocks.getSubjectDetail,
  getSubjectSets: mocks.getSubjectSets,
}))

vi.mock('@/api/resource', () => ({
  getResourcesBySubject: mocks.getResourcesBySubject,
}))

vi.mock('@/api/question', () => ({
  getSetQuestions: mocks.getSetQuestions,
}))

vi.mock('element-plus', () => ({
  ElMessage: { error: mocks.msgError, warning: mocks.msgWarning },
  ElMessageBox: { confirm: mocks.confirm },
}))

let wrapper: VueWrapper | null = null

beforeEach(() => {
  vi.clearAllMocks()
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    value: vi.fn().mockImplementation((q: string) => ({
      matches: false,
      media: q,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    })),
  })
  localStorage.setItem('ea_user', JSON.stringify({ id: 7, username: 'lin', nickname: '林航', role: 'ROLE_USER' }))
  localStorage.setItem('ea_access_token', 'test-token')
  mocks.getSubjectDetail.mockResolvedValue({
    id: 1,
    name: '计算机网络原理',
    description: '五层协议体系与可靠传输',
    questionCount: 186,
    questionSetCount: 5,
    resourceCount: 6,
  })
  mocks.getResourcesBySubject.mockResolvedValue([
    {
      id: 11,
      subjectId: 1,
      title: '第一章 · 计算机网络体系结构',
      summary: '拆解五层模型与性能指标',
      canEdit: false,
      canDownloadSource: false,
      status: 'PUBLISHED',
      createdAt: '2026-11-18T10:00:00',
      updatedAt: '2026-11-18T10:00:00',
      blocks: [
        { id: 1, resourceId: 11, title: '五层协议体系', keyPoints: [], examples: [], sort: 1 },
        { id: 2, resourceId: 11, title: '时延带宽积', keyPoints: [], examples: [], sort: 2 },
        { id: 3, resourceId: 11, title: 'RTT 往返推导', keyPoints: [], examples: [], sort: 3 },
        { id: 4, resourceId: 11, title: '信道利用率', keyPoints: [], examples: [], sort: 4 },
      ],
    },
  ])
  mocks.getSubjectSets.mockResolvedValue([
    { taskId: 101, name: '2025 期中真题卷', questionCount: 20, createdAt: '2026-11-10T09:00:00' },
  ])
  mocks.getSetQuestions.mockResolvedValue([
    { id: 1, type: 'SINGLE', content: 'Q1', options: [], difficulty: 2 },
    { id: 2, type: 'JUDGE', content: 'Q2', options: [], difficulty: 1 },
  ])
})

afterEach(() => {
  wrapper?.unmount()
  wrapper = null
  localStorage.clear()
  document.body.innerHTML = ''
})

async function mountSubjectApp(initialPath: string) {
  const pinia = createPinia()
  setActivePinia(pinia)
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/subjects', name: 'subjects', component: { template: '<div>subjects</div>' } },
      {
        path: '/subjects/:subjectId',
        component: SubjectDetailView,
        children: [
          { path: 'resources', name: 'subject-resources', component: SubjectResourcesView },
          { path: 'resources/:resourceId', name: 'subject-resource-detail', component: { template: '<div>res-detail</div>' } },
          { path: 'questions', name: 'subject-questions', component: SubjectQuestionsView },
          { path: 'sets/:taskId', name: 'subject-set-browse', component: { template: '<div>set-detail</div>' } },
          {
            path: 'practice',
            name: 'subject-practice',
            redirect: (to) => ({
              path: `/subjects/${to.params.subjectId}/questions`,
              query: { random: '1', ...(to.query.setId ? { setId: String(to.query.setId) } : {}) },
            }),
          },
          { path: 'wrong-book', name: 'subject-wrong-book', component: { template: '<div>wrong</div>' } },
          { path: 'records', name: 'subject-records', component: { template: '<div>records</div>' } },
          { path: 'assistant', name: 'subject-assistant', component: { template: '<div data-testid="ai-stub">ai</div>' } },
        ],
      },
      { path: '/study/dashboard', component: { template: '<div>dash</div>' } },
      { path: '/settings/profile', component: { template: '<div>profile</div>' } },
    ],
  })
  await router.push(initialPath)
  await router.isReady()

  wrapper = mount(RouterView, {
    attachTo: document.body,
    global: {
      plugins: [pinia, router],
      stubs: { teleport: true, transition: false, 'el-skeleton': { template: '<div />' } },
    },
  })
  await flushPromises()
  return router
}

describe('课程独立工作区与合并改造', () => {
  it('脱离全局侧栏仅渲染 5 项课程导航，切换至 AI 助教时侧栏自然回收为 Icon Rail 并在切回时展开', async () => {
    const router = await mountSubjectApp('/subjects/1/resources')

    const ws = wrapper!.get('[data-testid="subject-workspace"]')
    expect(wrapper!.find('.app-sidebar').exists()).toBe(false)
    expect(ws.attributes('data-sidebar-state')).toBe('expanded')

    const navLabels = wrapper!.findAll('.sb-link').map((el) => el.text().trim())
    expect(navLabels).toEqual(['学习资源', '题库', '错题本', '学习记录', 'AI 助教'])
    expect(wrapper!.get('.sb-course-title').text()).toBe('计算机网络原理')

    await router.push('/subjects/1/assistant')
    await flushPromises()
    expect(ws.attributes('data-sidebar-state')).toBe('rail')
    expect(ws.classes()).toContain('is-rail')

    await router.push('/subjects/1/resources/10')
    await flushPromises()
    expect(ws.attributes('data-sidebar-state')).toBe('expanded')
    expect(ws.classes()).not.toContain('is-rail')
    expect(wrapper!.find('.course-main-flush').exists()).toBe(true)

    await router.push('/subjects/1/questions')
    await flushPromises()
    expect(ws.attributes('data-sidebar-state')).toBe('expanded')
    expect(ws.classes()).not.toContain('is-rail')
    expect(wrapper!.find('.course-main-flush').exists()).toBe(false)
  })

  it('课程导航栏收起后保留展开按钮，支持手动收起与再次展开', async () => {
    const router = await mountSubjectApp('/subjects/1/resources')
    const ws = wrapper!.get('[data-testid="subject-workspace"]')

    const toggleBtn = () => wrapper!.get('.sb-rail-toggle')
    expect(ws.attributes('data-sidebar-state')).toBe('expanded')
    expect(toggleBtn().attributes('aria-label')).toBe('收起课程导航')
    expect(toggleBtn().attributes('aria-expanded')).toBe('true')

    await toggleBtn().trigger('click')
    expect(ws.attributes('data-sidebar-state')).toBe('rail')
    expect(ws.classes()).toContain('is-rail')
    expect(toggleBtn().attributes('aria-label')).toBe('展开课程导航')
    expect(toggleBtn().attributes('aria-expanded')).toBe('false')
    expect(toggleBtn().attributes('data-tip')).toBe('展开课程导航')
    expect(wrapper!.find('.sb-back-icon').exists()).toBe(true)
    expect(wrapper!.findAll('.sb-nav .sb-text')).toHaveLength(5)

    await toggleBtn().trigger('click')
    expect(ws.attributes('data-sidebar-state')).toBe('expanded')
    expect(ws.classes()).not.toContain('is-rail')
    expect(toggleBtn().attributes('aria-label')).toBe('收起课程导航')
    expect(toggleBtn().attributes('aria-expanded')).toBe('true')

    // 进入 AI 助教自动回收为 Icon Rail 后，也可手动点击展开按钮临时展开
    await router.push('/subjects/1/assistant')
    await flushPromises()
    expect(ws.attributes('data-sidebar-state')).toBe('rail')
    expect(toggleBtn().attributes('aria-label')).toBe('展开课程导航')
    await toggleBtn().trigger('click')
    expect(ws.attributes('data-sidebar-state')).toBe('expanded')
  })

  it('学习资源采用版式 C 独立书签卡片（无右侧概览卡），展示真实知识板块预览并支持按板块检索', async () => {
    await mountSubjectApp('/subjects/1/resources')

    expect(wrapper!.find('.resource-overview').exists()).toBe(false)
    const cards = wrapper!.findAll('.bookmark-card')
    expect(cards).toHaveLength(1)
    expect(cards[0].text()).toContain('五层协议体系')
    expect(cards[0].text()).toContain('+1')

    await wrapper!.get('input[aria-label="搜索学习资源"]').setValue('信道利用率')
    expect(wrapper!.findAll('.bookmark-card')).toHaveLength(1)
    await wrapper!.get('input[aria-label="搜索学习资源"]').setValue('不存在的关键词')
    expect(wrapper!.findAll('.bookmark-card')).toHaveLength(0)
  })

  it('学科学习资源按章节号从小到大排列，而非按上传时间倒序', async () => {
    mocks.getResourcesBySubject.mockResolvedValueOnce([
      {
        id: 40,
        subjectId: 1,
        title: '第四章 进程调度',
        canEdit: false,
        canDownloadSource: false,
        status: 'PUBLISHED',
        createdAt: '2026-11-23T15:00:00',
        updatedAt: '2026-11-23T15:00:00',
        blocks: [],
      },
      {
        id: 50,
        subjectId: 1,
        title: '第五章 进程死锁',
        canEdit: false,
        canDownloadSource: false,
        status: 'PUBLISHED',
        createdAt: '2026-11-23T14:00:00',
        updatedAt: '2026-11-23T14:00:00',
        blocks: [],
      },
      {
        id: 30,
        subjectId: 1,
        title: '第三章 进程同步',
        canEdit: false,
        canDownloadSource: false,
        status: 'PUBLISHED',
        createdAt: '2026-11-23T13:00:00',
        updatedAt: '2026-11-23T13:00:00',
        blocks: [],
      },
      {
        id: 20,
        subjectId: 1,
        title: '第二章 进程的描述与控制',
        canEdit: false,
        canDownloadSource: false,
        status: 'PUBLISHED',
        createdAt: '2026-11-23T12:00:00',
        updatedAt: '2026-11-23T12:00:00',
        blocks: [],
      },
      {
        id: 10,
        subjectId: 1,
        title: '第一章 操作系统概述',
        canEdit: false,
        canDownloadSource: false,
        status: 'PUBLISHED',
        createdAt: '2026-11-23T11:00:00',
        updatedAt: '2026-11-23T11:00:00',
        blocks: [],
      },
    ])

    await mountSubjectApp('/subjects/1/resources')

    const titles = wrapper!.findAll('.bm-title').map((el) => el.text().trim())
    const marks = wrapper!.findAll('.bm-doc-mark').map((el) => el.text().trim())
    expect(titles).toEqual([
      '第一章 操作系统概述',
      '第二章 进程的描述与控制',
      '第三章 进程同步',
      '第四章 进程调度',
      '第五章 进程死锁',
    ])
    expect(marks).toEqual(['01', '02', '03', '04', '05'])
  })

  it('旧随机练习路径兼容重定向至题库并自动唤起合并后的随机练习配置弹窗', async () => {
    const router = await mountSubjectApp('/subjects/1/practice?setId=101')

    expect(router.currentRoute.value.name).toBe('subject-questions')
    expect(mocks.getSetQuestions).toHaveBeenCalledWith(101, 'practice')
    expect(wrapper!.text()).toContain('随机练习配置')
    expect(wrapper!.text()).toContain('开始练习')
  })
})
