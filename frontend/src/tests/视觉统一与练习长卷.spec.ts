import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, disposePinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import PracticeView from '@/views/practice/PracticeView.vue'
import WrongBookView from '@/views/study/WrongBookView.vue'
import { usePracticeStore, type PracticeSession } from '@/stores/practice'

const mocks = vi.hoisted(() => ({
  push: vi.fn(),
  replace: vi.fn(),
  submitAnswer: vi.fn(),
  getWrongSets: vi.fn(),
  getSubjects: vi.fn(),
}))

vi.mock('vue-router', () => ({
  RouterLink: {
    props: ['to'],
    template: '<a :data-to="typeof to === \'string\' ? to : JSON.stringify(to)"><slot /></a>',
  },
  useRouter: () => ({ push: mocks.push, replace: mocks.replace }),
  onBeforeRouteLeave: vi.fn(),
}))

vi.mock('@/api/question', () => ({
  submitAnswer: mocks.submitAnswer,
  selfGrade: vi.fn(),
}))

vi.mock('@/api/study', () => ({
  getWrongSets: mocks.getWrongSets,
}))

vi.mock('@/api/subject', () => ({
  getSubjects: mocks.getSubjects,
}))

let pinia: ReturnType<typeof createPinia>
let wrapper: ReturnType<typeof mount> | undefined

function createMultiQuestionSession(): PracticeSession {
  return {
    title: '计算机网络综合套题',
    mode: 'PRACTICE',
    source: { setId: 12, subjectId: 1 },
    currentIndex: 0,
    elapsedSeconds: 0,
    finished: false,
    questions: [
      {
        id: 101,
        categoryId: 1,
        categoryName: '运输层',
        content: 'TCP 建立连接需要几次握手？',
        type: 'SINGLE',
        options: [
          { label: 'A', content: '两次' },
          { label: 'B', content: '三次' },
        ],
        difficulty: 2,
        favorite: false,
        answer: null,
        referenceAnswer: null,
        analysis: null,
      },
      {
        id: 102,
        categoryId: 1,
        categoryName: '网络层',
        content: 'OSPF 属于内部网关协议。',
        type: 'JUDGE',
        options: [],
        difficulty: 1,
        favorite: false,
        answer: null,
        referenceAnswer: null,
        analysis: null,
      },
      {
        id: 103,
        categoryId: 1,
        categoryName: '应用层',
        content: '简述 HTTPS 握手的核心步骤。',
        type: 'ESSAY',
        options: [],
        difficulty: 4,
        favorite: false,
        answer: null,
        referenceAnswer: null,
        analysis: null,
      },
    ],
    answers: [0, 1, 2].map(() => ({
      userAnswer: '',
      submitted: false,
      correct: null,
      recordId: null,
      answer: null,
      referenceAnswer: null,
      analysis: null,
      marked: false,
      selfGraded: false,
    })),
  }
}

beforeEach(() => {
  vi.stubGlobal(
    'matchMedia',
    vi.fn().mockReturnValue({ matches: false, addEventListener: vi.fn(), removeEventListener: vi.fn() }),
  )
  vi.clearAllMocks()
  sessionStorage.clear()
  pinia = createPinia()
  setActivePinia(pinia)
})

afterEach(() => {
  wrapper?.unmount()
  wrapper = undefined
  disposePinia(pinia)
  vi.unstubAllGlobals()
})

describe('练习室一体化连贯长卷与 AI 解析', () => {
  it('同时铺陈全部题目，支持答题卡跳题与单题独立展开 AI 解析', async () => {
    const store = usePracticeStore()
    store.session = createMultiQuestionSession()
    store.persist()

    const scrollSpy = vi.fn()
    Element.prototype.scrollIntoView = scrollSpy

    wrapper = mount(PracticeView, {
      global: {
        plugins: [pinia],
        stubs: {
          LearningWorkspace: { template: '<div><slot /></div>' },
          LearningPageHeader: true,
          CountdownTimer: true,
          ConfirmModal: true,
          AiExplanationStream: {
            props: ['questionId', 'userAnswer'],
            template: '<div class="stub-ai-stream" :data-qid="questionId">{{ userAnswer }}</div>',
          },
        },
      },
    })

    // 全部 3 道题应同时铺陈在同一长卷中
    const sections = wrapper.findAll('.q-section')
    expect(sections).toHaveLength(3)
    expect(sections[0]!.text()).toContain('TCP 建立连接需要几次握手？')
    expect(sections[2]!.text()).toContain('简述 HTTPS 握手的核心步骤。')

    // 点击答题卡第 3 题应更新 currentIndex 并触发滚动定位
    await wrapper.get('[data-question-index="2"]').trigger('click')
    expect(store.session?.currentIndex).toBe(2)
    expect(scrollSpy).toHaveBeenCalled()

    // 单独点击第 2 题的 AI 答案解析，只展开第 2 题解析且不影响其他题
    expect(wrapper.find('.stub-ai-stream').exists()).toBe(false)
    await wrapper.get('[data-testid="practice-ai-btn-102"]').trigger('click')
    const streams = wrapper.findAll('.stub-ai-stream')
    expect(streams).toHaveLength(1)
    expect(streams[0]!.attributes('data-qid')).toBe('102')

    // 再次点击收起
    await wrapper.get('[data-testid="practice-ai-btn-102"]').trigger('click')
    expect(wrapper.find('.stub-ai-stream').exists()).toBe(false)
  })
})

describe('错题本套题直达模式', () => {
  it('不再渲染展开收起手风琴，直接渲染指向套题错题详情的链接卡片', async () => {
    mocks.getWrongSets
      .mockResolvedValueOnce([{ taskId: 42, name: 'TCP 专题错题', wrongCount: 6 }])
      .mockResolvedValueOnce([])
    mocks.getSubjects.mockResolvedValueOnce([{ id: 1, name: '计算机网络', status: 1 }])

    wrapper = mount(WrongBookView, {
      global: {
        plugins: [pinia],
        stubs: {
          LearningPageHeader: true,
          SkeletonList: true,
          EmptyState: true,
        },
      },
    })
    await flushPromises()

    expect(wrapper.find('[data-testid="wrong-group-toggle"]').exists()).toBe(false)
    const links = wrapper.findAll('[data-testid="wrong-group-link"]')
    expect(links).toHaveLength(1)
    expect(links[0]!.text()).toContain('TCP 专题错题')
    expect(links[0]!.attributes('data-to')).toContain('/study/wrong-book/set/42')
  })
})
