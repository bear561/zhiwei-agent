import { defineConfig } from 'vitest/config'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) }
  },
  test: {
    // DOMPurify / markdown 渲染依赖 DOM；jsdom 同时提供 sessionStorage
    environment: 'jsdom',
    include: ['src/**/*.test.js']
  }
})
