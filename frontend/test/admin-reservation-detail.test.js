import assert from 'node:assert/strict'
import { beforeEach, test } from 'node:test'
import { termsMock } from '../src/mocks/content.js'
import { departuresMock } from '../src/mocks/product.js'
import {
  adminReservationDetailMock, adminReservationListMock, createReservationMock, reservationDetailMock, resetReservationMock,
} from '../src/mocks/reservation.js'
import { formatPhone } from '../src/utils/format.js'

const now = new Date('2026-12-08T10:00:00+09:00')
beforeEach(resetReservationMock)

test('목록 두 쪽의 모든 예약은 상세와 상태·금액·연령별 인원이 같고 가격 합계가 총액과 맞는다', () => {
  const rows = [0, 1].flatMap((page) => adminReservationListMock({ page }, now).content)
  assert.equal(rows.length, 28)
  for (const row of rows) {
    const r = adminReservationDetailMock(row.id, now)
    for (const key of ['reservationNo', 'status', 'paymentStatus', 'totalAmount', 'paxAdult', 'paxChild', 'paxInfant']) {
      assert.equal(r[key], row[key])
    }
    const prices = r.travelers.reduce((sum, t) => sum + t.price, 0)
    assert.equal(prices + r.options.reduce((sum, o) => sum + o.amount, 0), r.totalAmount)
    assert.equal(r.travelers.length, r.paxAdult + r.paxChild + r.paxInfant)
    assert.equal(r.statusHistory.find((h) => h.field === 'STATUS').toValue, r.status)
    assert.equal(r.statusHistory.find((h) => h.field === 'PAYMENT_STATUS')?.toValue ?? 'UNPAID', r.paymentStatus)
  }
})

test('없는 번호는 예약을 찾을 수 없다는 404 오류를 돌려준다', () => {
  assert.throws(() => adminReservationDetailMock(999, now), { status: 404, code: 'RESERVATION_NOT_FOUND' })
})

test('정정된 입금은 빼고 추가요금은 받은 돈에만 더한다', () => {
  const r = adminReservationDetailMock(2, now)
  assert.ok(r.payments.some((p) => p.voidedAt))
  assert.equal(r.paidAmount, r.depositAmount + 5000)
  assert.equal(r.balanceAmount, r.totalAmount - r.depositAmount)
})

test('신청한 여행자의 연락처와 현금영수증 신청 여부는 관리자만 볼 수 있다', () => {
  const d = departuresMock(3, '2027-01', now).find((item) => item.bookable)
  const traveler = { ageType: 'ADULT', name: '김이음', birthDate: '1990-01-01', gender: 'FEMALE',
    phone: '010-1234-5678', email: 'guest@example.com' }
  const { reservationNo, accessToken } = createReservationMock({
    departureId: d.id, paymentPlan: 'FULL', expectedTotalAmount: d.prices.find((p) => p.ageType === 'ADULT').price,
    bookerName: '박이음', bookerPhone: '01000000000', bookerEmail: 'booker@example.com',
    travelers: [traveler], cashReceiptRequested: true,
    agreedTermIds: termsMock().filter((term) => term.agreeAtBooking && term.appliesTo !== 'OVERSEAS').map((term) => term.id),
  }, now)
  const [row] = adminReservationListMock({ q: reservationNo }, now).content
  const admin = adminReservationDetailMock(row.id, now)
  assert.equal(admin.cashReceiptRequested, true)
  assert.equal(admin.travelers[0].phone, '01012345678')
  assert.equal(admin.travelers[0].email, traveler.email)
  const customer = reservationDetailMock(reservationNo, accessToken, now)
  assert.deepEqual(Object.keys(customer.travelers[0]).sort(), ['ageType', 'birthDate', 'gender', 'name', 'price'])
})

test('휴대폰은 숫자 11자리만 나눠 표시한다', () => {
  assert.equal(formatPhone('01012345678'), '010-1234-5678')
  assert.equal(formatPhone('0101234567'), '0101234567')
  assert.equal(formatPhone(''), '')
})
