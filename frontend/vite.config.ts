import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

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
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
      '/upload': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
