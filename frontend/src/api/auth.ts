import { del, get, post } from '@/utils/request'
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

export interface AuthSessionVO {
  sid: string
  device: string
  ipAddress?: string
  createdAt: string
  lastActiveAt: string
  expiresAt: string
  current: boolean
}

export function requestPasswordReset(email: string): Promise<null> {
  return post<null>('/api/auth/password-reset/request', { email })
}

export function verifyPasswordResetCode(email: string, code: string): Promise<{ ticket: string }> {
  return post<{ ticket: string }>('/api/auth/password-reset/verify', { email, code })
}

export function confirmPasswordReset(
  ticket: string,
  newPassword: string,
  confirmPassword: string,
): Promise<null> {
  return post<null>('/api/auth/password-reset/confirm', { ticket, newPassword, confirmPassword })
}

export function getAuthSessions(): Promise<AuthSessionVO[]> {
  return get<AuthSessionVO[]>('/api/auth/sessions')
}

export function revokeAuthSession(sid: string): Promise<null> {
  return del<null>(`/api/auth/sessions/${sid}`)
}

export function revokeAllAuthSessions(): Promise<null> {
  return del<null>('/api/auth/sessions')
}
