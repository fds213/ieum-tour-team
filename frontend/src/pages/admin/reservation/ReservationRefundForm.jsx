// A-35 예약 상세에서 여는 환불 등록
import { useEffect, useRef, useState } from 'react'
import { Field, Notice, TextArea, TextInput } from '../../../components/FormField.jsx'
import { RichText } from '../../../components/RichText.jsx'
import { formatDate, formatPrice } from '../../../utils/format.js'
import { REFUND_REASON_TYPE_LABEL, RESERVATION_STATUS_LABEL } from '../../../utils/labels.js'
import styles from './AdminReservationDetail.module.css'
import buttons from './AdminReservationList.module.css'

const DIRECT_REASON_TYPES = ['CUSTOMER', 'AGENCY', 'ETC']

/** 확인한 상세의 상태와 입금액으로 거절·취소 및 환불을 함께 제출한다. */
export function ReservationRefundForm({ reservation, target, blocked, busy, draft, onClose, onSubmit }) {
  const [reasonType, setReasonType] = useState(draft.reasonType ?? '')
  const [reason, setReason] = useState(draft.reason ?? '')
  const [fee, setFee] = useState('')
  const [errors, setErrors] = useState({})
  const heading = useRef(null)
  const { reservationNo, departure, status, paidAmount, totalAmount, cancelPolicyHtml } = reservation
  const feeFree = target === 'REJECTED' || reasonType === 'AGENCY'
  const cancelFee = feeFree ? 0 : /^\d+$/.test(fee) ? Number(fee) : NaN
  const validFee = Number.isSafeInteger(cancelFee) && cancelFee <= paidAmount
  const action = target === 'REJECTED' ? '거절' : '취소'

  useEffect(() => { heading.current.focus() }, [])

  /** 현재 확인한 수수료와 사유를 검증하고 최신 상세가 필요하면 다시 읽는다. */
  async function submit(event) {
    event.preventDefault()
    if (blocked || busy) return
    const trimmed = reason.trim()
    const invalid = {}
    if (!reasonType) invalid.reasonType = '사유 유형을 선택해 주세요.'
    if (!trimmed || trimmed.length > 500) invalid.reason = '사유를 1~500자로 입력해 주세요.'
    if (!validFee) invalid.cancelFee = `0원부터 ${formatPrice(paidAmount)}까지 정수로 입력해 주세요.`
    setErrors(invalid)
    if (Object.keys(invalid).length) return

    try {
      await onSubmit({ reasonType, reason: trimmed, cancelFee })
    } catch (e) {
      const fieldErrors = Object.fromEntries((e.fieldErrors ?? []).map(({ field, reason }) => [field, reason]))
      const formErrors = Object.entries(fieldErrors)
        .filter(([field]) => !['reasonType', 'reason', 'cancelFee'].includes(field))
        .map(([, reason]) => reason)
      setErrors({ ...fieldErrors, form: formErrors.join(' ') || (!Object.keys(fieldErrors).length ? e.message : '') })
    }
  }

  return (
    <form className={styles.confirmation} aria-labelledby="refundTitle" noValidate onSubmit={submit}>
      <h3 id="refundTitle" ref={heading} tabIndex={-1}>환불 등록</h3>
      <dl className={styles.metaList}>
        <dt>예약번호</dt><dd>{reservationNo}</dd>
        <dt>출발일</dt><dd>{formatDate(departure.departureDate)}</dd>
        <dt>현재 상태</dt><dd>{RESERVATION_STATUS_LABEL[status]}</dd>
        <dt>변경할 상태</dt><dd>{RESERVATION_STATUS_LABEL[target]}</dd>
        <dt>총액</dt><dd>{formatPrice(totalAmount)}</dd>
        <dt>받은 돈</dt><dd>{formatPrice(paidAmount)}</dd>
      </dl>
      <div className={styles.refundPolicy}>
        <h4>취소·환불 규정</h4>
        {cancelPolicyHtml ? <RichText html={cancelPolicyHtml} /> : <p>미등록</p>}
      </div>
      {errors.form && <Notice>{errors.form}</Notice>}
      <Field id="refundReasonType" label="사유 유형" required error={errors.reasonType}>
        <select id="refundReasonType" className={styles.refundSelect} required disabled={blocked || busy}
          aria-invalid={!!errors.reasonType} aria-describedby={errors.reasonType ? 'refundReasonType-error' : undefined}
          value={reasonType} onChange={(event) => { setReasonType(event.target.value); setFee(''); setErrors({}) }}>
          <option value="">선택해 주세요</option>
          {DIRECT_REASON_TYPES.map((value) => <option key={value} value={value}>{REFUND_REASON_TYPE_LABEL[value]}</option>)}
        </select>
      </Field>
      <Field id="refundReason" label="처리 사유" required error={errors.reason}>
        <TextArea id="refundReason" rows={2} required readOnly={blocked || busy} value={reason} error={errors.reason}
          onChange={(event) => { setReason(event.target.value); setErrors({ ...errors, reason: '', form: '' }) }} />
      </Field>
      <Field id="refundFee" label="수수료(원)" required error={errors.cancelFee}
        hint={feeFree ? '거절과 여행사 사정 취소는 수수료가 0원입니다.' : undefined}>
        <TextInput id="refundFee" inputMode="numeric" required readOnly={feeFree || blocked || busy}
          value={feeFree ? '0' : fee} error={errors.cancelFee}
          onChange={(event) => { setFee(event.target.value); setErrors({ ...errors, cancelFee: '', form: '' }) }} />
      </Field>
      <output htmlFor="refundFee">환불액 {validFee ? formatPrice(paidAmount - cancelFee) : '–'}</output>
      <div className={styles.actions}>
        <button type="button" className={buttons.secondary} disabled={busy} onClick={onClose}>닫기</button>
        <button type="submit" className={buttons.secondary} disabled={blocked || busy}>
          {busy ? '처리 중…' : `예약 ${action} 및 환불 등록`}
        </button>
      </div>
    </form>
  )
}
