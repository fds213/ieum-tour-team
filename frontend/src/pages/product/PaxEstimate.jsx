// C-04 상품 상세 — 인원 선택과 예상 금액(총액·예약금), 「예약 신청하기」. 명세: docs/api/product.md 「C-04 출발일」 인원 선택·예상 금액
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { AGE_TYPES, canAddPax, canRemovePax, estimateAmount, MAX_TOTAL_AMOUNT, totalPax } from '../../utils/estimate.js'
import { formatPrice, formatPriceOrFree } from '../../utils/format.js'
import { AGE_TYPE_LABEL } from '../../utils/labels.js'
import styles from './PaxEstimate.module.css'
import { formatDepartureBookingCount } from './departureBookingCount.js'

/**
 * 고른 출발건의 연령별 인원(＋/－)과 예상 금액. 고른 출발건이 바뀌면 부모(DepartureCalendar)가 key 를 바꿔 처음부터 다시 그린다.
 * 계산 규칙은 src/utils/estimate.js(예약금 규칙 — docs/api/product.md 「C-04 상품 상세」). 실제 금액은 신청할 때 서버가 정한다.
 * departure: 출발건 한 줄(ProductDeparture) · depositRule: { depositType, depositAmount, depositRate } · balanceDueDays: 잔금은 출발 며칠 전까지
 */
function PaxEstimate({ departure, depositRule, balanceDueDays }) {
  const [pax, setPax] = useState({ ADULT: 1, CHILD: 0, INFANT: 0 })
  const change = (ageType, delta) => setPax((current) => ({ ...current, [ageType]: current[ageType] + delta }))
  return (
    <PaxEstimateForm
      departure={departure}
      depositRule={depositRule}
      balanceDueDays={balanceDueDays}
      pax={pax}
      onPaxChange={change}
    />
  )
}

// 선택한 인원에 따라 예상 금액과 신청 가능 여부를 표시한다.
function PaxEstimateForm({ departure, depositRule, balanceDueDays, pax, onPaxChange }) {
  const estimate = estimateAmount(departure.prices, pax, depositRule)
  const overLimit = estimate.totalAmount > MAX_TOTAL_AMOUNT
  const bookingCount = formatDepartureBookingCount(departure)
  const atCapacity = departure.remainingPax != null && totalPax(pax) >= departure.remainingPax

  // 예약 신청서(C-10)로 넘기는 주소 — 명세 「C-04 출발일」 예약하기
  const reserveHref = `/reservations/new?departureId=${departure.id}&adult=${pax.ADULT}&child=${pax.CHILD}&infant=${pax.INFANT}`

  return (
    <div>
      <ul className={styles.ageList}>
        {AGE_TYPES.map((ageType) => {
          const price = departure.prices.find((p) => p.ageType === ageType)
          if (!price) return null
          const label = AGE_TYPE_LABEL[ageType]
          return (
            <li key={ageType} className={styles.ageRow}>
              <div>
                <p className={styles.ageLabel}>
                  {label} <span className="num">{formatPriceOrFree(price.price)}</span>
                </p>
                {price.ageRuleText && <p className={styles.ageRule}>{price.ageRuleText}</p>}
              </div>
              <div className={styles.stepper}>
                <StepButton
                  label={`${label} 한 명 빼기`}
                  disabled={!canRemovePax(pax, ageType)}
                  onClick={() => onPaxChange(ageType, -1)}
                >
                  −
                </StepButton>
                <output aria-label={`${label} 인원`} className={`${styles.count} num`}>
                  {pax[ageType]}
                </output>
                <StepButton
                  label={`${label} 한 명 더하기`}
                  disabled={!canAddPax(departure.prices, pax, ageType, departure.remainingPax)}
                  onClick={() => onPaxChange(ageType, 1)}
                >
                  +
                </StepButton>
              </div>
            </li>
          )
        })}
      </ul>
      {bookingCount && <p className={styles.seatNote}>{bookingCount}</p>}
      {atCapacity && <p className={styles.seatNote} role="status">이 출발편은 인원을 더 선택할 수 없습니다.</p>}

      <dl className={styles.estimate}>
        <div>
          <dt>예상 총액</dt>
          <dd className={`${styles.total} num`}>{formatPrice(estimate.totalAmount)}</dd>
        </div>
        <div>
          <dt>
            예약금{' '}
            <span className={styles.depositRule}>
              {depositRule.depositType === 'RATE'
                ? `총액의 ${depositRule.depositRate}%`
                : `1인 ${formatPrice(depositRule.depositAmount ?? 0)}`}
            </span>
          </dt>
          <dd className={`${styles.deposit} num`}>{formatPrice(estimate.depositAmount)}</dd>
        </div>
        <p className={styles.estimateNote}>
          전액을 한 번에 내거나, 예약금을 먼저 내고 잔금을 출발 {balanceDueDays}일 전까지 낼 수 있습니다. 실제 금액은
          신청할 때 확정됩니다.
        </p>
      </dl>

      {overLimit ? (
        <>
          <p role="alert" className={styles.limitNotice}>
            예약 총액이 {formatPrice(MAX_TOTAL_AMOUNT)}을 넘어 신청할 수 없습니다. 인원을 줄여 주세요.
          </p>
          <button type="button" className={styles.reserveButton} disabled>
            예약 신청하기
          </button>
        </>
      ) : (
        <>
          <Link to={reserveHref} className={styles.reserveButton}>
            예약 신청하기
          </Link>
          <p className={styles.reserveNote}>신청 뒤 담당자가 확인하고 예약을 확정해 드립니다.</p>
        </>
      )}
    </div>
  )
}

// 인원 ＋/－ 단추
function StepButton({ label, disabled, onClick, children }) {
  return (
    <button type="button" aria-label={label} disabled={disabled} onClick={onClick} className={styles.stepButton}>
      {children}
    </button>
  )
}

export { PaxEstimate, PaxEstimateForm }
