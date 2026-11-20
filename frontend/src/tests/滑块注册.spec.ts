import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import RegisterView from '@/views/auth/RegisterView.vue'
import SliderCaptcha from '@/components/auth/SliderCaptcha.vue'

const mocks = vi.hoisted(() => ({ create: vi.fn(), verify: vi.fn(), register: vi.fn(), options: vi.fn(), check: vi.fn(), push: vi.fn() }))
vi.mock('@/api/auth', () => ({
  createSliderChallenge: mocks.create,
  verifySliderChallenge: mocks.verify,
  registerAccount: mocks.register,
  registrationOptions: mocks.options,
}))
vi.mock('vue-router', () => ({ useRouter: () => ({ push: mocks.push }), RouterLink: { template: '<a><slot /></a>' } }))
vi.mock('element-plus', () => ({ ElMessage: { success: vi.fn() } }))
vi.mock('@zxcvbn-ts/core', () => ({ ZxcvbnFactory: class { check = mocks.check } }))
vi.mock('@zxcvbn-ts/language-common', () => ({ adjacencyGraphs: {}, dictionary: {} }))
vi.mock('@zxcvbn-ts/language-en', () => ({ dictionary: {} }))
vi.mock('@zxcvbn-ts/language-zh', () => ({ translations: {} }))

const id = 'a91c9dc3-efbf-4ec8-b94d-e06d09a903a0'
let wrapper: VueWrapper

beforeEach(() => {
  vi.clearAllMocks()
  vi.useFakeTimers()
  mocks.check.mockReturnValue({ score: 4, guesses: 2 ** 60, feedback: { suggestions: [], warning: '' } })
  mocks.options.mockResolvedValue({ phoneRegistrationEnabled: false })
  mocks.create.mockResolvedValue({
    challengeId: id,
    background: 'data:image/png;base64,AA==',
    piece: 'data:image/png;base64,AA==',
    width: 320,
    height: 144,
    pieceSize: 48,
    y: 36,
    expiresIn: 120,
  })
  mocks.verify.mockResolvedValue(null)
  mocks.register.mockResolvedValue(null)
})

afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
})

async function form() {
  wrapper = mount(RegisterView, { global: { stubs: { AuthShell: { template: '<div><slot /></div>' } } } })
  await flushPromises()
  await wrapper.get('#registration-tab-phone').trigger('click')
  await wrapper.get('#reg-username').setValue('Scholar49')
  await wrapper.get('#reg-phone').setValue('13800000000')
  await flushPromises()
  await wrapper.get('#reg-password').setValue('Synthetic_River#Cloud_49&')
  await wrapper.get('#reg-confirm').setValue('Synthetic_River#Cloud_49&')
  await vi.waitFor(() => expect(wrapper.get('[aria-label="密码健壮性等级"]').attributes('aria-valuenow')).toBe('4'))
}

async function solveModal() {
  await flushPromises()
  await wrapper.get('#registration-slider').setValue(154)
  await wrapper.get('#registration-slider').trigger('keyup', { key: 'Enter' })
  await flushPromises()
}

async function submit() {
  await wrapper.get('form').trigger('submit')
  await flushPromises()
}

describe('手机号弹窗滑块注册', () => {
  it('表单内不提前展示滑块，点击注册校验通过后才弹出安全验证弹窗', async () => {
    await form()
    expect(wrapper.find('#registration-tab-account').exists()).toBe(false)
    expect(wrapper.findAll('[role="tab"]').map((tab) => tab.text())).toEqual(['邮箱注册', '手机号注册'])
    expect(wrapper.get('#registration-tab-phone').attributes('aria-selected')).toBe('true')
    // 填完表单但未点注册前，不提前渲染滑块或创建挑战
    expect(wrapper.find('#registration-slider').exists()).toBe(false)
    expect(wrapper.find('.captcha-modal-backdrop').exists()).toBe(false)
    expect(mocks.create).not.toHaveBeenCalled()

    // 无效手机号点击注册拦截，不弹出弹窗
    await wrapper.get('#reg-phone').setValue('123')
    await submit()
    expect(wrapper.find('.captcha-modal-backdrop').exists()).toBe(false)
    expect(mocks.create).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('请输入有效的11位中国大陆手机号')

    // 恢复有效手机号点击注册，居中弹窗弹出并加载滑块拼图
    await wrapper.get('#reg-phone').setValue('13900000000')
    await submit()
    expect(wrapper.find('.captcha-modal-backdrop').exists()).toBe(true)
    expect(wrapper.find('#registration-slider').exists()).toBe(true)
    expect(mocks.create).toHaveBeenCalledTimes(1)
    expect(mocks.register).not.toHaveBeenCalled()

    // Esc 或关闭按钮关闭弹窗不提交注册
    await wrapper.get('.captcha-modal-close').trigger('click')
    expect(wrapper.find('.captcha-modal-backdrop').exists()).toBe(false)
    expect(mocks.register).not.toHaveBeenCalled()
  })

  it('在弹窗中滑块核验通过后自动完成注册提交，网络失败重试保留同一请求和验证标识', async () => {
    await form()
    mocks.register.mockRejectedValueOnce(new Error('connection lost'))

    // 点击注册 -> 打开弹窗 -> 拖动通过 -> 自动触发 registerAccount
    await submit()
    expect(wrapper.find('.captcha-modal-backdrop').exists()).toBe(true)
    await solveModal()

    expect(mocks.verify).toHaveBeenCalledWith(id, expect.any(String), 154)
    expect(wrapper.find('.captcha-modal-backdrop').exists()).toBe(false)
    const first = mocks.register.mock.calls[0]![0]
    expect(first).toMatchObject({ username: 'Scholar49', challengeId: id })
    expect(first.phone).toBe('13800000000')
    expect(first.email).toBeUndefined()

    // 网络失败后再次点提交，沿用相同 requestId 与已验证 challengeId 重试而不重复弹窗
    await submit()
    expect(mocks.create).toHaveBeenCalledTimes(1)
    expect(mocks.register.mock.calls[1]![0]).toEqual(first)
    expect(mocks.push).toHaveBeenCalledWith({ path: '/login', query: { username: 'Scholar49' } })
  })

  it('弹窗内验证失败可刷新重试，未通过始终阻止注册', async () => {
    await form()
    mocks.verify.mockRejectedValueOnce(new Error('invalid'))
    await submit()
    await solveModal()
    expect(mocks.register).not.toHaveBeenCalled()
    expect(wrapper.find('.captcha-modal-backdrop').exists()).toBe(true)

    await wrapper.get('.slider-refresh-btn').trigger('click')
    await flushPromises()
    await wrapper.get('#registration-slider').setValue(154)
    await wrapper.get('#registration-slider').trigger('pointerup')
    await flushPromises()
    expect(mocks.register).toHaveBeenCalledTimes(1)
  })

  it('网络重试超时过期、修改手机号或编辑资料均使已有凭证失效并重新走弹窗验证', async () => {
    await form()
    mocks.register.mockRejectedValueOnce(new Error('network'))
    await submit()
    await solveModal()
    const first = mocks.register.mock.calls[0]![0]

    // 120s 后滑块凭据过期：再次点击注册不会发送过期 challengeId，而是清除凭据并重新打开弹窗
    await vi.advanceTimersByTimeAsync(120_000)
    await submit()
    expect(mocks.register).toHaveBeenCalledTimes(1)
    expect(wrapper.find('.captcha-modal-backdrop').exists()).toBe(true)
    expect(wrapper.text()).toContain('安全验证已过期')
    await wrapper.get('.captcha-modal-close').trigger('click')

    // 完成新验证但修改昵称后再提交，会生成全新 requestId
    await submit()
    await solveModal()
    await wrapper.get('#reg-nickname').setValue('新昵称')
    await flushPromises()
    await submit()
    expect(wrapper.find('.captcha-modal-backdrop').exists()).toBe(true)
    await solveModal()
    expect(mocks.register.mock.calls.at(-1)![0].requestId).not.toBe(first.requestId)
  })
})

describe('滑块异步边界', () => {
  it('更换requestId后丢弃旧请求的通过结果', async () => {
    let resolve!: (value: null) => void
    wrapper = mount(SliderCaptcha, { props: { requestId: crypto.randomUUID(), modelValue: '' } })
    await wrapper.get('.slider-open').trigger('click')
    await flushPromises()
    mocks.verify.mockImplementationOnce(() => new Promise<null>((done) => { resolve = done }))
    await wrapper.get('#registration-slider').trigger('pointerup')
    await wrapper.setProps({ requestId: crypto.randomUUID() })
    resolve(null)
    await flushPromises()
    expect(wrapper.emitted('update:modelValue')?.flat()).not.toContain(id)
  })

  it('图片加载失败后禁止验证并提供重新加载', async () => {
    wrapper = mount(SliderCaptcha, { props: { requestId: crypto.randomUUID(), modelValue: '' } })
    await wrapper.get('.slider-open').trigger('click')
    await flushPromises()
    await wrapper.get('.slider-picture img').trigger('error')
    expect(wrapper.text()).toContain('图片加载失败')
    expect(wrapper.get('#registration-slider').attributes('disabled')).toBeDefined()
  })
})
