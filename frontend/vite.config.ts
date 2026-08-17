import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

const apiTarget = process.env.VITE_API_TARGET || 'http://localhost:8080'

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  build: {
    rollupOptions: {
      output: {
        manualChunks: {
          // Vue 核心库
          'vue-vendor': ['vue', 'vue-router', 'pinia'],
          // UI 组件库
          'element-plus': ['element-plus'],
          // 图标库
          'icons': ['lucide-vue-next'],
          // 图表库（已经是独立 chunk，但显式声明更清晰）
          'echarts': ['echarts/core', 'echarts/charts', 'echarts/components', 'echarts/renderers'],
        },
      },
    },
    chunkSizeWarningLimit: 600, // 提高阈值到 600kB，echarts 优化后应低于此值
  },
  server: {
    port: 5173,
    // 端口被占时直接报错退出，而不是悄悄换端口——
    // 后端 CORS 白名单只放行 5173，换端口会导致所有 API 请求 403（前端表现为"网络异常"）
    strictPort: true,
    proxy: {
      '/api': {
        target: apiTarget,
        changeOrigin: true,
      },
      '/upload': {
        target: apiTarget,
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
    css: true,
    coverage: {
      provider: 'v8',
      reporter: ['text', 'html'],
      include: ['src/utils/csv.ts', 'src/components/auth/PasswordStrengthMeter.vue'],
      thresholds: { lines: 80, functions: 80, statements: 80, branches: 70 },
    },
  },
})
