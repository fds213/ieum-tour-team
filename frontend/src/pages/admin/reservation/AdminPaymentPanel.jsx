// A-32 관리자 입금 내역·등록·정정
import { Fragment, useEffect, useRef, useState } from 'react'
import { useOutletContext } from 'react-router-dom'
import {
  PAYMENT_ALREADY_VOIDED, PAYMENT_NOT_EDITABLE, PAYMENT_NOT_FOUND, PAYMENT_REQUEST_CONFLICT,
  registerAdminPayment, RESERVATION_NOT_FOUND, voidAdminPayment,
} from '../../../api/reservation.js'
import { Field, Notice, TextArea, TextInput } from '../../../components/FormField.jsx'
import { formatDateTime, formatPrice } from '../../../utils/format.js'
import { PAYMENT_TYPE_LABEL } from '../../../utils/labels.js'
import { useMountedRef } from '../../../utils/mounted.js'
import {
  clearPendingPayment, paymentAmount, paymentRequestId, paymentTime, PAYMENT_TYPES, readPendingPayment, savePendingPayment,
  unconfirmedPayment,
} from './pendingPayment.js'
import { Table } from './Table.jsx'
import styles from './AdminReservationDetail.module.css'
import buttons from './AdminReservationList.module.css'
import panel from './AdminPaymentPanel.module.css'

const FIELDS = ['paymentType', 'amount', 'depositorName', 'paidAt']
const CONFLICT = '같은 요청 번호로 다른 입금이 등록돼 있습니다.'
const UNKNOWN = '다른 탭이나 앞 로그인에서 보낸 입금 등록의 결과를 확인하지 못했습니다.'

/** 서버가 이 입금 요청을 거절했다고 확실히 알 수 있는 응답만 가린다. */
function rejected({ status, code }, correcting) {
  if (status === 400) return code === 'INVALID_INPUT'
  if (status === 404) return code === RESERVATION_NOT_FOUND || (correcting && code === PAYMENT_NOT_FOUND)
  return status === 409 && (code === PAYMENT_NOT_EDITABLE ||
    code === (correcting ? PAYMENT_ALREADY_VOIDED : PAYMENT_REQUEST_CONFLICT))
}

/** 입금 기록과 두 양식을 함께 관리해 등록과 정정 중 하나만 보낸다. */
export function AdminPaymentPanel({ reservation: r, blocked, reload }) {
  const { id: adminId } = useOutletContext()
  const mounted = useMountedRef()
  const sending = useRef(false)
  const opener = useRef(null)
  const focusAfter = useRef(null)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState(null)
  const [pending, setPending] = useState(() => readPendingPayment(r.id, adminId))
  // 새 등록을 막고 대조를 부탁하는 까닭과 대조할 요청 번호. 보낸 요청은 없는데 번호만 남았으면 처음부터 막는다.
  const [hold, setHold] = useState(() => {
    const requestId = unconfirmedPayment(r.id)
    return !pending && requestId ? { text: UNKNOWN, requestId } : null
  })
  const [settled, setSettled] = useState(null)
  const [draft, setDraft] = useState({})
  const [errors, setErrors] = useState({})
  const [editing, setEditing] = useState(null)
  const [reasonError, setReasonError] = useState('')
  const target = r.payments.find((p) => p.id === editing)
  const editable = ['REQUESTED', 'CONFIRMED'].includes(r.status) && !['REFUND_PENDING', 'REFUNDED'].includes(r.paymentStatus)
  const disabled = busy || blocked
  const extra = r.payments.filter((p) => !p.voidedAt && p.paymentType === 'EXTRA').reduce((sum, p) => sum + p.amount, 0)
  const columns = ['유형', '금액', '입금자', '입금일시']
  if (editable) columns.push('정정')
  if (target?.voidedAt) {
    setEditing(null)
    setNotice(<Notice tone="info">정정된 것을 확인했습니다.</Notice>)
  }

  useEffect(() => {
    if (focusAfter.current) document.getElementById(focusAfter.current)?.focus()
    focusAfter.current = null
  })

  /** 제출했을 때만, 양식이 다시 열린 뒤 첫 오류로 초점을 옮긴다. */
  function showErrors(fields) {
    focusAfter.current = FIELDS.find((id) => fields[id])
    setNotice(null)
    setErrors(fields)
  }

  /** 직접 바꾼 칸과 그때 보이던 유형을 기억하고 그 칸의 오류를 지운다. 다시 읽어도 친 금액의 유형이 바뀌지 않는다. */
  function change({ target: { id, value } }, paymentType) {
    setDraft({ ...draft, paymentType, [id]: value })
    if (errors[id]) setErrors({ ...errors, [id]: null })
  }

  /** 재전송한 값도 다시 고칠 수 있게 채우고, 칸이 없는 오류는 따로 알린다. */
  function invalidInput({ fieldErrors = [], message }, correction, retry) {
    const errors = Object.fromEntries(fieldErrors.map((e) => [e.field, e.reason]))
    if (correction) {
      focusAfter.current = 'reason'
      setReasonError(errors.reason || message)
      return
    }
    if (retry) {
      const { paymentType, amount, depositorName, paidAt } = pending
      setDraft({ paymentType, amount: String(amount), depositorName, paidAt: paidAt.slice(0, 16) })
    }
    showErrors(errors)
    const other = fieldErrors.filter((e) => !FIELDS.includes(e.field))
    if (!fieldErrors.length || other.length) setNotice(<Notice>{other.map((e) => e.reason).join(' ') || message}</Notice>)
  }

  /** 보관값은 화면을 떠났어도 정리하되, 새 등록은 최신 상세를 읽은 뒤에만 허용한다. */
  async function send(request, correction = null) {
    const retry = request === pending
    if (sending.current || (!retry && (blocked || !editable))) return
    // 새 등록인데 다른 탭이 보낸 등록의 결과를 모르거나, 다시 보내려는데 다른 탭에서 이미 대조했으면 두 건이 될 수 있다.
    const left = unconfirmedPayment(r.id)
    if (!correction && left !== undefined && left !== (retry ? request.requestId : null)) {
      if (retry) {
        clearPendingPayment(r.id, request.requestId)
        setPending(null)
      }
      askToCompare(UNKNOWN)
      return reload()
    }
    sending.current = true
    setBusy(true)
    setNotice(null)
    if (!correction) savePendingPayment(r.id, adminId, request)
    let result
    let failure
    try {
      result = correction
        ? await voidAdminPayment(r.id, correction.id, request.reason)
        : await registerAdminPayment(r.id, request)
      if (!result?.id || result.reservationId !== r.id || (correction && (result.id !== correction.id || !result.voidedAt))) {
        throw new Error('입금 응답을 확인할 수 없습니다.')
      }
    } catch (error) {
      failure = error || new Error('입금 결과를 확인할 수 없습니다.')
    }
    const known = !failure || rejected(failure, !!correction)
    if (!correction && known) clearPendingPayment(r.id, request.requestId)
    if (!mounted.current) return
    sending.current = false
    setBusy(false)
    if (!correction) setPending(known ? null : request)
    setSettled(result?.id ?? null)
    if (!known) {
      if (correction) setNotice(<Notice>정정 결과를 확인하지 못했습니다. 입금 기록을 확인해 주세요.</Notice>)
    } else if (failure?.code === 'INVALID_INPUT') {
      return invalidInput(failure, correction, retry)
    } else if (failure?.code === PAYMENT_REQUEST_CONFLICT) {
      askToCompare(CONFLICT)
    } else if (failure) {
      if (correction) setEditing(null)
      setNotice(<Notice>{failure.message}</Notice>)
    } else if (correction) {
      setEditing(null)
      setNotice(<Notice tone="info">입금 {formatPrice(correction.amount)}을 정정했습니다.</Notice>)
    } else {
      setDraft({})
      setErrors({})
      setNotice(<Notice tone="info">{result.voidedAt ? '이미 등록됐다가 정정된 입금입니다. 기록을 확인해 주세요.'
        : `입금 ${formatPrice(request.amount)}을 등록했습니다.`}</Notice>)
    }
    reload()
  }

  /** 대조하기 전에는 새 등록을 막는다. 같은 값을 그대로 또 넣지 않게 쓰던 입력도 비운다. */
  function askToCompare(text) {
    setHold({ text, requestId: unconfirmedPayment(r.id) })
    setDraft({})
    setErrors({})
  }

  /** 대조한 요청의 표시만 지운다. 안내가 떠 있는 동안 결과가 나왔을 수 있어, 기록을 다시 읽어야 양식이 풀린다. */
  function release() {
    clearPendingPayment(r.id, hold.requestId)
    setHold(null)
    reload()
  }

  /** 같은 입금을 다시 열어도 사유 칸으로 초점을 옮긴다. */
  function openCorrection(button, id) {
    opener.current = button
    setNotice(null)
    setReasonError('')
    setEditing(id)
    if (editing === id) document.getElementById('reason')?.focus()
  }

  return (
    <section className={`${styles.payments} ${panel.panel}`}>
      <h2>입금</h2>
      {r.payments.length === 0 ? <p>입금 기록이 없습니다.</p> : (
        <Table name="입금" columns={columns}>
          {r.payments.map((p) => (
            <Fragment key={p.id}>
              <tr>
                <td>{PAYMENT_TYPE_LABEL[p.paymentType]}{p.id === settled && <span className={panel.settled}>방금 처리</span>}</td>
                <td>{p.voidedAt ? <del>{formatPrice(p.amount)}</del> : formatPrice(p.amount)}</td>
                <td className={styles.wrap}>{p.depositorName || '–'}</td>
                <td className={styles.wrap}>{formatDateTime(p.paidAt)}</td>
                {editable && <td>{!p.voidedAt && (
                  <button disabled={disabled} aria-label={`${PAYMENT_TYPE_LABEL[p.paymentType]} ${formatPrice(p.amount)} 정정`}
                    onClick={(e) => openCorrection(e.currentTarget, p.id)}>정정</button>
                )}</td>}
              </tr>
              {p.voidedAt && (
                <tr><td colSpan={columns.length}>정정됨 · {formatDateTime(p.voidedAt)}{p.voidReason && ` · ${p.voidReason}`}</td></tr>
              )}
            </Fragment>
          ))}
        </Table>
      )}
      {notice}
      {editable && target && (
        <VoidForm key={target.id} payment={target} busy={busy} disabled={disabled} error={reasonError}
          onSubmit={(reason) => send({ reason }, target)} onError={setReasonError}
          onClose={() => { setEditing(null); opener.current?.focus() }} />
      )}
      <dl className="num">
        <dt>받은 돈</dt><dd>{formatPrice(r.paidAmount)}{extra > 0 && ` (추가요금 ${formatPrice(extra)} 포함)`}</dd>
        <dt>총액</dt><dd>{formatPrice(r.totalAmount)}</dd>
        <dt>남은 잔금</dt><dd>{formatPrice(r.balanceAmount)}</dd>
      </dl>
      {!editable && <p className={panel.hint}>취소·환불 등이 진행된 예약이라 입금을 등록하거나 정정할 수 없습니다.</p>}
      {pending ? (
        <Notice>
          <strong>등록 결과를 확인하지 못했습니다.</strong>
          <p>{paymentText(pending)}</p>
          <p>입금 기록에 이미 있는지 확인해 주세요. 같은 요청은 다시 보내도 한 번만 등록됩니다.</p>
          <button className={buttons.primary} disabled={busy} onClick={() => send(pending)}>
            {busy ? '다시 보내는 중…' : '같은 요청 다시 보내기'}
          </button>
        </Notice>
      ) : hold ? (
        <Notice>
          <p>{hold.text} 실제 입금 내역과 기록을 먼저 대조해 주세요.</p>
          <button className={buttons.secondary} disabled={disabled} onClick={release}>대조했습니다</button>
        </Notice>
      ) : editable && (
        <RegisterForm reservation={r} draft={draft} onChange={change} errors={errors} onError={showErrors}
          busy={busy} disabled={disabled} onSubmit={send} />
      )}
    </section>
  )
}

/** 재전송·정정할 입금의 네 값을 한 줄로 보여 준다. */
function paymentText(p) {
  return [PAYMENT_TYPE_LABEL[p.paymentType], formatPrice(p.amount), p.depositorName || '–', formatDateTime(p.paidAt)].join(' · ')
}

/** 손대지 않은 칸만 최신 예약과 유형에서 기본값을 가져온다. */
function RegisterForm({ reservation: r, draft, onChange, errors, onError, busy, disabled, onSubmit }) {
  const paymentType = draft.paymentType ?? (r.paymentStatus === 'UNPAID' ? r.paymentPlan : 'BALANCE')
  const suggested = paymentType === 'DEPOSIT' ? r.depositAmount : r.balanceAmount
  const amountText = draft.amount ?? (suggested ? suggested.toLocaleString('ko-KR') : '')
  const amount = paymentAmount(amountText)
  const name = draft.depositorName ?? r.bookerName
  const paidAtText = draft.paidAt ?? ''
  const paidAt = paymentTime(paidAtText)

  /** 네 값을 확인한 뒤 새 입금에만 요청 번호를 붙인다. */
  function submit(event) {
    event.preventDefault()
    const depositorName = name.trim()
    const found = {}
    if (!PAYMENT_TYPES.includes(paymentType)) found.paymentType = '입금 유형을 골라 주세요.'
    if (!amount) found.amount = '금액을 1원 이상 정수로 입력해 주세요.'
    if (!depositorName) found.depositorName = '입금자명을 입력해 주세요.'
    if (!paidAt) found.paidAt = '입금일시를 확인해 주세요.'
    onError(found)
    if (!disabled && !Object.keys(found).length) onSubmit({ paymentType, amount, depositorName, paidAt, requestId: paymentRequestId() })
  }

  return (
    <form noValidate onSubmit={submit} aria-label="입금 등록">
      <div className={panel.fields}>
        <Field label="유형" id="paymentType" error={errors.paymentType} required>
          <select id="paymentType" value={paymentType} onChange={(e) => onChange(e, paymentType)} disabled={busy} required
            aria-invalid={!!errors.paymentType} aria-describedby={errors.paymentType && 'paymentType-error'}>
            {PAYMENT_TYPES.map((type) => <option key={type} value={type}>{PAYMENT_TYPE_LABEL[type]}</option>)}
          </select>
        </Field>
        {[
          { id: 'amount', label: '금액', value: amountText, inputMode: 'numeric', hint: amount && formatPrice(amount) },
          { id: 'depositorName', label: '입금자명', value: name },
          { id: 'paidAt', label: '입금일시 (한국 시각)', value: paidAtText, type: 'datetime-local', hint: paidAt && formatDateTime(paidAt) },
        ].map(({ id, label, hint, ...props }) => (
          <Field key={id} id={id} label={label} error={errors[id]} hint={hint} required>
            <TextInput id={id} error={errors[id]} onChange={(e) => onChange(e, paymentType)} disabled={busy} required {...props} />
          </Field>
        ))}
      </div>
      <button className={buttons.primary} disabled={disabled}>{busy ? '등록하는 중…' : '입금 등록'}</button>
      <p className={panel.hint}>등록하면 결제상태가 바로 바뀝니다. 잘못 넣은 입금은 지우지 않고 「정정」합니다.</p>
    </form>
  )
}

/** 입금마다 사유 칸을 새로 열고, 결과가 불확실할 때는 입력을 그대로 둔다. */
function VoidForm({ payment, error, onError, busy, disabled, onSubmit, onClose }) {
  /** 앞뒤 빈칸을 뺀 사유를 검사한다. */
  function submit(event) {
    event.preventDefault()
    const input = event.currentTarget.elements.reason
    const reason = input.value.trim()
    if (!reason || reason.length > 500) {
      onError('정정 사유를 1–500자로 입력해 주세요.')
      input.focus()
    } else if (!disabled) onSubmit(reason)
  }

  return (
    <form noValidate onSubmit={submit} aria-label="입금 정정">
      <strong>{paymentText(payment)}</strong>
      <Field label="정정 사유" id="reason" error={error} required>
        <TextArea id="reason" rows={3} error={error} onChange={() => onError('')} autoFocus disabled={busy} required />
      </Field>
      <p className={panel.hint}>정정하면 되돌릴 수 없습니다. 기록은 남고 받은 돈에서 빠집니다.</p>
      <div className={buttons.actions}>
        <button className={buttons.primary} disabled={disabled}>{busy ? '정정하는 중…' : '정정하기'}</button>
        <button type="button" className={buttons.secondary} disabled={busy} onClick={onClose}>닫기</button>
      </div>
    </form>
  )
}
