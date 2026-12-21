// C-10 예약 신청서. 명세: docs/api/reservation.md 「C-10」 · 모양: docs/ui/customer.md C-10
import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { getTerms } from '../../api/content.js'
import { DEPARTURE_NOT_FOUND, getBookingDeparture, isMemberReservationBlocked } from '../../api/reservation.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Notice } from '../../components/FormField.jsx'
import { Loading } from '../../components/Loading.jsx'
import { NotFound } from '../../components/NotFound.jsx'
import { totalPax } from '../../utils/estimate.js'
import { usePageTitle } from '../../utils/pageTitle.js'
import { idParam, intParam, linkWith } from '../../utils/query.js'
import { EMPTY_LOAD, loadFailed, loadSucceeded } from './bookingLoad.js'
import { GUEST_SESSION, invalidAccountKeyError, isValidAccountKey, readMemberSession } from './memberSession.js'
import styles from './Reservation.module.css'
import formStyles from './ReservationForm.module.css'
import { ReservationForm } from './ReservationForm.jsx'

/*
 * 상품 상세(C-04)가 주소로 넘긴다: /reservations/new?departureId=&adult=&child=&infant= (명세 「C-04 출발일」 예약하기)
 * 주소는 사용자가 바꿀 수 있으니 믿지 않고, 서버(API)가 돌려준 출발건과 맞춰 본다.
 * 출발건은 GET /api/departures/{id}, 약관은 GET /api/terms(콘텐츠 영역)에서 가져온다.
 */

// 예약 신청서 화면. 출발건 번호가 바뀌면(주소를 바꾸면) key 로 새로 그려 이전 출발건이 남지 않게 한다.
function ReservationNew({ checkMemberSession = readMemberSession, memberBookingBlocked = isMemberReservationBlocked() } = {}) {
  usePageTitle('예약 신청')
  const [searchParams] = useSearchParams()
  const departureId = idParam(searchParams.get('departureId'))
  if (departureId === undefined) return <DepartureNotFound />
  return <NewReservationView key={departureId} departureId={departureId} checkMemberSession={checkMemberSession} memberBookingBlocked={memberBookingBlocked} />
}

// 출발건·약관과 신청서를 열 때의 로그인 상태를 불러와 신청서를 그린다
function NewReservationView({ departureId, checkMemberSession, memberBookingBlocked }) {
  const [searchParams] = useSearchParams()
  const [reload, setReload] = useState(0) // 가격·결제 방식·약관 판이 바뀌었을 때 출발건·약관을 다시 부른다(늘릴 때마다)
  const [memberRetry, setMemberRetry] = useState(0) // 처음 열 때 로그인 확인이 실패해 다시 시도할 때만 늘린다
  // 마지막으로 받은 출발건·약관 또는 오류를, 그것을 부른 조건(key)과 함께 둔다(bookingLoad.js)
  const [loaded, setLoaded] = useState(EMPTY_LOAD)
  // 신청서를 처음 열 때의 로그인 상태를 기억한다 — 가격·약관 재조회(reload)로는 덮어쓰지 않는다
  const [memberLoaded, setMemberLoaded] = useState({ ready: false, session: GUEST_SESSION, error: null })
  const requestKey = `${departureId}|${reload}`

  useEffect(() => {
    let ignore = false
    checkMemberSession()
      .then((session) => {
        if (session?.signedIn && !isValidAccountKey(session.accountKey)) {
          throw invalidAccountKeyError()
        }
        if (!ignore) setMemberLoaded({ ready: true, session, error: null })
      })
      .catch((error) => {
        if (!ignore) setMemberLoaded({ ready: false, session: GUEST_SESSION, error })
      })
    return () => {
      ignore = true
    }
  }, [departureId, memberRetry, checkMemberSession])

  useEffect(() => {
    let ignore = false
    Promise.all([getBookingDeparture(departureId), getTerms()])
      .then(([departure, terms]) => {
        if (!ignore) setLoaded(loadSucceeded(requestKey, departure, terms))
      })
      .catch((error) => {
        // 신청서를 띄운 뒤 다시 부르다 실패하면 신청서는 그대로 두고 실패만 알린다 — 입력이 지워지지 않게
        if (!ignore) setLoaded((previous) => loadFailed(previous, requestKey, error))
      })
    return () => {
      ignore = true
    }
  }, [requestKey, departureId])

  // 다시 부르는 중에도 받아 둔 신청서는 그대로 보인다 — 입력한 내용이 지워지지 않게(새 값이 오면 금액만 바뀐다)
  const { departure, terms, error, reloadError } = loaded
  if (error?.code === DEPARTURE_NOT_FOUND) return <DepartureNotFound />

  let body
  if (error || memberLoaded.error) {
    body = (
      <ErrorMessage
        error={error ?? memberLoaded.error}
        onRetry={() => {
          if (error) setReload((n) => n + 1)
          if (memberLoaded.error) setMemberRetry((n) => n + 1)
        }}
      />
    )
  } else if (!departure || !memberLoaded.ready) {
    body = <Loading />
  } else {
    body = (
      <BookingForm
        departure={departure}
        terms={terms}
        searchParams={searchParams}
        initialMember={memberLoaded.session}
        checkMemberSession={checkMemberSession}
        memberBookingBlocked={memberBookingBlocked}
        onReload={() => setReload((n) => n + 1)}
        reloading={loaded.key !== requestKey}
        reloadError={reloadError}
      />
    )
  }

  return (
    <div className={`${styles.container} ${styles.containerWide}`}>
      {/* 예약 화면은 개인 정보가 있어 검색엔진이 담지 않게 한다 */}
      <meta name="robots" content="noindex, nofollow" />
      <h1 className={styles.pageTitle}>예약 신청</h1>
      <div className={styles.pageBody}>{body}</div>
    </div>
  )
}

// 출발건과 주소의 인원을 맞춰 보고, 신청할 수 있으면 신청서를 그린다
function BookingForm({ departure, terms, searchParams, initialMember = GUEST_SESSION, checkMemberSession = readMemberSession, memberBookingBlocked = isMemberReservationBlocked(), onReload, reloading, reloadError }) {
  const backHref = linkWith(`/products/${departure.productId}`, new URLSearchParams(), {
    month: departure.departureDate.slice(0, 7),
    date: departure.departureDate,
    departureId: departure.id,
  })
  if (!departure.bookable) {
    return <Blocked backHref={backHref}>신청할 수 없는 출발일입니다. 마감되었거나 자리가 없습니다.</Blocked>
  }

  // 인원: 성인은 1명 이상, 가격이 없는 연령은 0명. 정원이 있는 경우에만 남은 자리와 비교한다.
  const has = (ageType) => departure.prices.some((p) => p.ageType === ageType)
  const pax = {
    ADULT: Math.max(1, intParam(searchParams, 'adult') ?? 1),
    CHILD: has('CHILD') ? (intParam(searchParams, 'child') ?? 0) : 0,
    INFANT: has('INFANT') ? (intParam(searchParams, 'infant') ?? 0) : 0,
  }
  const travelerCount = totalPax(pax)
  if (travelerCount > 99) {
    return <Blocked backHref={backHref}>한 번에 최대 99명까지 신청할 수 있습니다. 인원을 줄여 주세요.</Blocked>
  }
  if (typeof departure.remainingPax === 'number' && travelerCount > departure.remainingPax) {
    return (
      <Blocked backHref={backHref}>
        남은 자리({departure.remainingPax}석)보다 많은 인원입니다. 인원을 다시 골라 주세요.
      </Blocked>
    )
  }
  const optionIds = searchParams.getAll('optionId')
  const optionQtys = searchParams.getAll('optionQty')
  const optionId = idParam(optionIds[0])
  const qty = intParam(searchParams, 'optionQty')
  const availableOption = departure.singleRoomOption
  const hasOption = optionIds.length > 0 || optionQtys.length > 0
  if (hasOption && (
    optionIds.length !== 1 || optionQtys.length !== 1 || !optionId
    || optionId !== availableOption?.optionId || availableOption.visible === false
    || !qty || qty > pax.ADULT + pax.CHILD
  )) {
    return <Blocked backHref={backHref}>선택한 1인실 옵션을 신청할 수 없습니다. 상품 상세에서 다시 골라 주세요.</Blocked>
  }
  const singleRoom = hasOption ? { ...availableOption, qty } : null

  // 신청 때 동의받는 약관 가운데 이 상품(국내·해외)에 맞는 것만
  const bookingTerms = terms
    .filter((term) => term.agreeAtBooking && (term.appliesTo === 'ALL' || term.appliesTo === departure.regionType))
    .map(({ id, title, version, contentHtml, required }) => ({ id, title, version, contentHtml, required }))

  return (
    <ReservationForm
      // 인원이 바뀌면(주소를 바꾸면) 여행자 칸 수가 달라지므로 새로 그린다
      key={`${pax.ADULT}-${pax.CHILD}-${pax.INFANT}-${optionId ?? 0}-${qty ?? 0}`}
      departure={departure}
      pax={pax}
      singleRoom={singleRoom}
      terms={bookingTerms}
      backHref={backHref}
      initialMember={initialMember}
      checkMemberSession={checkMemberSession}
      memberBookingBlocked={memberBookingBlocked}
      onReload={onReload}
      reloading={reloading}
      reloadError={reloadError}
    />
  )
}

// 신청할 수 없을 때: 이유와 「출발일·인원 다시 고르기」(→ 상세)
function Blocked({ backHref, children }) {
  return (
    <div className={formStyles.blocked}>
      <Notice>{children}</Notice>
      <Link to={backHref} className={styles.primaryButton}>
        출발일·인원 다시 고르기
      </Link>
    </div>
  )
}

// 출발일을 고르지 않았거나, 없거나 보이지 않는 출발건 — API 의 404 DEPARTURE_NOT_FOUND
function DepartureNotFound() {
  return (
    <NotFound
      title="신청할 수 없는 출발일입니다"
      text="출발일을 먼저 고른 뒤 예약을 신청해 주세요. 이미 마감되었거나 없는 출발일일 수 있습니다."
      linkTo="/products"
      linkText="여행 상품 보기"
    />
  )
}

export { BookingForm, ReservationNew }
