// 신청서(C-10)·조회(C-12)의 휴대폰·생년월일 칸: 숫자만 남기고 하이픈(-)을 알아서 넣는다. 검사·전송은 그대로 utils/validation.js 가 한다.
// shortcut: 가운데를 고치면 커서가 끝으로 간다, 불편하다는 말이 나오면 selectionStart 를 맞춘다

/** 010-1234-5678 모양으로 맞춘다. 다음 숫자가 있을 때만 하이픈을 넣어 지우기(Backspace)가 걸리지 않게 한다 */
export function formatPhoneInput(value) {
  const d = value.replace(/\D/g, '').slice(0, 11)
  if (d.length <= 3) return d
  if (d.length <= 7) return `${d.slice(0, 3)}-${d.slice(3)}`
  return `${d.slice(0, 3)}-${d.slice(3, 7)}-${d.slice(7)}`
}

/** 1985-03-02 모양으로 맞춘다 */
export function formatBirthDateInput(value) {
  const d = value.replace(/\D/g, '').slice(0, 8)
  if (d.length <= 4) return d
  if (d.length <= 6) return `${d.slice(0, 4)}-${d.slice(4)}`
  return `${d.slice(0, 4)}-${d.slice(4, 6)}-${d.slice(6)}`
}
