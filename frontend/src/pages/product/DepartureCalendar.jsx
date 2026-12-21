// C-04 출발일 — 상품 상세의 출발일 달력·출발건 목록. 명세: docs/api/product.md 「C-04 출발일」
import { Link } from 'react-router-dom'
import { DepartureBadge } from '../../components/DepartureBadge.jsx'
import { addMonths, dayOfWeek, daysInMonth, koreaThisMonth, koreaToday } from '../../utils/dates.js'
import { formatDateTime, formatMonth, formatPrice, formatPriceShort, formatShortDate } from '../../utils/format.js'
import { DEPARTURE_STATUS_LABEL } from '../../utils/labels.js'
import { linkWith } from '../../utils/query.js'
import styles from './DepartureCalendar.module.css'
import { PaxEstimate } from './PaxEstimate.jsx'
import { formatDepartureBookingCount } from './departureBookingCount.js'

const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토']

/**
 * 배지의 뜻(출발건 목록 아래). 출발확정은 최소 인원에 닿아도 담당자가 정한다(docs/user-flow.md 3장 [가정]) — 그래서 모객중을
 * 「인원을 모으는 중」이라 하지 않고(이미 찼어도 모객중일 수 있다) 확정 전이라고만 쓴다.
 * 같은 날이라도 출발편마다 상태가 다를 수 있어 「날」이 아니라 「출발편」이다.
 */
const BADGE_MEANINGS = [
  [DEPARTURE_STATUS_LABEL.GUARANTEED, '출발이 정해진 출발편'],
  [DEPARTURE_STATUS_LABEL.OPEN, '예약을 받고 있고, 출발은 아직 정해지지 않은 출발편'],
  [DEPARTURE_STATUS_LABEL.CLOSED, '지금은 예약을 받지 않는 출발편'],
]

/**
 * 달력에서 날짜를 누르고 출발편을 고른다. 고른 달·날짜·출발건은 화면 주소 뒤 값에 둔다(?month=2026-12&date=2026-12-24&departureId=…).
 * product 는 상품 상세 API 의 응답(ProductDetail). booking 은 상세 화면이 useBookingSelection.js 로 만든
 * 고른 달·날짜·출발편과 그 달의 출발건이다 — 일정의 날짜·휴대폰 아래 띠와 같은 값을 나눠 쓴다.
 * 출발편을 고르면 맨 아래에 인원 선택·예상 금액(총액·예약금)과 「예약 신청하기」(→ C-10)가 보인다(PaxEstimate.jsx).
 * 금액 계산 규칙은 예약 신청서·예약 가짜 데이터와 같이 쓰는 src/utils/estimate.js 에 있다.
 */
function DepartureCalendar({ product, booking, singleRoomOption }) {
  const { month, departures, loading, error, retry, date, selected } = booking

  const today = koreaToday()
  const thisMonth = koreaThisMonth()
  const lastMonth = product.departureMonths.at(-1) ?? thisMonth
  const listed = date ? departures.filter((d) => d.departureDate === date) : departures

  const base = `/products/${product.id}`
  const noDepartures = product.departureMonths.length === 0
  const days = summarizeByDate(departures)

  /** 날짜를 누르면: 그날 예약할 수 있는 출발건이 하나뿐이면 바로 고른다 */
  const dateHref = (day) => {
    const bookable = departures.filter((d) => d.departureDate === day && d.bookable)
    return linkWith(base, new URLSearchParams(), {
      month,
      date: day,
      departureId: bookable.length === 1 ? bookable[0].id : undefined,
    })
  }

  return (
    <div className={styles.panel}>
      <h2 className={styles.title}>출발일 선택</h2>

      <div className={styles.monthBar}>
        <MonthLink
          to={month > thisMonth ? linkWith(base, new URLSearchParams(), { month: addMonths(month, -1) }) : null}
          label="이전 달"
        >
          ‹
        </MonthLink>
        <p className="num">{formatMonth(month)}</p>
        <MonthLink
          to={month < lastMonth ? linkWith(base, new URLSearchParams(), { month: addMonths(month, 1) }) : null}
          label="다음 달"
        >
          ›
        </MonthLink>
      </div>

      <table className={styles.calendar}>
        <thead>
          <tr>
            {WEEKDAYS.map((w, i) => (
              <th key={w} scope="col" className={i === 0 ? styles.sunday : i === 6 ? styles.saturday : undefined}>
                {w}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {monthWeeks(month).map((week, i) => (
            <tr key={i}>
              {week.map((day, j) => {
                if (!day) return <td key={j} />
                const summary = days.get(day)
                const dayNo = Number(day.slice(8))
                if (!summary || day < today) {
                  return (
                    <td key={day} className={styles.emptyDay}>
                      {dayNo}
                    </td>
                  )
                }
                const closed = summary.lowestPrice === null
                const selectedDay = day === date
                return (
                  <td key={day}>
                    <Link
                      to={dateHref(day)}
                      aria-label={`${formatShortDate(day)} ${closed ? '마감' : `${formatPrice(summary.lowestPrice)}부터`}`}
                      aria-current={selectedDay ? 'date' : undefined}
                      className={`${styles.day} ${selectedDay ? styles.daySelected : closed ? styles.dayClosed : ''}`}
                    >
                      <span>{dayNo}</span>
                      <span className={`${styles.dayPrice} num`}>
                        {closed ? '마감' : formatPriceShort(summary.lowestPrice)}
                      </span>
                    </Link>
                  </td>
                )
              })}
            </tr>
          ))}
        </tbody>
      </table>

      {loading && <p className={styles.notice}>출발일을 불러오는 중입니다…</p>}
      {!loading && error && (
        <p className={styles.notice}>
          {error.message}{' '}
          <button type="button" className={styles.retry} onClick={retry}>
            다시 시도
          </button>
        </p>
      )}
      {!loading && !error && (noDepartures || departures.length === 0) && (
        <p className={styles.notice}>
          {noDepartures ? (
            <>
              예정된 출발일이 없습니다. <Link to="/support">상담 안내</Link>에서 문의해 주세요.
            </>
          ) : (
            '이 달에는 출발일이 없습니다.'
          )}
        </p>
      )}

      {listed.length > 0 && (
        <div className={styles.listBox}>
          <div className={styles.listHead}>
            <h3>
              {date ? `${formatShortDate(date)} 출발` : `${formatMonth(month)} 출발`} <span>{listed.length}건</span>
            </h3>
            {date && <Link to={linkWith(base, new URLSearchParams(), { month })}>이 달 전체 보기</Link>}
          </div>
          <ul className={styles.list}>
            {listed.map((departure) => (
              <li key={departure.id}>
                <DepartureRow
                  departure={departure}
                  selected={departure.id === selected?.id}
                  to={linkWith(base, new URLSearchParams(), {
                    month,
                    date: departure.departureDate,
                    departureId: departure.id,
                  })}
                />
              </li>
            ))}
          </ul>
          <dl className={styles.badgeMeanings}>
            {BADGE_MEANINGS.map(([label, meaning]) => (
              <div key={label}>
                <dt>{label}</dt>
                <dd>{meaning}</dd>
              </div>
            ))}
          </dl>
        </div>
      )}

      {/* 인원·예상 금액. id: 출발편을 고른 뒤 휴대폰 아래 띠의 「예약 계속하기」가 여기로 옮겨 온다(ProductDetail.jsx) */}
      {!noDepartures && (
        <div id="booking-pax" className={styles.selectedBox}>
          {selected ? (
            <>
              <h3 className={styles.selectedTitle}>
                인원 선택{' '}
                <span>
                  {formatShortDate(selected.departureDate)}
                  {selected.startTime && ` ${selected.startTime}`} 출발
                </span>
              </h3>
              <PaxEstimate
                key={selected.id}
                departure={selected}
                singleRoomOption={singleRoomOption}
                depositRule={{
                  depositType: product.depositType,
                  depositAmount: product.depositAmount,
                  depositRate: product.depositRate,
                }}
                balanceDueDays={product.balanceDueDays}
              />
            </>
          ) : (
            <p className={styles.hint}>달력에서 날짜를 누르고 출발편을 고르면 인원과 예상 금액을 볼 수 있습니다.</p>
          )}
        </div>
      )}
    </div>
  )
}

// 이전 달·다음 달 단추. to 가 null 이면 자리만 둔다(더 갈 달이 없다)
function MonthLink({ to, label, children }) {
  if (!to) {
    return (
      <span className={`${styles.monthLink} ${styles.monthLinkDisabled}`} aria-hidden="true">
        {children}
      </span>
    )
  }
  return (
    <Link to={to} aria-label={label} className={styles.monthLink}>
      {children}
    </Link>
  )
}

// 출발편 한 줄. 예약할 수 없는 출발편은 고를 수 없게 흐리게 보인다
function DepartureRow({ departure, selected, to }) {
  const adult = departure.prices.find((p) => p.ageType === 'ADULT')
  const sameDay = departure.departureDate === departure.returnDate
  const bookingCount = formatDepartureBookingCount(departure)
  const availability = departure.bookable
    ? departure.bookingDeadline && `${formatDateTime(departure.bookingDeadline)} 마감`
    : '신청할 수 없는 출발일입니다'
  const content = (
    <>
      <div className={styles.rowTop}>
        <p className="num">
          <strong>
            {formatShortDate(departure.departureDate)}
            {departure.startTime && ` ${departure.startTime}`}
          </strong>
          {!sameDay && <span className={styles.returnDate}> – {formatShortDate(departure.returnDate)}</span>}
        </p>
        <DepartureBadge departure={departure} />
      </div>
      {(departure.departurePlace || departure.flightInfo) && (
        <p className={styles.rowInfo}>
          {[departure.departurePlace && `${departure.departurePlace} 출발`, departure.flightInfo]
            .filter(Boolean)
            .join(' · ')}
        </p>
      )}
      <div className={styles.rowBottom}>
        <span>
          {bookingCount && <strong>{bookingCount}</strong>}
          {bookingCount && availability && ' · '}
          {availability}
        </span>
        {adult && <strong className="num">{formatPrice(adult.price)}</strong>}
      </div>
    </>
  )
  if (!departure.bookable) return <div className={`${styles.row} ${styles.rowDisabled}`}>{content}</div>
  return (
    <Link
      to={to}
      aria-current={selected ? 'true' : undefined}
      className={`${styles.row} ${selected ? styles.rowSelected : ''}`}
    >
      {content}
    </Link>
  )
}

/** 한 달을 일요일부터 시작하는 주로 나눈다. 앞뒤 빈칸은 null. "2026-12" → [[null, "2026-12-01", …], …] */
function monthWeeks(month) {
  const cells = Array(dayOfWeek(`${month}-01`)).fill(null)
  for (let day = 1; day <= daysInMonth(month); day++) {
    cells.push(`${month}-${String(day).padStart(2, '0')}`)
  }
  while (cells.length % 7 !== 0) cells.push(null)
  const weeks = []
  for (let i = 0; i < cells.length; i += 7) weeks.push(cells.slice(i, i + 7))
  return weeks
}

/**
 * 출발건을 날짜별로 묶어 달력 칸에 보일 값을 만든다.
 * lowestPrice: 그날 예약할 수 있는 출발건의 성인 가격 중 가장 낮은 값. 출발건은 있는데 모두 마감이면 null("마감")
 */
function summarizeByDate(departures) {
  const days = new Map()
  for (const departure of departures) {
    const day = days.get(departure.departureDate) ?? { lowestPrice: null }
    const adultPrice = departure.prices.find((p) => p.ageType === 'ADULT')?.price
    if (departure.bookable && adultPrice !== undefined) {
      day.lowestPrice = day.lowestPrice === null ? adultPrice : Math.min(day.lowestPrice, adultPrice)
    }
    days.set(departure.departureDate, day)
  }
  return days
}

export { DepartureCalendar }
