import assert from 'node:assert/strict'
import { test } from 'node:test'
import { formatBirthDateInput, formatPhoneInput } from '../src/pages/reservation/inputFormat.js'

test('휴대폰은 입력하는 대로 010-1234-5678 모양이 되고 지울 때 하이픈에 걸리지 않는다', () => {
  assert.equal(formatPhoneInput('010'), '010')
  assert.equal(formatPhoneInput('0101'), '010-1')
  assert.equal(formatPhoneInput('01012345678'), '010-1234-5678')
  assert.equal(formatPhoneInput('010-1234-5678'), '010-1234-5678')
  assert.equal(formatPhoneInput('010 1234 56789'), '010-1234-5678')
  assert.equal(formatPhoneInput('010-'), '010')
})

test('생년월일은 입력하는 대로 1985-03-02 모양이 된다', () => {
  assert.equal(formatBirthDateInput('1985'), '1985')
  assert.equal(formatBirthDateInput('19850'), '1985-0')
  assert.equal(formatBirthDateInput('19850302'), '1985-03-02')
  assert.equal(formatBirthDateInput('1985.03.02'), '1985-03-02')
  assert.equal(formatBirthDateInput('1985-'), '1985')
})
