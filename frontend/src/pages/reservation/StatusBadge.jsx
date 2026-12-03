// 예약상태·결제상태 배지 — 예약 상세(C-13)·취소 요청(C-14). 이름은 docs/user-flow.md 4.1·4.2
import { PAYMENT_STATUS_LABEL, RESERVATION_STATUS_LABEL } from '../../utils/labels.js'
import styles from './Reservation.module.css'

/** 예약상태 → 배지 색 */
const STATUS_TONE = {
  REQUESTED: styles.toneWaiting,
  CONFIRMED: styles.toneDone,
  CANCEL_REQUESTED: styles.toneAlert,
  CANCELLED: styles.toneEnded,
  REJECTED: styles.toneEnded,
  COMPLETED: styles.toneCompleted,
}

/** 결제상태 → 배지 색 */
const PAYMENT_TONE = {
  UNPAID: styles.toneWaiting,
  DEPOSIT_PAID: styles.toneDone,
  PAID: styles.toneDone,
  REFUND_PENDING: styles.toneAlert,
  REFUNDED: styles.toneEnded,
}

// 예약상태 배지: 예약접수 · 예약확정 · 취소요청 …
function ReservationStatusBadge({ status }) {
  return <span className={`${styles.badge} ${STATUS_TONE[status] ?? ''}`}>{RESERVATION_STATUS_LABEL[status]}</span>
}

// 결제상태 배지: 입금대기 · 예약금입금 · 결제완료 …
function PaymentStatusBadge({ status }) {
  return <span className={`${styles.badge} ${PAYMENT_TONE[status] ?? ''}`}>{PAYMENT_STATUS_LABEL[status]}</span>
}

export { PaymentStatusBadge, ReservationStatusBadge }
