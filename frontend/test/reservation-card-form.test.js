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
import { estimateBooking } from '../src/pages/reservation/bookingEstimate.js'
import { cardAmountError, cardOffered } from '../src/pages/reservation/paymentMethod.js'

test('C-10 수단 목록이 없거나 무통장만 있으면 카드 선택을 제공하지 않는다', () => {
  for (const methods of [undefined, [], ['BANK_TRANSFER']]) assert.equal(cardOffered(methods), false)
  assert.equal(cardOffered(['BANK_TRANSFER', 'CARD']), true)
})

test('전액은 100원부터, 예약금과 잔금은 각각 100원부터 카드 결제가 된다', () => {
  for (const totalAmount of [0, 99]) assert.match(cardAmountError('FULL', { totalAmount }), /총액/)
  assert.equal(cardAmountError('FULL', { totalAmount: 100 }), null)
  assert.match(cardAmountError('DEPOSIT', { totalAmount: 199, depositAmount: 99 }), /예약금/)
  assert.match(cardAmountError('DEPOSIT', { totalAmount: 199, depositAmount: 100 }), /잔금/)
  assert.equal(cardAmountError('DEPOSIT', { totalAmount: 200, depositAmount: 100 }), null)
})

test('1인실은 총액과 비율 예약금에 반영하고 정액 예약금은 성인 가격까지만 받는다', () => {
  const estimate = (price, room, depositType = 'FIXED') => estimateBooking({
    prices: [{ ageType: 'ADULT', price }], depositType, depositAmount: 100, depositRate: 50,
  }, { ADULT: 1 }, room)
  assert.equal(cardAmountError('FULL', estimate(99, 1)), null)
  assert.equal(cardAmountError('DEPOSIT', estimate(199, 1)), null)
  assert.match(cardAmountError('DEPOSIT', estimate(199, 0)), /잔금/)
  assert.match(cardAmountError('DEPOSIT', estimate(99, 101)), /예약금/)
  assert.equal(cardAmountError('DEPOSIT', estimate(199, 1, 'RATE')), null)
  assert.match(cardAmountError('DEPOSIT', estimate(199, 0, 'RATE')), /예약금/)
})

// 브라우저에서 실제 신청서를 연다. 신청과 출발건 재조회는 아래 가짜 응답만 쓴다.
async function exerciseForm(createElement, createRoot, MemoryRouter, ReservationNew) {
  const requests = []
  let reads = 0
  document.cookie = 'XSRF-TOKEN=test'
  const ok = (data) => Response.json({ success: true, data })
  window.fetch = async (path, options) => {
    if (path === '/api/departures/301') {
      reads++
      return ok({
        id: 301, productId: 3, productName: '시험 여행', productType: 'PACKAGE', bookable: true,
        departureDate: '2099-12-20', returnDate: '2099-12-20', nights: 0, days: 1,
        prices: [{ ageType: 'ADULT', price: 199 }], depositType: 'FIXED', depositAmount: 100,
        paymentPlans: ['FULL', 'DEPOSIT'], balanceDueDays: 7,
        paymentMethods: reads === 1 ? ['BANK_TRANSFER', 'CARD'] : ['BANK_TRANSFER'],
      })
    }
    if (path === '/api/terms') return ok([{ id: 1, title: '약관', required: true, agreeAtBooking: true, appliesTo: 'ALL' }])
    if (path === '/api/reservations') {
      const { paymentMethod, cashReceiptRequested } = JSON.parse(options.body)
      requests.push([paymentMethod, cashReceiptRequested])
      return Response.json({ success: false, error: {
        code: 'INVALID_INPUT', message: '입력 오류', fieldErrors: [{ field: 'paymentMethod', reason: '시험 카드 거절' }],
      } }, { status: 400 })
    }
    throw new Error('예상하지 않은 요청')
  }

  const root = document.getElementById('root')
  const byId = (id) => document.getElementById('field-' + id)
  const check = (condition, message) => { if (!condition) throw new Error(message) }
  // React 반영과 비동기 응답을 기다린다.
  async function until(predicate, message) {
    const end = Date.now() + 5000
    while (!predicate()) {
      check(Date.now() < end, message)
      await new Promise((resolve) => setTimeout(resolve, 10))
    }
  }
  createRoot(root).render(createElement(MemoryRouter, { initialEntries: ['/reservations/new?departureId=301&adult=1'] },
    createElement(ReservationNew, { checkMemberSession: async () => ({ signedIn: false }) })))
  await until(() => byId('paymentMethod'), '결제 수단이 보이지 않습니다.')
  const [bank, card] = root.querySelectorAll('[name=paymentMethod]')
  const [full, deposit] = root.querySelectorAll('[name=paymentPlan]')
  const receipt = [...root.querySelectorAll('label')].find((label) => label.textContent.includes('현금영수증')).control
  check(bank.checked, '무통장 기본 선택')
  receipt.click()
  await until(() => receipt.checked, '현금영수증 신청')
  card.click()
  await until(() => card.checked && !receipt.checked && receipt.disabled, '카드 선택 시 영수증 해제와 잠금')
  check(root.textContent.includes('실제 돈은 나가지 않습니다') && !root.textContent.includes('입금 계좌'), '카드 안내')
  deposit.click()
  await until(() => bank.checked && card.disabled && !receipt.disabled, '잔금 99원이면 무통장으로 변경')
  check(byId('paymentMethod').textContent.includes('무통장입금으로 변경'), '자동 변경 안내')
  full.click()
  await until(() => !card.disabled, '전액으로 돌아와 카드 잠금 해제')
  check(bank.checked && !receipt.checked, '카드와 영수증을 자동으로 선택하지 않음')
  card.click()
  for (const [id, value] of Object.entries({
    bookerName: '시험 예약자', bookerPhone: '01000000001', bookerEmail: 'test@example.test',
    'travelers[0].name': '시험 여행자', 'travelers[0].birthDate': '19900101', 'travelers[0].phone': '01000000002',
  })) {
    const input = byId(id)
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(input, value)
    input.dispatchEvent(new Event('input', { bubbles: true }))
  }
  byId('travelers[0].gender').click()
  byId('phoneVerification').click()
  byId('agreedTermIds').click()
  await until(() => card.checked && byId('agreedTermIds').checked, '신청 준비')
  const form = card.form
  form.requestSubmit()
  await until(() => reads === 2 && !root.querySelector('[name=paymentMethod]'), '거절 뒤 재조회와 선택칸 숨김')
  check(byId('paymentMethod').textContent.includes('시험 카드 거절'), '수단 옆에 거절 이유 표시')
  check(!receipt.disabled && !receipt.checked && byId('bookerName').value === '시험 예약자', '입력 유지와 영수증 잠금 해제')
  receipt.click()
  await until(() => receipt.checked, '무통장에서 영수증 재선택')
  form.requestSubmit()
  await until(() => requests.length === 2, '무통장 재신청')
  return requests
}

const chrome = [
  env.CHROME_PATH, '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  ...[env.PROGRAMFILES, env['PROGRAMFILES(X86)'], env.LOCALAPPDATA].filter(Boolean)
    .map((base) => join(base, 'Google', 'Chrome', 'Application', 'chrome.exe')),
  ...(env.PATH ?? '').split(delimiter).flatMap((dir) => ['chrome', 'google-chrome', 'chromium', 'chromium-browser']
    .map((name) => join(dir, name))),
].find((file) => file && existsSync(file))

test('C-10 브라우저에서 카드 선택·현금영수증·수단 변경·거절 후 재조회와 재신청을 확인한다', {
  skip: !chrome && 'Chrome 또는 Chromium 설치나 CHROME_PATH 지정이 필요합니다.', timeout: 30000,
}, async (t) => {
  const profile = await mkdtemp(absolutePath('node_modules', '.card-form-'))
  const { promise, resolve } = Promise.withResolvers()
  // 임시 시험 페이지에서 신청서를 띄우고 결과만 서버로 돌려받는다.
  const vite = await createServer({
    configFile: false, server: { host: '127.0.0.1', port: 0, ws: false }, cacheDir: join(profile, 'vite'),
    plugins: [react(), {
      name: 'card-form-test',
      transformIndexHtml: {
        order: 'pre',
        handler: () => `<div id="root"></div><script type="module">
          import { createElement } from 'react'
          import { createRoot } from 'react-dom/client'
          import { MemoryRouter } from 'react-router-dom'
          import { ReservationNew } from '/src/pages/reservation/ReservationNew.jsx'
          const report = window.fetch.bind(window)
          const result = await (${exerciseForm})(createElement, createRoot, MemoryRouter, ReservationNew)
            .catch(error => ({ error: error.message }))
          await report('/result', { method: 'POST', body: JSON.stringify(result) })
        </script>`,
      },
      configureServer(server) {
        server.middlewares.use('/result', async (req, res) => {
          let body = ''
          for await (const chunk of req.setEncoding('utf8')) body += chunk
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
    assert.deepEqual(result, [['CARD', false], ['BANK_TRANSFER', true]])
  } finally {
    if (browser.pid && browser.exitCode === null) browser.kill()
    await closed
  }
})
