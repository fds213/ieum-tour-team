// C-10 예약 신청서의 회원 로그인 상태 확인과 변경 비교 (이슈 #492).
// GET /api/me 의 data.accountKey(회원 번호의 10진수 문자열)를 문자열 그대로 비교해 이름이 같은 다른 계정도 구분한다.
import { ApiError, getMemberMe } from '../../api/member.js'

/** 10진수 문자열 형식(빈 값·공백·부호·소수점·숫자 타입 불허) */
const ACCOUNT_KEY_PATTERN = /^\d+$/

/** 비회원 상태 스냅샷 */
export const GUEST_SESSION = Object.freeze({ signedIn: false, name: null, accountKey: null })

/** 회원 응답에 accountKey 가 없거나 형식이 틀렸을 때의 오류 코드 */
export const MEMBER_ACCOUNT_KEY_INVALID = 'MEMBER_ACCOUNT_KEY_INVALID'

/** 제출 직전 로그인 상태 확인 자체가 실패했을 때의 오류 코드 */
export const MEMBER_CHECK_FAILED = 'MEMBER_CHECK_FAILED'

/** 회원 신청 중 401 응답을 받았을 때 보일 안내 문구 */
export const MEMBER_RELOGIN_MESSAGE =
  '회원 로그인 상태가 끝나 예약이 접수되지 않았습니다. 자동으로 다시 신청되지 않으니 다시 로그인한 뒤 신청서를 새로 열어 주세요.'

/** 제출 직전 로그인 상태 확인 자체가 실패했을 때 보일 안내 문구 */
export const MEMBER_CHECK_FAILED_MESSAGE =
  '로그인 상태를 확인하지 못했습니다. 현재 계정을 확인하고 신청서를 다시 열거나 잠시 후 다시 시도해 주세요.'

/** 회원 응답의 accountKey 가 없거나 10진수 문자열 형식이 아닐 때 보일 안내 문구 */
export const MEMBER_ACCOUNT_KEY_INVALID_MESSAGE =
  '로그인한 계정 정보를 확인하지 못했습니다. 현재 계정을 확인하고 신청서를 다시 열어 주세요.'

/** accountKey 가 10진수 문자열 형식인지 확인한다(숫자로 바꾸지 않는다) */
export function isValidAccountKey(value) {
  return typeof value === 'string' && ACCOUNT_KEY_PATTERN.test(value)
}

/** accountKey 누락·형식 오류용 ApiError 를 만든다 */
export function invalidAccountKeyError() {
  return new ApiError(0, MEMBER_ACCOUNT_KEY_INVALID, MEMBER_ACCOUNT_KEY_INVALID_MESSAGE)
}

/**
 * 현재 회원 로그인 상태를 읽는다.
 * - 로그인한 회원: { signedIn: true, name, accountKey } (accountKey 는 10진수 문자열)
 * - 비회원·만료·중지·가입 대기(401·403): GUEST_SESSION
 * - 회원 응답에 accountKey 가 없거나 10진수 문자열 형식이 아니면 비회원으로 돌리지 않고 ApiError 를 던진다.
 * - 네트워크 오류·서버 오류: 그대로 던져 호출한 쪽이 진행·제출을 막게 한다.
 */
export async function readMemberSession(fetchMemberMe = getMemberMe) {
  try {
    const me = await fetchMemberMe()
    if (!isValidAccountKey(me?.accountKey)) {
      throw invalidAccountKeyError()
    }
    const name = typeof me?.name === 'string' ? me.name.trim() : ''
    return { signedIn: true, name, accountKey: me.accountKey }
  } catch (error) {
    if (error instanceof ApiError && (error.status === 401 || error.status === 403)) {
      return GUEST_SESSION
    }
    throw error
  }
}

/** 신청서를 열 때와 제출 직전의 로그인 상태가 같은지 확인한다(회원이면 accountKey 문자열을 그대로 비교한다) */
export function isSameMemberSession(opened, current) {
  const openedSignedIn = Boolean(opened?.signedIn)
  const currentSignedIn = Boolean(current?.signedIn)
  if (!openedSignedIn && !currentSignedIn) return true
  if (!openedSignedIn || !currentSignedIn) return false
  return isValidAccountKey(opened?.accountKey)
    && isValidAccountKey(current?.accountKey)
    && opened.accountKey === current.accountKey
}

/** 화면 안내에 쓸 회원 이름 표현 */
function memberDisplayName(session) {
  const name = typeof session?.name === 'string' ? session.name.trim() : ''
  return name ? `${name} 님` : '회원 계정'
}

/** 로그인 상태가 바뀌었거나 계정 구분값이 올바르지 않을 때 제출을 막고 보여 줄 안내 문구. 같으면 null */
export function memberSessionChangedMessage(opened, current) {
  const openedSignedIn = Boolean(opened?.signedIn)
  const currentSignedIn = Boolean(current?.signedIn)
  if ((openedSignedIn && !isValidAccountKey(opened?.accountKey))
    || (currentSignedIn && !isValidAccountKey(current?.accountKey))) {
    return MEMBER_ACCOUNT_KEY_INVALID_MESSAGE
  }
  if (isSameMemberSession(opened, current)) return null
  if (openedSignedIn && !currentSignedIn) {
    return '신청서를 연 뒤 로그아웃되었거나 로그인 세션이 끝났습니다. 현재 계정을 확인하고 다시 로그인하거나 신청서를 새로 열어 주세요.'
  }
  if (!openedSignedIn && currentSignedIn) {
    return `신청서를 연 뒤 ${memberDisplayName(current)}으로 로그인 상태가 바뀌었습니다. 현재 계정을 확인하고 신청서를 새로 열어 진행해 주세요.`
  }
  const openedName = typeof opened?.name === 'string' ? opened.name.trim() : ''
  const currentName = typeof current?.name === 'string' ? current.name.trim() : ''
  if (openedName && currentName && openedName !== currentName) {
    return `신청서를 연 때의 계정(${openedName} 님)과 현재 로그인한 계정(${currentName} 님)이 다릅니다. 현재 계정을 확인하고 신청서를 새로 열어 주세요.`
  }
  return '신청서를 연 때와 현재 로그인한 계정이 다릅니다. 이름이 같은 다른 계정일 수 있으니 현재 계정을 확인하고 신청서를 새로 열어 주세요.'
}
