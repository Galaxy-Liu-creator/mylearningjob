import { defineStore } from 'pinia'

export type ThemePreference = 'system' | 'light' | 'dark'
export type FontScale = 's' | 'm' | 'l' | 'xl'

const THEME_KEY = 'ea_theme'
const FONT_KEY = 'ea_font_scale'
const PRACTICE_COUNT_KEY = 'ea_practice_count'
const AUTO_ADVANCE_KEY = 'ea_auto_advance'
const DAILY_GOAL_KEY = 'ea_daily_goal'

/** 练习默认题数可选档位 */
export const PRACTICE_COUNT_OPTIONS = [10, 20, 30] as const
/** 每日目标可选档位 */
export const DAILY_GOAL_OPTIONS = [10, 20, 30, 50] as const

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

function readNumberOption(key: string, options: readonly number[], fallback: number): number {
  const v = Number(localStorage.getItem(key))
  return options.includes(v) ? v : fallback
}

function readAutoAdvance(): boolean {
  return localStorage.getItem(AUTO_ADVANCE_KEY) === '1'
}

export const usePreferenceStore = defineStore('preference', {
  state: () => ({
    theme: readTheme(),
    fontScale: readFontScale(),
    systemDark: window.matchMedia('(prefers-color-scheme: dark)').matches,
    /** 练习默认题数 */
    practiceCount: readNumberOption(PRACTICE_COUNT_KEY, PRACTICE_COUNT_OPTIONS, 10),
    /** 答对后自动跳下一题 */
    autoAdvance: readAutoAdvance(),
    /** 每日目标题数 */
    dailyGoal: readNumberOption(DAILY_GOAL_KEY, DAILY_GOAL_OPTIONS, 20),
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

    setPracticeCount(count: number) {
      this.practiceCount = count
      localStorage.setItem(PRACTICE_COUNT_KEY, String(count))
    },

    setAutoAdvance(enabled: boolean) {
      this.autoAdvance = enabled
      localStorage.setItem(AUTO_ADVANCE_KEY, enabled ? '1' : '0')
    },

    setDailyGoal(goal: number) {
      this.dailyGoal = goal
      localStorage.setItem(DAILY_GOAL_KEY, String(goal))
    },

    apply() {
      document.documentElement.classList.toggle('dark', this.effectiveDark)
      document.documentElement.style.setProperty('--ea-zoom', String(FONT_SCALE_MAP[this.fontScale]))
    },
  },
})
