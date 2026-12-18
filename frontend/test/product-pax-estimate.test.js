// frontend에서 node --test test/product-pax-estimate.test.js로 실행한다.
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

const { PaxEstimateForm } = await vite.ssrLoadModule('/src/pages/product/PaxEstimate.jsx')
const { DepartureCalendar } = await vite.ssrLoadModule('/src/pages/product/DepartureCalendar.jsx')
const { departuresMock } = await vite.ssrLoadModule('/src/mocks/product.js')
const departure = {
  id: 301,
  remainingPax: 3000,
  prices: [
    { ageType: 'ADULT', price: 100_000_000 },
    { ageType: 'INFANT', price: 1 },
  ],
}

function renderEstimate(infants) {
  return renderToStaticMarkup(
    createElement(
      MemoryRouter,
      null,
      createElement(PaxEstimateForm, {
        departure,
        depositRule: { depositType: 'RATE', depositRate: 10 },
        balanceDueDays: 7,
        pax: { ADULT: 1000, CHILD: 0, INFANT: infants },
      }),
    ),
  )
}

test('C-04 예상 총액이 1,000억 원이면 신청서 링크를 표시한다', () => {
  const html = renderEstimate(0)
  assert.match(html, /100,000,000,000원/)
  assert.match(html, /href="\/reservations\/new\?departureId=301&amp;adult=1000&amp;child=0&amp;infant=0"/)
  assert.doesNotMatch(html, /role="alert"|신청할 수 없습니다|최소출발/)
})

test('C-04 예상 총액이 상한을 1원 넘으면 안내를 띄우고 신청서 링크를 차단한다', () => {
  const html = renderEstimate(1)
  assert.match(html, /100,000,000,001원/)
  assert.match(html, /role="alert"[^>]*>예약 총액이 100,000,000,000원을 넘어 신청할 수 없습니다\. 인원을 줄여 주세요\./)
  assert.match(html, /<button[^>]*disabled=""[^>]*>예약 신청하기<\/button>/)
  assert.doesNotMatch(html, /href="\/reservations\/new/)
})

test('C-04 출발편 목록과 인원 선택에 예약 0명을 표시하고 남은 좌석으로 인원 선택을 제한한다', () => {
  const month = '2027-02'
  const mockDeparture = departuresMock(1, month, new Date('2026-12-16T00:00:00Z'))
    .find((item) => item.bookable && item.bookedTravelers === 0)
  assert.ok(mockDeparture)

  function renderCalendar(remainingPax) {
    const selected = { ...mockDeparture, remainingPax }
    return renderToStaticMarkup(
      createElement(
        MemoryRouter,
        null,
        createElement(DepartureCalendar, {
          product: { id: 1, departureMonths: [month], depositType: 'RATE', depositRate: 10, balanceDueDays: 7 },
          booking: { month, date: selected.departureDate, departures: [selected], selected },
        }),
      ),
    )
  }

  const label = new RegExp(`예약 0명 \\(최소출발 ${mockDeparture.minPax}명\\)`, 'g')
  const limited = renderCalendar(1)
  assert.equal((limited.match(label) ?? []).length, 2)
  assert.match(limited, /aria-label="성인 한 명 더하기" disabled=""/)
  assert.match(limited, /이 출발편은 인원을 더 선택할 수 없습니다/)
  assert.doesNotMatch(limited, /남은 자리/)

  const unlimited = renderCalendar(null)
  assert.equal((unlimited.match(label) ?? []).length, 2)
  assert.match(unlimited, /aria-label="성인 한 명 더하기"/)
  assert.doesNotMatch(unlimited, /aria-label="성인 한 명 더하기" disabled=""|이 출발편은 인원을 더 선택할 수 없습니다/)
})
