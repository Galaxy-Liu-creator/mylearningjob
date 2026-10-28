import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useSetLaunch } from '@/composables/useSetLaunch'

const mocks = vi.hoisted(() => ({
  practice: { hasActiveSession: false, startSet: vi.fn(), startSetAnswerReview: vi.fn() },
  push: vi.fn(),
}))
vi.mock('@/stores/practice', () => ({ usePracticeStore: () => mocks.practice }))
vi.mock('vue-router', () => ({ useRouter: () => ({ push: mocks.push }) }))

const target = { taskId: 8, title: '网络协议与分层模型', subjectId: 3 }
describe('套题启动保护', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    mocks.practice.hasActiveSession = false
  })

  it('完整练习保留套题名称和学科来源', async () => {
    const entry = useSetLaunch()
    await entry.launch(target)
    expect(mocks.practice.startSet).toHaveBeenCalledWith(8, target.title, 3)
    expect(mocks.push).toHaveBeenCalledWith('/practice')
    expect(entry.busy.value).toBe(false)
  })

  it('答案查看继续使用只读模式', async () => {
    const entry = useSetLaunch()
    await entry.launch(target, 'review')
    expect(mocks.practice.startSetAnswerReview).toHaveBeenCalledWith(8, target.title, 3)
    expect(mocks.practice.startSet).not.toHaveBeenCalled()
  })

  it('已有进度时先等待确认，取消保留原会话', async () => {
    mocks.practice.hasActiveSession = true
    const entry = useSetLaunch()
    await entry.launch(target)
    expect(entry.pending.value).toEqual({ ...target, mode: 'practice' })
    expect(mocks.practice.startSet).not.toHaveBeenCalled()
    entry.cancel()
    expect(entry.pending.value).toBeNull()
    expect(mocks.push).not.toHaveBeenCalled()
  })

  it('确认后才读取新套题，失败保留确认和重试入口', async () => {
    mocks.practice.hasActiveSession = true
    mocks.practice.startSet.mockRejectedValueOnce(new Error('套题加载失败'))
    const entry = useSetLaunch()
    await entry.launch(target)
    await entry.confirm()
    expect(entry.pending.value).not.toBeNull()
    expect(entry.error.value).toBe('套题加载失败')
    expect(mocks.push).not.toHaveBeenCalled()
    await entry.confirm()
    expect(entry.pending.value).toBeNull()
    expect(entry.error.value).toBe('')
    expect(mocks.push).toHaveBeenCalledOnce()
  })

  it('请求处理中阻止重复启动与取消', async () => {
    mocks.practice.hasActiveSession = true
    let finish!: () => void
    mocks.practice.startSet.mockImplementation(() => new Promise<void>(resolve => { finish = resolve }))
    const entry = useSetLaunch()
    await entry.launch(target)
    const first = entry.confirm()
    entry.cancel()
    await entry.confirm()
    await entry.launch({ ...target, taskId: 9 })
    expect(entry.pending.value?.taskId).toBe(8)
    expect(mocks.practice.startSet).toHaveBeenCalledOnce()
    finish()
    await first
    expect(entry.busy.value).toBe(false)
  })

  it('直接加载失败显示错误，保持在原页面', async () => {
    mocks.practice.startSetAnswerReview.mockRejectedValue(new Error('答案读取失败'))
    const entry = useSetLaunch()
    await entry.launch(target, 'review')
    expect(entry.error.value).toBe('答案读取失败')
    expect(entry.busy.value).toBe(false)
    expect(mocks.push).not.toHaveBeenCalled()
  })
})
