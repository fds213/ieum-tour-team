import { ApiError } from '../api/client.js'
import { addDays, addMonths, koreaIso, koreaToday } from '../utils/dates.js'
import { adminLoginIdProblem, adminNameProblem, adminPasswordProblem, stripLikeServer } from '../utils/validation.js'
import { adminDeparturesMock, adminProductListMock } from './product.js'

/*
 * 관리자 계정과 대시보드의 가짜 데이터. src/api/member.js 가 서버 없이 돌 때(npm run dev:mock) 돌려준다.
 * 응답 모양: docs/api/member.md A-01·A-02·A-47. 첫 계정은 서버 예시 데이터(db/03_admin_sample.sql)와 같다.
 *
 * 처음 열면 첫 계정으로 로그인해 있는 것으로 본다(member.md 1.6 [가정]). 로그인·로그아웃·바꾼 비밀번호와 계정 관리(A-47)로
 * 바꾼 계정은 이 탭의 sessionStorage 에 남는다 — 새로 고쳐도 그대로이고, 탭을 닫으면 처음으로 돌아간다.
 * 로그인과 계정 관리가 같은 계정 목록을 쓴다: 초기화한 계정은 새 임시 비밀번호로 로그인되고, 사용 중지·잠긴 계정은 로그인되지 않는다.
 * 틀린 횟수로 잠그는 것(5번 틀리면 10분)과 다른 세션 끊기·동시 요청(409 ADMIN_USER_BUSY·ADMIN_USER_LAST_ACTIVE)은
 * 흉내 내지 않는다. 그것은 서버 시험이 본다(member.md 1.7).
 */

/** 잠긴 예시 계정이 처음 열 때부터 잠겨 있을 시간(member.md 1.3 의 10분) */
const LOCK_MS = 10 * 60 * 1000

/**
 * 처음 계정 목록. 비밀번호는 가짜 데이터에만 있는 값이다. demo 가 참인 계정은 로그인 화면 아래에 처음 비밀번호로 보인다.
 * lockedUntil 은 처음 상태를 만들 때 정한다(firstAccounts).
 */
const ACCOUNTS = [
  {
    id: 1,
    loginId: 'admin',
    name: '개발 관리자',
    role: 'SUPER',
    status: 'ACTIVE',
    password: 'dev-admin-1234',
    passwordChangeRequired: false,
    lastLoginAt: '2026-12-04T09:01:00+09:00',
    createdAt: '2026-12-01T10:00:00+09:00',
    demo: true,
  },
  {
    id: 2,
    loginId: 'newadmin',
    name: '새 관리자',
    role: 'SUPER',
    status: 'ACTIVE',
    password: 'Temp4Kx9Pq2M',
    passwordChangeRequired: true,
    lastLoginAt: null,
    createdAt: '2026-12-03T11:20:00+09:00',
    demo: true,
  },
  {
    id: 3,
    loginId: 'locked',
    name: '잠긴 관리자',
    role: 'SUPER',
    status: 'ACTIVE',
    password: 'locked-admin-1234',
    passwordChangeRequired: false,
    lastLoginAt: '2026-12-02T18:30:00+09:00',
    createdAt: '2026-12-01T10:05:00+09:00',
  },
  {
    id: 4,
    loginId: 'former',
    name: '그만둔 관리자',
    role: 'SUPER',
    status: 'DISABLED',
    password: 'former-admin-1234',
    passwordChangeRequired: false,
    lastLoginAt: '2026-11-28T17:45:00+09:00',
    createdAt: '2026-11-20T09:00:00+09:00',
  },
]

/** 저장 칸 이름. 계정에 칸이 늘어 이름을 바꿨다 — 칸이 모자란 옛 상태를 읽지 않게 */
const STORAGE_KEY = 'ieum-mock-admin-v2'

/** 임시 비밀번호에 쓰는 글자: 영문 대소문자·숫자에서 헷갈리는 0·O·1·l·I 를 넣지 않고(member.md 1.4) */
const TEMPORARY_PASSWORD_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'

/**
 * 로그인 화면 아래에 보일 시험용 계정(가짜 데이터일 때만). 처음 비밀번호를 보인다 — 계정 관리로 만든 임시 비밀번호는
 * 그 대화상자에서 한 번만 보이고 여기에 다시 나오지 않는다(member.md 1.4)
 */
export function loginDemoMock() {
  const now = loadState().accounts
  // 처음 비밀번호로 아직 로그인되는 계정만(초기화·비밀번호 바꾸기·사용 중지를 하면 빠진다)
  const usable = (account) =>
    now.some((item) => item.id === account.id && item.password === account.password && item.status === 'ACTIVE' && !isLocked(item))
  return ACCOUNTS.filter((account) => account.demo && usable(account)).map(({ loginId, password, passwordChangeRequired }) => ({
      loginId,
      password,
    note: passwordChangeRequired ? '임시 비밀번호 — 로그인하면 비밀번호를 바꾸는 화면으로 갑니다' : '바로 쓸 수 있는 계정',
  }))
}

// 처음 계정 목록. 잠긴 예시 계정은 지금부터 10분 동안 잠근다
function firstAccounts() {
  const lockedUntil = koreaIso(Date.now() + LOCK_MS)
  return ACCOUNTS.map((account) => ({ ...account, lockedUntil: account.loginId === 'locked' ? lockedUntil : null }))
}

// 저장해 둔 상태 { loginId: 로그인한 아이디(로그아웃이면 null), accounts: [계정] }. 없거나 읽을 수 없으면 처음 상태
function loadState() {
  try {
    const saved = JSON.parse(sessionStorage.getItem(STORAGE_KEY))
    if (saved && Array.isArray(saved.accounts)) return saved
  } catch {
    // 읽을 수 없으면 처음 상태로 돈다
  }
  const state = { loginId: ACCOUNTS[0].loginId, accounts: firstAccounts() }
  saveState(state) // 잠긴 계정의 풀리는 시각이 부를 때마다 밀리지 않게 처음 상태를 남긴다
  return state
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

// 대시보드·계정 관리를 쓸 수 있는 지금 계정. 임시 비밀번호를 아직 바꾸지 않았으면 서버처럼 403(member.md 1.4)
function managerAccount(state) {
  const account = currentAccount(state)
  if (account.passwordChangeRequired) {
    throw new ApiError(403, 'ADMIN_PASSWORD_CHANGE_REQUIRED', '임시 비밀번호를 바꾼 뒤에 쓸 수 있습니다.')
  }
  return account
}

// 아직 잠겨 있는지. 풀리는 시각이 지났으면 잠기지 않은 것이다
function isLocked(account) {
  return account.lockedUntil !== null && Date.parse(account.lockedUntil) > Date.now()
}

/**
 * POST /api/admin/login (폼 값 username·password). 서버처럼 아이디 앞뒤 빈칸은 지우고 찾는다.
 * 틀린 비밀번호·없는 아이디·사용 중지·잠김은 서버처럼 같은 문장이다(member.md 1.3)
 */
export function loginMock(username, password) {
  const state = loadState()
  const account = state.accounts.find((item) => item.loginId === username.trim())
  if (!account || account.password !== password || account.status !== 'ACTIVE' || isLocked(account)) {
    throw new ApiError(401, 'LOGIN_FAILED', '아이디 또는 비밀번호가 맞지 않습니다. 5번 틀리면 10분 동안 로그인할 수 없습니다.')
  }
  const accounts = state.accounts.map((item) =>
    item.id === account.id ? { ...item, lastLoginAt: koreaIso(), lockedUntil: null } : item,
  )
  saveState({ loginId: account.loginId, accounts })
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
  if (problem) throw invalidInput('newPassword', problem)
  if (account.password !== currentPassword) {
    throw new ApiError(
      400,
      'ADMIN_CURRENT_PASSWORD_MISMATCH',
      '지금 비밀번호가 맞지 않습니다. 로그인과 합쳐 5번 틀리면 10분 동안 로그인과 비밀번호 바꾸기를 할 수 없습니다.',
    )
  }
  if (newPassword === currentPassword) throw invalidInput('newPassword', '지금 비밀번호와 다른 비밀번호를 입력해 주세요.')
  saveState({ ...state, accounts: replaceAccount(state, account.id, { password: newPassword, passwordChangeRequired: false }) })
  return null
}

/** 가짜 관리자 목록의 모든 쪽을 한 시각 기준으로 읽는다. */
function allRows(list, now) {
  const { content, page } = list({ size: 100 }, now)
  for (let i = 1; i < page.totalPages; i++) content.push(...list({ size: 100, page: i }, now).content)
  return content
}

/** 오늘부터 30일 뒤까지 걸치는 달을 모두 보고 출발일·번호 순 첫 10건을 고른다. */
function upcomingDepartures(today, now) {
  const end = addDays(today, 30)
  const months = []
  for (let month = today.slice(0, 7); month <= end.slice(0, 7); month = addMonths(month, 1)) months.push(month)
  return allRows(adminProductListMock, now)
    .flatMap(({ id }) => months.flatMap((month) => adminDeparturesMock({ productId: id, month }, now)))
    .filter((d) => d.departureDate >= today && d.departureDate <= end && !['CANCELLED', 'DEPARTED'].includes(d.status))
    .sort((a, b) => a.departureDate.localeCompare(b.departureDate) || a.id - b.id)
    .slice(0, 10)
    .map(({ id, productName, departureDate, status, reservedPax, minPax, maxPax }) =>
      ({ id, productName, departureDate, status, reservedPax, minPax, maxPax }))
}

/** A-02. A-30과 같은 예약을 세고 목록에 없는 기한과 취소 요청 시각은 상세에서 읽는다. */
export function adminDashboardMock(list, detail, now = new Date()) {
  managerAccount(loadState())
  const asOf = koreaIso(now)
  const today = koreaToday(now)
  const rows = allRows(list, now)
  const requested = rows.filter((r) => r.status === 'REQUESTED').reverse() // A-30은 신청 시각·번호 내림차순
  const cancellations = rows.filter((r) => r.status === 'CANCEL_REQUESTED')
  const cancelRequestedTimes = cancellations.map(({ id }) =>
    detail(id, now).statusHistory.find((h) => h.toValue === 'CANCEL_REQUESTED')?.createdAt)
  const active = rows.filter((r) => ['REQUESTED', 'CONFIRMED'].includes(r.status)).map(({ id }) => detail(id, now))
  return {
    asOf, requestedCount: requested.length, oldestRequestedAt: requested[0]?.requestedAt ?? null,
    todayCount: rows.filter((r) => r.requestedAt.startsWith(today)).length,
    overdueDepositCount: active.filter((r) => r.paymentStatus === 'UNPAID'
      && Date.parse(r.depositDueAt) < Date.parse(asOf)).length,
    balanceDueSoonCount: active.filter((r) => r.paymentStatus === 'DEPOSIT_PAID'
      && (r.balanceDueAt ?? r.depositDueAt).slice(0, 10) <= addDays(today, 7)).length,
    cancelRequestedCount: cancellations.length, oldestCancelRequestedAt: cancelRequestedTimes.sort()[0] ?? null,
    refundPendingCount: rows.filter((r) => r.paymentStatus === 'REFUND_PENDING').length,
    requests: requested.slice(0, 10).map(({ id, reservationNo, requestedAt, productName, departureDate,
      bookerName, paxAdult, paxChild, paxInfant, paymentStatus }) =>
      ({ id, reservationNo, requestedAt, productName, departureDate, bookerName, paxAdult, paxChild, paxInfant, paymentStatus })),
    departures: upcomingDepartures(today, now),
  }
}

/** GET /api/admin/admin-users (AdminUserListItem[]) — 처음 만든 순서 */
export function adminUsersMock() {
  const state = loadState()
  managerAccount(state)
  return [...state.accounts]
    .sort((a, b) => a.id - b.id)
    .map(({ id, loginId, name, role, status, lockedUntil, passwordChangeRequired, lastLoginAt, createdAt }) => ({
      id,
      loginId,
      name,
      role,
      status,
      lockedUntil: isLocked({ lockedUntil }) ? lockedUntil : null,
      passwordChangeRequired,
      lastLoginAt,
      createdAt,
    }))
}

/** POST /api/admin/admin-users (AdminUserTemporaryPassword). 서버처럼 앞뒤 빈칸을 지운 값으로 규칙을 본다 */
export function createAdminUserMock({ loginId, name }) {
  const state = loadState()
  managerAccount(state)
  const cleanLoginId = stripLikeServer(loginId ?? '')
  const cleanName = stripLikeServer(name ?? '')
  const fieldErrors = [
    ['loginId', adminLoginIdProblem(cleanLoginId)],
    ['name', adminNameProblem(cleanName)],
  ]
    .filter(([, reason]) => reason)
    .map(([field, reason]) => ({ field, reason }))
  if (fieldErrors.length > 0) throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', fieldErrors)
  if (state.accounts.some((item) => item.loginId === cleanLoginId)) {
    throw new ApiError(
      409,
      'ADMIN_USER_LOGIN_ID_DUPLICATE',
      '이미 있는 아이디입니다. 사용 중지된 계정의 아이디도 다시 쓸 수 없습니다.',
    )
  }
  const temporaryPassword = makeTemporaryPassword()
  const account = {
    id: Math.max(...state.accounts.map((item) => item.id)) + 1,
    loginId: cleanLoginId,
    name: cleanName,
    role: 'SUPER',
    status: 'ACTIVE',
    password: temporaryPassword,
    passwordChangeRequired: true,
    lockedUntil: null,
    lastLoginAt: null,
    createdAt: koreaIso(),
  }
  saveState({ ...state, accounts: [...state.accounts, account] })
  return { id: account.id, loginId: account.loginId, temporaryPassword }
}

/** POST /api/admin/admin-users/{id}/password-reset (AdminUserTemporaryPassword). 잠금도 푼다 */
export function resetAdminUserPasswordMock(id) {
  const state = loadState()
  const target = otherAccount(state, id)
  const temporaryPassword = makeTemporaryPassword()
  saveState({
    ...state,
    accounts: replaceAccount(state, target.id, { password: temporaryPassword, passwordChangeRequired: true, lockedUntil: null }),
  })
  return { id: target.id, loginId: target.loginId, temporaryPassword }
}

/** PATCH /api/admin/admin-users/{id}/status (본문 { status }). 이미 그 상태면 그대로 성공 */
export function changeAdminUserStatusMock(id, status) {
  const state = loadState()
  managerAccount(state) // 서버처럼 세션 검사(401·403)가 입력 검사보다 먼저다
  if (status !== 'ACTIVE' && status !== 'DISABLED') {
    throw invalidInput('status', '상태는 ACTIVE·DISABLED 가운데 하나입니다.')
  }
  const target = otherAccount(state, id)
  saveState({ ...state, accounts: replaceAccount(state, target.id, { status }) })
  return null
}

// 계정 관리로 바꿀 계정. 없으면 404, 자기 계정이면 409(서버처럼)
function otherAccount(state, id) {
  const me = managerAccount(state)
  const target = state.accounts.find((item) => item.id === id)
  if (!target) throw new ApiError(404, 'ADMIN_USER_NOT_FOUND', '관리자 계정을 찾을 수 없습니다. 목록을 다시 불러와 주세요.')
  if (target.id === me.id) {
    throw new ApiError(
      409,
      'ADMIN_USER_SELF_CHANGE',
      '자기 계정은 여기서 바꿀 수 없습니다. 자기 비밀번호는 「비밀번호 바꾸기」로 바꿔 주세요.',
    )
  }
  return target
}

// 계정 하나의 칸을 바꾼 새 목록
function replaceAccount(state, id, changes) {
  return state.accounts.map((item) => (item.id === id ? { ...item, ...changes } : item))
}

// 임시 비밀번호 12자(member.md 1.4). 가짜 데이터라도 암호용 난수로 만든다
function makeTemporaryPassword() {
  const values = crypto.getRandomValues(new Uint32Array(12))
  return Array.from(values, (value) => TEMPORARY_PASSWORD_CHARS[value % TEMPORARY_PASSWORD_CHARS.length]).join('')
}

// 입력값이 규칙에 맞지 않을 때의 400 INVALID_INPUT(칸 하나)
function invalidInput(field, reason) {
  return new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', [{ field, reason }])
}

// C-20·C-21·C-25·C-23·C-13 시험용. 가짜 계정은 메모리에만 두고 새로고침하면 지운다.
const registered = new Set()
const localAccounts = new Map()
let pending
let signedIn = null
let sequence = 0

/** 가입한 제공자면 로그인하고 처음이면 10분짜리 양식을 만든다. */
export function memberLoginMock(provider) {
  signedIn = registered.has(provider) ? provider : null
  pending = signedIn ? null : { provider, signupId: String(++sequence), expires: Date.now() + 600000 }
  return signedIn ? '/login/complete' : '/signup/social'
}

/** 다른 제공자를 고르거나 기한이 지난 양식은 쓸 수 없다. */
export function signupPendingMock() {
  if (!pending || Date.now() >= pending.expires) {
    throw new ApiError(409, 'MEMBER_SIGNUP_EXPIRED', '다시 로그인해 주세요.')
  }
  return { provider: pending.provider, signupId: pending.signupId }
}

/** 소셜 제공자와 자체 계정에 가입한 순서대로 1번부터 번호를 준다. */
function memberId(provider) {
  return [...registered].indexOf(provider) + 1
}

/** 가입과 로그인을 구분한다. */
export function signupMock(signupId) {
  const { provider, signupId: expected } = signupPendingMock()
  if (signupId !== expected) throw new ApiError(409, 'MEMBER_SIGNUP_EXPIRED', '다시 로그인해 주세요.')
  registered.add(provider)
  pending = null
  return { id: memberId(provider), provider }
}

/** 시험용 자체 계정을 만든다. 흔한 비밀번호와 로그인 잠금은 서버에서 시험한다. */
export function signupLocalMock({ email, password, name, phone }) {
  const address = email.trim()
  if (address.length > 254 || !/^[!-~]+$/.test(address) || !/^[^@.]+(?:\.[^@.]+)*@[^@.]+(?:\.[^@.]+)+$/.test(address)) {
    throw invalidInput('email', '이메일 주소를 확인해 주세요.')
  }
  const key = address.toLowerCase()
  if (localAccounts.has(key)) throw new ApiError(409, 'MEMBER_ALREADY_REGISTERED', '이미 가입한 이메일입니다.')
  registered.add(key)
  localAccounts.set(key, { name, password, phone })
  return { id: memberId(key) }
}

/** 가입 대기를 지우고 같은 탭에서 가입한 시험용 계정으로 로그인한다. */
export function loginLocalMock({ email, password }) {
  const key = email.trim().toLowerCase()
  if (!localAccounts.has(key) || localAccounts.get(key).password !== password) {
    throw new ApiError(401, 'LOGIN_FAILED', '이메일 또는 비밀번호가 맞지 않습니다. 5번 틀리면 10분 동안 로그인할 수 없습니다.')
  }
  pending = null
  signedIn = key
  return null
}

/** 자체 계정의 가입 번호와 일치할 때만 변경하고 결과는 구분하지 않는다. */
export function resetLocalPasswordMock({ email, phone, newPassword }) {
  const key = email.trim().toLowerCase()
  const account = localAccounts.get(key)
  if (account && phone && account.phone === phone) {
    account.password = newPassword
    if (signedIn === key) signedIn = null
  }
  return null
}

/** 예시 회원은 이름이 같아도 가입할 때 받은 회원 번호로 구분한다. */
export function memberMeMock() {
  if (!signedIn) throw new ApiError(401, 'UNAUTHORIZED', '로그인이 필요합니다.')
  return { name: localAccounts.get(signedIn)?.name ?? '예시 회원', accountKey: String(memberId(signedIn)) }
}

/** 가입 대기와 로그인을 끝낸다. */
export function memberLogoutMock() {
  pending = null
  signedIn = null
  return null
}

/** C-23 체험용 예시. 자체 계정에는 소셜 계정의 예시 예약을 보여 주지 않는다. */
export function memberReservationsMock(page) {
  memberMeMock()
  const item = {
    reservationNo: signedIn === 'KAKAO' ? 'IE-261201-ABC234' : 'IE-261201-DEF567',
    productName: '제부도 바닷길과 서해 낙조 1박 2일', departureDate: '2026-12-20', requestedAt: '2026-12-01T10:30:00+09:00',
    status: 'CONFIRMED', paymentStatus: 'PAID', totalAmount: 89000,
  }
  const count = signedIn === 'NAVER' || localAccounts.has(signedIn) ? 0 : 1
  return {
    content: count && page === 0 ? [item] : [],
    page: { number: page, size: 20, totalElements: count, totalPages: count },
  }
}

/** 예시 목록에 있는 예약만 상세로 연다. */
export function memberReservationMock(number) {
  const [item] = memberReservationsMock(0).content
  if (!item || item.reservationNo !== number) {
    throw new ApiError(403, 'RESERVATION_ACCESS_DENIED', '예약을 확인할 수 없습니다.')
  }
  const { productName, departureDate, ...summary } = item
  return {
    ...summary, cancelable: true, confirmedAt: item.requestedAt, paymentPlan: 'FULL', paidAmount: item.totalAmount,
    payments: [{ paymentType: 'FULL', amount: item.totalAmount, paidAt: item.requestedAt }],
    departure: { id: 1, productId: 1, productName, nights: 1, days: 2, departureDate, returnDate: '2026-12-21' },
    paxAdult: 1, paxChild: 0, paxInfant: 0, bookerName: '예시 회원',
    bookerPhone: '010-****-0000', bookerEmail: 'ex***@example.com',
    travelers: [{ name: '예시 회원', ageType: 'ADULT', birthDate: '1990-01-01', gender: 'FEMALE', price: item.totalAmount }],
  }
}
