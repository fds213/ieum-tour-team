import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  adminDepartureMock,
  adminDepartureReservationsMock,
  adminDepartureRosterMock,
  adminDeparturesMock,
  cancelAdminDepartureMock,
} from '../src/mocks/product.js'
import { addMonths, koreaToday } from '../src/utils/dates.js'

// A-24 가짜 데이터가 서버처럼 상태·확인 날짜를 보고, 행사취소하면 활성 예약을 모두 취소완료로 바꾸는지 본다
// 이번 달과 다음 달을 본다 — 월말에는 이번 달에 오늘 뒤 출발건이 없을 수 있다(#458 리뷰)
const month = koreaToday().slice(0, 7)
const open = () => adminDeparturesMock({ productId: 3, month })
  .concat(adminDeparturesMock({ productId: 3, month: addMonths(month, 1) }))
  .find((d) => d.departureDate > koreaToday() && ['OPEN', 'GUARANTEED'].includes(d.status) && d.reservedPax > 0)
const codeOf = (fn) => {
  try {
    fn()
  } catch (e) {
    return e.code
  }
  assert.fail('거절해야 하는데 처리했다')
}

test('화면이 본 상태가 다르면 409, 확인 날짜가 다르면 400(confirmationDate)이고 출발건은 그대로다', () => {
  const d = open()
  assert.equal(codeOf(() => cancelAdminDepartureMock(d.id, { fromStatus: 'READY', reasonType: 'AGENCY', confirmationDate: d.departureDate })), 'DEPARTURE_INVALID_STATUS')
  try {
    cancelAdminDepartureMock(d.id, { fromStatus: d.status, reasonType: 'AGENCY', confirmationDate: '2000-01-01' })
    assert.fail('거절해야 한다')
  } catch (e) {
    assert.equal(e.status, 400)
    assert.deepEqual(e.fieldErrors.map((f) => f.field), ['confirmationDate'])
  }
  assert.equal(adminDepartureMock(d.id).status, d.status)
})

test('행사취소하면 활성 예약 수만큼 취소하고, 받은 돈이 있는 예약 수를 환불 대기로 센다. 두 번째 요청은 409', () => {
  const d = open()
  const before = adminDepartureRosterMock(d.id).summary.reservationCount
  const paid = adminDepartureReservationsMock(d.id, { size: 100 }).content.filter((r) => r.status !== 'CANCELLED' && r.paidAmount > 0).length

  const result = cancelAdminDepartureMock(d.id, { fromStatus: d.status, reasonType: 'MIN_PAX_NOT_MET', confirmationDate: d.departureDate })

  assert.deepEqual(result, { id: d.id, status: 'CANCELLED', cancelledReservationCount: before, pendingRefundCount: paid })
  assert.equal(adminDepartureMock(d.id).status, 'CANCELLED')
  assert.equal(adminDepartureRosterMock(d.id).summary.reservationCount, 0)
  assert.ok(adminDepartureReservationsMock(d.id, { size: 100 }).content.every((r) => r.status === 'CANCELLED'))
  assert.equal(codeOf(() => cancelAdminDepartureMock(d.id, { fromStatus: 'CANCELLED', reasonType: 'AGENCY', confirmationDate: d.departureDate })), 'DEPARTURE_INVALID_STATUS')
})
