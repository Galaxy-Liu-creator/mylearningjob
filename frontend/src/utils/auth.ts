import type { UserVO } from '@/types/api'

const ACCESS_KEY = 'ea_access_token'
const REFRESH_KEY = 'ea_refresh_token'
const USER_KEY = 'ea_user'

type AuthPersistence = 'local' | 'session'

function storageFor(persistence: AuthPersistence): Storage {
  return persistence === 'local' ? localStorage : sessionStorage
}

function currentPersistence(): AuthPersistence {
  return sessionStorage.getItem(ACCESS_KEY) || sessionStorage.getItem(REFRESH_KEY)
    ? 'session'
    : 'local'
}

function readFromActiveStorage(key: string): string {
  return sessionStorage.getItem(key) ?? localStorage.getItem(key) ?? ''
}

function removeKeys(storage: Storage): void {
  storage.removeItem(ACCESS_KEY)
  storage.removeItem(REFRESH_KEY)
  storage.removeItem(USER_KEY)
}

export function getAccessToken(): string {
  return readFromActiveStorage(ACCESS_KEY)
}

export function getRefreshToken(): string {
  return readFromActiveStorage(REFRESH_KEY)
}

export function setTokens(accessToken: string, refreshToken: string, remember?: boolean): void {
  const persistence = remember === undefined ? currentPersistence() : remember ? 'local' : 'session'
  const target = storageFor(persistence)
  const stale = storageFor(persistence === 'local' ? 'session' : 'local')
  stale.removeItem(ACCESS_KEY)
  stale.removeItem(REFRESH_KEY)
  target.setItem(ACCESS_KEY, accessToken)
  target.setItem(REFRESH_KEY, refreshToken)
}

export function getStoredUser(): UserVO | null {
  const raw = readFromActiveStorage(USER_KEY)
  if (!raw) return null
  try {
    return JSON.parse(raw) as UserVO
  } catch {
    return null
  }
}

export function setStoredUser(user: UserVO | null, remember?: boolean): void {
  if (user) {
    const persistence = remember === undefined ? currentPersistence() : remember ? 'local' : 'session'
    const target = storageFor(persistence)
    const stale = storageFor(persistence === 'local' ? 'session' : 'local')
    stale.removeItem(USER_KEY)
    target.setItem(USER_KEY, JSON.stringify(user))
  } else {
    localStorage.removeItem(USER_KEY)
    sessionStorage.removeItem(USER_KEY)
  }
}

export function clearAuthStorage(): void {
  removeKeys(localStorage)
  removeKeys(sessionStorage)
}

export function getToken(): string {
  return getAccessToken()
}
