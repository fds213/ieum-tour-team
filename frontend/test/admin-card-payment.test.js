import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { existsSync } from 'node:fs'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { delimiter, join } from 'node:path'
import { env } from 'node:process'
import { after, test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement as h } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, Outlet, Route, Routes } from 'react-router-dom'
import { createServer } from 'vite'
import { adminReservationDetailMock } from '../src/mocks/reservation.js'

// 서버가 받기 전까지 숨긴 「맞지 않는 승인 취소」를 켠 화면도 함께 시험한다.
const cancelEnabled = {
  name: 'unmatched-cancel-enabled', enforce: 'pre',
  transform(code, id) {
    if (!id.includes('/AdminCardPayments.jsx')) return null
    return code.replace('UNMATCHED_CANCEL_ENABLED = false', 'UNMATCHED_CANCEL_ENABLED = true')
  },
}

// 지금 화면과 취소 단추를 켠 화면을 따로 불러온다.
async function load(...plugins) {
  const vite = await createServer({
    configFile: false, plugins: [...plugins, react()], server: { middlewareMode: true, ws: false },
  })
  after(() => vite.close())
  return (await vite.ssrLoadModule('/src/pages/admin/reservation/AdminReservationDetail.jsx')).Detail
}
const Current = await load()
const CancelEnabled = await load(cancelEnabled)
const payment = { id: 1, paymentType: 'DEPOSIT', paidAt: '2026-12-22T10:00:00+09:00', amount: 30000 }
const reservation = {
  ...adminReservationDetailMock(1), status: 'REQUESTED', paymentStatus: 'DEPOSIT_PAID',
  paidAmount: 30000, payments: [payment], paymentMethod: 'CARD',
}
const order = {
  orderId: 'order-10', amount: 70000, paymentType: 'BALANCE',
  confirmStartedAt: '2026-12-22T11:00:00+09:00', status: 'CHECK_REQUIRED',
}

// 실제 관리자 상세에 관리자의 번호와 시험할 주문을 넘긴다.
function render(data, Detail = Current) {
  const element = h(Detail, { reservation: data })
  const layout = h(Outlet, { context: { id: 1 } })
  return renderToStaticMarkup(h(MemoryRouter, null, h(Routes, null,
    h(Route, { element: layout }, h(Route, { index: true, element })))))
}

test('주문 목록이 없어도 카드 입금은 수단·승인 금액·시각만 보이고 무통장은 등록과 정정을 유지한다', () => {
  const data = { ...reservation, cardPayments: undefined }
  const card = render(data)
  assert.match(card, /결제 수단<\/dt><dd>테스트 카드/)
  assert.match(card, /승인 금액.*30,000원.*테스트 카드.*10:00/)
  assert.match(card, /카드 예약은 입금을 직접 등록하지 않습니다/)
  assert.doesNotMatch(card, /입금자|정정|입금 등록/)
  const bank = render({ ...data, paymentMethod: 'BANK_TRANSFER' })
  assert.match(bank, /무통장입금/)
  assert.match(bank, /입금자.*정정.*입금 등록/)
  assert.doesNotMatch(bank, /카드 예약|다시 조회/)
})

test('승인 확인 중과 확인 필요는 거절·취소만 막고 확정과 다시 조회를 남긴다', () => {
  for (const status of ['CONFIRMING', 'CHECK_REQUIRED']) {
    const html = render({ ...reservation, cardPayments: [{ ...order, status }] })
    assert.match(html, /<button [^>]*disabled="">예약 취소<\/button>/)
    assert.match(html, /<button [^>]*disabled="">예약 거절<\/button>/)
    assert.match(html, /<button [^>]*type="submit">예약 확정<\/button>/)
    assert.match(html, /카드 결제를 확인한 뒤 처리할 수 있습니다/)
    assert.match(html, /다시 조회/)
    assert.doesNotMatch(html, /맞지 않는 승인 취소|거래 없음으로 끝내기/)
  }
})

test('완료·실패·만료 주문은 다시 처리하지 않고 지난 재조회 기록을 보여 준다', () => {
  for (const status of ['APPROVED', 'FAILED', 'EXPIRED']) {
    const html = render({ ...reservation, cardPayments: [{
      ...order, status, resultCode: 'RESULT_MISMATCH', reconciledByName: '담당자',
      reconciledAt: '2026-12-22T11:10:00+09:00', reconcileReason: '거래 확인',
    }] })
    assert.match(html, /주문번호 order-10.*재조회 담당자.*11:10.*거래 확인/)
    assert.doesNotMatch(html, /시험 상점/)
    assert.doesNotMatch(html, /다시 조회|맞지 않는 승인 취소|거래 없음으로 끝내기|disabled="">예약 취소/)
  }
})

test('시험 상점을 확인하고 끝낸 주문은 누가 언제 왜 끝냈는지 보여 준다', () => {
  for (const code of ['NOT_FOUND_PAYMENT', 'OTHER_PAYMENT']) {
    const html = render({ ...reservation, cardPayments: [{
      ...order, status: 'FAILED', resultCode: `STORE_CHECKED_${code}`, reconciledByName: '담당자',
      reconciledAt: '2026-12-22T12:10:00+09:00', reconcileReason: '거래내역에 없음',
    }] })
    assert.match(html, /재조회 담당자.*12:10.*시험 상점을 확인하고 거래 없음으로 끝냈습니다\..*거래내역에 없음/)
    assert.doesNotMatch(html, /다시 조회|거래 없음으로 끝내기|disabled="">예약 취소/)
  }
})

test('불일치 주문은 취소 단추를 숨기고 시험 상점에서 취소한 뒤 다시 조회하도록 안내한다', () => {
  const data = { ...reservation, cardPayments: [{ ...order, resultCode: 'RESULT_MISMATCH' }] }
  const html = render(data)
  assert.match(html, /다시 조회<\/button>/)
  assert.match(html, /시험 상점에서 이 결제를 전액 취소한 뒤 다시 조회해 주세요/)
  assert.doesNotMatch(html, /맞지 않는 승인 취소|5분이 지난 뒤|거래 없음으로 끝내기/)
  const enabled = render(data, CancelEnabled)
  assert.match(enabled, /맞지 않는 승인 취소<\/button>.*5분이 지난 뒤/)
  assert.doesNotMatch(enabled, /전액 취소한 뒤 다시 조회/)
})

test('거래 없음 두 코드는 1시간이 된 순간부터 끝낼 수 있고 불일치는 끝낼 수 없다', (t) => {
  const boundary = Date.parse(order.confirmStartedAt) + 3_600_000
  t.mock.timers.enable({ apis: ['Date'], now: boundary - 1 })
  const html = (resultCode) => render({ ...reservation, cardPayments: [{ ...order, resultCode }] })
  for (const code of ['NOT_FOUND_PAYMENT', 'OTHER_PAYMENT']) {
    assert.doesNotMatch(html(code), /거래 없음으로 끝내기/)
  }
  t.mock.timers.tick(1)
  for (const code of ['NOT_FOUND_PAYMENT', 'OTHER_PAYMENT']) {
    assert.match(html(code), /시험 상점의 거래내역.*disabled="">거래 없음으로 끝내기/)
    assert.doesNotMatch(html(code), /맞지 않는 승인 취소/)
  }
  assert.doesNotMatch(html('RESULT_MISMATCH'), /거래 없음으로 끝내기/)
})

// 실제 화면을 누르면서 서버 응답만 바꾼다. 모든 요청은 이 브라우저 안에서 끝낸다.
async function exercise(data, order) {
  const report = window.fetch.bind(window, '/__result')
  const calls = []
  const dialogs = []
  const codes = ['CARD_PARTIAL_CANCEL_UNAVAILABLE', 'CARD_PAYMENT_UNAVAILABLE', 'CARD_PAYMENT_IN_PROGRESS']
  const paid = { ...data }
  data.paidAmount = 0
  data.payments = []
  data.paymentStatus = 'UNPAID'
  const states = ['error', 'RESULT_MISMATCH', 'OTHER_PAYMENT', null]
  const button = (label) => [...document.querySelectorAll('button')].find((b) => b.textContent === label)
  const find = (selector) => document.querySelector(selector)
  const text = (str) => document.body.innerText.includes(str)
  document.cookie = 'XSRF-TOKEN=sample'
  window.confirm = (message) => { dialogs.push(message); return true }
  window.fetch = async (url, options) => {
    if (url === '/api/admin/me') return Response.json({ success: true, data: { id: 1, name: '담당자' } })
    if (options.method === 'GET') return Response.json({ success: true, data })
    calls.push([url, options.method, options.headers['X-XSRF-TOKEN'], JSON.parse(options.body)])
    if (url.endsWith('/status')) {
      if (JSON.parse(options.body).status === 'CONFIRMED') {
        data.status = paid.status = 'CONFIRMED'
        data.cardPayments = [{ ...order, status: 'CONFIRMING' }]
        return Response.json({ success: true, data: { status: 'CONFIRMED' } })
      }
      delete data.cardPayments
      data.bookerName = '주문 목록이 없는 응답'
      return Response.json({ success: false, error: { code: 'CARD_PAYMENT_IN_PROGRESS', message: '확인 중' } }, { status: 409 })
    }
    if (url.endsWith('/refunds')) {
      const code = codes.shift() ?? 'CARD_PAYMENT_IN_PROGRESS'
      if (!codes.length) data.cardPayments = [{ ...order, status: 'CONFIRMING' }]
      const message = code === 'CARD_PARTIAL_CANCEL_UNAVAILABLE'
        ? '카드 결제를 부분취소할 수 없습니다. 수수료를 다시 확인해 주세요.'
        : '카드 결제를 잠시 중단했습니다. 담당자에게 문의해 주세요.'
      return Response.json({ success: false, error: { code, message } }, { status: 409 })
    }
    const resultCode = states.shift()
    if (resultCode === 'error') {
      const error = { code: 'CARD_PAYMENT_UNAVAILABLE', message: '재조회 불가' }
      return Response.json({ success: false, error }, { status: 409 })
    }
    if (resultCode === 'OTHER_PAYMENT') order.confirmStartedAt = new Date(Date.now() - 3599000).toISOString()
    if (!resultCode) Object.assign(data, paid)
    data.cardPayments = resultCode ? [{ ...order, resultCode }] : []
    return Response.json({ success: true, data: { status: 'CHECK_REQUIRED' } })
  }

  // React가 입력값과 그에 따라 바뀐 단추를 반영할 때까지 기다린다.
  async function wait(check) {
    for (let i = 0; i < 500; i++) {
      if (check()) return
      await new Promise((resolve) => setTimeout(resolve, 15))
    }
    throw new Error(String(check))
  }

  // React가 감지하는 브라우저 입력 이벤트를 보낸다.
  async function input(selector, value) {
    const field = find(selector)
    Object.getOwnPropertyDescriptor(Object.getPrototypeOf(field), 'value').set.call(field, value)
    field.dispatchEvent(new Event(field.tagName === 'SELECT' ? 'change' : 'input', { bubbles: true }))
    await new Promise((resolve) => setTimeout(resolve, 0))
  }

  try {
    const reason = 'article textarea'
    await wait(() => find('#cancelReason'))
    await input('#cancelReason', '일정 변경')
    button('예약 취소').click()
    await wait(() => text('주문 목록이 없는 응답') && !button('예약 확정').disabled)
    if (!button('예약 취소').disabled || !text('카드 결제를 확인한 뒤 처리할 수 있습니다.')) {
      throw new Error('주문 목록이 없는 응답에서 승인 중 안내나 취소 잠금이 사라짐')
    }
    await input('#confirmReason', '입금 전 확정')
    button('예약 확정').click()
    await wait(() => find(reason) && text('카드 결제를 확인한 뒤 처리할 수 있습니다.'))
    if (!button('예약 취소').disabled) throw new Error('승인 중 취소 허용')
    for (const value of ['   ', '가'.repeat(501)]) {
      await input(reason, value)
      if (!button('다시 조회').disabled) throw new Error('잘못된 사유 허용')
    }
    await input(reason, '가'.repeat(500))
    button('다시 조회').click()
    await wait(() => text('재조회 불가') && !button('다시 조회').disabled)
    if (find(reason).value !== '가'.repeat(500)) throw new Error('처리 사유 유실')
    button('다시 조회').click()
    await wait(() => button('맞지 않는 승인 취소'))
    await input(reason, '  금액 불일치 ')
    button('맞지 않는 승인 취소').click()
    await wait(() => text('OTHER_PAYMENT'))
    if (button('거래 없음으로 끝내기')) throw new Error('한 시간 전 종결 허용')
    await wait(() => button('거래 없음으로 끝내기'))
    await input(reason, '거래 확인')
    if (!button('거래 없음으로 끝내기').disabled) throw new Error('확인 없이 종결 가능')
    find('article input').click()
    await wait(() => !button('거래 없음으로 끝내기').disabled)
    button('거래 없음으로 끝내기').click()
    await wait(() => !button('예약 취소').disabled)
    if (text('카드 결제를 확인한 뒤') || text('재조회 불가')) throw new Error('지난 오류 표시')
    button('예약 취소').click()
    await wait(() => find('#refundFee'))
    await input('#refundReasonType', 'CUSTOMER')
    await input('#refundReason', '고객 요청')
    await input('#refundFee', '5000')
    for (const hint of ['수수료를 다시 확인', '잠시 뒤 다시 제출']) {
      button('예약 취소 및 환불 등록').click()
      await wait(() => text(hint))
      if (text('담당자에게 문의') || document.body.innerText.split(hint).length !== 2) throw new Error('중복 안내')
      if (find('#refundFee').value !== '5000' || find('#refundReason').value !== '고객 요청'
        || find('#refundReasonType').value !== 'CUSTOMER') throw new Error('환불 입력 유실')
    }
    button('예약 취소 및 환불 등록').click()
    await wait(() => !find('#refundFee') && text('승인 확인 중') && button('예약 취소')?.disabled)
    await report({ method: 'POST', body: JSON.stringify({ calls, dialogs }) })
  } catch (e) {
    await report({ method: 'POST', body: JSON.stringify({ error: e.message }) })
  }
}

const chrome = env.CHROME_PATH || [
  '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  ...[env.PROGRAMFILES, env['PROGRAMFILES(X86)'], env.LOCALAPPDATA]
    .filter(Boolean).map((dir) => join(dir, 'Google', 'Chrome', 'Application', 'chrome.exe')),
  ...(env.PATH ?? '').split(delimiter).flatMap((dir) => ['chrome', 'google-chrome', 'chromium', 'chromium-browser']
    .map((name) => join(dir, name))),
].find(existsSync)

test('재조회 세 동작은 사유와 확인을 거쳐 상세를 갱신하고 환불 409 세 종류에 따라 입력을 유지하거나 닫는다', {
  skip: !chrome && 'Chrome 또는 Chromium이 필요합니다.', timeout: 30000,
}, async (t) => {
  const profile = await mkdtemp(join(tmpdir(), 'ieum-card-'))
  t.after(() => rm(profile, { recursive: true, force: true, maxRetries: 3 }))
  const { promise, resolve } = Promise.withResolvers()
  const data = { ...reservation, cardPayments: [] }
  const server = await createServer({
    configFile: false, cacheDir: join(profile, 'cache'), server: { host: '127.0.0.1', port: 0, ws: false },
    plugins: [cancelEnabled, react(), {
      name: 'admin-card-test',
      transformIndexHtml(html) {
        const oldOrder = { ...order, confirmStartedAt: new Date(Date.now() - 7200000).toISOString() }
        const script = `(${exercise})(${JSON.stringify(data)}, ${JSON.stringify(oldOrder)})`
        return html.replace('</head>', `<script>${script}</script></head>`)
      },
      configureServer(vite) {
        vite.middlewares.use('/__result', async (req, res) => {
          let body = ''
          for await (const chunk of req) body += chunk
          res.end()
          resolve(JSON.parse(body))
        })
      },
    }],
  })
  t.after(() => server.close())
  await server.listen(0)
  const page = new URL('/admin/reservations/1', server.resolvedUrls.local[0])
  const browser = spawn(chrome, ['--headless', ...(env.CI ? ['--no-sandbox'] : []),
    `--user-data-dir=${profile}`, page.href], { stdio: 'ignore' })
  const closed = once(browser, 'close')
  try {
    const result = await Promise.race([promise, once(t.signal, 'abort').then(() => { throw t.signal.reason })])
    assert.ifError(result.error)
    const path = '/api/admin/reservations/1/card-payments/order-10/reconcile'
    assert.deepEqual(result.dialogs, [
      '예약을 취소하고 좌석을 반환하시겠습니까?',
      '예약대금이 아직 입금되지 않았습니다. 입금 전에 예약을 확정하시겠습니까?',
      '입금으로 기록되지 않은 승인을 전액 취소합니다.',
    ])
    assert.deepEqual(result.calls.slice(2, 6), [
      [path, 'POST', 'sample', { action: 'CHECK', reason: '가'.repeat(500) }],
      [path, 'POST', 'sample', { action: 'CHECK', reason: '가'.repeat(500) }],
      [path, 'POST', 'sample', { action: 'CANCEL_UNMATCHED', reason: '금액 불일치' }],
      [path, 'POST', 'sample', { action: 'CLOSE_NOT_FOUND', reason: '거래 확인', storeChecked: true }],
    ])
    assert.equal(result.calls.length, 9)
  } finally {
    browser.kill()
    await closed
  }
})
