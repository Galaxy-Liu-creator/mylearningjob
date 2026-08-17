import { beforeEach, describe, expect, it } from 'vitest'
import {
  clearAuthStorage,
  getAccessToken,
  getRefreshToken,
  getStoredUser,
  setStoredUser,
  setTokens,
} from '@/utils/auth'
import type { UserVO } from '@/types/api'

const user = { id: 1, username: 'learner', role: 'ROLE_USER' } as UserVO

describe('登录状态持久化', () => {
  beforeEach(() => clearAuthStorage())

  it('勾选记住登录后写入 localStorage', () => {
    setTokens('access', 'refresh', true)
    setStoredUser(user, true)
    expect(localStorage.getItem('ea_access_token')).toBe('access')
    expect(sessionStorage.getItem('ea_access_token')).toBeNull()
    expect(getStoredUser()?.username).toBe('learner')
  })

  it('未勾选时只保留在当前浏览器会话', () => {
    setTokens('access', 'refresh', false)
    setStoredUser(user, false)
    expect(sessionStorage.getItem('ea_refresh_token')).toBe('refresh')
    expect(localStorage.getItem('ea_refresh_token')).toBeNull()
  })

  it('刷新令牌轮换后继续使用原存储位置', () => {
    setTokens('old-access', 'old-refresh', false)
    setTokens('new-access', 'new-refresh')
    expect(sessionStorage.getItem('ea_access_token')).toBe('new-access')
    expect(localStorage.getItem('ea_access_token')).toBeNull()
    expect(getAccessToken()).toBe('new-access')
    expect(getRefreshToken()).toBe('new-refresh')
  })

  it('切换持久化策略时清理旧会话，注销时清理两处', () => {
    setTokens('remembered', 'remembered-refresh', true)
    setStoredUser(user, true)
    setTokens('session', 'session-refresh', false)
    setStoredUser(user, false)
    expect(localStorage.getItem('ea_access_token')).toBeNull()
    clearAuthStorage()
    expect(getAccessToken()).toBe('')
    expect(getStoredUser()).toBeNull()
  })
})
