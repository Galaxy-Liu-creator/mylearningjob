import { defineStore } from 'pinia'
import * as authApi from '@/api/auth'
import * as userApi from '@/api/user'
import type { LoginResultVO, UserVO } from '@/types/api'
import {
  clearAuthStorage,
  getAccessToken,
  getRefreshToken,
  getStoredUser,
  setStoredUser,
  setTokens,
} from '@/utils/auth'
import { clearAuthenticatedImageCache } from '@/utils/authenticatedImageCache'

export const useUserStore = defineStore('user', {
  state: () => ({
    accessToken: getAccessToken(),
    refreshToken: getRefreshToken(),
    userInfo: getStoredUser() as UserVO | null,
  }),

  getters: {
    isLoggedIn: (state) => Boolean(state.accessToken),
    isAdmin: (state) => state.userInfo?.role === 'ROLE_ADMIN',
    displayName: (state) => state.userInfo?.nickname || state.userInfo?.username || '同学',
  },

  actions: {
    setAuth(payload: LoginResultVO, remember = false) {
      if (this.userInfo?.id && this.userInfo.id !== payload.user.id) {
        clearAuthenticatedImageCache()
      }
      this.accessToken = payload.accessToken
      this.refreshToken = payload.refreshToken
      this.userInfo = payload.user
      setTokens(payload.accessToken, payload.refreshToken, remember)
      setStoredUser(payload.user, remember)
    },

    setUser(user: UserVO) {
      this.userInfo = user
      setStoredUser(user)
    },

    async fetchMe() {
      const user = await userApi.getMe()
      this.setUser(user)
      return user
    },

    async logout() {
      try {
        await authApi.logout()
      } catch {
        // 即便注销接口失败也要清本地态
      }
      this.clear()
    },

    clear() {
      clearAuthenticatedImageCache()
      this.accessToken = ''
      this.refreshToken = ''
      this.userInfo = null
      clearAuthStorage()
    },
  },
})
