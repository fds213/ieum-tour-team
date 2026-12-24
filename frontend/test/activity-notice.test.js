import assert from 'node:assert/strict'
import { test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { createServer } from 'vite'

test('C-42 주소를 바로 열면 면책·건강 안내와 신청서로 돌아가는 방법이 보이고 설문은 없다', async (t) => {
  const vite = await createServer({
    configFile: false,
    plugins: [react()],
    server: { middlewareMode: true, ws: false },
    appType: 'custom',
  })
  t.after(() => vite.close())
  const { default: App } = await vite.ssrLoadModule('/src/App.jsx')
  // 브라우저 대신 메모리에 새 탭의 주소를 두고 앱에 등록된 경로와 고객 화면을 함께 그린다.
  const html = renderToStaticMarkup(
    createElement(MemoryRouter, { initialEntries: ['/activity-notice'] }, App().props.children),
  )
  const article = html.match(/<article\b.*?<\/article>/s)?.[0] ?? ''
  assert.match(article, /<h1[^>]*>체험 면책·건강 안내<\/h1>/)
  assert.match(article, /모든 체험에 공통으로 쓰는 안내입니다\./)
  assert.doesNotMatch(article, /\[가정\]/)
  assert.match(article, /<h2[^>]*>면책 안내<\/h2>/)
  assert.match(article, /<h2[^>]*>건강 안내<\/h2>/)
  assert.match(article, /원래 신청서에서 동의/)
  assert.match(article, /href="\/support"/)
  assert.doesNotMatch(article, /<(input|textarea|select)\b/)
})
