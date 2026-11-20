import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import RegisterView from '@/views/auth/RegisterView.vue'

const mocks = vi.hoisted(() => ({ send: vi.fn(), register: vi.fn(), push: vi.fn(), success: vi.fn(), check: vi.fn(), phoneSend: vi.fn(), phoneRegister: vi.fn(), options: vi.fn() }))
vi.mock('@/api/auth', () => ({ requestRegistrationCode: mocks.send, register: mocks.register, requestPhoneRegistrationCode: mocks.phoneSend, registerPhone: mocks.phoneRegister, registrationOptions: mocks.options }))
vi.mock('vue-router', () => ({ useRouter: () => ({ push: mocks.push }), RouterLink: { template: '<a><slot /></a>' } }))
vi.mock('element-plus', () => ({ ElMessage: { success: mocks.success } }))
vi.mock('@zxcvbn-ts/core', () => ({ ZxcvbnFactory: class { check = mocks.check } }))
vi.mock('@zxcvbn-ts/language-common', () => ({ adjacencyGraphs: {}, dictionary: {} }))
vi.mock('@zxcvbn-ts/language-en', () => ({ dictionary: {} }))
vi.mock('@zxcvbn-ts/language-zh', () => ({ translations: {} }))

let wrapper: VueWrapper
const password = 'Synthetic_River#Cloud_49&'
async function render() {
  wrapper = mount(RegisterView, { global: { stubs: { AuthShell: { template: '<div><slot /></div>' } } } })
  await flushPromises()
  await wrapper.get('#registration-tab-email').trigger('click')
}
async function fill() {
  await wrapper.get('#reg-username').setValue('Scholar49')
  await wrapper.get('#reg-email').setValue(' Student@Example.test ')
  await wrapper.get('#reg-code').setValue('083529')
  await wrapper.get('#reg-password').setValue(password)
  await wrapper.get('#reg-confirm').setValue(password)
}
async function submit() {
  await wrapper.get('form').trigger('submit')
  await flushPromises()
}
beforeEach(() => {
  vi.clearAllMocks()
  vi.useFakeTimers()
  mocks.check.mockReturnValue({ score: 4, guesses: 2 ** 60, feedback: { suggestions: [], warning: '' } })
  mocks.options.mockResolvedValue({ phoneRegistrationEnabled: true })
  mocks.send.mockResolvedValue({ expiresIn: 300, retryAfter: 60 })
  mocks.register.mockResolvedValue(null)
})
afterEach(() => { wrapper?.unmount(); vi.useRealTimers() })

describe('邮箱注册', () => {
  it('所有注册方式都要求用户名，手机号校验失败时不会调用注册接口', async () => {
    await render()
    await fill()
    await wrapper.get('#reg-username').setValue('')
    await submit()
    expect(mocks.register).not.toHaveBeenCalled()
    await vi.waitFor(() => expect(wrapper.text()).toContain('请输入用户名'))
    await wrapper.get('#reg-username').setValue('Scholar49')
    await wrapper.get('#registration-tab-phone').trigger('click')
    expect(wrapper.get('#registration-tab-phone').attributes('aria-selected')).toBe('true')
    expect(wrapper.get<HTMLInputElement>('#reg-username').element.value).toBe('Scholar49')
    expect(wrapper.get('#reg-sms-code').attributes('disabled')).toBeUndefined()
    expect(wrapper.get('.auth-submit').attributes('disabled')).toBeUndefined()
    await submit()
    expect(mocks.register).not.toHaveBeenCalled()
    expect(mocks.send).not.toHaveBeenCalled()
    expect(mocks.phoneRegister).not.toHaveBeenCalled()
    await wrapper.get('#registration-tab-email').trigger('click')
    expect(wrapper.get<HTMLInputElement>('#reg-email').element.value).toBe('Student@Example.test')
    expect(wrapper.get<HTMLInputElement>('#reg-password').element.value).toBe(password)
    expect(wrapper.get<HTMLInputElement>('#reg-code').element.value).toBe('')
  })

  it('无效邮箱在发信前拦截', async () => {
    await render()
    await wrapper.get('#reg-email').setValue('bad-address')
    await wrapper.get('.verification-send').trigger('click')
    expect(mocks.send).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('请输入有效的邮箱地址')
  })

  it('发信地址规范化，60秒后允许重发，5分钟后提示过期', async () => {
    await render()
    await wrapper.get('#reg-email').setValue('Student@Example.test')
    await wrapper.get('.verification-send').trigger('click')
    await flushPromises()
    expect(mocks.send).toHaveBeenCalledWith('student@example.test')
    expect(wrapper.get('.verification-send').attributes('disabled')).toBeDefined()
    expect(wrapper.get('#reg-code-status').text()).toContain('5:00')
    await vi.advanceTimersByTimeAsync(60_000)
    expect(wrapper.get('.verification-send').attributes('disabled')).toBeUndefined()
    await vi.advanceTimersByTimeAsync(240_000)
    expect(wrapper.get('#reg-code-status').text()).toContain('已过期')
  })

  it('发送失败保留邮箱并允许重试', async () => {
    await render()
    mocks.send.mockRejectedValueOnce(new Error('smtp unavailable'))
    await wrapper.get('#reg-email').setValue('student@example.test')
    await wrapper.get('.verification-send').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('邮件发送失败')
    expect(wrapper.get<HTMLInputElement>('#reg-email').element.value).toBe('student@example.test')
    expect(wrapper.get('.verification-send').attributes('disabled')).toBeUndefined()
  })

  it('更换邮箱清空旧验证码，过期验证码阻止提交', async () => {
    await render()
    await fill()
    await wrapper.get('.verification-send').trigger('click')
    await flushPromises()
    await wrapper.get('#reg-code').setValue('083529')
    await vi.advanceTimersByTimeAsync(300_000)
    await submit()
    expect(mocks.register).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('验证码已过期')
    await wrapper.get('#reg-email').setValue('another@example.test')
    expect(wrapper.get<HTMLInputElement>('#reg-code').element.value).toBe('')
  })

  it('网络失败重试使用相同请求标识，成功后携邮箱进入登录页', async () => {
    await render()
    await fill()
    mocks.register.mockRejectedValueOnce(new Error('connection interrupted'))
    await submit()
    const first = mocks.register.mock.calls[0]![0]
    expect(first).toMatchObject({ username: 'Scholar49', email: 'student@example.test', code: '083529', password })
    expect(first.requestId).toMatch(/^[0-9a-f-]{36}$/)
    await submit()
    expect(mocks.register.mock.calls[1]![0].requestId).toBe(first.requestId)
    expect(mocks.push).toHaveBeenCalledWith({ path: '/login', query: { username: 'Scholar49' } })
  })

  it('改变注册内容产生新请求标识', async () => {
    await render()
    await fill()
    mocks.register.mockRejectedValue(new Error('unavailable'))
    await submit()
    const previous = mocks.register.mock.calls[0]![0].requestId
    await wrapper.get('#reg-nickname').setValue('新昵称')
    await submit()
    expect(mocks.register.mock.calls[1]![0].requestId).not.toBe(previous)
  })
})


describe('手机号注册', () => {
  async function phoneForm() {
    await render()
    await wrapper.get('#registration-tab-phone').trigger('click')
    await wrapper.get('#reg-username').setValue('Scholar49')
    await wrapper.get('#reg-phone').setValue('13800000000')
    await wrapper.get('#reg-password').setValue(password)
    await wrapper.get('#reg-confirm').setValue(password)
    mocks.phoneSend.mockResolvedValue({ verificationId: 'a91c9dc3-efbf-4ec8-b94d-e06d09a903a0', expiresIn: 300, retryAfter: 60 })
    mocks.phoneRegister.mockResolvedValue(null)
  }
  it('校验手机号并发送短信，提交时包含验证码标识，成功预填用户名', async () => {
    await phoneForm()
    await wrapper.get('.verification-send').trigger('click'); await flushPromises()
    expect(mocks.phoneSend).toHaveBeenCalledWith('13800000000')
    expect(mocks.send).not.toHaveBeenCalled()
    expect(wrapper.get('.verification-send').attributes('disabled')).toBeDefined()
    await wrapper.get('#reg-sms-code').setValue('083529'); await submit()
    expect(mocks.phoneRegister).toHaveBeenCalledWith(expect.objectContaining({ username: 'Scholar49', phone: '13800000000',
      code: '083529', password, verificationId: 'a91c9dc3-efbf-4ec8-b94d-e06d09a903a0' }))
    expect(mocks.register).not.toHaveBeenCalled()
    expect(mocks.push).toHaveBeenCalledWith({ path: '/login', query: { username: 'Scholar49' } })
  })
  it('未获取验证码、无效手机号和变更号码后均阻止注册', async () => {
    await phoneForm()
    await wrapper.get('#reg-sms-code').setValue('083529'); await submit()
    expect(wrapper.text()).toContain('请先获取当前手机号的验证码')
    await wrapper.get('#reg-phone').setValue('123')
    await wrapper.get('.verification-send').trigger('click')
    expect(mocks.phoneSend).not.toHaveBeenCalled()
    await wrapper.get('#reg-phone').setValue('13800000000')
    await wrapper.get('.verification-send').trigger('click'); await flushPromises()
    await wrapper.get('#reg-phone').setValue('13900000000')
    await wrapper.get('#reg-sms-code').setValue('083529'); await submit()
    expect(mocks.phoneRegister).not.toHaveBeenCalled()
  })
  it('注册网络失败后保留表单及requestId重试，修改手机号后生成新标识', async () => {
    await phoneForm()
    await wrapper.get('.verification-send').trigger('click'); await flushPromises()
    await wrapper.get('#reg-sms-code').setValue('083529')
    mocks.phoneRegister.mockRejectedValueOnce(new Error('network'))
    await submit(); const first = mocks.phoneRegister.mock.calls[0]![0]
    expect(wrapper.get<HTMLInputElement>('#reg-sms-code').element.value).toBe('083529')
    await submit()
    expect(mocks.phoneRegister.mock.calls[1]![0].requestId).toBe(first.requestId)
  })
  it('短信发送失败显示错误，切换书签保留各自冷却状态', async () => {
    await phoneForm()
    mocks.phoneSend.mockRejectedValueOnce(new Error('network'))
    await wrapper.get('.verification-send').trigger('click'); await flushPromises()
    expect(wrapper.text()).toContain('短信发送失败')
    await wrapper.get('.verification-send').trigger('click'); await flushPromises()
    await wrapper.get('#registration-tab-email').trigger('click')
    expect(wrapper.get('.verification-send').attributes('disabled')).toBeUndefined()
    await wrapper.get('#registration-tab-phone').trigger('click')
    expect(wrapper.get('.verification-send').attributes('disabled')).toBeDefined()
    await vi.advanceTimersByTimeAsync(300_000)
    expect(wrapper.text()).toContain('验证码已过期')
  })
})
