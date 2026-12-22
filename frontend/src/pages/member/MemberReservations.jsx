// C-23 내 예약 목록과 회원 세션으로 여는 C-13 예약 상세
import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { flushSync } from 'react-dom'
import { Link, Navigate, useLocation, useNavigationType, useParams, useSearchParams } from 'react-router-dom'
import { getMemberReservation, getMemberReservations, memberPreview } from '../../api/member.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { ChevronIcon } from '../../components/Icons.jsx'
import { Loading } from '../../components/Loading.jsx'
import { Pagination } from '../../components/Pagination.jsx'
import { formatCount, formatDate, formatDateTime, formatPrice } from '../../utils/format.js'
import { usePageTitle } from '../../utils/pageTitle.js'
import { intParam } from '../../utils/query.js'
import { DetailView } from '../reservation/ReservationDetail.jsx'
import { PaymentStatusBadge, ReservationStatusBadge } from '../reservation/StatusBadge.jsx'
import { useSiteSettings } from '../reservation/useSiteSettings.js'
import { deniedReservationRedirect, memberReservationLink } from './reservationLinks.js'
import styles from './MemberReservations.module.css'

// 목록과 상세 주소를 바꿀 때 이전 응답과 예약자 정보가 남지 않도록 새로 연다.
export function MemberReservations() {
  const { reservationNo } = useParams()
  const [params] = useSearchParams()
  const page = intParam(params, 'page') || 1
  const { state, key } = useLocation()
  const denied = useNavigationType() === 'REPLACE' && state?.denied
  usePageTitle(reservationNo ? '내 예약 상세' : '마이페이지')

  return (
    <div className={styles.page}>
      <meta name="robots" content="noindex, nofollow" />
      {reservationNo ? (
        <Link className={styles.link} to={memberReservationLink(page)}><ChevronIcon direction="left" /> 내 예약 목록</Link>
      ) : (
        <header className={styles.heading}>
          <h1>마이페이지</h1>
          <p>로그인한 계정으로 신청한 예약을 확인하세요.</p>
        </header>
      )}
      {memberPreview && <p className={styles.preview}>체험용 예시입니다. 실제로 신청한 예약은 표시되지 않습니다.</p>}
      {reservationNo
        ? <MemberDetailRequest key={key} page={page} reservationNo={reservationNo} />
        : <ReservationRequest key={key} page={page} denied={denied} />}
    </div>
  )
}

// C-13과 같은 입금 안내를 위해 상세에서만 사이트 설정을 함께 읽는다.
function MemberDetailRequest({ page, reservationNo }) {
  const settings = useSiteSettings()
  return <ReservationRequest page={page} reservationNo={reservationNo} settings={settings} />
}

// 다른 창에서 계정이 바뀔 수 있어 세션을 다시 확인하기 전에 이전 예약부터 지운다.
function ReservationRequest({ page, reservationNo, denied, settings }) {
  const [result, setResult] = useState(null)
  const [attempt, setAttempt] = useState(0)
  const pendingDenied = useRef(denied)
  // 거절 안내를 실제로 표시한 뒤에만 다음 조회에서 지운다.
  useLayoutEffect(() => {
    if (result?.denied) pendingDenied.current = false
  }, [result])
  useEffect(() => {
    let sequence = 0
    let frame
    // 복귀 시 함께 오는 이벤트는 한 번만 처리하고, 이전 요청의 뒤늦은 응답은 버린다.
    function refresh(event) {
      const request = ++sequence
      cancelAnimationFrame(frame)
      if (event) flushSync(() => setResult(null))
      if (document.hidden || event?.type === 'pagehide') return
      frame = requestAnimationFrame(async () => {
        try {
          const data = await (reservationNo ? getMemberReservation(reservationNo) : getMemberReservations(page - 1))
          if (request === sequence) setResult({ data, denied: pendingDenied.current })
        } catch (error) {
          if (request === sequence) setResult({ error })
        }
      })
    }
    // 최초 페이지 표시와 달리 뒤로 가기로 문서를 복원할 때는 세션을 다시 확인한다.
    function restore(event) {
      if (event.persisted) refresh(event)
    }
    refresh()
    document.addEventListener('visibilitychange', refresh)
    window.addEventListener('pagehide', refresh)
    window.addEventListener('pageshow', restore)
    window.addEventListener('focus', refresh)
    return () => {
      sequence++
      cancelAnimationFrame(frame)
      document.removeEventListener('visibilitychange', refresh)
      window.removeEventListener('pagehide', refresh)
      window.removeEventListener('pageshow', restore)
      window.removeEventListener('focus', refresh)
    }
  }, [page, reservationNo, attempt])

  if (!result) return <Loading />
  return <ReservationResult {...result} page={page} reservationNo={reservationNo} settings={settings}
    retry={() => { setResult(null); setAttempt((n) => n + 1) }} />
}

// 회원에게 허용한 조회와 신청 직후의 조회는 권한이 다르다.
export function ReservationResult({ data, error, page, reservationNo, retry, denied, settings }) {
  if (error) {
    const redirect = deniedReservationRedirect(error, page, reservationNo)
    if (redirect) return <Navigate {...redirect} />
    if (error.status === 401 || error.status === 403) {
      return (
        <div className={styles.message}>
          <p role="alert">{error.status === 401 ? '내 예약을 보려면 로그인이 필요합니다.' : '회원 계정으로만 내 예약을 볼 수 있습니다.'}</p>
          <Link className={styles.link} to="/login">회원 로그인 <ChevronIcon /></Link>
        </div>
      )
    }
    return <ErrorMessage error={error} onRetry={retry} />
  }
  if (reservationNo) {
    if (settings === undefined) return <Loading />
    // cancelable은 예약 상태만 뜻한다. 회원 조회로는 취소를 요청할 수 없다.
    return <DetailView member refresh={retry} reservation={{ ...data, cancelable: false }} bankAccount={settings?.bankAccount ?? null} />
  }
  return (
    <>
      {denied && <p role="alert">이 계정으로 확인할 수 없는 예약입니다. 신청한 계정으로 로그인하거나 비회원 예약 조회를 이용해 주세요.</p>}
      <ReservationList result={data} />
    </>
  )
}

// 서버가 신청 시각 최신순으로 정렬한 목록을 그대로 보인다.
function ReservationList({ result: { content, page } }) {
  const current = page.number + 1
  return (
    <>
      <div className={styles.summary}>
        <strong>내 예약 · 전체 {formatCount(page.totalElements)}건</strong>
        <Link className={styles.link} to="/reservations/lookup">비회원 예약 조회 <ChevronIcon /></Link>
      </div>
      {content.length === 0 ? (
        <div className={styles.message}>
          <p>{current > 1 ? '이 쪽에는 예약이 없습니다.' : '이 계정으로 신청한 예약이 없습니다.'}</p>
          {current > 1 ? <Link className={styles.link} to={memberReservationLink()}>첫 쪽으로</Link>
            : <Link className={styles.link} to="/products">여행 상품 보기 <ChevronIcon /></Link>}
        </div>
      ) : (
        <ul className={styles.list}>
          {content.map((item) => (
            <li key={item.reservationNo}>
              <Link className={styles.row} to={memberReservationLink(current, item.reservationNo)}>
                <div className={styles.trip}>
                  <span className={styles.number}>{item.reservationNo}</span>
                  <strong>{item.productName}</strong>
                  <span>출발 {formatDate(item.departureDate)}</span>
                  <span>신청 {formatDateTime(item.requestedAt)}</span>
                </div>
                <div className={styles.order}>
                  <div className={styles.badges}>
                    <ReservationStatusBadge status={item.status} />
                    <PaymentStatusBadge status={item.paymentStatus} />
                  </div>
                  <strong className="num">{formatPrice(item.totalAmount)}</strong>
                  <span className={styles.link}>상세 보기 <ChevronIcon /></span>
                </div>
              </Link>
            </li>
          ))}
        </ul>
      )}
      <Pagination page={current} totalPages={page.totalPages} toHref={memberReservationLink} />
      <Link className={styles.link} to="/login">로그인 정보·로그아웃 <ChevronIcon /></Link>
    </>
  )
}
