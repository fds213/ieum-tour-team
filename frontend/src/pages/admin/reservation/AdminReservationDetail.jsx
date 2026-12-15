// A-31 관리자 예약 상세 · A-32 입금 내역
import { useEffect, useState } from 'react'
import { Link, useLocation, useParams } from 'react-router-dom'
import { getAdminReservation, RESERVATION_NOT_FOUND } from '../../../api/reservation.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { NotFound } from '../../../components/NotFound.jsx'
import { safeReturnPath } from '../../../layouts/adminAuth.js'
import { formatBirthDate, formatDate, formatDateTime, formatPhone, formatPrice } from '../../../utils/format.js'
import {
  ADMIN_DEPARTURE_STATUS_LABEL, AGE_TYPE_LABEL, GENDER_LABEL, PAYMENT_PLAN_LABEL, PAYMENT_STATUS_LABEL,
  RESERVATION_CHANNEL_LABEL, RESERVATION_STATUS_LABEL,
} from '../../../utils/labels.js'
import { idParam } from '../../../utils/query.js'
import { AdminPaymentPanel } from './AdminPaymentPanel.jsx'
import { ReservationCancellation } from './ReservationCancellation.jsx'
import { ReservationConfirmation } from './ReservationConfirmation.jsx'
import { detailState } from './cancellation.js'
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
        else setLoaded({ retry, data, marker })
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
      {loaded.data ? <Detail reservation={loaded.data} blocked={blocked} reload={reload} marker={loaded.marker} />
        : pending ? <Loading /> : <ErrorMessage error={loaded.error} onRetry={missing ? undefined : reload} />}
    </div>
  )
}

/** 예약 상태와 신청 내역, 입금 내역을 나란히 보여 준다. */
function Detail({ reservation: r, blocked, reload, marker }) {
  return (
    <>
      <h1>예약 {r.reservationNo}</h1>
      <div className={styles.columns}>
        <div className={styles.content}>
          <div className={styles.status}>
            <StatusBadge code={r.status} labels={RESERVATION_STATUS_LABEL} />
            <StatusBadge code={r.paymentStatus} labels={PAYMENT_STATUS_LABEL} />
            <span>
              신청 {formatDateTime(r.requestedAt)} · {RESERVATION_CHANNEL_LABEL[r.channel]}
              {r.confirmedAt && ` · 확정 ${formatDateTime(r.confirmedAt)}`}
            </span>
          </div>
          <ReservationConfirmation reservation={r} blocked={blocked} reload={reload} />
          <ReservationCancellation reservation={r} blocked={blocked} reload={reload} />
          <Summary reservation={r} />
          <section>
            <h2>여행자</h2>
            <Table name="여행자" columns={['연령', '이름', '생년월일', '성별', '휴대폰', '이메일', '1인 가격']}>
              {r.travelers.map((t, i) => (
                <tr key={i}>
                  <td>{AGE_TYPE_LABEL[t.ageType]}</td><td className={styles.wrap}>{t.name}</td>
                  <td>{formatBirthDate(t.birthDate)}</td><td>{GENDER_LABEL[t.gender]}</td>
                  <td>{formatPhone(t.phone) || '–'}</td><td className={styles.wrap}>{t.email || '–'}</td>
                  <td>{formatPrice(t.price)}</td>
                </tr>
              ))}
            </Table>
          </section>
          <section>
            <h2>상태 이력</h2>
            <ol>{r.statusHistory.map((entry, i) => <HistoryEntry key={i} entry={entry} />)}</ol>
          </section>
          {r.memos.length > 0 && (
            <section>
              <h2>메모</h2>
              {r.memos.map((memo) => (
                <div key={memo.id}>
                  {formatDateTime(memo.createdAt)} · {memo.adminName}
                  <p className={styles.text}>{memo.content}</p>
                </div>
              ))}
            </section>
          )}
        </div>
        <AdminPaymentPanel reservation={r} blocked={blocked} reload={reload} marker={marker} />
      </div>
    </>
  )
}

/** 연령과 가격이 같은 여행자만 묶고, 실제 총액과 맞을 때만 계산식을 붙인다. */
function totalText({ travelers, options, totalAmount }) {
  const sum = travelers.reduce((n, t) => n + t.price, 0) + options.reduce((n, o) => n + o.amount, 0)
  const total = formatPrice(totalAmount)
  if (sum !== totalAmount) return total
  const groups = Object.groupBy(travelers, (t) => `${AGE_TYPE_LABEL[t.ageType]} ${formatPrice(t.price)}`)
  const parts = Object.entries(groups).map(([label, group]) => group.length > 1 ? `${label} × ${group.length}` : label)
  parts.push(...options.map((o) => `${o.name} ${formatPrice(o.amount)}`))
  return `${total} (${parts.join(' + ')})`
}

/** 결제 방식에 따라 예약금과 기한을 표시한다. */
function planText({ paymentPlan, depositAmount, depositDueAt, balanceDueAt }) {
  const plan = PAYMENT_PLAN_LABEL[paymentPlan]
  const due = depositDueAt && formatDateTime(depositDueAt)
  if (paymentPlan === 'FULL') return plan + (due ? ` · 입금 기한 ${due}` : '')
  return `${plan} · 예약금 ${formatPrice(depositAmount)}` + (due ? ` (기한 ${due})` : '')
    + (balanceDueAt ? ` · 잔금 기한 ${formatDateTime(balanceDueAt)}` : '')
}

/** 출발 일정과 신청 당시의 금액·예약자 정보를 표시한다. */
function Summary({ reservation: r }) {
  const d = r.departure
  const pax = { ADULT: r.paxAdult, CHILD: r.paxChild, INFANT: r.paxInfant }
  const receipt = r.cashReceiptRequested
  return (
    <section>
      <h2>출발건·금액</h2>
      <dl>
        <dt>상품·출발</dt>
        <dd>{d.productName} · {formatDate(d.departureDate)} – {formatDate(d.returnDate)} · {ADMIN_DEPARTURE_STATUS_LABEL[d.status]}</dd>
        <dt>인원</dt>
        <dd>{Object.keys(pax).filter((age) => pax[age]).map((age) => `${AGE_TYPE_LABEL[age]} ${pax[age]}명`).join(' · ')}</dd>
        <dt>총액</dt><dd>{totalText(r)}</dd>
        {r.options.length > 0 && (
          <><dt>옵션</dt><dd>{r.options.map((o, i) => (
            <p key={i}>{o.name} · {o.qty}명 × {formatPrice(o.price)} = {formatPrice(o.amount)}</p>
          ))}</dd></>
        )}
        <dt>결제 방식</dt><dd>{planText(r)}</dd>
        <dt>예약자</dt><dd>{[r.bookerName, formatPhone(r.bookerPhone), r.bookerEmail].filter(Boolean).join(' · ')}</dd>
        <dt>고객 요청사항</dt><dd className={styles.text}>{r.customerRequest || '없음'}</dd>
        <dt>현금영수증</dt><dd>{receipt == null ? '기록 없음' : receipt ? '신청' : '미신청'}</dd>
      </dl>
    </section>
  )
}

/** 변경 전후의 상태와 담당자, 사유를 한 건씩 보여 준다. */
function HistoryEntry({ entry }) {
  const { field, fromValue, toValue, changedByType, changedByName, createdAt, reason } = entry
  const booking = field === 'STATUS'
  const labels = booking ? RESERVATION_STATUS_LABEL : PAYMENT_STATUS_LABEL
  const actor = changedByType === 'ADMIN' ? changedByName || '관리자' : changedByType === 'CUSTOMER' ? '고객' : '시스템'
  return (
    <li>
      {formatDateTime(createdAt)} · {booking ? '예약상태' : '결제상태'} {fromValue && `${labels[fromValue]} → `}{labels[toValue]} · {actor}
      {reason && <p className={styles.text}>{reason}</p>}
    </li>
  )
}
