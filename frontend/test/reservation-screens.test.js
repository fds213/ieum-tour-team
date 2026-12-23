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
const { ReservationLookup } = await vite.ssrLoadModule('/src/pages/reservation/ReservationLookup.jsx')
const { bookingDepartureMock, paymentPlansOf } = await vite.ssrLoadModule('/src/mocks/reservation.js')
const { departuresMock } = await vite.ssrLoadModule('/src/mocks/product.js')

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
function render(Component, props, initialEntries) {
  return renderToStaticMarkup(
    createElement(MemoryRouter, initialEntries ? { initialEntries } : null, createElement(Component, props)),
  )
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

test('신청서의 예약금 선택은 잔금 기한이 같은 날에 1초라도 늦으면 가능하다', () => {
  assert.deepEqual(paymentPlansOf('2026-12-24', 7, '2026-12-15T23:59:58+09:00'), ['FULL', 'DEPOSIT'])
  assert.deepEqual(paymentPlansOf('2026-12-24', 7, '2026-12-15T23:59:59+09:00'), ['FULL'])
})

test('C-11과 C-13은 실제 첫 입금 기한이 48시간일 때만 48시간 안내를 한다', () => {
  for (const view of [CompleteView, DetailView]) {
    const html = (paymentType, dueAt, amount = 1000) => render(view, {
      reservation: { ...reservation, nextPayment: { paymentType, amount, dueAt } },
    })
    const due = '2026-12-17T12:00:00+09:00'
    assert.match(html('FULL', due), /신청 뒤 48시간 이내 입금/)
    assert.match(html('DEPOSIT', due), /신청 뒤 48시간 이내 입금/)
    const capped = html('FULL', '2026-12-16T23:59:59+09:00')
    assert.match(capped, /2026\.12\.16 \(수\) 23:59/)
    assert.doesNotMatch(capped, /48시간/)
    assert.doesNotMatch(html('BALANCE', due), /48시간/)
    assert.doesNotMatch(html('FULL', due, 0), /48시간/)
  }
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

test('C-10 요청사항과 결제 방식 사이에 PASS 앱·문자 본인인증 자리를 두고 아이핀은 두지 않는다', () => {
  const html = render(BookingForm, {
    departure: { ...departure, productType: 'PACKAGE' },
    terms: [{ id: 1, title: '여행약관', version: 'v1', contentHtml: '<p>약관</p>', required: true, agreeAtBooking: true, appliesTo: 'ALL' }],
    searchParams: new URLSearchParams('adult=1'),
  })
  const headings = [...html.matchAll(/<h2[^>]*>([^<]+)<\/h2>/g)].map((match) => match[1])
  assert.deepEqual(headings, [
    '선택한 여행',
    '예약자 정보',
    '여행자 정보',
    '요청사항',
    '예약자 휴대폰 본인인증',
    '결제 방식',
    '약관 동의',
    '결제 금액',
  ])
  assert.match(html, /PASS 앱 인증/)
  assert.match(html, /문자 인증/)
  assert.doesNotMatch(html, /아이핀/)
})

test('C-10 체험(ACTIVITY) 출발건일 때만 면책·건강 안내 동의 칸과 새 탭 링크를 표시한다', () => {
  const sampleTerms = [
    { id: 1, title: '여행약관', version: 'v1', contentHtml: '<p>약관</p>', required: true, agreeAtBooking: true, appliesTo: 'ALL' },
  ]
  for (const productType of ['PACKAGE', 'FREE']) {
    const html = render(BookingForm, {
      departure: { ...departure, productType },
      terms: sampleTerms,
      searchParams: new URLSearchParams('adult=1'),
    })
    assert.doesNotMatch(html, /field-activityConsent/)
    assert.doesNotMatch(html, /\/activity-notice/)
  }

  const activityHtml = render(BookingForm, {
    departure: { ...departure, productType: 'ACTIVITY' },
    terms: sampleTerms,
    searchParams: new URLSearchParams('adult=1'),
  })
  assert.match(activityHtml, /id="field-activityConsent"/)
  assert.match(activityHtml, /체험 면책·건강 안내 확인 및 동의/)
  assert.match(activityHtml, /<a[^>]*href="\/activity-notice"[^>]*target="_blank"[^>]*rel="noopener noreferrer"/)
})

test('가짜 신청서용 출발건(bookingDepartureMock)은 체험과 비체험 productType을 함께 제공한다', () => {
  const now = new Date('2026-12-17T09:00:00+09:00')
  const activity = departuresMock(2, '2026-12', now).find((item) => item.bookable)
  const packaged = departuresMock(3, '2026-12', now).find((item) => item.bookable)
  assert.ok(activity)
  assert.ok(packaged)
  assert.equal(bookingDepartureMock(activity.id, now).productType, 'ACTIVITY')
  assert.equal(bookingDepartureMock(packaged.id, now).productType, 'PACKAGE')
})

test('C-11 완료 화면과 C-13 만료 안내(C-12)는 회원 내 예약과 비회원 예약 조회 두 경로를 함께 안내한다', () => {
  const completeHtml = render(CompleteView, { reservation })
  assert.match(completeHtml, /href="\/reservations\/lookup"/)
  assert.match(completeHtml, /예약 조회/)
  assert.match(completeHtml, /href="\/me\/reservations"[^>]*>내 예약</)
  assert.doesNotMatch(completeHtml, /href="\/login"/) // 로그인한 회원이 누르면 홈으로 가 버린다

  const expiredHtml = render(
    ReservationLookup,
    null,
    ['/reservations/lookup?reservationNo=IE-261215-ABC123&expired=1'],
  )
  assert.match(expiredHtml, /예약 조회 확인이 끝났습니다/)
  assert.match(expiredHtml, /비회원 예약/)
  assert.equal(expiredHtml.match(/href="\/me\/reservations"/g)?.length, 2) // 만료 안내와 카드 아래
  assert.doesNotMatch(expiredHtml, /href="\/login"/)
})

test('C-10 회원 신청서는 본인인증을 숨기고, 체험 회원과 실제 예약 조합에서는 신청을 막는다', () => {
  const sampleTerms = [{ id: 1, title: '여행약관', version: 'v1', contentHtml: '<p>약관</p>', required: true, agreeAtBooking: true, appliesTo: 'ALL' }]
  const liveMemberHtml = render(BookingForm, {
    departure,
    terms: sampleTerms,
    searchParams: new URLSearchParams('adult=1'),
    initialMember: { signedIn: true, name: '홍길동', accountKey: '7' },
  })
  assert.match(liveMemberHtml, /홍길동/)
  assert.match(liveMemberHtml, /내 예약/)
  assert.doesNotMatch(liveMemberHtml, /예약자 휴대폰 본인인증|field-phoneVerification/)

  const previewBlockedHtml = render(BookingForm, {
    memberBookingBlocked: true,
    departure,
    terms: sampleTerms,
    searchParams: new URLSearchParams('adult=1'),
    initialMember: { signedIn: true, name: '홍길동', accountKey: '7' },
  })
  assert.match(previewBlockedHtml, /체험용 회원 계정으로는 실제 예약을 신청할 수 없습니다/)
  assert.doesNotMatch(previewBlockedHtml, /내 예약에서/)
  assert.match(previewBlockedHtml, /<button[^>]*disabled[^>]*>예약 신청하기<\/button>/)
})


test('C-10 정액 예약금은 1인실을 제외하고 무료 1인실도 선택 내역에 표시한다', () => {
  const html = (price) => render(BookingForm, {
    departure: {
      ...departure,
      prices: [{ ageType: 'ADULT', price: 100_000 }, { ageType: 'CHILD', price: 80_000 }],
      paymentPlans: ['FULL', 'DEPOSIT'], balanceDueDays: 7, depositType: 'FIXED', depositAmount: 10_000,
      singleRoomOption: { optionId: 12, name: '시험 1인실', price },
    },
    terms: [],
    searchParams: new URLSearchParams('adult=1&child=1&optionId=12&optionQty=2'),
  })
  assert.match(html(50_000), /시험 1인실 50,000원 × 2<\/span><span[^>]*>100,000원/)
  assert.match(html(50_000), /예약금 먼저[^<]*<\/span><span[^>]*>20,000원/)
  assert.match(html(0), /시험 1인실 0원 × 2/)
})

test('C-13은 저장한 옵션 금액을 표시하고 C-11은 옵션 포함 총액을 표시한다', () => {
  const withOption = {
    ...reservation,
    options: [{ name: '예약 당시 1인실', qty: 2, price: 50_000, amount: 100_000 }],
    totalAmount: 300_000,
  }
  assert.match(render(DetailView, { reservation: withOption }), /예약 당시 1인실 50,000원 × 2<\/span><span[^>]*>100,000원/)
  assert.doesNotMatch(render(DetailView, { reservation }), /1인실/)
  assert.match(render(CompleteView, { reservation: withOption }), /총 금액<\/dt><dd[^>]*>300,000원/)
})
