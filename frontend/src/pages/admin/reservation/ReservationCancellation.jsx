// A-31 받은 돈이 없는 예약의 직접 거절·취소
import { useRef, useState } from 'react'
import {
  changeAdminReservationStatus, RESERVATION_INVALID_STATUS, RESERVATION_REFUND_REQUIRED,
} from '../../../api/reservation.js'
import { Field, Notice, TextArea } from '../../../components/FormField.jsx'
import { directActions } from './cancellation.js'
import styles from './AdminReservationDetail.module.css'
import buttons from './AdminReservationList.module.css'

/** 거절·취소가 끝나거나 충돌하면 상세를 다시 읽고, 자동으로 재전송하지 않는다. */
export function ReservationCancellation({ reservation, blocked, reload, onResult }) {
  const [reason, setReason] = useState('')
  const [error, setError] = useState('')
  const [localError, setLocalError] = useState('')
  const [busy, setBusy] = useState(false)
  const input = useRef(null)
  const actions = directActions(reservation, blocked || busy)
  const { id, status, paidAmount } = reservation

  /** 관리자가 확인한 동작과 사유, 상세에서 본 예약상태를 전송한다. */
  async function submit(target) {
    if (!actions.includes(target)) return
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
      if (e.code === RESERVATION_REFUND_REQUIRED || e.code === RESERVATION_INVALID_STATUS) {
        message = '예약상태나 받은 돈이 바뀌어 처리하지 않았습니다. 최신 내용을 확인해 주세요.'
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

  if (!['REQUESTED', 'CONFIRMED'].includes(status)) return null
  const title = status === 'REQUESTED' ? '거절·취소' : '취소'
  return (
    <section className={styles.card}>
      <h2 className={styles.cardTitle}>예약 {title}</h2>
      <div className={styles.confirmation}>
        {localError && <Notice>{localError}</Notice>}
        {paidAmount > 0 ? <p>받은 돈이 있어 환불 처리가 필요합니다.</p> : (
          <>
            <Field id="cancelReason" label={`${title} 사유`} required error={error}>
              <TextArea id="cancelReason" ref={input} rows={2} required readOnly={blocked || busy} value={reason}
                error={error} placeholder="관리자 이력에 남길 사유를 입력해 주세요."
                onChange={(e) => { setReason(e.target.value); setError('') }} />
            </Field>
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
