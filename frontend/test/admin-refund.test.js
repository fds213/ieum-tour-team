import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { existsSync } from 'node:fs'
import { mkdtemp, rm } from 'node:fs/promises'
import { delimiter, join, resolve as absolutePath } from 'node:path'
import { env } from 'node:process'
import test from 'node:test'
import react from '@vitejs/plugin-react'
import { createServer } from 'vite'
import { completeAdminRefund, getAdminRefunds } from '../src/api/refund.js'
import { completeAdminRefundMock, getAdminRefundsMock } from '../src/mocks/refund.js'
import { adminReservationDetailMock, adminReservationListMock } from '../src/mocks/reservation.js'

const request = {
  fromStatus: 'PENDING', status: 'DONE',
  refundBank: '예시은행', refundHolder: '예시예약자', refundAccount: '00001234',
}

test('환불 대기 필터와 0부터 세는 쪽 번호를 보내고 완료는 환불 번호와 CSRF를 사용한다', async (t) => {
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method === 'GET') {
      assert.equal(url, '/api/admin/refunds?status=PENDING&page=0&size=20')
      return Response.json({ success: true, data: { content: [] } })
    }
    assert.equal(url, '/api/admin/refunds/91')
    assert.equal(options.method, 'PATCH')
    assert.equal(options.headers['X-XSRF-TOKEN'], 'example')
    assert.deepEqual(JSON.parse(options.body), request)
    return Response.json({ success: false, error: { code: 'REFUND_INVALID_STATUS', message: '이미 처리된 환불입니다.' } }, { status: 409 })
  })
  const oldDocument = globalThis.document
  globalThis.document = { cookie: 'XSRF-TOKEN=example' }
  t.after(() => { if (oldDocument) globalThis.document = oldDocument; else delete globalThis.document })

  assert.deepEqual(await getAdminRefunds({ status: 'PENDING', page: 0, size: 20 }), { content: [] })
  await assert.rejects(completeAdminRefund(91, request), { status: 409, code: 'REFUND_INVALID_STATUS' })
})

test('행사취소 예시를 완료하면 환불 목록과 새 탭의 예약 결제상태에 반영한다', async (t) => {
  const saved = new Map()
  const descriptor = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: {
    getItem: (key) => saved.get(key) ?? null,
    setItem: (key, value) => saved.set(key, value),
  } })
  t.after(() => {
    if (descriptor) Object.defineProperty(globalThis, 'localStorage', descriptor)
    else delete globalThis.localStorage
  })

  const { content: [eventRefund], page } = getAdminRefundsMock({ page: 1, size: 1 })
  assert.equal(page.totalPages, 2)
  assert.equal(eventRefund.reasonType, 'AGENCY')
  assert.equal(eventRefund.cancelFee, 0)
  const before = adminReservationDetailMock(eventRefund.reservationId)
  assert.equal(before.paymentStatus, 'REFUND_PENDING')
  assert.equal(eventRefund.paidTotal, before.paidAmount)
  const example = adminReservationDetailMock(19)
  assert.equal(example.paymentStatus, 'REFUNDED')
  const [exampleDone, examplePending] = example.statusHistory
  assert.equal(examplePending.toValue, 'REFUND_PENDING')
  assert.ok(Date.parse(exampleDone.createdAt) > Date.parse(examplePending.createdAt))
  assert.equal(getAdminRefundsMock({ status: 'DONE' }).content[0].refundedAt, exampleDone.createdAt)
  assert.equal(eventRefund.refundAmount, eventRefund.paidTotal)
  assert.throws(() => completeAdminRefundMock(eventRefund.id, { ...request, refundAccount: '123-456' }),
    { status: 400, code: 'INVALID_INPUT' })
  assert.throws(() => completeAdminRefundMock(999, request), { status: 404, code: 'REFUND_NOT_FOUND' })
  const completed = completeAdminRefundMock(eventRefund.id, request)
  assert.equal(completed.paymentStatus, 'REFUNDED')
  assert.equal(adminReservationDetailMock(eventRefund.reservationId).paymentStatus, 'REFUNDED')
  const { adminReservationDetailMock: detailFromNewTab } = await import('../src/mocks/reservation.js?new-tab')
  const reopened = detailFromNewTab(eventRefund.reservationId)
  assert.equal(reopened.paymentStatus, 'REFUNDED')
  assert.equal(reopened.statusHistory[0].toValue, 'REFUNDED')
  assert.equal(reopened.statusHistory[0].createdAt, completed.refundedAt)
  assert.deepEqual(adminReservationListMock({ paymentStatus: ['REFUNDED'] }).content.map((row) => row.id).sort(), [12, 19])
  assert.deepEqual([...saved.values()], [completed.refundedAt])
  assert.equal(getAdminRefundsMock().page.totalElements, 1)
  const { content: [latest] } = getAdminRefundsMock({ status: 'DONE', size: 1 })
  assert.deepEqual(latest, { ...eventRefund, status: 'DONE', refundedAt: completed.refundedAt })
  assert.throws(() => completeAdminRefundMock(eventRefund.id, request), { status: 409, code: 'REFUND_INVALID_STATUS' })

  // 다른 탭이 저장한 완료 기록은 현재 모듈의 메모리에 없어도 읽을 수 있다.
  saved.set('ieum-mock-refund-completed:5', completed.refundedAt)
  assert.equal(detailFromNewTab(5).paymentStatus, 'REFUNDED')
  assert.equal(getAdminRefundsMock().page.totalElements, 0)
})

// 실제 환불 화면에서 확인 창과 재조회까지 거친다. 서버 응답은 A-35 명세의 예시를 쓴다.
async function exerciseRefund(createElement, createRoot, MemoryRouter, AdminRefundList) {
  const root = document.getElementById('root')
  const check = (ok, message) => {
    if (!ok) {
      throw new Error(message)
    }
  }
  // 새 목록이 그려질 때까지 기다린다.
  async function until(predicate, message) {
    const end = Date.now() + 5000
    while (!predicate()) {
      check(Date.now() < end, message)
      await new Promise((resolve) => setTimeout(resolve, 10))
    }
  }

  const bank = {
    id: 90, reservationId: 5, reservationNo: 'IE-TEST-0005', reasonType: 'CUSTOMER',
    paidTotal: 100000, cancelFee: 10000, refundAmount: 90000, status: 'PENDING', refundedAt: null,
    paymentMethod: 'BANK_TRANSFER', cardCancellations: [],
  }
  const card = {
    ...bank, id: 91, reservationId: 6, reservationNo: 'IE-TEST-0006', paymentMethod: 'CARD',
    cardCancellations: [
      { paymentType: 'BALANCE', amount: 70000, status: 'PENDING', canceledAt: null, resultCode: null },
      { paymentType: 'DEPOSIT', amount: 20000, status: 'PENDING', canceledAt: null, resultCode: null },
    ],
  }
  const [balance, deposit] = card.cardCancellations
  const time = '2026-12-09T14:30:00+09:00'
  const requests = []
  const first = Promise.withResolvers()
  const third = Promise.withResolvers()
  let reads = 0
  document.cookie = 'XSRF-TOKEN=test'
  const ok = (data) => Response.json({ success: true, data })
  window.fetch = async (path, options) => {
    if (options.method === 'GET' && path.startsWith('/api/admin/refunds?')) {
      reads++
      const status = new URL(path, location.origin).searchParams.get('status')
      const content = [bank, card].filter((row) => row.status === status)
      return ok({ content, page: { number: 0, size: 20, totalElements: content.length, totalPages: 1 } })
    }
    requests.push([path, options.method, options.body === undefined, options.headers['X-XSRF-TOKEN']])
    if (requests.length === 1) {
      await first.promise
      Object.assign(balance, { status: 'DONE', canceledAt: time })
      Object.assign(deposit, { status: 'CHECK_REQUIRED', resultCode: 'NO_RESPONSE' })
    } else if (requests.length === 2) {
      return Response.json({ success: false, error: {
        code: 'REFUND_METHOD_MISMATCH', message: '결제 수단이 다릅니다.',
      } }, { status: 409 })
    } else if (requests.length === 3) {
      await third.promise
      deposit.status = 'PROCESSING'
      throw new TypeError('연결 끊김')
    } else {
      Object.assign(deposit, { status: 'DONE', canceledAt: time, resultCode: null })
      Object.assign(card, { status: 'DONE', refundedAt: time })
    }
    return ok({ id: card.id, status: card.status, refundedAt: card.refundedAt,
      paymentStatus: card.status === 'DONE' ? 'REFUNDED' : 'REFUND_PENDING',
      cardCancellations: card.cardCancellations })
  }

  createRoot(root).render(createElement(MemoryRouter, { initialEntries: ['/admin/refunds'] },
    createElement(AdminRefundList)))
  const row = (id) => root.querySelector('a[href="/admin/reservations/' + id + '"]')?.closest('tr')
  const cancel = () => root.querySelector('[aria-label="환불 91번 테스트 카드 취소"]')
  const dialog = () => root.querySelector('dialog:modal')
  const button = (element, text) => [...element.querySelectorAll('button')].find((b) => b.textContent === text)
  await until(() => row(6), '카드 행')
  check(!button(row(6), '이체 확인'), '카드 환불에 이체 확인이 보입니다.')
  check(button(row(5), '이체 확인') && !button(row(5), '테스트 카드 취소'), '무통장 행의 단추')
  check(/잔금70,000원취소 대기예약금20,000원취소 대기/.test(row(6).textContent), '취소 순서와 금액')

  // 확인 창을 열고 취소 요청을 보낸다.
  async function submit(remaining) {
    cancel().click()
    await until(dialog, '취소 확인 창')
    check(dialog().textContent.includes(card.reservationNo), '확인 창 예약번호')
    check(dialog().textContent.includes('환불액 합계90,000원남은 취소 금액' + remaining), '합계와 남은 금액')
    button(dialog(), '테스트 카드 취소').click()
  }
  cancel().click()
  await until(dialog, '처음 확인 창')
  button(dialog(), '닫기').click()
  await until(() => !dialog(), '확인 창 닫기')
  check(requests.length === 0, '확인 전 전송')
  await submit('90,000원')
  await until(() => requests.length === 1 && cancel()?.disabled, '요청 중 잠금')
  cancel().click()
  check(!dialog() && button(row(6), '새로 보기'), '요청 중 재제출 차단과 새로 보기')
  first.resolve()
  await until(() => reads === 2 && row(6)?.textContent.includes('확인 필요'), '일부 성공 재조회')
  check(row(6).textContent.includes('잔금70,000원취소 완료') && !cancel().disabled, '완료 건 표시와 재시도')
  await submit('20,000원')
  await until(() => reads === 3 && cancel() && root.textContent.includes('결제 수단이 다릅니다.'), '409 재조회')
  await submit('20,000원')
  await until(() => requests.length === 3, '세 번째 요청 시작')
  root.querySelector('a[href="/admin/refunds?status=DONE"]').click()
  await until(() => reads === 4 && root.textContent.includes('환불 완료 건이 없습니다.'), '응답 전 완료 탭 이동')
  third.resolve()
  await until(() => reads === 5 && root.textContent.includes('환불 완료 건이 없습니다.'), '응답 유실 재조회')
  check(root.textContent.includes('결과를 확인'), '완료 탭에서도 응답 유실 안내')
  root.querySelector('a[href="/admin/refunds"]').click()
  await until(() => reads === 6 && row(6)?.textContent.includes('취소 처리 중'), '대기 탭 복귀')
  check(cancel().disabled, '처리 중 잠금')
  deposit.status = 'CHECK_REQUIRED'
  button(row(6), '새로 보기').click()
  await until(() => reads === 7 && cancel() && !cancel().disabled, '확인 필요 상태 재시도')
  await submit('20,000원')
  await until(() => reads === 8 && row(5) && !row(6), '전체 완료 뒤 대기 목록에서 사라짐')
  check(root.textContent.includes('환불 완료 탭으로'), '완료 안내')
  root.querySelector('a[href="/admin/refunds?status=DONE"]').click()
  await until(() => row(6), '환불 완료 탭')
  check(!row(6).querySelector('button') && row(6).textContent.includes('14:30'), '완료 시각과 단추 없음')
  check(row(6).textContent.match(/취소 완료/g)?.length === 2, '완료 탭의 두 건')
  return requests
}

const chrome = [
  env.CHROME_PATH, '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  ...[env.PROGRAMFILES, env['PROGRAMFILES(X86)'], env.LOCALAPPDATA].filter(Boolean)
    .map((base) => join(base, 'Google', 'Chrome', 'Application', 'chrome.exe')),
  ...(env.PATH ?? '').split(delimiter).flatMap((dir) => ['chrome', 'google-chrome', 'chromium', 'chromium-browser']
    .map((name) => join(dir, name))),
].find((file) => file && existsSync(file))

test('A-35 카드 취소 순서와 합계, 중복 차단, 일부 완료·409·응답 유실 뒤 재조회와 전체 완료', {
  skip: !chrome && 'Chrome 또는 Chromium 설치나 CHROME_PATH 지정이 필요합니다.', timeout: 30000,
}, async (t) => {
  const profile = await mkdtemp(absolutePath('node_modules', '.card-refund-'))
  const { promise, resolve } = Promise.withResolvers()
  // 임시 시험 페이지에서 환불 화면을 띄우고 결과만 서버로 돌려받는다.
  const vite = await createServer({
    configFile: false, server: { host: '127.0.0.1', port: 0, ws: false }, cacheDir: join(profile, 'vite'),
    plugins: [react(), {
      name: 'card-refund-test',
      transformIndexHtml: {
        order: 'pre',
        handler: () => `<div id="root"></div><script type="module">
          import { createElement } from 'react'
          import { createRoot } from 'react-dom/client'
          import { MemoryRouter } from 'react-router-dom'
          import { AdminRefundList } from '/src/pages/admin/reservation/AdminRefundList.jsx'
          const report = window.fetch.bind(window)
          const result = await (${exerciseRefund})(createElement, createRoot, MemoryRouter, AdminRefundList)
            .catch(error => ({ error: error.message }))
          await report('/result', { method: 'POST', body: JSON.stringify(result) })
        </script>`,
      },
      configureServer(server) {
        server.middlewares.use('/result', async (req, res) => {
          let body = ''
          for await (const chunk of req.setEncoding('utf8')) {
            body += chunk
          }
          res.end()
          resolve(JSON.parse(body))
        })
      },
    }],
  })
  t.after(async () => {
    await vite.close()
    await rm(profile, { recursive: true, force: true, maxRetries: 3 })
  })
  await vite.listen(0)
  const browser = spawn(chrome, ['--headless', ...(env.CI ? ['--no-sandbox'] : []),
    '--user-data-dir=' + profile, vite.resolvedUrls.local[0]], { stdio: 'ignore' })
  const closed = once(browser, 'close')
  try {
    const result = await Promise.race([promise, closed, once(t.signal, 'abort')])
    assert.deepEqual(result, Array(4).fill(['/api/admin/refunds/91/card-cancellations', 'POST', true, 'test']))
  } finally {
    if (browser.pid && browser.exitCode === null) {
      browser.kill()
    }
    await closed
  }
})
