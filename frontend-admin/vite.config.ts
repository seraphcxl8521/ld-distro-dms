import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: false,
      },
      '/.well-known': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true,
      },
      '/oauth/authorize': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: false,
      },
      '/oauth/token': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true,
      },
      '/oauth/register': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true,
      },
      '/oauth/revoke': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true,
      },
      '/mcp': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true,
      },
    },
  },
})
