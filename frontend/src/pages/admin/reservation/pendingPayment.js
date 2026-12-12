/*
 * A-32 입금은 서버에 저장돼도 답이 오지 않을 수 있다. 같은 번호와 내용으로 다시 보내야 두 번 등록되지 않는다.
 * 그래서 보내기 전에 두 가지를 남기고, 결과를 알면 지운다.
 * - 이 탭(sessionStorage): 다시 보낼 요청 전체. 입금자 이름이 있어 탭을 닫거나 관리자 세션이 바뀌면 사라진다.
 * - 이 브라우저(localStorage): 결과를 모르는 요청 번호만. 새 탭이나 다시 로그인한 화면처럼 요청 내용이 없는 곳에서도
 *   기록을 대조하기 전에는 새 등록을 열지 않으려고 남긴다.
 */
import { ADMIN_SESSION_PREFIX } from '../../../api/client.js'
import { isDate } from '../../../utils/dates.js'

export const PAYMENT_TYPES = ['DEPOSIT', 'BALANCE', 'FULL']
const PREFIX = ADMIN_SESSION_PREFIX + 'payment:'
const UNCONFIRMED = 'ieum-unconfirmed-payment:'
const UUID = /^[\da-f]{8}-[\da-f]{4}-4[\da-f]{3}-[89ab][\da-f]{3}-[\da-f]{12}$/i

/** 일반 HTTP에서도 난수 16바이트에 버전과 변형 비트를 넣어 UUID v4를 만든다. */
export function paymentRequestId() {
  if (crypto.randomUUID) return crypto.randomUUID()
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = (bytes[6] & 15) | 64
  bytes[8] = (bytes[8] & 63) | 128
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
  return [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join('-')
}

/** 쉼표로 천 단위를 구분해도 정확하게 읽을 수 있는 양의 정수만 받는다. */
export function paymentAmount(value = '') {
  const input = value.trim()
  const amount = Number(input.replaceAll(',', ''))
  return /^(\d+|\d{1,3}(,\d{3})+)$/.test(input) && Number.isSafeInteger(amount) && amount > 0 ? amount : null
}

/** 실제 있는 날짜와 시각인지 확인하고 컴퓨터의 시간대와 관계없이 한국 시각으로 보낸다. */
export function paymentTime(value = '') {
  return isDate(value.slice(0, 10)) && /^T([01]\d|2[0-3]):[0-5]\d$/.test(value.slice(10)) ? value + ':00+09:00' : null
}

/** 보낼 때만 저장한다. 저장소가 막혀 있으면 화면 상태로만 재전송한다. */
export function savePendingPayment(id, adminId, request) {
  try {
    sessionStorage.setItem(PREFIX + id, JSON.stringify({ adminId, request }))
  } catch { /* 탭 저장소를 쓸 수 없다. */ }
  try { localStorage.setItem(UNCONFIRMED + id, request.requestId) } catch { /* 브라우저 저장소를 쓸 수 없다. */ }
}

/** 이 예약에 결과를 모르는 등록이 있으면 그 요청 번호. 없으면 null, 저장소를 쓸 수 없으면 undefined */
export function unconfirmedPayment(id) {
  try { return localStorage.getItem(UNCONFIRMED + id) } catch { return undefined }
}

/** 지금 관리자가 보낸 온전한 요청의 다섯 칸만 돌려준다. */
export function readPendingPayment(id, adminId) {
  try {
    const raw = sessionStorage.getItem(PREFIX + id)
    if (raw === null) return null
    const saved = JSON.parse(raw)
    const { paymentType, amount, depositorName, paidAt, requestId } = saved.request
    if (saved.adminId === adminId && Number.isSafeInteger(adminId) && PAYMENT_TYPES.includes(paymentType)
      && Number.isSafeInteger(amount) && amount > 0 && typeof depositorName === 'string' && depositorName.trim()
      && typeof paidAt === 'string' && paymentTime(paidAt.slice(0, 16)) === paidAt
      && typeof requestId === 'string' && UUID.test(requestId)) {
      return { paymentType, amount, depositorName, paidAt, requestId }
    }
  } catch { /* 저장소를 읽을 수 없거나 값이 깨졌다. */ }
  try { sessionStorage.removeItem(PREFIX + id) } catch { /* 탭 저장소를 쓸 수 없다. */ }
  return null
}

/** 늦게 돌아온 응답이 다음 입금 요청을 지우지 않도록 번호를 견준다. */
export function clearPendingPayment(id, requestId) {
  try {
    const key = PREFIX + id
    if (JSON.parse(sessionStorage.getItem(key))?.request?.requestId === requestId) sessionStorage.removeItem(key)
  } catch { /* 탭 저장소를 쓸 수 없다. */ }
  try {
    if (localStorage.getItem(UNCONFIRMED + id) === requestId) localStorage.removeItem(UNCONFIRMED + id)
  } catch { /* 브라우저 저장소를 쓸 수 없다. */ }
}
