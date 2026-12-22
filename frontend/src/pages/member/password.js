// 가입과 재설정에서 띄어쓰기부터 ~까지 허용하고, 앞뒤 띄어쓰기도 길이에 포함한다.
export function passwordProblem(password) {
  if (/[^\x20-\x7E]/.test(password)) {
    return '영문, 숫자, 특수문자, 띄어쓰기만 쓸 수 있습니다. 한글은 쓸 수 없습니다.'
  }
  if (password.length < 15) return '15자 이상 입력해 주세요.'
  if (password.length > 72) return '72자 이하로 입력해 주세요.'
  return ''
}
