import assert from 'node:assert/strict'
import { test } from 'node:test'
import { createAdminDeparturesBulkMock } from '../src/mocks/product.js'

// A-22 가짜 데이터가 서버처럼 잘못된 줄을 통째로 거절하고, 같은 키 재시도는 처음 결과를 돌려주는지 본다
const row = (changes = {}) => ({
  departureCode: null,
  departureDate: '2099-03-03',
  returnDate: '2099-03-05',
  startTime: null,
  departurePlace: null,
  flightInfo: null,
  minPax: 6,
  maxPax: 20,
  bookingDeadline: null,
  adminNote: null,
  prices: [{ ageType: 'ADULT', price: 489000, listPrice: null, ageRuleText: null }],
  ...changes,
})
const bulk = (departures, changes = {}) => ({ requestId: crypto.randomUUID(), productId: 3, openNow: false, departures, ...changes })
const fieldsOf = (request) => {
  try {
    createAdminDeparturesBulkMock(request)
  } catch (e) {
    assert.equal(e.code, 'INVALID_INPUT')
    return e.fieldErrors.map((f) => f.field)
  }
  assert.fail('거절해야 하는데 저장했다')
}

test('음수·소수 가격, 지난 출발일, 출발일 0시 뒤 마감은 그 줄·칸 이름으로 거절한다', () => {
  const price = (p) => ({ prices: [{ ageType: 'ADULT', price: p, listPrice: null, ageRuleText: null }] })
  assert.deepEqual(fieldsOf(bulk([row(), row(price(-1))])), ['departures[1].prices[0].price'])
  assert.deepEqual(fieldsOf(bulk([row(price(65000.5))])), ['departures[0].prices[0].price'])
  assert.deepEqual(fieldsOf(bulk([row({ departureDate: '2000-01-01', returnDate: '2000-01-03' })])), ['departures[0].departureDate'])
  assert.deepEqual(fieldsOf(bulk([row({ bookingDeadline: '2099-03-03T12:00:00+09:00' })])), ['departures[0].bookingDeadline'])
})

test('출발일 전날 23:59:59 마감은 받는다', () => {
  const { ids } = createAdminDeparturesBulkMock(bulk([row({ bookingDeadline: '2099-03-02T23:59:59+09:00' })]))
  assert.equal(ids.length, 1)
})

test('같은 키·같은 내용은 처음 ids, 내용이 다르면 409', () => {
  const request = bulk([row({ departureDate: '2099-04-01', returnDate: '2099-04-03' })])
  const first = createAdminDeparturesBulkMock(request)
  assert.deepEqual(createAdminDeparturesBulkMock(structuredClone(request)), first)
  assert.throws(() => createAdminDeparturesBulkMock({ ...request, openNow: true }), { status: 409, code: 'DEPARTURE_BULK_REQUEST_MISMATCH' })
})

test('같은 키는 칸 순서·가격 순서·마감일시 시간대 표기가 달라도 같은 제출로 보고, 값이 다르면 409', () => {
  const prices = [
    { ageType: 'ADULT', price: 489000, listPrice: null, ageRuleText: null },
    { ageType: 'CHILD', price: 389000, listPrice: null, ageRuleText: null },
  ]
  const request = bulk([row({ departureDate: '2099-05-01', returnDate: '2099-05-03', bookingDeadline: '2099-04-30T18:00:00+09:00', prices })])
  const first = createAdminDeparturesBulkMock(request)

  const [original] = request.departures
  const reordered = Object.fromEntries(Object.entries(original).reverse())
  const retry = {
    openNow: request.openNow,
    departures: [{ ...reordered, bookingDeadline: '2099-04-30T09:00:00Z', prices: [...prices].reverse() }],
    productId: request.productId,
    requestId: request.requestId,
  }
  assert.deepEqual(createAdminDeparturesBulkMock(retry), first)

  const changed = { ...retry, departures: [{ ...retry.departures[0], bookingDeadline: '2099-04-30T10:00:00Z' }] }
  assert.throws(() => createAdminDeparturesBulkMock(changed), { status: 409, code: 'DEPARTURE_BULK_REQUEST_MISMATCH' })
})
