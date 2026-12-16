import assert from 'node:assert/strict'
import { test } from 'node:test'
import { downloadFile, INVALID_RESPONSE, onAdminAuthError } from '../src/api/client.js'
import { downloadAdminDepartureRosterFile } from '../src/api/product.js'

const path = '/api/admin/departures/1/roster/file?format=csv'
const xlsxType = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'

// 파일 이름을 정하는 응답 머리글만 바꿔서 같은 파일을 받는다.
function receiveFile(t, disposition) {
  const headers = { 'Content-Type': 'text/csv' }
  if (disposition) headers['Content-Disposition'] = disposition
  t.mock.method(globalThis, 'fetch', async () => new Response('명단', { headers }))
  return downloadFile(path, 'fallback.csv', 'text/csv')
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

test('CSV를 고르면 문자 인코딩이 붙은 text/csv도 받는다', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => new Response('명단', {
    headers: { 'Content-Type': 'text/csv; charset=UTF-8' },
  }))
  const { blob, filename } = await downloadAdminDepartureRosterFile(1, 'csv')
  assert.equal(filename, 'roster-1.csv')
  assert.equal(await blob.text(), '명단')
})

test('형식을 고르지 않으면 엑셀 파일을 받는다', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => new Response(new Uint8Array([80, 75]), {
    headers: { 'Content-Type': xlsxType },
  }))
  const { blob, filename } = await downloadAdminDepartureRosterFile(1)
  assert.equal(filename, 'roster-1.xlsx')
  assert.equal(blob.size, 2)
})

test('엑셀을 골랐는데 CSV가 오면 INVALID_RESPONSE로 거절한다', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => new Response('명단', { headers: { 'Content-Type': 'text/csv' } }))
  await assert.rejects(downloadAdminDepartureRosterFile(1, 'xlsx'), { status: 200, code: INVALID_RESPONSE })
})

test('CSV 대신 200 text/plain을 받으면 INVALID_RESPONSE로 거절한다', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => new Response('오류', { headers: { 'Content-Type': 'text/plain' } }))
  await assert.rejects(downloadAdminDepartureRosterFile(1, 'csv'), { status: 200, code: INVALID_RESPONSE })
})

test('파일 대신 204 No Content를 받으면 INVALID_RESPONSE로 거절한다', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => new Response(null, { status: 204 }))
  await assert.rejects(downloadAdminDepartureRosterFile(1, 'csv'), { status: 204, code: INVALID_RESPONSE })
})

test('200 text/csv여도 본문이 비어 있으면 INVALID_RESPONSE로 거절한다', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => new Response('', { headers: { 'Content-Type': 'text/csv' } }))
  await assert.rejects(downloadAdminDepartureRosterFile(1, 'csv'), { status: 200, code: INVALID_RESPONSE })
})

test('파일 대신 200 text/html을 받으면 INVALID_RESPONSE로 거절한다', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => new Response('<html></html>', {
    headers: { 'Content-Type': 'text/html; charset=UTF-8' },
  }))
  await assert.rejects(downloadFile(path, 'fallback.csv', 'text/csv'), { status: 200, code: INVALID_RESPONSE })
})

test('파일 대신 200 application/json을 받으면 INVALID_RESPONSE로 거절한다', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => Response.json({ success: true, data: null, error: null }))
  await assert.rejects(downloadFile(path, 'fallback.csv', 'text/csv'), { status: 200, code: INVALID_RESPONSE })
})

test('파일 요청에 401 JSON 오류가 오면 관리자 인증 알림을 한 번 보낸다', async (t) => {
  const listener = t.mock.fn()
  t.after(onAdminAuthError(listener))
  const error = { code: 'UNAUTHORIZED', message: '로그인이 필요합니다.', fieldErrors: [] }
  t.mock.method(globalThis, 'fetch', async () => Response.json({ success: false, data: null, error }, { status: 401 }))
  await assert.rejects(downloadFile(path, 'fallback.csv', 'text/csv'), { status: 401, code: error.code })
  assert.equal(listener.mock.callCount(), 1)
  const [received] = listener.mock.calls[0].arguments
  assert.equal(received.status, 401)
  assert.equal(received.code, error.code)
})
