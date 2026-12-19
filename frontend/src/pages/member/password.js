// C-20 새 비밀번호는 공백을 포함해 유니코드 글자 수와 UTF-8 바이트 수를 따로 센다.
export function passwordProblem(password) {
  if ([...password].length < 15) return '비밀번호를 15자 이상 입력해 주세요.'
  if (new TextEncoder().encode(password).length > 72) return '비밀번호를 72바이트 이하로 줄여 주세요.'
  return ''
}
