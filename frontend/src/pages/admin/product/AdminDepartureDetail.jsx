// A-23 출발건 상세·명단(관리자). 명세: docs/api/product.md 「A-21 출발건 하나」·「A-23 출발건 명단·합계」·「A-23 출발건 예약 목록」
import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  changeAdminDepartureStatus,
  getAdminDeparture,
  getAdminDepartureReservations,
  getAdminDepartureRoster,
} from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Notice } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { Pagination } from '../../../components/Pagination.jsx'
import { koreaToday } from '../../../utils/dates.js'
import { formatDate, formatDateTime, formatPrice } from '../../../utils/format.js'
import {
  ADMIN_DEPARTURE_STATUS_LABEL,
  AGE_TYPE_LABEL,
  GENDER_LABEL,
  PAYMENT_STATUS_LABEL,
  RESERVATION_STATUS_LABEL,
} from '../../../utils/labels.js'
import { intParam, linkWith } from '../../../utils/query.js'
import { STATUS_ACTIONS } from './departureStatus.js'
import { DepartureCancelDialog } from './DepartureCancelDialog.jsx'
import styles from './AdminDepartureDetail.module.css'
import listStyles from './AdminProductList.module.css'

/*
 * /admin/departures/:id?page=2 — 예약 목록의 쪽은 화면 주소에서 1부터 센다(API는 0부터).
 * 출발건 칸은 A-21 출발건 하나, 명단·합계는 /roster, 예약 목록은 /reservations 로 따로 읽는다. 쪽을 바꿔도 명단·합계는 그대로다.
 * 행사취소(A-24)는 이 화면 위에 뜨는 창(DepartureCancelDialog)에서 한다.
 */

const PAGE_SIZE = 20

// 출발건 상세 화면 — 출발건·명단을 읽고, 예약 목록은 쪽마다 읽는다
function AdminDepartureDetail() {
  const { id } = useParams()
  const [searchParams] = useSearchParams()
  const page = Math.max(intParam(searchParams, 'page') ?? 1, 1)
  const [head, setHead] = useState({ key: null, departure: null, roster: null, error: null })
  const [list, setList] = useState({ key: null, data: null, error: null })
  const [reload, setReload] = useState(0)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [done, setDone] = useState('') // 행사취소 결과
  const [cancelling, setCancelling] = useState(false) // 행사취소 창을 열었다
  const navigate = useNavigate()

  const headKey = `${id}|${reload}`
  const listKey = `${id}|${page}|${reload}`

  // 출발건 칸과 명단·합계(쪽과 상관없다)
  useEffect(() => {
    let ignore = false
    Promise.all([getAdminDeparture(id), getAdminDepartureRoster(id)])
      .then(([departure, roster]) => {
        if (!ignore) setHead({ key: headKey, departure, roster, error: null })
      })
      .catch((e) => {
        if (!ignore) setHead({ key: headKey, departure: null, roster: null, error: e })
      })
    return () => {
      ignore = true
    }
  }, [id, headKey])

  // 예약 목록 한 쪽
  useEffect(() => {
    let ignore = false
    getAdminDepartureReservations(id, { page: page - 1, size: PAGE_SIZE })
      .then((data) => {
        if (!ignore) setList({ key: listKey, data, error: null })
      })
      .catch((e) => {
        if (!ignore) setList({ key: listKey, data: null, error: e })
      })
    return () => {
      ignore = true
    }
  }, [id, page, listKey])

  // 상태 바꾸기: 화면이 본 상태를 함께 보내고, 끝나면(실패해도) 다시 읽는다
  async function handleStatus(status) {
    setBusy(true)
    setMessage('')
    try {
      await changeAdminDepartureStatus(id, { fromStatus: head.departure.status, status })
    } catch (e) {
      setMessage(e.message)
    } finally {
      setBusy(false)
      setReload((n) => n + 1)
    }
  }

  // 없는 출발건(404)은 다시 시도해도 같으니 목록(A-20)으로 돌려보낸다(명세 오류 표)
  if (head.key === headKey && head.error?.status === 404) {
    return (
      <div>
        <ErrorMessage error={head.error} />
        <p className={styles.goBack}>
          <Link to="/admin/departures" className={listStyles.secondary}>
            출발일 목록으로
          </Link>
        </p>
      </div>
    )
  }
  if (head.key === headKey && head.error) return <ErrorMessage error={head.error} onRetry={() => setReload((n) => n + 1)} />
  if (head.key !== headKey && !head.departure) return <Loading />

  const { departure: d, roster } = head
  const { summary } = roster
  // 서버는 출발일이 지난 출발건의 상태 바꾸기·수정을 막는다(409) — 한국 날짜로 어제까지는 단추를 숨긴다
  const open = d.departureDate >= koreaToday()
  const editable = open && !['CANCELLED', 'DEPARTED'].includes(d.status)
  const generalPaid = summary.paidAmount - summary.extraPaidAmount
  const listLink = `/admin/departures?productId=${d.productId}&month=${d.departureDate.slice(0, 7)}`
  const reservations = list.key === listKey ? list.data : null

  return (
    <div>
      <div className={`${listStyles.header} ${styles.noPrint}`}>
        <div>
          <p className={listStyles.sub}>
            <Link to={listLink}>출발일</Link> › 상세
          </p>
          <h1>
            {d.productName} · {formatDate(d.departureDate)}
          </h1>
        </div>
        <div className={listStyles.buttons}>
          {(open ? (STATUS_ACTIONS[d.status] ?? []) : []).map(({ status, label }) => (
            <button key={status} type="button" className={listStyles.secondary} disabled={busy} onClick={() => handleStatus(status)}>
              {label}
            </button>
          ))}
          {/* 행사취소도 수정과 같이 준비중·모객중·출발확정·마감, 출발 당일까지(명세 A-24) */}
          {editable && (
            <button type="button" className={styles.danger} disabled={busy} onClick={() => { setDone(''); setMessage(''); setCancelling(true) }}>
              행사취소
            </button>
          )}
          <button type="button" className={listStyles.secondary} onClick={() => window.print()} disabled={roster.travelers.length === 0}>
            명단 인쇄
          </button>
          {editable && (
            <Link to={`/admin/departures/${d.id}/edit`} className={listStyles.secondary}>
              수정
            </Link>
          )}
        </div>
      </div>

      {message && (
        <div className={styles.noPrint}>
          <Notice>{message}</Notice>
        </div>
      )}
      {done && (
        <div className={styles.noPrint}>
          <Notice tone="info">{done}</Notice>
        </div>
      )}

      {cancelling && (
        <DepartureCancelDialog
          departure={d}
          summary={summary}
          onClose={() => setCancelling(false)}
          onDone={({ cancelledReservationCount, pendingRefundCount }) => {
            setCancelling(false)
            setDone(`행사취소했습니다. 예약 ${cancelledReservationCount}건을 취소했고 환불 대기 ${pendingRefundCount}건을 만들었습니다. 고객에게 연락해 주세요.`)
            setReload((n) => n + 1)
          }}
          onConflict={(text) => {
            setCancelling(false)
            setMessage(text)
            setReload((n) => n + 1)
          }}
          onReload={() => setReload((n) => n + 1)}
          onNotFound={() => navigate('/admin/departures')}
        />
      )}

      <section className={`${styles.summary} ${styles.noPrint}`} aria-label="요약">
        <span className={styles.badge}>{ADMIN_DEPARTURE_STATUS_LABEL[d.status]}</span>
        <span className="num">
          {formatDate(d.departureDate)} – {formatDate(d.returnDate)}
          {d.startTime && ` · ${d.startTime.slice(0, 5)} 시작`}
          {d.flightInfo && ` · ${d.flightInfo}`}
        </span>
        <span className="num">
          예약 <strong>{d.reservedPax}</strong> / 최소 {d.minPax} / 최대 {d.maxPax ?? '제한 없음'}
        </span>
        {d.maxPax != null && <PaxBar reserved={d.reservedPax} min={d.minPax} max={d.maxPax} />}
        <span className="num">
          입금 합계 <strong>{formatPrice(generalPaid)}</strong> / 총액 {formatPrice(summary.totalAmount)}
          {summary.extraPaidAmount > 0 && ` · 추가요금 ${formatPrice(summary.extraPaidAmount)}`}
        </span>
      </section>

      <section className={`${styles.section} ${styles.noPrint}`}>
        <h2>
          예약 ({reservations ? reservations.page.totalElements : '…'}건 · 활성 {summary.reservationCount}건 {summary.travelerCount}명)
        </h2>
        {list.key === listKey && list.error ? (
          <ErrorMessage error={list.error} onRetry={() => setReload((n) => n + 1)} />
        ) : !reservations ? (
          <Loading />
        ) : (
          <>
            <ReservationTable rows={reservations.content} />
            <Pagination
              page={reservations.page.number + 1}
              totalPages={reservations.page.totalPages}
              toHref={(n) => linkWith(`/admin/departures/${d.id}`, searchParams, { page: n })}
            />
          </>
        )}
      </section>

      <section className={`${styles.section} ${styles.printArea}`}>
        <h2>
          여행자 명단 — {d.productName} {formatDate(d.departureDate)} ({summary.travelerCount}명, 취소완료·예약불가 제외)
        </h2>
        <TravelerTable travelers={roster.travelers} />
      </section>
    </div>
  )
}

/** 예약/최대 막대. 빨간 줄이 최소 인원 자리 */
function PaxBar({ reserved, min, max }) {
  const percent = (n) => `${Math.min((n / max) * 100, 100)}%`
  return (
    <span className={styles.bar} role="img" aria-label={`예약 ${reserved}명, 최소 ${min}명, 최대 ${max}명`}>
      <span className={styles.barFill} style={{ width: percent(reserved), display: 'block' }} />
      <span className={styles.barMin} style={{ left: percent(min) }} />
    </span>
  )
}

/** 예약 목록 표. 누르면 예약 상세(A-31) */
function ReservationTable({ rows }) {
  return (
    <div className={listStyles.tableBox}>
      <table className={listStyles.table}>
        <thead>
          <tr>
            <th scope="col">예약번호</th>
            <th scope="col">신청</th>
            <th scope="col">예약자</th>
            <th scope="col">휴대폰</th>
            <th scope="col" className={listStyles.right}>인원</th>
            <th scope="col">예약상태</th>
            <th scope="col">결제상태</th>
            <th scope="col" className={listStyles.right}>총액</th>
            <th scope="col" className={listStyles.right}>입금</th>
          </tr>
        </thead>
        <tbody>
          {rows.length === 0 && (
            <tr>
              <td colSpan={9} className={listStyles.empty}>
                이 출발건에는 예약이 없습니다.
              </td>
            </tr>
          )}
          {rows.map((r) => (
            <tr key={r.id}>
              <td className="num">
                <Link to={`/admin/reservations/${r.id}`}>{r.reservationNo}</Link>
              </td>
              <td className="num">{formatDateTime(r.requestedAt)}</td>
              <td>{r.bookerName}</td>
              <td className="num">{r.bookerPhone}</td>
              <td className={`${listStyles.right} num`}>{r.paxAdult + r.paxChild + r.paxInfant}</td>
              <td>{RESERVATION_STATUS_LABEL[r.status]}</td>
              <td>{PAYMENT_STATUS_LABEL[r.paymentStatus]}</td>
              <td className={`${listStyles.right} num`}>{formatPrice(r.totalAmount)}</td>
              <td className={`${listStyles.right} num`}>
                {formatPrice(r.paidAmount)}
                {r.extraPaidAmount > 0 && <span className={listStyles.sub}> (추가 {formatPrice(r.extraPaidAmount)})</span>}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/** 여행자 명단 표(인쇄 대상) */
function TravelerTable({ travelers }) {
  return (
    <div className={listStyles.tableBox}>
      <table className={listStyles.table}>
        <thead>
          <tr>
            <th scope="col">#</th>
            <th scope="col">이름</th>
            <th scope="col">연령</th>
            <th scope="col">생년월일</th>
            <th scope="col">성별</th>
            <th scope="col">예약번호</th>
          </tr>
        </thead>
        <tbody>
          {travelers.length === 0 && (
            <tr>
              <td colSpan={6} className={listStyles.empty}>
                명단에 올릴 여행자가 없습니다.
              </td>
            </tr>
          )}
          {travelers.map((t, i) => (
            <tr key={`${t.reservationId}-${i}`}>
              <td className="num">{i + 1}</td>
              <td>{t.name}</td>
              <td>{AGE_TYPE_LABEL[t.ageType]}</td>
              <td className="num">{t.birthDate}</td>
              <td>{GENDER_LABEL[t.gender]}</td>
              <td className="num">{t.reservationNo}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

export { AdminDepartureDetail }
