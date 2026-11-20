import { del, get, post } from '@/utils/request'
import type { LoginDTO, LoginResultVO, RefreshResultVO, RegisterDTO } from '@/types/api'

/** 1.1 注册 */
export function register(data: RegisterDTO): Promise<null> {
  return post<null>('/api/auth/register', data)
}

export function requestRegistrationCode(email: string): Promise<{ expiresIn: number; retryAfter: number }> {
  return post('/api/auth/register/email-code', { email })
}

export function requestPhoneRegistrationCode(phone: string): Promise<{ verificationId: string; expiresIn: number; retryAfter: number }> {
  return post('/api/auth/register/phone-code', { phone })
}

export function registerPhone(data: Omit<RegisterDTO, 'email'> & { phone: string; verificationId: string }): Promise<null> {
  return post<null>('/api/auth/register/phone', data)
}

export function registrationOptions(): Promise<{ phoneRegistrationEnabled: boolean }> {
  return get('/api/auth/register/options')
}

export interface SliderChallenge {
  challengeId: string
  background: string
  piece: string
  width: number
  height: number
  pieceSize: number
  y: number
  expiresIn: number
}

export function createSliderChallenge(requestId: string): Promise<SliderChallenge> {
  return post('/api/auth/register/slider', { requestId })
}

export function verifySliderChallenge(challengeId: string, requestId: string, offset: number): Promise<null> {
  return post('/api/auth/register/slider/verify', { challengeId, requestId, offset })
}

export function registerAccount(data: { username: string; password: string; nickname?: string; requestId: string; challengeId: string; phone?: string }): Promise<null> {
  return post('/api/auth/register/account', data)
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
