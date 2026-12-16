import { koreaIso } from '../utils/dates.js'

// 기존 취소 예약을 연결한다. 12번은 수수료가 없는 행사취소 예시다.
export const refundSamples = [
  { id: 91, reservationId: 5, reasonType: 'CUSTOMER', paidTotal: 1124000, cancelFee: 5000 },
  { id: 92, reservationId: 12, reasonType: 'AGENCY', paidTotal: 1514000, cancelFee: 0 },
  { id: 93, reservationId: 19, reasonType: 'ETC', paidTotal: 1181000, cancelFee: 0, completedExample: true },
]

const inMemory = new Map()
const storageKey = (reservationId) => `ieum-mock-refund-completed:${reservationId}`

/** 새 탭의 예약 상세도 같은 완료 시각을 읽는다. */
export function mockRefundCompletedAt(reservationId, pendingAt) {
  const sample = refundSamples.find((row) => row.reservationId === reservationId)
  if (!sample) return null
  const fallback = inMemory.get(reservationId) ??
    (sample.completedExample && pendingAt ? koreaIso(Date.parse(pendingAt) + 60_000) : null)
  try {
    return globalThis.localStorage?.getItem(storageKey(reservationId)) ?? fallback
  } catch {
    return fallback
  }
}

/** 예시 예약 번호와 완료 시각만 탭끼리 공유한다. */
export function saveMockRefundCompletion(reservationId, refundedAt) {
  inMemory.set(reservationId, refundedAt)
  try {
    globalThis.localStorage?.setItem(storageKey(reservationId), refundedAt)
  } catch {
    // 브라우저 저장소를 쓸 수 없으면 현재 탭에서만 유지한다.
  }
}
