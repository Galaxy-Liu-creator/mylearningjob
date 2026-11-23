import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus, { ElMessage } from 'element-plus'
import ProfileSettings from '@/views/settings/ProfileSettings.vue'
import { useUserStore } from '@/stores/user'
import * as userApi from '@/api/user'
import * as studyApi from '@/api/study'

vi.mock('vue-router', () => ({
  RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' },
}))

vi.mock('@/api/user', () => ({
  uploadAvatar: vi.fn(),
  updateMe: vi.fn(),
}))

vi.mock('@/api/study', () => ({
  getStudyStats: vi.fn(),
}))

vi.mock('element-plus', async (importOriginal) => {
  const actual = await importOriginal<typeof import('element-plus')>()
  return {
    ...actual,
    ElMessage: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
  }
})

function fakeImageFile(sizeBytes: number, name = 'avatar.png', type = 'image/png'): File {
  const file = new File(['x'], name, { type })
  Object.defineProperty(file, 'size', { value: sizeBytes })
  return file
}

describe('个人资料头像大小上限（10MB）', () => {
  afterEach(() => vi.clearAllMocks())

  it('允许不超过 10MB 的头像上传，并拒绝超过 10MB 的头像', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const userStore = useUserStore()
    userStore.setUser({
      id: 1,
      username: 'learningadmin',
      nickname: '系统管理员',
      role: 'ROLE_ADMIN',
    } as never)

    vi.mocked(studyApi.getStudyStats).mockResolvedValue({
      totalAnswered: 2,
      accuracy: 100,
      streakDays: 0,
      favoriteCount: 0,
      wrongCount: 0,
    } as never)
    vi.mocked(userApi.uploadAvatar).mockResolvedValue({ url: '/api/files/99/download?inline=true' })

    const wrapper = mount(ProfileSettings, {
      global: {
        plugins: [pinia, ElementPlus],
        stubs: {
          AuthenticatedImage: true,
        },
      },
    })
    await flushPromises()

    expect(wrapper.get('.avatar-edit').attributes('title')).toContain('10 MB')

    const input = wrapper.get('input[type="file"]').element as HTMLInputElement

    // 10MB + 1 字节 -> 被拒绝，不发请求
    const oversized = fakeImageFile(10 * 1024 * 1024 + 1, 'big.png')
    Object.defineProperty(input, 'files', { value: [oversized], configurable: true })
    await wrapper.get('input[type="file"]').trigger('change')
    await flushPromises()

    expect(ElMessage.warning).toHaveBeenCalledWith('头像不能超过 10MB')
    expect(userApi.uploadAvatar).not.toHaveBeenCalled()

    // 正好 10MB -> 允许上传并更新用户头像
    const valid10Mb = fakeImageFile(10 * 1024 * 1024, 'ok-10mb.png')
    Object.defineProperty(input, 'files', { value: [valid10Mb], configurable: true })
    await wrapper.get('input[type="file"]').trigger('change')
    await flushPromises()

    expect(userApi.uploadAvatar).toHaveBeenCalledTimes(1)
    expect(userApi.uploadAvatar).toHaveBeenCalledWith(valid10Mb)
    expect(userStore.userInfo?.avatar).toBe('/api/files/99/download?inline=true')

    wrapper.unmount()
  })
})
