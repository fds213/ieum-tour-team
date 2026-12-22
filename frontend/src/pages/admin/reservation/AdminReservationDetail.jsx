// A-31 관리자 예약 상세 · A-32 입금 내역
import { useEffect, useState } from 'react'
import { Link, useLocation, useParams } from 'react-router-dom'
import { getAdminReservation, RESERVATION_NOT_FOUND } from '../../../api/reservation.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Notice } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { NotFound } from '../../../components/NotFound.jsx'
import { safeReturnPath } from '../../../layouts/adminAuth.js'
import { koreaToday } from '../../../utils/dates.js'
import { formatBirthDate, formatDate, formatDateTime, formatPhone, formatPrice } from '../../../utils/format.js'
import {
  ADMIN_DEPARTURE_STATUS_LABEL, AGE_TYPE_LABEL, GENDER_LABEL, PAYMENT_METHOD_LABEL, PAYMENT_STATUS_LABEL,
  RESERVATION_CHANNEL_LABEL, RESERVATION_STATUS_LABEL,
} from '../../../utils/labels.js'
import { idParam } from '../../../utils/query.js'
import { AdminPaymentPanel } from './AdminPaymentPanel.jsx'
import { ReservationCancellation } from './ReservationCancellation.jsx'
import { ReservationCompletion } from './ReservationCompletion.jsx'
import { ReservationConfirmation } from './ReservationConfirmation.jsx'
import { detailState } from './cancellation.js'
import { historyEntryView, paymentSchedule, visibleActionNotice } from './detail.js'
import { lastPayment, unconfirmedPayment } from './pendingPayment.js'
import { StatusBadge } from './StatusBadge.jsx'
import { Table } from './Table.jsx'
import styles from './AdminReservationDetail.module.css'

const LIST = '/admin/reservations'

/** 주소의 번호로 예약을 읽고, 검색 조건은 예약 목록에서 왔을 때만 돌려준다. */
export function AdminReservationDetail() {
  const id = idParam(useParams().id)
  const from = safeReturnPath(useLocation().state?.from)
  const back = from?.split(/[?#]/)[0] === LIST ? from : LIST
  if (!id) return <NotFound linkTo={LIST} linkText="예약 목록으로" />
  return <Reservation key={id} id={id} back={back} />
}

/** 같은 예약을 다시 읽을 때만 앞서 받은 내용과 입금 양식을 유지한다. */
function Reservation({ id, back }) {
  const [loaded, setLoaded] = useState({})
  const [retry, setRetry] = useState(0)
  const { pending, blocked } = detailState(loaded, retry)
  const missing = loaded.error?.code === RESERVATION_NOT_FOUND || loaded.error?.status === 404

  // 같은 요청을 다시 보낸 뒤에는 앞선 조회 결과를 무시한다.
  const reload = () => setRetry((n) => n + 1)

  useEffect(() => {
    let ignore = false
    // 조회 도중 다른 탭이 등록을 마치거나 응답을 잃었으면 옛 상세로 양식을 열지 않는다.
    const marker = lastPayment(id)
    const sent = unconfirmedPayment(id)
    getAdminReservation(id)
      .then((data) => {
        if (ignore) return
        if (lastPayment(id) !== marker || unconfirmedPayment(id) !== sent) reload()
        else setLoaded({ retry, data, marker, today: koreaToday() })
      })
      .catch((error) => { if (!ignore) setLoaded((prev) => ({ ...prev, retry, error })) })
    return () => { ignore = true }
  }, [id, retry])

  return (
    <div className={styles.page}>
      <Link className={styles.link} to={back}>← 예약 목록</Link>
      {loaded.data && loaded.error && !pending && (
        <p role="alert" className={styles.failure}>
          최신 내용을 불러오지 못했습니다. <button onClick={reload}>다시 불러오기</button>
        </p>
      )}
      {loaded.data ? <Detail today={loaded.today} reservation={loaded.data} blocked={blocked} reload={reload} marker={loaded.marker} />
        : pending ? <Loading /> : <ErrorMessage error={loaded.error} onRetry={missing ? undefined : reload} />}
    </div>
  )
}

/** 예약 상태와 신청 내역, 입금 내역을 나란히 보여 준다. */
export function Detail({ reservation: r, today = koreaToday(), blocked, reload, marker }) {
  const [actionNotice, setActionNotice] = useState(null)
  const topNotice = visibleActionNotice(actionNotice, r)
  return (
    <>
      <h1>예약 {r.reservationNo}</h1>
      <div className={styles.columns}>
        <div className={styles.lead}>
          <div className={styles.status}>
            <StatusBadge code={r.status} labels={RESERVATION_STATUS_LABEL} />
            <StatusBadge code={r.paymentStatus} labels={PAYMENT_STATUS_LABEL} />
            <span>
              신청 {formatDateTime(r.requestedAt)} · {RESERVATION_CHANNEL_LABEL[r.channel] ?? r.channel}
              {r.confirmedAt && ` · 확정 ${formatDateTime(r.confirmedAt)}`}
            </span>
          </div>
          {topNotice && <Notice tone={topNotice.tone}>{topNotice.text}</Notice>}
          <Summary reservation={r} />
        </div>
        <AdminPaymentPanel reservation={r} blocked={blocked} reload={reload} marker={marker} className={styles.paymentColumn} />
        <div className={styles.rest}>
          <section className={styles.card}>
            <h2 className={styles.cardTitle}>여행자</h2>
            <Table name="여행자" className={styles.travelerTable} columns={['연령', '이름', '생년월일', '성별', '휴대폰', '이메일', '1인 가격']}>
              {r.travelers.map((t, i) => (
                <tr key={i}>
                  <td>{AGE_TYPE_LABEL[t.ageType] ?? t.ageType}</td>
                  <td className={styles.travelerWrap}>{t.name}</td>
                  <td>{t.birthDate ? formatBirthDate(t.birthDate) : '–'}</td>
                  <td>{GENDER_LABEL[t.gender] ?? t.gender}</td>
                  <td className={styles.travelerWrap}>{formatPhone(t.phone) || '–'}</td>
                  <td className={styles.travelerWrap}>{t.email || '–'}</td>
                  <td className={styles.amountCell}>{formatPrice(t.price)}</td>
                </tr>
              ))}
            </Table>
          </section>
          <ReservationConfirmation reservation={r} blocked={blocked} reload={reload} onResult={setActionNotice} />
          <ReservationCompletion key={r.status} reservation={r} today={today} blocked={blocked} reload={reload} onResult={setActionNotice} />
          <ReservationCancellation reservation={r} blocked={blocked} reload={reload} onResult={setActionNotice} />
          <section className={styles.card}>
            <h2 className={styles.cardTitle}>상태 이력</h2>
            {r.statusHistory.length === 0 ? (
              <p className={styles.muted}>상태 이력이 없습니다.</p>
            ) : (
              <ol className={styles.historyList}>
                {r.statusHistory.map((entry, i) => <HistoryEntry key={i} entry={entry} />)}
              </ol>
            )}
          </section>
          {r.memos.length > 0 && (
            <section className={styles.card}>
              <h2 className={styles.cardTitle}>메모</h2>
              <div className={styles.memoList}>
                {r.memos.map((memo) => (
                  <div key={memo.id} className={styles.memoItem}>
                    {formatDateTime(memo.createdAt)} · {memo.adminName}
                    <p className={styles.text}>{memo.content}</p>
                  </div>
                ))}
              </div>
            </section>
          )}
        </div>
      </div>
    </>
  )
}

/** 출발 일정과 예약자 연락처, 결제 방식·기한을 구역별로 나눠 표시한다. */
function Summary({ reservation: r }) {
  const d = r.departure
  const pax = { ADULT: r.paxAdult, CHILD: r.paxChild, INFANT: r.paxInfant }
  const paxText = Object.keys(pax).filter((age) => pax[age]).map((age) => `${AGE_TYPE_LABEL[age] ?? age} ${pax[age]}명`).join(' · ')
  const receipt = r.cashReceiptRequested
  const schedule = paymentSchedule(r)
  return (
    <section className={styles.card}>
      <h2 className={styles.cardTitle}>예약 요약</h2>
      <div className={styles.summaryGroups}>
        <div className={styles.summaryGroup}>
          <h3 className={styles.groupTitle}>상품·출발</h3>
          <dl className={styles.metaList}>
            <dt>상품명</dt>
            <dd>{d.productName}</dd>
            <dt>출발 일정</dt>
            <dd className={styles.departureLine}>
              <span className="num">{formatDate(d.departureDate)} – {formatDate(d.returnDate)}</span>
              <span className={styles.departureStatus}>{ADMIN_DEPARTURE_STATUS_LABEL[d.status] ?? d.status}</span>
              <Link className={styles.link} to={`/admin/departures/${d.id}`}>출발건 상세</Link>
            </dd>
            <dt>인원</dt>
            <dd>{paxText || '–'}</dd>
            {r.options.length > 0 && (
              <>
                <dt>옵션</dt>
                <dd>
                  {r.options.map((o, i) => (
                    <p key={i}>{o.name} · {o.qty}명 × {formatPrice(o.price)} = {formatPrice(o.amount)}</p>
                  ))}
                </dd>
              </>
            )}
          </dl>
        </div>
        <div className={styles.summaryGroup}>
          <h3 className={styles.groupTitle}>예약자</h3>
          <dl className={styles.metaList}>
            <dt>이름</dt>
            <dd>{r.bookerName}</dd>
            <dt>휴대폰</dt>
            <dd className="num">{formatPhone(r.bookerPhone) || '–'}</dd>
            <dt>이메일</dt>
            <dd>{r.bookerEmail || '–'}</dd>
            <dt>고객 요청사항</dt>
            <dd className={styles.text}>{r.customerRequest || '없음'}</dd>
            <dt>현금영수증</dt>
            <dd>{receipt == null ? '기록 없음' : receipt ? '신청' : '미신청'}</dd>
          </dl>
        </div>
        <div className={styles.summaryGroup}>
          <h3 className={styles.groupTitle}>결제 방식·기한</h3>
          <dl className={styles.metaList}>
            <dt>결제 수단</dt>
            <dd>{PAYMENT_METHOD_LABEL[r.paymentMethod ?? 'BANK_TRANSFER'] ?? r.paymentMethod}</dd>
            {schedule.map(({ label, value, numeric }) => (
              <div key={label} className={styles.metaRow}>
                <dt>{label}</dt>
                <dd className={numeric ? 'num' : undefined}>{value}</dd>
              </div>
            ))}
          </dl>
        </div>
      </div>
    </section>
  )
}

/** 변경 전후의 상태와 담당자, 사유를 한 건씩 보여 준다. */
function HistoryEntry({ entry }) {
  const item = historyEntryView(entry)
  const kindClass = item.kindCode === 'STATUS' ? styles.historyKindBooking
    : item.kindCode === 'PAYMENT_STATUS' ? styles.historyKindPayment : styles.historyKindOther
  return (
    <li className={styles.historyItem}>
      <div className={styles.historyMeta}>
        <span className={`${styles.historyKind} ${kindClass}`}>{item.kind}</span>
        <span className="num">{formatDateTime(item.createdAt)}</span>
        <span>· {item.actor}</span>
      </div>
      <div className={styles.historyChange}>
        {item.fromLabel && (
          <>
            <span className={styles.historyFrom}>{item.fromLabel}</span>
            <span className={styles.historyArrow} aria-hidden="true">→</span>
          </>
        )}
        {item.kindCode === 'OTHER' ? (
          <span className={styles.historyTo}>{item.toLabel}</span>
        ) : (
          <StatusBadge code={item.toValue} labels={item.labels} />
        )}
      </div>
      {item.reason && <p className={`${styles.text} ${styles.historyReason}`}>{item.reason}</p>}
    </li>
  )
}
