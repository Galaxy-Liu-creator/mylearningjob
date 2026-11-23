import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import AuthenticatedImage from '@/components/AuthenticatedImage.vue'
import { clearAuthenticatedImageCache } from '@/utils/authenticatedImageCache'
import { useUserStore } from '@/stores/user'
import { download } from '@/utils/request'
import type { AxiosResponse } from 'axios'

vi.mock('@/utils/request', () => ({
  download: vi.fn(),
}))

function mockImageResponse(): AxiosResponse<Blob> {
  return {
    data: new Blob(['fake-jpeg'], { type: 'image/jpeg' }),
    headers: { 'content-type': 'image/jpeg' },
  } as unknown as AxiosResponse<Blob>
}

describe('受控图片会话缓存、请求去重与防塌陷占位', () => {
  let blobSeq = 0
  let createSpy: ReturnType<typeof vi.fn>
  let revokeSpy: ReturnType<typeof vi.fn>

  beforeEach(() => {
    blobSeq = 0
    createSpy = vi.fn(() => `blob:test-avatar-${++blobSeq}`)
    revokeSpy = vi.fn()
    Object.defineProperty(URL, 'createObjectURL', { value: createSpy, configurable: true })
    Object.defineProperty(URL, 'revokeObjectURL', { value: revokeSpy, configurable: true })
    clearAuthenticatedImageCache()
    localStorage.clear()
    sessionStorage.clear()
  })

  afterEach(() => {
    clearAuthenticatedImageCache()
    vi.clearAllMocks()
  })

  it('冷加载期渲染继承尺寸类名的占位元素、并发去重单次请求，切页重建 0ms 瞬出并在登出时释放', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const userStore = useUserStore()
    userStore.setUser({
      id: 1,
      username: 'learningadmin',
      nickname: '系统管理员',
      role: 'ROLE_ADMIN',
      avatar: '/api/files/55/download?inline=true',
    } as never)

    let resolveDownload!: (value: AxiosResponse<Blob>) => void
    vi.mocked(download).mockImplementation(
      () => new Promise<AxiosResponse<Blob>>((resolve) => { resolveDownload = resolve }),
    )

    // 同页同时挂载两个头像组件（例如顶栏 + 个人资料横幅）
    const headerAvatar = mount(AuthenticatedImage, {
      props: { src: '/api/files/55/download?inline=true', alt: '顶栏头像' },
      attrs: { class: 'user-avatar-img' },
    })
    const bannerAvatar = mount(AuthenticatedImage, {
      props: { src: '/api/files/55/download?inline=true', alt: '横幅头像' },
      attrs: { class: 'avatar-img' },
    })

    // 下载未完成前必须渲染继承原 class 的占位块，绝不塌陷成空节点
    expect(headerAvatar.find('span.auth-img-placeholder.user-avatar-img').exists()).toBe(true)
    expect(bannerAvatar.find('span.auth-img-placeholder.avatar-img').exists()).toBe(true)
    // 并发同 URL 合并为 1 次网络请求
    expect(download).toHaveBeenCalledTimes(1)

    // 下载完成 -> 两处同步渲染同一 blob URL
    resolveDownload(mockImageResponse())
    await flushPromises()
    expect(headerAvatar.get('img').attributes('src')).toBe('blob:test-avatar-1')
    expect(bannerAvatar.get('img').attributes('src')).toBe('blob:test-avatar-1')

    // 模拟切换页面：先卸载再重新挂载
    headerAvatar.unmount()
    bannerAvatar.unmount()
    expect(revokeSpy).not.toHaveBeenCalled()

    const remounted = mount(AuthenticatedImage, {
      props: { src: '/api/files/55/download?inline=true', alt: '切页后头像' },
      attrs: { class: 'avatar-img' },
    })
    // 首帧同步命中缓存，不闪占位、不发重复网络请求
    expect(remounted.find('img').exists()).toBe(true)
    expect(remounted.get('img').attributes('src')).toBe('blob:test-avatar-1')
    expect(download).toHaveBeenCalledTimes(1)
    remounted.unmount()

    // 登出后立即释放所有 blob URL 并清空缓存
    userStore.clear()
    expect(revokeSpy).toHaveBeenCalledWith('blob:test-avatar-1')

    vi.mocked(download).mockResolvedValueOnce(mockImageResponse())
    const afterLogout = mount(AuthenticatedImage, {
      props: { src: '/api/files/55/download?inline=true', alt: '重新登录后' },
      attrs: { class: 'avatar-img' },
    })
    expect(download).toHaveBeenCalledTimes(2)
    await flushPromises()
    expect(afterLogout.get('img').attributes('src')).toBe('blob:test-avatar-2')
    afterLogout.unmount()
  })
})
