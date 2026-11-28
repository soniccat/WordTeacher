import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import pkg from './package.json'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  // relative base allows to host the page under any path (for example https://aglushkov.ru/docs/delete/)
  base: './',
  define: {
    __APP_VERSION__: JSON.stringify(pkg.version),
  },
})
