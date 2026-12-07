import { defineStore } from 'pinia'
import { ref } from 'vue'

/**
 * Theme sáng/tối (DS v2.0 light mode, 07/12/2026).
 * Mặc định dark; lựa chọn lưu localStorage `app.theme` và áp qua thuộc
 * tính `data-theme` trên <html> — tokens.css định nghĩa block
 * `:root[data-theme='light']` ghi đè token màu/bóng/viền.
 * public/theme-init.js đọc cùng key này trước khi render để tránh nháy.
 */

export type AppTheme = 'dark' | 'light'

export const THEME_KEY = 'app.theme'

function readStoredTheme(): AppTheme {
  try {
    return localStorage.getItem(THEME_KEY) === 'light' ? 'light' : 'dark'
  } catch {
    return 'dark'
  }
}

function applyTheme(theme: AppTheme) {
  document.documentElement.dataset.theme = theme
}

export const useThemeStore = defineStore('theme', () => {
  const theme = ref<AppTheme>(readStoredTheme())
  applyTheme(theme.value)

  function setTheme(next: AppTheme) {
    theme.value = next
    applyTheme(next)
    try {
      localStorage.setItem(THEME_KEY, next)
    } catch {
      /* non-critical — theme vẫn áp cho phiên hiện tại */
    }
  }

  function toggleTheme() {
    setTheme(theme.value === 'light' ? 'dark' : 'light')
  }

  return { theme, setTheme, toggleTheme }
})
