// A-31 직접 거절·취소와 A-35 환불 양식 연결
import { useLayoutEffect, useRef, useState } from 'react'
import {
  changeAdminReservationStatus, createAdminRefund, REFUND_AMOUNT_CHANGED, RESERVATION_INVALID_STATUS, RESERVATION_REFUND_REQUIRED,
} from '../../../api/reservation.js'
import { Field, Notice, TextArea } from '../../../components/FormField.jsx'
import { formatPrice } from '../../../utils/format.js'
import { canRegisterRefund, checkingCard, directActions } from './cancellation.js'
import { ReservationRefundForm } from './ReservationRefundForm.jsx'
import { finishRefundRequest, startRefundRequest, useRefundRequest } from './refundRequests.js'
import styles from './AdminReservationDetail.module.css'
import buttons from './AdminReservationList.module.css'

const CARD_NOTICE = '카드 결제를 확인한 뒤 처리할 수 있습니다.'

/** 거절·취소가 끝나거나 충돌하면 상세를 다시 읽고, 자동으로 재전송하지 않는다. */
export function ReservationCancellation({ reservation, blocked, reload, onResult }) {
  const [reason, setReason] = useState('')
  const [error, setError] = useState('')
  const [localError, setLocalError] = useState('')
  const [busy, setBusy] = useState(false)
  const [refund, setRefund] = useState(null)
  const [refundDraft, setRefundDraft] = useState(null)
  const [displayedRefund, setDisplayedRefund] = useState(null)
  const input = useRef(null)
  const handledRefund = useRef(null)
  const { id, status, paidAmount } = reservation
  const request = useRefundRequest(id)
  const posting = request?.pendingId != null
  const checking = reservation.cardPayments?.some(checkingCard)
  const waitingForOrders = localError === CARD_NOTICE && !reservation.cardPayments
  const actions = directActions(reservation, blocked || busy || posting || refund?.waiting || waitingForOrders)
  const result = request?.result

  // 응답은 현재 열린 상세에서 처리하고, 서버 상태를 확인할 때까지 이전 화면의 동작을 다시 열지 않는다.
  useLayoutEffect(() => {
    if (posting || !result || result.invalid || result === handledRefund.current) return
    handledRefund.current = result
    onResult?.(result.notice)
    reload()
  }, [result, posting, onResult, reload])

  if (!posting && result && result !== displayedRefund) {
    setDisplayedRefund(result)
    setRefundDraft(null)
    if (result.invalid) {
      if (!refundDraft) setLocalError(result.notice.text)
    } else {
      setLocalError(result.notice.kind === 'error' ? result.notice.text : '')
      setRefund(result.amountChanged && refundDraft ? { ...refundDraft, waiting: true } : null)
    }
  } else if (refund && !blocked && refund.reservation !== reservation) {
    const stillAllowed = canRegisterRefund(reservation, refund.target)
    const sameStatus = refund.reservation.status === status
    setRefund(stillAllowed && (sameStatus || refund.waiting)
      ? { ...refund, reservation, waiting: false }
      : null)
  }

  /** 관리자가 확인한 동작과 사유, 상세에서 본 예약상태를 전송한다. */
  async function submit(target) {
    if (!actions.includes(target)) return
    if (paidAmount > 0) {
      setLocalError('')
      onResult?.(null)
      setRefund({ target, reservation })
      return
    }
    const trimmed = reason.trim()
    if (!trimmed || trimmed.length > 500) {
      setError('사유를 1~500자로 입력해 주세요.')
      input.current.focus()
      return
    }
    const action = target === 'REJECTED' ? '거절' : '취소'
    if (!window.confirm(`예약을 ${action}하고 좌석을 반환하시겠습니까?`)) return
    setBusy(true)
    setLocalError('')
    onResult?.(null)
    try {
      await changeAdminReservationStatus(id, { fromStatus: status, status: target, reason: trimmed })
      onResult?.({
        kind: 'success',
        fromStatus: status,
        targetStatus: target,
        text: `예약을 ${action}하고 좌석을 반환했습니다.`,
      })
    } catch (e) {
      if (e.status === 400) {
        setError(e.fieldErrors?.find((item) => item.field === 'reason')?.reason || e.message)
        return
      }
      let message
      if (e.status === 409 && e.code === 'CARD_PAYMENT_IN_PROGRESS') {
        message = CARD_NOTICE
      } else if (e.code === RESERVATION_REFUND_REQUIRED || e.code === RESERVATION_INVALID_STATUS) {
        message = '예약상태나 받은 돈이 바뀌어 처리하지 않았습니다. 최신 내용을 확인해 주세요.'
        if (e.status === 409 && e.code === RESERVATION_REFUND_REQUIRED) {
          setRefund({ target, reservation, waiting: true, reason: trimmed })
        }
      } else if ([401, 403, 404].includes(e.status)) {
        message = e.message
      } else {
        message = '처리 결과를 확인하지 못했습니다. 예약상태와 이력을 확인해 주세요.'
      }
      setLocalError(message)
      onResult?.({ kind: 'error', activeStatuses: ['REQUESTED', 'CONFIRMED'], text: message })
    } finally {
      setBusy(false)
    }
    reload()
  }

  /** 상세가 갱신되어 양식이 바뀌어도 환불 응답을 받을 때까지 제출을 잠근다. */
  async function submitRefund({ reasonType, reason, cancelFee }) {
    if (blocked || busy || !refund || !canRegisterRefund(reservation, refund.target) || !startRefundRequest(id, id)) return
    const { target } = refund
    const action = target === 'REJECTED' ? '거절' : '취소'
    setRefundDraft({ target, reservation, reasonType, reason })
    setLocalError('')
    onResult?.(null)
    let outcome
    try {
      const { refundAmount } = await createAdminRefund(id, {
        fromStatus: status, status: target, reasonType, reason, expectedPaidTotal: paidAmount, cancelFee,
      })
      const result = refundAmount > 0
        ? `${formatPrice(refundAmount)} 환불을 대기 상태로 등록했습니다.`
        : '전액 수수료로 처리했습니다. 환불액은 0원입니다.'
      outcome = { notice: { kind: 'success', fromStatus: status, targetStatus: target, text: `예약을 ${action}했습니다. ${result}` } }
    } catch (e) {
      let message = e.status >= 400 && e.status < 500
        ? e.message
        : '처리 결과를 확인하지 못했습니다. 예약상태와 이력을 확인해 주세요.'
      const keepForm = e.status === 409 && ['CARD_PARTIAL_CANCEL_UNAVAILABLE', 'CARD_PAYMENT_UNAVAILABLE'].includes(e.code)
      if (keepForm) {
        message = e.code === 'CARD_PARTIAL_CANCEL_UNAVAILABLE'
          ? '카드 결제를 부분취소할 수 없습니다. 수수료를 다시 확인해 주세요.'
          : '카드 결제를 확인하지 못했습니다. 잠시 뒤 다시 제출해 주세요.'
      } else if (e.status === 409 && e.code === 'CARD_PAYMENT_IN_PROGRESS') {
        message = CARD_NOTICE
      }
      outcome = {
        invalid: e.status === 400 || keepForm,
        amountChanged: e.status === 409 && e.code === REFUND_AMOUNT_CHANGED,
        notice: { kind: 'error', activeStatuses: ['REQUESTED', 'CONFIRMED'], text: keepForm ? '' : message },
      }
      if (keepForm) throw new Error(message, { cause: e })
      if (outcome.invalid) throw e
    } finally {
      finishRefundRequest(id, outcome)
    }
  }

  if (!['REQUESTED', 'CONFIRMED'].includes(status)) return null
  const notice = checking || waitingForOrders ? CARD_NOTICE : localError === CARD_NOTICE ? '' : localError
  const title = status === 'REQUESTED' ? '거절·취소' : '취소'
  return (
    <section className={styles.card}>
      <h2 className={styles.cardTitle}>예약 {title}</h2>
      <div className={styles.confirmation}>
        {notice && <Notice>{notice}</Notice>}
        {refund && !refund.waiting && canRegisterRefund(reservation, refund.target) ? (
          <ReservationRefundForm
            key={`${status}:${paidAmount}`}
            reservation={reservation} target={refund.target} blocked={blocked} busy={busy || posting}
            draft={refund} onClose={() => setRefund(null)} onSubmit={submitRefund}
          />
        ) : (
          <>
            {paidAmount === 0 && (
              <Field id="cancelReason" label={`${title} 사유`} required error={error}>
                <TextArea id="cancelReason" ref={input} rows={2} required readOnly={blocked || busy} value={reason}
                  error={error} placeholder="관리자 이력에 남길 사유를 입력해 주세요."
                  onChange={(e) => { setReason(e.target.value); setError('') }} />
              </Field>
            )}
            <div className={styles.actions}>
              {status === 'REQUESTED' && (
                <button type="button" className={buttons.secondary} disabled={!actions.includes('REJECTED')}
                  onClick={() => submit('REJECTED')}>예약 거절</button>
              )}
              <button type="button" className={buttons.secondary} disabled={!actions.includes('CANCELLED')}
                onClick={() => submit('CANCELLED')}>예약 취소</button>
            </div>
          </>
        )}
      </div>
    </section>
  )
}
