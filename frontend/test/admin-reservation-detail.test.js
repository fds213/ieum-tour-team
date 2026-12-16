import assert from 'node:assert/strict'
import { after, beforeEach, test } from 'node:test'
import react from '@vitejs/plugin-react'
import { Children, createElement, isValidElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, Outlet, Route, Routes } from 'react-router-dom'
import { createServer } from 'vite'
import { termsMock } from '../src/mocks/content.js'
import { adminDepartureMock, departuresMock } from '../src/mocks/product.js'
import { completeAdminRefundMock } from '../src/mocks/refund.js'
import {
  adminReservationDetailMock, adminReservationListMock, changeAdminReservationStatusMock,
  createAdminRefundMock, createReservationMock, DEMO_PHONE, lookupReservationMock, reservationDetailMock, resetReservationMock,
} from '../src/mocks/reservation.js'
import {
  historyEntryView, paymentSchedule, totalBreakdown, visibleActionNotice,
} from '../src/pages/admin/reservation/detail.js'
import { completionAction } from '../src/pages/admin/reservation/completion.js'
import { formatPhone } from '../src/utils/format.js'

const vite = await createServer({
  configFile: false,
  plugins: [react()],
  server: { middlewareMode: true, ws: false },
  appType: 'custom',
})
after(() => vite.close())

const { AdminPaymentPanel } = await vite.ssrLoadModule('/src/pages/admin/reservation/AdminPaymentPanel.jsx')
const { Detail } = await vite.ssrLoadModule('/src/pages/admin/reservation/AdminReservationDetail.jsx')
const { ReservationCancellation } = await vite.ssrLoadModule('/src/pages/admin/reservation/ReservationCancellation.jsx')
const { ReservationCompletion } = await vite.ssrLoadModule('/src/pages/admin/reservation/ReservationCompletion.jsx')
const { ReservationConfirmation } = await vite.ssrLoadModule('/src/pages/admin/reservation/ReservationConfirmation.jsx')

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

test('관리자 가짜 예약 24건의 출발건 번호는 상품 mock의 실제 출발건과 연결되고 좌석 반환 시 음수가 되지 않는다', () => {
  const rows = adminReservationListMock({ size: 100 }, now).content
  const adminSampleRows = rows.filter((row) => row.id >= 1 && row.id <= 24)
  assert.equal(adminSampleRows.length, 24)
  for (const row of rows) {
    const r = adminReservationDetailMock(row.id, now)
    const departure = adminDepartureMock(r.departure.id, now)
    assert.equal(departure.id, r.departure.id)
    assert.equal(departure.productId, r.departure.productId)
    assert.equal(departure.productName, r.departure.productName)
    // 상품 mock에는 과거 출발건이 없어 COMPLETED는 지난 일정을 유지한 채 같은 상품의 실제 출발건 번호만 연결한다.
    if (r.status !== 'COMPLETED') {
      assert.equal(departure.departureDate, r.departure.departureDate)
      assert.equal(departure.returnDate, r.departure.returnDate)
    }
    if (['REQUESTED', 'CONFIRMED', 'CANCEL_REQUESTED'].includes(r.status)) {
      const seats = r.paxAdult + r.paxChild + r.paxInfant
      assert.ok(r.departure.reservedPax >= seats, `예약 ${r.id}의 확보 좌석(${r.departure.reservedPax})이 예약 인원(${seats})보다 작다`)
    }
  }

  for (const row of adminSampleRows) {
    const before = adminReservationDetailMock(row.id, now)
    if (before.status !== 'REQUESTED' || before.paidAmount > 0) continue
    const beforeReservedPax = before.departure.reservedPax
    const seats = before.paxAdult + before.paxChild + before.paxInfant
    changeAdminReservationStatusMock(row.id, { fromStatus: 'REQUESTED', status: 'CANCELLED', reason: '좌석 반환 확인' }, now)
    const after = adminReservationDetailMock(row.id, now)
    assert.equal(after.departure.reservedPax, beforeReservedPax - seats)
    assert.ok(after.departure.reservedPax >= 0)
  }
})

test('정정된 입금은 빼고 추가요금은 받은 돈에만 더한다', () => {
  const r = adminReservationDetailMock(2, now)
  assert.ok(r.payments.some((p) => p.voidedAt))
  assert.equal(r.paidAmount, r.depositAmount + 5000)
  assert.equal(r.balanceAmount, r.totalAmount - r.depositAmount)
})

test('환불 등록은 상태와 입금액, 수수료를 확인하고 좌석과 환불 대기를 한 번만 갱신한다', () => {
  const before = structuredClone(adminReservationDetailMock(2, now))
  const body = { fromStatus: before.status, status: 'CANCELLED', reasonType: 'CUSTOMER',
    reason: '일정 변경', expectedPaidTotal: before.paidAmount, cancelFee: 5000 }
  const submit = (overrides = {}) => createAdminRefundMock(before.id, { ...body, ...overrides }, now)
  for (const field of ['fromStatus', 'status']) {
    assert.throws(() => submit({ [field]: 'UNKNOWN' }), { status: 400, code: 'INVALID_INPUT' })
  }
  assert.throws(() => submit({ expectedPaidTotal: 1, cancelFee: before.paidAmount + 1 }),
    { status: 409, code: 'REFUND_AMOUNT_CHANGED' })
  assert.throws(() => submit({ reasonType: 'AGENCY' }), { status: 400, code: 'INVALID_INPUT' })
  assert.deepEqual(adminReservationDetailMock(before.id, now), before)
  const result = submit()
  assert.equal(result.refundAmount, before.paidAmount - 5000)
  assert.equal(result.status, 'PENDING')
  assert.throws(() => submit(), { status: 409, code: 'RESERVATION_INVALID_STATUS' })
  const after = adminReservationDetailMock(before.id, now)
  assert.equal(after.status, 'CANCELLED')
  assert.equal(after.paymentStatus, 'REFUND_PENDING')
  assert.equal(after.departure.reservedPax, before.departure.reservedPax - before.travelers.length)
  assert.equal(after.statusHistory.length, before.statusHistory.length + 2)
})

test('전액 수수료로 취소하면 환불 건 없이 예약상태만 바뀐다', () => {
  const before = adminReservationDetailMock(2, now)
  const result = createAdminRefundMock(before.id, { fromStatus: before.status, status: 'CANCELLED',
    reasonType: 'CUSTOMER', reason: '일정 변경', expectedPaidTotal: before.paidAmount, cancelFee: before.paidAmount }, now)
  assert.deepEqual(result, { id: null, status: null, reservationId: before.id, reservationStatus: 'CANCELLED',
    paymentStatus: before.paymentStatus, refundAmount: 0 })
})

test('이체 완료를 기록하면 고객 상세도 관리자 상세와 같은 환불완료를 반환한다', () => {
  const { id, reservationNo, status, paidAmount } = adminReservationDetailMock(1001, now)
  const { accessToken } = lookupReservationMock({ reservationNo, bookerPhone: DEMO_PHONE }, now)
  const refund = createAdminRefundMock(id, {
    fromStatus: status, status: 'CANCELLED', reasonType: 'CUSTOMER',
    reason: '일정 변경', expectedPaidTotal: paidAmount, cancelFee: 0,
  }, now)
  assert.equal(reservationDetailMock(reservationNo, accessToken, now).paymentStatus, 'REFUND_PENDING')
  completeAdminRefundMock(refund.id, {
    fromStatus: 'PENDING', status: 'DONE',
    refundBank: '예시은행', refundHolder: '예시예약자', refundAccount: '00001234',
  }, now)
  assert.equal(reservationDetailMock(reservationNo, accessToken, now).paymentStatus, 'REFUNDED')
  assert.equal(adminReservationDetailMock(id, now).paymentStatus, 'REFUNDED')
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

test('총액 산출 내역이 서버 총액과 맞을 때와 어긋날 때를 구분한다', () => {
  const matched = totalBreakdown({
    travelers: [
      { ageType: 'ADULT', price: 100000 },
      { ageType: 'ADULT', price: 100000 },
      { ageType: 'CHILD', price: 80000 },
    ],
    options: [{ name: '1인실', amount: 50000 }],
    totalAmount: 330000,
  })
  assert.equal(matched.matched, true)
  assert.equal(matched.sum, 330000)
  assert.equal(matched.formula, '성인 100,000원 × 2 + 아동 80,000원 + 1인실 50,000원')

  const mismatched = totalBreakdown({
    travelers: [{ ageType: 'ADULT', price: 100000 }],
    options: [],
    totalAmount: 120000,
  })
  assert.equal(mismatched.matched, false)
  assert.equal(mismatched.sum, 100000)
  assert.equal(mismatched.formula, '성인 100,000원')
})

test('전액 결제는 입금 기한만, 분할 결제는 예약금과 두 기한을 나눠 반환한다', () => {
  assert.deepEqual(
    paymentSchedule({
      paymentPlan: 'FULL',
      depositAmount: 30000,
      depositDueAt: '2026-12-10T23:59:59+09:00',
      balanceDueAt: null,
    }),
    [
      { label: '결제 방식', value: '전액 결제' },
      { label: '입금 기한', value: '2026.12.10 (목) 23:59', numeric: true },
    ],
  )
  assert.deepEqual(
    paymentSchedule({
      paymentPlan: 'DEPOSIT',
      depositAmount: 90000,
      depositDueAt: '2026-12-10T23:59:59+09:00',
      balanceDueAt: '2026-12-15T23:59:59+09:00',
    }),
    [
      { label: '결제 방식', value: '예약금 먼저, 잔금 나중' },
      { label: '예약금', value: '90,000원', numeric: true },
      { label: '예약금 기한', value: '2026.12.10 (목) 23:59', numeric: true },
      { label: '잔금 기한', value: '2026.12.15 (화) 23:59', numeric: true },
    ],
  )
})

test('이력 항목은 예약·결제를 구분하고 이름이 없는 상태 코드는 원래 값을 유지한다', () => {
  const booking = historyEntryView({
    field: 'STATUS',
    fromValue: 'REQUESTED',
    toValue: 'CONFIRMED',
    changedByType: 'ADMIN',
    changedByName: '관리자',
    createdAt: '2026-12-08T10:30:00+09:00',
    reason: '일정 확인',
  })
  assert.equal(booking.kind, '예약상태')
  assert.equal(booking.fromLabel, '예약접수')
  assert.equal(booking.toLabel, '예약확정')
  assert.equal(booking.actor, '관리자')

  const unknown = historyEntryView({
    field: 'PAYMENT_STATUS',
    fromValue: 'LEGACY_WAIT',
    toValue: 'FUTURE_CODE',
    changedByType: 'SYSTEM',
    changedByName: null,
    createdAt: '2026-12-08T11:00:00+09:00',
    reason: null,
  })
  assert.equal(unknown.kind, '결제상태')
  assert.equal(unknown.fromLabel, 'LEGACY_WAIT')
  assert.equal(unknown.toLabel, 'FUTURE_CODE')
  assert.equal(unknown.actor, '시스템')
})

test('확정 성공 안내는 취소 후 사라지고, 상태 충돌은 처리 영역이 닫힌 뒤에만 상단에 보인다', () => {
  const confirmed = { kind: 'success', fromStatus: 'REQUESTED', targetStatus: 'CONFIRMED', text: '예약을 확정했습니다.' }
  assert.deepEqual(visibleActionNotice(confirmed, { status: 'REQUESTED' }), { tone: 'info', text: '예약을 확정했습니다.' })
  assert.deepEqual(visibleActionNotice(confirmed, { status: 'CONFIRMED' }), { tone: 'info', text: '예약을 확정했습니다.' })
  assert.equal(visibleActionNotice(confirmed, { status: 'CANCELLED' }), null)

  const conflict = { kind: 'error', activeStatuses: ['REQUESTED', 'CONFIRMED'], text: '상태가 바뀌었습니다.' }
  assert.equal(visibleActionNotice(conflict, { status: 'CONFIRMED' }), null)
  assert.deepEqual(visibleActionNotice(conflict, { status: 'CANCELLED' }), { tone: 'error', text: '상태가 바뀌었습니다.' })
})

/** React 요소 트리에서 조건에 맞는 첫 요소를 찾는다. */
function findElement(node, predicate) {
  if (!isValidElement(node)) return null
  if (predicate(node)) return node
  let found = null
  Children.forEach(node.props?.children, (child) => {
    if (!found) found = findElement(child, predicate)
  })
  return found
}

/** 관리자 레이아웃 컨텍스트(Outlet)와 라우터 안에서 화면을 문자열로 그린다. */
function renderInAdmin(element) {
  function Layout() {
    return createElement(Outlet, { context: { id: 1 } })
  }
  return renderToStaticMarkup(
    createElement(
      MemoryRouter,
      null,
      createElement(
        Routes,
        null,
        createElement(Route, { element: createElement(Layout) }, createElement(Route, { index: true, element })),
      ),
    ),
  )
}

/** 시험 동안만 전역 속성(window·document)을 임시로 덮어쓰고 끝날 때 되돌린다. */
function stubGlobal(t, name, value) {
  const original = Object.getOwnPropertyDescriptor(globalThis, name)
  Object.defineProperty(globalThis, name, { configurable: true, writable: true, value })
  t.after(() => {
    if (original) Object.defineProperty(globalThis, name, original)
    else delete globalThis[name]
  })
}

test('입금 패널은 총액과 산출 내역 합이 어긋날 때만 서버 총액·잔금을 유지한 채 확인 필요 안내를 그린다', () => {
  const base = adminReservationDetailMock(1, now)
  const mismatched = {
    ...base,
    travelers: [{ ...base.travelers[0], ageType: 'ADULT', price: 100000 }],
    options: [],
    totalAmount: 120000,
    paidAmount: 0,
    balanceAmount: 120000,
    payments: [],
  }
  const alertHtml = renderInAdmin(createElement(AdminPaymentPanel, {
    reservation: mismatched, blocked: false, reload: () => {}, marker: null,
  }))
  assert.match(alertHtml, /<h2[^>]*>입금 내역<\/h2>/)
  assert.match(alertHtml, /남은 잔금<\/dt><dd>120,000원<\/dd>/)
  assert.match(alertHtml, /총액<\/dt><dd>120,000원<\/dd>/)
  assert.match(alertHtml, /role="alert"[^>]*>산출 내역 합계\(100,000원\)가 총액과 다릅니다\. 내역 확인이 필요합니다\.<\/p>/)

  const matchedHtml = renderInAdmin(createElement(AdminPaymentPanel, {
    reservation: { ...mismatched, totalAmount: 100000, balanceAmount: 100000 },
    blocked: false, reload: () => {}, marker: null,
  }))
  assert.match(matchedHtml, /성인 100,000원/)
  assert.doesNotMatch(matchedHtml, /내역 확인이 필요합니다/)
})

test('예약 거절·취소 제출은 이전 결과 안내를 먼저 비운 뒤 취소 완료 안내를 전달한다', async (t) => {
  const reservation = { ...adminReservationDetailMock(1, now), status: 'CONFIRMED', paidAmount: 0 }
  const results = []
  let reloaded = 0
  let tree = null
  let typed = false

  function Probe() {
    tree = ReservationCancellation({
      reservation,
      blocked: false,
      reload: () => { reloaded += 1 },
      onResult: (value) => results.push(value),
    })
    if (!typed) {
      typed = true
      const textarea = findElement(tree, (el) => el.props?.id === 'cancelReason' && typeof el.props?.onChange === 'function')
      textarea.props.onChange({ target: { value: '고객 일정 변경' } })
    }
    return tree
  }

  renderToStaticMarkup(createElement(Probe))
  stubGlobal(t, 'window', { confirm: () => true })
  stubGlobal(t, 'document', { cookie: 'XSRF-TOKEN=test' })
  let resolveFetch
  let markFetchStarted
  const fetchStarted = new Promise((resolve) => { markFetchStarted = resolve })
  t.mock.method(globalThis, 'fetch', () => {
    markFetchStarted()
    return new Promise((resolve) => { resolveFetch = resolve })
  })

  const cancelButton = findElement(tree, (el) => el.type === 'button' && el.props?.children === '예약 취소')
  assert.ok(cancelButton)
  const pending = cancelButton.props.onClick()
  await fetchStarted
  assert.deepEqual(results, [null])

  resolveFetch(Response.json({
    success: true, data: { id: reservation.id, status: 'CANCELLED', paymentStatus: 'UNPAID' },
  }))
  await pending

  assert.deepEqual(results, [
    null,
    {
      kind: 'success',
      fromStatus: 'CONFIRMED',
      targetStatus: 'CANCELLED',
      text: '예약을 취소하고 좌석을 반환했습니다.',
    },
  ])
  assert.equal(reloaded, 1)
})

test('예약 확정 제출은 입금 전 확인 뒤 이전 결과 안내를 비우고 확정 완료 안내를 전달한다', async (t) => {
  const reservation = { ...adminReservationDetailMock(1, now), status: 'REQUESTED', paymentStatus: 'UNPAID' }
  const results = []
  const confirmMessages = []
  let reloaded = 0
  let tree = null
  let typed = false

  function Probe() {
    tree = ReservationConfirmation({
      reservation,
      blocked: false,
      reload: () => { reloaded += 1 },
      onResult: (value) => results.push(value),
    })
    if (!typed) {
      typed = true
      const textarea = findElement(tree, (el) => el.props?.id === 'confirmReason' && typeof el.props?.onChange === 'function')
      textarea.props.onChange({ target: { value: '입금 일정 확인' } })
    }
    return tree
  }

  renderToStaticMarkup(createElement(Probe))
  stubGlobal(t, 'window', { confirm: (message) => { confirmMessages.push(message); return true } })
  stubGlobal(t, 'document', { cookie: 'XSRF-TOKEN=test' })
  t.mock.method(globalThis, 'fetch', async () => Response.json({
    success: true, data: { id: reservation.id, status: 'CONFIRMED', paymentStatus: 'UNPAID' },
  }))

  const form = findElement(tree, (el) => el.type === 'form')
  assert.ok(form)
  await form.props.onSubmit({ preventDefault() {} })

  assert.equal(confirmMessages.length, 1)
  assert.deepEqual(results, [
    null,
    {
      kind: 'success',
      fromStatus: 'REQUESTED',
      targetStatus: 'CONFIRMED',
      text: '예약을 확정했습니다.',
    },
  ])
  assert.equal(reloaded, 1)
})

test('예약 상세는 확정·취소 결과를 상태 줄 아래에 그리고 같은 화면에서 안내를 비우면 제거한다', () => {
  const reservation = { ...adminReservationDetailMock(1, now), status: 'REQUESTED' }
  let step = 0
  let confirmedTree = null

  function Probe() {
    const tree = Detail({ reservation, blocked: false, reload: () => {}, marker: null })
    if (step === 0) {
      step = 1
      const confirmation = findElement(tree, (el) => el.type === ReservationConfirmation)
      confirmation.props.onResult({
        kind: 'success', fromStatus: 'REQUESTED', targetStatus: 'CONFIRMED', text: '예약을 확정했습니다.',
      })
    } else if (step === 1) {
      step = 2
      confirmedTree = tree
      const cancellation = findElement(tree, (el) => el.type === ReservationCancellation)
      cancellation.props.onResult(null)
    }
    return tree
  }

  const clearedHtml = renderInAdmin(createElement(Probe))
  assert.ok(confirmedTree, '확정 안내가 표시된 화면을 먼저 거쳐야 한다')
  const confirmedHtml = renderInAdmin(confirmedTree)
  const statusIdx = confirmedHtml.indexOf('예약접수')
  const noticeIdx = confirmedHtml.indexOf('예약을 확정했습니다.')
  const summaryIdx = confirmedHtml.indexOf('예약 요약')
  assert.ok(statusIdx >= 0 && noticeIdx > statusIdx && summaryIdx > noticeIdx)

  assert.doesNotMatch(clearedHtml, /예약을 확정했습니다\./)
})

test('귀국일 전에는 숨기고 귀국일부터 결제완료 또는 0원 입금대기만 받는다', () => {
  const departure = { status: 'DEPARTED', returnDate: '2026-12-20' }
  const r = { status: 'CONFIRMED', paymentStatus: 'PAID', totalAmount: 50000, departure }
  const today = departure.returnDate
  assert.equal(completionAction(r, '2026-12-19'), null)
  assert.equal(completionAction(r, today), 'COMPLETED')
  assert.equal(completionAction({ ...r, departure: { ...departure, status: 'CANCELLED' } }, today), null)
  assert.equal(completionAction({ ...r, paymentStatus: 'DEPOSIT_PAID' }, today), 'PAYMENT_REQUIRED')
  assert.equal(completionAction({ ...r, paymentStatus: 'UNPAID', totalAmount: 0 }, today), 'COMPLETED')
})

test('가장 최근 여행완료 이력의 한국 날짜로 되돌리고 가짜 서버도 좌석과 확정 시각을 유지한다', () => {
  const now = new Date('2026-12-19T15:00:00Z')
  const next = new Date('2026-12-20T15:00:00Z')
  const first = structuredClone(adminReservationDetailMock(6, now))
  const undo = { fromStatus: 'COMPLETED', status: 'CONFIRMED', reason: '착오' }
  assert.equal(completionAction({ ...first, statusHistory: [] }, '2026-12-20'), null)
  changeAdminReservationStatusMock(6, undo, now)
  const complete = { fromStatus: 'CONFIRMED', status: 'COMPLETED', reason: '귀국' }
  changeAdminReservationStatusMock(6, complete, next)
  assert.throws(() => changeAdminReservationStatusMock(6, complete, next), { status: 409 })
  const latest = adminReservationDetailMock(6, next)
  assert.equal(completionAction(latest, '2026-12-21'), 'CONFIRMED')
  assert.equal(completionAction(latest, '2026-12-22'), null)
  assert.equal(latest.confirmedAt, first.confirmedAt)
  assert.equal(latest.departure.reservedPax, first.departure.reservedPax)
  assert.equal(latest.statusHistory[0].reason, '귀국')
})

test('여행완료 확인 창에서 한 번 제출하고 성공·충돌·입력 오류·응답 유실 뒤 상세를 다시 읽는다', async (t) => {
  const reservation = adminReservationDetailMock(3, now)
  const today = reservation.departure.returnDate
  const unpaid = { ...reservation, paymentStatus: 'DEPOSIT_PAID' }
  assert.match(renderInAdmin(createElement(ReservationCompletion, { reservation: unpaid, today })), /결제완료 뒤/)
  stubGlobal(t, 'document', { cookie: 'XSRF-TOKEN=test' })
  for (const status of [200, 409, 400, 0]) {
    const results = []
    const reload = t.mock.fn()
    const request = t.mock.method(globalThis, 'fetch', async () => {
      if (!status) throw new TypeError()
      return Response.json({ success: status === 200, error: { message: '확인' } }, { status })
    })
    let form
    function Probe() {
      const tree = ReservationCompletion({ reservation, today, reload, onResult: (r) => results.push(r) })
      form = findElement(tree, (el) => el.type === 'form')
      if (!form) findElement(tree, (el) => el.type === 'button').props.onClick()
      return tree
    }
    const html = renderToStaticMarkup(createElement(Probe))
    assert.ok(html.includes(reservation.reservationNo) && html.includes('귀국일') && html.includes('오늘 안에만'))
    await form.props.onSubmit({ preventDefault() {}, currentTarget: { elements: { reason: { value: ' 귀국 ' } } } })
    assert.equal(request.mock.callCount(), 1)
    assert.equal(reload.mock.callCount(), 1)
    assert.equal(results.at(-1).kind, status === 200 ? 'success' : 'error')
    request.mock.restore()
  }
})
