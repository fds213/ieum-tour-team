import assert from 'node:assert/strict'
import { after, test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'
import { changeAdminProductStatus } from '../src/api/product.js'
import {
  adminItinerariesMock, adminProductEditMock, changeAdminProductStatusMock, productDetailMock,
  saveAdminItinerariesMock, updateAdminProductDetailMock, updateAdminProductMock,
} from '../src/mocks/product.js'

const vite = await createServer({
  configFile: false,
  plugins: [react()],
  server: { middlewareMode: true, ws: false },
  appType: 'custom',
})
after(() => vite.close())

const { ProductStatusMenu } = await vite.ssrLoadModule('/src/pages/admin/product/ProductStatusMenu.jsx')
const { AdminProductDetailForm } = await vite.ssrLoadModule('/src/pages/admin/product/AdminProductDetailForm.jsx')

test('판매상태는 화면에서 본 값과 바꿀 값만 상품별 PATCH로 보낸다', async (t) => {
  const request = { fromStatus: 'DRAFT', status: 'ON_SALE' }
  const fetch = t.mock.method(globalThis, 'fetch', async () => Response.json({ success: true, data: null }))
  const previous = Object.getOwnPropertyDescriptor(globalThis, 'document')
  Object.defineProperty(globalThis, 'document', { configurable: true, value: { cookie: 'XSRF-TOKEN=test' } })
  t.after(() => {
    if (previous) Object.defineProperty(globalThis, 'document', previous)
    else delete globalThis.document
  })
  assert.equal(await changeAdminProductStatus(7, request), null)
  const [url, options] = fetch.mock.calls[0].arguments
  assert.equal(url, '/api/admin/products/7/status')
  assert.equal(options.method, 'PATCH')
  assert.deepEqual(JSON.parse(options.body), request)
})

test('판매상태 메뉴에는 허용된 변경만 있고 보관을 풀면 판매중지다', () => {
  const expected = {
    DRAFT: ['ON_SALE', 'ARCHIVED'],
    ON_SALE: ['STOPPED', 'ARCHIVED'],
    STOPPED: ['ON_SALE', 'ARCHIVED'],
    ARCHIVED: ['STOPPED'],
  }
  for (const [status, moves] of Object.entries(expected)) {
    const html = renderToStaticMarkup(createElement(ProductStatusMenu, { product: { name: '여행', status } }))
    assert.deepEqual(Array.from(html.matchAll(/<option value="([^"]+)"/g), (match) => match[1]), moves)
    if (status === 'ARCHIVED') assert.match(html, /보관 풀기 \(판매중지\)/)
  }
})

test('목록 선택 칸은 상품명으로 구분하고 현재 상태를 처음에 보여 준다', () => {
  const product = { name: '제주 여행', status: 'STOPPED' }
  const html = renderToStaticMarkup(createElement(ProductStatusMenu, { product, inList: true }))
  assert.match(html, /aria-label="제주 여행 판매상태 바꾸기"/)
  assert.match(html, /<option value=""[^>]*selected=""[^>]*>판매중지<\/option>/)
})

test('보관 중에는 상세내용 저장 버튼이 잠기고 보관을 풀면 열린다', () => {
  for (const locked of [true, false]) {
    const html = renderToStaticMarkup(createElement(AdminProductDetailForm, { product: {}, locked }))
    const submit = html.match(/<button [^>]*type="submit"[^>]*>저장<\/button>/)?.[0]
    assert.ok(submit)
    assert.equal(submit.includes('disabled'), locked)
  }
})

test('가짜 서버도 상태가 다르거나 금지된 변경은 거절하고, 보관 중에는 조회만 허용한다', () => {
  const product = adminProductEditMock(1)
  const days = adminItinerariesMock(1)
  const conflict = { status: 409, code: 'PRODUCT_INVALID_STATUS' }
  const change = (fromStatus, status) => changeAdminProductStatusMock(1, { fromStatus, status })
  assert.throws(() => updateAdminProductMock(1, { ...product, status: 'STOPPED' }), conflict)
  assert.throws(() => change('ON_SALE', 'DRAFT'), conflict)
  assert.throws(() => change('DRAFT', 'ARCHIVED'), conflict)
  assert.equal(change('ON_SALE', 'ARCHIVED'), null)
  const archived = adminProductEditMock(1)
  assert.equal(archived.status, 'ARCHIVED')
  assert.throws(() => productDetailMock(1), { status: 404 })
  assert.throws(() => updateAdminProductMock(1, archived), conflict)
  assert.throws(() => updateAdminProductDetailMock(1, archived), conflict)
  assert.throws(() => saveAdminItinerariesMock(1, { days: [] }), conflict)
  assert.throws(() => change('ARCHIVED', 'ON_SALE'), conflict)
  change('ARCHIVED', 'STOPPED')
  change('STOPPED', 'ON_SALE')
  assert.deepEqual(adminProductEditMock(1), product)
  assert.deepEqual(adminItinerariesMock(1), days)
})
