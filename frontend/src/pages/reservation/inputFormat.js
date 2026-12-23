// 신청서(C-10)·조회(C-12)·회원가입(C-20)·비밀번호 찾기(C-22)의 휴대폰·생년월일 칸: 숫자만 남기고 하이픈(-)을 알아서 넣는다. 검사·전송은 그대로 utils/validation.js 가 한다.

export const PHONE_DIGITS = 11
export const PHONE_MESSAGE = '휴대폰 번호는 010으로 시작하는 숫자 11자리로 입력해 주세요. 예: 010-1234-5678'
export const BIRTH_DATE_DIGITS = 8

/** 010-1234-5678 모양으로 맞춘다. 다음 숫자가 있을 때만 하이픈을 넣어 지우기(Backspace)가 걸리지 않게 한다. 숫자를 자르지 않는다 */
export function formatPhoneInput(value) {
  const d = value.replace(/\D/g, '')
  if (d.length <= 3) return d
  if (d.length <= 7) return `${d.slice(0, 3)}-${d.slice(3)}`
  return `${d.slice(0, 3)}-${d.slice(3, 7)}-${d.slice(7)}`
}

/** 1985-03-02 모양으로 맞춘다. 숫자를 자르지 않는다 */
export function formatBirthDateInput(value) {
  const d = value.replace(/\D/g, '')
  if (d.length <= 4) return d
  if (d.length <= 6) return `${d.slice(0, 4)}-${d.slice(4)}`
  return `${d.slice(0, 4)}-${d.slice(4, 6)}-${d.slice(6)}`
}

/**
 * 입력 칸(input)에 방금 들어온 값을 다시 맞추고, 칸의 값과 커서를 직접 고친 뒤 새 값을 돌려준다.
 * - 커서는 입력 직후 커서 왼쪽에 있던 숫자 개수만큼 새 문자열에서 세어 같은 자리에 둔다(가운데를 고쳐도 끝으로 가지 않게).
 * - 숫자가 maxDigits 를 넘으면 새 입력을 받지 않고 이전 값(previous)과 이전 커서 자리로 되돌린다 — 끝자리를 몰래 자르지 않는다.
 * React 가 관리하는 칸에서도 쓴다: 칸의 값을 먼저 새 값으로 맞춰 두면 같은 값으로 상태를 바꿀 때 커서가 그대로 남는다.
 */
export function reformatInput(input, format, maxDigits, previous) {
  const { value } = input
  const cursor = input.selectionStart ?? value.length
  if (value.replace(/\D/g, '').length > maxDigits) {
    const back = Math.max(0, cursor - Math.max(0, value.length - previous.length))
    input.value = previous
    input.setSelectionRange?.(back, back)
    return previous
  }
  const digitsBefore = value.slice(0, cursor).replace(/\D/g, '').length
  const next = format(value)
  let position = 0
  for (let seen = 0; position < next.length && seen < digitsBefore; position++) {
    if (/\d/.test(next[position])) seen++
  }
  input.value = next
  input.setSelectionRange?.(position, position)
  return next
}
