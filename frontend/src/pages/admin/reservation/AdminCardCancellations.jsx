// A-35 카드 환불 내역과 테스트 카드 취소 확인
import { useEffect, useId, useRef, useState } from 'react'
import { formatPrice } from '../../../utils/format.js'
import { CARD_CANCELLATION_STATUS_LABEL, PAYMENT_TYPE_LABEL } from '../../../utils/labels.js'
import list from './AdminReservationList.module.css'
import styles from './AdminRefundList.module.css'

/** 목록에서 받은 순서를 유지하고, 완료 탭에서는 내역만 표시한다. */
export function AdminCardCancellations({ row, completed, pendingId, onCancel, onReload }) {
  const [confirming, setConfirming] = useState(false)
  const items = row.cardCancellations ?? []
  const processing = items.some((item) => item.status === 'PROCESSING')
  const remaining = items.reduce((sum, item) => item.status === 'DONE' ? sum : sum + item.amount, 0)
  const blocked = pendingId !== null || processing || remaining === 0

  return (
    <div className={styles.card}>
      <ol aria-label={`환불 ${row.id}번 카드 취소 내역`}>
        {items.map(({ paymentType, amount, status }, index) => (
          <li key={index}>
            <span>{PAYMENT_TYPE_LABEL[paymentType]}</span>
            <strong className="num">{formatPrice(amount)}</strong>
            <span>{CARD_CANCELLATION_STATUS_LABEL[status]}</span>
          </li>
        ))}
      </ol>
      {!completed && <div className={styles.actions}>
        <button type="button" className={list.secondary} onClick={onReload}>새로 보기</button>
        <button type="button" className={list.primary} disabled={blocked}
          aria-label={`환불 ${row.id}번 테스트 카드 취소`} onClick={() => setConfirming(true)}>
          {pendingId === row.id ? '취소 요청 중…' : '테스트 카드 취소'}
        </button>
      </div>}
      {confirming && !blocked && <ConfirmCancellation row={row} remaining={remaining}
        onDismiss={() => setConfirming(false)} onConfirm={() => {
          setConfirming(false)
          onCancel(row.id)
        }} />}
    </div>
  )
}

/** 일부가 끝난 경우 전체 환불액과 이번에 남은 금액을 구분한다. */
function ConfirmCancellation({ row, remaining, onDismiss, onConfirm }) {
  const dialog = useRef(null)
  const titleId = useId()
  useEffect(() => {
    const element = dialog.current
    element.showModal()
    return () => element.close()
  }, [])

  return (
    <dialog ref={dialog} className={styles.dialog} aria-labelledby={titleId} onCancel={onDismiss}>
      <h2 id={titleId}>테스트 카드 취소 확인</h2>
      <dl className={styles.summary}>
        <dt>환불 번호</dt><dd>{row.id}</dd>
        <dt>예약번호</dt><dd>{row.reservationNo}</dd>
        <dt>환불액 합계</dt><dd>{formatPrice(row.refundAmount)}</dd>
        <dt>남은 취소 금액</dt><dd><strong>{formatPrice(remaining)}</strong></dd>
      </dl>
      <p>완료된 건은 건너뛰고 나머지 건의 취소 여부를 먼저 조회합니다.</p>
      <div className={styles.actions}>
        <button type="button" className={list.secondary} onClick={onDismiss}>닫기</button>
        <button type="button" className={list.primary} onClick={onConfirm}>테스트 카드 취소</button>
      </div>
    </dialog>
  )
}
