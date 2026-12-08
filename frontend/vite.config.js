import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // 화면 주소는 http://localhost:5173 으로 고정한다. 다른 프로그램이 5173을 쓰고 있으면 다른 번호로 바꾸지 않고 멈춘다.
    port: 5173,
    strictPort: true,
    // 화면이 부르는 /api/…(과 올린 그림 /files/…)를 서버(Spring Boot, 8080)로 넘긴다. 브라우저가 보기에는 화면과 서버가 같은 주소라서
    // 세션 쿠키·CSRF 쿠키가 그대로 오가고, 서버에 CORS 설정을 두지 않아도 된다(SecurityConfig 주석).
    proxy: {
      '/api': 'http://localhost:8080',
      '/files': 'http://localhost:8080',
    },
  },
})
