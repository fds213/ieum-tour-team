// frontend에서 node --test test/reservation-reload.test.js로 실행한다.
import assert from 'node:assert/strict'
import test from 'node:test'
import { ApiError, DEPARTURE_FULL, DEPARTURE_NOT_BOOKABLE, DEPARTURE_NOT_FOUND, RESERVATION_PRICE_CHANGED } from '../src/api/reservation.js'
import { bookingFailureActions, EMPTY_LOAD, loadFailed, loadSucceeded } from '../src/pages/reservation/bookingLoad.js'

const departure = { id: 12612130 }
const oldTerms = [{ id: 1 }, { id: 3 }]
const newTerms = [{ id: 8 }, { id: 3 }]
const networkError = new ApiError(0, 'NETWORK_ERROR', '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.')

test('처음 불러오기가 실패하면 신청서 대신 오류를 보인다', () => {
  const state = loadFailed(EMPTY_LOAD, '12612130|0', networkError)
  assert.equal(state.departure, null)
  assert.equal(state.error, networkError)
  assert.equal(state.reloadError, null)
})

test('신청서를 띄운 뒤 다시 불러오기가 실패하면 받아 둔 신청서는 두고 실패만 적는다', () => {
  const shown = loadSucceeded('12612130|0', departure, oldTerms)
  const state = loadFailed(shown, '12612130|1', networkError)
  // 신청서(출발건·약관)가 그대로라 ReservationForm 이 내려가지 않고 입력이 남는다
  assert.equal(state.departure, departure)
  assert.equal(state.terms, oldTerms)
  assert.equal(state.error, null)
  assert.equal(state.reloadError, networkError)
  assert.equal(state.key, '12612130|1')
})

test('다시 불러오기를 한 번 실패한 뒤 성공하면 새 약관으로 바뀌고 실패 표시는 지워진다', () => {
  const failed = loadFailed(loadSucceeded('12612130|0', departure, oldTerms), '12612130|1', networkError)
  const state = loadSucceeded('12612130|2', departure, newTerms)
  assert.notEqual(failed.reloadError, null)
  assert.equal(state.terms, newTerms)
  assert.equal(state.reloadError, null)
  assert.equal(state.error, null)
})

test('다시 불러오다 출발건이 없어졌다는 답을 받으면 신청서를 두지 않는다', () => {
  const gone = new ApiError(404, DEPARTURE_NOT_FOUND, '출발건을 찾을 수 없습니다.')
  const state = loadFailed(loadSucceeded('12612130|0', departure, oldTerms), '12612130|1', gone)
  assert.equal(state.departure, null)
  assert.equal(state.error, gone)
})

test('정원 초과와 마감은 출발일을 다시 고르게 하고 가격 변경은 금액만 다시 불러온다', () => {
  for (const code of [DEPARTURE_FULL, DEPARTURE_NOT_BOOKABLE]) {
    assert.deepEqual(bookingFailureActions({ code }), {
      chooseDeparture: true, reloadPrice: false, reloadPlan: false, reloadTerms: false,
    })
  }
  assert.deepEqual(bookingFailureActions({ code: RESERVATION_PRICE_CHANGED }), {
    chooseDeparture: false, reloadPrice: true, reloadPlan: false, reloadTerms: false,
  })
})

test('결제 방식과 약관 오류가 함께 오면 둘 다 다시 확인한다', () => {
  const fieldErrors = [{ field: 'paymentPlan' }, { field: 'agreedTermIds' }]
  assert.deepEqual(bookingFailureActions({ code: 'INVALID_INPUT', fieldErrors }), {
    chooseDeparture: false, reloadPrice: false, reloadPlan: true, reloadTerms: true,
  })
})
