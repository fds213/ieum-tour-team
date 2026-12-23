// C-11 예약 신청 완료. 명세: docs/api/reservation.md 「C-11, C-13 예약 상세」 · 모양: docs/ui/customer.md C-11
import { Link, useParams } from 'react-router-dom'
import { formatDateTime, formatPrice } from '../../utils/format.js'
import { PAYMENT_PLAN_LABEL } from '../../utils/labels.js'
import { usePageTitle } from '../../utils/pageTitle.js'
import { memberReservationLink } from '../member/reservationLinks.js'
import { DepartureSummary } from './DepartureSummary.jsx'
import { reservationPaxSummary } from './paxSummary.js'
import { PaymentGuide } from './PaymentGuide.jsx'
import styles from './Reservation.module.css'
import completeStyles from './ReservationComplete.module.css'
import { useReservation } from './reservationAccess.js'
import { ReservationNotReady } from './ReservationNotReady.jsx'
import { Section } from './ReservationSection.jsx'
import { useSiteSettings } from './useSiteSettings.js'

/*
 * 신청 직후 신청서(C-10)가 조회 확인을 두고 이 화면으로 보낸다. 예약 상세(C-13)와 같은 API 를 쓴다.
 * 조회 확인이 없으면(다른 탭·만료) 예약 조회(C-12)로 보낸다.
 */

// 신청 완료 화면
function ReservationComplete() {
  usePageTitle('예약 신청 완료')
  const { reservationNo } = useParams()
  const access = useReservation(reservationNo)
  const settings = useSiteSettings()

  return (
    <div className={styles.container}>
      <meta name="robots" content="noindex, nofollow" />
      {access.status !== 'ready' || settings === undefined ? (
        <ReservationNotReady access={access} />
      ) : (
        <CompleteView reservation={access.reservation} refresh={access.retry} bankAccount={settings?.bankAccount ?? null} />
      )}
    </div>
  )
}

// 접수 안내 · 예약번호 · 입금 안내 · 신청 내용 · 앞으로의 순서
function CompleteView({ reservation, refresh, bankAccount }) {
  const card = reservation.paymentMethod === 'CARD'
  return (
    <div className={styles.stack}>
      <header className={completeStyles.header}>
        <div className={completeStyles.check}>
          <svg
            viewBox="0 0 24 24"
            width="28"
            height="28"
            fill="none"
            stroke="currentColor"
            strokeWidth={2.2}
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
          >
            <path d="m5 12.5 4.5 4.5L19 7.5" />
          </svg>
        </div>
        <h1 className={`${styles.pageTitle} ${completeStyles.title}`}>예약 신청이 접수되었습니다</h1>
        <p className={completeStyles.lead}>담당자가 신청 내용을 확인하고 연락드린 뒤 예약을 확정해 드립니다.</p>
      </header>

      <section aria-label="예약번호" className={completeStyles.numberBox}>
        <p className={completeStyles.numberLabel}>예약번호</p>
        <p className={`${completeStyles.number} ${styles.mono}`}>{reservation.reservationNo}</p>
        <p className={completeStyles.numberNote}>
          비회원으로 신청한 예약은 예약번호와 신청할 때 입력한 휴대폰번호로{' '}
          <Link to="/reservations/lookup">예약 조회</Link>에서 확인할 수 있습니다.
        </p>
        <p className={completeStyles.numberNote}>
          회원으로 신청한 예약은 로그인한 뒤 <Link to={memberReservationLink()}>내 예약</Link>에서 확인할 수 있으며,
          비회원 예약 조회에서는 조회되지 않습니다. 번호를 적어 두세요.
        </p>
      </section>

      <PaymentGuide reservation={reservation} refresh={refresh} bankAccount={bankAccount} />

      <Section title="신청 내용">
        <DepartureSummary departure={reservation.departure} />
        <dl className={completeStyles.facts}>
          <div>
            <dt>인원</dt>
            <dd>{reservationPaxSummary(reservation)}</dd>
          </div>
          <div>
            <dt>결제 방식</dt>
            <dd>{PAYMENT_PLAN_LABEL[reservation.paymentPlan]}</dd>
          </div>
          <div>
            <dt>총 금액</dt>
            <dd className={`${completeStyles.total} num`}>{formatPrice(reservation.totalAmount)}</dd>
          </div>
        </dl>
      </Section>

      <Section title="앞으로의 순서">
        <ol className={completeStyles.steps}>
          <li>담당자가 신청 내용을 확인하고 연락드립니다.</li>
          <li>
            {card
              ? '카드 결제가 승인되면 입금 내역과 결제 상태에 반영됩니다. 예약은 담당자가 확인한 뒤 확정합니다.'
              : '입금 기한까지 위 계좌로 입금해 주세요. 입금이 확인되면 예약이 확정됩니다.'}
          </li>
          <li>
            확정 뒤 여권 정보 등 필요한 내용을 담당자가 따로 안내해 드립니다.
            {reservation.balanceDueAt && (card
              ? ` 잔금 결제 기한은 ${formatDateTime(reservation.balanceDueAt)}입니다.`
              : ' 잔금은 안내된 기한까지 입금해 주세요.')}
          </li>
        </ol>
      </Section>

      <div className={`${styles.buttonRow} ${styles.buttonRowCenter}`}>
        <Link to={`/reservations/${reservation.reservationNo}`} className={styles.primaryButton}>
          예약 내용 보기
        </Link>
        <Link to="/" className={`${styles.outlineButton} ${styles.wideOutline}`}>
          첫 화면으로
        </Link>
      </div>
    </div>
  )
}

export { CompleteView, ReservationComplete }
