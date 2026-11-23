import axios, { AxiosError, type AxiosRequestConfig, type AxiosResponse } from 'axios'
import { ElMessage } from 'element-plus'
import type { ApiResult, RefreshResultVO } from '@/types/api'
import { clearAuthStorage, getAccessToken, getRefreshToken, setTokens } from '@/utils/auth'

declare module 'axios' {
  export interface AxiosRequestConfig {
    /** 40101 刷新后重放标记，防止无限循环 */
    _retried?: boolean
    /** 调用方展示后台更新错误；仍执行原有鉴权与刷新处理。 */
    silent?: boolean
  }
}

export class ApiError extends Error {
  code: number

  constructor(code: number, message: string) {
    super(message)
    this.name = 'ApiError'
    this.code = code
  }
}

const service = axios.create({
  // baseURL 留空：各 api 模块写完整 '/api/...' 路径，与契约逐字一致
  baseURL: '',
  timeout: 30000,
})

/* ---------- 请求拦截：附带 Authorization ---------- */
service.interceptors.request.use((config) => {
  const token = getAccessToken()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

/* ---------- 40101 刷新单飞队列 ---------- */
let refreshPromise: Promise<string> | null = null

/** 静默刷新 accessToken（单飞：并发调用共享同一个刷新请求）。SSE fetch 等不走 axios 的请求也复用 */
export function refreshAccessToken(): Promise<string> {
  if (!refreshPromise) {
    refreshPromise = axios
      .post<ApiResult<RefreshResultVO>>('/api/auth/refresh', { refreshToken: getRefreshToken() })
      .then((res) => {
        const body = res.data
        if (body.code !== 200 || !body.data) {
          throw new ApiError(body.code ?? 40102, body.message ?? 'refresh failed')
        }
        setTokens(body.data.accessToken, body.data.refreshToken)
        return body.data.accessToken
      })
      .finally(() => {
        refreshPromise = null
      })
  }
  return refreshPromise
}

function redirectToLogin(): void {
  clearAuthStorage()
  void import('@/utils/authenticatedImageCache').then((m) => m.clearAuthenticatedImageCache())
  if (!window.location.pathname.startsWith('/login')) {
    window.location.href = '/login'
  }
}

async function handleBusinessCode(
  code: number,
  message: string,
  config?: AxiosRequestConfig,
): Promise<unknown> {
  // accessToken 过期：静默刷新后重放原请求（并发共享同一个刷新 promise）
  if (code === 40101 && config && !config._retried) {
    try {
      await refreshAccessToken()
    } catch {
      redirectToLogin()
      throw new ApiError(40102, '登录已过期，请重新登录')
    }
    config._retried = true
    return service.request(config)
  }

  if (code === 40100 || code === 40102) {
    redirectToLogin()
  } else if (!config?.silent) {
    ElMessage.error(code === 50000 ? '服务繁忙，请稍后重试' : message || '请求失败')
  }
  throw new ApiError(code, message)
}

/* ---------- 响应拦截：解包 {code,message,data} ---------- */
service.interceptors.response.use(
  (response: AxiosResponse) => {
    // blob（Excel 导出）原样返回整个 response，便于读取响应头文件名
    if (response.config.responseType === 'blob') {
      return response
    }
    const body = response.data as ApiResult | undefined
    if (body && body.code === 200) {
      return body.data as never
    }
    return handleBusinessCode(
      body?.code ?? 50000,
      body?.message ?? '服务繁忙，请稍后重试',
      response.config,
    ) as never
  },
  async (error: AxiosError) => {
    const body = error.response?.data as ApiResult | undefined
    if (body && typeof body.code === 'number') {
      return handleBusinessCode(body.code, body.message ?? '请求失败', error.config)
    }
    if (!error.config?.silent) {
      if (error.code === 'ECONNABORTED') {
        ElMessage.error('请求超时，请检查网络后重试')
      } else {
        ElMessage.error('网络异常，请稍后重试')
      }
    }
    return Promise.reject(error)
  },
)

/* ---------- 类型化便捷方法（拦截器已解包 data） ---------- */

export function get<T>(url: string, params?: object, config?: AxiosRequestConfig): Promise<T> {
  return service.get(url, { params, ...config }) as Promise<T>
}

export function post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
  return service.post(url, data, config) as Promise<T>
}

export function put<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
  return service.put(url, data, config) as Promise<T>
}

export function patch<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
  return service.patch(url, data, config) as Promise<T>
}

export function del<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
  return service.delete(url, config) as Promise<T>
}

/** multipart 上传（FormData 由 axios 自动设置 Content-Type） */
export function upload<T>(url: string, form: FormData): Promise<T> {
  return service.post(url, form) as Promise<T>
}

/** 二进制下载（Excel 导出） */
export function download(url: string, params?: object): Promise<AxiosResponse<Blob>> {
  return service.get(url, { params, responseType: 'blob' }) as unknown as Promise<AxiosResponse<Blob>>
}

/** 触发浏览器保存（从 Content-Disposition 解析文件名） */
export function saveBlobResponse(response: AxiosResponse<Blob>, fallbackName: string): void {
  const disposition = (response.headers['content-disposition'] as string | undefined) ?? ''
  let filename = fallbackName
  const utf8Match = /filename\*=(?:UTF-8'')?([^;]+)/i.exec(disposition)
  const plainMatch = /filename="?([^";]+)"?/i.exec(disposition)
  if (utf8Match?.[1]) {
    filename = decodeURIComponent(utf8Match[1])
  } else if (plainMatch?.[1]) {
    filename = decodeURIComponent(plainMatch[1])
  }
  const blobUrl = URL.createObjectURL(response.data)
  const link = document.createElement('a')
  link.href = blobUrl
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(blobUrl)
}

export default service
