import assert from 'node:assert/strict'
import { after, beforeEach, test } from 'node:test'
import { startNewAdminSession } from '../src/api/client.js'
import { meMock } from '../src/mocks/member.js'
import { confirmationRequest } from '../src/pages/admin/reservation/confirmation.js'
import { canRegisterRefund, detailState, directActions } from '../src/pages/admin/reservation/cancellation.js'
import {
  changeAdminReservationStatusMock as changeStatus,
  adminReservationDetailMock as detail, adminReservationListMock, cancelRequestMock, DEMO_PHONE, lookupReservationMock,
  registerAdminPaymentMock as register, reservationDetailMock, resetReservationMock, voidAdminPaymentMock as correct,
} from '../src/mocks/reservation.js'
import {
  clearPendingPayment, lastPayment, markPaymentConflict, paymentAmount, paymentRequestId, paymentTime, readPendingPayment,
  savePendingPayment, unconfirmedPayment,
} from '../src/pages/admin/reservation/pendingPayment.js'

const originals = ['sessionStorage', 'localStorage'].map((name) => [name, Object.getOwnPropertyDescriptor(globalThis, name)])
const key = 'ieum-admin-session:payment:1'
const request = { paymentType: 'DEPOSIT', amount: 30000, depositorName: '김예시',
  paidAt: '2026-12-08T14:10:00+09:00', requestId: paymentRequestId() }

// 브라우저 저장소를 흉내 낸다.
function fakeStorage() {
  const data = new Map()
  return {
    get length() { return data.size },
    key: (i) => [...data.keys()][i], getItem: (k) => data.get(k) ?? null,
    setItem: (k, v) => data.set(k, v), removeItem: (k) => data.delete(k),
  }
}

// 시험마다 새 브라우저의 저장소를 쓰고 예약을 처음 상태로 돌린다.
beforeEach(() => {
  for (const [name] of originals) Object.defineProperty(globalThis, name, { value: fakeStorage(), writable: true, configurable: true })
  resetReservationMock()
})
// 다른 시험에 영향을 주지 않게 원래 저장소를 복원한다.
after(() => {
  for (const [name, original] of originals) {
    if (original) Object.defineProperty(globalThis, name, original)
    else delete globalThis[name]
  }
})

test('입금 정정 뒤 옛 확정은 거절하고 최신 상세에서 확인을 거친 한 건만 저장한다', () => {
  const payment = register(1, request)
  const stale = confirmationRequest(detail(1), '예약금 확인', () => assert.fail('입금 후에 확인 창이 떴습니다.'))
  correct(1, payment.id, '중복')
  const latest = detail(1)
  const seats = latest.departure.reservedPax
  const count = latest.statusHistory.length
  assert.throws(() => changeStatus(1, stale), { status: 409, code: 'RESERVATION_INVALID_STATUS' })
  assert.equal(detail(1).confirmedAt, null)
  assert.equal(detail(1).statusHistory.length, count)
  assert.equal(latest.paymentStatus, 'UNPAID')
  assert.equal(confirmationRequest(latest, '입금 일정 확인', () => false), null)
  assert.equal(confirmationRequest({ ...latest, paidAmount: 5000 }, '추가요금만 입금', () => false), null)
  const fresh = confirmationRequest(latest, ' 입금 일정 확인 ', () => true)
  assert.deepEqual(changeStatus(1, fresh), { id: 1, status: 'CONFIRMED', paymentStatus: 'UNPAID' })
  assert.throws(() => changeStatus(1, fresh), { status: 409 })
  const confirmed = detail(1)
  assert.equal(confirmed.departure.reservedPax, seats)
  assert.equal(confirmed.statusHistory.length, count + 1)
  assert.equal(confirmed.statusHistory[0].createdAt, confirmed.confirmedAt)
  assert.equal(confirmed.statusHistory[0].reason, '입금 일정 확인')
})

test('같은 키와 입력은 새로고침하거나 시간대 표기가 달라도 한 건이고 다른 내용은 거절한다', async () => {
  const first = register(1, request)
  assert.deepEqual(register(1, request), first)
  const { registerAdminPaymentMock: retry, adminReservationDetailMock } = await import('../src/mocks/reservation.js?reload')
  assert.deepEqual(retry(1, { ...request, paidAt: '2026-12-08T05:10:00Z' }), first)
  assert.throws(() => retry(1, { ...request, amount: 1 }), { status: 409, code: 'PAYMENT_REQUEST_CONFLICT' })
  const saved = adminReservationDetailMock(1)
  assert.equal(saved.payments.length, 1)
  assert.equal('requestId' in saved.payments[0], false)
  assert.equal(saved.statusHistory[0].changedByName, meMock().name)
})

test('키가 다르면 같은 금액도 두 건이며 결제상태가 그대로면 이력은 늘지 않는다', () => {
  register(1, request)
  register(1, { ...request, requestId: paymentRequestId() })
  assert.equal(detail(1).payments.length, 2)
  assert.equal(detail(1).statusHistory.filter((h) => h.field === 'PAYMENT_STATUS').length, 1)
  assert.equal(adminReservationListMock({ q: detail(1).reservationNo }).content[0].paymentStatus, 'DEPOSIT_PAID')
})

test('입력 형식은 예약 조회와 키 대조보다 먼저 검사하고 다른 예약의 입금은 정정할 수 없다', () => {
  assert.throws(() => register(999, { ...request, paymentType: 'EXTRA' }), { status: 400, code: 'INVALID_INPUT' })
  assert.throws(() => register(999, request), { status: 404, code: 'RESERVATION_NOT_FOUND' })
  const { id } = register(1, request)
  assert.throws(() => register(1, { ...request, amount: 0 }), { status: 400, code: 'INVALID_INPUT' })
  assert.throws(() => correct(1, id, ' '.repeat(10)), { status: 400, code: 'INVALID_INPUT' })
  assert.throws(() => correct(2, id, '잘못 선택'), { status: 404, code: 'PAYMENT_NOT_FOUND' })
})

test('전액 정정은 이력을 한 줄 남기고 재전송해도 같은 번호와 정정 시각을 돌려준다', () => {
  const full = { ...request, paymentType: 'FULL', amount: detail(1).totalAmount }
  const result = register(1, full)
  assert.equal(result.paymentStatus, 'PAID')
  const changed = correct(1, result.id, ' 중복 ')
  assert.ok(changed.voidedAt)
  assert.equal(changed.paymentStatus, 'UNPAID')
  assert.equal(changed.balanceAmount, full.amount)
  assert.deepEqual(register(1, full), changed)
  assert.throws(() => correct(1, result.id, '재시도'), { status: 409, code: 'PAYMENT_ALREADY_VOIDED' })
  assert.equal(detail(1).payments[0].voidReason, '중복')
  assert.equal(detail(1).statusHistory.filter((h) => h.fromValue === 'PAID' && h.toValue === 'UNPAID').length, 1)
})

test('추가요금만 남으면 받은 돈에는 포함하되 결제상태는 입금대기다', () => {
  const result = correct(2, 20, '예약금 중복')
  assert.equal(result.paymentStatus, 'UNPAID')
  assert.equal(result.paidAmount, 5000)
  assert.equal(result.balanceAmount, detail(2).totalAmount)
})

test('직접 취소 409 뒤 재조회가 실패하면 이전 0원으로 처리하지 않고, 정정 후 새 상세에서만 다시 연다', () => {
  const old = detail(1)
  const { id } = register(1, request)
  assert.throws(() => changeStatus(1, { fromStatus: old.status, status: 'CANCELLED', reason: '일정 변경' }),
    { status: 409, code: 'RESERVATION_REFUND_REQUIRED' })
  const actions = (loaded, retry) => directActions(loaded.data, detailState(loaded, retry).blocked)
  assert.deepEqual(actions({ data: old, retry: 0 }, 1), [])
  assert.deepEqual(actions({ data: old, retry: 1, error: { status: 503 } }, 1), [])
  assert.deepEqual(actions({ data: detail(1), retry: 2 }, 2), ['REJECTED', 'CANCELLED'])
  assert.equal(canRegisterRefund(detail(1), 'CANCELLED'), true)
  correct(1, id, '입금 정정')
  assert.deepEqual(actions({ data: detail(1), retry: 3 }, 3), ['REJECTED', 'CANCELLED'])
  assert.equal(canRegisterRefund(detail(1), 'CANCELLED'), false)
})

test('직접 거절·취소는 최신 조회가 성공하고 상태 전이가 가능할 때 선택할 수 있다', () => {
  const r = detail(1)
  assert.deepEqual(directActions(r, false), ['REJECTED', 'CANCELLED'])
  assert.deepEqual(directActions(r, true), [])
  assert.deepEqual(directActions({ ...r, paidAmount: 5000 }, false), ['REJECTED', 'CANCELLED'])
  assert.deepEqual(directActions({ ...r, status: 'CONFIRMED' }, false), ['CANCELLED'])
  assert.deepEqual(directActions({ ...r, status: 'CANCEL_REQUESTED' }, false), [])
})

test('확정할 때 결제상태가 빠지면 fromPaymentStatus를 가리키고, 거절 뒤 확정은 충돌한다', () => {
  const change = { fromStatus: 'REQUESTED', status: 'CONFIRMED', reason: '일정 확인' }
  assert.throws(() => changeStatus(1, change), (e) => e.status === 400 && e.fieldErrors[0].field === 'fromPaymentStatus')
  const seats = detail(1).departure.reservedPax
  changeStatus(1, { ...change, status: 'REJECTED' })
  assert.throws(() => changeStatus(1, { ...change, fromPaymentStatus: 'UNPAID' }), { status: 409 })
  const r = detail(1)
  assert.equal(r.status, 'REJECTED')
  assert.equal(r.confirmedAt, null)
  assert.equal(r.departure.reservedPax, seats - 3)
})

test('추가요금만 남아도 취소할 수 없다. 모두 정정한 뒤 취소하면 좌석을 한 번만 반환한다', () => {
  const cancel = { fromStatus: 'CONFIRMED', status: 'CANCELLED', reason: '  일정 변경  ' }
  const original = detail(2)
  const seats = original.departure.reservedPax
  correct(2, 20, '중복')
  assert.equal(detail(2).paidAmount, 5000)
  assert.throws(() => changeStatus(2, { ...cancel, status: 'REJECTED' }), { code: 'RESERVATION_INVALID_STATUS' })
  assert.throws(() => changeStatus(2, cancel), { code: 'RESERVATION_REFUND_REQUIRED' })
  assert.equal(detail(2).departure.reservedPax, seats)
  correct(2, 22, '중복')
  changeStatus(2, cancel)
  assert.throws(() => changeStatus(2, cancel), { code: 'RESERVATION_INVALID_STATUS' })
  const r = detail(2)
  assert.equal(r.status, 'CANCELLED')
  assert.equal(r.confirmedAt, original.confirmedAt)
  assert.equal(r.departure.reservedPax, seats - 3)
  assert.equal(r.statusHistory[0].reason, '일정 변경')
})

test('예약금입금으로 남은 예전 저장값에 일반 입금이 없거나 잔금이 0원이면 고객에게 잔금을 안내하지 않는다', async () => {
  const { reservationNo, totalAmount } = detail(1001)
  const { accessToken } = lookupReservationMock({ reservationNo, bookerPhone: DEMO_PHONE })
  const key = 'ieum-mock-reservation-store'
  const saved = JSON.parse(sessionStorage.getItem(key))
  const [, row] = saved.reservations.find(([number]) => number === reservationNo)
  for (const paymentType of ['EXTRA', 'FULL']) {
    row.payments = [{ paymentType, amount: totalAmount, paidAt: request.paidAt }]
    sessionStorage.setItem(key, JSON.stringify(saved))
    const mock = await import(`../src/mocks/reservation.js?legacy=${paymentType}`)
    const customer = mock.reservationDetailMock(reservationNo, accessToken)
    assert.equal(customer.paymentStatus, 'DEPOSIT_PAID')
    assert.equal(customer.nextPayment, null)
  }
})

test('고객에게 세 칸만 보이고 정정분은 목록과 받은 돈에서 빠지며 취소 요청 뒤에는 기존 키만 통한다', () => {
  const { reservationNo } = detail(1000)
  const { accessToken } = lookupReservationMock({ reservationNo, bookerPhone: DEMO_PHONE })
  const { paymentType, amount, paidAt } = request
  const { id } = register(1000, request)
  assert.deepEqual(reservationDetailMock(reservationNo, accessToken).payments, [{ paymentType, amount, paidAt }])
  const changed = correct(1000, id, '중복')
  const customer = reservationDetailMock(reservationNo, accessToken)
  assert.deepEqual(customer.payments, [])
  assert.equal(customer.paidAmount, 0)
  cancelRequestMock(reservationNo, accessToken, '일정 변경')
  assert.deepEqual(register(1000, request), changed)
  assert.throws(() => register(1000, { ...request, requestId: paymentRequestId() }), { status: 409, code: 'PAYMENT_NOT_EDITABLE' })
})

test('보관한 값은 같은 관리자가 읽고 같은 요청 번호로만 지운다', () => {
  assert.equal(savePendingPayment(1, 7, request), true)
  clearPendingPayment(1, paymentRequestId())
  assert.deepEqual(readPendingPayment(1, 7), request)
  clearPendingPayment(1, request.requestId)
  assert.equal(sessionStorage.getItem(key), null)
  savePendingPayment(1, 7, request)
  assert.equal(readPendingPayment(1, 8), null)
  assert.equal(sessionStorage.getItem(key), null)
})

test('충돌한 요청의 입력을 버려도 대조하기 전에는 새 번호로 덮어쓸 수 없다', () => {
  savePendingPayment(1, 7, request)
  const copy = sessionStorage.getItem(key)
  markPaymentConflict(1, request.requestId)
  assert.equal(sessionStorage.getItem(key), null)
  sessionStorage.setItem(key, copy)
  assert.equal(readPendingPayment(1, 7), null)
  assert.equal(savePendingPayment(1, 7, { ...request, requestId: paymentRequestId() }), false)
  clearPendingPayment(1, request.requestId)
  assert.equal(unconfirmedPayment(1), 'conflict:' + request.requestId)
})

test('깨진 글이나 잘못된 유형·금액·이름·날짜·키는 복구하지 않고 지운다', () => {
  savePendingPayment(1, 7, request)
  for (const bad of [null, { paymentType: 'EXTRA' }, { amount: '1' }, { depositorName: ' ' },
    { paidAt: '2026-02-30T14:10:00+09:00' }, { requestId: '123' }]) {
    sessionStorage.setItem(key, bad ? JSON.stringify({ adminId: 7, request: { ...request, ...bad } }) : '{')
    assert.equal(readPendingPayment(1, 7), null)
    assert.equal(sessionStorage.getItem(key), null)
  }
})

test('새 관리자 세션은 접두어가 같은 값만 모두 지운다', () => {
  savePendingPayment(1, 7, request)
  sessionStorage.setItem('ieum-admin-session:other', '1')
  sessionStorage.setItem('other', '2')
  startNewAdminSession()
  assert.equal(sessionStorage.length, 1)
  assert.equal(sessionStorage.getItem('other'), '2')
})

test('새 탭이나 새 세션에는 이름·금액 없이 결과를 모르는 요청 번호만 남고, 그 번호로만 지운다', () => {
  savePendingPayment(1, 7, request)
  startNewAdminSession()
  assert.equal(readPendingPayment(1, 7), null)
  assert.equal(localStorage.length, 1)
  assert.equal(unconfirmedPayment(1), request.requestId)
  assert.equal(unconfirmedPayment(2), null)
  clearPendingPayment(1, paymentRequestId())
  assert.equal(unconfirmedPayment(1), request.requestId)
  clearPendingPayment(1, request.requestId)
  assert.equal(unconfirmedPayment(1), null)
  assert.equal(lastPayment(1), request.requestId)
  assert.equal(lastPayment(2), null)
})

for (const name of ['sessionStorage', 'localStorage']) {
  test(`${name}에 쓰지 못하거나 쓴 값이 다르면 전송할 수 없고 새 요청이 남지 않는다`, () => {
    const storage = globalThis[name]
    storage.setItem = () => { throw new Error('저장 공간 부족') }
    assert.equal(savePendingPayment(1, 7, request), false)
    storage.setItem = () => {}
    assert.equal(savePendingPayment(1, 7, request), false)
    assert.equal(sessionStorage.getItem(key), null)
    assert.equal(unconfirmedPayment(1), null)
  })
}

test('재전송 준비가 실패해도 앞서 보낸 요청과 대조 표식은 남는다', () => {
  savePendingPayment(1, 7, request)
  sessionStorage.setItem = () => { throw new Error('저장 공간 부족') }
  assert.equal(savePendingPayment(1, 7, request), false)
  assert.deepEqual(readPendingPayment(1, 7), request)
  assert.equal(unconfirmedPayment(1), request.requestId)
})

test('저장소가 없으면 전송할 수 없고 읽기·삭제·로그인에서 예외가 나지 않는다', () => {
  globalThis.sessionStorage = undefined
  globalThis.localStorage = undefined
  assert.equal(unconfirmedPayment(1), undefined)
  assert.equal(savePendingPayment(1, 7, request), false)
  assert.equal(readPendingPayment(1, 7), null)
  clearPendingPayment(1, request.requestId)
  startNewAdminSession()
})

test('한국 시각을 붙이고 없는 날짜나 시각은 거절한다', () => {
  assert.equal(paymentTime('2028-02-29T00:01'), '2028-02-29T00:01:00+09:00')
  for (const input of ['', '2026-02-29T10:00', '2026-04-31T10:00', '2026-12-10T24:00']) assert.equal(paymentTime(input), null)
})

test('쉼표와 앞뒤 빈칸을 허용하고 안전한 양의 정수만 금액으로 읽는다', () => {
  assert.equal(paymentAmount(' 1,004,000 '), 1004000)
  assert.equal(paymentAmount('1'), 1)
  for (const input of ['', '0', '0.5', '-1', '1e5', '9007199254740992']) assert.equal(paymentAmount(input), null)
})

test('randomUUID가 없는 환경에서도 UUID v4를 만든다', () => {
  const original = crypto.randomUUID
  try {
    crypto.randomUUID = undefined
    assert.match(paymentRequestId(), /^[\da-f]{8}-[\da-f]{4}-4[\da-f]{3}-[89ab][\da-f]{3}-[\da-f]{12}$/i)
  } finally {
    crypto.randomUUID = original
  }
})
