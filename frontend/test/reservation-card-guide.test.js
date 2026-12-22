import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { existsSync } from 'node:fs'
import { mkdtemp, rm } from 'node:fs/promises'
import { delimiter, join, resolve as absolutePath } from 'node:path'
import { env } from 'node:process'
import { after, test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement as h } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { createServer } from 'vite'

const vite = await createServer({ configFile: false, plugins: [react()], server: { middlewareMode: true, ws: false } })
after(() => vite.close())
const { CompleteView } = await vite.ssrLoadModule('/src/pages/reservation/ReservationComplete.jsx')
const { DetailView } = await vite.ssrLoadModule('/src/pages/reservation/ReservationDetail.jsx')
const { ReservationResult } = await vite.ssrLoadModule('/src/pages/member/MemberReservations.jsx')
const nextPayment = { paymentType: 'DEPOSIT', amount: 50000, dueAt: '2020-01-03T10:00:00+09:00' }
const reservation = {
  reservationNo: 'IE-DEMO-0011', status: 'REQUESTED', paymentStatus: 'UNPAID', paymentPlan: 'DEPOSIT',
  paymentMethod: 'CARD', cardPayment: { state: 'PAYABLE', payBy: 'RESERVATION_TOKEN' }, nextPayment,
  requestedAt: '2020-01-01T10:00:00+09:00', depositAmount: 50000, totalAmount: 100000, paidAmount: 0,
  balanceDueAt: '2099-11-23T23:59:59+09:00',
  departure: { departureDate: '2099-12-01', returnDate: '2099-12-01' }, travelers: [], payments: [], paxAdult: 1,
}

// 실제 완료·상세 화면에 같은 응답을 넣는다.
function render(View, data) {
  const props = View === ReservationResult ? { data, reservationNo: data.reservationNo, settings: null } : { reservation: data }
  return renderToStaticMarkup(h(MemoryRouter, null, h(View, props)))
}

for (const View of [CompleteView, DetailView]) {
  test(View.name + ' 카드 상태 여섯 가지의 안내와 단추, 기한이 지나도 낼 수 있는 예약금', () => {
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
    assert.match(render(View, data), /href="\/me\/reservations\/IE-DEMO-0011"[^>]*>내 예약에서 결제/)
    assert.doesNotMatch(render(View, data), /<button[^>]*>테스트 결제/)
    assert.match(render(ReservationResult, data), /<button[^>]*>테스트 결제/)
  })

  test(View.name + ' 무통장은 첫 입금에만 자리 해제와 48시간을 알린다', () => {
    const bank = { ...reservation, paymentMethod: 'BANK_TRANSFER', cardPayment: null }
    assert.match(render(View, bank), /신청 뒤 48시간 이내.*입금 계좌.*입금자명.*자리가 풀릴/)
    const balance = render(View, { ...bank, nextPayment: { ...nextPayment, paymentType: 'BALANCE' } })
    assert.match(balance, /잔금 입금 안내.*입금 계좌.*입금자명/)
    assert.doesNotMatch(balance, /48시간|자리가 풀릴|테스트 결제/)
  })
}

// 브라우저에서 주문 준비 응답과 스크립트 삽입만 가로챈다. 외부 스크립트는 시험 페이지 정책으로도 막는다.
async function exercise(act, h, createRoot, MemoryRouter, PaymentGuide, saveAccess, data) {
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
  async function click(response, member = false) {
    reply = response
    const reservation = member ? { ...data, cardPayment: { state: 'PAYABLE', payBy: 'MEMBER_SESSION' } } : data
    await act(async () => {
      root.render(h(MemoryRouter, { key: ++key }, h(PaymentGuide, { reservation, member, refresh: () => reads++ })))
    })
    const button = box.querySelector('button')
    check(button?.textContent === '테스트 결제', '결제 단추')
    await act(async () => { button.click(); button.click() })
  }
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

const chrome = [
  env.CHROME_PATH, '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  ...[env.PROGRAMFILES, env['PROGRAMFILES(X86)'], env.LOCALAPPDATA].filter(Boolean)
    .map((base) => join(base, 'Google', 'Chrome', 'Application', 'chrome.exe')),
  ...(env.PATH ?? '').split(delimiter).flatMap((dir) => ['chrome', 'google-chrome', 'chromium', 'chromium-browser']
    .map((name) => join(dir, name))),
].find((file) => file && existsSync(file))

test('C-11·C-13 준비 오류 여섯 가지, 종류·금액 변경, 회원·비회원 결제창과 탭 보관 값', {
  skip: !chrome && 'Chrome 또는 Chromium 설치나 CHROME_PATH 지정이 필요합니다.', timeout: 30000,
}, async (t) => {
  const profile = await mkdtemp(absolutePath('node_modules', '.card-guide-'))
  const { promise, resolve } = Promise.withResolvers()
  const server = await createServer({
    configFile: false, cacheDir: join(profile, 'vite'),
    server: { host: '127.0.0.1', port: 0, ws: false, headers: { 'Content-Security-Policy': "script-src 'self' 'unsafe-inline'" } },
    plugins: [react(), {
      name: 'card-guide-test',
      transformIndexHtml: { order: 'pre', handler: () => `<div id="root"></div><script type="module">
        import { act, createElement } from 'react'
        import { createRoot } from 'react-dom/client'
        import { MemoryRouter } from 'react-router-dom'
        import { PaymentGuide } from '/src/pages/reservation/PaymentGuide.jsx'
        import { saveAccess } from '/src/pages/reservation/reservationAccess.js'
        const report = window.fetch.bind(window)
        const result = await (${exercise})(act, createElement, createRoot, MemoryRouter, PaymentGuide, saveAccess, ${JSON.stringify(reservation)})
          .catch(error => error.message)
        await report('/result', { method: 'POST', body: result })
      </script>` },
      configureServer(server) {
        server.middlewares.use('/result', async (req, res) => {
          let body = ''
          for await (const chunk of req.setEncoding('utf8')) body += chunk
          res.end()
          resolve(body)
        })
      },
    }],
  })
  t.after(async () => {
    await server.close()
    await rm(profile, { recursive: true, force: true, maxRetries: 3 })
  })
  await server.listen(0)
  const browser = spawn(chrome, ['--headless', ...(env.CI ? ['--no-sandbox'] : []),
    '--user-data-dir=' + profile, server.resolvedUrls.local[0]], { stdio: 'ignore' })
  const closed = once(browser, 'close')
  try {
    assert.equal(await Promise.race([promise, closed, once(t.signal, 'abort')]), '통과')
  } finally {
    if (browser.pid && browser.exitCode === null) browser.kill()
    await closed
  }
})
