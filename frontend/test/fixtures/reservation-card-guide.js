import { act, createElement as h } from 'react'
import { createRoot } from 'react-dom/client'
import { MemoryRouter } from 'react-router-dom'
import { CardPaymentReturnReady } from '../../src/pages/reservation/cardPaymentSession.js'
import { PaymentGuide } from '../../src/pages/reservation/PaymentGuide.jsx'
import { saveAccess } from '../../src/pages/reservation/reservationAccess.js'
import { reservation } from './reservation-card-data.js'

// 브라우저에서 주문 준비 응답과 스크립트 삽입만 가로챈다. 외부 스크립트는 시험 페이지 정책으로도 막는다.
async function exercise(data) {
  window.IS_REACT_ACT_ENVIRONMENT = true
  const box = document.getElementById('root')
  const root = createRoot(box)
  const check = (ok, label) => { if (!ok) throw new Error(label) }
  const calls = []
  const requests = []
  let loads = 0
  let reads = 0
  let key = 0
  let reply
  const order = { orderId: 'order-11', orderName: '시험 여행', paymentType: 'DEPOSIT', amount: 50000, clientKey: 'test_ck_fixture' }
  document.cookie = 'XSRF-TOKEN=fixture'
  saveAccess({ reservationNo: data.reservationNo, accessToken: 'fixture' })
  window.fetch = async (path, options) => {
    requests.push({ path, ...options })
    if (reply instanceof Response) return reply
    return typeof reply === 'string'
      ? Response.json({ success: false, error: { code: 'CARD_PAYMENT_' + reply } }, { status: reply === 'NOT_FOUND' ? 404 : 409 })
      : Response.json({ success: true, data: reply })
  }
  document.head.append = (script) => {
    check(script.src === 'https://js.tosspayments.com/v2/standard' && script.referrerPolicy === 'no-referrer', '스크립트 주소')
    if (++loads === 1) return script.onerror()
    window.TossPayments = (client) => ({
      payment: ({ customerKey }) => ({ requestPayment: (params) => {
        if (params.orderId === 'failure') throw new Error('열기 실패')
        calls.push({ client, customerKey, params })
      } }),
    })
    window.TossPayments.ANONYMOUS = 'anonymous'
    script.onload()
  }

  // 새 상세를 열어 실제 결제 단추를 누르고 반영을 기다린다.
  async function click(response, member = false, ready = true) {
    reply = response
    const reservation = member ? { ...data, cardPayment: { state: 'PAYABLE', payBy: 'MEMBER_SESSION' } } : data
    await act(async () => {
      const view = h(MemoryRouter, { key: ++key }, h(PaymentGuide, { reservation, member, refresh: () => reads++ }))
      root.render(ready ? view : h(CardPaymentReturnReady, { value: false }, view))
    })
    const button = box.querySelector('button')
    if (!ready) {
      check(!button && !box.querySelector('a'), '복귀 경로가 없으면 결제 단추와 링크 없음')
      return
    }
    check(button?.textContent === '테스트 결제', '결제 단추')
    await act(async () => { button.click(); button.click() })
  }
  for (const member of [false, true]) {
    await click(order, member, false)
  }
  check(!requests.length && !loads && !calls.length, '복귀 경로가 없으면 주문 준비·스크립트·결제창 0회')
  await click(order)
  check(box.textContent.includes('지금은 카드로 결제할 수 없습니다.') && !calls.length, '스크립트 실패 안내')
  await click(order)
  const { client, customerKey, params } = calls[0]
  check(client === order.clientKey && customerKey === 'anonymous', '업체 초기화')
  const base = location.origin + '/reservations/card-payment'
  check(params.successUrl === base + '/success' && params.failUrl === base + '/fail', '복귀 주소')
  check(params.windowTarget === 'self' && params.method === 'CARD' && params.card.flowMode === 'DIRECT'
    && params.card.cardCompany === '91' && params.amount.currency === 'KRW' && params.amount.value === 50000, '농협 결제창')
  check(params.orderId === order.orderId && !Object.keys(params).some(k => k.startsWith('customer')), '주문·개인정보')
  const saved = JSON.parse(sessionStorage.getItem('ieum-card-payment'))
  check(Object.keys(saved).sort().join() === 'amount,orderId,payBy,paymentType,reservationNo'
    && saved.orderId === order.orderId && saved.amount === 50000 && saved.paymentType === 'DEPOSIT'
    && saved.reservationNo === data.reservationNo && saved.payBy === 'RESERVATION_TOKEN', '탭 보관 값')
  const guestPath = '/reservations/' + data.reservationNo + '/card-payments'
  check(requests[1].path === '/api' + guestPath && requests[1].headers['X-Reservation-Token'] === 'fixture', '비회원 준비')
  await click(order, true)
  check(requests[2].path === '/api/me' + guestPath && !('X-Reservation-Token' in requests[2].headers), '회원 준비')
  check(loads === 2 && calls.length === 2, '스크립트 재사용')
  calls.length = 0
  sessionStorage.removeItem('ieum-card-payment')
  await click({ ...order, paymentType: 'BALANCE' })
  check(!calls.length && reads === 1, '예약금과 잔금이 모두 50,000원이어도 종류가 바뀌면 결제창 0회, 상세 재조회 1회')
  await click({ ...order, amount: 50100 })
  check(!calls.length && reads === 2 && !sessionStorage.getItem('ieum-card-payment'), '금액 변경')
  for (const code of ['NOT_FOUND', 'NOT_PAYABLE', 'EXPIRED', 'CONFLICT']) {
    const before = reads
    await click(code)
    check(reads === before + 1, code)
  }
  await click('UNAVAILABLE')
  check(box.textContent.includes('잠시 뒤 다시 시도해 주세요.'), '준비 불가')
  await click('IN_PROGRESS')
  const refresh = box.querySelector('button')
  check(refresh.textContent === '결과 새로 보기' && !box.textContent.includes('테스트 결제'), '승인 중')
  refresh.click()
  check(reads === 7 && !calls.length && requests.every(r => r.method === 'POST' && !r.body), '재조회와 준비 본문')
  for (const [status, code] of [[401, 'UNAUTHORIZED'], [403, 'RESERVATION_ACCESS_DENIED'], [403, 'FORBIDDEN']]) {
    await click(Response.json({ success: false, error: { code } }, { status }), true)
  }
  check(reads === 9 && box.querySelector('[role=alert]'), '세션·조회 만료는 재조회, 쓰기 거절은 오류 안내')
  await click({ ...order, clientKey: 'invalid' })
  check(!calls.length && box.querySelector('[role=alert]'), '시험용 키만 허용')
  await click({ ...order, orderId: 'failure' })
  check(!sessionStorage.getItem('ieum-card-payment') && box.querySelector('[role=alert]'), '결제창 열기 실패 뒤 정리')
  return '통과'
}

const report = window.fetch.bind(window)
const result = await exercise(reservation).catch(error => ({ error: error.stack }))
await report('/__reservation-test-result', { method: 'POST', body: JSON.stringify(result) })
