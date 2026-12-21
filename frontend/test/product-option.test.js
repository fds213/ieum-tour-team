import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { existsSync } from 'node:fs'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { delimiter, dirname, join, resolve } from 'node:path'
import { env } from 'node:process'
import { test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createServer } from 'vite'
import { isSingleRoomOptionPrice } from '../src/api/productOption.js'
import { adminSingleRoomOptionMock, saveAdminSingleRoomOptionMock } from '../src/mocks/product.js'

test('A-15 추가요금은 0원과 1억 원을 허용하고 1원 초과, 음수, 소수, 누락을 거절한다', () => {
  for (const price of [0, 50_000, 100_000_000]) {
    assert.equal(isSingleRoomOptionPrice(price), true)
  }
  for (const price of [100_000_001, -1, 0.5, null, undefined, '', '100000000', Number.NaN]) {
    assert.equal(isSingleRoomOptionPrice(price), false)
  }
})

test('가짜 서버도 상한을 검사하며 잘못된 금액으로 기존 옵션을 바꾸지 않는다', () => {
  const productId = 1
  const request = { name: '1인실 추가', price: 0, visible: true }
  const first = saveAdminSingleRoomOptionMock(productId, request)
  assert.equal(first.price, 0)

  const saved = saveAdminSingleRoomOptionMock(productId, { ...request, price: 100_000_000, visible: false })
  assert.equal(saved.price, 100_000_000)
  assert.equal(saved.visible, false)
  assert.equal(saved.optionId, first.optionId)

  for (const price of [100_000_001, -1, 0.5, null, undefined]) {
    assert.throws(() => saveAdminSingleRoomOptionMock(productId, { ...request, price }), (error) => {
      assert.equal(error.status, 400)
      assert.equal(error.code, 'INVALID_INPUT')
      assert.equal(error.fieldErrors[0].field, 'price')
      return true
    })
    assert.deepEqual(adminSingleRoomOptionMock(productId), saved)
  }

  const visible = saveAdminSingleRoomOptionMock(productId, { ...request, price: 100_000_000 })
  assert.equal(visible.optionId, first.optionId)
  assert.equal(visible.visible, true)
})

test('가짜 서버는 공백과 이모지를 포함한 50자 이름을 온전히 저장하고 51자는 거절한다', () => {
  const productId = 2
  const name = '가'.repeat(49) + '🌴'
  const request = { name: ' ' + name + ' ', price: 0, visible: true }
  const saved = saveAdminSingleRoomOptionMock(productId, request)
  assert.equal(saved.name, name)
  assert.deepEqual(adminSingleRoomOptionMock(productId), saved)
  assert.throws(() => saveAdminSingleRoomOptionMock(productId, { ...request, name: name + '가' }), (error) => {
    assert.equal(error.code, 'INVALID_INPUT')
    assert.equal(error.fieldErrors[0].field, 'name')
    return true
  })
  assert.deepEqual(adminSingleRoomOptionMock(productId), saved)
})

const chromePath = env.CHROME_PATH || [
  '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  ...[env.PROGRAMFILES, env['PROGRAMFILES(X86)'], env.LOCALAPPDATA]
    .filter(Boolean).map((dir) => join(dir, 'Google', 'Chrome', 'Application', 'chrome.exe')),
  ...(env.PATH ?? '').split(delimiter).filter(Boolean)
    .flatMap((dir) => ['chrome', 'google-chrome', 'chromium', 'chromium-browser'].map((name) => join(dir, name))),
].find(existsSync)

test('A-15 입력 이름과 없는 상품의 복귀, 신규 상품 옵션 탭 안내를 확인한다', {
  skip: !chromePath && 'Chrome 또는 Chromium 설치나 CHROME_PATH 지정이 필요합니다.',
  timeout: 30_000,
}, async (t) => {
  const temp = resolve(tmpdir())
  const profile = await mkdtemp(join(temp, 'ieum-product-option-'))
  assert.equal(dirname(resolve(profile)), temp)
  t.after(() => rm(profile, { recursive: true, force: true, maxRetries: 3 }))
  const { promise: report, resolve: receive } = Promise.withResolvers()
  const vite = await createServer({ configFile: false, cacheDir: join(profile, 'vite-cache'), plugins: [react(), {
    name: 'product-option-test-result',
    configureServer(server) {
      server.middlewares.use('/__product-option-test-result', async (request, response) => {
        request.setEncoding('utf8')
        let body = ''
        for await (const chunk of request) body += chunk
        response.end()
        receive(JSON.parse(body))
      })
    },
  }], server: { host: '127.0.0.1', port: 0, ws: false } })
  t.after(() => vite.close())
  await vite.listen(0)
  const page = new URL('/test/fixtures/product-option-name.html', vite.resolvedUrls.local[0])
  const browser = spawn(chromePath, ['--headless', ...(env.CI ? ['--no-sandbox'] : []),
    `--user-data-dir=${profile}`, page.href], { stdio: 'ignore', windowsHide: true })
  const closed = once(browser, 'close')
  try {
    const result = await Promise.race([report, closed.then(([code]) => { throw new Error(`브라우저가 종료됐습니다 (${code}).`) }),
      once(t.signal, 'abort').then(() => { throw t.signal.reason })])
    assert.deepEqual(result, {
      unrestrictedInput: true,
      sentNames: ['가'.repeat(50), '가'.repeat(49) + '🌴'],
      reloadedName: '가'.repeat(49) + '🌴',
      rejectedLongName: true,
      preservedLongName: true,
      rejectedBlank: true,
      missingLoadBackOnly: true,
      missingLoadBack: true,
      ordinaryLoadErrorRetry: true,
      retryLoaded: true,
      missingSaveBackOnly: true,
      missingSaveBack: true,
      newProductOptionDisabled: true,
      newProductHint: true,
    })
  } finally {
    browser.kill()
    await closed
  }
})
