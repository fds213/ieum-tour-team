// frontend에서 node --experimental-test-module-mocks --test test/reservation-capacity.test.js로 실행한다.
import assert from 'node:assert/strict'
import { beforeEach, mock, test } from 'node:test'
import { termsMock } from '../src/mocks/content.js'

const now = new Date('2026-12-01T12:00:00+09:00')
const departureId = 1
let remainingPax
let bookable
let prices
let productId

mock.module('../src/mocks/product.js', {
  namedExports: {
    adminDeparturesMock: () => [],
    adminProductEditMock: () => ({ productType: 'PACKAGE' }),
    adminProductListMock: () => ({ content: [{ id: 1, name: '시험 상품', days: 1 }] }),
    departuresMock: () => [],
    departureWithProductMock: (id) => ({
      departure: {
        id,
        departureDate: '2026-12-20',
        remainingPax,
        bookable,
        prices,
      },
      product: { id: productId, regionType: 'DOMESTIC', depositType: 'FIXED', depositAmount: 100_000, balanceDueDays: 3 },
    }),
  },
})

const { bookingDepartureMock, changeAdminReservationStatusMock, createReservationMock, reservationDetailMock, resetReservationMock } =
  await import('../src/mocks/reservation.js')

beforeEach(() => {
  resetReservationMock()
  bookable = true
  productId = 1
  prices = [{ ageType: 'ADULT', price: 500_000 }]
})

// 시험용 성인과 선택한 다른 연령으로 예약을 신청한다
function reserve(pax = 1, extra = [], additionalTermIds = [], { options, surcharge = 0 } = {}) {
  const traveler = {
    ageType: 'ADULT',
    name: '시험 여행자',
    birthDate: '1990-01-01',
    gender: 'FEMALE',
    phone: '01000000002',
  }
  const travelers = [...Array(pax).fill(traveler), ...extra.map((ageType) => ({ ...traveler, ageType }))]
  return createReservationMock({
    departureId,
    paymentPlan: 'FULL',
    options,
    expectedTotalAmount: surcharge + travelers.reduce((sum, t) => sum + prices.find((p) => p.ageType === t.ageType).price, 0),
    bookerName: '시험 예약자',
    bookerPhone: '01000000001',
    bookerEmail: 'booker@example.test',
    travelers,
    agreedTermIds: [
      ...termsMock().filter((term) => term.required && term.appliesTo !== 'OVERSEAS').map((term) => term.id),
      ...additionalTermIds,
    ],
    cashReceiptRequested: false,
  }, now)
}

test('남은 자리가 null이면 신청을 받고 신청 후에도 제한 없음으로 반환한다', () => {
  remainingPax = null
  assert.ok(reserve(2).reservationNo)
  const departure = bookingDepartureMock(departureId, now)
  assert.equal(departure.remainingPax, null)
  assert.equal(departure.bookable, true)
})

test('예약 목은 상품 유형과 비어 있는 옵션 칸을 명세대로 돌려준다', () => {
  remainingPax = 5
  const departure = bookingDepartureMock(departureId, now)
  assert.equal(departure.productType, 'PACKAGE')
  assert.equal(departure.singleRoomOption, null)
  const { reservationNo, accessToken } = reserve(2)
  assert.deepEqual(reservationDetailMock(reservationNo, accessToken, now).options, [])
})

test('예약 목은 1인실 오류로 좌석을 잡지 않고, 성공 시 옵션 스냅샷을 돌려준다', () => {
  productId = 3
  remainingPax = 5
  const { singleRoomOption: { optionId, name, price } } = bookingDepartureMock(departureId, now)
  assert.throws(() => reserve(1, [], [], { options: [{ optionId, qty: 2 }] }), (error) =>
    error.code === 'INVALID_INPUT' && error.fieldErrors[0].field === 'options',
  )
  assert.equal(bookingDepartureMock(departureId, now).remainingPax, 5)
  const { reservationNo, accessToken } = reserve(1, [], [], { options: [{ optionId, qty: 1 }], surcharge: price })
  const detail = reservationDetailMock(reservationNo, accessToken, now)
  assert.deepEqual(detail.options, [{ name, price, qty: 1, amount: price }])
  assert.equal(detail.totalAmount, 500_000 + price)
  assert.equal(bookingDepartureMock(departureId, now).remainingPax, 4)
})

test('예약 목은 예약 시 받지 않는 약관과 다른 지역 약관을 거절한다', () => {
  remainingPax = 5
  const terms = termsMock()
  const disallowed = [terms.find((term) => !term.agreeAtBooking), terms.find((term) => term.appliesTo === 'OVERSEAS')]
  for (const { id } of disallowed) {
    assert.throws(() => reserve(1, [], [id]), (error) =>
      error.status === 400 && error.code === 'INVALID_INPUT'
        && error.fieldErrors.some(({ field }) => field === 'agreedTermIds'),
    )
  }
  assert.equal(bookingDepartureMock(departureId, now).remainingPax, 5)
})

test('남은 자리가 0이면 신청을 막는다', () => {
  remainingPax = 0
  const departure = bookingDepartureMock(departureId, now)
  assert.equal(departure.remainingPax, 0)
  assert.equal(departure.bookable, false)
  assert.throws(() => reserve(), { code: 'DEPARTURE_NOT_BOOKABLE' })
})

test('남은 자리가 양수이면 인원 상한을 검사하고 신청한 인원만큼 차감한다', () => {
  remainingPax = 2
  assert.throws(() => reserve(3), { code: 'DEPARTURE_FULL' })
  assert.ok(reserve(2).reservationNo)
  assert.equal(bookingDepartureMock(departureId, now).remainingPax, 0)
})

test('직접 취소하면 다른 고객이 신청한 좌석은 그대로 남고 취소한 자리만 다시 신청할 수 있다', () => {
  remainingPax = 3
  reserve(2)
  reserve(1)
  changeAdminReservationStatusMock(1000, { fromStatus: 'REQUESTED', status: 'CANCELLED', reason: '일정 변경' }, now)
  assert.equal(bookingDepartureMock(departureId, now).remainingPax, 2)
  assert.ok(reserve(2).reservationNo)
})

test('제한 없는 출발건도 상품 쪽에서 예약 불가면 신청을 막는다', () => {
  remainingPax = null
  bookable = false
  assert.equal(bookingDepartureMock(departureId, now).bookable, false)
  assert.throws(() => reserve(), { code: 'DEPARTURE_NOT_BOOKABLE' })
})

test('예약 총액이 상한 1,000억 원과 같으면 신청을 받는다', () => {
  remainingPax = 3000
  prices = [{ ageType: 'ADULT', price: 100_000_000 }]
  assert.ok(reserve(1000).reservationNo)
  assert.equal(bookingDepartureMock(departureId, now).remainingPax, 2000)
})

test('예약 총액이 상한을 1원 넘으면 travelers 오류를 내고 좌석을 차감하지 않는다', () => {
  remainingPax = 3000
  prices = [{ ageType: 'ADULT', price: 100_000_000 }, { ageType: 'INFANT', price: 1 }]
  assert.throws(() => reserve(1000, ['INFANT']), (error) => {
    assert.equal(error.status, 400)
    assert.equal(error.code, 'INVALID_INPUT')
    assert.deepEqual(error.fieldErrors.map((e) => e.field), ['travelers'])
    return true
  })
  assert.equal(bookingDepartureMock(departureId, now).remainingPax, 3000)
})
