import assert from 'node:assert/strict'
import { test } from 'node:test'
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
