// C-04 출발일 — 상품 상세의 출발일 달력·출발건 목록. 명세: docs/api/product.md 「C-04 출발일」
import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { getProductDepartures } from '../../api/product.js'
import { DepartureBadge } from '../../components/DepartureBadge.jsx'
import { addMonths, dayOfWeek, daysInMonth, isDate, isMonth, koreaThisMonth, koreaToday } from '../../utils/dates.js'
import { formatDateTime, formatMonth, formatPrice, formatPriceShort, formatShortDate } from '../../utils/format.js'
import { AGE_TYPE_LABEL } from '../../utils/labels.js'
import { idParam, linkWith } from '../../utils/query.js'
import styles from './DepartureCalendar.module.css'

const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토']

/**
 * 달력에서 날짜를 누르고 출발편을 고른다. 고른 달·날짜·출발건은 화면 주소 뒤 값에 둔다(?month=2026-12&date=2026-12-24&departureId=…).
 * product 는 상품 상세 API 의 응답(ProductDetail).
 *
 * [미확정] 인원 선택·예상 금액(총액·예약금)은 docs/screens.md 의 C-04 에 있지만 이 본보기에는 넣지 않았다.
 * 금액 계산은 예약 영역의 핵심 로직이라 예약·결제 담당과 나눌 곳을 정한 뒤 만든다. 「예약 신청」은 예약 신청서(C-10)로 간다.
 */
function DepartureCalendar({ product }) {
  const [searchParams] = useSearchParams()
  // 출발건 응답 또는 오류를, 그것을 부른 달(key)과 함께 둔다
  const [loaded, setLoaded] = useState({ key: null, departures: [], error: null })
  const [retry, setRetry] = useState(0) // 「다시 시도」를 누를 때마다 1씩 늘려 다시 부른다

  const today = koreaToday()
  const thisMonth = koreaThisMonth()
  const lastMonth = product.departureMonths.at(-1) ?? thisMonth
  // 주소의 달이 이번 달 ~ 마지막 출발 달 밖이면 예약할 수 있는 첫 달을 보인다
  const requested = searchParams.get('month')
  const month =
    isMonth(requested) && requested >= thisMonth && requested <= lastMonth
      ? requested
      : (product.departureMonths[0] ?? thisMonth)

  // 달이 바뀔 때마다 그 달의 출발건을 부른다
  const requestKey = `${month}|${retry}`
  useEffect(() => {
    let ignore = false
    getProductDepartures(product.id, month)
      .then((departures) => {
        if (!ignore) setLoaded({ key: requestKey, departures, error: null })
      })
      .catch((error) => {
        if (!ignore) setLoaded({ key: requestKey, departures: [], error })
      })
    return () => {
      ignore = true
    }
  }, [requestKey, product.id, month])

  const loading = loaded.key !== requestKey
  const departures = loading ? [] : loaded.departures

  // 주소의 날짜는 그 달에 출발편이 있는 날일 때만 쓴다(없는 날이면 그 달 전체를 보인다)
  const requestedDate = searchParams.get('date')
  const date =
    isDate(requestedDate) && departures.some((d) => d.departureDate === requestedDate) ? requestedDate : undefined
  const selectedId = idParam(searchParams.get('departureId'))
  // 날짜를 골랐으면 그날의 예약할 수 있는 출발건만 고를 수 있다
  const selected = departures.find((d) => d.id === selectedId && d.bookable && (!date || d.departureDate === date))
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
      {!loading && loaded.error && (
        <p className={styles.notice}>
          {loaded.error.message}{' '}
          <button type="button" className={styles.retry} onClick={() => setRetry((n) => n + 1)}>
            다시 시도
          </button>
        </p>
      )}
      {!loading && !loaded.error && (noDepartures || departures.length === 0) && (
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
        </div>
      )}

      {!noDepartures && (
        <div className={styles.selectedBox}>
          {selected ? (
            <SelectedDeparture departure={selected} />
          ) : (
            <p className={styles.hint}>달력에서 날짜를 누르고 출발편을 고르면 연령별 요금을 볼 수 있습니다.</p>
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
          {departure.bookable ? (
            <>
              남은 자리 <strong>{departure.remainingPax}</strong>석
              {departure.bookingDeadline && ` · ${formatDateTime(departure.bookingDeadline)} 마감`}
            </>
          ) : (
            '신청할 수 없는 출발일입니다'
          )}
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

// 고른 출발편의 연령별 1인 요금과 예약 신청 단추
function SelectedDeparture({ departure }) {
  return (
    <>
      <h3 className={styles.selectedTitle}>
        {formatShortDate(departure.departureDate)}
        {departure.startTime && ` ${departure.startTime}`} 출발
      </h3>
      <dl className={styles.prices}>
        {departure.prices.map((p) => (
          <div key={p.ageType}>
            <dt>
              {AGE_TYPE_LABEL[p.ageType]}
              {p.ageRuleText && <span> ({p.ageRuleText})</span>}
            </dt>
            <dd className="num">{p.price === 0 ? '무료' : formatPrice(p.price)}</dd>
          </div>
        ))}
      </dl>
      <Link to={`/reservations/new?departureId=${departure.id}`} className={styles.reserveButton}>
        예약 신청
      </Link>
    </>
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
