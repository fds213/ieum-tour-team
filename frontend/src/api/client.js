/*
 * 서버 API 호출의 공통 부분. 화면은 이 파일을 직접 쓰지 않고 src/api/<영역>.js 의 함수만 부른다
 * (관리자 틀 src/layouts/ 만 로그인 풀림 알림을 받으려고 쓴다).
 *
 * 파일을 받는 데 성공한 경우를 빼면 응답은 { success, data, error } 모양이다(서버 common/response/ApiResponse.java, docs/api/README.md).
 *   성공: { "success": true,  "data": { … },  "error": null }
 *   실패: { "success": false, "data": null,   "error": { "code": "…", "message": "…", "fieldErrors": [] } }
 * 여기서 이 모양을 풀어 성공이면 data 만 돌려주고, 실패면 ApiError 를 던진다.
 */

/** 서버에 닿지 못했을 때(서버가 꺼져 있음, 인터넷 끊김)의 오류 코드 */
export const NETWORK_ERROR = 'NETWORK_ERROR'
/** 서버가 공통 응답 모양이 아닌 것을 돌려줬을 때의 오류 코드 */
export const INVALID_RESPONSE = 'INVALID_RESPONSE'

/**
 * API 호출이 실패하면 던지는 오류. 화면은 이것 하나만 잡으면 된다.
 * - status: HTTP 상태 코드(404 등). 서버에 닿지 못했으면 0
 * - code: 서버의 오류 코드(PRODUCT_NOT_FOUND 등) 또는 NETWORK_ERROR·INVALID_RESPONSE
 * - message: 화면에 그대로 보여 줄 수 있는 문장
 * - fieldErrors: 입력값 검사에 실패한 칸 목록 [{ field, reason }] — 입력 칸 옆에 보인다
 */
export class ApiError extends Error {
  // 상태 코드·오류 코드·문장·칸별 오류를 담는다.
  constructor(status, code, message, fieldErrors = []) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.fieldErrors = fieldErrors
  }
}

// ── 가짜 데이터 ↔ 실제 서버 ──────────────────────────────────────

/**
 * 아직 서버에 없는 API 묶음. 가짜 데이터와 실제 서버는 영역이 아니라 이 묶음 단위로 바꾼다 —
 * 같은 영역에서도 서버에 먼저 생긴 API부터 실제 서버로 돌릴 수 있게.
 * 묶음 이름은 주소에서 /api/ 바로 다음 마디다(/api/terms → terms, /api/reservations/lookup → reservations).
 * 관리자 API는 admin/ 뒤 마디까지 붙인다(/api/admin/products → admin/products).
 * 같은 마디인데 서버에 생기는 때가 다르면 화면 공통 담당이 API 담당자와 정해 묶음을 나눈다. 나눈 묶음은 주소의 마디를 하나 더 붙여 부른다
 * (/api/admin/me/password → admin/me/password — /api/admin/me 의 내 정보와 따로 바꾼다).
 * 서버 API 담당자는 자기 묶음의 호출이 모두 준비되면 그 API PR에서 해당 줄을 지운다. 작성자가 아닌 화면 공통 담당 한 명이 승인한다.
 * 서로의 데이터를 쓰는 묶음은 담당자끼리 시점을 맞춰 함께 전환한다.
 * 가짜 데이터(src/mocks/)는 지우지 않는다 — 서버 없이 화면을 볼 때(npm run dev:mock) 쓴다.
 */
const MOCK_API_GROUPS = ['members', 'me']

/**
 * 이 API 묶음을 가짜 데이터로 돌릴지. group 은 묶음 이름이다(위 MOCK_API_GROUPS 의 설명).
 * `npm run dev:mock`(Vite 모드 mock)으로 켜면 모든 묶음이 가짜 데이터다. 그 밖에는 MOCK_API_GROUPS 에 있는 묶음만 가짜 데이터다.
 */
export function isMocked(group) {
  if (import.meta.env?.MODE === 'mock') return true
  return MOCK_API_GROUPS.includes(group)
}

/**
 * 실제 요청처럼 잠깐 기다렸다가 가짜 데이터를 돌려준다. makeData 는 데이터를 만드는 함수다 —
 * 오늘 날짜로 만드는 데이터가 있어 부를 때마다 새로 만든다. 만들다 던진 오류(ApiError)는 그대로 던진다.
 */
export async function mockResponse(makeData, delayMs = 200) {
  await new Promise((resolve) => setTimeout(resolve, delayMs))
  return structuredClone(makeData())
}

// ── 실제 서버 호출 ──────────────────────────────────────────────

/**
 * 서버를 부르고 공통 응답을 풀어 data 만 돌려준다.
 * 주소는 /api/… 로 쓴다. 개발 중에는 Vite 가 서버(8080)로 넘긴다(vite.config.js 의 proxy).
 */
async function request(path, { method = 'GET', body, form, headers = {}, file } = {}) {
  const sessionAtStart = adminSession // 보낼 때의 로그인 차례 — 늦게 온 옛 응답으로 화면을 옮기지 않게
  const sendHeaders = { Accept: file ? '*/*' : 'application/json', ...headers }
  let sendBody
  if (form !== undefined) {
    // 폼 값(username=…&password=…). 관리자 로그인이 이 모양으로 받는다(docs/api/member.md A-01 로그인)
    sendHeaders['Content-Type'] = 'application/x-www-form-urlencoded;charset=UTF-8'
    sendBody = new URLSearchParams(form).toString()
  } else if (typeof FormData !== 'undefined' && body instanceof FormData) {
    // A-13 사진 한 장을 보낸다. 파일을 구분할 경계 문자열과 Content-Type은 브라우저가 함께 붙인다.
    sendBody = body
  } else if (body !== undefined) {
    sendHeaders['Content-Type'] = 'application/json'
    sendBody = JSON.stringify(body)
  }
  if (method !== 'GET') sendHeaders['X-XSRF-TOKEN'] = await csrfToken()

  let response
  try {
    response = await fetch(path, { method, headers: sendHeaders, body: sendBody })
  } catch {
    throw new ApiError(0, NETWORK_ERROR, '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.')
  }

  // 파일 요청도 HTTP 오류는 아래에서 공통 JSON 응답으로 푼다.
  if (file && response.ok) {
    const contentType = response.headers.get('Content-Type')?.split(';', 1)[0].trim().toLowerCase()
    if (!contentType || contentType !== file.expectedType) {
      throw new ApiError(response.status, INVALID_RESPONSE, '선택한 형식의 파일을 받지 못했습니다.')
    }
    let blob
    try {
      blob = await response.blob()
    } catch {
      throw new ApiError(0, NETWORK_ERROR, '파일을 받지 못했습니다. 잠시 후 다시 시도해 주세요.')
    }
    if (blob.size === 0) throw new ApiError(response.status, INVALID_RESPONSE, '받은 파일이 비어 있습니다.')
    const filename = downloadName(response.headers.get('Content-Disposition')) || file.fallbackFilename
    return { blob, filename }
  }

  let result
  try {
    result = await response.json()
  } catch {
    // 서버가 꺼져 있으면 Vite 프록시가 JSON 이 아닌 500 을 돌려준다.
    throw new ApiError(
      response.status,
      INVALID_RESPONSE,
      '서버 응답을 읽을 수 없습니다. 서버가 켜져 있는지 확인해 주세요.',
    )
  }

  // 공통 응답 모양이 아니면 성공으로 보지 않는다
  if (result === null || typeof result !== 'object' || typeof result.success !== 'boolean') {
    throw new ApiError(response.status, INVALID_RESPONSE, '서버 응답을 읽을 수 없습니다.')
  }
  if (!result.success || !response.ok) {
    const error = result.error ?? {}
    const apiError = new ApiError(
      response.status,
      error.code ?? INVALID_RESPONSE,
      error.message ?? '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.',
      error.fieldErrors ?? [],
    )
    if (path.startsWith('/api/admin/') && sessionAtStart === adminSession) notifyAdminAuthError(apiError)
    throw apiError
  }
  return result.data
}

/** 기대한 MIME 타입(소문자, charset 제외)의 파일과 저장 이름을 받는다. 이름이 없으면 대체 이름을 쓴다. */
export function downloadFile(path, fallbackFilename, expectedType) {
  return request(path, { file: { fallbackFilename, expectedType } })
}

/** Content-Disposition에서 UTF-8 이름을 먼저 풀고 실패하면 일반 이름을 쓴다. */
function downloadName(disposition) {
  if (!disposition) return ''
  const encoded = disposition.match(/(?:^|;)\s*filename\*\s*=\s*UTF-8'[^']*'([^;\s"]+)/i)
  if (encoded) {
    try {
      return decodeURIComponent(encoded[1])
    } catch {
      // 퍼센트 인코딩이 깨졌으면 아래의 filename을 시도한다.
    }
  }
  const plain = disposition.match(/(?:^|;)\s*filename\s*=\s*(?:"([^"]*)"|([^;]+))/i)
  return (plain?.[1] ?? plain?.[2] ?? '').trim()
}

// ── 관리자 로그인이 풀렸을 때 ──────────────────────────────────

/** 로그인하지 않았거나 세션이 끝났을 때 관리자 API가 돌려주는 코드(401) */
export const UNAUTHORIZED = 'UNAUTHORIZED'
/** 임시 비밀번호를 바꾸기 전에 다른 관리자 API를 불렀을 때의 코드(403, docs/api/member.md 1.4) */
export const ADMIN_PASSWORD_CHANGE_REQUIRED = 'ADMIN_PASSWORD_CHANGE_REQUIRED'

/** 관리자 화면을 로그인·비밀번호 바꾸기 화면으로 옮겨야 하는 오류인지. 상태와 코드를 함께 본다 */
export function isAdminAuthError(error) {
  if (!(error instanceof ApiError)) return false
  return (
    (error.status === 401 && error.code === UNAUTHORIZED) ||
    (error.status === 403 && error.code === ADMIN_PASSWORD_CHANGE_REQUIRED)
  )
}

/**
 * 로그인 차례. 로그인·로그아웃·비밀번호 바꾸기 때 1씩 올린다(src/api/member.js). 그 앞에 보낸 요청이 늦게 401·403 으로
 * 돌아와도 알리지 않는다 — 다시 로그인한 뒤 옛 요청의 401 로 로그인 화면에 또 쫓겨나지 않게.
 */
let adminSession = 0
/** 관리자 세션이 바뀌면 지울 sessionStorage 값의 이름 앞부분. 결과를 모르는 입금 요청(A-32)을 여기에 보관한다 */
export const ADMIN_SESSION_PREFIX = 'ieum-admin-session:'

/**
 * 로그인 차례를 넘긴다. 이 앞에 보낸 관리자 API 의 401·403 은 화면을 옮기지 않는다.
 * 앞 관리자가 이 탭에 남긴 임시 값(ADMIN_SESSION_PREFIX 로 시작하는 것)도 지운다.
 */
export function startNewAdminSession() {
  adminSession += 1
  try {
    for (let i = sessionStorage.length - 1; i >= 0; i--) {
      const key = sessionStorage.key(i)
      if (key?.startsWith(ADMIN_SESSION_PREFIX)) sessionStorage.removeItem(key)
    }
  } catch {
    // 탭 저장소를 쓸 수 없어도 로그인은 계속한다.
  }
}

/** 관리자 API가 위 오류를 돌려줄 때 부를 함수들. 관리자 틀(src/layouts/adminAuth.js)이 화면을 옮기려고 등록한다 */
const adminAuthListeners = new Set()

/**
 * 관리자 API의 401 UNAUTHORIZED·403 ADMIN_PASSWORD_CHANGE_REQUIRED 를 받을 함수를 등록한다. 지우는 함수를 돌려준다.
 * 로그인 실패(401 LOGIN_FAILED)는 코드가 달라 부르지 않는다 — 로그인 화면이 문장으로 보인다(docs/api/member.md 1.6).
 */
export function onAdminAuthError(listener) {
  adminAuthListeners.add(listener)
  return () => adminAuthListeners.delete(listener)
}

// 등록한 함수에 알린다. 오류는 그대로 던지므로 화면의 불러오기는 멈춘다
function notifyAdminAuthError(error) {
  if (!isAdminAuthError(error)) return
  adminAuthListeners.forEach((listener) => listener(error))
}

/**
 * CSRF 토큰. 서버가 준 XSRF-TOKEN 쿠키 값을 GET 이 아닌 요청의 X-XSRF-TOKEN 머리글로 보낸다(서버 SecurityConfig).
 * 쿠키는 서버가 API 요청마다 붙여 준다(올린 그림 /files/… 에는 붙이지 않는다). 아직 받은 적이 없으면 GET /api/ping 을 한 번 불러 받는다.
 */
async function csrfToken() {
  let token = readCookie('XSRF-TOKEN')
  if (!token) {
    await fetch('/api/ping').catch(() => {})
    token = readCookie('XSRF-TOKEN')
  }
  // 토큰 없이 보내면 서버가 403 으로 막는다 — 보내기 전에 멈춘다(대개 서버에 닿지 못한 경우다)
  if (!token) throw new ApiError(0, NETWORK_ERROR, '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.')
  return token
}

/** 브라우저 쿠키에서 한 값을 꺼낸다. 없거나 읽을 수 없으면 null */
function readCookie(name) {
  const row = document.cookie.split('; ').find((item) => item.startsWith(`${name}=`))
  if (!row) return null
  try {
    return decodeURIComponent(row.slice(name.length + 1))
  } catch {
    return null
  }
}

/**
 * 요청 방식별로 부르는 함수. body 는 FormData 면 그대로, 다른 객체는 JSON 으로 바꿔 보낸다.
 * get·post 의 마지막 값 options 로 요청 머리글을 더할 수 있다: { headers: { 'X-Reservation-Token': … } }
 * (비회원 예약의 조회 확인 — docs/api/reservation.md 1.2)
 * postForm 은 JSON 대신 폼 값으로 보낸다: postForm('/api/admin/login', { username, password })
 */
export const api = {
  get: (path, options = {}) => request(path, { headers: options.headers }),
  post: (path, body, options = {}) => request(path, { method: 'POST', body, headers: options.headers }),
  postForm: (path, form) => request(path, { method: 'POST', form }),
  put: (path, body) => request(path, { method: 'PUT', body }),
  patch: (path, body) => request(path, { method: 'PATCH', body }),
  delete: (path) => request(path, { method: 'DELETE' }),
}

/**
 * 조건 객체를 주소 뒤 값으로 바꾼다. 규칙: docs/api/README.md 「검색 조건」
 * - 비운 조건(undefined·null·빈 글·빈 목록)은 보내지 않는다. 서버는 받지 않은 조건을 "조건 없음"으로 본다.
 * - 여러 값은 같은 이름을 여러 번 보낸다: status=DRAFT&status=STOPPED
 *
 * toQueryString({ q: '제주', page: 0, status: ['DRAFT', 'STOPPED'] }) → "?q=%EC%A0%9C%EC%A3%BC&page=0&status=DRAFT&status=STOPPED"
 */
export function toQueryString(params) {
  const search = new URLSearchParams()
  for (const [name, value] of Object.entries(params)) {
    if (value === undefined || value === null || value === '') continue
    if (Array.isArray(value)) {
      value.forEach((item) => search.append(name, String(item)))
    } else {
      search.append(name, String(value))
    }
  }
  const text = search.toString()
  return text ? `?${text}` : ''
}
