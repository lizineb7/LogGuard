import { fileURLToPath } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import { mockApi } from './mock/mockApi'

// LogGuard Console (React UI).
// - `npm run build` (run by Maven) writes the app to ../target/frontend; Maven packs it into ROOT.war.
// - `npm run dev` serves it on http://localhost:5173 with hot reload, and forwards /api and /ws to the platform
//   on :8080 (docker compose), so the session cookie and the WebSocket work as in production.
// - `npm run dev:mock` serves it with a fake API (mock/mockApi.ts, sample data of the design): no Docker needed.
export default defineConfig(({ mode }) => ({
  plugins: [react(), tailwindcss(), ...(mode === 'mock' ? [mockApi()] : [])],
  build: {
    outDir: fileURLToPath(new URL('../target/frontend', import.meta.url)),
    emptyOutDir: true,
    chunkSizeWarningLimit: 900,
  },
  server: {
    port: 5173,
    proxy:
      mode === 'mock'
        ? undefined
        : {
            '/api': 'http://localhost:8080',
            '/ws': { target: 'ws://localhost:8080', ws: true },
          },
  },
}))
