import { defineConfig } from 'vite'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import vue from '@vitejs/plugin-vue'

const root = path.dirname(fileURLToPath(import.meta.url))
const proxy = { '/api': { target: process.env.WUYE_BACKEND || 'http://127.0.0.1:8081', changeOrigin: true } }

// RuoYi-Vue3: same-origin API in both dev and production. No API credentials in the bundle.
export default defineConfig({
  base: '/',
  plugins: [vue()],
  resolve: { alias: { '~': root, '@': path.resolve(root, 'src') } },
  build: { sourcemap: false, outDir: 'dist', assetsDir: 'assets', chunkSizeWarningLimit: 2000 },
  server: { host: '127.0.0.1', port: 5173, strictPort: true, proxy },
  preview: { host: '127.0.0.1', port: 4173, strictPort: true, proxy }
})
