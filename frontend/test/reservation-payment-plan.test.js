import assert from 'node:assert/strict'
import { test } from 'node:test'
import { termsMock } from '../src/mocks/content.js'
import { bookingDepartureMock, createReservationMock } from '../src/mocks/reservation.js'
import { fullPaymentOnlyReason } from '../src/pages/reservation/paymentPlan.js'

const departure = { paymentPlans: ['FULL', 'DEPOSIT'], paymentLimitAmount: 500_000 }
const estimate = { totalAmount: 500_000, depositAmount: 100_000 }
const limitReason = '예약 총액이 기준 금액 이하여서 전액 결제만 가능합니다.'

test('국내 총액이 기준보다 작거나 같으면 전액만, 1원 넘으면 예약금도 고를 수 있다', () => {
  assert.equal(fullPaymentOnlyReason(departure, { ...estimate, totalAmount: 499_999 }), limitReason)
  assert.equal(fullPaymentOnlyReason(departure, estimate), limitReason)
  assert.equal(fullPaymentOnlyReason(departure, { ...estimate, totalAmount: 500_001 }), null)
})

test('기준 금액이 없으면 예약금을 고를 수 있지만 나눠 낼 잔금은 있어야 한다', () => {
  const noLimit = { ...departure, paymentLimitAmount: null }
  assert.equal(fullPaymentOnlyReason(noLimit, estimate), null)
  assert.equal(fullPaymentOnlyReason(noLimit, { ...estimate, depositAmount: 500_000 }), '예약금이 총액과 같습니다.')
})

test('사유가 겹치면 출발 임박, 국내 기준 금액, 예약금과 총액 일치 순으로 안내한다', () => {
  const noBalance = { ...estimate, depositAmount: 500_000 }
  assert.equal(fullPaymentOnlyReason({ ...departure, paymentPlans: ['FULL'] }, noBalance),
    '출발이 가까워 예약금과 잔금을 나누어 낼 수 없습니다.')
  assert.equal(fullPaymentOnlyReason(departure, noBalance), limitReason)
})

test('가짜 출발건은 해외 상품에 국내 기준을 보내지 않는다', () => {
  const now = new Date('2026-12-01T12:00:00+09:00')
  const overseas = bookingDepartureMock(72612170, now)
  assert.equal(overseas.regionType, 'OVERSEAS')
  assert.equal(overseas.paymentLimitAmount, null)
})

test('가짜 서버도 국내 기준 이하의 예약금 신청은 좌석을 차감하지 않고 거절한다', () => {
  const now = new Date('2026-12-01T12:00:00+09:00')
  const trip = bookingDepartureMock(12612120, now)
  assert.equal(trip.paymentLimitAmount, 100_000)
  assert.ok(trip.paymentPlans.includes('DEPOSIT'))
  const request = {
    departureId: trip.id,
    paymentPlan: 'DEPOSIT',
    expectedTotalAmount: 59_000,
    expectedDepositAmount: 20_000,
    bookerName: '시험 예약자',
    bookerPhone: '01000000001',
    bookerEmail: 'booker@example.test',
    travelers: [{ ageType: 'ADULT', name: '시험 여행자', birthDate: '1990-01-01', gender: 'FEMALE', phone: '01000000002' }],
    agreedTermIds: termsMock().filter((term) => term.required && term.appliesTo !== 'OVERSEAS').map((term) => term.id),
    cashReceiptRequested: false,
  }
  assert.throws(() => createReservationMock({ ...request, expectedTotalAmount: 59_001 }, now),
    { status: 409, code: 'RESERVATION_PRICE_CHANGED' })
  assert.throws(() => createReservationMock(request, now), {
    status: 400, code: 'INVALID_INPUT', fieldErrors: [{ field: 'paymentPlan', reason: limitReason }],
  })
  assert.equal(bookingDepartureMock(trip.id, now).remainingPax, trip.remainingPax)
})
