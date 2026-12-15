import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  BIRTH_DATE_DIGITS,
  formatBirthDateInput,
  formatPhoneInput,
  PHONE_DIGITS,
  reformatInput,
} from '../src/pages/reservation/inputFormat.js'

/** 브라우저 입력 칸 대신 쓰는 값·커서만 있는 칸. 입력 직후 상태(value, 커서)를 받는다 */
function field(value, cursor = value.length) {
  return {
    value,
    selectionStart: cursor,
    setSelectionRange(start) {
      this.selectionStart = start
    },
  }
}

/** previous 에서 [from, to) 를 text 로 바꾼 직후의 칸에 reformatInput 을 부른다 */
function edit(previous, from, to, text, format = formatPhoneInput, max = PHONE_DIGITS) {
  const input = field(previous.slice(0, from) + text + previous.slice(to), from + text.length)
  const result = reformatInput(input, format, max, previous)
  return { result, value: input.value, cursor: input.selectionStart }
}

test('휴대폰은 입력하는 대로 010-1234-5678 모양이 되고 지울 때 하이픈에 걸리지 않는다', () => {
  assert.equal(formatPhoneInput('010'), '010')
  assert.equal(formatPhoneInput('0101'), '010-1')
  assert.equal(formatPhoneInput('01012345678'), '010-1234-5678')
  assert.equal(formatPhoneInput('010-1234-5678'), '010-1234-5678')
  assert.equal(formatPhoneInput('010-'), '010')
})

test('생년월일은 입력하는 대로 1985-03-02 모양이 된다', () => {
  assert.equal(formatBirthDateInput('1985'), '1985')
  assert.equal(formatBirthDateInput('19850'), '1985-0')
  assert.equal(formatBirthDateInput('19850302'), '1985-03-02')
  assert.equal(formatBirthDateInput('1985.03.02'), '1985-03-02')
  assert.equal(formatBirthDateInput('1985-'), '1985')
})

test('가운데 숫자를 지우고 새 숫자를 치면 그 자리에 들어가고 커서가 끝으로 가지 않는다', () => {
  // 010-1234-5678 에서 2(자리 5)를 지운다
  const removed = edit('010-1234-5678', 5, 6, '')
  assert.equal(removed.value, '010-1345-678')
  assert.equal(removed.cursor, 5)
  // 이어서 같은 자리에 9를 친다
  const typed = edit(removed.value, removed.cursor, removed.cursor, '9')
  assert.equal(typed.value, '010-1934-5678')
  assert.equal(typed.cursor, 6)
  // 생년월일 1985-11-01 에서 5를 지우고 6을 친다
  const day = edit('1985-11-01', 3, 4, '', formatBirthDateInput, BIRTH_DATE_DIGITS)
  const fixed = edit(day.value, day.cursor, day.cursor, '6', formatBirthDateInput, BIRTH_DATE_DIGITS)
  assert.equal(fixed.value, '1986-11-01')
})

test('자릿수를 넘는 입력은 받지 않고 이전 값과 커서를 그대로 둔다', () => {
  // 010-1234-5678 의 두 번째 하이픈 앞(자리 8)에 4를 더 친다
  const extra = edit('010-1234-5678', 8, 8, '4')
  assert.equal(extra.result, '010-1234-5678')
  assert.equal(extra.value, '010-1234-5678')
  assert.equal(extra.cursor, 8)
  // 생년월일에 9자리를 붙여 넣는다
  const pasted = edit('', 0, 0, '198503021', formatBirthDateInput, BIRTH_DATE_DIGITS)
  assert.equal(pasted.value, '')
  // 포맷 함수도 숫자를 자르지 않는다 — 검사가 자릿수 오류를 낸다
  assert.equal(formatPhoneInput('010123456789'), '010-1234-56789')
})

test('칸 전체를 골라 점 찍힌 날짜를 한 번에 넣어도 숫자가 넘치면 받지 않는다(글자 수 제한으로 잘리기 전 값)', () => {
  // 1985-03-02 를 모두 골라 1985.11.101(11자, 숫자 9개)을 넣은 직후 — maxLength 가 없어 끝자리까지 그대로 들어온다
  const dotted = edit('1985-03-02', 0, 10, '1985.11.101', formatBirthDateInput, BIRTH_DATE_DIGITS)
  assert.equal(dotted.value, '1985-03-02')
  assert.equal(dotted.cursor, 10) // 고르기 전 범위는 알 수 없어 넣은 길이만큼 앞으로 — 여기서는 칸 끝
  // 하이픈 날짜 끝에 한 자리 더
  const appended = edit('1985-03-02', 10, 10, '1', formatBirthDateInput, BIRTH_DATE_DIGITS)
  assert.equal(appended.value, '1985-03-02')
  // 숫자 아닌 긴 글자는 지워져 칸을 넘치게 하지 않는다
  assert.equal(edit('', 0, 0, '전화번호를 여기에 길게 적었습니다').value, '')
})

test('붙여 넣은 번호·날짜는 빈칸·점을 빼고 맞추며 커서는 붙여 넣은 끝에 둔다', () => {
  const phone = edit('', 0, 0, '010 1234 5678')
  assert.equal(phone.value, '010-1234-5678')
  assert.equal(phone.cursor, 13)
  const birth = edit('', 0, 0, '1985.03.02', formatBirthDateInput, BIRTH_DATE_DIGITS)
  assert.equal(birth.value, '1985-03-02')
  assert.equal(birth.cursor, 10)
})
