import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:443',
        changeOrigin: true,
        secure: false
      },
      '/files': {
        target: 'http://localhost:443',
        changeOrigin: true,
        secure: false
      },
      '/skill.md': {
        target: 'http://localhost:443',
        changeOrigin: true,
        secure: false
      }
    }
  }
})
