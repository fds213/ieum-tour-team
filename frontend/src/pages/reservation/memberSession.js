// C-10 예약 신청서의 회원 로그인 상태 확인과 변경 비교 (이슈 #492).
// GET /api/me 는 현재 이름(name)만 돌려주므로, 로그인 여부와 이름 변화만 비교한다(동명 계정 교체는 구분할 수 없다).
import { ApiError, getMemberMe } from '../../api/member.js'

/** 비회원 상태 스냅샷 */
export const GUEST_SESSION = Object.freeze({ signedIn: false, name: null })

/** 회원 신청 중 401 응답을 받았을 때 보일 안내 문구 */
export const MEMBER_RELOGIN_MESSAGE =
  '회원 로그인 상태가 끝나 예약이 접수되지 않았습니다. 자동으로 다시 신청되지 않으니 다시 로그인한 뒤 신청서를 새로 열어 주세요.'

/** 제출 직전 로그인 상태 확인 자체가 실패했을 때 보일 안내 문구 */
export const MEMBER_CHECK_FAILED_MESSAGE =
  '로그인 상태를 확인하지 못했습니다. 잠시 후 다시 시도해 주세요.'

/**
 * 현재 회원 로그인 상태를 읽는다.
 * - 로그인한 회원: { signedIn: true, name }
 * - 비회원·만료·중지·가입 대기(401·403): GUEST_SESSION
 * - 네트워크 오류·서버 오류: 그대로 던져 호출한 쪽이 제출을 막게 한다.
 */
export async function readMemberSession(fetchMemberMe = getMemberMe) {
  try {
    const me = await fetchMemberMe()
    const name = typeof me?.name === 'string' ? me.name.trim() : ''
    return name ? { signedIn: true, name } : GUEST_SESSION
  } catch (error) {
    if (error instanceof ApiError && (error.status === 401 || error.status === 403)) {
      return GUEST_SESSION
    }
    throw error
  }
}

/** 신청서를 열 때와 제출 직전의 로그인 상태가 같은지 확인한다 */
export function isSameMemberSession(opened, current) {
  return Boolean(opened?.signedIn) === Boolean(current?.signedIn)
    && (opened?.name ?? null) === (current?.name ?? null)
}

/** 로그인 상태가 바뀌었을 때 제출을 막고 보여 줄 안내 문구. 바뀌지 않았으면 null */
export function memberSessionChangedMessage(opened, current) {
  if (isSameMemberSession(opened, current)) return null
  if (opened?.signedIn && !current?.signedIn) {
    return '신청서를 연 뒤 로그아웃되었거나 로그인 세션이 끝났습니다. 현재 계정을 확인하고 다시 로그인하거나 신청서를 새로 열어 주세요.'
  }
  if (!opened?.signedIn && current?.signedIn) {
    return `신청서를 연 뒤 ${current.name} 님으로 로그인 상태가 바뀌었습니다. 현재 계정을 확인하고 신청서를 새로 열어 진행해 주세요.`
  }
  return `신청서를 연 때의 계정(${opened.name} 님)과 현재 로그인한 계정(${current.name} 님)이 다릅니다. 현재 계정을 확인하고 신청서를 새로 열어 주세요.`
}
