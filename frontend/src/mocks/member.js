import { ApiError } from '../api/client.js'
import { adminPasswordProblem } from '../utils/validation.js'

/*
 * 관리자 계정 영역(로그인·내 정보·비밀번호 바꾸기)의 가짜 데이터. src/api/member.js 가 서버 없이 돌 때(npm run dev:mock) 돌려준다.
 * 응답 모양: docs/api/member.md A-01. 첫 계정은 서버 예시 데이터(db/03_admin_sample.sql)와 같다.
 *
 * 처음 열면 첫 계정으로 로그인해 있는 것으로 본다(member.md 1.6 [가정]). 로그인·로그아웃·바꾼 비밀번호는
 * 이 탭의 sessionStorage 에 남는다 — 새로 고쳐도 그대로이고, 탭을 닫으면 처음으로 돌아간다.
 * 잠금(5번 틀리면 10분)은 흉내 내지 않는다. 그것은 서버 시험이 본다(member.md 1.7).
 */

/** 시험용 계정. 비밀번호는 가짜 데이터에만 있는 값이다 */
const ACCOUNTS = [
  { id: 1, loginId: 'admin', name: '개발 관리자', role: 'SUPER', password: 'dev-admin-1234', passwordChangeRequired: false },
  { id: 2, loginId: 'newadmin', name: '새 관리자', role: 'SUPER', password: 'Temp4Kx9Pq2M', passwordChangeRequired: true },
]

const STORAGE_KEY = 'ieum-mock-admin'

/** 로그인 화면 아래에 보일 시험용 계정(가짜 데이터일 때만) */
export function loginDemoMock() {
  return ACCOUNTS.map(({ loginId, password, passwordChangeRequired }) => ({
    loginId,
    password,
    note: passwordChangeRequired ? '임시 비밀번호 — 로그인하면 비밀번호를 바꾸는 화면으로 갑니다' : '바로 쓸 수 있는 계정',
  }))
}

// 저장해 둔 상태 { loginId: 로그인한 아이디(로그아웃이면 null), accounts: [바꾼 계정] }. 없거나 읽을 수 없으면 처음 상태
function loadState() {
  try {
    const saved = JSON.parse(sessionStorage.getItem(STORAGE_KEY))
    if (saved && Array.isArray(saved.accounts)) return saved
  } catch {
    // 읽을 수 없으면 처음 상태로 돈다
  }
  return { loginId: ACCOUNTS[0].loginId, accounts: ACCOUNTS }
}

// 상태를 이 탭에 남긴다. 남길 수 없으면(사생활 보호 창 등) 이번 화면에서만 맞는다
function saveState(state) {
  try {
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(state))
  } catch {
    // 남기지 못해도 화면은 돈다
  }
}

// 지금 로그인한 계정. 없으면 서버처럼 401 UNAUTHORIZED
function currentAccount(state) {
  const account = state.accounts.find((item) => item.loginId === state.loginId)
  if (!account) throw new ApiError(401, 'UNAUTHORIZED', '로그인이 필요합니다.')
  return account
}

/** POST /api/admin/login (폼 값 username·password). 서버처럼 아이디 앞뒤 빈칸은 지우고 찾는다 */
export function loginMock(username, password) {
  const state = loadState()
  const account = state.accounts.find((item) => item.loginId === username.trim())
  if (!account || account.password !== password) {
    throw new ApiError(401, 'LOGIN_FAILED', '아이디 또는 비밀번호가 맞지 않습니다. 5번 틀리면 10분 동안 로그인할 수 없습니다.')
  }
  saveState({ ...state, loginId: account.loginId })
  return null
}

/** POST /api/admin/logout — 로그인하지 않았어도 성공 */
export function logoutMock() {
  saveState({ ...loadState(), loginId: null })
  return null
}

/** GET /api/admin/me (AdminMe) */
export function meMock() {
  const { id, loginId, name, role, passwordChangeRequired } = currentAccount(loadState())
  return { id, loginId, name, role, passwordChangeRequired }
}

/** PUT /api/admin/me/password. 서버와 같은 순서로 본다: 새 비밀번호 규칙 → 지금 비밀번호 → 지금과 같음 */
export function changePasswordMock({ currentPassword, newPassword }) {
  const state = loadState()
  const account = currentAccount(state)
  const problem = adminPasswordProblem(newPassword, account.loginId)
  if (problem) throw invalidNewPassword(problem)
  if (account.password !== currentPassword) {
    throw new ApiError(
      400,
      'ADMIN_CURRENT_PASSWORD_MISMATCH',
      '지금 비밀번호가 맞지 않습니다. 로그인과 합쳐 5번 틀리면 10분 동안 로그인과 비밀번호 바꾸기를 할 수 없습니다.',
    )
  }
  if (newPassword === currentPassword) throw invalidNewPassword('지금 비밀번호와 다른 비밀번호를 입력해 주세요.')
  const accounts = state.accounts.map((item) =>
    item.loginId === account.loginId ? { ...item, password: newPassword, passwordChangeRequired: false } : item,
  )
  saveState({ ...state, accounts })
  return null
}

// 새 비밀번호가 규칙에 맞지 않을 때의 400 INVALID_INPUT(칸별 이유는 newPassword)
function invalidNewPassword(reason) {
  return new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', [{ field: 'newPassword', reason }])
}
