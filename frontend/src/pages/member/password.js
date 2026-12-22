// C-20·C-22 새 비밀번호는 영문·숫자·특수문자와 공백만 받는다. 로그인할 때는 검사하지 않는다(전에 만든 비밀번호도 써야 한다).
export function passwordProblem(password) {
  if (!/^[\x20-\x7E]*$/.test(password)) return '영문, 숫자, 특수문자만 쓸 수 있습니다. 한글은 쓸 수 없습니다.'
  if (password.length < 8) return '비밀번호를 8자 이상 입력해 주세요.'
  if (password.length > 32) return '비밀번호를 32자 이하로 입력해 주세요.'
  return ''
}
