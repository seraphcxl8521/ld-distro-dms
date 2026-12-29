import { defineConfig } from 'vite'
import uni from '@dcloudio/vite-plugin-uni'

export default defineConfig({
  plugins: [uni()],
  publicDir: 'public',
  server: {
    port: 5174,
  },
})
