import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { nextTick } from 'vue'
import SecuritySettings from '@/views/settings/SecuritySettings.vue'
import { useUserStore } from '@/stores/user'
import { ApiError } from '@/utils/request'
import type { UserVO } from '@/types/api'

const mocks = vi.hoisted(() => ({
  check: vi.fn(), changePassword: vi.fn(), replace: vi.fn(), success: vi.fn(),
}))
vi.mock('@zxcvbn-ts/core', () => ({
  ZxcvbnFactory: class { check = mocks.check },
}))
vi.mock('@zxcvbn-ts/language-common', () => ({ adjacencyGraphs: {}, dictionary: {} }))
vi.mock('@zxcvbn-ts/language-en', () => ({ dictionary: {} }))
vi.mock('@zxcvbn-ts/language-zh', () => ({ translations: {} }))
vi.mock('vue-router', () => ({ useRouter: () => ({ replace: mocks.replace }) }))
vi.mock('element-plus', () => ({ ElMessage: { success: mocks.success }, ElMessageBox: {} }))
vi.mock('@/api/user', () => ({ changePassword: mocks.changePassword, getLoginLogs: async () => [] }))

const candidate = 'Synthetic_River#Cloud_49&'
let wrapper: VueWrapper

function estimate(bits: number) {
  mocks.check.mockReturnValue({ score: 4, guesses: 2 ** bits, feedback: { suggestions: [], warning: '' } })
}

function render(role = 'ROLE_USER') {
  const pinia = createPinia()
  setActivePinia(pinia)
  useUserStore().userInfo = {
    username: 'sampleuser', nickname: '样例用户', email: 'samplemail@example.test', role,
  } as UserVO
  wrapper = mount(SecuritySettings, { attachTo: document.body, global: { plugins: [pinia], stubs: { LearningPageHeader: true } } })
}

async function fill(password = candidate) {
  await wrapper.get('#pwd-old').setValue('Synthetic_old_password')
  await wrapper.get('#pwd-new').setValue(password)
  await wrapper.get('#pwd-confirm').setValue(password)
}

async function submit() {
  await wrapper.get('form.security-password-form').trigger('submit')
  await flushPromises()
}

beforeEach(() => {
  vi.clearAllMocks()
  vi.useFakeTimers()
  estimate(60)
  mocks.changePassword.mockResolvedValue(null)
})
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
  localStorage.clear()
  sessionStorage.clear()
})

describe('账号与安全页的密码健壮性', () => {
  it('空密码隐藏检测，输入后实时评估，编辑时立即清除旧等级', async () => {
    render()
    expect(wrapper.find('[aria-label="密码健壮性检查"]').exists()).toBe(false)
    await wrapper.get('#pwd-new').setValue(candidate)
    expect(wrapper.text()).toContain('检测中')
    await vi.advanceTimersByTimeAsync(150)
    await flushPromises()
    await vi.waitFor(() => expect(wrapper.get('[role="progressbar"]').attributes('aria-valuenow')).toBe('4'))
    expect(wrapper.get('#pwd-new').attributes('aria-describedby')).toContain('password-strength')
    await wrapper.get('#pwd-new').setValue('123456789012')
    expect(wrapper.get('[role="progressbar"]').attributes('aria-valuenow')).toBeUndefined()
    expect(wrapper.text()).toContain('检测中')
    expect(mocks.changePassword).not.toHaveBeenCalled()
  })

  it('普通账号使用 35 bit 门槛，成功后清空密码并退出登录', async () => {
    render()
    estimate(40)
    await fill()
    await submit()
    expect(mocks.changePassword).toHaveBeenCalledOnce()
    expect(mocks.changePassword).toHaveBeenCalledWith({ oldPassword: 'Synthetic_old_password', newPassword: candidate })
    expect(mocks.replace).toHaveBeenCalledWith('/login')
    expect(wrapper.get<HTMLInputElement>('#pwd-new').element.value).toBe('')
  })

  it.each(['ROLE_ADMIN', 'ROLE_REVIEWER'])('%s 在保存前拦截未达到 50 bit 的候选', async (role) => {
    render(role)
    estimate(40)
    await fill()
    await submit()
    expect(mocks.changePassword).not.toHaveBeenCalled()
    expect(wrapper.get('#password-error').text()).toContain('需达到“很强”')
    expect(wrapper.get('[role="progressbar"]').attributes('aria-valuenow')).toBe('3')
    expect(document.activeElement).toBe(wrapper.get('#pwd-new').element)
  })

  it('管理员达到门槛后允许保存，评估期间阻止重复提交', async () => {
    render('ROLE_ADMIN')
    let finish!: () => void
    mocks.changePassword.mockImplementationOnce(() => new Promise<void>((resolve) => { finish = resolve }))
    await fill()
    await submit()
    await submit()
    expect(mocks.changePassword).toHaveBeenCalledOnce()
    expect(wrapper.get('#pwd-new').attributes('disabled')).toBeDefined()
    finish()
    await flushPromises()
    expect(mocks.replace).toHaveBeenCalledWith('/login')
  })

  it.each(['sampleuser#River_2026', 'samplemail#River_2026', 'EliteAcademy#River_2026'])('拦截相关账号和产品信息：%s', async (password) => {
    render()
    await fill(password)
    await submit()
    expect(mocks.changePassword).not.toHaveBeenCalled()
    expect(wrapper.get('#password-error').text()).toContain('账号或产品信息')
  })

  it('服务端安全检查失败时保留输入、关联新密码，并在编辑后清除旧错误', async () => {
    render()
    mocks.changePassword.mockRejectedValueOnce(new ApiError(40015, '该密码曾出现在公开泄露数据中，请勿继续使用'))
    await fill()
    await submit()
    expect(wrapper.get<HTMLInputElement>('#pwd-new').element.value).toBe(candidate)
    expect(wrapper.get('#pwd-new').attributes('aria-invalid')).toBe('true')
    expect(wrapper.get('#password-error').text()).toContain('公开泄露')
    expect(mocks.replace).not.toHaveBeenCalled()
    await wrapper.get('#pwd-new').setValue(candidate + '8')
    await nextTick()
    expect(wrapper.find('#password-error').exists()).toBe(false)
  })

  it('本地评估失败时明确提示，并交由既有服务端策略检查', async () => {
    render()
    mocks.check.mockImplementationOnce(() => { throw new Error('synthetic evaluator unavailable') })
    mocks.changePassword.mockRejectedValueOnce(new ApiError(40017, '密码安全检查暂时不可用，请稍后再试'))
    await fill()
    await submit()
    expect(wrapper.text()).toContain('暂不可用')
    expect(wrapper.text()).toContain('提交时仍会由服务端检查')
    expect(mocks.changePassword).toHaveBeenCalledOnce()
    expect(wrapper.get('[role="progressbar"]').attributes('aria-valuetext')).toBe('密码强度检测暂不可用')
  })
})
