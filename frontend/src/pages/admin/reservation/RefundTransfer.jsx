// A-35 송금 직전 계좌 확인과 이체 완료 기록
import { useEffect, useId, useRef, useState } from 'react'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { formatPrice } from '../../../utils/format.js'
import { stripLikeServer } from '../../../utils/validation.js'
import list from './AdminReservationList.module.css'
import styles from './AdminRefundList.module.css'

const ACCOUNT_FIELDS = [
  { name: 'refundBank', label: '은행', hint: '앞뒤 공백을 빼고 1~50자' },
  { name: 'refundHolder', label: '예금주', hint: '앞뒤 공백을 빼고 1~50자' },
  { name: 'refundAccount', label: '계좌번호', hint: '숫자만 6~20자', inputMode: 'numeric' },
]

/** 송금과 완료 기록을 구분하고 인계나 응답 유실 때 확인할 순서를 안내한다. */
export function TransferGuidance() {
  return (
    <>
      <p>지정된 담당자 한 명이 송금합니다. 송금 전에 계좌와 환불 번호를 확인하고, 은행 거래내역에 본인용 메모를 남길 수 있으면 환불 번호를 적으세요.</p>
      <p>인계하거나 완료 응답을 받지 못했으면 은행 거래내역과 환불 목록을 먼저 대조하세요. 금액만으로 같은 건인지 판단하지 마세요. 이체와 계좌를 확인했고 목록이 대기라면 다시 송금하지 말고 완료만 기록하세요. 이미 완료됐으면 여기서 마치고, 확인할 수 없으면 완료 기록·재송금·재배정을 보류하세요.</p>
    </>
  )
}

/** 입력을 창 안에서만 다루고, 완료 요청 중에는 닫기와 중복 제출을 막는다. */
export function RefundTransfer({ row, onDismiss, onTransfer }) {
  const dialog = useRef(null)
  const submitting = useRef(false)
  const titleId = useId()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)
  const [fieldErrors, setFieldErrors] = useState({})

  useEffect(() => {
    const element = dialog.current
    element.showModal()
    return () => element.close()
  }, [])

  /** 입력 창을 닫고 초점을 이체 확인 단추로 돌린다. */
  function dismiss() {
    if (submitting.current) return
    dialog.current.close()
    onDismiss()
  }

  /** 공백을 제거해 검사하고, 유효하면 환불 번호로 완료를 기록한다. */
  async function submit(event) {
    event.preventDefault()
    if (submitting.current) return
    const form = event.currentTarget
    const data = new FormData(form)
    const request = { fromStatus: 'PENDING', status: 'DONE' }
    const invalid = {}
    for (const { name, label, hint } of ACCOUNT_FIELDS) {
      const value = stripLikeServer(data.get(name))
      request[name] = value
      const valid = name === 'refundAccount' ? /^\d{6,20}$/.test(value) : value.length >= 1 && value.length <= 50
      if (!valid) invalid[name] = `${label} 입력을 확인해 주세요. (${hint})`
    }
    setFieldErrors(invalid)
    setError(null)
    const firstInvalid = Object.keys(invalid)[0]
    if (firstInvalid) {
      form.elements.namedItem(firstInvalid).focus()
      return
    }

    submitting.current = true
    setBusy(true)
    try {
      await onTransfer(row.id, request)
    } catch (failure) {
      setError(failure.message)
      setFieldErrors(Object.fromEntries((failure.fieldErrors ?? []).map(({ field, reason }) => [field, reason])))
    } finally {
      setBusy(false)
      submitting.current = false
    }
  }

  return (
    <dialog ref={dialog} className={styles.dialog} aria-labelledby={titleId}
      onCancel={(event) => { event.preventDefault(); dismiss() }}>
      <h2 id={titleId}>이체 확인</h2>
      <dl className={styles.summary}>
        <dt>환불 번호</dt><dd>{row.id}</dd>
        <dt>예약번호</dt><dd>{row.reservationNo}</dd>
        <dt>받은 돈</dt><dd>{formatPrice(row.paidTotal)}</dd>
        <dt>수수료</dt><dd>{formatPrice(row.cancelFee)}</dd>
        <dt>이체할 금액</dt><dd><strong>{formatPrice(row.refundAmount)}</strong></dd>
      </dl>
      <details className={styles.guide}><summary>이체 전 확인 사항</summary><TransferGuidance /></details>
      <form className={styles.form} onSubmit={submit} autoComplete="off" noValidate>
        <p>은행에서 이체를 마친 뒤 완료를 기록하세요. 이 단추로 송금되지는 않습니다.</p>
        {ACCOUNT_FIELDS.map(({ name, label, hint, inputMode }) => (
          <Field key={name} id={name} label={label} hint={hint} required error={fieldErrors[name]}>
            <TextInput id={name} name={name} inputMode={inputMode} autoComplete="off"
              required readOnly={busy} error={fieldErrors[name]} />
          </Field>
        ))}
        {error && <Notice>{error}</Notice>}
        <div className={styles.actions}>
          <button type="button" className={list.secondary} disabled={busy} onClick={dismiss}>닫기</button>
          <button type="submit" className={list.primary} disabled={busy}>
            {busy ? '기록 중…' : '이체 완료 기록'}
          </button>
        </div>
      </form>
    </dialog>
  )
}
