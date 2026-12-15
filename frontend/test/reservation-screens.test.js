import assert from 'node:assert/strict'
import { after, test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { createServer } from 'vite'

const vite = await createServer({
  configFile: false,
  plugins: [react()],
  server: { middlewareMode: true, ws: false },
  appType: 'custom',
})
after(() => vite.close())

const { BookingForm } = await vite.ssrLoadModule('/src/pages/reservation/ReservationNew.jsx')
const { CompleteView } = await vite.ssrLoadModule('/src/pages/reservation/ReservationComplete.jsx')
const { DetailView } = await vite.ssrLoadModule('/src/pages/reservation/ReservationDetail.jsx')

const departure = {
  id: 301,
  productId: 3,
  productName: '시험 상품',
  departureDate: '2026-12-20',
  returnDate: '2026-12-20',
  nights: 0,
  days: 1,
  bookable: true,
  remainingPax: null,
  prices: [{ ageType: 'ADULT', price: 0 }],
  paymentPlans: ['FULL'],
}
const reservation = {
  reservationNo: 'IE-261215-ABC123',
  status: 'REQUESTED',
  paymentStatus: 'UNPAID',
  paymentPlan: 'FULL',
  requestedAt: '2026-12-15T12:00:00+09:00',
  departure,
  paxAdult: 2,
  paxChild: 0,
  paxInfant: 1,
  totalAmount: 0,
  paidAmount: 0,
  nextPayment: { paymentType: 'FULL', amount: 0, dueAt: '2026-12-16T12:00:00+09:00' },
  travelers: [],
  payments: [],
}

// 화면의 초기 HTML에서 폼의 상태와 읽기 순서를 확인한다
function render(Component, props) {
  return renderToStaticMarkup(createElement(MemoryRouter, null, createElement(Component, props)))
}

test('C-10 시행 약관이 없으면 전체 동의를 체크하지 않고 신청을 막는다', () => {
  const html = render(BookingForm, { departure, terms: [], searchParams: new URLSearchParams('adult=1') })
  const allAgreed = html.match(/<input[^>]*id="field-agreedTermIds"[^>]*>/)?.[0] ?? ''
  assert.match(html, /동의할 약관을 준비 중입니다/)
  assert.match(allAgreed, /disabled/)
  assert.doesNotMatch(allAgreed, /checked/)
  assert.match(html, /<button[^>]*disabled[^>]*>예약 신청하기<\/button>/)
})

test('C-10 출발건의 남은 자리가 신청 인원보다 적으면 신청서를 열지 않는다', () => {
  const html = render(BookingForm, {
    departure: { ...departure, remainingPax: 1 },
    terms: [],
    searchParams: new URLSearchParams('adult=2'),
  })
  assert.match(html, /남은 자리\(1석\)보다 많은 인원/)
  assert.doesNotMatch(html, /예약 신청하기/)
})

test('C-11 신청 내용에 연령별 인원을 표시한다', () => {
  const html = render(CompleteView, { reservation })
  assert.match(html, /<dt>인원<\/dt><dd>성인 2명 · 유아 1명<\/dd>/)
  assert.match(html, /<h2[^>]*id="payment-guide-title"/)
})

test('C-13 여행 정보가 여행자·예약자보다 먼저 나오고 입금 안내 제목은 한 단계 낮다', () => {
  const html = render(DetailView, { reservation })
  assert.match(html, /<h3[^>]*id="payment-guide-title"/)
  const headings = [...html.matchAll(/<h2[^>]*>([^<]+)<\/h2>/g)].map((match) => match[1])
  assert.deepEqual(headings, ['신청 현황', '여행 정보', '금액', '여행자', '예약자'])
})
