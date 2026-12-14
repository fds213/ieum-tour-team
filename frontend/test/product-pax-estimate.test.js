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
  assert.doesNotMatch(html, /role="alert"|신청할 수 없습니다/)
})

test('C-04 예상 총액이 상한을 1원 넘으면 안내를 띄우고 신청서 링크를 차단한다', () => {
  const html = renderEstimate(1)
  assert.match(html, /100,000,000,001원/)
  assert.match(html, /role="alert"[^>]*>예약 총액이 100,000,000,000원을 넘어 신청할 수 없습니다\. 인원을 줄여 주세요\./)
  assert.match(html, /<button[^>]*disabled=""[^>]*>예약 신청하기<\/button>/)
  assert.doesNotMatch(html, /href="\/reservations\/new/)
})
