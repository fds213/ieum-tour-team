import { DEPARTURE_STATUS_LABEL } from '../utils/labels.js'
import styles from './DepartureBadge.module.css'

/**
 * 출발건 상태 배지: 출발확정 · 모객중 · 예약마감. departure 는 { status, bookable }.
 * 예약할 수 없으면 상태와 상관없이 "예약마감"이다 — 남은 자리가 0이거나 마감일시가 지나면 마감으로 보인다(user-flow.md).
 */
function DepartureBadge({ departure }) {
  if (!departure.bookable)
    return <span className={`${styles.badge} ${styles.closed}`}>{DEPARTURE_STATUS_LABEL.CLOSED}</span>
  if (departure.status === 'GUARANTEED') {
    return <span className={`${styles.badge} ${styles.guaranteed}`}>{DEPARTURE_STATUS_LABEL.GUARANTEED}</span>
  }
  return <span className={`${styles.badge} ${styles.open}`}>{DEPARTURE_STATUS_LABEL.OPEN}</span>
}

export { DepartureBadge }
