import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { accessSync, constants } from 'node:fs'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { delimiter, join } from 'node:path'
import { env } from 'node:process'
import test from 'node:test'
import react from '@vitejs/plugin-react'
import { createServer } from 'vite'

test('A-35 완료 응답 전에 뒤로·앞으로 이동해도 중복 제출을 막고 최신 목록을 읽는다', {
  skip: !findChrome() && 'Chrome 또는 Chromium 설치나 CHROME_PATH 지정이 필요합니다.',
  timeout: 30_000,
}, async (t) => {
  const result = await browserResult(t, 'refund-transfer.html')
  assert.equal(result.blockedBeforeResponse, true)
  assert.equal(result.blockedAfterRemount, true)
  assert.equal(result.patchCount, 1)
  assert.equal(result.pendingReadsAfterCompletion, 1)
  assert.equal(result.staleRowHidden, true)
})

test('A-35 예약 목록을 거쳐 돌아온 뒤 409를 받아도 대기 목록을 다시 읽는다', {
  skip: !findChrome() && 'Chrome 또는 Chromium 설치나 CHROME_PATH 지정이 필요합니다.',
  timeout: 30_000,
}, async (t) => {
  const result = await browserResult(t, 'refund-transfer.html?conflict')
  assert.equal(result.blockedAfterRemount, true)
  assert.equal(result.patchCount, 1)
  assert.equal(result.pendingReadsAfterCompletion, 1)
  assert.equal(result.staleRowHidden, true)
})

// 기존 Chrome·Chromium을 찾는다. 다른 위치에 설치했으면 CHROME_PATH로 지정한다
function findChrome() {
  if (env.CHROME_PATH) return env.CHROME_PATH
  const candidates = [
    '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
    ...[env.PROGRAMFILES, env['PROGRAMFILES(X86)'], env.LOCALAPPDATA].filter(Boolean)
      .map((base) => join(base, 'Google', 'Chrome', 'Application', 'chrome.exe')),
    ...(env.PATH ?? '').split(delimiter).filter(Boolean)
      .flatMap((dir) => ['chrome', 'google-chrome', 'chromium', 'chromium-browser'].map((name) => join(dir, name))),
  ]
  return candidates.find((file) => {
    try {
      accessSync(file, constants.X_OK)
      return true
    } catch {
      return false
    }
  })
}

const chromePath = findChrome()

const browserTestOptions = {
  skip: !chromePath && 'Chrome 또는 Chromium 설치나 CHROME_PATH 지정이 필요합니다.',
  timeout: 30_000,
}

// 브라우저에서 화면을 열고 각 시험 페이지가 보낸 결과를 받는다.
async function browserResult(t, fixture, mode, alias) {
  const profile = await mkdtemp(join(tmpdir(), 'ieum-reservation-browser-'))
  t.after(() => rm(profile, { recursive: true, force: true, maxRetries: 3 }))
  const { promise: report, resolve } = Promise.withResolvers()
  const vite = await createServer({
    configFile: false,
    mode,
    resolve: { alias },
    cacheDir: join(profile, 'vite-cache'),
    plugins: [react(), {
      name: 'reservation-browser-result',
      configureServer(server) {
        server.middlewares.use('/__reservation-test-result', async (request, response) => {
          request.setEncoding('utf8')
          let body = ''
          for await (const chunk of request) body += chunk
          response.end()
          resolve(JSON.parse(body))
        })
      },
    }],
    server: { host: '127.0.0.1', port: 0, ws: false },
  })
  t.after(() => vite.close())
  await vite.listen(0)
  const page = new URL(`/test/fixtures/${fixture}`, vite.resolvedUrls.local[0])
  const browserArgs = ['--headless', ...(env.CI ? ['--no-sandbox'] : []), `--user-data-dir=${profile}`, page.href]
  const browser = spawn(chromePath, browserArgs, { stdio: 'ignore' })
  const closed = once(browser, 'close')
  let result
  try {
    result = await Promise.race([
      report,
      closed.then(([code]) => { throw new Error(`시험 결과를 받기 전에 브라우저가 종료됐습니다 (${code}).`) }),
      once(t.signal, 'abort').then(() => { throw t.signal.reason }),
    ])
  } finally {
    browser.kill()
    await closed
  }
  assert.equal(result.error, undefined)
  return result
}

for (const [scenario, title] of [['retry', '거절 뒤 목록 재시도'], ['tab', '목록 응답 전 탭 전환'], ['detail', '회원 상세']]) {
  test(`내 예약(${title}) — 거절 안내 여부와 초점 복귀 시 기존 정보 삭제`, browserTestOptions, async (t) => {
    const alias = { '../../api/member.js': '/test/fixtures/member-requests.js' }
    const result = await browserResult(t, `member-reservations.html?${scenario}`, 'mock', alias)
    assert.deepEqual(result, { denied: scenario !== 'detail', cleared: true, repeated: false })
  })
}

test('C-10 브라우저에서 인원 상한과 신청 오류를 안내하고 이중 제출을 차단한다', browserTestOptions, async (t) => {
  const result = await browserResult(t, 'reservation-submit.html')
  await t.test('무료 유아를 합쳐 99명은 신청서가 열리고 100명은 막는다', () => {
    assert.equal(result.opened99, true)
    assert.equal(result.blocked100, true)
  })
  await t.test('서버의 travelers 오류를 인원 영역에 표시하고 인원 변경 링크로 초점을 옮긴다', () => {
    assert.equal(result.serverTravelerErrorShown, true)
  })
  await t.test('같은 틱의 제출 두 번에서 API에는 예약금 방식으로 한 번만 요청한다', () => {
    assert.deepEqual(result.submitted, ['DEPOSIT'])
  })
  await t.test('PRICE_CHANGED 재조회 안내와 새 금액이 보이면서 예약금 결제 선택이 유지된다', () => {
    assert.equal(result.updatedAmountShown, true)
    assert.equal(result.reloadNoticeShown, true)
    assert.equal(result.depositSelected, true)
    assert.equal(result.depositShown, true)
  })
})

test('C-10 브라우저에서 본인인증 전 제출을 막고 체험 상품만 면책·건강 안내 동의를 요구한다', browserTestOptions, async (t) => {
  const result = await browserResult(t, 'reservation-submit.html?case=verification-consent')
  assert.equal(result.packageHasNoActivityConsent, true)
  assert.equal(result.blockedWithoutVerification, true)
  assert.equal(result.activityNoticeLinkValid, true)
  assert.equal(result.blockedWithoutActivityConsent, true)
  assert.equal(result.submittedCount, 2)
  assert.equal(result.schemaOnly, true)
})

test('C-10 브라우저에서 체험 회원 차단, 회원 본인인증 생략, 헤더 유/무, accountKey 동명 계정·회원↔비회원·형식 오류·재확인 실패 차단, 401 안내를 확인한다', browserTestOptions, async (t) => {
  const result = await browserResult(t, 'reservation-submit.html?case=member-apply')
  assert.equal(result.guestBlockedBeforeVerification, true)
  assert.equal(result.guestHeaderAbsent, true)
  assert.equal(result.guestHasNoMemberId, true)
  assert.equal(result.previewMemberBlocked, true)
  assert.equal(result.memberHasNoVerification, true)
  assert.equal(result.memberHeaderSent, true)
  assert.equal(result.memberHasNoMemberId, true)
  assert.equal(result.blockedOnSameNameAccountChange, true)
  assert.equal(result.blockedOnAccountChange, true)
  assert.equal(result.blockedOnMemberToGuest, true)
  assert.equal(result.blockedOnGuestToMember, true)
  assert.equal(result.blockedOnOpenMissingKey, true)
  assert.equal(result.blockedOnInvalidAccountKey, true)
  assert.equal(result.blockedOnRecheckFailure, true)
  assert.equal(result.reloginShown, true)
  assert.equal(result.noAutoRetryOn401, true)
})

test('A-35 첫 환불 응답 전에는 입금 상세가 갱신되어도 두 번째 POST를 차단한다', browserTestOptions, async (t) => {
  const { disabled, posted } = await browserResult(t, 'reservation-refund.html?case=pending')
  assert.equal(disabled, true)
  assert.equal(posted.length, 1)
})

test('A-35 예약 목록을 다녀와도 같은 환불 등록을 막고 성공 뒤 현재 상세를 갱신한다', browserTestOptions, async (t) => {
  const { blockedAfterRemount, posted, refreshed } = await browserResult(t, 'reservation-refund.html?case=route')
  assert.equal(blockedAfterRemount, true)
  assert.equal(posted.length, 1)
  assert.equal(refreshed, true)
})

test('A-35 금액 충돌 뒤 확정된 예약도 최신 상태와 입금액으로 직접 취소를 다시 확인한다', browserTestOptions, async (t) => {
  const { reopened, fee, posted } = await browserResult(t, 'reservation-refund.html?case=amount-conflict')
  assert.equal(reopened, true)
  assert.equal(fee, '')
  assert.deepEqual(posted.map(({ fromStatus, status, expectedPaidTotal, cancelFee }) =>
    [fromStatus, status, expectedPaidTotal, cancelFee]), [
    ['REQUESTED', 'CANCELLED', 35000, 5000],
    ['CONFIRMED', 'CANCELLED', 20000, 2000],
  ])
})

test('A-35 mock 예약 링크와 새로고침 뒤에도 등록·이체 완료 상태를 유지한다', browserTestOptions, async (t) => {
  const { completed } = await browserResult(t, 'refund-mock-navigation.html', 'mock')
  assert.equal(completed, true)
})


test('C-10 1인실 인계 검증, 옵션 금액 전송 및 서버 옵션 오류 후 재신청 차단', browserTestOptions, async (t) => {
  const result = await browserResult(t, 'reservation-submit.html?case=single-room')
  assert.deepEqual(result.blocked, Array(8).fill(true))
  assert.equal(result.blockedPostCount, 0)
  assert.deepEqual(result.amountText, [true, true, true])
  assert.deepEqual(result.errors, [true, true, true])
  assert.deepEqual(result.bodies.map(({ options, expectedTotalAmount, expectedDepositAmount }) => (
    { options, expectedTotalAmount, expectedDepositAmount }
  )), Array(3).fill({ options: [{ optionId: 12, qty: 1 }], expectedTotalAmount: 230_005, expectedDepositAmount: 75_901 }))
})

test('C-11·C-13 복귀 경로가 없으면 결제 차단, 준비 오류 여섯 가지, 종류·금액 변경, 회원·비회원 결제창과 탭 보관 값', browserTestOptions, async (t) => {
  const result = await browserResult(t, 'reservation-card-guide.html')
  assert.equal(result, '통과')
})
