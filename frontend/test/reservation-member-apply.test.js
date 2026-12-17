import assert from 'node:assert/strict'
import { beforeEach, test } from 'node:test'
import { ApiError } from '../src/api/client.js'
import {
  createReservation,
  isMemberReservationBlocked,
  MEMBER_RESERVATION_HEADER,
  MEMBER_RESERVATION_UNAVAILABLE,
} from '../src/api/reservation.js'
import { memberLoginMock, memberLogoutMock, signupMock, signupPendingMock } from '../src/mocks/member.js'
import { bookingDepartureMock, createReservationMock, lookupReservationMock, reservationDetailMock, resetReservationMock } from '../src/mocks/reservation.js'
import { departuresMock } from '../src/mocks/product.js'
import { GUEST_SESSION, isSameMemberSession, memberSessionChangedMessage, readMemberSession } from '../src/pages/reservation/memberSession.js'

const now = new Date('2026-12-17T09:00:00+09:00')

function sampleBookingRequest() {
  const departure = departuresMock(3, '2026-12', now).find((item) => item.bookable)
  const booking = bookingDepartureMock(departure.id, now)
  const adultPrice = booking.prices.find((price) => price.ageType === 'ADULT').price
  return {
    departureId: booking.id,
    paymentPlan: 'FULL',
    expectedTotalAmount: adultPrice,
    expectedDepositAmount: null,
    bookerName: '홍길동',
    bookerPhone: '010-1234-5678',
    bookerEmail: 'member@example.com',
    travelers: [{ ageType: 'ADULT', name: '홍길동', birthDate: '1985-03-02', gender: 'MALE', phone: '010-1234-5678', email: 'member@example.com' }],
    customerRequest: null,
    agreedTermIds: [1, 3, 6],
    cashReceiptRequested: false,
  }
}

beforeEach(() => {
  resetReservationMock()
  memberLogoutMock()
})

test('readMemberSession은 회원 응답과 401 비회원을 구분하고 500·네트워크 오류는 그대로 던진다', async () => {
  assert.deepEqual(await readMemberSession(async () => ({ name: ' 홍길동 ' })), { signedIn: true, name: '홍길동' })
  assert.deepEqual(await readMemberSession(async () => { throw new ApiError(401, 'UNAUTHORIZED', '로그인이 필요합니다.') }), GUEST_SESSION)
  await assert.rejects(() => readMemberSession(async () => { throw new ApiError(500, 'SERVER_ERROR', '서버 오류') }), { status: 500 })
})

test('신청서 열 때와 제출 직전의 로그인 상태가 바뀌면 안내 문구로 제출을 막는다', () => {
  const hong = { signedIn: true, name: '홍길동' }
  const kim = { signedIn: true, name: '김영희' }
  assert.equal(isSameMemberSession(GUEST_SESSION, GUEST_SESSION), true)
  assert.equal(memberSessionChangedMessage(GUEST_SESSION, GUEST_SESSION), null)
  assert.equal(memberSessionChangedMessage(hong, { signedIn: true, name: '홍길동' }), null)
  assert.match(memberSessionChangedMessage(hong, GUEST_SESSION), /로그아웃|세션이 끝났습니다/)
  assert.match(memberSessionChangedMessage(GUEST_SESSION, hong), /홍길동 님으로 로그인 상태가 바뀌었습니다/)
  assert.match(memberSessionChangedMessage(hong, kim), /홍길동 님.*김영희 님/)
})

test('가짜 서버는 회원 신청 시 세션 만료를 401로 막고 좌석을 잡지 않으며, 회원 예약은 C-12 비회원 조회에서 제외한다', () => {
  const request = sampleBookingRequest()
  const beforePax = bookingDepartureMock(request.departureId, now).remainingPax
  assert.throws(() => createReservationMock(request, now, { memberReservation: true }), { status: 401, code: 'UNAUTHORIZED' })
  assert.equal(bookingDepartureMock(request.departureId, now).remainingPax, beforePax)

  memberLoginMock('KAKAO')
  signupMock(signupPendingMock().signupId)
  memberLoginMock('KAKAO')

  const created = createReservationMock(request, now, { memberReservation: true })
  assert.equal(reservationDetailMock(created.reservationNo, created.accessToken, now).reservationNo, created.reservationNo)
  assert.throws(() => lookupReservationMock({ reservationNo: created.reservationNo, bookerPhone: request.bookerPhone }, now), { status: 404, code: 'RESERVATION_LOOKUP_FAILED' })
})

test('createReservation은 회원 신청일 때만 X-Member-Reservation: true 헤더를 보내고 본문에 회원 번호를 넣지 않는다', async (t) => {
  const request = sampleBookingRequest()
  const calls = []
  const prevDocument = globalThis.document
  globalThis.document = { cookie: 'XSRF-TOKEN=test-csrf' }
  t.after(() => { globalThis.document = prevDocument })
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    calls.push({ path, headers: options.headers, body: JSON.parse(options.body) })
    return Response.json({
      success: true,
      data: { reservationNo: `IE-261217-TEST0${calls.length}`, accessToken: `token-${calls.length}`, accessExpiresAt: '2026-12-17T09:30:00+09:00' },
    })
  })

  assert.equal(isMemberReservationBlocked(true, false), true)
  assert.equal(isMemberReservationBlocked(true, true), false)
  assert.equal(isMemberReservationBlocked(false, false), false)

  await assert.rejects(
    () => createReservation(request, { memberReservation: true }),
    { code: MEMBER_RESERVATION_UNAVAILABLE },
  )
  assert.equal(calls.length, 0)

  await createReservation(request, { memberReservation: true, previewBlocked: false })
  await createReservation(request, { memberReservation: false })
  await createReservation(request)

  assert.equal(calls.length, 3)
  const [memberCall, guestFalseCall, guestDefaultCall] = calls
  assert.equal(memberCall.path, '/api/reservations')
  assert.equal(memberCall.headers[MEMBER_RESERVATION_HEADER], 'true')
  assert.equal(Object.hasOwn(memberCall.body, 'memberId'), false)
  assert.equal(guestFalseCall.path, '/api/reservations')
  assert.equal(Object.hasOwn(guestFalseCall.headers, MEMBER_RESERVATION_HEADER), false)
  assert.equal(Object.hasOwn(guestDefaultCall.headers, MEMBER_RESERVATION_HEADER), false)
})
