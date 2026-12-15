// A-30 예약 목록(관리자). 명세: docs/api/reservation.md 「A-30 예약 목록」
import { useEffect, useMemo, useState } from 'react'
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { getAdminProducts } from '../../../api/product.js'
import { getAdminReservations } from '../../../api/reservation.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { Pagination } from '../../../components/Pagination.jsx'
import { formatCount, formatDate, formatDateTime, formatPrice } from '../../../utils/format.js'
import { PAYMENT_STATUS_LABEL, RESERVATION_CHANNEL_LABEL, RESERVATION_STATUS_LABEL } from '../../../utils/labels.js'
import { intParam, linkWith } from '../../../utils/query.js'
import { ReservationFilters } from './ReservationFilters.jsx'
import { StatusBadge } from './StatusBadge.jsx'
import styles from './AdminReservationList.module.css'

const PATH = '/admin/reservations'
const PAGE_SIZE = 20

const TEXT_FIELDS = ['q', 'productId', 'departureDateFrom', 'departureDateTo', 'requestedAtFrom', 'requestedAtTo']
const CODE_FILTERS = {
  status: RESERVATION_STATUS_LABEL,
  paymentStatus: PAYMENT_STATUS_LABEL,
  channel: RESERVATION_CHANNEL_LABEL,
}

/** 화면 주소의 조건을 읽는다. 쪽 번호는 화면에서 1부터, API에서 0부터 센다. */
function readFilters(params) {
  const filters = {}
  for (const name of TEXT_FIELDS) filters[name] = params.get(name)?.trim() ?? ''
  for (const [name, labels] of Object.entries(CODE_FILTERS)) {
    filters[name] = params.getAll(name).filter((code) => Object.hasOwn(labels, code))
  }
  return filters
}

/** 검색과 페이지 이동에 맞춰 예약 목록을 갱신한다. */
function AdminReservationList() {
  const [searchParams, setSearchParams] = useSearchParams()
  const [loaded, setLoaded] = useState(null)
  const [retry, setRetry] = useState(0)
  const [filterReset, setFilterReset] = useState(0)
  const [products, setProducts] = useState([])
  const filters = useMemo(() => readFilters(searchParams), [searchParams])
  const page = Math.max(intParam(searchParams, 'page') ?? 1, 1)
  const requestKey = `${searchParams}:${retry}`
  const current = loaded?.key === requestKey ? loaded : null
  const error = current?.error
  const invalid = error?.code === 'INVALID_INPUT'
  const fieldErrors = invalid ? Object.fromEntries(error.fieldErrors.map(({ field, reason }) => [field, reason])) : {}

  // 번호로 검색할 수 있게 두고, 관리자 상품 목록이 오면 상품명도 참고할 수 있게 한다.
  useEffect(() => {
    let ignore = false
    getAdminProducts({ size: 100 })
      .then(({ content }) => { if (!ignore) setProducts(content) })
      .catch(() => {})
    return () => { ignore = true }
  }, [])

  useEffect(() => {
    let ignore = false
    getAdminReservations({ ...filters, page: page - 1, size: PAGE_SIZE })
      .then((data) => { if (!ignore) setLoaded({ key: requestKey, data, error: null }) })
      .catch((failure) => { if (!ignore) setLoaded({ key: requestKey, data: null, error: failure }) })
    return () => { ignore = true }
  }, [filters, page, requestKey])

  /** 입력한 조건으로 1쪽을 조회한다. 같은 조건을 다시 제출하면 다시 불러온다. */
  function handleSearch(event) {
    event.preventDefault()
    const next = new URLSearchParams()
    for (const [name, value] of new FormData(event.currentTarget)) {
      const trimmed = value.trim()
      if (trimmed) next.append(name, trimmed)
    }
    if (next.toString() === searchParams.toString()) setRetry((value) => value + 1)
    else setSearchParams(next)
  }

  /** 주소에 아직 조건이 없어도 입력 중인 검색 양식을 비운다. */
  function handleReset() {
    if (searchParams.size === 0) setFilterReset((value) => value + 1)
    else setSearchParams({})
  }

  return (
    <div>
      <h1 className={styles.heading}>예약</h1>
      <ReservationFilters
        key={`${searchParams}:${filterReset}`}
        filters={filters}
        codeFilters={CODE_FILTERS}
        products={products}
        errors={fieldErrors}
        onSubmit={handleSearch}
        onReset={handleReset}
      />
      {error ? (
        <ErrorMessage error={error} onRetry={invalid ? undefined : () => setRetry((value) => value + 1)} />
      ) : !current ? (
        <Loading text="예약 목록을 불러오는 중입니다…" />
      ) : (
        <ReservationResults
          result={current.data}
          toPage={(number) => linkWith(PATH, searchParams, { page: number > 1 ? number : undefined })}
        />
      )}
    </div>
  )
}

/** 조회 결과와 서버가 돌려준 쪽 정보를 표시한다. */
function ReservationResults({ result, toPage }) {
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 60_000)
    return () => clearInterval(timer)
  }, [])

  const { totalElements, totalPages, number } = result.page
  return (
    <section aria-label="예약 조회 결과">
      <p className={styles.total} role="status">
        모두 <strong className="num">{formatCount(totalElements)}</strong>건
      </p>
      <div className={styles.tableBox} tabIndex={0} role="region" aria-label="예약 표, 가로 스크롤 가능">
        <table className={styles.table}>
          <thead>
            <tr>
              <th scope="col">예약번호</th>
              <th scope="col" aria-sort="descending">신청 시각</th>
              <th scope="col">상품 · 출발일</th>
              <th scope="col">예약자</th>
              <th scope="col">휴대폰</th>
              <th scope="col" className={styles.number}>인원</th>
              <th scope="col" className={styles.number}>총액</th>
              <th scope="col">예약상태</th>
              <th scope="col">결제상태</th>
              <th scope="col">경로</th>
            </tr>
          </thead>
          <tbody>
            {result.content.length === 0 && (
              <tr>
                <td colSpan={10} className={styles.empty}>
                  {totalElements > 0 ? (
                    <>없는 쪽입니다. <Link to={toPage(1)}>1쪽으로</Link></>
                  ) : (
                    '조건에 맞는 예약이 없습니다.'
                  )}
                </td>
              </tr>
            )}
            {result.content.map((row) => <ReservationRow key={row.id} row={row} now={now} />)}
          </tbody>
        </table>
      </div>
      <Pagination page={number + 1} totalPages={totalPages} toHref={toPage} />
    </section>
  )
}

/** 서버 목록 한 행을 표시한다. 휴대폰은 받은 표시값을 그대로 쓴다. */
function ReservationRow({ row, now }) {
  const { pathname, search } = useLocation()
  const navigate = useNavigate()
  const from = `${pathname}${search}`
  const elapsed = elapsedTime(row.requestedAt, now)

  /** 행의 아무 곳이나 누르면 상세로 간다. 링크를 직접 누른 때와 글자를 끌어 고른 때는 그대로 둔다(키보드는 예약번호 링크). */
  function openDetail(event) {
    if (event.target.closest('a, button, input, select') || window.getSelection()?.toString()) return
    navigate(`${PATH}/${row.id}`, { state: { from } })
  }

  return (
    <tr className={styles.clickable} onClick={openDetail}>
      <th scope="row" className="num">
        <Link className={styles.link} to={`${PATH}/${row.id}`} state={{ from }}>{row.reservationNo}</Link>
      </th>
      <td>
        <time dateTime={row.requestedAt} className="num">{formatDateTime(row.requestedAt)}</time>
        {elapsed && <span className={styles.sub}>{elapsed}</span>}
      </td>
      <td className={styles.product}>
        <strong>{row.productName}</strong>
        <time dateTime={row.departureDate} className={styles.sub}>{formatDate(row.departureDate)}</time>
      </td>
      <td className={styles.booker}>{row.bookerName}</td>
      <td className="num">{row.bookerPhone}</td>
      <td className={`${styles.number} num`}>{formatCount(row.paxAdult + row.paxChild + row.paxInfant)}명</td>
      <td className={`${styles.number} num`}>{formatPrice(row.totalAmount)}</td>
      <td><StatusBadge code={row.status} labels={RESERVATION_STATUS_LABEL} /></td>
      <td><StatusBadge code={row.paymentStatus} labels={PAYMENT_STATUS_LABEL} /></td>
      <td>{RESERVATION_CHANNEL_LABEL[row.channel] ?? row.channel}</td>
    </tr>
  )
}

/** 신청 시각과 지금의 차이를 분·시간·일로 표시한다. */
function elapsedTime(requestedAt, now) {
  const minutes = Math.floor((now - Date.parse(requestedAt)) / 60_000)
  if (!Number.isFinite(minutes) || minutes < 0) return null
  if (minutes < 1) return '방금 전'
  if (minutes < 60) return `${formatCount(minutes)}분 전`
  if (minutes < 1440) return `${formatCount(Math.floor(minutes / 60))}시간 전`
  return `${formatCount(Math.floor(minutes / 1440))}일 전`
}

export { AdminReservationList }
