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

const { CustomerLayout, SiteHeader } = await vite.ssrLoadModule('/src/layouts/CustomerLayout.jsx')

const collections = [{ id: 9, name: '추천 상품' }, { id: 3, name: '가성비 상품' }]
const headerProps = {
  collections,
  domesticCategory: { id: 1, name: '국내여행' },
  activityCategory: { id: 16, name: '체험' },
  settings: { cityTourUrl: 'https://example.com/city-tour' },
}

// 주소 이동에 필요한 라우터 안에서 첫 화면을 그린다.
function render(component, props) {
  return renderToStaticMarkup(createElement(MemoryRouter, null, createElement(component, props)))
}

// 머리글에서 상품 메뉴 영역만 꺼낸다.
function productMenu(props) {
  const html = render(SiteHeader, props)
  const menu = html.match(/<nav\b[^>]*aria-label="상품 메뉴"[^>]*>(.*?)<\/nav>/s)?.[1]
  assert.ok(menu, '머리글에 상품 메뉴가 있어야 한다')
  return menu
}

// 펼친 목록 안의 링크를 빼고 상품 메뉴 줄의 이름을 순서대로 읽는다.
function menuLabels(menu) {
  const row = menu.replace(/<ul\b.*?<\/ul>/gs, '')
  return Array.from(row.matchAll(/<(?:a|button)\b[^>]*>([^<]+)/g), ([, name]) => name.trim())
}

test('상품 메뉴에서 기획전은 국내여행 체험과 시티투어 사이에 있다', () => {
  assert.deepEqual(menuLabels(productMenu(headerProps)), [
    '자유여행', '패키지', '국내여행 › 체험', '기획전', '시티투어',
  ])
})

test('기획전 단추는 처음에 접혀 있고 연결된 목록에 묶음 링크가 받은 순서대로 들어 있다', () => {
  const html = productMenu(headerProps)
  const button = html.match(/<button\b[^>]*>/)?.[0]
  const list = html.match(/<ul\b[^>]*>.*?<\/ul>/s)?.[0]

  assert.match(html, /<button\b[^>]*>기획전/)
  assert.match(button, /type="button"/)
  assert.match(button, /aria-expanded="false"/)
  const controls = button.match(/aria-controls="([^"]+)"/)?.[1]
  assert.ok(controls)
  assert.match(list, /<ul\b[^>]*\bhidden\b/)
  assert.equal(list.match(/<ul\b[^>]*\bid="([^"]+)"/)?.[1], controls)
  assert.deepEqual(
    Array.from(list.matchAll(/<a\b[^>]*href="([^"]+)"[^>]*>([^<]+)<\/a>/g), ([, href, name]) => [href, name]),
    [['/products?collectionId=9', '추천 상품'], ['/products?collectionId=3', '가성비 상품']],
  )
})

test('체험과 시티투어가 없어도 기획전은 보인다', () => {
  assert.deepEqual(menuLabels(productMenu({ collections })), ['자유여행', '패키지', '기획전'])
})

test('묶음이 없으면 상품 메뉴에 기획전만 보이지 않는다', () => {
  const menu = productMenu({ ...headerProps, collections: [] })
  assert.deepEqual(menuLabels(menu), ['자유여행', '패키지', '국내여행 › 체험', '시티투어'])
  assert.doesNotMatch(menu, /기획전|collectionId=/)
})

test('묶음 목록을 받기 전에도 자유여행과 패키지, 상품 검색은 보이고 기획전은 보이지 않는다', () => {
  const html = render(CustomerLayout)
  assert.doesNotMatch(html, /기획전/)
  assert.match(html, /자유여행/)
  assert.match(html, /패키지/)
  assert.match(html, /상품 검색/)
})
