// 예약 화면(C-10 신청서 · C-11 완료 · C-13 상세 · C-14 취소)이 같이 쓰는 "어느 상품, 어느 출발일" 요약
import { Link } from 'react-router-dom'
import { ProductImage } from '../../components/ProductImage.jsx'
import { formatShortDate, formatTripLength } from '../../utils/format.js'
import styles from './Reservation.module.css'

/**
 * departure: { productId, productName, thumbnailUrl, nights, days, departureDate, returnDate, startTime, departurePlace, flightInfo }
 * — 예약 상세의 departure(ReservationDeparture) 또는 신청서용 출발건(BookingDeparture). compact 면 그림을 작게.
 */
function DepartureSummary({ departure, compact = false }) {
  const sameDay = departure.departureDate === departure.returnDate
  return (
    <div className={styles.summary}>
      <div className={`${styles.summaryImage} ${compact ? styles.summaryImageCompact : ''}`}>
        <ProductImage src={departure.thumbnailUrl} alt="" />
      </div>
      <div className={styles.summaryText}>
        <Link to={`/products/${departure.productId}`} className={styles.summaryName}>
          {departure.productName}
        </Link>
        <p className={`${styles.summaryDates} num`}>
          {formatTripLength(departure.nights, departure.days)} · {formatShortDate(departure.departureDate)}
          {departure.startTime && ` ${departure.startTime}`}
          {!sameDay && ` – ${formatShortDate(departure.returnDate)}`}
        </p>
        {(departure.departurePlace || departure.flightInfo) && (
          <p className={styles.summaryPlace}>
            {[departure.departurePlace && `${departure.departurePlace} 출발`, departure.flightInfo]
              .filter(Boolean)
              .join(' · ')}
          </p>
        )}
      </div>
    </div>
  )
}

export { DepartureSummary }
