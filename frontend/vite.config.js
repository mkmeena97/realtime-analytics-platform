/// <reference types="vitest/config" />
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// In development the browser talks only to Vite (http://localhost:5173). Vite forwards the API,
// login and logout paths to the API Gateway, so the session cookie stays on one origin.
// The Host header is kept, so the gateway builds login redirects for localhost:5173.
const gateway = { target: 'http://localhost:8065', changeOrigin: false, xfwd: true }

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      '/api/live': { ...gateway, ws: true },
      '/api': gateway,
      '/oauth2': gateway,
      '/login/oauth2': gateway,
      '/logout': gateway,
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: './src/setupTests.js',
  },
})
