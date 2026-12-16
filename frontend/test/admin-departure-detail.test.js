import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { after, test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement, isValidElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { createServer } from 'vite'
import {
  adultPriceOf,
  generalPaidAmount,
  shouldIgnoreRowClick,
  statusChangeConfirmMessage,
} from '../src/pages/admin/product/departureDetail.js'

// shortcut: useState·useEffect·useRef 만 흉내 냄 — 다른 훅을 쓰면 여기에 더한다
// AdminDepartureDetail 본 화면의 훅·라우터를 Node 시험에서 직접 실행하기 위한 최소 상태 저장소
const harness = {
  params: { id: '301' },
  searchParams: new URLSearchParams(),
  navigated: [],
  states: [],
  effects: [],
  cursor: 0,
  effectCursor: 0,
}

// 훅 상태와 라우터 기록을 시험마다 초기화한다
function resetHarness(params = { id: '301' }) {
  harness.params = params
  harness.searchParams = new URLSearchParams()
  harness.navigated = []
  harness.states = []
  harness.effects = []
  harness.cursor = 0
  harness.effectCursor = 0
}

// AdminDepartureDetail.jsx와 그 화면이 쓰는 utils/mounted.js에서만 훅·라우터를 시험용 드라이버로 연결하는 Vite 가상 모듈 플러그인
function departureDetailTestHarnessPlugin() {
  const VIRTUAL_REACT = '/__virtual_test_react_hooks.js'
  const VIRTUAL_ROUTER = '/__virtual_test_router_hooks.js'
  return {
    name: 'departure-detail-test-harness',
    enforce: 'pre',
    resolveId(source) {
      if (source === VIRTUAL_REACT || source === VIRTUAL_ROUTER) return `\0${source}`
      return null
    },
    transform(code, id) {
      if (!id.endsWith('/AdminDepartureDetail.jsx') && !id.endsWith('/utils/mounted.js')) return null
      return code
        .replace("from 'react'", `from '${VIRTUAL_REACT}'`)
        .replace("from 'react-router-dom'", `from '${VIRTUAL_ROUTER}'`)
    },
    load(id) {
      if (id === `\0${VIRTUAL_REACT}`) {
        return `
          const h = globalThis.__departureDetailHarness
          export function useState(initial) {
            const idx = h.cursor++
            if (!(idx in h.states)) h.states[idx] = typeof initial === 'function' ? initial() : initial
            const setState = (next) => {
              h.states[idx] = typeof next === 'function' ? next(h.states[idx]) : next
            }
            return [h.states[idx], setState]
          }
          export function useEffect(fn, deps) {
            const idx = h.effectCursor++
            const prev = h.effects[idx]
            const changed = !prev || !deps || deps.some((d, i) => !Object.is(d, prev.deps[i]))
            if (changed) h.effects[idx] = { deps, fn, dirty: true }
          }
          export function useRef(initial) {
            const idx = h.cursor++
            if (!(idx in h.states)) h.states[idx] = { current: initial }
            return h.states[idx]
          }
        `
      }
      if (id === `\0${VIRTUAL_ROUTER}`) {
        return `
          export { Link } from 'react-router-dom'
          const h = globalThis.__departureDetailHarness
          export function useParams() { return h.params }
          export function useSearchParams() { return [h.searchParams, () => {}] }
          export function useNavigate() { return (to) => h.navigated.push(to) }
        `
      }
      return null
    },
  }
}

globalThis.__departureDetailHarness = harness

const vite = await createServer({
  configFile: false,
  plugins: [departureDetailTestHarnessPlugin(), react()],
  server: { middlewareMode: true, ws: false },
  appType: 'custom',
})
after(() => {
  delete globalThis.__departureDetailHarness
  return vite.close()
})

const { AdminDepartureDetail, PaxBar, ReservationTable, StatusBadge, TravelerTable } = await vite.ssrLoadModule(
  '/src/pages/admin/product/AdminDepartureDetail.jsx',
)

// React 요소 트리를 재귀 탐색해 조건에 맞는 요소를 모두 찾는다
function findElements(node, predicate, out = []) {
  if (Array.isArray(node)) {
    for (const item of node) findElements(item, predicate, out)
    return out
  }
  if (!isValidElement(node)) return out
  if (predicate(node)) out.push(node)
  if (node.props?.children !== undefined) findElements(node.props.children, predicate, out)
  return out
}

// React 요소 트리의 글자 내용을 하나로 이어 꺼낸다
function textOf(node) {
  if (node == null || typeof node === 'boolean') return ''
  if (typeof node === 'string' || typeof node === 'number') return String(node)
  if (Array.isArray(node)) return node.map(textOf).join('')
  if (isValidElement(node)) return textOf(node.props?.children)
  return ''
}

// 시험용 출발건·명단·예약 응답 데이터를 만든다
function sampleResponses(departureOverrides = {}) {
  const departure = {
    id: 301,
    productId: 3,
    productCode: 'JJ-001',
    productName: '제주 동쪽 오름과 우도 3일',
    departureCode: 'JJ-261203-A',
    departureDate: '2099-12-03',
    returnDate: '2099-12-05',
    startTime: '07:30:00',
    departurePlace: '김포공항',
    flightInfo: 'OZ8901',
    minPax: 8,
    maxPax: 20,
    reservedPax: 6,
    remainingPax: 14,
    bookable: true,
    bookingDeadline: '2099-12-02T23:59:00+09:00',
    status: 'OPEN',
    prices: [
      { ageType: 'ADULT', price: 489000, listPrice: 529000, ageRuleText: '만 12세 이상' },
      { ageType: 'CHILD', price: 459000, listPrice: null, ageRuleText: '만 2-11세' },
    ],
    ...departureOverrides,
  }
  const roster = {
    departureId: 301,
    travelers: [
      {
        reservationId: 7,
        reservationNo: 'IE-261124-K7M3Q9',
        name: '김이음',
        ageType: 'ADULT',
        birthDate: '1990-03-01',
        gender: 'FEMALE',
      },
    ],
    summary: {
      reservationCount: 2,
      travelerCount: 4,
      totalAmount: 1926000,
      paidAmount: 205000,
      extraPaidAmount: 5000,
    },
  }
  const reservations = {
    content: [
      {
        id: 7,
        reservationNo: 'IE-261124-K7M3Q9',
        requestedAt: '2026-11-24T10:00:12+09:00',
        bookerName: '김이음',
        bookerPhone: '010-****-5678',
        paxAdult: 2,
        paxChild: 0,
        paxInfant: 0,
        status: 'CONFIRMED',
        paymentStatus: 'DEPOSIT_PAID',
        totalAmount: 978000,
        paidAmount: 205000,
        extraPaidAmount: 5000,
      },
    ],
    page: { size: 20, number: 0, totalElements: 3, totalPages: 1 },
  }
  return { departure, roster, reservations }
}

// 가짜 fetch 응답으로 AdminDepartureDetail을 끝까지 마운트해 요소 트리와 HTML을 돌려준다
async function mountDetail(t, departureOverrides = {}, { reservationsError = null } = {}) {
  resetHarness({ id: '301' })
  const fixtures = sampleResponses(departureOverrides)
  const patchCalls = []
  t.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    if (options.method === 'PATCH') {
      patchCalls.push({ url, body: JSON.parse(options.body) })
      return Response.json({ success: true, data: null })
    }
    if (String(url).endsWith('/api/admin/departures/301')) {
      return Response.json({ success: true, data: fixtures.departure })
    }
    if (String(url).endsWith('/api/admin/departures/301/roster')) {
      return Response.json({ success: true, data: fixtures.roster })
    }
    if (String(url).includes('/api/admin/departures/301/reservations')) {
      if (reservationsError) {
        return Response.json(
          { success: false, data: null, error: reservationsError },
          { status: reservationsError.status ?? 500 },
        )
      }
      return Response.json({ success: true, data: fixtures.reservations })
    }
    throw new Error(`예상치 못한 요청: ${url}`)
  })

  // 1회 렌더 → useEffect 실행 → 비동기 조회 반영 → 2회 렌더
  const renderPass = () => {
    harness.cursor = 0
    harness.effectCursor = 0
    // AdminDepartureDetail은 출발건 번호를 key로 단 안쪽 화면을 돌려주므로 그 화면을 한 번 더 부른다
    const page = AdminDepartureDetail()
    return page.type(page.props)
  }
  renderPass()
  for (const eff of harness.effects) {
    if (eff?.dirty) {
      eff.dirty = false
      eff.fn()
    }
  }
  await new Promise((resolve) => setTimeout(resolve, 0))
  const tree = renderPass()
  const html = renderToStaticMarkup(createElement(MemoryRouter, null, tree))
  return { tree, html, patchCalls, fixtures }
}

test('성인 1인 가격은 prices에서 ADULT 항목을 찾아 반환한다', () => {
  const departure = {
    prices: [
      { ageType: 'CHILD', price: 459000 },
      { ageType: 'ADULT', price: 489000 },
      { ageType: 'INFANT', price: 50000 },
    ],
  }
  assert.equal(adultPriceOf(departure), 489000)
  assert.equal(adultPriceOf({ prices: [{ ageType: 'CHILD', price: 459000 }] }), null)
  assert.equal(adultPriceOf(null), null)
})

test('예약 총액과 비교할 일반 입금은 전체 입금에서 추가요금을 뺀 값이다', () => {
  assert.equal(generalPaidAmount({ paidAmount: 205000, extraPaidAmount: 5000 }), 200000)
  assert.equal(generalPaidAmount({ paidAmount: 5000, extraPaidAmount: 5000 }), 0)
  assert.equal(generalPaidAmount({ paidAmount: 0, extraPaidAmount: 0 }), 0)
})

test('출발건 상태 변경 확인 문구에 출발일과 바뀔 상태가 모두 들어간다', () => {
  const message = statusChangeConfirmMessage('2026-12-03', 'GUARANTEED')
  assert.match(message, /2026\.12\.03 \(목\)/)
  assert.match(message, /출발확정/)
  const closeMessage = statusChangeConfirmMessage('2026-12-03', 'CLOSED')
  assert.match(closeMessage, /2026\.12\.03 \(목\)/)
  assert.match(closeMessage, /예약마감/)
})

test('행 클릭 이동은 링크·단추 클릭이나 글자 선택 중일 때만 건너뛴다', () => {
  const plainCell = { closest: () => null }
  const insideLink = { closest: (selector) => (selector.includes('a') ? {} : null) }
  assert.equal(shouldIgnoreRowClick(plainCell, ''), false)
  assert.equal(shouldIgnoreRowClick(insideLink, ''), true)
  assert.equal(shouldIgnoreRowClick(plainCell, '선택된 텍스트'), true)
})

test('본 화면은 요약에 일반 입금(paidAmount - extraPaidAmount)·추가요금·출발 코드 1회·noPrint·인쇄용 제목을 함께 그린다', async (t) => {
  const { html } = await mountDetail(t)
  assert.doesNotMatch(html, /\bundefined\b/)
  // 요약 구역에 noPrint가 있어야 인쇄물에 금액이 나오지 않는다
  assert.match(html, /<section class="[^"]*summary[^"]*noPrint[^"]*" aria-label="요약">/)
  // 요약 금액은 일반 입금 200,000원(205,000 - 5,000)과 추가요금 5,000원을 분리해 보여 준다
  const summaryHtml = html.match(/<section[^>]*aria-label="요약">[\s\S]*?<\/section>/)?.[0] ?? ''
  assert.match(summaryHtml, /일반 입금<\/dt><dd[^>]*><strong>200,000원<\/strong>/)
  assert.doesNotMatch(summaryHtml, /일반 입금<\/dt><dd[^>]*><strong>205,000원<\/strong>/)
  assert.match(summaryHtml, /추가요금<\/dt><dd[^>]*>5,000원/)
  assert.match(summaryHtml, /성인 1인<\/dt><dd[^>]*>489,000원/)
  assert.match(summaryHtml, /빨간 선: 최소 출발 인원 \(8명\)/)
  // 출발 코드는 요약 한 곳에만 표시한다
  assert.equal(html.match(/JJ-261203-A/g)?.length, 1)
  // 상품 수정 화면 링크가 있다
  assert.match(html, /<a[^>]*href="\/admin\/products\/3\/edit"[^>]*>상품 수정<\/a>/)
  // 인쇄 영역(printArea)에 상품명·출발일 인쇄 제목(printTitle)이 있고 연락처·금액은 없다
  const printAreaHtml = html.match(/<section class="[^"]*printArea[^"]*">[\s\S]*?<\/section>/)?.[0] ?? ''
  assert.match(printAreaHtml, /<p class="[^"]*printTitle[^"]*">제주 동쪽 오름과 우도 3일 · <span class="num">2099\.12\.03 \(목\)<\/span><\/p>/)
  assert.doesNotMatch(printAreaHtml, /010-\*\*\*\*|1,926,000원|200,000원|978,000원/)
})

test('최대 인원이 null이어도 요약 인원 카드에 최소 출발 인원 뜻을 표시한다', async (t) => {
  const { html } = await mountDetail(t, { maxPax: null, remainingPax: null })
  const summaryHtml = html.match(/<section[^>]*aria-label="요약">[\s\S]*?<\/section>/)?.[0] ?? ''
  assert.match(summaryHtml, /최대 제한 없음/)
  assert.match(summaryHtml, /최소 출발 인원: 8명/)
})

test('예약 목록 조회가 실패하면 전체 건수는 —로 표시하고 불러오는 중은 남기지 않으며 활성 건수와 다시 시도는 유지한다', async (t) => {
  const { html } = await mountDetail(t, {}, {
    reservationsError: { status: 500, code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' },
  })
  assert.doesNotMatch(html, /불러오는 중/)
  assert.match(html, /전체 <strong class="num">—<\/strong>/)
  assert.match(html, /활성 <strong class="num">2건 · 4명<\/strong>/)
  assert.match(html, /불러오지 못했습니다/)
  assert.match(html, /잠시 후 다시 시도해 주세요\./)
  assert.match(html, /<button[^>]*>다시 시도<\/button>/)
})

test('상태 변경 단추는 확인창에서 취소하면 서버 요청을 보내지 않고, 확인하면 출발일·바뀔 상태를 확인한 뒤 PATCH를 보낸다', async (t) => {
  const { tree, patchCalls } = await mountDetail(t)
  const confirmCalls = []
  let confirmResult = false
  const prevWindow = Object.getOwnPropertyDescriptor(globalThis, 'window')
  const prevDoc = Object.getOwnPropertyDescriptor(globalThis, 'document')
  Object.defineProperty(globalThis, 'window', {
    configurable: true,
    value: {
      confirm: (msg) => {
        confirmCalls.push(msg)
        return confirmResult
      },
    },
  })
  Object.defineProperty(globalThis, 'document', {
    configurable: true,
    value: { cookie: 'XSRF-TOKEN=test' },
  })
  t.after(() => {
    if (prevWindow) Object.defineProperty(globalThis, 'window', prevWindow)
    else delete globalThis.window
    if (prevDoc) Object.defineProperty(globalThis, 'document', prevDoc)
    else delete globalThis.document
  })

  const statusBtn = findElements(tree, (el) => el.type === 'button' && textOf(el) === '출발확정')[0]
  assert.ok(statusBtn, '출발확정 단추가 있어야 한다')

  // 취소 시 확인창만 뜨고 PATCH 요청은 나가지 않는다
  await statusBtn.props.onClick()
  assert.equal(confirmCalls.length, 1)
  assert.match(confirmCalls[0], /2099\.12\.03 \(목\)/)
  assert.match(confirmCalls[0], /출발확정/)
  assert.equal(patchCalls.length, 0)

  // 확인 시 PATCH 요청이 나간다
  confirmResult = true
  await statusBtn.props.onClick()
  assert.equal(confirmCalls.length, 2)
  assert.equal(patchCalls.length, 1)
  assert.equal(patchCalls[0].url, '/api/admin/departures/301/status')
  assert.deepEqual(patchCalls[0].body, { fromStatus: 'OPEN', status: 'GUARANTEED' })
})

test('예약 표는 행 onClick으로 상세로 이동하고 링크 클릭·선택 중에는 이동하지 않는다', (t) => {
  resetHarness()
  const prevWindow = Object.getOwnPropertyDescriptor(globalThis, 'window')
  let selection = ''
  Object.defineProperty(globalThis, 'window', {
    configurable: true,
    value: { getSelection: () => ({ toString: () => selection }) },
  })
  t.after(() => {
    if (prevWindow) Object.defineProperty(globalThis, 'window', prevWindow)
    else delete globalThis.window
  })

  const rows = sampleResponses().reservations.content
  const tree = ReservationTable({ rows })
  const dataRow = findElements(tree, (el) => el.type === 'tr' && el.key === '7')[0]
  assert.ok(dataRow, '예약 행이 있어야 한다')
  assert.equal(typeof dataRow.props.onClick, 'function', '행 전체 클릭 핸들러가 있어야 한다')

  // 일반 셀 클릭 시 예약 상세로 이동
  dataRow.props.onClick({ target: { closest: () => null } })
  assert.deepEqual(harness.navigated, ['/admin/reservations/7'])

  // 링크 직접 클릭 시 중복 navigate 하지 않음
  dataRow.props.onClick({ target: { closest: (sel) => (sel.includes('a') ? {} : null) } })
  assert.deepEqual(harness.navigated, ['/admin/reservations/7'])

  // 글자 선택 중이면 이동하지 않음
  selection = 'IE-261124-K7M3Q9'
  dataRow.props.onClick({ target: { closest: () => null } })
  assert.deepEqual(harness.navigated, ['/admin/reservations/7'])

  const html = renderToStaticMarkup(createElement(MemoryRouter, null, tree))
  assert.doesNotMatch(html, /\bundefined\b/)
  assert.match(html, /<tr[^>]*class="[^"]*clickable[^"]*"/)
  assert.match(html, /<a[^>]*href="\/admin\/reservations\/7"[^>]*>IE-261124-K7M3Q9<\/a>/)
  assert.match(html, />예약확정<\/span>/)
  assert.match(html, />예약금입금 \(잔금대기\)<\/span>/)
  assert.match(html, /추가 5,000원 포함/)
})

test('상태 배지는 목록에 없는 코드가 와도 빈칸 대신 원래 코드를 보여 준다', () => {
  const html = renderToStaticMarkup(createElement(StatusBadge, { code: 'UNKNOWN_CODE', labels: {} }))
  assert.match(html, />UNKNOWN_CODE<\/span>/)
})

test('여행자 명단은 예약 상세와 같은 생년월일 형식과 화면용 링크·인쇄용 번호를 함께 두고 연락처·금액은 넣지 않는다', () => {
  const travelers = sampleResponses().roster.travelers
  const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(TravelerTable, { travelers })))
  assert.doesNotMatch(html, /\bundefined\b/)
  assert.match(html, />1990\.03\.01<\/td>/)
  assert.doesNotMatch(html, /1990-03-01/)
  assert.match(html, /<a[^>]*class="[^"]*screenOnly[^"]*"[^>]*href="\/admin\/reservations\/7"[^>]*>IE-261124-K7M3Q9<\/a>/)
  assert.match(html, /<span[^>]*class="[^"]*printOnly[^"]*"[^>]*>IE-261124-K7M3Q9<\/span>/)
  assert.doesNotMatch(html, /휴대폰|연락처|총액|입금/)
})

test('막대는 기존 인라인 스타일을 유지하고 인쇄 CSS는 명단 영역에만 한정된다', () => {
  const barHtml = renderToStaticMarkup(createElement(PaxBar, { reserved: 6, min: 8, max: 20 }))
  assert.match(barHtml, /display:block/)
  const css = readFileSync(new URL('../src/pages/admin/product/AdminDepartureDetail.module.css', import.meta.url), 'utf8')
  assert.match(css, /:global\(body\):where\(:has\(\.printArea\)\)/)
  assert.match(css, /@media print[\s\S]*\.screenOnly[\s\S]*display:\s*none/)
  assert.match(css, /@media print[\s\S]*\.printTitle[\s\S]*display:\s*block/)
  assert.match(css, /@media print[\s\S]*\.printOnly[\s\S]*display:\s*inline/)
})
