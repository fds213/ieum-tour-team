import assert from 'node:assert/strict'
import { test } from 'node:test'
import { changeAdminProductStatus } from '../src/api/product.js'
import { PRODUCT_STATUS_MOVES } from '../src/api/productStatus.js'
import {
  adminItinerariesMock, adminProductEditMock, changeAdminProductStatusMock, productDetailMock,
  saveAdminItinerariesMock, updateAdminProductDetailMock, updateAdminProductMock,
} from '../src/mocks/product.js'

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

test('두 화면의 메뉴에는 허용된 변경만 있고 보관을 풀면 판매중지다', () => {
  assert.deepEqual(PRODUCT_STATUS_MOVES, {
    DRAFT: ['ON_SALE', 'ARCHIVED'],
    ON_SALE: ['STOPPED', 'ARCHIVED'],
    STOPPED: ['ON_SALE', 'ARCHIVED'],
    ARCHIVED: ['STOPPED'],
  })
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
