// A-31 여행완료와 당일 되돌리기
import { useState } from 'react'
import { changeAdminReservationStatus } from '../../../api/reservation.js'
import { CustomerDialog } from '../../../components/CustomerDialog.jsx'
import { Field, TextArea } from '../../../components/FormField.jsx'
import { formatDate } from '../../../utils/format.js'
import { completionAction } from './completion.js'
import styles from './AdminReservationDetail.module.css'
import buttons from './AdminReservationList.module.css'

/** 완료와 되돌리기는 같은 확인 창에서 사유를 받고, 최신 상세를 읽은 뒤에만 다시 연다. */
export function ReservationCompletion({ reservation, today, blocked, reload, onResult }) {
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const target = completionAction(reservation, today)
  if (!target) return null
  if (target === 'PAYMENT_REQUIRED') return <p className={styles.card}>결제완료 뒤 여행완료로 바꿀 수 있습니다.</p>
  const undo = target === 'CONFIRMED'
  const title = undo ? '여행완료 되돌리기' : '여행완료'

  /** 성공·충돌·응답 유실 때 자동 재전송 없이 결과와 상세를 확인한다. */
  async function submit(event) {
    event.preventDefault()
    if (blocked || busy) return
    const reason = event.currentTarget.elements.reason.value.trim()
    if (!reason || reason.length > 500) return setError('사유를 1~500자로 입력해 주세요.')
    setBusy(true)
    onResult(null)
    const fromStatus = reservation.status
    try {
      await changeAdminReservationStatus(reservation.id, { fromStatus, status: target, reason })
      onResult({ kind: 'success', fromStatus, targetStatus: target,
        text: undo ? '예약확정으로 되돌렸습니다.' : '여행완료로 바꿨습니다.' })
    } catch (e) {
      const text = e.status === 409 ? '지금은 처리할 수 없습니다. 최신 상태와 이력을 확인해 주세요.'
        : e.status === 400 ? e.message : '처리 결과를 확인하지 못했습니다. 상태와 이력을 확인해 주세요.'
      onResult({ kind: 'error', activeStatuses: [], text })
    } finally {
      setBusy(false)
      setOpen(false)
      reload()
    }
  }

  return (
    <section className={styles.card}>
      <button type="button" className={buttons.primary} disabled={blocked || busy}
        onClick={() => { setError(''); setOpen(true) }}>{title}</button>
      {open && (
        <CustomerDialog title={title} onDismiss={() => setOpen(false)}>
          <form className={styles.confirmation} onSubmit={submit}>
            <p>예약 {reservation.reservationNo} · 귀국일 {formatDate(reservation.departure.returnDate)}</p>
            <p>{undo ? '예약확정으로 되돌리면 취소·환불과 입금 정정을 다시 할 수 있습니다.'
              : '여행완료로 바꾸면 취소·환불과 입금 정정을 할 수 없습니다. 잘못 바꿨다면 오늘 안에만 되돌릴 수 있습니다.'}</p>
            <Field id="completionReason" label="처리 사유" required error={error}>
              <TextArea data-initial-focus id="completionReason" name="reason" rows={2} required error={error}
                onChange={() => setError('')} readOnly={blocked || busy} />
            </Field>
            <button type="submit" className={buttons.primary} disabled={blocked || busy}>{title} 확인</button>
          </form>
        </CustomerDialog>
      )}
    </section>
  )
}
