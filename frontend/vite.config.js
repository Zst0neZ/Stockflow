import { fileURLToPath, URL } from 'node:url'

import {defineConfig, loadEnv} from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'

const envDir = fileURLToPath(new URL('./', import.meta.url))
const env = loadEnv('',envDir,'BACKEND_')

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    vue(),
    vueDevTools(),
  ],

  server:{
    proxy: {
      "/api":{
        target:env.BACKEND_URL ||"http://localhost:8080",
        changeOrigin:true
      }
    }
  },

  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
})
