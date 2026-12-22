import { ApiError } from '../api/client.js'
import { koreaIso } from '../utils/dates.js'
import { stripLikeServer } from '../utils/validation.js'
import { mockRefundCompletedAt, refundSamples, saveMockRefundCompletion } from './refundState.js'
import { adminReservationDetailMock, registeredRefundsMock, saveRegisteredRefundCompletionMock } from './reservation.js'

/** 상태로 거르고 서버와 같은 순서와 쪽 정보를 반환한다. */
export function getAdminRefundsMock({ status = 'PENDING', page = 0, size = 20 } = {}) {
  if (!['PENDING', 'DONE'].includes(status)) throw new ApiError(400, 'INVALID_INPUT', '환불 상태를 확인해 주세요.')
  const number = Number.isInteger(page) ? Math.max(page, 0) : 0
  const pageSize = Number.isInteger(size) && size > 0 ? Math.min(100, size) : 20
  const samples = refundSamples.map(({ id, reservationId, reasonType, paidTotal, cancelFee }) => {
    const { statusHistory } = adminReservationDetailMock(reservationId)
    const refundedAt = statusHistory.find((entry) => entry.field === 'PAYMENT_STATUS' && entry.toValue === 'REFUNDED')?.createdAt ?? null
    return { id, reservationId, reasonType, paidTotal, cancelFee, refundedAt }
  })
  const rows = [...samples, ...registeredRefundsMock()]
    .map((row) => ({ ...row, status: row.refundedAt ? 'DONE' : 'PENDING' }))
    .filter((row) => row.status === status).sort((a, b) => status === 'PENDING'
    ? a.id - b.id
    : Date.parse(b.refundedAt) - Date.parse(a.refundedAt) || b.id - a.id)
  return {
    content: rows.slice(number * pageSize, (number + 1) * pageSize).map((row) => {
      const { reservationNo } = adminReservationDetailMock(row.reservationId)
      return {
        ...row, reservationNo, refundAmount: row.paidTotal - row.cancelFee,
        paymentMethod: 'BANK_TRANSFER', cardCancellations: [],
      }
    }),
    page: { size: pageSize, number, totalElements: rows.length, totalPages: Math.ceil(rows.length / pageSize) },
  }
}

/** 계좌는 검증에만 쓰고 환불 상태와 완료 시각만 남긴다. */
export function completeAdminRefundMock(id, request, now = new Date()) {
  const { fromStatus, status, refundBank, refundHolder, refundAccount } = request
  if (fromStatus !== 'PENDING' || status !== 'DONE' ||
      ![refundBank, refundHolder].every((value) => typeof value === 'string' && /^.{1,50}$/s.test(stripLikeServer(value))) ||
      typeof refundAccount !== 'string' || !/^\d{6,20}$/.test(stripLikeServer(refundAccount))) {
    throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.')
  }
  const sample = refundSamples.find((item) => item.id === id)
  const row = sample ?? registeredRefundsMock(now).find((item) => item.id === id)
  if (!row) throw new ApiError(404, 'REFUND_NOT_FOUND', '환불 기록을 찾을 수 없습니다.')
  if (row.refundedAt || (sample && (sample.completedExample || mockRefundCompletedAt(row.reservationId)))) {
    throw new ApiError(409, 'REFUND_INVALID_STATUS', '이미 처리된 환불입니다.')
  }
  const refundedAt = koreaIso(now)
  if (sample) saveMockRefundCompletion(row.reservationId, refundedAt)
  else saveRegisteredRefundCompletionMock(row.reservationId, refundedAt, now)
  return { id, status: 'DONE', refundedAt, paymentStatus: 'REFUNDED' }
}
