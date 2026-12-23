import assert from 'node:assert/strict'
import { after, test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement as h } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { createServer } from 'vite'
import { reservation } from './fixtures/reservation-card-data.js'

const vite = await createServer({ configFile: false, plugins: [react()], server: { middlewareMode: true, ws: false } })
after(() => vite.close())
const { CompleteView } = await vite.ssrLoadModule('/src/pages/reservation/ReservationComplete.jsx')
const { DetailView } = await vite.ssrLoadModule('/src/pages/reservation/ReservationDetail.jsx')
const { ReservationResult } = await vite.ssrLoadModule('/src/pages/member/MemberReservations.jsx')
const { CardPaymentReturnReady } = await vite.ssrLoadModule('/src/pages/reservation/cardPaymentSession.js')
const { nextPayment } = reservation

// 실제 완료·상세 화면에 같은 응답을 넣는다.
function render(View, data, ready = true) {
  const props = View === ReservationResult ? { data, reservationNo: data.reservationNo, settings: null } : { reservation: data }
  const view = h(MemoryRouter, null, h(View, props))
  return renderToStaticMarkup(ready ? view : h(CardPaymentReturnReady, { value: false }, view))
}

for (const View of [CompleteView, DetailView]) {
  test(View.name + ' 카드 상태 여섯 가지의 안내와 단추, 기한이 지나도 낼 수 있는 예약금', () => {
    const blocked = render(View, reservation, false)
    assert.match(blocked, /예약금 50,000원.*지금은 카드 결제를 이용할 수 없습니다/)
    assert.doesNotMatch(blocked, /<button[^>]*>테스트 결제|내 예약에서 결제/)
    if (View === CompleteView) {
      assert.ok(blocked.includes('카드 결제가 승인되면 입금 내역과 결제 상태에 반영됩니다. 예약은 담당자가 확인한 뒤 확정합니다.'))
      assert.doesNotMatch(blocked, /결제가 확인되면 예약이 확정됩니다/)
    }
    const html = render(View, reservation)
    assert.match(html, /예약금 50,000원.*기한이 지났습니다.*농협카드.*<button[^>]*>테스트 결제/)
    assert.doesNotMatch(html, /입금 계좌|위 계좌/)
    if (View === DetailView) assert.match(html, /결제 수단<\/dt><dd>테스트 카드/)
    if (View === CompleteView) assert.match(html, /잔금 결제 기한은 2099.11.23/)
    const future = (paymentType) => render(View, { ...reservation, nextPayment: { paymentType, amount: 50000, dueAt: reservation.balanceDueAt } })
    assert.match(future('DEPOSIT'), /자리가 풀릴/)
    assert.doesNotMatch(future('BALANCE'), /자리가 풀릴/)
    for (const [state, text] of Object.entries({
      CONFIRMING: /결제를 확인하고 있습니다. 다시 결제하지 마세요.*<button[^>]*>결과 새로 보기/,
      CHECK_REQUIRED: /담당자가 결제를 확인하고 있습니다. 다시 결제하지 마세요.*상담/,
      CLOSED: /첫 입금 기한이 지났습니다. 지금은 이 예약을 카드로 결제할 수 없습니다. 담당자에게 문의해 주세요./,
      UNAVAILABLE: /지금은 카드로 결제할 수 없습니다. 잠시 뒤 다시 시도해 주세요./,
      NONE: /^(?!.*카드 결제 안내)/,
    })) {
      const next = ['NONE', 'CHECK_REQUIRED', 'CONFIRMING'].includes(state) ? null : nextPayment
      const result = render(View, { ...reservation, nextPayment: next, cardPayment: { state, payBy: 'RESERVATION_TOKEN' } })
      assert.match(result, text)
      assert.doesNotMatch(result, /<button[^>]*>테스트 결제|내 예약에서 결제|입금 계좌/)
    }
  })

  test(View.name + ' 회원의 신청 직후에는 내 예약 링크만 보이고 내 예약에서는 결제한다', () => {
    const data = { ...reservation, cardPayment: { state: 'PAYABLE', payBy: 'MEMBER_SESSION' } }
    for (const screen of [View, ReservationResult]) {
      const blocked = render(screen, data, false)
      assert.ok(blocked.includes('지금은 카드 결제를 이용할 수 없습니다. 담당자에게 문의해 주세요.'))
      assert.doesNotMatch(blocked, /<button[^>]*>테스트 결제|내 예약에서 결제/)
    }
    assert.match(render(View, data), /href="\/me\/reservations\/IE-DEMO-0011"[^>]*>내 예약에서 결제/)
    assert.doesNotMatch(render(View, data), /<button[^>]*>테스트 결제/)
    assert.match(render(ReservationResult, data), /<button[^>]*>테스트 결제/)
  })

  test(View.name + ' 무통장은 첫 입금에만 자리 해제와 48시간을 알린다', () => {
    const bank = { ...reservation, paymentMethod: 'BANK_TRANSFER', cardPayment: null }
    assert.match(render(View, bank), /신청 뒤 48시간 이내.*입금 계좌.*입금자명.*자리가 풀릴/)
    if (View === CompleteView) assert.match(render(View, bank), /입금 기한까지 위 계좌로 입금해 주세요. 입금이 확인되면 예약이 확정됩니다./)
    const balance = render(View, { ...bank, nextPayment: { ...nextPayment, paymentType: 'BALANCE' } })
    assert.match(balance, /잔금 입금 안내.*입금 계좌.*입금자명/)
    assert.doesNotMatch(balance, /48시간|자리가 풀릴|테스트 결제/)
  })
}
