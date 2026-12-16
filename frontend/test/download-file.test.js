import assert from 'node:assert/strict'
import { test } from 'node:test'
import { downloadFile, INVALID_RESPONSE, onAdminAuthError } from '../src/api/client.js'

const path = '/api/admin/departures/1/roster/file?format=csv'

// 파일 이름을 정하는 응답 머리글만 바꿔서 같은 파일을 받는다.
function receiveFile(t, disposition) {
  const headers = { 'Content-Type': 'text/csv' }
  if (disposition) headers['Content-Disposition'] = disposition
  t.mock.method(globalThis, 'fetch', async () => new Response('명단', { headers }))
  return downloadFile(path, 'fallback.csv')
}

test('파일 이름은 filename보다 UTF-8 filename*을 우선한다', async (t) => {
  const { filename, blob } = await receiveFile(t, `attachment; filename="plain.csv"; filename*=UTF-8''${encodeURIComponent('여행자 명단.csv')}`)
  assert.equal(filename, '여행자 명단.csv')
  assert.equal(await blob.text(), '명단')
})

test('filename*이 없으면 filename을 쓴다', async (t) => {
  const { filename } = await receiveFile(t, 'attachment; filename="plain.csv"')
  assert.equal(filename, 'plain.csv')
})

test('filename*과 filename이 모두 없으면 대체 이름을 쓴다', async (t) => {
  const { filename } = await receiveFile(t)
  assert.equal(filename, 'fallback.csv')
})

test('파일 대신 200 text/html을 받으면 INVALID_RESPONSE로 거절한다', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => new Response('<html></html>', {
    headers: { 'Content-Type': 'text/html; charset=UTF-8' },
  }))
  await assert.rejects(downloadFile(path, 'fallback.csv'), { status: 200, code: INVALID_RESPONSE })
})

test('파일 대신 200 application/json을 받으면 INVALID_RESPONSE로 거절한다', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => Response.json({ success: true, data: null, error: null }))
  await assert.rejects(downloadFile(path, 'fallback.csv'), { status: 200, code: INVALID_RESPONSE })
})

test('파일 요청에 401 JSON 오류가 오면 관리자 인증 알림을 한 번 보낸다', async (t) => {
  const listener = t.mock.fn()
  t.after(onAdminAuthError(listener))
  const error = { code: 'UNAUTHORIZED', message: '로그인이 필요합니다.', fieldErrors: [] }
  t.mock.method(globalThis, 'fetch', async () => Response.json({ success: false, data: null, error }, { status: 401 }))
  await assert.rejects(downloadFile(path, 'fallback.csv'), { status: 401, code: error.code })
  assert.equal(listener.mock.callCount(), 1)
  const [received] = listener.mock.calls[0].arguments
  assert.equal(received.status, 401)
  assert.equal(received.code, error.code)
})
