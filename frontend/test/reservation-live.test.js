import assert from 'node:assert/strict'
import test from 'node:test'
import { isMocked } from '../src/api/client.js'
import { cancelRequestEnabled } from '../src/api/reservation.js'

test('일반 실행에서 신청서용 출발건·예약·약관은 실제 서버를 쓰고 취소 요청은 보류한다', () => {
  for (const group of ['departures', 'reservations', 'terms']) {
    assert.equal(isMocked(group), false, group)
  }
  assert.equal(cancelRequestEnabled, false)
})
