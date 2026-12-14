// A-30 · A-31 예약상태와 결제상태
import styles from './AdminReservationList.module.css'

/** 목록과 상세에서 상태를 같은 색과 한글 이름으로 표시한다. */
export function StatusBadge({ code, labels }) {
  return <span className={`${styles.badge} ${styles[code] ?? ''}`}>{labels[code] ?? code}</span>
}
