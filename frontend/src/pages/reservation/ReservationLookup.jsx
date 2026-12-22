// C-12 비회원 예약 조회. 명세: docs/api/reservation.md 「C-12」 · 모양: docs/ui/customer.md C-12
import { useRef, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { ApiError, getLookupDemo, lookupReservation } from '../../api/reservation.js'
import { Field, Notice, TextInput } from '../../components/FormField.jsx'
import { useMountedRef } from '../../utils/mounted.js'
import { usePageTitle } from '../../utils/pageTitle.js'
import { isReservationNo, isValidPhone, normalizeReservationNo } from '../../utils/validation.js'
import { formatPhoneInput, PHONE_DIGITS, PHONE_MESSAGE, reformatInput } from './inputFormat.js'
import entryStyles from '../member/Member.module.css'
import { memberReservationLink } from '../member/reservationLinks.js'
import styles from './Reservation.module.css'
import lookupStyles from './ReservationLookup.module.css'
import { saveAccess } from './reservationAccess.js'

const LOOKUP_FIELDS = ['reservationNo', 'bookerPhone']

/*
 * 예약번호를 알면 주소로 채워 둘 수 있다(?reservationNo=…). 조회 확인이 끝나 돌아왔으면 ?expired=1.
 * 맞으면 조회 확인을 두고(reservationAccess.js) 예약 상세(C-13)로 간다.
 */

// 예약 조회 화면. 로그인 화면(C-21)과 같은 카드 모양을 쓴다
function ReservationLookup() {
  usePageTitle('예약 조회')
  const [searchParams] = useSearchParams()
  const requested = normalizeReservationNo(searchParams.get('reservationNo') ?? '')
  const expired = searchParams.get('expired') === '1'
  const initialReservationNo = isReservationNo(requested) ? requested : ''
  const demo = getLookupDemo() // 가짜 데이터로 돌 때만 시험용 예약, 실제 서버면 null

  return (
    <section className={entryStyles.entry} aria-labelledby="lookup-title">
      <meta name="robots" content="noindex, nofollow" />
      <h1 id="lookup-title">예약 조회</h1>
      <img className={entryStyles.logo} src="/brand/logo-horizontal.svg" alt="이음여행" />
      <p className={entryStyles.note}>비회원 예약은 예약번호와 예약자 휴대폰번호로 확인할 수 있습니다.</p>
      {expired && (
        <div className={lookupStyles.expired}>
          <Notice tone="info">
            <p>예약 조회 확인이 끝났습니다. 안전을 위해 30분 뒤에는 다시 확인해야 합니다.</p>
            <p className={lookupStyles.noticeLine}>
              비회원 예약은 아래에서 예약번호와 휴대폰번호로 다시{' '}
              <a href="#reservationNo" className={styles.noticeLink}>예약 조회</a>해 주세요.
            </p>
            <p className={lookupStyles.noticeLine}>
              회원으로 신청한 예약은 로그인한 뒤{' '}
              <Link to={memberReservationLink()} className={styles.noticeLink}>내 예약</Link>에서 확인해 주세요. (비회원
              예약 조회에서는 조회되지 않습니다.)
            </p>
          </Notice>
        </div>
      )}
      {/* 주소의 예약번호가 바뀌면 칸을 새로 채운다 */}
      <LookupForm key={initialReservationNo} initialReservationNo={initialReservationNo} />
      {demo && <DemoHint demo={demo} />}
      <p className={entryStyles.divider}>회원으로 신청했다면</p>
      <small>로그인한 뒤 내 예약에서 확인해 주세요.</small>
      <Link to={memberReservationLink()}>내 예약</Link>
    </section>
  )
}

/**
 * 예약번호 + 예약자 휴대폰번호. 틀리면 입력을 그대로 남기고 이유를 보인다.
 * 칸 옆에 보일 이유가 없는 실패(맞지 않음·횟수 초과·서버 오류)는 위에 알림으로 보인다.
 */
function LookupForm({ initialReservationNo }) {
  const navigate = useNavigate()
  const mounted = useMountedRef()
  const submitting = useRef(false)
  const [pending, setPending] = useState(false)
  const phone = useRef('') // 휴대폰 칸이 마지막으로 받은 값 — 자릿수를 넘는 입력을 되돌릴 때 쓴다
  const [failure, setFailure] = useState(null) // 서버가 거절한 이유 { code, message, fieldErrors }
  // 서버가 칸 옆에 보이라고 준 이유(fieldErrors)
  const fieldError = (field) => failure?.fieldErrors.find((e) => e.field === field)?.reason
  const otherErrors = failure?.fieldErrors.filter(({ field }) => !LOOKUP_FIELDS.includes(field)) ?? []
  const generalMessage = failure && (failure.fieldErrors.length === 0 || otherErrors.length > 0)
    ? failure.message
    : undefined

  // 화면에 있는 첫 오류 칸을 찾아 초점을 옮긴다
  function showFailure(result, form) {
    setFailure(result)
    const first = LOOKUP_FIELDS.find((field) => result.fieldErrors.some((error) => error.field === field))
    if (first) form.elements.namedItem(first)?.focus()
  }

  /** 조회 확인을 받아 두고 예약 상세로 간다 */
  async function onSubmit(event) {
    event.preventDefault()
    if (submitting.current) return
    const form = event.currentTarget
    const data = new FormData(form)
    const reservationNo = normalizeReservationNo(String(data.get('reservationNo') ?? ''))
    const bookerPhone = String(data.get('bookerPhone') ?? '').trim()
    const fieldErrors = []
    if (!isReservationNo(reservationNo)) {
      fieldErrors.push({ field: 'reservationNo', reason: '예약번호를 확인해 주세요. 예: IE-261124-K7M3Q9' })
    }
    if (!isValidPhone(bookerPhone)) {
      fieldErrors.push({ field: 'bookerPhone', reason: PHONE_MESSAGE })
    }
    if (fieldErrors.length > 0) {
      showFailure({ fieldErrors }, form)
      return
    }
    submitting.current = true
    setPending(true)
    setFailure(null)
    let access
    try {
      access = await lookupReservation({ reservationNo, bookerPhone })
    } catch (error) {
      if (!mounted.current) return // 기다리는 사이 다른 화면으로 옮겼다
      submitting.current = false
      setPending(false)
      showFailure(
        error instanceof ApiError
          ? { code: error.code, message: error.message, fieldErrors: error.fieldErrors ?? [] }
          : { code: 'UNKNOWN', message: '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.', fieldErrors: [] },
        form,
      )
      return
    }
    saveAccess(access)
    if (mounted.current) navigate(`/reservations/${access.reservationNo}`)
  }

  return (
    <form onSubmit={onSubmit} onChange={() => setFailure(null)} noValidate className={lookupStyles.form}>
      {generalMessage && (
        <Notice>
          <p>{generalMessage}</p>
          {otherErrors.map(({ field, reason }, index) => <p key={`${field}-${index}`}>{reason}</p>)}
        </Notice>
      )}
      <Field
        id="reservationNo"
        className={lookupStyles.field}
        label="예약번호"
        required
        hint="신청이 끝났을 때 알려 드린 번호입니다. 예: IE-261124-K7M3Q9"
        error={fieldError('reservationNo')}
      >
        <TextInput
          id="reservationNo"
          name="reservationNo"
          error={fieldError('reservationNo')}
          defaultValue={initialReservationNo}
          placeholder="예약번호"
          autoComplete="off"
          autoCapitalize="characters"
          spellCheck={false}
          maxLength={40}
          required
          className={`${styles.mono} ${lookupStyles.upper}`}
        />
      </Field>
      <Field
        id="bookerPhone"
        className={lookupStyles.field}
        label="예약자 휴대폰번호"
        required
        hint="예약을 신청할 때 입력한 번호입니다."
        error={fieldError('bookerPhone')}
      >
        <TextInput
          id="bookerPhone"
          name="bookerPhone"
          type="tel"
          inputMode="tel"
          autoComplete="tel"
          error={fieldError('bookerPhone')}
          placeholder="예약자 휴대폰번호"
          onChange={(event) => {
            phone.current = reformatInput(event.target, formatPhoneInput, PHONE_DIGITS, phone.current)
          }}
          required
        />
      </Field>
      <button type="submit" disabled={pending} className={entryStyles.submit}>
        {pending ? '확인하는 중…' : '예약 조회'}
      </button>
    </form>
  )
}

// 가짜 데이터로 보여 줄 때만: 바로 조회해 볼 수 있는 시험용 예약(docs/ui/customer.md C-12 의 4)
function DemoHint({ demo }) {
  return (
    <aside className={lookupStyles.demo}>
      <p className={lookupStyles.demoTitle}>시험용 예약 (가짜 데이터)</p>
      <p className={lookupStyles.demoLine}>
        휴대폰번호는 모두 <strong className={styles.mono}>{demo.phone}</strong>입니다.
      </p>
      <ul className={lookupStyles.demoList}>
        {demo.reservations.map((item) => (
          <li key={item.reservationNo}>
            <span className={styles.mono}>{item.reservationNo}</span> — {item.state}
          </li>
        ))}
      </ul>
    </aside>
  )
}

export { ReservationLookup }
