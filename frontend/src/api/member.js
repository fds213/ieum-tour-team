import { changePasswordMock, loginDemoMock, loginMock, logoutMock, meMock } from '../mocks/member.js'
import { api, ApiError, isMocked, mockResponse, startNewAdminSession, UNAUTHORIZED } from './client.js'

/*
 * 관리자 계정 영역 API (로그인·로그아웃·내 정보·비밀번호 바꾸기). 명세: docs/api/member.md A-01 — 칸을 바꾸려면 명세부터 고친다.
 * 서버 코드: 로그인·로그아웃은 backend 의 common/config/SecurityConfig, 내 정보·비밀번호 바꾸기는 member/controller/AdminMeController.
 * 내 정보 API 가 없던 서버와도 돌게 둔 임시 처리(ME_UNTIL_SERVER)가 아래에 있다 — 이슈 #62 에서 지운다.
 *
 * 로그인 확인과 화면 이동(401 → 로그인 화면, 403 ADMIN_PASSWORD_CHANGE_REQUIRED → 비밀번호 바꾸기 화면)은
 * 관리자 틀(src/layouts/)과 client.js 가 한곳에서 한다(member.md 1.6). 영역 화면은 따로 하지 않는다.
 */

export { ApiError, UNAUTHORIZED }

/** 로그인 실패(401). 틀린 아이디·비밀번호·잠김·사용 중지를 가르지 않고 같은 문장이 온다(member.md 1.3) */
export const LOGIN_FAILED = 'LOGIN_FAILED'
/** 비밀번호 바꾸기에서 지금 비밀번호가 틀렸거나 잠겼다(400) */
export const ADMIN_CURRENT_PASSWORD_MISMATCH = 'ADMIN_CURRENT_PASSWORD_MISMATCH'

/**
 * 로그인(A-01). 폼 값 username·password 로 보낸다(Spring Security 폼 로그인의 모양). 응답 data 는 null.
 * 틀리면 ApiError(401, LOGIN_FAILED).
 */
export async function login({ username, password }) {
  if (isMocked('member')) return mockResponse(() => loginMock(username, password))
  const data = await api.postForm('/api/admin/login', { username, password })
  startNewAdminSession()
  return data
}

/** 로그아웃. 로그인하지 않았어도 성공한다. 응답 data 는 null */
export function logout() {
  if (isMocked('member')) return mockResponse(() => logoutMock())
  startNewAdminSession() // 로그아웃하는 사이 돌아온 다른 요청의 401 로 화면을 옮기지 않는다
  return api.post('/api/admin/logout')
}

/**
 * 서버에 내 정보 API 가 생기기 전(PR #54 병합 전)까지 쓰는 값. 그 서버는 로그인하지 않았으면 401 을 돌려주지만(보안 설정이 먼저 막는다),
 * 로그인했으면 그 주소가 없어 404 다. 그래서 404 는 "로그인했다"로 보고 이 값을 쓴다. #54 뒤의 서버는 내 정보를 돌려주므로 이 값을 쓰지 않는다.
 * TODO(#62): #51·#54 가 모두 병합되면 이 값과 getMe 의 404 처리를 지운다.
 */
const ME_UNTIL_SERVER = { id: null, loginId: '', name: '관리자', role: 'SUPER', passwordChangeRequired: false }

/**
 * 지금 로그인한 관리자(AdminMe): { id, loginId, name, role, passwordChangeRequired }.
 * 로그인하지 않았거나 세션이 끝났으면 ApiError(401, UNAUTHORIZED).
 */
export async function getMe() {
  if (isMocked('member')) return mockResponse(() => meMock())
  try {
    return await api.get('/api/admin/me')
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) return { ...ME_UNTIL_SERVER }
    throw error
  }
}

/**
 * 내 비밀번호 바꾸기. 응답 data 는 null. 바꾸면 이 화면의 세션만 남고 같은 관리자의 다른 세션은 끝난다.
 * 실패: ApiError(400, INVALID_INPUT — fieldErrors 의 newPassword·currentPassword), ApiError(400, ADMIN_CURRENT_PASSWORD_MISMATCH),
 * ApiError(409, ADMIN_USER_BUSY), ApiError(401, UNAUTHORIZED — 그 사이 다른 관리자가 초기화·사용 중지했다)
 */
export async function changeMyPassword({ currentPassword, newPassword }) {
  if (isMocked('member')) return mockResponse(() => changePasswordMock({ currentPassword, newPassword }))
  const data = await api.put('/api/admin/me/password', { currentPassword, newPassword })
  startNewAdminSession() // 바꾸기 전에 보낸 요청의 403(비밀번호를 바꿔야 함)으로 되돌아가지 않게
  return data
}

/** 로그인 화면에 보일 시험용 계정. 가짜 데이터로 돌 때만 있고, 실제 서버면 null */
export function getLoginDemo() {
  return isMocked('member') ? loginDemoMock() : null
}
