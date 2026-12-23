// A-31 카드 주문 확인
import { useEffect, useState } from 'react'
import { reconcileAdminCardPayment } from '../../../api/reservation.js'
import { Field, Notice, TextArea } from '../../../components/FormField.jsx'
import { formatDateTime, formatPrice } from '../../../utils/format.js'
import { CARD_PAYMENT_STATUS_LABEL, PAYMENT_TYPE_LABEL } from '../../../utils/labels.js'
import { checkingCard } from './cancellation.js'
import { closeAvailableAt } from './detail.js'
import panel from './AdminPaymentPanel.module.css'
import buttons from './AdminReservationList.module.css'

// false로 바꾸면 「맞지 않는 승인 취소」 단추를 숨기고 시험 상점에서 취소하도록 안내한다.
const UNMATCHED_CANCEL_ENABLED = true

/** 상세 응답의 최신순을 유지하고, 한 번에 한 주문만 다시 조회한다. */
export function AdminCardPayments({ reservation, blocked, reload }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)
  const orders = reservation.cardPayments ?? []

  /** 처리 도중 응답을 놓쳐도 다시 보내기 전에 상세부터 확인한다. */
  async function reconcile(orderId, action, reason, storeChecked) {
    if (busy || blocked) return
    setBusy(true)
    setError(null)
    try {
      await reconcileAdminCardPayment(reservation.id, orderId, action, reason, storeChecked)
    } catch (e) {
      const text = e.status >= 400 && e.status < 500 ? e.message
        : '처리 결과를 확인하지 못했습니다. 최신 주문 상태와 재조회 기록을 확인해 주세요.'
      setError({ orderId, text })
    } finally {
      reload()
      setBusy(false)
    }
  }

  return (
    <>
      <p className={panel.hint}>카드 예약은 입금을 직접 등록하지 않습니다.</p>
      {busy && <Notice tone="info">카드 결제를 확인하고 있습니다.</Notice>}
      {orders.map((order) => (
        <article className={panel.order} key={order.orderId}>
          <div className={panel.amountRow}>
            <strong>{PAYMENT_TYPE_LABEL[order.paymentType]} · {formatPrice(order.amount)}</strong>
            <strong className={checkingCard(order) ? panel.attention : undefined}>
              {CARD_PAYMENT_STATUS_LABEL[order.status] ?? order.status}
            </strong>
          </div>
          <p>주문번호 {order.orderId}</p>
          {order.resultCode && <p>이유 코드 {order.resultCode}</p>}
          <p>승인 시작 {formatDateTime(order.confirmStartedAt)}</p>
          {order.approvedAt && <p>승인 시각 {formatDateTime(order.approvedAt)}</p>}
          {order.reconciledAt && (
            <div className={panel.review}>
              <p>재조회 {order.reconciledByName} · {formatDateTime(order.reconciledAt)}</p>
              {order.resultCode?.startsWith('STORE_CHECKED_') && <p>시험 상점을 확인하고 거래 없음으로 끝냈습니다.</p>}
              <p>{order.reconcileReason}</p>
            </div>
          )}
          {checkingCard(order) && error?.orderId === order.orderId && <Notice>{error.text}</Notice>}
          {checkingCard(order) && (
            <OrderActions key={`${order.status}:${order.resultCode}:${order.reconciledAt}`} order={order}
              disabled={busy || blocked} onSubmit={reconcile} />
          )}
        </article>
      ))}
    </>
  )
}

/** 화면을 열어 둔 채 한 시간이 지나도 거래 없음 확인란을 열 수 있게 한다. */
function OrderActions({ order, disabled, onSubmit }) {
  const deadline = closeAvailableAt(order)
  const [canClose, setCanClose] = useState(() => deadline !== null && Date.now() >= deadline)
  const [reason, setReason] = useState('')
  const [confirmed, setConfirmed] = useState(false)
  const mismatch = order.status === 'CHECK_REQUIRED' && order.resultCode === 'RESULT_MISMATCH'
  const id = `cardReason-${order.orderId}`
  const trimmed = reason.trim()
  const error = trimmed.length > 500 ? '500자 이내로 입력해 주세요.' : undefined
  const invalid = !trimmed || !!error

  useEffect(() => {
    if (deadline === null || canClose) return
    const timer = setTimeout(() => setCanClose(true), deadline - Date.now())
    return () => clearTimeout(timer)
  }, [deadline, canClose])

  /** 거래 없음 확인은 이번 요청에만 실어 보내고, 승인 취소는 전액 취소임을 한 번 더 알린다. */
  function submit(action) {
    if (disabled || invalid || (action === 'CLOSE_NOT_FOUND' && !confirmed)) return
    if (action === 'CANCEL_UNMATCHED' && !window.confirm('입금으로 기록되지 않은 승인을 전액 취소합니다.')) return
    setConfirmed(false)
    onSubmit(order.orderId, action, trimmed, action === 'CLOSE_NOT_FOUND' ? confirmed : undefined)
  }

  return (
    <>
      {order.status === 'CONFIRMING' && <p>승인 시작 후 2분이 지나야 재조회 기록이 남습니다.</p>}
      <Field id={id} label="처리 사유" required hint="앞뒤 공백을 제외하고 1~500자" error={error}>
        <TextArea id={id} rows={2} required value={reason} disabled={disabled} error={error}
          onChange={(e) => setReason(e.target.value)} />
      </Field>
      {canClose && (
        <label>
          <input type="checkbox" checked={confirmed} disabled={disabled} onChange={(e) => setConfirmed(e.target.checked)} />
          시험 상점의 거래내역에 이 주문번호로 승인된 거래가 없는 것을 확인했습니다.
        </label>
      )}
      <div className={buttons.actions}>
        <button type="button" className={buttons.primary} disabled={disabled || invalid}
          onClick={() => submit('CHECK')}>다시 조회</button>
        {UNMATCHED_CANCEL_ENABLED && mismatch && (
          <button type="button" className={buttons.secondary} disabled={disabled || invalid}
            onClick={() => submit('CANCEL_UNMATCHED')}>맞지 않는 승인 취소</button>
        )}
        {canClose && (
          <button type="button" className={buttons.secondary} disabled={disabled || invalid || !confirmed}
            onClick={() => submit('CLOSE_NOT_FOUND')}>거래 없음으로 끝내기</button>
        )}
      </div>
      {mismatch && (
        <p className={panel.hint}>{UNMATCHED_CANCEL_ENABLED
          ? '취소 후에도 상태가 그대로면 5분이 지난 뒤 다시 눌러 주세요.'
          : '결제 내용이 주문과 달라 입금에 넣지 않았습니다. 시험 상점에서 이 결제를 전액 취소한 뒤 다시 조회해 주세요.'}</p>
      )}
    </>
  )
}
