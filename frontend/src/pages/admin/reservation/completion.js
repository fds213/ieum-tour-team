// A-31 여행완료와 되돌리기
import { koreaToday } from '../../../utils/dates.js'

/** 상세 조회 시점의 한국 날짜를 기준으로 목표 상태나 잔금 안내 여부를 고른다. */
export function completionAction({ status, paymentStatus, totalAmount, departure, statusHistory }, today) {
  if (status === 'COMPLETED') {
    // 상세 이력은 최신순이다. 결제 이력과 이전 여행완료는 건너뛴다.
    const last = statusHistory.find((h) =>
      h.field === 'STATUS' && h.fromValue === 'CONFIRMED' && h.toValue === 'COMPLETED')
    return last && koreaToday(new Date(last.createdAt)) === today ? 'CONFIRMED' : null
  }
  if (status !== 'CONFIRMED' || departure.status === 'CANCELLED' || departure.returnDate > today) return null
  if (paymentStatus === 'PAID' || (totalAmount === 0 && paymentStatus === 'UNPAID')) return 'COMPLETED'
  return 'PAYMENT_REQUIRED'
}
