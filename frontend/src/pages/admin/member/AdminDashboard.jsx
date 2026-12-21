// A-02 관리자 대시보드 — docs/api/member.md 2장
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { getAdminDashboard } from '../../../api/member.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { koreaToday } from '../../../utils/dates.js'
import { formatCount, formatDateTime, formatShortDate } from '../../../utils/format.js'
import { ADMIN_DEPARTURE_STATUS_LABEL, PAYMENT_STATUS_LABEL } from '../../../utils/labels.js'
import { usePageTitle } from '../../../utils/pageTitle.js'
import { PaxBar } from '../product/AdminDepartureDetail.jsx'
import styles from './AdminDashboard.module.css'

// 브라우저의 현재 시각 대신 서버가 집계한 시각까지의 대기 시간을 보인다.
function waitingTime(requestedAt, asOf) {
  const minutes = Math.floor((Date.parse(asOf) - Date.parse(requestedAt)) / 60_000)
  if (minutes < 1) return '1분 미만'
  const hours = Math.floor(minutes / 60)
  return [hours && `${formatCount(hours)}시간`, minutes % 60 && `${minutes % 60}분`].filter(Boolean).join(' ')
}

// 기한 두 가지는 예약 목록에 같은 필터가 생길 때까지 링크를 두지 않는다.
function Summary({ data }) {
  const today = koreaToday(new Date(data.asOf))
  const cards = [
    { label: '미처리 신청', count: data.requestedCount, query: 'status=REQUESTED',
      note: data.oldestRequestedAt && `최장 대기 ${waitingTime(data.oldestRequestedAt, data.asOf)}` },
    { label: '오늘 신청', count: data.todayCount, query: `requestedAtFrom=${today}&requestedAtTo=${today}` },
    { label: '입금 기한 경과', count: data.overdueDepositCount, note: '첫 입금 기한 기준' },
    { label: '잔금 기한 임박', count: data.balanceDueSoonCount, note: '7일 이내 · 지난 건 포함' },
    { label: '취소 요청', count: data.cancelRequestedCount, query: 'status=CANCEL_REQUESTED',
      note: data.oldestCancelRequestedAt && `첫 접수 ${formatDateTime(data.oldestCancelRequestedAt)}` },
    { label: '환불 대기', count: data.refundPendingCount, query: 'paymentStatus=REFUND_PENDING' },
  ]
  return (
    <ul className={styles.cards} aria-label="예약 현황">
      {cards.map(({ label, count, query, note }) => {
        const content = (
          <>
            <span>{label}</span>
            <strong className="num">{formatCount(count)}<small>건</small></strong>
            {note && <small>{note}</small>}
          </>
        )
        return (
          <li key={label}>
            {query ? <Link to={`/admin/reservations?${query}`}>{content}</Link> : <div>{content}</div>}
          </li>
        )
      })}
    </ul>
  )
}

// 미처리 신청의 순서와 건수는 서버에서 받은 그대로 두고 신청 인원에는 유아도 포함한다.
function Requests({ rows, asOf }) {
  return (
    <section className={styles.panel}>
      <h2>미처리 신청 <small>오래된 순 · 최대 10건</small></h2>
      {!rows.length ? <p>미처리 신청이 없습니다.</p> : (
        <table aria-label="미처리 신청">
          <thead><tr><th>예약번호 · 대기</th><th>상품 · 출발일</th><th>예약자</th><th>인원</th><th>결제상태</th></tr></thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.id}>
                <td>
                  <Link to={`/admin/reservations/${r.id}`}>{r.reservationNo}</Link>
                  <small>{waitingTime(r.requestedAt, asOf)} 대기</small>
                </td>
                <td>{r.productName}<small>{formatShortDate(r.departureDate)} 출발</small></td>
                <td>{r.bookerName}</td>
                <td className="num">{formatCount(r.paxAdult + r.paxChild + r.paxInfant)}명</td>
                <td><span className={styles.badge}>{PAYMENT_STATUS_LABEL[r.paymentStatus]}</span></td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  )
}

// A-23과 같은 모객 막대에서 빨간 선은 최소 인원이다. 최대 인원이 없으면 숫자만 쓴다.
function Departures({ rows }) {
  return (
    <section className={styles.panel}>
      <h2>30일 내 출발건 <small>출발일 순 · 최대 10건</small></h2>
      {!rows.length ? <p>30일 안에 출발하는 건이 없습니다.</p> : (
        <table aria-label="출발 임박 모객 현황">
          <thead><tr><th>출발일</th><th>상품</th><th>상태</th><th>예약 / 최소 / 최대</th></tr></thead>
          <tbody>
            {rows.map(({ id, departureDate, productName, status, reservedPax, minPax, maxPax }) => (
              <tr key={id}>
                <td>{formatShortDate(departureDate)}</td>
                <td><Link to={`/admin/departures/${id}`}>{productName}</Link></td>
                <td><span className={styles.badge} data-status={status}>{ADMIN_DEPARTURE_STATUS_LABEL[status]}</span></td>
                <td className="num">
                  {formatCount(reservedPax)} / {formatCount(minPax)} / {maxPax == null ? '최대 제한 없음' : formatCount(maxPax)}
                  {maxPax != null && <PaxBar reserved={reservedPax} min={minPax} max={maxPax} />}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  )
}

// 한 번의 응답으로 카드와 두 목록을 함께 표시한다.
export function DashboardView({ data, error, onRetry }) {
  return (
    <div className={styles.dashboard}>
      <header><h1>대시보드</h1>{data && <small>{formatDateTime(data.asOf)} 기준</small>}</header>
      {error ? <ErrorMessage error={error} onRetry={onRetry} /> : !data ? (
        <Loading text="대시보드를 불러오는 중입니다…" />
      ) : (
        <>
          <Summary data={data} />
          <div className={styles.lists}>
            <Requests rows={data.requests} asOf={data.asOf} />
            <Departures rows={data.departures} />
          </div>
        </>
      )}
    </div>
  )
}

// 관리자 틀에서 로그인 확인을 마치면 대시보드를 한 번에 읽는다.
export function AdminDashboard() {
  usePageTitle('대시보드')
  const [result, setResult] = useState(null)
  const [retry, setRetry] = useState(0)
  useEffect(() => {
    let ignore = false
    getAdminDashboard()
      .then((data) => { if (!ignore) setResult({ data }) })
      .catch((error) => { if (!ignore) setResult({ error }) })
    return () => { ignore = true }
  }, [retry])

  // 재시도할 때는 이전 오류를 지우고 새 응답을 기다린다.
  function reload() {
    setResult(null)
    setRetry((value) => value + 1)
  }

  return <DashboardView {...result} onRetry={reload} />
}
