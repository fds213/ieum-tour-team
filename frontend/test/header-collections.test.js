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

const { AccountMenu, CustomerLayout, SiteHeader } = await vite.ssrLoadModule('/src/layouts/CustomerLayout.jsx')

const collections = [{ id: 9, name: '추천 상품' }, { id: 3, name: '가성비 상품' }]
const headerProps = {
  collections,
  categories: [
    { id: 1, name: '해외여행', children: [{ id: 21, name: '일본' }] },
    { id: 2, name: '국내여행', children: [
      { id: 3, name: '화성' }, { id: 12, name: '서울' }, { id: 7, name: '제주도' }, { id: 8, name: '체험' },
    ] },
  ],
  settings: { cityTourUrl: 'https://example.com/city-tour' },
}

function render(component, props) {
  return renderToStaticMarkup(createElement(MemoryRouter, null, createElement(component, props)))
}

function productMenu(props) {
  const html = render(SiteHeader, { previewUpcoming: false, ...props })
  const menu = html.match(/<nav\b[^>]*aria-label="상품 메뉴"[^>]*>(.*?)<\/nav>/s)?.[1]
  assert.ok(menu)
  return menu
}

function menuLabels(menu) {
  const row = menu.replace(/<section\b.*?<\/section>/gs, '')
  return Array.from(row.matchAll(/<(?:button|a)\b[^>]*>([^<]+)/g), ([, name]) => name.trim())
}

test('상품 메뉴는 해외여행, 국내여행, 투어·티켓, 기획전·이벤트 순서다', () => {
  assert.deepEqual(menuLabels(productMenu(headerProps)), ['해외여행', '국내여행', '투어·티켓', '기획전·이벤트'])
})

test('투어 옆 기획전·이벤트는 EVENT 표시가 있는 단일 링크다', () => {
  const html = productMenu(headerProps)
  const link = html.match(/<a\b[^>]*href="\/promotions"[^>]*>기획전·이벤트.*?<\/a>/s)?.[0] ?? ''
  assert.match(link, /EVENT/)
  assert.doesNotMatch(link, /aria-expanded|aria-controls|<svg/)
  assert.doesNotMatch(html, /data-menu="events"|collectionId=/)
})

test('기획전은 다른 공개 메뉴와 독립적이며 운영 미정 항목은 노출하지 않는다', () => {
  assert.deepEqual(menuLabels(productMenu({ collections })), ['해외여행', '기획전·이벤트'])
  const menu = productMenu({ ...headerProps, collections: [] })
  assert.deepEqual(menuLabels(menu), ['해외여행', '국내여행', '투어·티켓'])
  assert.doesNotMatch(menu, /기획전|collectionId=|입장권|숙박·펜션/)
})

test('여행지는 서버 ID로 연결되고, 국내여행과 투어에서 체험을 찾을 수 있다', () => {
  const html = productMenu(headerProps)
  assert.match(html, /href="\/products\?categoryId=21&amp;productType=PACKAGE"/)
  const domestic = html.match(/<section\b[^>]*data-menu="domestic"[^>]*>.*?<\/section>/s)?.[0]
  assert.match(domestic, /<button[^>]*aria-pressed="false"[^>]*><span>제주<\/span>/)
  assert.match(domestic, /<button[^>]*aria-pressed="false"[^>]*><span>체험<\/span>/)
  assert.match(domestic, /aria-pressed="true"[^>]*><span>내륙·섬.*?categoryId=3[^>]*>화성/s)
  const tours = html.match(/<section\b[^>]*data-menu="tours"[^>]*>.*?<\/section>/s)?.[0]
  assert.match(tours, /categoryId=8[^>]*>원데이클래스·체험/)
  assert.doesNotMatch(tours, /categoryId=3(?!\d)/)
  assert.match(tours, /target="_blank" rel="noopener noreferrer"/)

  const categories = [{ id: 1, name: '국내여행', children: [{ id: 3, name: '화성' }] }]
  assert.doesNotMatch(productMenu({ ...headerProps, categories }), /원데이클래스·체험/)
})

test('공개 상위 이름이 바뀌거나 중복돼도 상위와 하위의 실제 링크가 남는다', () => {
  const [, domestic] = headerProps.categories
  for (const categories of [
    [{ ...domestic, name: '국내 관광' }],
    [domestic, { id: 38, name: domestic.name, children: [{ id: 39, name: '문화 체험' }] }],
  ]) {
    const html = productMenu({ ...headerProps, categories })
    const panel = html.match(/<section\b[^>]*data-menu="categories"[^>]*>.*?<\/section>/s)?.[0]
    assert.ok(panel)
    const links = new Map(Array.from(panel.matchAll(/href="([^"]+)"[^>]*>([^<]+)/g), ([, href, label]) => [href, label]))
    for (const { id, name } of categories.flatMap((root) => [root, ...root.children])) {
      assert.equal(links.get(`/products?categoryId=${id}`), name)
    }
  }
})

test('해외 구분 불가, 조회 전·실패에도 카테고리 없는 상품 유형 링크를 쓸 수 있다', () => {
  const [overseas] = headerProps.categories
  for (const html of [
    render(CustomerLayout),
    productMenu({ categories: [] }),
    productMenu({ categories: [{ ...overseas, name: '해외 패키지' }] }),
    productMenu({ categories: [overseas, { ...overseas, id: 29 }] }),
  ]) {
    assert.match(html, /href="\/products\?productType=FREE"[^>]*>자유여행/)
    assert.match(html, /href="\/products\?productType=PACKAGE"[^>]*>패키지/)
  }
  assert.match(render(CustomerLayout), /(?:상품|통합) 검색/)
})

test('회원 메뉴는 확인 전에는 자리만, 비회원은 로그인 링크, 회원은 이름과 마이페이지·로그아웃을 보인다', () => {
  const menu = { active: null, regionId: (id) => id }
  const account = (name) => render(AccountMenu, { menu, name })
  assert.doesNotMatch(account(undefined), /로그인|님/)
  assert.match(account(null), /^<a\b[^>]*href="\/login"[^>]*>로그인<\/a>$/)
  const html = account('김여름')
  assert.match(html, /<button[^>]*aria-expanded="false"[^>]*><span><span[^>]*><span[^>]*>김여름<\/span> 님/)
  assert.match(html, /href="\/me\/reservations"[^>]*>마이페이지/)
  assert.match(html, /<button[^>]*>로그아웃<\/button>/)
  assert.doesNotMatch(html, /준비 중|href="\/login"/)
})
