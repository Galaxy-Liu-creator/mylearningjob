import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, disposePinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import QuestionPalette from '@/components/QuestionPalette.vue'
import PracticeView from '@/views/practice/PracticeView.vue'
import { usePracticeStore, type PracticeSession } from '@/stores/practice'
const mocks = vi.hoisted(() => ({ push: vi.fn(), submit: vi.fn() }))
vi.mock('vue-router', () => ({ useRouter: () => ({ push: mocks.push, replace: vi.fn() }), onBeforeRouteLeave: vi.fn() }))
vi.mock('@/api/question', () => ({ submitAnswer: mocks.submit }))
let pinia: ReturnType<typeof createPinia>
let wrapper: ReturnType<typeof mount> | undefined
beforeEach(() => { vi.stubGlobal('matchMedia', vi.fn().mockReturnValue({ matches: false, addEventListener: vi.fn(), removeEventListener: vi.fn() })); vi.clearAllMocks(); sessionStorage.clear(); pinia = createPinia(); setActivePinia(pinia) })
afterEach(() => { wrapper?.unmount(); wrapper = undefined; disposePinia(pinia); vi.unstubAllGlobals() })
const palette = (extra = {}) => mount(QuestionPalette, { props: { total: 3, currentIndex: 0, answered: [false, false, false], drafted: [false, true, false], marked: [true, false, true], ...extra } })
describe('做题标记与未保存', () => {
  it('当前题仍显示标记，未保存题保留原状态', () => {
    wrapper = palette()
    expect(wrapper.get('[data-question-index="0"]').classes()).toEqual(expect.arrayContaining(['is-current', 'is-marked']))
    expect(wrapper.get('[data-question-index="0"]').find('.palette-mark').exists()).toBe(true)
    expect(wrapper.get('[data-question-index="1"]').classes()).toContain('is-drafted')
    expect(wrapper.get('[data-question-index="1"]').classes()).not.toContain('is-marked')
    expect(wrapper.get('[data-question-index="2"]').attributes('aria-label')).toContain('已标记')
  })
  it('同时标记和有草稿时保留两项语义，取消标记后草稿继续显示', async () => {
    wrapper = palette({ marked: [false, true, false] })
    const item = wrapper.get('[data-question-index="1"]')
    expect(item.classes()).toEqual(expect.arrayContaining(['is-drafted', 'is-marked']))
    expect(item.attributes('aria-label')).toContain('已作答未保存，已标记')
    await wrapper.setProps({ marked: [false, false, false] })
    expect(item.classes()).toContain('is-drafted'); expect(item.classes()).not.toContain('is-marked')
  })
  it('答案查看不带作答标记，方向键跳题保持可用', async () => {
    wrapper = palette({ answerReview: true, viewed: [true, false, false] })
    expect(wrapper.find('.palette-mark').exists()).toBe(false)
    expect(wrapper.get('[data-question-index="0"]').classes()).not.toContain('is-marked')
    await wrapper.get('[data-question-index="0"]').trigger('keydown', { key: 'ArrowRight' })
    expect(wrapper.emitted('jump')).toEqual([[1]])
  })
})
function review(subjectId?: number): PracticeSession {
  return { title: '网络题库', mode: 'ANSWER_REVIEW', source: { setId: 8, subjectId }, currentIndex: 0, elapsedSeconds: 0, finished: false,
    questions: [{ id: 1, categoryId: 1, categoryName: '网络', content: '测试题目', type: 'JUDGE', options: [], difficulty: 3, favorite: false, answer: 'T', referenceAnswer: null, analysis: '参考解析' }],
    answers: [{ userAnswer: 'T', submitted: false, correct: null, recordId: null, answer: 'T', referenceAnswer: null, analysis: '参考解析', marked: false, selfGraded: false }] }
}
describe('退出答案查看', () => {
  it.each([{ subjectId: 3, target: '/subjects/3/questions' }, { subjectId: undefined, target: '/subjects' }])('退出后回到 $target 且不提交作答', async ({ subjectId, target }) => {
    const store = usePracticeStore(); store.session = review(subjectId); store.persist()
    wrapper = mount(PracticeView, { global: { plugins: [pinia], stubs: { LearningWorkspace: { template: '<div><slot /></div>' }, LearningPageHeader: true, CountdownTimer: true, ConfirmModal: true, AiExplanationStream: true } } })
    const exit = wrapper.findAll('button').find(button => button.text() === '退出查看')!
    expect(exit.exists()).toBe(true); await exit.trigger('click'); await flushPromises()
    expect(mocks.push).toHaveBeenCalledWith(target); expect(store.session).toBeNull()
    expect(sessionStorage.getItem('ea_practice_session')).toBeNull(); expect(mocks.submit).not.toHaveBeenCalled()
  })
})
