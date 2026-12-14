/*
 * A-32 입금은 서버에 저장돼도 답이 오지 않을 수 있다. 같은 번호와 내용으로 다시 보내야 두 번 등록되지 않는다.
 * 보내기 전에 두 가지를 남긴다. 번호가 충돌하면 보낸 내용만 지우고 대조할 때까지 표식을 남긴다.
 * - 이 탭(sessionStorage): 다시 보낼 요청 전체. 입금자 이름이 있어 탭을 닫거나 관리자 세션이 바뀌면 사라진다.
 * - 이 브라우저(localStorage): 대조가 필요한 요청 번호와 충돌 여부, 예약별 마지막 처리 번호만.
 */
import { ADMIN_SESSION_PREFIX } from '../../../api/client.js'
import { isDate } from '../../../utils/dates.js'

export const PAYMENT_TYPES = ['DEPOSIT', 'BALANCE', 'FULL']
const PREFIX = ADMIN_SESSION_PREFIX + 'payment:'
const UNCONFIRMED = 'ieum-unconfirmed-payment:'
const LAST = 'ieum-last-payment:'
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

/** 등록과 대조가 같은 예약의 표식을 동시에 바꾸지 않도록 한다. 다른 탭이 처리 중이면 기다렸다 보내지 않는다. */
export function withPaymentLock(id, action) {
  return navigator.locks.request(UNCONFIRMED + id, { ifAvailable: true }, async (lock) => {
    if (!lock) return false
    await action()
    return true
  })
}

/** 예약 잠금 안에서 두 값을 다시 읽어 확인한다. 재전송 실패 때는 원래 보관값을 지우지 않는다. */
export function savePendingPayment(id, adminId, request) {
  const previous = unconfirmedPayment(id)
  if (previous !== null && previous !== request.requestId) return false
  try {
    const value = JSON.stringify({ adminId, request })
    sessionStorage.setItem(PREFIX + id, value)
    if (sessionStorage.getItem(PREFIX + id) === value) {
      localStorage.setItem(UNCONFIRMED + id, request.requestId)
      if (unconfirmedPayment(id) === request.requestId) return true
    }
  } catch { /* 읽기나 쓰기가 막히면 보내지 않는다. */ }
  if (previous === null) clearPendingPayment(id, request.requestId)
  return false
}

/** 마지막으로 처리한 번호. 다른 탭이 등록을 끝내고 대조 표식까지 지워도 남는다. */
export function lastPayment(id) {
  try { return localStorage.getItem(LAST + id) } catch { return undefined }
}

/** 대조 표식(요청 번호, 충돌하면 앞에 conflict:). 없으면 null, 저장소를 쓸 수 없으면 undefined */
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
    const marker = unconfirmedPayment(id)
    if (marker === undefined && saved.adminId === adminId) return null
    if (saved.adminId === adminId && Number.isSafeInteger(adminId) && PAYMENT_TYPES.includes(paymentType)
      && Number.isSafeInteger(amount) && amount > 0 && typeof depositorName === 'string' && depositorName.trim()
      && typeof paidAt === 'string' && paymentTime(paidAt.slice(0, 16)) === paidAt
      && typeof requestId === 'string' && UUID.test(requestId) && marker === requestId) {
      return { paymentType, amount, depositorName, paidAt, requestId }
    }
  } catch { /* 저장소를 읽을 수 없거나 값이 깨졌다. */ }
  try { sessionStorage.removeItem(PREFIX + id) } catch { /* 탭 저장소를 쓸 수 없다. */ }
  return null
}

/** 이 탭에서 다시 보낼 내용만 지운다. */
function discardPaymentInput(id, requestId) {
  try {
    const key = PREFIX + id
    if (JSON.parse(sessionStorage.getItem(key))?.request?.requestId === requestId) sessionStorage.removeItem(key)
  } catch { /* 탭 저장소를 쓸 수 없다. */ }
}

/** 충돌하면 복제한 탭에서도 다시 보내지 못하도록 표시한다. 표시를 바꾸지 못해도 원래 번호는 남는다. */
export function markPaymentConflict(id, requestId) {
  discardPaymentInput(id, requestId)
  try {
    if (unconfirmedPayment(id) === requestId) localStorage.setItem(UNCONFIRMED + id, 'conflict:' + requestId)
  } catch { /* 브라우저 저장소를 쓸 수 없다. */ }
}

/** 같은 요청만 지운다. 서버가 거절한 입금은 마지막 처리 번호를 바꾸지 않는다. */
export function clearPendingPayment(id, requestId, record = true) {
  discardPaymentInput(id, requestId)
  try {
    if (!requestId || unconfirmedPayment(id) !== requestId) return
    if (record) localStorage.setItem(LAST + id, requestId)
    if (!record || lastPayment(id) === requestId) localStorage.removeItem(UNCONFIRMED + id)
  } catch { /* 브라우저 저장소를 쓸 수 없다. */ }
}
