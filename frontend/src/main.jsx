import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css' // 전역 CSS(색·글꼴·기본 모양)
import App from './App.jsx' // 주소별 화면(라우터)

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
