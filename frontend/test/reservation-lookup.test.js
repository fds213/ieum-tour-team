import assert from 'node:assert/strict'
import { beforeEach, test } from 'node:test'
import { DEMO_PHONE, DEMO_RESERVATIONS, lookupReservationMock, resetReservationMock } from '../src/mocks/reservation.js'

const now = new Date('2026-12-15T12:00:00+09:00')
const reservationNo = DEMO_RESERVATIONS[0].reservationNo
const wrongPhone = '01000000009'
const failed = { status: 404, code: 'RESERVATION_LOOKUP_FAILED' }
const limited = { status: 429, code: 'RESERVATION_LOOKUP_LIMITED' }

beforeEach(() => resetReservationMock())

test('없는 예약번호와 틀린 휴대폰번호는 같은 오류를 돌려준다', () => {
  const missing = { reservationNo: 'IE-261215-NONE01', bookerPhone: wrongPhone }
  const wrong = { reservationNo, bookerPhone: wrongPhone }
  let message
  assert.throws(() => lookupReservationMock(missing, now), (error) => {
    message = error.message
    return error.status === failed.status && error.code === failed.code
  })
  assert.throws(() => lookupReservationMock(wrong, now), { ...failed, message })
})

test('5번 실패한 예약번호는 맞는 휴대폰으로도 10분간 조회할 수 없다', () => {
  for (let i = 0; i < 5; i += 1) {
    assert.throws(() => lookupReservationMock({ reservationNo, bookerPhone: wrongPhone }, now), failed)
  }
  const request = { reservationNo, bookerPhone: DEMO_PHONE }
  assert.throws(() => lookupReservationMock(request, new Date(+now + 599_999)), limited)
  assert.equal(lookupReservationMock(request, new Date(+now + 600_000)).reservationNo, reservationNo)
})

test('조회에 성공하면 연속 실패 횟수는 초기화된다', () => {
  for (let i = 0; i < 4; i += 1) {
    assert.throws(() => lookupReservationMock({ reservationNo, bookerPhone: wrongPhone }, now), failed)
  }
  lookupReservationMock({ reservationNo, bookerPhone: DEMO_PHONE }, now)
  assert.throws(() => lookupReservationMock({ reservationNo, bookerPhone: wrongPhone }, now), failed)
  assert.ok(lookupReservationMock({ reservationNo, bookerPhone: DEMO_PHONE }, now).accessToken)
})

test('010으로 시작하지 않거나 숫자가 11자리가 아니면 휴대폰 칸 오류를 돌려준다', () => {
  for (const bookerPhone of ['01100000001', '0100000001', '   ']) {
    assert.throws(() => lookupReservationMock({ reservationNo, bookerPhone }, now), (error) =>
      error.status === 400 && error.fieldErrors.some(({ field }) => field === 'bookerPhone'),
    )
  }
})
