// C-10 예약 신청서의 입력 양식과 결제 금액. 명세: docs/api/reservation.md 「C-10 예약 신청」 · 모양: docs/ui/customer.md C-10
import { useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useMountedRef } from '../../utils/mounted.js'
import {
  ApiError,
  createReservation,
  DEPARTURE_NOT_FOUND,
  isMemberReservationBlocked,
  MEMBER_PREVIEW_BLOCKED_MESSAGE,
  UNAUTHORIZED,
} from '../../api/reservation.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Field, Notice, TextArea, TextInput } from '../../components/FormField.jsx'
import { RichText } from '../../components/RichText.jsx'
import { addDays, isDate, koreaToday } from '../../utils/dates.js'
import { AGE_TYPES, MAX_TOTAL_AMOUNT } from '../../utils/estimate.js'
import { formatDate, formatPrice } from '../../utils/format.js'
import { AGE_TYPE_LABEL, GENDER_LABEL, PAYMENT_METHOD_LABEL, PAYMENT_PLAN_LABEL } from '../../utils/labels.js'
import { isValidEmail, isValidPhone, normalizeBirthDate } from '../../utils/validation.js'
import { estimateBooking } from './bookingEstimate.js'
import { bookingFailureActions } from './bookingLoad.js'
import { BIRTH_DATE_DIGITS, formatBirthDateInput, formatPhoneInput, PHONE_DIGITS, PHONE_MESSAGE, reformatInput } from './inputFormat.js'
import { DepartureSummary } from './DepartureSummary.jsx'
import {
  GUEST_SESSION,
  MEMBER_ACCOUNT_KEY_INVALID,
  MEMBER_CHECK_FAILED,
  MEMBER_CHECK_FAILED_MESSAGE,
  MEMBER_RELOGIN_MESSAGE,
  memberSessionChangedMessage,
  readMemberSession,
} from './memberSession.js'
import { cardAmountError, cardOffered } from './paymentMethod.js'
import { fullPaymentOnlyReason } from './paymentPlan.js'
import { paxSummary } from './paxSummary.js'
import { saveAccess } from './reservationAccess.js'
import { Section } from './ReservationSection.jsx'
import sharedStyles from './Reservation.module.css'
import styles from './ReservationForm.module.css'
import { agreedTermIdsOf } from './termsAgreement.js'

const EMAIL_MESSAGE = '이메일 주소를 확인해 주세요. 예: ieum@example.com'
const BIRTH_MESSAGE = '생년월일을 확인해 주세요. 예: 1985-03-02'

/** 성별 코드(MALE·FEMALE) — 단추 순서 */
const GENDERS = Object.keys(GENDER_LABEL)

/** 신청서에 입력 칸이 있는 서버 오류의 칸 이름(여행자 칸은 아래 isRenderedField 가 따로 본다) */
const RENDERED_FIELDS = [
  'activityConsent',
  'agreedTermIds',
  'bookerName',
  'bookerPhone',
  'bookerEmail',
  'customerRequest',
  'paymentPlan',
  'paymentMethod',
  'phoneVerification',
  'travelers',
]

/**
 * 예약 신청서. 순서: 예약자 → 여행자(인원만큼) → 요청사항 → 예약자 휴대폰 본인인증 → 결제 방식 → 약관 동의(전체 동의·체험 안내) → 신청 단추(결제 금액 옆).
 * 금액은 화면이 미리 계산해 보여 줄 뿐이고(utils/estimate.js), 실제 금액은 서버가 다시 계산한다 —
 * 화면이 본 총액을 함께 보내 서버 계산과 다르면 신청이 거절된다(RESERVATION_PRICE_CHANGED).
 *
 * departure: 신청서용 출발건(BookingDeparture) · pax: { ADULT, CHILD, INFANT } · terms: [{ id, title, version, contentHtml, required }]
 * backHref: 출발일·인원을 다시 고르러 가는 상세 화면 주소 · onReload: 출발건·약관을 다시 불러오게 한다(가격·결제 방식·약관 판이 바뀌었을 때)
 * reloading: 출발건·약관을 다시 불러오는 중이다(그동안 신청 단추를 잠근다)
 * reloadError: 다시 불러오기가 실패했다(ApiError). 입력은 두고, 다시 불러올 때까지 신청 단추를 잠근다 — 옛 금액·약관으로 보내지 않게
 */
function ReservationForm({ departure, pax, singleRoom, terms, backHref, initialMember = GUEST_SESSION, checkMemberSession = readMemberSession, memberBookingBlocked = isMemberReservationBlocked(), onReload, reloading, reloadError }) {
  const navigate = useNavigate()
  const mounted = useMountedRef()
  const submitting = useRef(false)
  const [pending, setPending] = useState(false)

  // 여행자는 성인 → 아동 → 유아 순으로 인원수만큼
  const ageTypes = AGE_TYPES.flatMap((ageType) => Array.from({ length: pax[ageType] }, () => ageType))
  const optionAmount = singleRoom ? singleRoom.price * singleRoom.qty : 0
  const estimate = estimateBooking(departure, pax, optionAmount)
  const overLimit = estimate.totalAmount > MAX_TOTAL_AMOUNT
  const fullOnlyReason = fullPaymentOnlyReason(departure, estimate)
  const depositChoosable = fullOnlyReason === null
  const isActivity = departure.productType === 'ACTIVITY'

  const [agreed, setAgreed] = useState(() => new Set())
  const [activityAgreed, setActivityAgreed] = useState(false)
  const [verifiedMethod, setVerifiedMethod] = useState(null)
  const [booker, setBooker] = useState({ name: '', phone: '', email: '' })
  const [people, setPeople] = useState(() =>
    ageTypes.map(() => ({ name: '', birthDate: '', gender: '', phone: '', email: '' })),
  )
  const [sameAsBooker, setSameAsBooker] = useState(false)
  const [customerRequest, setCustomerRequest] = useState('')
  const [chosenPlan, setChosenPlan] = useState('FULL')
  const [method, setMethod] = useState({ value: 'BANK_TRANSFER', reset: false })
  const [cashReceipt, setCashReceipt] = useState(false)
  const [errors, setErrors] = useState({}) // 칸 이름 → 틀린 이유
  const [failure, setFailure] = useState(null) // 서버가 거절한 이유 { code, message, fieldErrors }

  const optionRejected = failure?.fieldErrors.some(({ field }) =>
    field === 'options' || field === 'options[0].optionId' || field === 'options[0].qty',
  )
  const plan = depositChoosable ? chosenPlan : 'FULL'
  const showMethods = cardOffered(departure.paymentMethods)
  const amountError = cardAmountError(plan, estimate)
  const isCard = method.value === 'CARD'
  // 방식 변경과 출발건 재조회 모두에 적용한다. 조건이 다시 맞아도 카드를 자동으로 선택하지 않는다.
  if (isCard && (!showMethods || amountError)) {
    setMethod({ value: 'BANK_TRANSFER', reset: true })
  }
  // "예약자와 동일"이면 첫 여행자의 이름·연락처는 예약자 칸을 따라간다
  const travelers = people.map((person, i) =>
    i === 0 && sameAsBooker ? { ...person, name: booker.name, phone: booker.phone, email: booker.email } : person,
  )
  const sortedTerms = [...terms].sort((a, b) => Number(b.required) - Number(a.required))
  const noTerms = terms.length === 0
  const requiresPhoneVerification = !initialMember.signedIn
  const previewMemberBlocked = initialMember.signedIn && memberBookingBlocked
  const phoneVerified = verifiedMethod !== null
  const allAgreed = !noTerms && terms.every((term) => agreed.has(term.id)) && (!isActivity || activityAgreed)

  // 고치기 시작한 칸의 오류를 지운다
  const clearError = (...keys) =>
    setErrors((current) => {
      if (!keys.some((key) => Object.hasOwn(current, key))) return current
      const next = { ...current }
      keys.forEach((key) => delete next[key])
      return next
    })
  // 결제 방식을 바꾸면 이전 선택에 대한 오류도 지운다
  const selectPlan = (value) => {
    setChosenPlan(value)
    clearError('paymentPlan', 'paymentMethod')
  }
  // 카드에서 무통장으로 돌아와도 이전 현금영수증 신청을 되살리지 않는다.
  const selectMethod = (value) => {
    setMethod({ value, reset: false })
    if (value === 'CARD') setCashReceipt(false)
    clearError('paymentMethod')
  }
  // 여행자 한 명의 칸을 바꾼다
  const updatePerson = (index, patch, key) => {
    setPeople((current) => current.map((p, i) => (i === index ? { ...p, ...patch } : p)))
    clearError(key)
  }
  // 약관 하나에 동의하거나 동의를 거둔다
  const toggleTerm = (id, checked) => {
    const next = new Set(agreed)
    if (checked) next.add(id)
    else next.delete(id)
    setAgreed(next)
    clearError('agreedTermIds')
  }
  // 전체 동의(체험 상품이면 면책·건강 안내 동의도 함께 바꾼다)
  const toggleAllTerms = (checked) => {
    setAgreed(checked ? new Set(terms.map((term) => term.id)) : new Set())
    if (isActivity) setActivityAgreed(checked)
    clearError('agreedTermIds', 'activityConsent')
  }
  // shortcut: 인증 업체가 정해질 때까지 누르면 바로 통과하는 가짜 인증으로 둔다(명세 C-10)
  const verifyBookerPhone = (method) => {
    setVerifiedMethod(method)
    clearError('phoneVerification')
  }

  /** 틀린 칸을 모은다. 칸 이름은 서버의 fieldErrors 와 같다(명세 C-10) */
  function validate() {
    const found = {}
    if (terms.some((term) => term.required && !agreed.has(term.id))) {
      found.agreedTermIds = '필수 약관에 모두 동의해 주세요.'
    }
    if (isActivity && !activityAgreed) {
      found.activityConsent = '체험 면책·건강 안내를 확인하고 동의해 주세요.'
    }
    if (requiresPhoneVerification && !phoneVerified) {
      found.phoneVerification = '예약자 휴대폰 본인인증을 완료해 주세요.'
    }
    if (!booker.name.trim()) found.bookerName = '예약자 이름을 입력해 주세요.'
    if (!isValidPhone(booker.phone)) found.bookerPhone = PHONE_MESSAGE
    if (!isValidEmail(booker.email)) found.bookerEmail = EMAIL_MESSAGE
    const today = koreaToday()
    travelers.forEach((person, i) => {
      const key = (field) => `travelers[${i}].${field}`
      if (!person.name.trim()) found[key('name')] = '이름을 입력해 주세요.'
      const birthDate = normalizeBirthDate(person.birthDate)
      if (!isDate(birthDate) || birthDate >= today || birthDate < '1900-01-01') {
        found[key('birthDate')] = BIRTH_MESSAGE
      }
      if (!person.gender) found[key('gender')] = '성별을 골라 주세요.'
      if (!isValidPhone(person.phone)) found[key('phone')] = PHONE_MESSAGE
      if (person.email.trim() && !isValidEmail(person.email)) found[key('email')] = EMAIL_MESSAGE
    })
    return found
  }

  /** 틀린 칸 가운데 화면에서 가장 위에 있는 칸으로 초점을 옮긴다. 칸이 없는 오류는 건너뛴다 */
  function focusFirst(keys) {
    const elements = keys.map((key) => document.getElementById(`field-${key}`)).filter((element) => element !== null)
    elements.sort((a, b) => (a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING ? -1 : 1))
    elements[0]?.focus()
  }

  /** 신청 단추: 화면에서 먼저 검사하고, 맞으면 서버에 보낸다. 성공하면 신청 완료(C-11)로 간다 */
  async function onSubmit(event) {
    event.preventDefault()
    if (submitting.current || reloading || reloadError || overLimit || noTerms || previewMemberBlocked || optionRejected) return
    const found = validate()
    setErrors(found)
    setFailure(null)
    if (Object.keys(found).length > 0) {
      focusFirst(Object.keys(found))
      return
    }

    const request = {
      departureId: departure.id,
      ...(singleRoom && { options: [{ optionId: singleRoom.optionId, qty: singleRoom.qty }] }),
      paymentPlan: plan,
      paymentMethod: method.value,
      expectedTotalAmount: estimate.totalAmount,
      // 예약금 방식이면 화면이 본 예약금도 보내 서버 계산과 견준다(명세 C-10). 전액이면 보내지 않는다
      expectedDepositAmount: plan === 'DEPOSIT' ? estimate.depositAmount : null,
      bookerName: booker.name.trim(),
      bookerPhone: booker.phone.trim(),
      bookerEmail: booker.email.trim(),
      travelers: travelers.map((person, i) => ({
        ageType: ageTypes[i],
        name: person.name.trim(),
        birthDate: normalizeBirthDate(person.birthDate),
        gender: person.gender,
        phone: person.phone.trim(),
        email: person.email.trim(),
      })),
      customerRequest: customerRequest.trim() || null,
      // 다시 불러온 약관에 없는 옛 판 번호는 보내지 않는다 — 새 판은 다시 동의받는다
      agreedTermIds: agreedTermIdsOf(terms, agreed),
      cashReceiptRequested: cashReceipt,
    }

    submitting.current = true
    setPending(true)
    // 제출 직전 로그인 상태를 다시 확인해 신청서를 열 때와 다르면 제출을 막는다(이슈 #492)
    let currentMember
    try {
      currentMember = await checkMemberSession()
    } catch (error) {
      if (!mounted.current) return
      const invalidKey = error instanceof ApiError && error.code === MEMBER_ACCOUNT_KEY_INVALID
      setFailure({
        status: !invalidKey && error instanceof ApiError ? error.status : 0,
        code: invalidKey ? MEMBER_ACCOUNT_KEY_INVALID : MEMBER_CHECK_FAILED,
        message: invalidKey ? error.message : MEMBER_CHECK_FAILED_MESSAGE,
        fieldErrors: [],
      })
      submitting.current = false
      setPending(false)
      return
    }
    if (!mounted.current) return
    const changedMessage = memberSessionChangedMessage(initialMember, currentMember)
    if (changedMessage) {
      setFailure({ status: 0, code: 'MEMBER_SESSION_CHANGED', message: changedMessage, fieldErrors: [] })
      submitting.current = false
      setPending(false)
      return
    }

    let created
    try {
      created = await createReservation(request, {
        memberReservation: initialMember.signedIn,
        previewBlocked: memberBookingBlocked,
      })
    } catch (error) {
      if (!mounted.current) return // 기다리는 사이 다른 화면으로 옮겼다
      const result = toFailure(error)
      const byField = Object.fromEntries(result.fieldErrors.map((e) => [e.field, e.reason]))
      setFailure(result)
      setErrors(byField)
      focusFirst(Object.keys(byField))
      const { reloadPrice, reloadPlan, reloadTerms } = bookingFailureActions(result)
      // 결제 방식 자체가 거절된 경우에만 전액으로 돌린다
      if (reloadPlan) setChosenPlan('FULL')
      // 신청서를 연 뒤 바뀐 값은 다시 불러오고 입력한 내용은 둔다(명세 C-10 오류)
      const reloadMethod = result.status === 400 && Object.hasOwn(byField, 'paymentMethod')
      if (reloadPrice || reloadPlan || reloadTerms || reloadMethod) onReload()
      submitting.current = false
      setPending(false)
      return
    }
    // 조회 확인을 두고 신청 완료로 간다. 이동하면 이 화면은 사라지므로 단추는 잠긴 채로 둔다.
    // 기다리는 사이 다른 화면으로 옮겼으면 조회 확인만 두고 옮기지 않는다(신청은 이미 접수됐다)
    saveAccess(created)
    if (mounted.current) navigate(`/reservations/${created.reservationNo}/complete`)
  }

  // 칸 하나의 틀린 이유(없으면 undefined)
  const err = (key) => errors[key]
  // 화면에 칸이 없는 서버 오류(출발건·예상 금액 등)는 알림에 같이 보인다
  const strayErrors = Object.entries(errors)
    .filter(([key]) => !isRenderedField(key, travelers.length))
  const { chooseDeparture, reloadPrice, reloadPlan, reloadTerms } = bookingFailureActions(failure)
  const accountChanged = failure?.code === 'MEMBER_SESSION_CHANGED'
    || failure?.code === MEMBER_ACCOUNT_KEY_INVALID
    || failure?.code === MEMBER_CHECK_FAILED
  const reloginRequired = failure?.status === 401 || failure?.code === UNAUTHORIZED
  const planErrorId = err('paymentPlan') ? 'field-paymentPlan-error' : undefined
  // 다시 불러오다 실패해 아직 옛 금액·약관이다(다시 시도하는 중이면 불러오는 중으로 본다)
  const reloadFailed = Boolean(reloadError) && !reloading

  return (
    <form onSubmit={onSubmit} noValidate className={styles.form}>
      <div className={styles.main}>
        {initialMember.signedIn && (previewMemberBlocked ? (
          <Notice>
            <p>{MEMBER_PREVIEW_BLOCKED_MESSAGE}</p>
            <p>로그아웃은 화면 위쪽 {initialMember.name ? `「${initialMember.name} 님」` : '회원 이름'} 메뉴에서 할 수 있습니다.
              로그아웃하면 홈으로 이동하고 작성한 내용은 남지 않으니 입력하기 전에 로그아웃해 주세요.</p>
          </Notice>
        ) : (
          <Notice tone="info">
            {initialMember.name ? <><strong>{initialMember.name}</strong> 님 계정으로</> : '로그인한 회원 계정으로'} 예약을
            신청합니다. 신청한 예약은 로그인 후 내 예약에서 확인할 수 있습니다.
          </Notice>
        ))}
        <Section title="선택한 여행">
          <DepartureSummary departure={departure} />
          <div className={styles.paxRow}>
            <span>{paxSummary(pax)}</span>
            <Link to={backHref} id="field-travelers">출발일·인원 바꾸기</Link>
          </div>
          {err('travelers') && <div id="traveler-count-error"><Notice>{err('travelers')}</Notice></div>}
        </Section>

        <Section title="예약자 정보" description={isCard ? '결제 안내와 예약 조회에 쓰입니다.' : '입금 안내와 예약 조회에 쓰입니다.'}>
          <div className={styles.grid}>
            <TextField
              id="bookerName"
              label="이름"
              value={booker.name}
              error={err('bookerName')}
              autoComplete="name"
              maxLength={50}
              onChange={(value) => {
                setBooker((c) => ({ ...c, name: value }))
                clearError('bookerName')
                if (sameAsBooker) clearError('travelers[0].name')
              }}
            />
            <TextField
              id="bookerPhone"
              label="휴대폰번호"
              type="tel"
              value={booker.phone}
              error={err('bookerPhone')}
              autoComplete="tel"
              placeholder="010-1234-5678"
              onChange={(value, event) => {
                const phone = reformatInput(event.target, formatPhoneInput, PHONE_DIGITS, booker.phone)
                setBooker((c) => ({ ...c, phone }))
                clearError('bookerPhone')
                if (sameAsBooker) clearError('travelers[0].phone')
              }}
            />
            <TextField
              id="bookerEmail"
              label="이메일"
              type="email"
              value={booker.email}
              error={err('bookerEmail')}
              autoComplete="email"
              placeholder="ieum@example.com"
              maxLength={100}
              className={styles.wide}
              onChange={(value) => {
                setBooker((c) => ({ ...c, email: value }))
                clearError('bookerEmail')
                if (sameAsBooker) clearError('travelers[0].email')
              }}
            />
          </div>
        </Section>

        <Section title="여행자 정보" description="여행하는 분 모두의 정보를 입력해 주세요. 이메일은 선택입니다.">
          <div className={styles.travelers}>
            {travelers.map((person, i) => {
              const key = (field) => `travelers[${i}].${field}`
              const linked = i === 0 && sameAsBooker
              return (
                <fieldset key={i} className={styles.traveler}>
                  <legend>
                    여행자 {i + 1} <span>· {AGE_TYPE_LABEL[ageTypes[i]]}</span>
                  </legend>
                  {i === 0 && (
                    <label className={styles.sameAsBooker}>
                      <input
                        type="checkbox"
                        checked={sameAsBooker}
                        onChange={(event) => {
                          setSameAsBooker(event.target.checked)
                          clearError(key('name'), key('phone'), key('email'))
                        }}
                      />
                      예약자와 동일
                    </label>
                  )}
                  <div className={styles.grid}>
                    <TextField
                      id={key('name')}
                      label="이름"
                      value={person.name}
                      error={err(key('name'))}
                      readOnly={linked}
                      maxLength={50}
                      onChange={(value) => updatePerson(i, { name: value }, key('name'))}
                    />
                    <TextField
                      id={key('birthDate')}
                      label="생년월일"
                      value={person.birthDate}
                      error={err(key('birthDate'))}
                      inputMode="numeric"
                      placeholder="1985-03-02"
                      onChange={(value, event) =>
                        updatePerson(
                          i,
                          { birthDate: reformatInput(event.target, formatBirthDateInput, BIRTH_DATE_DIGITS, person.birthDate) },
                          key('birthDate'),
                        )
                      }
                    />
                    <fieldset className={styles.genderField}>
                      <legend>
                        성별
                        <span aria-hidden="true">*</span>
                      </legend>
                      <div className={styles.genderOptions}>
                        {GENDERS.map((gender, g) => (
                          <label
                            key={gender}
                            className={`${styles.genderOption} ${person.gender === gender ? styles.genderSelected : ''}`}
                          >
                            <input
                              // 첫 칸에 id 를 달아 틀렸을 때 여기로 초점을 옮긴다
                              id={g === 0 ? `field-${key('gender')}` : undefined}
                              aria-invalid={err(key('gender')) ? true : undefined}
                              aria-describedby={err(key('gender')) ? `field-${key('gender')}-error` : undefined}
                              type="radio"
                              name={key('gender')}
                              value={gender}
                              checked={person.gender === gender}
                              onChange={() => updatePerson(i, { gender }, key('gender'))}
                              className="sr-only"
                            />
                            {GENDER_LABEL[gender]}
                          </label>
                        ))}
                      </div>
                      {err(key('gender')) && (
                        <p id={`field-${key('gender')}-error`} role="alert" className={styles.fieldError}>
                          {err(key('gender'))}
                        </p>
                      )}
                    </fieldset>
                    <TextField
                      id={key('phone')}
                      label="휴대폰번호"
                      type="tel"
                      value={person.phone}
                      error={err(key('phone'))}
                      readOnly={linked}
                      placeholder="010-1234-5678"
                      onChange={(value, event) =>
                        updatePerson(
                          i,
                          { phone: reformatInput(event.target, formatPhoneInput, PHONE_DIGITS, person.phone) },
                          key('phone'),
                        )
                      }
                    />
                    <TextField
                      id={key('email')}
                      label="이메일"
                      type="email"
                      required={false}
                      value={person.email}
                      error={err(key('email'))}
                      readOnly={linked}
                      maxLength={100}
                      className={styles.wide}
                      onChange={(value) => updatePerson(i, { email: value }, key('email'))}
                    />
                  </div>
                </fieldset>
              )
            })}
          </div>
          <p className={styles.passportNote}>
            여권 정보는 여기서 받지 않습니다. 예약이 확정되면 담당자가 따로 연락드립니다.
          </p>
        </Section>

        <Section title="요청사항">
          <Field
            id="field-customerRequest"
            label="담당자에게 전할 말 (선택)"
            hint={`${customerRequest.length}/500자`}
            error={err('customerRequest')}
          >
            <TextArea
              id="field-customerRequest"
              error={err('customerRequest')}
              value={customerRequest}
              onChange={(event) => {
                setCustomerRequest(event.target.value)
                clearError('customerRequest')
              }}
              rows={3}
              maxLength={500}
              placeholder="좌석, 식사, 유모차 등 미리 알려 주실 내용이 있으면 적어 주세요."
            />
          </Field>
        </Section>

        {requiresPhoneVerification && (
          <Section
            title="예약자 휴대폰 본인인증"
            description="예약 신청을 위해 PASS 앱 또는 문자로 본인인증을 완료해 주세요."
          >
            <div className={styles.verificationOptions} role="group" aria-label="휴대폰 본인인증 방식">
              <button
                id="field-phoneVerification"
                type="button"
                aria-pressed={verifiedMethod === 'PASS'}
                aria-invalid={err('phoneVerification') ? true : undefined}
                aria-describedby={err('phoneVerification') ? 'field-phoneVerification-error' : undefined}
                className={`${styles.verificationButton} ${verifiedMethod === 'PASS' ? styles.verificationSelected : ''}`}
                onClick={() => verifyBookerPhone('PASS')}
              >
                {verifiedMethod === 'PASS' ? 'PASS 앱 인증 완료' : 'PASS 앱 인증'}
              </button>
              <button
                id="field-phoneVerification-sms"
                type="button"
                aria-pressed={verifiedMethod === 'SMS'}
                className={`${styles.verificationButton} ${verifiedMethod === 'SMS' ? styles.verificationSelected : ''}`}
                onClick={() => verifyBookerPhone('SMS')}
              >
                {verifiedMethod === 'SMS' ? '문자 인증 완료' : '문자 인증'}
              </button>
            </div>
            {phoneVerified && (
              <p role="status" className={styles.verificationDone}>
                {verifiedMethod === 'PASS' ? 'PASS 앱' : '문자'} 본인인증이 완료되었습니다.
              </p>
            )}
            {err('phoneVerification') && (
              <p id="field-phoneVerification-error" role="alert" className={styles.fieldError}>
                {err('phoneVerification')}
              </p>
            )}
          </Section>
        )}

        <Section title="결제 방식" description={isCard
          ? '테스트 카드로 신청한 뒤 결제를 진행해 주세요.'
          : '무통장입금입니다. 입금 계좌와 기한은 신청 직후 알려 드립니다.'}>
          <div
            id="field-paymentPlan"
            tabIndex={-1}
            role={depositChoosable ? 'radiogroup' : 'group'}
            aria-label="결제 방식"
            aria-describedby={planErrorId}
          >
            {planErrorId && (
              <p id={planErrorId} role="alert" className={styles.planError}>
                {err('paymentPlan')}
              </p>
            )}
            {depositChoosable ? (
              <div className={styles.plans}>
                <PlanOption
                  selected={plan === 'FULL'}
                  disabled={showMethods && pending}
                  title={PAYMENT_PLAN_LABEL.FULL}
                  amount={estimate.totalAmount}
                  note={isCard ? '신청 뒤 총액을 한 번에 결제합니다.' : '신청 뒤 총액을 한 번에 입금합니다.'}
                  onSelect={() => selectPlan('FULL')}
                />
                <PlanOption
                  selected={plan === 'DEPOSIT'}
                  disabled={showMethods && pending}
                  title={PAYMENT_PLAN_LABEL.DEPOSIT}
                  amount={estimate.depositAmount}
                  note={`잔금 ${formatPrice(estimate.totalAmount - estimate.depositAmount)}은 출발 ${departure.balanceDueDays}일 전인 ${formatDate(
                    addDays(departure.departureDate, -departure.balanceDueDays),
                  )}까지 ${isCard ? '결제' : '입금'}합니다.`}
                  onSelect={() => selectPlan('DEPOSIT')}
                />
              </div>
            ) : (
              <p className={styles.fullOnly}>
                <strong>{PAYMENT_PLAN_LABEL.FULL}</strong>로 진행합니다.{' '}
                {fullOnlyReason}
              </p>
            )}
          </div>
          {(showMethods || err('paymentMethod') || method.reset) && (
            <div id="field-paymentMethod" tabIndex={-1} className={styles.method}
              role="group" aria-label="결제 수단" aria-describedby={err('paymentMethod') ? 'paymentMethod-error' : undefined}>
              {showMethods && (
                <div className={styles.methodOptions}>
                  <strong>결제 수단</strong>
                  {['BANK_TRANSFER', 'CARD'].map((value) => (
                    <label key={value} className={styles.sameAsBooker}>
                      <input type="radio" name="paymentMethod" value={value}
                        checked={method.value === value}
                        disabled={pending || reloading || (value === 'CARD' && Boolean(amountError))}
                        onChange={() => selectMethod(value)} />
                      {PAYMENT_METHOD_LABEL[value]}
                    </label>
                  ))}
                </div>
              )}
              {err('paymentMethod') && <p id="paymentMethod-error" role="alert" className={styles.fieldError}>
                {err('paymentMethod')}
              </p>}
              {showMethods && amountError && <p>{amountError}</p>}
              {method.reset && <p role="status">결제 수단을 무통장입금으로 변경했습니다.</p>}
              {isCard && <p role="status">시험 결제라 실제 돈은 나가지 않습니다. 신청한 뒤에는 수단을 바꿀 수 없습니다.</p>}
            </div>
          )}
          {/* 신청 여부만 받는다. 발급은 담당자가 사이트 밖에서 한다(명세 C-10, ui/customer.md C-10) */}
          <label className={`${styles.sameAsBooker} ${styles.cashReceipt}`}>
            <input
              type="checkbox"
              checked={cashReceipt}
              disabled={isCard || (showMethods && pending)}
              onChange={(event) => setCashReceipt(event.target.checked)}
            />
            현금영수증 신청
          </label>
        </Section>

        {/* 약관 동의는 입력·결제 방식을 다 보고 난 뒤, 신청 단추 바로 앞에 둔다(흔한 신청서 순서) */}
        <Section title="약관 동의" description="예약을 신청하려면 필수 약관에 동의해야 합니다.">
          <div className={styles.allTerms}>
            <label>
              <input
                id="field-agreedTermIds"
                type="checkbox"
                checked={allAgreed}
                disabled={noTerms}
                onChange={(event) => toggleAllTerms(event.target.checked)}
                aria-invalid={err('agreedTermIds') ? true : undefined}
                aria-describedby={err('agreedTermIds') ? 'field-agreedTermIds-error' : undefined}
              />
              전체 동의
            </label>
          </div>
          {noTerms && <Notice>동의할 약관을 준비 중입니다. 잠시 뒤 다시 확인해 주세요.</Notice>}
          {err('agreedTermIds') && (
            <p id="field-agreedTermIds-error" role="alert" className={`${styles.fieldError} ${styles.termsError}`}>
              {err('agreedTermIds')}
            </p>
          )}
          <ul className={styles.terms}>
            {sortedTerms.map((term) => (
              <li key={term.id}>
                <label className={styles.term}>
                  <input
                    type="checkbox"
                    checked={agreed.has(term.id)}
                    onChange={(event) => toggleTerm(term.id, event.target.checked)}
                  />
                  <span>
                    <span className={term.required ? styles.termRequired : styles.termOptional}>
                      [{term.required ? '필수' : '선택'}]
                    </span>
                    {term.title}
                  </span>
                </label>
                <details className={styles.termDetails}>
                  <summary>내용 보기 · {term.version}</summary>
                  <div className={styles.termBody}>
                    <RichText html={term.contentHtml} className={sharedStyles.richSmall} />
                  </div>
                </details>
              </li>
            ))}
            {isActivity && (
              <li>
                <div className={styles.activityConsentRow}>
                  <label className={styles.term}>
                    <input
                      id="field-activityConsent"
                      type="checkbox"
                      checked={activityAgreed}
                      onChange={(event) => {
                        setActivityAgreed(event.target.checked)
                        clearError('activityConsent')
                      }}
                      aria-invalid={err('activityConsent') ? true : undefined}
                      aria-describedby={err('activityConsent') ? 'field-activityConsent-error' : undefined}
                    />
                    <span>
                      <span className={styles.termRequired}>[필수]</span>
                      체험 면책·건강 안내 확인 및 동의
                    </span>
                  </label>
                  <a
                    href="/activity-notice"
                    target="_blank"
                    rel="noopener noreferrer"
                    className={styles.activityNoticeLink}
                  >
                    면책·건강 안내 보기
                  </a>
                </div>
                {err('activityConsent') && (
                  <p id="field-activityConsent-error" role="alert" className={`${styles.fieldError} ${styles.activityConsentError}`}>
                    {err('activityConsent')}
                  </p>
                )}
              </li>
            )}
          </ul>
        </Section>
      </div>

      <aside aria-label="결제 금액" className={styles.aside}>
        <div className={styles.amountCard}>
          <h2>결제 금액</h2>
          <ul className={styles.amountLines}>
            {estimate.lines.map((line) => (
              <li key={line.ageType}>
                <span>
                  {AGE_TYPE_LABEL[line.ageType]} {formatPrice(line.price)} × {line.count}
                </span>
                <span className="num">{formatPrice(line.amount)}</span>
              </li>
            ))}
            {singleRoom && (
              <li>
                <span>{singleRoom.name} {formatPrice(singleRoom.price)} × {singleRoom.qty}</span>
                <span className="num">{formatPrice(optionAmount)}</span>
              </li>
            )}
          </ul>
          <div className={styles.amountTotal}>
            <span>총 금액</span>
            <span className="num">{formatPrice(estimate.totalAmount)}</span>
          </div>
          <div className={styles.payNow}>
            <span>{plan === 'DEPOSIT' ? '지금 낼 예약금' : '지금 낼 금액'}</span>
            <span className="num">
              {formatPrice(plan === 'DEPOSIT' ? estimate.depositAmount : estimate.totalAmount)}
            </span>
          </div>

          {overLimit && (
            <p role="alert" className={styles.checkFields}>
              예약 총액이 {formatPrice(MAX_TOTAL_AMOUNT)}을 넘어 신청할 수 없습니다. 인원을 줄여 주세요.
            </p>
          )}

          {failure && (
            <div className={styles.failure}>
              <Notice>
                <p>{failure.message}</p>
                {strayErrors.map(([field, message]) => (
                  <p key={field} className={styles.failureLine}>
                    {message}
                  </p>
                ))}
                {optionRejected && (
                  <Link to={backHref} className={styles.failureLink}>상품 상세에서 1인실 다시 고르기</Link>
                )}
                {chooseDeparture && (
                  <Link
                    to={failure.code === DEPARTURE_NOT_FOUND ? '/products' : backHref}
                    className={styles.failureLink}
                  >
                    {failure.code === DEPARTURE_NOT_FOUND ? '여행 상품 보기' : '출발일·인원 다시 고르기'}
                  </Link>
                )}
                {reloadPrice && (
                  <p className={styles.failureLine}>
                    {reloading
                      ? '새 금액을 불러오는 중입니다…'
                      : reloadFailed
                        ? '새 금액을 불러오지 못했습니다.'
                        : '새 금액으로 다시 불러왔습니다. 확인하고 다시 신청해 주세요.'}
                  </p>
                )}
                {reloadPlan && (
                  <p className={styles.failureLine}>
                    {reloading
                      ? '결제 방식을 다시 확인하는 중입니다…'
                      : reloadFailed
                        ? '결제 방식을 다시 확인하지 못했습니다.'
                        : '이 출발일의 결제 방식을 다시 불러왔습니다. 확인하고 다시 신청해 주세요.'}
                  </p>
                )}
                {reloadTerms && (
                  <p className={styles.failureLine}>
                    {reloading
                      ? '최신 약관을 불러오는 중입니다…'
                      : reloadFailed
                        ? '최신 약관을 불러오지 못했습니다.'
                        : '최신 약관을 다시 불러왔습니다. 내용을 확인하고 다시 동의해 주세요.'}
                  </p>
                )}
                {reloginRequired && (
                  <>
                    <p className={styles.failureLine}>{MEMBER_RELOGIN_MESSAGE}</p>
                    <Link to="/login" className={styles.failureLink}>
                      다시 로그인하기
                    </Link>
                  </>
                )}
                {accountChanged && (
                  <div className={styles.failureActions}>
                    {/* 로그인되어 있으면 /login 은 홈으로 간다. 작성 중인 신청서를 잃지 않게 새 창으로 연다 */}
                    <Link to="/login" target="_blank" className={styles.failureLink}>
                      계정 확인·로그인 (새 창)
                    </Link>
                    <button
                      type="button"
                      className={styles.failureLinkButton}
                      onClick={() => window.location.reload()}
                    >
                      신청서 새로고침
                    </button>
                  </div>
                )}
              </Notice>
            </div>
          )}

          {Object.keys(errors).length > 0 && !failure && (
            <p role="alert" className={styles.checkFields}>
              입력하지 않았거나 확인이 필요한 칸이 있습니다.
            </p>
          )}

          {/* 다시 불러오다 실패했다 — 입력한 내용은 그대로 두고, 최신 금액·약관을 받을 때까지 신청하지 못하게 한다 */}
          {reloadFailed && (
            <>
              <ErrorMessage error={reloadError} onRetry={onReload} />
              <p className={styles.submitNote}>입력한 내용은 그대로 있습니다. 다시 불러온 뒤 신청해 주세요.</p>
            </>
          )}

          {/* 새 금액·약관을 다시 불러오는 동안(reloading)과 불러오지 못했을 때(reloadError)도 잠근다 — 옛 금액·약관으로 다시 보내지 않게 */}
          <button
            type="submit"
            disabled={pending || reloading || Boolean(reloadError) || overLimit || noTerms || previewMemberBlocked || optionRejected}
            className={styles.submit}
          >
            {pending ? '신청하는 중…' : '예약 신청하기'}
          </button>
          <p className={styles.submitNote}>
            신청 뒤 담당자가 확인하고 예약을 확정해 드립니다. 신청과 동시에 자리가 잡히지만,{' '}
            {isCard ? '결제 기한까지 결제가' : '입금 기한까지 입금이'} 확인되지 않으면 풀릴 수 있습니다.
          </p>
        </div>
      </aside>
    </form>
  )
}

/** 서버가 거절한 이유. ApiError 가 아니면(화면 코드의 잘못) 일반 문장으로 */
function toFailure(error) {
  if (error instanceof ApiError) {
    return { status: error.status, code: error.code, message: error.message, fieldErrors: error.fieldErrors ?? [] }
  }
  console.error(error) // 오류 객체만 찍는다 — 입력한 이름·연락처는 찍지 않는다
  return { status: 0, code: 'UNKNOWN', message: '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.', fieldErrors: [] }
}

/** 신청서에 입력 칸이 있는 서버 오류의 칸 이름인지 (없으면 알림에 보인다) */
function isRenderedField(key, travelerCount) {
  if (RENDERED_FIELDS.includes(key)) return true
  const match = /^travelers\[(\d+)\]\.(name|birthDate|gender|phone|email)$/.exec(key)
  return match !== null && Number(match[1]) < travelerCount
}

// 이름표 + 글자 입력 칸. id 는 서버 오류의 칸 이름(예: travelers[0].name)과 같고, 입력 칸 id 는 "field-" 를 붙인다
function TextField({ id, label, value, error, onChange, className, required = true, ...input }) {
  const fieldId = `field-${id}`
  return (
    <Field id={fieldId} label={label} required={required} error={error} className={className}>
      <TextInput {...input} id={fieldId} error={error} value={value} onChange={(event) => onChange(event.target.value, event)} />
    </Field>
  )
}

// 결제 방식 하나(전액 / 예약금 먼저). 고른 것은 남색 테두리
function PlanOption({ selected, disabled, title, amount, note, onSelect }) {
  return (
    <label className={`${styles.plan} ${selected ? styles.planSelected : ''}`}>
      <input type="radio" name="paymentPlan" checked={selected} disabled={disabled} onChange={onSelect} className="sr-only" />
      <span className={styles.planHead}>
        <span>{title}</span>
        <span className="num">{formatPrice(amount)}</span>
      </span>
      <span className={styles.planNote}>{note}</span>
    </label>
  )
}

export { ReservationForm }
