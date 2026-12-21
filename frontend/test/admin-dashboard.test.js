// A-02 관리자 대시보드
import assert from 'node:assert/strict'
import { after, mock, test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { createServer } from 'vite'
import * as client from '../src/api/client.js'

mock.module('../src/api/client.js', {
  exports: { ...client, api: { get: (...args) => args } },
})
const { getAdminDashboard } = await import('../src/api/member.js')

test('실제 조회에는 주소만 보내고 기준 시각은 보내지 않는다', async () => {
  assert.deepEqual(await getAdminDashboard(), ['/api/admin/dashboard'])
})

const vite = await createServer({
  configFile: false, mode: 'mock', cacheDir: 'node_modules/.vite-admin-dashboard', plugins: [react()],
  server: { middlewareMode: true, ws: false }, appType: 'custom',
})
after(() => vite.close())
const { DashboardView } = await vite.ssrLoadModule('/src/pages/admin/member/AdminDashboard.jsx')

// 관리자 틀에서 응답을 받은 뒤의 화면을 그린다.
function render(props) {
  return renderToStaticMarkup(createElement(MemoryRouter, null, createElement(DashboardView, props)))
}

const empty = {
  asOf: '2027-01-01T00:02:00+09:00', requestedCount: 0, oldestRequestedAt: null, todayCount: 0,
  overdueDepositCount: 0, balanceDueSoonCount: 0, cancelRequestedCount: 0, oldestCancelRequestedAt: null,
  refundPendingCount: 0, requests: [], departures: [],
}

test('빈 응답은 0건 여섯 개와 두 목록의 안내만 보이고 대기 시간과 첫 접수 시각을 쓰지 않는다', () => {
  const html = render({ data: empty })
  assert.equal(html.match(/>0<small>건/g).length, 6)
  assert.match(html, /미처리 신청이 없습니다/)
  assert.match(html, /30일 안에 출발하는 건이 없습니다/)
  assert.doesNotMatch(html, /최장 대기|첫 접수|NaN|null/)
})

test('한국 날짜와 대기 시간은 서버 시각 기준이고 기한 두 카드는 예약 목록을 열지 않는다', () => {
  const html = render({ data: {
    ...empty, requestedCount: 1234, oldestRequestedAt: '2026-12-30T23:59:00+09:00',
    todayCount: 4, overdueDepositCount: 8, balanceDueSoonCount: 7,
    cancelRequestedCount: 2, oldestCancelRequestedAt: '2026-12-31T11:30:00+09:00', refundPendingCount: 1,
  } })
  assert.deepEqual([...html.matchAll(/>([\d,]+)<small>건/g)].map((m) => m[1]), ['1,234', '4', '8', '7', '2', '1'])
  assert.match(html, /최장 대기 24시간 3분/)
  assert.match(html, /첫 접수 2026\.12\.31 \(목\) 11:30/)
  assert.deepEqual([...html.matchAll(/href="\/admin\/reservations\?([^"]+)"/g)].map((m) => m[1]), [
    'status=REQUESTED', 'requestedAtFrom=2027-01-01&amp;requestedAtTo=2027-01-01',
    'status=CANCEL_REQUESTED', 'paymentStatus=REFUND_PENDING',
  ])
})

test('두 목록에서 각각 10건을 열 수 있고 유아를 포함하며 최대 인원이 없는 건에는 막대를 그리지 않는다', () => {
  const requests = Array.from({ length: 10 }, (_, id) => ({
    id: id + 1, reservationNo: `IE-${id}`, requestedAt: '2027-01-01T00:01:30+09:00',
    productName: '제주', departureDate: '2027-01-15', bookerName: '김이음',
    paxAdult: 2, paxChild: 1, paxInfant: 1, paymentStatus: 'UNPAID',
  }))
  const departures = requests.map(({ id, productName, departureDate }) => ({
    id: id + 10, productName, departureDate, status: 'READY', reservedPax: 3, minPax: 6, maxPax: id === 1 ? null : 12,
  }))
  const html = render({ data: { ...empty, requestedCount: 13, oldestRequestedAt: requests[0].requestedAt, requests, departures } })
  for (const { id } of requests) assert.ok(html.includes(`href="/admin/reservations/${id}"`))
  for (const { id } of departures) assert.ok(html.includes(`href="/admin/departures/${id}"`))
  assert.match(html, /1분 미만 대기.*4명.*입금대기/)
  assert.match(html, /준비중.*3 \/ 6 \/ 최대 제한 없음/)
  assert.equal(html.match(/예약 3명, 최소 6명, 최대 12명/g).length, 9)
  assert.match(html, /width:25%.*left:50%/)
})

test('로딩 중과 오류를 구분하고 다시 시도할 수 있다', () => {
  assert.match(render({}), /대시보드를 불러오는 중/)
  const html = render({ error: { message: '조회 오류' }, onRetry: () => {} })
  assert.match(html, /role="alert".*조회 오류.*다시 시도/)
  assert.doesNotMatch(html, /예약 현황/)
})

test('가짜 데이터에서도 두 목록의 첫 번째 링크가 같은 예약과 출발건을 연다', async () => {
  const api = await vite.ssrLoadModule('/src/api/member.js')
  const { adminReservationDetailMock } = await vite.ssrLoadModule('/src/mocks/reservation.js')
  const { adminDepartureMock } = await vite.ssrLoadModule('/src/mocks/product.js')
  const { requests, departures, oldestRequestedAt } = await api.getAdminDashboard()
  assert.equal(requests[0].requestedAt, oldestRequestedAt)
  assert.equal(adminReservationDetailMock(requests[0].id).reservationNo, requests[0].reservationNo)
  assert.equal(adminDepartureMock(departures[0].id).productName, departures[0].productName)
})

test('가짜 집계는 10건 밖의 신청도 세고 기한이 같은 첫 입금과 7일 뒤 잔금을 구분한다', async () => {
  const { adminDashboardMock } = await vite.ssrLoadModule('/src/mocks/member.js')
  const content = Array.from({ length: 12 }, (_, i) => ({
    id: 12 - i, status: 'REQUESTED', paymentStatus: 'UNPAID', requestedAt: empty.asOf, depositDueAt: empty.asOf,
  }))
  content[0].depositDueAt = '2027-01-01T00:01:59+09:00'
  content[1].paymentStatus = 'DEPOSIT_PAID'
  content[1].balanceDueAt = '2027-01-08T23:59:59+09:00'
  content[2].paymentStatus = 'DEPOSIT_PAID'
  content[2].balanceDueAt = '2027-01-09T00:00:00+09:00'
  const data = adminDashboardMock(() => ({ content, page: { totalPages: 1 } }),
    (id) => content.find((row) => row.id === id), new Date(empty.asOf))
  assert.equal(data.requestedCount, 12)
  assert.deepEqual(data.requests.map((r) => r.id), [1, 2, 3, 4, 5, 6, 7, 8, 9, 10])
  assert.equal(data.overdueDepositCount, 1)
  assert.equal(data.balanceDueSoonCount, 1)
})
