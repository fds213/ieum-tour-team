import {
  adminDashboardMock,
  memberLoginMock, signupPendingMock, signupMock, memberMeMock, memberLogoutMock,
  signupLocalMock, loginLocalMock, resetLocalPasswordMock,
  memberReservationsMock, memberReservationMock,
  adminUsersMock,
  changeAdminUserStatusMock,
  changePasswordMock,
  createAdminUserMock,
  loginDemoMock,
  loginMock,
  logoutMock,
  meMock,
  resetAdminUserPasswordMock,
} from '../mocks/member.js'
import { adminReservationDetailMock, adminReservationListMock } from '../mocks/reservation.js'
import { api, ApiError, isMocked, mockResponse, startNewAdminSession, UNAUTHORIZED } from './client.js'
import { isReservationNo, normalizeReservationNo } from '../utils/validation.js'

/*
 * 회원 가입·로그인·비밀번호 찾기·내 예약(C-20·C-21·C-25·C-22·C-23·C-13)과 관리자 계정 영역 API. 명세: docs/api/member.md
 * - A-01 로그인·로그아웃·내 정보·비밀번호 바꾸기. 서버 코드: 로그인·로그아웃은 backend 의 common/config/SecurityConfig,
 *   내 정보·비밀번호 바꾸기는 member/controller/AdminMeController.
 * - A-02 대시보드. 서버 코드: member/controller/AdminDashboardController.
 * - A-47 관리자 계정 관리(목록·추가·비밀번호 초기화·사용 중지/다시 사용). 서버 코드: member/controller/AdminUserController.
 *
 * 로그인 확인과 화면 이동(401 → 로그인 화면, 403 ADMIN_PASSWORD_CHANGE_REQUIRED → 비밀번호 바꾸기 화면)은
 * 관리자 틀(src/layouts/)과 client.js 가 한곳에서 한다(member.md 1.6). 영역 화면은 따로 하지 않는다.
 */

export { ApiError, UNAUTHORIZED }

/** 로그인 실패(401). 틀린 아이디·비밀번호·잠김·사용 중지를 가르지 않고 같은 문장이 온다(member.md 1.3) */
export const LOGIN_FAILED = 'LOGIN_FAILED'
/** 비밀번호 바꾸기에서 지금 비밀번호가 틀렸거나 잠겼다(400) */
export const ADMIN_CURRENT_PASSWORD_MISMATCH = 'ADMIN_CURRENT_PASSWORD_MISMATCH'
/** 같은 계정의 다른 요청이 계정 행을 잡고 있어 3초 안에 차례가 오지 않았다(409). 아무것도 바뀌지 않았다 — 다시 누르면 된다 */
export const ADMIN_USER_BUSY = 'ADMIN_USER_BUSY'
/** 없는 계정이다(404, A-47) — 목록을 다시 불러온다 */
export const ADMIN_USER_NOT_FOUND = 'ADMIN_USER_NOT_FOUND'
/** 계정 관리로 자기 계정을 바꾸려 했다(409, A-47) */
export const ADMIN_USER_SELF_CHANGE = 'ADMIN_USER_SELF_CHANGE'
/** 사용 중지하면 사용 중인 SUPER 가 남지 않거나, 요청한 관리자가 그 사이 사용 중지됐다(409, A-47) — 목록을 다시 불러온다 */
export const ADMIN_USER_LAST_ACTIVE = 'ADMIN_USER_LAST_ACTIVE'
/** 이미 있는 아이디다. 사용 중지된 계정의 아이디도 다시 쓰지 않는다(409, A-47 계정 추가) */
export const ADMIN_USER_LOGIN_ID_DUPLICATE = 'ADMIN_USER_LOGIN_ID_DUPLICATE'

/**
 * 로그인(A-01). 폼 값 username·password 로 보낸다(Spring Security 폼 로그인의 모양). 응답 data 는 null.
 * 틀리면 ApiError(401, LOGIN_FAILED).
 */
export async function login({ username, password }) {
  if (isMocked('admin/login')) return mockResponse(() => loginMock(username, password))
  const data = await api.postForm('/api/admin/login', { username, password })
  startNewAdminSession()
  return data
}

/** 로그아웃. 로그인하지 않았어도 성공한다. 응답 data 는 null */
export function logout() {
  if (isMocked('admin/logout')) return mockResponse(() => logoutMock())
  startNewAdminSession() // 로그아웃하는 사이 돌아온 다른 요청의 401 로 화면을 옮기지 않는다
  return api.post('/api/admin/logout')
}

/**
 * 지금 로그인한 관리자(AdminMe): { id, loginId, name, role, passwordChangeRequired }.
 * 로그인하지 않았거나 세션이 끝났으면 ApiError(401, UNAUTHORIZED).
 */
export async function getMe() {
  if (isMocked('admin/me')) return mockResponse(() => meMock())
  return api.get('/api/admin/me')
}

/**
 * 내 비밀번호 바꾸기. 응답 data 는 null. 바꾸면 이 화면의 세션만 남고 같은 관리자의 다른 세션은 끝난다.
 * 실패: ApiError(400, INVALID_INPUT — fieldErrors 의 newPassword·currentPassword), ApiError(400, ADMIN_CURRENT_PASSWORD_MISMATCH),
 * ApiError(409, ADMIN_USER_BUSY), ApiError(401, UNAUTHORIZED — 그 사이 다른 관리자가 초기화·사용 중지했다)
 */
export async function changeMyPassword({ currentPassword, newPassword }) {
  if (isMocked('admin/me/password')) return mockResponse(() => changePasswordMock({ currentPassword, newPassword }))
  const data = await api.put('/api/admin/me/password', { currentPassword, newPassword })
  startNewAdminSession() // 바꾸기 전에 보낸 요청의 403(비밀번호를 바꿔야 함)으로 되돌아가지 않게
  return data
}

/** 로그인 화면에 보일 시험용 계정. 가짜 데이터로 돌 때만 있고, 실제 서버면 null */
export function getLoginDemo() {
  return isMocked('admin/login') ? loginDemoMock() : null
}

/** A-02 대시보드. 기준 시각과 여섯 건수, 미처리 신청·출발 임박 목록을 함께 받는다. */
export function getAdminDashboard() {
  if (isMocked('admin/dashboard')) {
    // 예약 가짜 데이터가 이쪽의 로그인 정보를 쓰므로 서로 불러오지 않게 조회 함수를 건넨다.
    return mockResponse(() => adminDashboardMock(adminReservationListMock, adminReservationDetailMock))
  }
  return api.get('/api/admin/dashboard')
}

/**
 * 관리자 계정 목록(A-47) AdminUserListItem[]: { id, loginId, name, role, status, lockedUntil, passwordChangeRequired,
 * lastLoginAt, createdAt }. 사용 중지된 계정도 처음 만든 순서로 모두 온다. 쪽을 나누지 않는다.
 */
export async function getAdminUsers() {
  if (isMocked('admin/admin-users')) return mockResponse(() => adminUsersMock())
  return api.get('/api/admin/admin-users')
}

/**
 * 관리자 계정 추가(A-47). 역할·상태·임시 비밀번호는 서버가 정한다.
 * 성공: AdminUserTemporaryPassword { id, loginId, temporaryPassword } — 임시 비밀번호는 이 응답에만 온다.
 * 실패: ApiError(400, INVALID_INPUT — fieldErrors 의 loginId·name), ApiError(409, ADMIN_USER_LOGIN_ID_DUPLICATE),
 * ApiError(409, ADMIN_USER_BUSY)
 */
export async function createAdminUser({ loginId, name }) {
  if (isMocked('admin/admin-users')) return mockResponse(() => createAdminUserMock({ loginId, name }))
  return api.post('/api/admin/admin-users', { loginId, name })
}

/**
 * 관리자 비밀번호 초기화(A-47). 새 임시 비밀번호를 만들고 잠금을 푼다. 그 관리자가 로그인해 있으면 그 세션은 끝난다.
 * 성공: AdminUserTemporaryPassword(계정 추가와 같다).
 * 실패: ApiError(404, ADMIN_USER_NOT_FOUND), ApiError(409, ADMIN_USER_SELF_CHANGE), ApiError(409, ADMIN_USER_BUSY)
 */
export async function resetAdminUserPassword(id) {
  if (isMocked('admin/admin-users')) return mockResponse(() => resetAdminUserPasswordMock(id))
  return api.post(`/api/admin/admin-users/${id}/password-reset`)
}

/**
 * 관리자 계정 사용 중지(status 'DISABLED')·다시 사용('ACTIVE')(A-47). 이미 그 상태면 아무것도 바꾸지 않고 성공이다. 응답 data 는 null.
 * 실패: ApiError(404, ADMIN_USER_NOT_FOUND), ApiError(409, ADMIN_USER_SELF_CHANGE), ApiError(409, ADMIN_USER_LAST_ACTIVE),
 * ApiError(409, ADMIN_USER_BUSY)
 */
export async function changeAdminUserStatus(id, status) {
  if (isMocked('admin/admin-users')) return mockResponse(() => changeAdminUserStatusMock(id, status))
  return api.patch(`/api/admin/admin-users/${id}/status`, { status })
}

// 가입·내 정보 중 하나라도 가짜 데이터면 로그인부터 로그아웃까지 같은 가짜 세션을 쓴다.
export const memberPreview = isMocked('members') || isMocked('me')

/** 로그인 시작과 가입 뒤 재로그인에 같은 세 주소만 쓴다. */
export function memberLoginPath(provider) {
  if (!['KAKAO', 'GOOGLE', 'NAVER'].includes(provider)) throw new Error('지원하지 않는 로그인입니다.')
  if (memberPreview) return memberLoginMock(provider)
  return '/oauth2/authorization/' + provider.toLowerCase()
}

/** 가입 양식을 열 때의 제공자와 대기 번호만 받는다. */
export function getSignupPending() {
  if (memberPreview) return mockResponse(signupPendingMock)
  return api.get('/api/members/signup-pending')
}

/** 회원 번호나 소셜 계정 정보는 보내지 않는다. */
export function signupMember({ signupId, name, phone, agreedTermIds }) {
  if (memberPreview) return mockResponse(() => signupMock(signupId))
  return api.post('/api/members', { signupId, name, phone, agreedTermIds })
}

/** 자체 가입은 소셜 가입 대기 번호를 보내지 않는다. */
export function signupLocal({ email, password, name, phone, agreedTermIds }) {
  if (memberPreview) return mockResponse(() => signupLocalMock({ email, password, name, phone }))
  return api.post('/api/members/local', { email, password, name, phone, agreedTermIds })
}

/** 자체 로그인 뒤의 이름은 내 정보에서 확인한다. */
export function loginLocal({ email, password }) {
  if (memberPreview) return mockResponse(() => loginLocalMock({ email, password }))
  return api.post('/api/auth/login', { email, password })
}

// 화면 설정은 링크와 양식만 제어한다. 요청 허용 여부는 서버가 결정한다.
export const passwordResetEnabled = import.meta.env?.VITE_TEST_PASSWORD_RESET_ENABLED === 'true'

/** 자체 계정의 이메일, 휴대폰 번호, 새 비밀번호로 시험용 재설정을 요청한다. */
export function resetLocalPassword({ email, phone, newPassword }) {
  const request = { email, phone, newPassword }
  if (memberPreview) return mockResponse(() => resetLocalPasswordMock(request))
  return api.post('/api/auth/password-reset', request)
}

/** 로그인한 회원의 이름과 신청서에서 계정을 구분할 accountKey를 확인한다. */
export function getMemberMe() {
  if (memberPreview) return mockResponse(memberMeMock)
  return api.get('/api/me')
}

/** 내 예약(C-23). 회원과 정렬 순서는 서버가 정한다. 쪽 번호는 0부터다. */
export function getMemberReservations(page) {
  if (memberPreview) return mockResponse(() => memberReservationsMock(page))
  return api.get(`/api/me/reservations?page=${page}`)
}

/** 회원 상세(C-13)는 로그인 세션만 쓴다. 신청 직후의 조회 확인 값은 보내지 않는다. */
export async function getMemberReservation(reservationNo) {
  const number = normalizeReservationNo(reservationNo)
  if (!isReservationNo(number)) throw new ApiError(403, 'RESERVATION_ACCESS_DENIED', '예약을 확인할 수 없습니다.')
  if (memberPreview) return mockResponse(() => memberReservationMock(number))
  return api.get(`/api/me/reservations/${number}`)
}

/** 회원 로그인이나 가입 대기를 끝낸다. */
export async function logoutMember() {
  if (memberPreview) return mockResponse(memberLogoutMock)
  try {
    return await api.post('/api/members/logout')
  } catch (error) {
    // 가입 대기나 회원 세션이 이미 끝났으면 다시 로그아웃할 필요가 없다.
    if (error.status === 401 && error.code === UNAUTHORIZED) return null
    throw error
  }
}
