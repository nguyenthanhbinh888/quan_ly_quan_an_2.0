import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

// https://vite.dev/config/
export default defineConfig(({ mode }) => ({
  plugins: [react()],
  envDir: '..',
  server: {
    port: 3000,
    open: false,
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:' + (loadEnv(mode, '..', 'PORT').PORT || '8080'),
        changeOrigin: true,
      },
    },
  }
}))
