// 신청 완료(C-11)·예약 상세(C-13) 결제 안내. 명세: docs/api/reservation.md 1.5·1.7
import { formatDateTime, formatPrice } from '../../utils/format.js'
import { PAYMENT_TYPE_LABEL } from '../../utils/labels.js'
import { CardPaymentGuide } from './CardPaymentGuide.jsx'
import styles from './Reservation.module.css'

/**
 * 카드 결제는 다음 입금이 없어도 확인 중인 주문이 있을 수 있다.
 * bankAccount 는 사이트 설정(GET /api/site-settings)의 { bankName, accountNo, accountHolder } 또는 null(불러오지 못했거나 비어 있음).
 */
function PaymentGuide({ reservation, member = false, refresh, bankAccount, heading: Heading = 'h2' }) {
  const { nextPayment, requestedAt, bookerName: depositorName, paymentMethod } = reservation
  if (paymentMethod === 'CARD') {
    return <CardPaymentGuide key={reservation.reservationNo} reservation={reservation} member={member} refresh={refresh} heading={Heading} />
  }
  if (!nextPayment) return null
  const show48Hours = nextPayment.amount > 0 && nextPayment.paymentType !== 'BALANCE'
    && Date.parse(nextPayment.dueAt) - Date.parse(requestedAt) === 48 * 60 * 60 * 1000
  return (
    <section aria-labelledby="payment-guide-title" className={styles.payment}>
      <Heading id="payment-guide-title" className={styles.paymentTitle}>
        {PAYMENT_TYPE_LABEL[nextPayment.paymentType]} 입금 안내
      </Heading>
      <p className={`${styles.paymentAmount} num`}>{formatPrice(nextPayment.amount)}</p>
      <p className={styles.paymentDue}>
        {show48Hours && '신청 뒤 48시간 이내 입금해 주세요. 마감은 '}
        <strong>{formatDateTime(nextPayment.dueAt)}</strong>{show48Hours ? '입니다.' : '까지 입금해 주세요.'}
      </p>
      <dl className={styles.paymentFacts}>
        {bankAccount ? (
          <>
            <div>
              <dt>입금 계좌</dt>
              <dd className={styles.paymentAccount}>
                {bankAccount.bankName} {bankAccount.accountNo}
              </dd>
            </div>
            <div>
              <dt>예금주</dt>
              <dd>{bankAccount.accountHolder}</dd>
            </div>
          </>
        ) : (
          <div>
            <dt>입금 계좌</dt>
            <dd>담당자가 따로 안내해 드립니다.</dd>
          </div>
        )}
        <div>
          <dt>입금자명</dt>
          <dd>
            <strong>{depositorName}</strong> (예약자 이름으로 입금해 주세요)
          </dd>
        </div>
      </dl>
      {nextPayment.paymentType !== 'BALANCE' && (
        <p className={styles.paymentNote}>기한까지 입금이 확인되지 않으면 잡아 둔 자리가 풀릴 수 있습니다.</p>
      )}
    </section>
  )
}

export { PaymentGuide }
