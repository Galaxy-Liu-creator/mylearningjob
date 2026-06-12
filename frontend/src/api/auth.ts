import { post } from '@/utils/request'
import type { LoginDTO, LoginResultVO, RefreshResultVO, RegisterDTO } from '@/types/api'

/** 1.1 注册 */
export function register(data: RegisterDTO): Promise<null> {
  return post<null>('/api/auth/register', data)
}

/** 1.2 登录 */
export function login(data: LoginDTO): Promise<LoginResultVO> {
  return post<LoginResultVO>('/api/auth/login', data)
}

/** 1.3 刷新 token（常规情况由 request.ts 拦截器静默调用） */
export function refresh(refreshToken: string): Promise<RefreshResultVO> {
  return post<RefreshResultVO>('/api/auth/refresh', { refreshToken })
}

/** 1.4 注销 */
export function logout(): Promise<null> {
  return post<null>('/api/auth/logout')
}
