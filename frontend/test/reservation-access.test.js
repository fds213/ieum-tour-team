import assert from 'node:assert/strict'
import { beforeEach, test } from 'node:test'
import { ApiError, RESERVATION_ACCESS_DENIED } from '../src/api/reservation.js'
import { deniedLookupHref, lookupHref, readAccess, saveAccess } from '../src/pages/reservation/reservationAccess.js'

const key = 'ieum-reservation-access'
const number = 'IE-261215-ABC123'
const access = { reservationNo: number, accessToken: 'test-access', accessExpiresAt: '2026-12-15T12:30:00+09:00' }

let saved

beforeEach((t) => {
  t.mock.method(Date, 'now', () => Date.parse('2026-12-15T12:00:00+09:00'))
  saved = '{}'
  globalThis.sessionStorage = {
    getItem: (name) => name === key ? saved : null,
    setItem: (name, value) => {
      assert.equal(name, key)
      saved = value
    },
  }
})

test('신청이나 조회로 받은 토큰을 같은 탭에서 예약번호로 읽는다', () => {
  saveAccess(access)
  assert.equal(readAccess(number), 'test-access')
  assert.deepEqual(JSON.parse(saved)[number], {
    accessToken: access.accessToken,
    accessExpiresAt: access.accessExpiresAt,
  })
  assert.equal(readAccess('IE-261215-OTHER1'), undefined)
})

test('손상된 JSON, 배열과 잘못된 엔트리가 있어도 새 조회 확인을 저장한다', () => {
  for (const value of ['{', '[null]', '{"EMPTY":null,"NUMBER":42,"NO-TOKEN":{},"ARRAY":[],"OBJECT":{"accessToken":{}}}']) {
    saved = value
    assert.doesNotThrow(() => saveAccess(access))
    assert.equal(readAccess(number), 'test-access')
    assert.deepEqual(Object.keys(JSON.parse(saved)), [number])
  }
})

test('새 토큰을 저장할 때 만료된 지 24시간이 지난 토큰만 치운다', () => {
  saved = JSON.stringify({
    OLD: { accessToken: 'test-old', accessExpiresAt: '2026-12-14T11:59:59+09:00' },
    RECENT: { accessToken: 'test-recent', accessExpiresAt: '2026-12-14T12:00:00+09:00' },
  })
  saveAccess(access)
  assert.equal(readAccess('OLD'), undefined)
  assert.equal(readAccess('RECENT'), 'test-recent')
})

test('탭 저장소에 쓰기만 실패해도 새 토큰을 메모리에서 꺼낼 수 있다', () => {
  const setItem = sessionStorage.setItem
  sessionStorage.setItem = () => { throw new Error('시험용 쓰기 오류') }
  saveAccess(access)
  assert.equal(saved, '{}')
  assert.equal(readAccess(number), 'test-access')
  sessionStorage.setItem = setItem
  saveAccess({ ...access, reservationNo: 'IE-261215-OTHER1' })
  assert.equal(JSON.parse(saved)[number].accessToken, 'test-access')
  sessionStorage.getItem = () => { throw new Error('시험용 읽기 오류') }
  assert.equal(readAccess(number), 'test-access')
})

test('만료 여부와 예약번호를 조회 주소에만 담는다', () => {
  assert.equal(lookupHref(), '/reservations/lookup')
  assert.equal(lookupHref(number), `/reservations/lookup?reservationNo=${number}`)
  assert.equal(lookupHref(number, true), `/reservations/lookup?reservationNo=${number}&expired=1`)
})

test('C-11·C-13 상세 조회가 403으로 거절되면 만료 안내가 있는 조회 주소를 쓴다', () => {
  const denied = new ApiError(403, RESERVATION_ACCESS_DENIED, '시험용 조회 확인 거절')
  assert.equal(deniedLookupHref(number, denied), `/reservations/lookup?reservationNo=${number}&expired=1`)
  assert.equal(deniedLookupHref(number, new ApiError(500, 'SERVER_ERROR', '시험용 서버 오류')), undefined)
})
