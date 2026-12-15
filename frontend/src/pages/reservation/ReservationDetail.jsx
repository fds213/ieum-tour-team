// C-13 예약 상세. 명세: docs/api/reservation.md 「C-11, C-13 예약 상세」 · 모양: docs/ui/customer.md C-13
import { Link, useParams } from 'react-router-dom'
import { cancelRequestEnabled } from '../../api/reservation.js'
import { Notice } from '../../components/FormField.jsx'
import { RichText } from '../../components/RichText.jsx'
import { AGE_TYPES } from '../../utils/estimate.js'
import { formatBirthDate, formatDateOfDateTime, formatDateTime, formatPrice } from '../../utils/format.js'
import { AGE_TYPE_LABEL, GENDER_LABEL, PAYMENT_PLAN_LABEL, PAYMENT_TYPE_LABEL } from '../../utils/labels.js'
import { usePageTitle } from '../../utils/pageTitle.js'
import { DepartureSummary } from './DepartureSummary.jsx'
import { PaymentGuide } from './PaymentGuide.jsx'
import styles from './Reservation.module.css'
import detailStyles from './ReservationDetail.module.css'
import { useReservation } from './reservationAccess.js'
import { ReservationNotReady } from './ReservationNotReady.jsx'
import { DefinitionList } from './ReservationSection.jsx'
import { PaymentStatusBadge, ReservationStatusBadge } from './StatusBadge.jsx'
import { useSiteSettings } from './useSiteSettings.js'

/*
 * 조회 확인이 없으면 예약 조회(C-12)로 보낸다(reservationAccess.js). 상태·금액·다음 입금은 서버가 정한 값을 그대로 보인다.
 */

// 예약 상세 화면
function ReservationDetail() {
  usePageTitle('예약 내용')
  const { reservationNo } = useParams()
  const access = useReservation(reservationNo)
  const settings = useSiteSettings()

  return (
    <div className={detailStyles.page}>
      <meta name="robots" content="noindex, nofollow" />
      {access.status !== 'ready' || settings === undefined ? (
        <ReservationNotReady access={access} />
      ) : (
        <DetailView reservation={access.reservation} bankAccount={settings?.bankAccount ?? null} />
      )}
    </div>
  )
}

// 카드를 나누지 않고 한 장 안에서 위에서 아래로 읽는다. 넓은 화면은 두 줄: 왼쪽 [예약번호 · 신청 현황 · 여행자 · 예약자],
// 오른쪽 [여행 정보 · 금액 · 취소 규정]. 좁은 화면은 한 줄로 예약번호 · 신청 현황 · 여행 정보 · 금액 · 여행자 · 예약자 · 취소 규정.
// 입금 내역(#372)은 금액 줄 안에서 늘어난다.
function DetailView({ reservation, bankAccount }) {
  return (
    <div className={detailStyles.stack}>
      <div className={detailStyles.sheet}>
        <div className={detailStyles.column}>
          <header className={`${detailStyles.row} ${detailStyles.o1}`}>
            <p className={detailStyles.rowTitle}>예약번호</p>
            <h1 className={`${styles.pageTitle} ${detailStyles.number} ${styles.mono}`}>{reservation.reservationNo}</h1>
          </header>

          <Row order="o2" title="신청 현황">
            <div className={detailStyles.badges}>
              <ReservationStatusBadge status={reservation.status} />
              <PaymentStatusBadge status={reservation.paymentStatus} />
            </div>
            <p className={detailStyles.times}>
              신청 {formatDateTime(reservation.requestedAt)}
              {reservation.confirmedAt && ` · 확정 ${formatDateTime(reservation.confirmedAt)}`}
            </p>
            <StatusNotice reservation={reservation} />
            <PaymentGuide
              nextPayment={reservation.nextPayment}
              bankAccount={bankAccount}
              depositorName={reservation.bookerName}
            />
          </Row>

          <Row order="o5" title="여행자">
            <ul className={detailStyles.travelers}>
              {reservation.travelers.map((traveler, i) => (
                <li key={i}>
                  <span className={detailStyles.travelerAge}>{AGE_TYPE_LABEL[traveler.ageType]}</span>
                  <span className={detailStyles.travelerName}>{traveler.name}</span>
                  <span className={`${detailStyles.travelerFacts} num`}>
                    {formatBirthDate(traveler.birthDate)} · {GENDER_LABEL[traveler.gender]}
                  </span>
                </li>
              ))}
            </ul>
            <p className={detailStyles.passportNote}>여권 정보는 예약이 확정된 뒤 담당자가 따로 연락드려 받습니다.</p>
          </Row>

          <Row order="o6" title="예약자">
            <DefinitionList
              rows={[
                ['이름', reservation.bookerName],
                ['휴대폰', <span className="num">{reservation.bookerPhone}</span>],
                ['이메일', reservation.bookerEmail],
                ...(reservation.customerRequest ? [['요청사항', reservation.customerRequest]] : []),
              ]}
            />
          </Row>
        </div>
        <div className={detailStyles.column}>
          <Row order="o3" title="여행 정보">
            <DepartureSummary departure={reservation.departure} />
            <p className={detailStyles.pax}>{paxText(reservation)}</p>
          </Row>

          <Row order="o4" title="금액">
            <AmountTable reservation={reservation} />
          </Row>

          {reservation.cancelPolicyHtml && (
            <Row order="o7" title="취소·환불 규정">
              <details className={detailStyles.policy}>
                <summary>규정 펼쳐 보기</summary>
                <RichText html={reservation.cancelPolicyHtml} className={styles.richSmall} />
              </details>
            </Row>
          )}
        </div>
      </div>

      <div className={styles.buttonRow}>
        {cancelRequestEnabled && reservation.cancelable && (
          <Link to={`/reservations/${reservation.reservationNo}/cancel`} className={detailStyles.cancelButton}>
            취소 요청하기
          </Link>
        )}
        <Link to="/products" className={styles.outlineButton}>
          다른 여행 보기
        </Link>
      </div>
    </div>
  )
}

// 한 장 안의 한 항목: 왼쪽(좁으면 위) 이름, 오른쪽 내용
function Row({ title, order, children }) {
  return (
    <section className={`${detailStyles.row} ${detailStyles[order]}`}>
      <h2 className={detailStyles.rowTitle}>{title}</h2>
      <div className={detailStyles.rowBody}>{children}</div>
    </section>
  )
}

// 지금 상태를 한 문장으로 알린다. 서버가 정한 상태·시각을 그대로 풀어 쓴다
function StatusNotice({ reservation }) {
  switch (reservation.status) {
    case 'REQUESTED':
      return <Notice tone="info">신청이 접수되었습니다. 담당자가 내용을 확인하고 연락드린 뒤 예약을 확정합니다.</Notice>
    case 'CANCEL_REQUESTED':
      return (
        <Notice tone="info">
          <strong>취소 요청이 접수되었습니다.</strong>{' '}
          {reservation.cancelRequestedAt && `접수 시각 ${formatDateTime(reservation.cancelRequestedAt)}. `}
          담당자가 확인한 뒤 취소 수수료와 환불 금액을 안내해 드립니다.
          {reservation.cancelReason && <span className={styles.noticeReason}>사유: {reservation.cancelReason}</span>}
        </Notice>
      )
    case 'CANCELLED':
      return <Notice tone="info">취소가 완료된 예약입니다.</Notice>
    case 'REJECTED':
      return <Notice>죄송합니다. 이 예약은 진행할 수 없습니다. 자세한 내용은 상담 전화로 문의해 주세요.</Notice>
    default:
      return null
  }
}

/** 인원 한 줄. "성인 2명 · 유아 1명" */
function paxText(reservation) {
  return [
    ['ADULT', reservation.paxAdult],
    ['CHILD', reservation.paxChild],
    ['INFANT', reservation.paxInfant],
  ]
    .filter(([, count]) => count > 0)
    .map(([ageType, count]) => `${AGE_TYPE_LABEL[ageType]} ${count}명`)
    .join(' · ')
}

// 연령별 가격 × 인원, 총액, 결제 방식, 입금 내역
function AmountTable({ reservation }) {
  const lines = AGE_TYPES.flatMap((ageType) => {
    const group = reservation.travelers.filter((t) => t.ageType === ageType)
    return group.length > 0 ? [{ ageType, count: group.length, price: group[0].price }] : []
  })
  return (
    <div className={detailStyles.amount}>
      <ul className={detailStyles.amountLines}>
        {lines.map((line) => (
          <li key={line.ageType}>
            <span>
              {AGE_TYPE_LABEL[line.ageType]} {formatPrice(line.price)} × {line.count}
            </span>
            <span className="num">{formatPrice(line.price * line.count)}</span>
          </li>
        ))}
      </ul>
      <div className={detailStyles.amountTotal}>
        <span>총 금액</span>
        <span className="num">{formatPrice(reservation.totalAmount)}</span>
      </div>
      <dl className={detailStyles.amountFacts}>
        <div>
          <dt>결제 방식</dt>
          <dd>{PAYMENT_PLAN_LABEL[reservation.paymentPlan]}</dd>
        </div>
        {reservation.paymentPlan === 'DEPOSIT' && (
          <>
            <div>
              <dt>예약금</dt>
              <dd className="num">{formatPrice(reservation.depositAmount)}</dd>
            </div>
            {reservation.balanceDueAt && (
              <div>
                <dt>잔금 기한</dt>
                <dd className="num">{formatDateOfDateTime(reservation.balanceDueAt)}</dd>
              </div>
            )}
          </>
        )}
        <div>
          <dt>입금 확인된 금액</dt>
          <dd className={`${detailStyles.paid} num`}>{formatPrice(reservation.paidAmount)}</dd>
        </div>
      </dl>
      {reservation.payments.length > 0 && (
        <ul className={detailStyles.payments}>
          {reservation.payments.map((payment, i) => (
            <li key={i}>
              <span>
                {PAYMENT_TYPE_LABEL[payment.paymentType]} 입금 · {formatDateTime(payment.paidAt)}
              </span>
              <span className="num">{formatPrice(payment.amount)}</span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

export { ReservationDetail }
