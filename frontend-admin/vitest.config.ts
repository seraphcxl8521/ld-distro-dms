import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vitest/config'

// 测试配置：与 vite.config.ts 保持 @ 路径别名一致
export default defineConfig({
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  test: {
    include: ['src/**/*.spec.ts', 'src/**/*.test.ts'],
  },
})
