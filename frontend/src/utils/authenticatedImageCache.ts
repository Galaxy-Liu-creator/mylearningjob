import { download } from '@/utils/request'
import { getAccessToken, getStoredUser } from '@/utils/auth'

const MAX_CACHE_ENTRIES = 64

/**
 * 会话级受控图片 Blob URL 缓存（按当前登录用户隔离）：
 * - 切页或同页多处复用同一张受控图片（如顶栏与个人资料头像、讲义插图与放大 Lightbox）时 0ms 瞬出、不重复下载；
 * - 并发加载同一 URL 自动合并为单次请求；
 * - 登出或切换账号时通过 clearAuthenticatedImageCache() 统一清空并 revokeObjectURL。
 */
const blobCache = new Map<string, string>()
const inFlight = new Map<string, Promise<string>>()
let cacheEpoch = 0

function currentOwnerScope(): string {
  const userId = getStoredUser()?.id
  if (userId !== undefined && userId !== null) {
    return `u:${userId}`
  }
  const token = getAccessToken()
  return token ? `t:${token.slice(-16)}` : 'anon'
}

function cacheKeyFor(src: string): string {
  return `${currentOwnerScope()}::${src}`
}

export function isProtectedFileUrl(src: string): boolean {
  return src.startsWith('/api/files/')
}

/** 同步读取已缓存的受控图片 Blob URL；非受控路径原样返回 */
export function getCachedAuthenticatedImage(src: string): string {
  if (!src) return ''
  if (!isProtectedFileUrl(src)) return src
  const key = cacheKeyFor(src)
  const hit = blobCache.get(key)
  if (!hit) return ''
  // LRU: 刷新最近使用顺序
  blobCache.delete(key)
  blobCache.set(key, hit)
  return hit
}

/** 获取受控图片 Blob URL（带缓存与并发单飞去重） */
export async function loadAuthenticatedImage(src: string): Promise<string> {
  if (!src) return ''
  if (!isProtectedFileUrl(src)) return src

  const cached = getCachedAuthenticatedImage(src)
  if (cached) return cached

  const key = cacheKeyFor(src)
  const existing = inFlight.get(key)
  if (existing) return existing

  const requestEpoch = cacheEpoch
  const pending = download(src)
    .then((response) => {
      const contentType = String(response.headers['content-type'] ?? '')
      if (!contentType.toLowerCase().startsWith('image/')) {
        throw new Error('Protected image response is not an image')
      }
      const objectUrl = URL.createObjectURL(response.data)
      // 若请求在途期间发生了登出/清缓存，立即释放并不再写入缓存
      if (requestEpoch !== cacheEpoch) {
        URL.revokeObjectURL(objectUrl)
        throw new Error('Authenticated image cache cleared during request')
      }
      if (blobCache.size >= MAX_CACHE_ENTRIES) {
        const oldestKey = blobCache.keys().next().value
        if (oldestKey !== undefined) {
          const oldestUrl = blobCache.get(oldestKey)
          blobCache.delete(oldestKey)
          if (oldestUrl) URL.revokeObjectURL(oldestUrl)
        }
      }
      blobCache.set(key, objectUrl)
      return objectUrl
    })
    .finally(() => {
      if (inFlight.get(key) === pending) {
        inFlight.delete(key)
      }
    })

  inFlight.set(key, pending)
  return pending
}

/** 驱逐单条失效缓存（如浏览器异常回收 blob 导致 img error 时） */
export function evictAuthenticatedImage(src: string): void {
  if (!isProtectedFileUrl(src)) return
  const key = cacheKeyFor(src)
  const url = blobCache.get(key)
  if (url) {
    blobCache.delete(key)
    URL.revokeObjectURL(url)
  }
}

/** 登出或切换用户时释放全部受控图片 Blob URL */
export function clearAuthenticatedImageCache(): void {
  cacheEpoch += 1
  for (const url of blobCache.values()) {
    URL.revokeObjectURL(url)
  }
  blobCache.clear()
  inFlight.clear()
}
