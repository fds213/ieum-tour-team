/*
 * 서버 API 호출의 공통 부분. 화면은 이 파일을 직접 쓰지 않고 src/api/<영역>.js 의 함수만 부른다.
 *
 * 서버의 모든 응답은 { success, data, error } 모양이다(서버 common/response/ApiResponse.java, docs/api/README.md).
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
 * 아직 서버 API가 없는 영역. 이름은 src/api/<영역>.js 의 영역 이름이다(product·reservation·member·content).
 * 영역의 다른 API는 서버에 있고 하나만 없으면 그 API 이름을 따로 적는다(예: main).
 * 서버 API보다 화면을 먼저 만들면 그 영역을 여기에 더하고, 서버 API가 생기면 지운다.
 * 가짜 데이터(src/mocks/)는 지우지 않는다 — 서버 없이 화면을 볼 때(npm run dev:mock) 쓴다.
 * - content: 사이트 설정·약관·공지·FAQ·회사 연혁(docs/api/content.md) — 서버 API가 아직 없다.
 * - main: 메인(C-01) 묶음 GET /api/main(docs/api/product.md) — 상품 영역의 다른 API는 있고 이것만 없다.
 * - reservation: 신청서용 출발건·예약 신청·조회 확인·예약 상세·취소 요청(docs/api/reservation.md) — 서버 API가 아직 없다.
 */
const MOCK_DOMAINS = ['content', 'main', 'reservation']

/**
 * 이 영역을 가짜 데이터로 돌릴지. `npm run dev:mock`(Vite 모드 mock)으로 켜면 모든 영역이 가짜 데이터다.
 * 그 밖에는 MOCK_DOMAINS 에 있는 영역만 가짜 데이터다.
 */
export function isMocked(domain) {
  if (import.meta.env.MODE === 'mock') return true
  return MOCK_DOMAINS.includes(domain)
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
async function request(path, { method = 'GET', body, headers = {} } = {}) {
  const sendHeaders = { Accept: 'application/json', ...headers }
  if (body !== undefined) sendHeaders['Content-Type'] = 'application/json'
  if (method !== 'GET') sendHeaders['X-XSRF-TOKEN'] = await csrfToken()

  let response
  try {
    response = await fetch(path, {
      method,
      headers: sendHeaders,
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    throw new ApiError(0, NETWORK_ERROR, '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.')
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
    throw new ApiError(
      response.status,
      error.code ?? INVALID_RESPONSE,
      error.message ?? '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.',
      error.fieldErrors ?? [],
    )
  }
  return result.data
}

/**
 * CSRF 토큰. 서버가 준 XSRF-TOKEN 쿠키 값을 GET 이 아닌 요청의 X-XSRF-TOKEN 머리글로 보낸다(서버 SecurityConfig).
 * 쿠키는 서버가 아무 요청에나 붙여 준다. 아직 받은 적이 없으면 GET /api/ping 을 한 번 불러 받는다.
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
 * 요청 방식별로 부르는 함수. body 는 객체를 넘기면 JSON 으로 바꿔 보낸다.
 * get·post 의 마지막 값 options 로 요청 머리글을 더할 수 있다: { headers: { 'X-Reservation-Token': … } }
 * (비회원 예약의 조회 확인 — docs/api/reservation.md 1.2)
 */
export const api = {
  get: (path, options = {}) => request(path, { headers: options.headers }),
  post: (path, body, options = {}) => request(path, { method: 'POST', body, headers: options.headers }),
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
