import assert from 'node:assert/strict'
import { test } from 'node:test'
import { toastReducer } from '../src/pages/admin/product/saveToast.js'

const show = (message) => ({ type: 'show', message })
const close = { type: 'close' }

test('저장에 성공했을 때만 알림이 켜지고 시간이 지나면 꺼진다', () => {
  assert.equal(toastReducer('', show('상품을 저장했습니다.')), '상품을 저장했습니다.')
  assert.equal(toastReducer('상품을 저장했습니다.', close), '')
})

test('저장 → 알림 종료 → 이름 수정 → 탭 이동·복귀에서 알림이 다시 뜨지 않는다', () => {
  let state = toastReducer('', show('상품을 저장했습니다.'))
  state = toastReducer(state, close) // 시간이 지나 닫힘
  state = toastReducer(state, close) // 이름 입력
  state = toastReducer(state, close) // 상세내용 탭으로 이동
  state = toastReducer(state, close) // 기본정보 탭으로 복귀
  assert.equal(state, '')
})

test('알림이 떠 있는 동안 탭을 옮기거나 입력하면 닫히고, 다시 저장하면 새로 켜진다', () => {
  let state = toastReducer('', show('일정을 저장했습니다.'))
  state = toastReducer(state, close)
  assert.equal(state, '')
  state = toastReducer(state, show('일정을 저장했습니다.'))
  assert.equal(state, '일정을 저장했습니다.')
})
