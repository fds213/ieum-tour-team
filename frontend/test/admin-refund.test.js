import assert from 'node:assert/strict'
import test from 'node:test'
import { completeAdminRefund, getAdminRefunds } from '../src/api/refund.js'
import { completeAdminRefundMock, getAdminRefundsMock } from '../src/mocks/refund.js'
import { adminReservationDetailMock, adminReservationListMock } from '../src/mocks/reservation.js'

const request = {
  fromStatus: 'PENDING', status: 'DONE',
  refundBank: '예시은행', refundHolder: '예시예약자', refundAccount: '00001234',
}

test('환불 대기 필터와 0부터 세는 쪽 번호를 보내고 완료는 환불 번호와 CSRF를 사용한다', async (t) => {
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method === 'GET') {
      assert.equal(url, '/api/admin/refunds?status=PENDING&page=0&size=20')
      return Response.json({ success: true, data: { content: [] } })
    }
    assert.equal(url, '/api/admin/refunds/91')
    assert.equal(options.method, 'PATCH')
    assert.equal(options.headers['X-XSRF-TOKEN'], 'example')
    assert.deepEqual(JSON.parse(options.body), request)
    return Response.json({ success: false, error: { code: 'REFUND_INVALID_STATUS', message: '이미 처리된 환불입니다.' } }, { status: 409 })
  })
  const oldDocument = globalThis.document
  globalThis.document = { cookie: 'XSRF-TOKEN=example' }
  t.after(() => { if (oldDocument) globalThis.document = oldDocument; else delete globalThis.document })

  assert.deepEqual(await getAdminRefunds({ status: 'PENDING', page: 0, size: 20 }), { content: [] })
  await assert.rejects(completeAdminRefund(91, request), { status: 409, code: 'REFUND_INVALID_STATUS' })
})

test('행사취소 예시를 완료하면 환불 목록과 새 탭의 예약 결제상태에 반영한다', async (t) => {
  const saved = new Map()
  const descriptor = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: {
    getItem: (key) => saved.get(key) ?? null,
    setItem: (key, value) => saved.set(key, value),
  } })
  t.after(() => {
    if (descriptor) Object.defineProperty(globalThis, 'localStorage', descriptor)
    else delete globalThis.localStorage
  })

  const { content: [eventRefund], page } = getAdminRefundsMock({ page: 1, size: 1 })
  assert.equal(page.totalPages, 2)
  assert.equal(eventRefund.reasonType, 'AGENCY')
  assert.equal(eventRefund.cancelFee, 0)
  const before = adminReservationDetailMock(eventRefund.reservationId)
  assert.equal(before.paymentStatus, 'REFUND_PENDING')
  assert.equal(eventRefund.paidTotal, before.paidAmount)
  const example = adminReservationDetailMock(19)
  assert.equal(example.paymentStatus, 'REFUNDED')
  const [exampleDone, examplePending] = example.statusHistory
  assert.equal(examplePending.toValue, 'REFUND_PENDING')
  assert.ok(Date.parse(exampleDone.createdAt) > Date.parse(examplePending.createdAt))
  assert.equal(getAdminRefundsMock({ status: 'DONE' }).content[0].refundedAt, exampleDone.createdAt)
  assert.equal(eventRefund.refundAmount, eventRefund.paidTotal)
  assert.throws(() => completeAdminRefundMock(eventRefund.id, { ...request, refundAccount: '123-456' }),
    { status: 400, code: 'INVALID_INPUT' })
  assert.throws(() => completeAdminRefundMock(999, request), { status: 404, code: 'REFUND_NOT_FOUND' })
  const completed = completeAdminRefundMock(eventRefund.id, request)
  assert.equal(completed.paymentStatus, 'REFUNDED')
  assert.equal(adminReservationDetailMock(eventRefund.reservationId).paymentStatus, 'REFUNDED')
  const { adminReservationDetailMock: detailFromNewTab } = await import('../src/mocks/reservation.js?new-tab')
  const reopened = detailFromNewTab(eventRefund.reservationId)
  assert.equal(reopened.paymentStatus, 'REFUNDED')
  assert.equal(reopened.statusHistory[0].toValue, 'REFUNDED')
  assert.equal(reopened.statusHistory[0].createdAt, completed.refundedAt)
  assert.deepEqual(adminReservationListMock({ paymentStatus: ['REFUNDED'] }).content.map((row) => row.id).sort(), [12, 19])
  assert.deepEqual([...saved.values()], [completed.refundedAt])
  assert.equal(getAdminRefundsMock().page.totalElements, 1)
  const { content: [latest] } = getAdminRefundsMock({ status: 'DONE', size: 1 })
  assert.deepEqual(latest, { ...eventRefund, status: 'DONE', refundedAt: completed.refundedAt })
  assert.throws(() => completeAdminRefundMock(eventRefund.id, request), { status: 409, code: 'REFUND_INVALID_STATUS' })

  // 다른 탭이 저장한 완료 기록은 현재 모듈의 메모리에 없어도 읽을 수 있다.
  saved.set('ieum-mock-refund-completed:5', completed.refundedAt)
  assert.equal(detailFromNewTab(5).paymentStatus, 'REFUNDED')
  assert.equal(getAdminRefundsMock().page.totalElements, 0)
})
