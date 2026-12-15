// A-31 관리자 예약 확정
import { useRef, useState } from 'react'
import { changeAdminReservationStatus, RESERVATION_INVALID_STATUS } from '../../../api/reservation.js'
import { Field, Notice, TextArea } from '../../../components/FormField.jsx'
import { confirmationRequest } from './confirmation.js'
import styles from './AdminReservationDetail.module.css'
import buttons from './AdminReservationList.module.css'

/** 상세를 다시 읽는 동안 사유를 유지한다. 충돌한 요청은 새 상태를 보고 직접 제출한다. */
export function ReservationConfirmation({ reservation, blocked, reload, onResult }) {
  const [reason, setReason] = useState('')
  const [error, setError] = useState('')
  const [localError, setLocalError] = useState('')
  const [busy, setBusy] = useState(false)
  const input = useRef(null)

  /** 화면에서 확인한 상태로 한 번만 전송하고, 결과가 불분명할 때도 최신 상세를 읽는다. */
  async function submit(event) {
    event.preventDefault()
    if (busy || blocked) return
    if (!reason.trim() || reason.trim().length > 500) {
      setError('확정 사유를 1~500자로 입력해 주세요.')
      input.current.focus()
      return
    }
    const request = confirmationRequest(reservation, reason, (message) => window.confirm(message))
    if (!request) return
    setBusy(true)
    setLocalError('')
    onResult?.(null)
    try {
      await changeAdminReservationStatus(reservation.id, request)
      onResult?.({ kind: 'success', fromStatus: reservation.status, targetStatus: 'CONFIRMED', text: '예약을 확정했습니다.' })
    } catch (e) {
      if (e.status === 400) {
        setError(e.fieldErrors?.find((item) => item.field === 'reason')?.reason || e.message)
        return
      }
      let message
      if (e.code === RESERVATION_INVALID_STATUS) {
        message = '예약상태나 결제상태가 바뀌어 확정하지 않았습니다. 최신 내용을 확인해 주세요.'
      } else if ([401, 403, 404].includes(e.status)) {
        message = e.message
      } else {
        message = '확정 결과를 확인하지 못했습니다. 예약상태와 이력을 확인해 주세요.'
      }
      setLocalError(message)
      onResult?.({ kind: 'error', activeStatuses: ['REQUESTED'], text: message })
    } finally {
      setBusy(false)
    }
    reload()
  }

  if (reservation.status !== 'REQUESTED') return null
  return (
    <section className={styles.card}>
      <h2 className={styles.cardTitle}>예약 확정</h2>
      <form className={styles.confirmation} onSubmit={submit} noValidate>
        {localError && <Notice>{localError}</Notice>}
        <Field id="confirmReason" label="확정 사유" required error={error}>
          <TextArea id="confirmReason" ref={input} rows={2} required readOnly={busy} value={reason} error={error}
            placeholder="예) 단체 담당자와 입금 일정을 확인했습니다."
            onChange={(e) => { setReason(e.target.value); setError('') }} />
        </Field>
        <button className={buttons.primary} type="submit" disabled={blocked || busy}>
          {busy ? '확정 중…' : '예약 확정'}
        </button>
      </form>
    </section>
  )
}
