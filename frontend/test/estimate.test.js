import assert from 'node:assert/strict'
import test from 'node:test'
import { canAddPax, canRemovePax, estimateAmount, MAX_TRAVELERS } from '../src/utils/estimate.js'

const prices = [{ ageType: 'ADULT', price: 100_001 }, { ageType: 'INFANT', price: 3_000 }]
const pax = { ADULT: 1, CHILD: 0, INFANT: 1 }

test('정액 예약금은 여행자마다 1인 가격을 넘지 않는다', () => {
  const estimate = estimateAmount(prices, pax, { depositType: 'FIXED', depositAmount: 80_000 })
  assert.equal(estimate.totalAmount, 103_001)
  assert.equal(estimate.depositAmount, 83_000)
})

test('비율 예약금은 총액 기준으로 계산하고 원 미만을 버린다', () => {
  assert.equal(estimateAmount(prices, pax, { depositType: 'RATE', depositRate: 33 }).depositAmount, 33_990)
})

test('가격이 있는 연령만 추가하고 남은 자리가 숫자면 인원 합계와 비교한다', () => {
  assert.equal(canAddPax(prices, pax, 'ADULT', null), true)
  assert.equal(canAddPax(prices, pax, 'ADULT', 0), false)
  assert.equal(canAddPax(prices, pax, 'ADULT', 2), false)
  assert.equal(canAddPax(prices, pax, 'ADULT', 3), true)
  assert.equal(canAddPax(prices, pax, 'CHILD', null), false)
})

test('한 건은 성인·아동·유아를 합쳐 99명까지이고 정원이 없거나 더 커도 같다', () => {
  assert.equal(MAX_TRAVELERS, 99)
  const allAges = [...prices, { ageType: 'CHILD', price: 50_000 }]
  for (const remainingPax of [null, 200]) {
    for (const ageType of ['ADULT', 'CHILD', 'INFANT']) {
      assert.equal(canAddPax(allAges, { ADULT: 60, CHILD: 20, INFANT: 18 }, ageType, remainingPax), true)
      assert.equal(canAddPax(allAges, { ADULT: 60, CHILD: 20, INFANT: 19 }, ageType, remainingPax), false)
    }
  }
})

test('성인은 한 명을 남기고 나머지 연령은 0명까지 뺀다', () => {
  assert.equal(canRemovePax(pax, 'ADULT'), false)
  assert.equal(canRemovePax({ ...pax, ADULT: 2 }, 'ADULT'), true)
  assert.equal(canRemovePax(pax, 'INFANT'), true)
  assert.equal(canRemovePax(pax, 'CHILD'), false)
})
