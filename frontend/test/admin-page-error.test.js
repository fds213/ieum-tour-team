import assert from 'node:assert/strict'
import { after, test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { createServer } from 'vite'

const vite = await createServer({
  configFile: false,
  plugins: [react()],
  server: { middlewareMode: true, ws: false },
  appType: 'custom',
})
after(() => vite.close())

const { AdminLayout } = await vite.ssrLoadModule('/src/layouts/AdminLayout.jsx')
const { PageErrorBoundary } = await vite.ssrLoadModule('/src/components/PageErrorBoundary.jsx')

// 서버에서 HTML을 만들 때는 React가 오류를 잡지 않으므로, 오류를 받은 직후의 상태로 그린다.
function simulateError(t) {
  const render = PageErrorBoundary.prototype.render
  t.mock.method(PageErrorBoundary.prototype, 'render', function () {
    this.state = PageErrorBoundary.getDerivedStateFromError(new Error('내부 오류 내용'))
    return render.call(this)
  })
}

test('관리자 본문에만 오류 안내와 다시 시도가 보이고 메뉴를 계속 쓸 수 있다', (t) => {
  simulateError(t)
  const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(AdminLayout)))
  assert.match(html, /<nav[^>]*aria-label="관리자 메뉴"/)
  assert.match(html, /href="\/admin\/products"/)
  const main = html.match(/<main\b[^>]*>(.*?)<\/main>/s)?.[1]
  assert.match(main, /role="alert"/)
  assert.match(main, /화면을 불러오지 못했습니다/)
  assert.match(main, /새로고침/)
  assert.match(main, /관리자 메뉴/)
  assert.match(main, /<button[^>]*>다시 시도<\/button>/)
  assert.doesNotMatch(html, /내부 오류 내용|상담 전화/)
})

test('고객용 기본 안내는 상담 전화를 그대로 안내한다', (t) => {
  simulateError(t)
  const html = renderToStaticMarkup(createElement(PageErrorBoundary))
  assert.match(html, /계속되면 상담 전화로 알려 주세요/)
  assert.doesNotMatch(html, /내부 오류 내용|관리자 메뉴|새로고침/)
})
