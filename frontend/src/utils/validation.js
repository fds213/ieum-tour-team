/*
 * 입력값 검사의 작은 규칙. 예약 신청서·예약 조회·관리자 비밀번호 바꾸기(화면)와 가짜 데이터(서버 대신)가 같이 쓴다.
 * 규칙: docs/api/reservation.md 1.1(예약번호), 1.3(연락처), docs/api/member.md 1.4(관리자 비밀번호). 서버도 같은 규칙으로 다시 검사한다.
 */

/** 휴대폰번호에서 하이픈·빈칸을 지운다. 비교·저장은 숫자만으로 한다. */
export function normalizePhone(value) {
  return value.replace(/[\s-]/g, '')
}

/** 휴대폰번호: 010으로 시작하는 숫자 11자리(010 + 8자리). 하이픈·빈칸은 있어도 된다. */
export function isValidPhone(value) {
  return /^010\d{8}$/.test(normalizePhone(value))
}

/** 이메일: 100자 이하, 골뱅이와 점이 있는 모양 */
export function isValidEmail(value) {
  const email = value.trim()
  return email.length <= 100 && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)
}

/** 예약번호를 비교할 수 있는 모양으로: 앞뒤 빈칸을 지우고 대문자로 */
export function normalizeReservationNo(value) {
  return value.trim().toUpperCase()
}

/** 예약번호 모양: 영문 대문자·숫자·`-`, 5–40자. 번호를 정리(normalizeReservationNo)한 뒤에 검사한다. */
export function isReservationNo(value) {
  return /^[A-Z0-9][A-Z0-9-]{3,38}[A-Z0-9]$/.test(value)
}

/** 생년월일을 "YYYY-MM-DD"로. "19850302"처럼 숫자만 8자리로 적어도 받는다. 그 밖의 글은 빈칸만 지워 돌려준다. */
export function normalizeBirthDate(value) {
  const text = value.trim().replace(/\s/g, '')
  const digits = /^(\d{4})(\d{2})(\d{2})$/.exec(text)
  return digits ? `${digits[1]}-${digits[2]}-${digits[3]}` : text
}

/**
 * 관리자 새 비밀번호 규칙(docs/api/member.md 1.4 [가정]): 10–64자, 영문·숫자·키보드 특수문자(ASCII)만, 아이디와 다르게.
 * 빈칸(공백)은 특수문자로 보지 않아 받지 않는다 [가정 — 서버 구현(#47)과 맞춘다].
 * 맞으면 null, 틀리면 칸 아래에 보일 이유. 지금 비밀번호와 같은지는 서버만 안다. 서버도 같은 규칙으로 다시 검사한다.
 */
export function adminPasswordProblem(newPassword, loginId) {
  if (newPassword.length < 10 || newPassword.length > 64) return '10자 이상 64자 이하로 입력해 주세요.'
  if (!/^[\x21-\x7E]+$/.test(newPassword)) return '영문·숫자·키보드 특수문자만 쓸 수 있습니다. 한글과 빈칸은 쓸 수 없습니다.'
  if (loginId && newPassword === loginId) return '아이디와 다른 비밀번호를 입력해 주세요.'
  return null
}

/**
 * 서버(Java String.strip)가 앞뒤에서 지우는 빈칸 25글자: Character.isWhitespace 와 같다 — 줄 바꿈 없는 빈칸(U+00A0·U+2007·U+202F)은 남긴다.
 * 옛 브라우저에서도 돌게 정규식의 v 플래그(집합 빼기) 없이 글자를 하나씩 적는다
 */
const SERVER_SPACE = '[\\t\\n\\u000B\\f\\r\\u001C-\\u001F \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]'
const SERVER_STRIP = new RegExp(`^${SERVER_SPACE}+|${SERVER_SPACE}+$`, 'g')

/** 서버가 받은 글의 앞뒤 빈칸을 지우는 것과 똑같이 지운다(관리자 계정 추가의 아이디·이름) */
export function stripLikeServer(value) {
  return value.replace(SERVER_STRIP, '')
}

/**
 * 관리자 계정 추가의 아이디 규칙(docs/api/member.md A-47 계정 추가 [가정]): 영문 소문자로 시작하고, 영문 소문자·숫자·_·-로 4–30자.
 * 앞뒤 빈칸은 지운 값을 넘긴다. 맞으면 null, 틀리면 칸 아래에 보일 이유(서버 AdminUserCreateRequest 와 같은 문장).
 */
export function adminLoginIdProblem(loginId) {
  if (loginId === '') return '아이디를 입력해 주세요.'
  if (!/^[a-z][a-z0-9_-]{3,29}$/.test(loginId)) return '영문 소문자로 시작하고, 영문 소문자·숫자·_·-로 4–30자를 입력해 주세요.'
  return null
}

/**
 * 관리자 계정 추가의 이름 규칙(docs/api/member.md A-47 계정 추가 [가정]): 1–30자, 줄바꿈 같은 제어 문자는 받지 않는다.
 * 앞뒤 빈칸은 지운 값을 넘긴다. 글자 수는 서버(Java)와 같게 UTF-16 단위로 센다.
 */
export function adminNameProblem(name) {
  if (name === '') return '이름을 입력해 주세요.'
  if (name.length > 30) return '이름은 30자 이하로 입력해 주세요.'
  if (/[\p{Cc}\p{Zl}\p{Zp}]/u.test(name)) return '이름에 줄바꿈 같은 제어 문자는 쓸 수 없습니다.'
  return null
}
