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
const { departuresMock, productDetailMock, saveAdminSingleRoomOptionMock } = await vite.ssrLoadModule('/src/mocks/product.js')
const { changeBookingPax, estimateWithSingleRoom, singleRoomLimit } = await vite.ssrLoadModule('/src/pages/product/singleRoomBooking.js')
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

test('C-04 1인실 수량은 성인과 아동 수를 따르고 인원이 줄면 함께 줄어든다', () => {
  const selection = { pax: { ADULT: 2, CHILD: 1, INFANT: 1 }, singleRoomQty: 3, adjustedQty: null }
  assert.equal(singleRoomLimit(selection.pax), 3)
  const changed = changeBookingPax(selection, 'CHILD', -1)
  assert.deepEqual(changed, { pax: { ADULT: 2, CHILD: 0, INFANT: 1 }, singleRoomQty: 2, adjustedQty: 2 })
  const infantAdded = changeBookingPax(changed, 'INFANT', 1)
  assert.equal(infantAdded.singleRoomQty, 2)
  assert.equal(singleRoomLimit(infantAdded.pax), 2)
  assert.equal(changeBookingPax(changed, 'ADULT', 1).singleRoomQty, 2)
})

const singleRoomDeparture = {
  id: 301,
  remainingPax: 10,
  prices: [
    { ageType: 'ADULT', price: 120_000 },
    { ageType: 'CHILD', price: 90_000 },
    { ageType: 'INFANT', price: 0 },
  ],
}
const selectedPax = { ADULT: 2, CHILD: 1, INFANT: 1 }
const option = { optionId: 12, name: '1인실 추가', price: 50_000 }

function renderOption(overrides = {}) {
  return renderToStaticMarkup(
    createElement(
      MemoryRouter,
      null,
      createElement(PaxEstimateForm, {
        departure: singleRoomDeparture,
        depositRule: { depositType: 'RATE', depositRate: 30 },
        balanceDueDays: 7,
        pax: selectedPax,
        singleRoomOption: option,
        singleRoomQty: 2,
        ...overrides,
      }),
    ),
  )
}

test('C-04 1인실 추가요금은 총액과 비율 예약금에만 적용한다', () => {
  const rate = renderOption()
  assert.match(rate, /1인실 추가요금/)
  assert.match(rate, /100,000원/)
  assert.match(rate, /430,000원/)
  assert.match(rate, /129,000원/)
  const fixed = renderOption({ depositRule: { depositType: 'FIXED', depositAmount: 50_000 } })
  assert.match(fixed, /430,000원/)
  assert.match(fixed, /150,000원/)
  assert.match(renderOption({ adjustedQty: 2 }), /1인실 이용 인원을 2명으로 조정했습니다/)
  const rounded = estimateWithSingleRoom(singleRoomDeparture.prices, selectedPax, { depositType: 'RATE', depositRate: 30 },
    { ...option, price: 50_001 }, 1)
  assert.equal(rounded.depositAmount, 114_000)
})

test('C-04 0원 옵션도 고르면 C-10 주소에 넘기고 선택 0명이나 옵션이 없으면 생략한다', () => {
  const free = renderOption({ singleRoomOption: { ...option, price: 0 }, singleRoomQty: 1 })
  assert.match(free, /departureId=301&amp;adult=2&amp;child=1&amp;infant=1&amp;optionId=12&amp;optionQty=1/)
  assert.match(free, /무료/)
  const zero = renderOption({ singleRoomQty: 0 })
  assert.doesNotMatch(zero, /optionId=/)
  assert.match(zero, /aria-label="1인실 한 명 빼기" disabled=""/)
  const noOption = renderOption({ singleRoomOption: null, singleRoomQty: 0 })
  assert.doesNotMatch(noOption, /1인실|optionId=/)
  assert.match(renderOption({ singleRoomQty: 3 }), /aria-label="1인실 한 명 더하기" disabled=""/)
})

test('C-04 총액 상한은 1인실 추가요금을 더해서 비교한다', () => {
  const props = {
    departure: { id: 301, remainingPax: null, prices: [{ ageType: 'ADULT', price: 100_000_000 }] },
    pax: { ADULT: 999, CHILD: 0, INFANT: 0 },
    singleRoomQty: 1,
  }
  const exact = renderOption({ ...props, singleRoomOption: { ...option, price: 100_000_000 } })
  assert.match(exact, /100,000,000,000원/)
  assert.match(exact, /optionId=12&amp;optionQty=1/)
  const over = renderOption({ ...props, singleRoomOption: { ...option, price: 100_000_001 } })
  assert.match(over, /인원이나 1인실 수량을 줄여 주세요/)
  assert.doesNotMatch(over, /href="\/reservations\/new/)
})

test('C-04 가짜 상품 상세는 유료·무료·미설정 1인실 응답을 돌려준다', () => {
  const date = new Date('2026-12-17T00:00:00Z')
  assert.equal(productDetailMock(1, date).singleRoomOption, null)
  assert.equal(productDetailMock(2, date).singleRoomOption, null)
  assert.deepEqual(productDetailMock(3, date).singleRoomOption, { optionId: 12, name: '1인실 추가', price: 50_000 })
  const hidden = saveAdminSingleRoomOptionMock(3, { name: '숨긴 옵션', price: 0, visible: false })
  assert.equal(productDetailMock(3, date).singleRoomOption, null)
  const visible = saveAdminSingleRoomOptionMock(3, { name: '공개 옵션', price: 70_000, visible: true })
  assert.equal(visible.optionId, hidden.optionId)
  assert.deepEqual(productDetailMock(3, date).singleRoomOption, { optionId: 12, name: '공개 옵션', price: 70_000 })
  saveAdminSingleRoomOptionMock(2, { name: '무료 옵션', price: 0, visible: true })
  assert.equal(productDetailMock(2, date).singleRoomOption.price, 0)
})

test('C-04 유아까지 합쳐 99명이면 ＋를 모두 막고 이유를 알린다', () => {
  const plusDisabled = /aria-label="(성인|아동|유아) 한 명 더하기" disabled=""/g
  const render = (remainingPax, infants) => renderOption({
    departure: { ...singleRoomDeparture, remainingPax },
    pax: { ADULT: 1, CHILD: 0, INFANT: infants },
    singleRoomQty: 0,
  })

  const below = render(null, 97)
  assert.doesNotMatch(below, plusDisabled)
  assert.doesNotMatch(below, /한 번에 최대 99명까지/)

  for (const remainingPax of [null, 200]) {
    const full = render(remainingPax, 98)
    assert.equal(full.match(plusDisabled)?.length, 3)
    assert.match(full, /role="status">한 번에 최대 99명까지 신청할 수 있습니다\.</)
    assert.doesNotMatch(full, /이 출발편은 인원을 더 선택할 수 없습니다/)
    // 99명은 그대로 신청할 수 있고, 인원 한도와 상관없이 1인실은 고를 수 있다
    assert.match(full, /departureId=301&amp;adult=1&amp;child=0&amp;infant=98"/)
    assert.match(full, /aria-label="1인실 한 명 더하기"/)
    assert.doesNotMatch(full, /aria-label="1인실 한 명 더하기" disabled=""/)
  }

  const capacityFirst = render(99, 98)
  assert.match(capacityFirst, /이 출발편은 인원을 더 선택할 수 없습니다/)
  assert.doesNotMatch(capacityFirst, /한 번에 최대 99명까지/)
})
