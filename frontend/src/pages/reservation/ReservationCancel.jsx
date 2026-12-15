// C-14 취소 요청. 명세: docs/api/reservation.md 「C-14 취소 요청」 · 모양: docs/ui/customer.md C-14
import { useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { ApiError, requestCancel } from '../../api/reservation.js'
import { Field, Notice, TextArea } from '../../components/FormField.jsx'
import { PageNotFound } from '../../components/NotFound.jsx'
import { RichText } from '../../components/RichText.jsx'
import { useMountedRef } from '../../utils/mounted.js'
import { usePageTitle } from '../../utils/pageTitle.js'
import { DepartureSummary } from './DepartureSummary.jsx'
import styles from './Reservation.module.css'
import cancelStyles from './ReservationCancel.module.css'
import { deniedLookupHref, lookupHref, readAccess, useReservation } from './reservationAccess.js'
import { ReservationNotReady } from './ReservationNotReady.jsx'
import { Section } from './ReservationSection.jsx'
import { ReservationStatusBadge } from './StatusBadge.jsx'

/*
 * 취소가 끝나는 것이 아니라 "요청"이다 — 접수 시각(서버 시각)이 수수료 기준이고, 금액은 담당자가 정한다.
 * 조회 확인이 없거나 만료되면 예약 조회(C-12)로 보낸다. 접수되면 예약 상세(C-13)로 돌아가 접수 시각을 보인다.
 */

// 취소 요청 화면
function ReservationCancel() {
  usePageTitle('취소 요청')
  const { reservationNo } = useParams()
  const access = useReservation(reservationNo)
  if (access.status === 'notFound') return <PageNotFound />

  return (
    <div className={styles.container}>
      <meta name="robots" content="noindex, nofollow" />
      <h1 className={styles.pageTitle}>취소 요청</h1>
      <div className={styles.pageBody}>
        {access.status === 'ready' ? (
          <CancelView reservation={access.reservation} />
        ) : (
          <ReservationNotReady access={access} />
        )}
      </div>
    </div>
  )
}

// 취소할 예약 · 안내 · 취소 규정 · 사유 입력. 취소할 수 없는 상태면 안내와 「예약 내용 보기」만
function CancelView({ reservation }) {
  const detailHref = `/reservations/${reservation.reservationNo}`
  return (
    <div className={styles.stack}>
      <Section title="취소할 예약">
        <DepartureSummary departure={reservation.departure} compact />
        <div className={cancelStyles.target}>
          <span className={styles.mono}>{reservation.reservationNo}</span>
          <ReservationStatusBadge status={reservation.status} />
        </div>
      </Section>

      {reservation.cancelable ? (
        <>
          <Notice tone="info">
            <ul className={styles.noticeList}>
              <li>
                이 화면은 취소를 <strong>요청</strong>하는 곳입니다. 담당자가 확인한 뒤 취소를 처리하고 수수료와 환불 금액을
                안내해 드립니다.
              </li>
              <li>
                <strong>요청이 접수된 시각</strong>이 취소 수수료를 정하는 기준입니다. 접수된 요청은 이 화면에서 되돌릴 수
                없고, 되돌리려면 상담 전화로 문의해 주세요.
              </li>
            </ul>
          </Notice>
          {reservation.cancelPolicyHtml && (
            <Section title="취소·환불 규정" description="참고용입니다. 실제 금액은 담당자가 정합니다.">
              <RichText html={reservation.cancelPolicyHtml} className={styles.richSmall} />
            </Section>
          )}
          <CancelForm reservationNo={reservation.reservationNo} />
        </>
      ) : (
        <>
          <Notice>
            이 예약은 지금 취소를 요청할 수 없습니다. 이미 취소를 요청했거나 처리가 끝난 예약입니다. 궁금한 점은 상담 전화로
            문의해 주세요.
          </Notice>
          <Link to={detailHref} className={`${styles.primaryButton} ${cancelStyles.detailButton}`}>
            예약 내용 보기
          </Link>
        </>
      )}
    </div>
  )
}

/**
 * 사유를 적고, 취소 규정을 확인했다는 표시를 해야 요청할 수 있다.
 * 거절되면 입력을 그대로 두고 이유를 보인다(사유 칸 옆 또는 위의 알림).
 */
function CancelForm({ reservationNo }) {
  const navigate = useNavigate()
  const mounted = useMountedRef()
  const submitting = useRef(false)
  const [reason, setReason] = useState('')
  const [confirmed, setConfirmed] = useState(false)
  const [pending, setPending] = useState(false)
  const [failure, setFailure] = useState(null) // 서버가 거절한 이유 { code, message, fieldErrors }
  const reasonError = failure?.fieldErrors.find((e) => e.field === 'reason')?.reason
  const generalMessage = failure && !reasonError ? failure.message : undefined

  /** 취소 요청을 보낸다. 접수되면 예약 상세로, 조회 확인이 끝났으면 예약 조회로 간다 */
  async function onSubmit(event) {
    event.preventDefault()
    if (submitting.current || !confirmed) return
    // 앞뒤 공백을 지우고 줄바꿈은 1자로 센다(명세 C-14)
    const normalizedReason = reason.replaceAll('\r\n', '\n').trim()
    if (!normalizedReason || normalizedReason.length > 500) {
      setFailure({ fieldErrors: [{ field: 'reason', reason: '취소 사유를 1~500자로 적어 주세요.' }] })
      event.currentTarget.elements.namedItem('reason')?.focus()
      return
    }
    const token = readAccess(reservationNo)
    if (!token) {
      submitting.current = true
      navigate(lookupHref(reservationNo), { replace: true })
      return
    }
    submitting.current = true
    setPending(true)
    setFailure(null)
    try {
      await requestCancel(reservationNo, token, normalizedReason)
    } catch (error) {
      if (!mounted.current) return // 기다리는 사이 다른 화면으로 옮겼다
      const expiredHref = deniedLookupHref(reservationNo, error)
      if (expiredHref) {
        navigate(expiredHref, { replace: true })
        return
      }
      submitting.current = false
      setPending(false)
      setFailure(
        error instanceof ApiError
          ? { code: error.code, message: error.message, fieldErrors: error.fieldErrors ?? [] }
          : { code: 'UNKNOWN', message: '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.', fieldErrors: [] },
      )
      return
    }
    if (mounted.current) navigate(`/reservations/${reservationNo}`) // 접수는 이미 됐다 — 옮긴 뒤면 그대로 둔다
  }

  return (
    <form onSubmit={onSubmit} noValidate className={cancelStyles.form}>
      {generalMessage && (
        <Notice>
          {generalMessage}{' '}
          <Link to={`/reservations/${reservationNo}`} className={styles.noticeLink}>
            예약 내용으로 돌아가기
          </Link>
        </Notice>
      )}
      <Field id="reason" label="취소 사유" required hint="500자까지 적을 수 있습니다." error={reasonError}>
        <TextArea
          id="reason"
          name="reason"
          error={reasonError}
          value={reason}
          onChange={(event) => {
            setReason(event.target.value)
            setFailure(null)
          }}
          rows={4}
          maxLength={500}
          required
        />
      </Field>
      <label className={cancelStyles.confirm}>
        <input type="checkbox" checked={confirmed} onChange={(event) => setConfirmed(event.target.checked)} />
        취소 규정을 확인했고, 위 사유로 취소를 요청합니다.
      </label>
      <div className={cancelStyles.buttons}>
        <button type="submit" disabled={!confirmed || pending} className={cancelStyles.submit}>
          {pending ? '요청하는 중…' : '취소 요청하기'}
        </button>
        <Link to={`/reservations/${reservationNo}`} className={cancelStyles.back}>
          돌아가기
        </Link>
      </div>
    </form>
  )
}

export { ReservationCancel }
