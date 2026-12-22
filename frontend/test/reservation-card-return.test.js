import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { existsSync } from 'node:fs'
import { mkdtemp, rm } from 'node:fs/promises'
import { delimiter, join, resolve as absolutePath } from 'node:path'
import { env } from 'node:process'
import test from 'node:test'
import { createServer } from 'vite'

// 실제 라우터와 상세를 사용한다. 준비·승인·조회·상세는 브라우저 안에서만 응답한다.
async function exercise(h, StrictMode, createRoot, App, Ready, saveAccess, saveCardPayment, storage) {
  const root = createRoot(document.getElementById('root'))
  const order = { reservationNo: 'IE-DEMO-0012', payBy: 'RESERVATION_TOKEN', orderId: 'order-12', paymentType: 'DEPOSIT', amount: 50000 }
  const query = 'success?orderId=order-12&amount=50000&paymentKey=fixture12'
  const detail = '/reservations/' + order.reservationNo
  const base = '/reservations/card-payment/'
  const calls = []
  let key = 0
  let result
  let reservation
  let leaked = false
  const check = (ok, label) => {
    if (!ok) {
      throw new Error(label)
    }
  }
  async function waitFor(condition) {
    for (let i = 0; i < 120 && !condition(); i++) {
      await new Promise(requestAnimationFrame)
    }
  }
  document.cookie = 'XSRF-TOKEN=fixture'
  saveAccess({ reservationNo: order.reservationNo, accessToken: 'fixture' })
  window.fetch = async (path, options) => {
    let data = []
    if (path.endsWith(detail + '/card-payments')) {
      calls.push({ path, ...options })
      return Response.json({ success: false, error: { code: 'CARD_PAYMENT_UNAVAILABLE' } }, { status: 409 })
    }
    if (path.includes('/card-payments/')) {
      leaked ||= Boolean(location.search || location.hash)
      calls.push({ path, ...options })
      const reply = await result.shift()
      if (!reply) {
        throw new Error('응답 유실')
      }
      if (typeof reply === 'number') {
        return Response.json({ success: false, error: { code: 'FORBIDDEN' } }, { status: reply })
      }
      data = { orderId: order.orderId, status: reply, amount: order.amount, paymentType: order.paymentType,
        paymentStatus: reservation.paymentStatus, approvedAt: reservation.payments[0]?.paidAt ?? null }
    } else if (path.endsWith(detail)) {
      data = reservation
    } else if (path === '/api/me' || path === '/api/site-settings') {
      data = null
    }
    return Response.json({ success: true, data })
  }

  // 탭 저장소는 유지하고 새 주소에서 앱을 연다. 회원 상세의 다음 프레임과 서버 응답까지 기다린다.
  // 결제를 켠 뒤의 화면을 본다. ready가 false면 지금 고객이 여는 앱 그대로다.
  async function open(path, { ready = true, settled = /결제 결과를 확인할 수 없습니다|카드 결제 안내/ } = {}) {
    const previous = document.querySelector('main')
    history.replaceState(null, '', path)
    const app = h(App)
    root.render(h(StrictMode, { key: ++key }, ready ? h(Ready, { value: true }, app) : app))
    for (let i = 0; i < 120; i++) {
      await new Promise(requestAnimationFrame)
      const main = document.querySelector('main')
      if (main && main !== previous && settled.test(main.textContent)) {
        check(!leaked && !location.search && !location.hash, '주소 정리')
        check(!document.body.innerText.includes('fixture12') && !JSON.stringify(sessionStorage).includes('fixture12'), '키 미노출')
        return main
      }
    }
    throw new Error('화면을 확인하지 못했습니다. ' + key)
  }

  // 새 주문을 준비한 뒤 성공·실패 주소로 들어온다.
  async function run(url, replies, { saved = order, paid = false, state = 'PAYABLE', settled } = {}) {
    calls.length = 0
    result = replies
    sessionStorage.removeItem(storage)
    if (saved) {
      saveCardPayment(saved, saved)
    }
    const paidAt = '2026-12-01T10:00:00+09:00'
    reservation = {
      reservationNo: order.reservationNo, status: 'REQUESTED', paymentMethod: 'CARD', paymentPlan: 'DEPOSIT',
      cardPayment: { state, payBy: saved?.payBy ?? order.payBy }, paymentStatus: paid ? 'DEPOSIT_PAID' : 'UNPAID',
      nextPayment: state === 'PAYABLE' ? { paymentType: paid ? 'BALANCE' : 'DEPOSIT', amount: 50000, dueAt: paidAt } : null,
      payments: paid ? [{ paymentType: 'DEPOSIT', amount: 50000, paidAt }] : [], paidAmount: paid ? 50000 : 0,
      depositAmount: 50000, totalAmount: 100000, requestedAt: paidAt, travelers: [], paxAdult: 1,
      departure: { departureDate: '2026-12-22', returnDate: '2026-12-23' },
    }
    return open(base + url, { settled })
  }

  // 승인했는지 모를 때는 두 조회 경로만 제공한다.
  function unknown(main) {
    check(main.textContent.includes('결제 결과를 확인할 수 없습니다. 예약 상세에서 결제 내역을 확인해 주세요.'), '확인 불가 안내')
    check(main.querySelector('a[href="/me/reservations"]')?.textContent === '내 예약'
      && main.querySelector('a[href="/reservations/lookup"]')?.textContent === '예약 조회', '조회 두 길')
    check(!main.querySelector('button'), '결제 단추 없음')
  }

  // 승인과 결과 조회 API가 준비되기 전에는 이미 신청한 카드 예약에서도 결제창으로 가지 않는다.
  const member = { ...order, payBy: 'MEMBER_SESSION' }
  for (const [saved, paths] of [[order, [detail, detail + '/complete']], [member, [detail, detail + '/complete', '/me' + detail]]]) {
    await run('fail?orderId=other', [], { saved })
    for (const path of paths) {
      const guide = (await open(path, { ready: false })).querySelector('[aria-labelledby="payment-guide-title"]')
      const button = guide.querySelector('button')
      if (button) {
        button.click()
        await waitFor(() => calls.length)
      }
      check(!calls.length, '켜기 전에는 결제 단추로 주문을 준비하지 않음 ' + path)
      check(!guide.querySelector('button, a')
        && guide.textContent.includes('지금은 카드 결제를 이용할 수 없습니다. 담당자에게 문의해 주세요.'), '켜기 전 안내 ' + path)
    }
  }

  for (const saved of [null, { ...order, orderId: 'other' }, { ...order, amount: 50100 }]) {
    const notice = await run(query, [], { saved })
    check(!calls.length, '보관한 주문·금액 불일치 시 승인 0회')
    unknown(notice)
    const main = await open(detail)
    check(main.textContent.includes('테스트 결제') && !main.textContent.includes('다시 결제하기'), '다른 주문은 재결제 없음')
    const guide = main.querySelector('[aria-labelledby="payment-guide-title"]')
    const pay = guide.querySelector('button')
    check(pay?.textContent === '테스트 결제' && !pay.disabled, '결제를 켠 뒤 결제 단추 활성화')
    pay.click()
    await waitFor(() => guide.querySelector('[role="alert"]'))
    check(guide.querySelector('[role="alert"]')?.textContent.includes('지금은 카드로 결제할 수 없습니다.'), '주문 준비 오류 안내')
    check(calls.length === 1 && calls[0].method === 'POST' && calls[0].path === '/api' + detail + '/card-payments',
      '단추를 누르면 주문 준비 한 번')
  }
  const complete = await open(detail + '/complete')
  const payButton = '[aria-labelledby="payment-guide-title"] button:enabled'
  check(complete.querySelector(payButton)?.textContent === '테스트 결제', '신청 완료에서도 결제 가능')
  for (const url of [query + '&amount=50000', query + '&paymentKey=duplicate', 'fail?orderId=other']) {
    unknown(await run(url, []))
    check(!calls.length, '중복 값이나 다른 주문은 승인하지 않음')
  }
  unknown(await run(query, [401], { saved: member }))
  check(calls.length === 1 && calls[0].path === '/api/me' + detail + '/card-payments/order-12/confirm'
    && !('X-Reservation-Token' in calls[0].headers), '로그인 만료 뒤 재요청 없음')
  unknown(await run(query, [null, 403]))
  check(calls.length === 2 && calls[0].method === 'POST' && calls[1].method === 'GET'
    && calls[1].path === '/api' + detail + '/card-payments/order-12', '응답 유실 뒤 결과만 조회')
  check((await open(detail)).textContent.includes('다시 결제하기'), '다시 조회한 같은 예약금')

  // 승인 응답을 붙잡아 둔 채 복귀 화면을 다시 연다. 지운 주소로도, 결제창에서 받은 주소로도 승인은 다시 보내지 않는다.
  for (const [saved, url, reply] of [[order, 'success', 'CONFIRMING'], [member, 'success', 'CONFIRMING'],
    [order, query, 'CONFIRMING'], [order, 'success', 403], [member, 'success', 401]]) {
    const root = saved === member ? '/me' + detail : detail
    await run(query, [new Promise(() => {}), reply], { saved, state: 'CONFIRMING', settled: /카드 결제 확인/ })
    await waitFor(() => calls.length)
    check(calls.length === 1 && calls[0].method === 'POST' && location.pathname === base + 'success', '승인 응답을 기다리는 화면')
    const reopened = await open(base + url)
    check(calls.length === 2 && calls[1].method === 'GET' && calls[1].path === '/api' + root + '/card-payments/order-12',
      '새로고침 뒤 승인 1회, 결과 조회 1회 ' + url)
    if (reply === 'CONFIRMING') {
      check(location.pathname === root && reopened.textContent.includes('다시 결제하지 마세요.'), '새로고침 뒤 확인 중인 상세')
    } else {
      unknown(reopened)
    }
  }
  await run(query, [new Promise(() => {}), 'APPROVED'], { paid: true, settled: /카드 결제 확인/ })
  check((await open(base + 'success')).textContent.includes('예약금 입금') && !sessionStorage.getItem(storage), '새로고침 뒤 확인한 입금')

  // 창을 닫았거나 권한이 없어 승인을 보내지 않은 주문은 새로고침해도 결과를 조회하지 않는다.
  await run('fail', [], { state: 'CONFIRMING' })
  for (const url of ['fail', 'success']) {
    unknown(await open(base + url))
    check(!calls.length, '창을 닫고 돌아온 주문은 새로고침해도 승인과 결과 조회 0회')
  }
  sessionStorage.setItem('ieum-reservation-access', '{}')
  unknown(await run(query, []))
  saveAccess({ reservationNo: order.reservationNo, accessToken: 'fixture' })
  unknown(await open(base + 'success'))
  check(!calls.length, '권한이 없어 승인을 보내지 않은 주문은 새로고침해도 승인과 결과 조회 0회')
  const paid = await run(query, ['APPROVED'], { paid: true })
  check(location.pathname === detail && paid.textContent.includes('예약금 입금') && paid.textContent.includes('잔금 50,000원')
    && !sessionStorage.getItem(storage), '입금 내역과 잔금, 주문 정리')
  check(calls.length === 1 && calls[0].method === 'POST' && calls[0].path === '/api' + detail + '/card-payments/order-12/confirm'
    && calls[0].headers['X-Reservation-Token'] === 'fixture' && calls[0].body === JSON.stringify({ paymentKey: 'fixture12', amount: 50000 }),
    '개발 모드에서 같은 주문 한 번만 승인')
  for (const url of ['fail?code=PAY_PROCESS_CANCELED', 'fail?orderId=order-12', 'fail?orderId=&amount=']) {
    const closed = await run(url, [])
    check(!calls.length && closed.textContent.includes('결제가 완료되지 않았습니다.')
      && closed.querySelector('button')?.textContent === '다시 결제하기', '창 닫기 뒤 같은 건 재결제')
  }
  const balance = await run('fail', [], { paid: true, saved: member })
  check(location.pathname === '/me' + detail && balance.textContent.includes('예약금이 입금되었습니다.')
    && !balance.textContent.includes('다시 결제하기'), '같은 금액의 잔금은 새 결제')
  const waiting = await run('fail', [], { state: 'CONFIRMING' })
  check(waiting.querySelector('button')?.textContent === '결과 새로 보기' && !waiting.textContent.includes('다시 결제하기'), '확인 중')
  const declined = await run(query, ['FAILED'])
  check(declined.textContent.includes('카드 승인이 거절되었습니다.') && declined.textContent.includes('다시 결제하기'), '승인 거절')
  const checking = await run(query, ['FAILED'], { state: 'CONFIRMING' })
  // 상세를 그린 뒤 효과에서 앞선 주문을 지운다.
  await waitFor(() => !sessionStorage.getItem(storage))
  check(!checking.textContent.includes('거절') && !sessionStorage.getItem(storage), '다른 승인 확인 중에는 이전 거절 안내 없음')
  const memberDetail = await run('fail', [], { saved: member })
  check(memberDetail.textContent.includes('다시 결제하기'), '회원 재결제')
  check(memberDetail.querySelector(payButton)?.textContent === '다시 결제하기', '회원 상세에서도 재결제 가능')
  window.dispatchEvent(new Event('focus'))
  check(!memberDetail.querySelector('button'), '회원 상세 재조회 시작')
  await waitFor(() => memberDetail.querySelector('button'))
  check(memberDetail.textContent.includes('다시 결제하기'), '회원 상세 재조회 뒤 같은 결제 안내')
  const changed = await run('fail', [], { saved: { ...order, amount: 45000 } })
  check(!changed.textContent.includes('다시 결제하기') && !changed.textContent.includes('결제가 완료되지 않았습니다.'), '다른 금액')
  const failed = await run(query, [null, 'FAILED'])
  check(!failed.textContent.includes('거절') && failed.textContent.includes('결제가 완료되지 않았습니다.')
    && failed.textContent.includes('다시 결제하기'), '나중에 확인한 실패')
  return '통과'
}

const chrome = [
  env.CHROME_PATH, '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  ...[env.PROGRAMFILES, env['PROGRAMFILES(X86)'], env.LOCALAPPDATA].filter(Boolean)
    .map((base) => join(base, 'Google', 'Chrome', 'Application', 'chrome.exe')),
  ...(env.PATH ?? '').split(delimiter).flatMap((dir) => ['chrome', 'google-chrome', 'chromium', 'chromium-browser']
    .map((name) => join(dir, name))),
].find((file) => file && existsSync(file))

test('C-13 켜기 전 결제 차단, 결제 복귀 주소 정리, 승인 횟수, 응답 유실·만료·새로고침, 창 닫기와 실패 뒤 상세', {
  skip: !chrome && 'Chrome 또는 Chromium 설치나 CHROME_PATH 지정이 필요합니다.', timeout: 30000,
}, async (t) => {
  const profile = await mkdtemp(absolutePath('node_modules', '.card-return-'))
  const { promise, resolve } = Promise.withResolvers()
  const server = await createServer({
    cacheDir: join(profile, 'vite'),
    server: { host: '127.0.0.1', port: 0, ws: false, headers: { 'Content-Security-Policy': "default-src 'self' 'unsafe-inline'" } },
    plugins: [{
      name: 'card-return-test',
      transformIndexHtml: { order: 'pre', handler: () => `<div id="root"></div><script type="module">
        import { StrictMode, createElement } from 'react'
        import { createRoot } from 'react-dom/client'
        import App from '/src/App.jsx'
        import { saveAccess } from '/src/pages/reservation/reservationAccess.js'
        import { saveCardPayment, CardPaymentReturnReady, CARD_PAYMENT_SESSION } from '/src/pages/reservation/cardPaymentSession.js'
        const report = window.fetch.bind(window)
        const result = await (${exercise})(createElement, StrictMode, createRoot, App, CardPaymentReturnReady, saveAccess, saveCardPayment, CARD_PAYMENT_SESSION)
          .catch(error => error.message)
        await report('/result', { method: 'POST', body: result })
      </script>` },
      configureServer(server) {
        server.middlewares.use('/result', async (req, res) => {
          let body = ''
          for await (const chunk of req.setEncoding('utf8')) {
            body += chunk
          }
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
  const site = server.resolvedUrls.local[0]
  for (const page of ['success', 'fail']) {
    const response = await fetch(site + 'reservations/card-payment/' + page + '?value=test')
    assert.equal(response.status, 200)
    assert.equal(response.headers.get('Referrer-Policy'), 'no-referrer')
    assert.equal(response.headers.get('Cache-Control'), 'no-store')
  }
  // 화면을 쉰 번 넘게 이어 열면 Chrome이 주소 바꾸기를 잠시 막는다. 사람이 누르는 속도에서는 생기지 않는다.
  const browser = spawn(chrome, ['--headless', '--disable-ipc-flooding-protection', ...(env.CI ? ['--no-sandbox'] : []),
    '--user-data-dir=' + profile, site], { stdio: 'ignore' })
  const closed = once(browser, 'close')
  try {
    assert.equal(await Promise.race([promise, closed, once(t.signal, 'abort')]), '통과')
  } finally {
    if (browser.pid && browser.exitCode === null) {
      browser.kill()
    }
    await closed
  }
})
