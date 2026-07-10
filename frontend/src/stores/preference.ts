import { defineStore } from 'pinia'

export type ThemePreference = 'system' | 'light' | 'dark'
export type FontScale = 's' | 'm' | 'l' | 'xl'

const THEME_KEY = 'ea_theme'
const FONT_KEY = 'ea_font_scale'

/** 四档字号 → 整站 zoom 缩放（微信"字体大小"同款行为） */
export const FONT_SCALE_MAP: Record<FontScale, number> = { s: 0.9, m: 1, l: 1.1, xl: 1.2 }

function readTheme(): ThemePreference {
  const v = localStorage.getItem(THEME_KEY)
  return v === 'light' || v === 'dark' ? v : 'system'
}

function readFontScale(): FontScale {
  const v = localStorage.getItem(FONT_KEY)
  return v === 's' || v === 'l' || v === 'xl' ? v : 'm'
}

export const usePreferenceStore = defineStore('preference', {
  state: () => ({
    theme: readTheme(),
    fontScale: readFontScale(),
    systemDark: window.matchMedia('(prefers-color-scheme: dark)').matches,
  }),

  getters: {
    effectiveDark: (state) =>
      state.theme === 'dark' || (state.theme === 'system' && state.systemDark),
  },

  actions: {
    /** 应用入口调用一次：挂系统主题监听并应用当前偏好 */
    init() {
      window
        .matchMedia('(prefers-color-scheme: dark)')
        .addEventListener('change', (e) => {
          this.systemDark = e.matches
          this.apply()
        })
      this.apply()
    },

    setTheme(theme: ThemePreference) {
      this.theme = theme
      localStorage.setItem(THEME_KEY, theme)
      this.apply()
    },

    /** 顶栏快捷切换：点按 = 显式设 light/dark（覆盖"跟随系统"） */
    toggleDark() {
      this.setTheme(this.effectiveDark ? 'light' : 'dark')
    },

    setFontScale(scale: FontScale) {
      this.fontScale = scale
      localStorage.setItem(FONT_KEY, scale)
      this.apply()
    },

    apply() {
      document.documentElement.classList.toggle('dark', this.effectiveDark)
      document.documentElement.style.setProperty('--ea-zoom', String(FONT_SCALE_MAP[this.fontScale]))
    },
  },
})
