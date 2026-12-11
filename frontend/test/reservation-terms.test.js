// frontend에서 node --test test/reservation-terms.test.js로 실행한다.
import assert from 'node:assert/strict'
import test from 'node:test'
import { agreedTermIdsOf, termsRejected } from '../src/pages/reservation/termsAgreement.js'

test('약관을 다시 불러와 새 판으로 바뀌면 옛 판 번호는 보내지 않고 새 판은 다시 동의해야 한다', () => {
  // 이용약관(1번)에 동의한 뒤 새 판(8번)이 시행되어 다시 불러왔다. 개인정보 동의(3번)는 그대로다
  const reloaded = [{ id: 8 }, { id: 3 }]
  const agreed = new Set([1, 3])
  assert.deepEqual(agreedTermIdsOf(reloaded, agreed), [3])
  assert.deepEqual(agreedTermIdsOf(reloaded, new Set([1, 3, 8])), [8, 3])
})

test('서버가 약관 동의 칸을 거절했을 때만 약관을 다시 불러온다', () => {
  assert.equal(termsRejected([{ field: 'agreedTermIds', reason: '현재 예약에 적용되는 최신 약관을 확인해 주세요.' }]), true)
  assert.equal(termsRejected([{ field: 'bookerName', reason: '예약자 이름을 입력해 주세요.' }]), false)
  assert.equal(termsRejected([]), false)
})
