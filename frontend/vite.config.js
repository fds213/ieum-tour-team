import process from 'node:process'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// Docker Compose(frontend-dev)에서는 서비스 주소(http://backend-dev:8080)를 환경변수로 넘긴다.
// 환경변수가 없으면 기존 로컬 실행 값(http://localhost:8080)을 그대로 쓴다.
const apiProxyTarget = process.env.VITE_API_PROXY_TARGET || 'http://localhost:8080'

// 결제창에서 돌아온 조회 문자열은 브라우저만 쓴다. 개발 서버에도 경로만 넘긴다.
function protectCardReturn(server) {
  server.middlewares.use((req, res, next) => {
    const path = req.url.split('?')[0]
    if (/^\/reservations\/card-payment\/(success|fail)\/?$/i.test(path)) {
      req.url = path
      res.setHeader('Referrer-Policy', 'no-referrer')
      // Vite가 HTML에 no-cache를 지정한 뒤, 실제로 보내기 직전에 저장을 막는다.
      const writeHead = res.writeHead.bind(res)
      res.writeHead = (...args) => {
        res.setHeader('Cache-Control', 'no-store')
        return writeHead(...args)
      }
    }
    next()
  })
}

const cardReturn = {
  name: 'card-payment-return',
  configureServer: protectCardReturn,
  configurePreviewServer: protectCardReturn,
}

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), cardReturn],
  server: {
    // 화면 주소는 http://localhost:5173 으로 고정한다. 다른 프로그램이 5173을 쓰고 있으면 다른 번호로 바꾸지 않고 멈춘다.
    port: 5173,
    strictPort: true,
    // 화면이 부르는 /api/…(과 올린 그림 /files/…)를 서버(Spring Boot, 8080)로 넘긴다. 브라우저가 보기에는 화면과 서버가 같은 주소라서
    // 세션 쿠키·CSRF 쿠키가 그대로 오가고, 서버에 CORS 설정을 두지 않아도 된다(SecurityConfig 주석).
    proxy: {
      '/api': {
        target: apiProxyTarget, changeOrigin: true,
        // 연결 오류에 예약·주문 식별값을 남기지 않는다. 전송하는 주소는 바꾸지 않는다.
        configure(proxy) {
          proxy.on('error', (_, req) => {
            const path = req.url.split('?')[0]
            if (path.includes('%') || /\/card-(payments|cancellations)(\/|$)/.test(path)) {
              req.url = '/api'
            }
          })
        },
      },
      '/files': apiProxyTarget,
      // 소셜 로그인 복귀 주소를 만들 때 브라우저가 보낸 Host(포트 포함)를 쓴다.
      '/oauth2': { target: apiProxyTarget, changeOrigin: false },
      '/login/oauth2': {
        target: apiProxyTarget, changeOrigin: false,
        // 서버 연결에 실패해도 Vite 오류 로그에 인증 코드가 남지 않게 한다.
        configure(proxy) {
          proxy.on('error', (_, req) => { req.url = '/login/oauth2' })
        },
      },
    },
  },
})
