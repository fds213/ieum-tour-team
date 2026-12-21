import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { after, test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { createServer } from 'vite'
import { getCollections, getMain, getProducts } from '../src/api/product.js'
import { collectionsMock, mainMock, productListMock } from '../src/mocks/product.js'

const vite = await createServer({
  configFile: false,
  plugins: [react()],
  server: { middlewareMode: true, ws: false },
  appType: 'custom',
})
after(() => vite.close())

const { ProductList } = await vite.ssrLoadModule('/src/pages/product/ProductList.jsx')

test('일반 실행에서는 메인 상품 묶음을 실제 서버에서 읽는다', async (t) => {
  const data = { collections: [], upcomingDepartures: [], notices: [] }
  const fetch = t.mock.method(globalThis, 'fetch', async () => Response.json({ success: true, data }))

  assert.deepEqual(await getMain(), data)
  assert.deepEqual(fetch.mock.calls.map(({ arguments: [path] }) => path), ['/api/main'])
})

test('가짜 메인도 묶음별 전체 보기와 같은 상품을 같은 순서로 보여 준다', () => {
  const now = new Date('2026-12-01T03:00:00Z')
  const main = mainMock(now)
  const products = productListMock({ collectionId: 1, size: 8 }, now).content

  assert.deepEqual(main.collections, [{ id: 1, name: '추천 상품', products }])
  assert.deepEqual(products.map(({ id }) => id), [3, 1, 7])
  assert.ok(main.upcomingDepartures.length <= 8)
  assert.ok(main.notices.length <= 5)
})

test('기획전 목록과 상품 목록을 실제 API 주소로 각각 요청한다', async (t) => {
  const fetch = t.mock.method(globalThis, 'fetch', async () => Response.json({ success: true, data: [] }))

  await getCollections()
  await getProducts({ collectionId: 1, categoryId: 11, page: 0 })

  assert.deepEqual(fetch.mock.calls.map(({ arguments: [path] }) => path), [
    '/api/collections',
    '/api/products?collectionId=1&categoryId=11&page=0',
  ])
})

test('가짜 데이터의 기획전 목록은 예시 상품과 묶음 순서를 사용한다', () => {
  assert.deepEqual(collectionsMock(), [{ id: 1, name: '추천 상품' }])
  assert.deepEqual(productListMock({ collectionId: '1' }).content.map(({ id }) => id), [3, 1, 7])
  const unknown = productListMock({ collectionId: '9999' })
  assert.deepEqual(unknown.content, [])
  assert.equal(unknown.page.totalElements, 0)
})

test('가짜 상품 검색은 true와 문자열 true에만 테마를 적용하고 검색어도 함께 확인한다', () => {
  const now = new Date('2026-12-01T03:00:00Z')
  const all = productListMock({}, now)
  for (const theme of [false, 'false']) {
    assert.deepEqual(productListMock({ theme }, now), all)
  }
  for (const theme of [true, 'true']) {
    const { content } = productListMock({ theme }, now)
    assert.deepEqual(content.map(({ countryRegion }) => countryRegion).sort(), ['다낭', '전주', '제주'])
    const matches = productListMock({ theme, q: '다낭' }, now)
    assert.deepEqual(matches.content.map(({ name }) => name), ['호이안 등불과 다낭 풀빌라 허니문'])
  }
})

test('가짜 상품 검색은 잘못된 출발일과 귀환일을 빈 결과와 구분한다', () => {
  const now = new Date('2026-12-16T01:34:00Z')
  const base = { productType: 'ACTIVITY', date: '2026-12-19' }
  for (const field of ['date', 'returnDate']) {
    for (const value of ['2027-02-30', '2027-2-03']) {
      assert.throws(() => productListMock({ ...base, [field]: value }, now), {
        status: 400,
        code: 'INVALID_INPUT',
        fieldErrors: [{ field, reason: '실제 날짜를 YYYY-MM-DD 형식으로 입력해 주세요.' }],
      })
    }
  }
  assert.deepEqual(productListMock({ ...base, returnDate: '2026-12-20' }, now).content, [])
  assert.deepEqual(productListMock({ ...base, returnDate: '' }, now), productListMock(base, now))
})

test('가짜 상품 검색의 귀환일은 당일 체험을 포함하고 기존 arrival은 체험을 제외한다', () => {
  const now = new Date('2026-12-16T01:34:00Z')
  const date = '2026-12-19'
  const conditions = { productType: 'ACTIVITY', date }
  const departing = productListMock(conditions, now).content
  assert.ok(departing.length > 0)
  assert.ok(departing.every(({ days }) => days === 1))
  assert.deepEqual(productListMock({ ...conditions, returnDate: date }, now).content, departing)
  assert.deepEqual(productListMock({ ...conditions, returnDate: '2026-12-20' }, now).content, [])
  assert.deepEqual(productListMock({ ...conditions, arrival: date }, now).content, [])
})

test('기획전 목록은 기본 제목을 쓰고 정렬 링크에 묶음 번호를 유지한다', () => {
  const html = renderToStaticMarkup(
    createElement(
      MemoryRouter,
      { initialEntries: ['/products?collectionId=9999&q=제주&page=2'] },
      createElement(ProductList),
    ),
  )

  assert.match(html, /<h1>기획전 상품<\/h1>/)
  const link = html.match(/href="([^"]+)"[^>]*>낮은 가격순<\/a>/)?.[1]
  assert.ok(link)
  const url = new URL(link.replaceAll('&amp;', '&'), 'http://localhost')
  assert.equal(url.searchParams.get('collectionId'), '9999')
  assert.equal(url.searchParams.get('q'), '제주')
  assert.equal(url.searchParams.get('sort'), 'price-asc')
  assert.equal(url.searchParams.has('page'), false)
})

// 이벤트 탭 주소(C-05)와 이벤트 상세(C-06)를 차례로 그린다.
async function renderPromotions(server) {
  const { Promotions, PromotionEventDetail } = await server.ssrLoadModule('/src/pages/product/Promotions.jsx')
  return ['/promotions?tab=events&status=upcoming', '/promotions/events/jeju-trip'].map((url) => renderToStaticMarkup(
    createElement(MemoryRouter, { initialEntries: [url] }, createElement(Routes, null,
      createElement(Route, { path: '/promotions', element: createElement(Promotions) }),
      createElement(Route, { path: '/promotions/events/:eventId', element: createElement(PromotionEventDetail) })))))
}

test('이벤트 탭과 상세는 가짜 데이터로 돌 때만 보이고 실제 서버에서는 기획전만 남는다', async (t) => {
  const mock = await createServer({
    configFile: false, mode: 'mock', cacheDir: 'node_modules/.vite-promotions', plugins: [react()], server: { middlewareMode: true, ws: false },
  })
  t.after(() => mock.close())
  for (const [server, shown] of [[vite, false], [mock, true]]) {
    const [list, detail] = await renderPromotions(server)
    assert.match(list, /<h1>기획전·이벤트<\/h1>/)
    for (const text of ['기획전과 이벤트', '이벤트 상태', '오사카 여행 주간']) assert.equal(list.includes(text), shown, text)
    assert.match(detail, shown ? /제주 여행 준비 이벤트/ : /페이지를 찾을 수 없습니다/)
  }
  assert.doesNotMatch(await readFile('src/pages/product/Promotions.jsx', 'utf8'), /mocks\/|import\.meta\.env/)
})
