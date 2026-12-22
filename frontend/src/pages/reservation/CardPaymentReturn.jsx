// C-11·C-13 결제창에서 돌아온 주문을 확인하고 예약 상세를 새로 연다.
import { useLayoutEffect, useRef, useState } from 'react'
import { Link, Navigate, useLocation } from 'react-router-dom'
import { getMemberReservation } from '../../api/member.js'
import { CARD_PAYMENT_UNAVAILABLE, confirmCardPayment, getCardPaymentResult, getReservation } from '../../api/reservation.js'
import { usePageTitle } from '../../utils/pageTitle.js'
import { isReservationNo } from '../../utils/validation.js'
import { memberReservationLink } from '../member/reservationLinks.js'
import { CARD_PAYMENT_SESSION } from './cardPaymentSession.js'
import { lookupHref, readAccess } from './reservationAccess.js'
import styles from './Reservation.module.css'

// 한 칸에 값이 둘이면 어느 쪽으로도 승인하지 않는다.
function single(params, name) {
  const values = params.getAll(name)
  return values.length === 1 ? values[0] : null
}

// 승인을 보낸 주문의 결과만 읽는다. 권한이 끝난 것만 알리고 그 밖의 실패는 예약 상세에서 확인한다.
async function readResult(access, orderId) {
  try {
    return { result: await getCardPaymentResult(access, orderId) }
  } catch (error) {
    if (error.status === 401 || error.status === 403) {
      throw error
    }
    return {}
  }
}

// 응답을 잃어도 승인을 다시 보내지 않는다. 조회로 알게 된 실패는 카드사 거절과 구별한다.
async function approve(access, orderId, body) {
  try {
    const result = await confirmCardPayment(access, orderId, body)
    return { result, declined: result.status === 'FAILED' }
  } catch (error) {
    if (error.status === 401 || error.status === 403) {
      throw error
    }
    if ([400, 404, 409].includes(error.status)) {
      return { unavailable: error.code === CARD_PAYMENT_UNAVAILABLE }
    }
    return readResult(access, orderId)
  }
}

// 결제 식별값은 승인 요청에만 쓰고, 주소·탭 저장소·상세 화면으로 넘기지 않는다.
async function finishPayment(success) {
  const params = new URLSearchParams(location.search)
  history.replaceState(history.state, '', location.pathname)
  // 창을 닫았을 때 주문번호·금액이 비어 있으면 이 탭의 값만 쓴다.
  for (const name of ['orderId', 'amount']) {
    if (!success && single(params, name) === '') {
      params.delete(name)
    }
  }
  const saved = JSON.parse(sessionStorage.getItem(CARD_PAYMENT_SESSION))
  // 승인을 보낸 뒤 새로고침한 화면이면 결과만 이어서 읽는다. 창을 닫고 돌아온 주문은 읽을 결과가 없다.
  const resumed = success && saved?.requested === true
  if (!saved || (saved.returned && !resumed)) {
    return null
  }
  const { reservationNo, payBy, orderId, paymentType, amount } = saved
  const member = payBy === 'MEMBER_SESSION'
  const paymentKey = single(params, 'paymentKey')
  const approving = success && !resumed
  if (typeof reservationNo !== 'string' || !isReservationNo(reservationNo)
      || (!member && payBy !== 'RESERVATION_TOKEN') || !['DEPOSIT', 'FULL', 'BALANCE'].includes(paymentType)
      || typeof orderId !== 'string' || !/^[a-zA-Z0-9_-]+$/.test(orderId)
      || !Number.isSafeInteger(amount) || amount < 100
      || ((approving || params.has('orderId')) && single(params, 'orderId') !== orderId)
      || ((approving || params.has('amount')) && single(params, 'amount') !== String(amount))
      || (approving && (!paymentKey?.trim() || paymentKey.length > 200))) {
    sessionStorage.removeItem(CARD_PAYMENT_SESSION)
    return null
  }

  const access = { reservationNo, payBy }
  if (!member) {
    access.accessToken = readAccess(reservationNo)
  }
  const allowed = member || Boolean(access.accessToken)
  // 만료 뒤 다시 인증해 연 상세에서도 이 주문과 대조한다. 새 결제창을 열면 새 주문으로 바뀐다.
  // 승인을 보내기 직전에 표시해, 응답을 기다리다 새로고침해도 두 번 보내지 않는다.
  const pending = JSON.stringify({ ...saved, returned: true, requested: resumed || (approving && allowed) })
  sessionStorage.setItem(CARD_PAYMENT_SESSION, pending)
  if (!allowed) {
    return null
  }
  const { result, declined, unavailable } = resumed ? await readResult(access, orderId)
    : approving ? await approve(access, orderId, { paymentKey, amount }) : {}
  if (!result) {
    // 창을 닫았거나 응답을 끝내 못 받았다. 상세까지 읽을 권한이 사라졌으면 두 조회 방법을 안내한다.
    if (member) {
      await getMemberReservation(reservationNo)
    } else {
      await getReservation(reservationNo, access.accessToken)
    }
  }
  if (sessionStorage.getItem(CARD_PAYMENT_SESSION) !== pending) {
    return null
  }
  if (result && (result.orderId !== orderId || result.amount !== amount || result.paymentType !== paymentType)) {
    sessionStorage.removeItem(CARD_PAYMENT_SESSION)
    return null
  }
  if (result?.status === 'APPROVED') {
    sessionStorage.removeItem(CARD_PAYMENT_SESSION)
  } else if (result?.status === 'FAILED' || unavailable) {
    sessionStorage.setItem(CARD_PAYMENT_SESSION, JSON.stringify({
      ...saved, returned: true, requested: false, failed: result?.status === 'FAILED', declined, unavailable,
    }))
  }
  return member ? memberReservationLink(1, reservationNo) : '/reservations/' + reservationNo
}

// 개발 모드에서 효과를 다시 실행해도 첫 요청의 결과만 기다린다.
export function CardPaymentReturn({ success = false }) {
  usePageTitle('카드 결제 확인')
  const { pathname, search, hash } = useLocation()
  const started = useRef(false)
  const [detail, setDetail] = useState()
  useLayoutEffect(() => {
    if (!started.current) {
      started.current = true
      finishPayment(success).then(setDetail, () => setDetail(null))
    }
  }, [success])

  if (detail) {
    return <Navigate replace to={detail} />
  }
  // 브라우저에서 지운 조회 문자열을 라우터의 현재 주소에서도 지운다.
  if (search || hash) {
    return <Navigate replace to={pathname} />
  }
  return (
    <div className={`${styles.container} ${styles.containerNarrow}`}>
      <meta name="robots" content="noindex, nofollow" />
      <h1 className={styles.pageTitle}>카드 결제 확인</h1>
      {detail === undefined ? (
        <p className={styles.lead} role="status">결제를 확인하고 있습니다.</p>
      ) : (
        <div className={`${styles.pageBody} ${styles.stack}`}>
          <p role="alert">결제 결과를 확인할 수 없습니다. 예약 상세에서 결제 내역을 확인해 주세요.</p>
          <div className={styles.buttonRow}>
            <Link className={styles.primaryButton} to={memberReservationLink()}>내 예약</Link>
            <Link className={styles.outlineButton} to={lookupHref()}>예약 조회</Link>
          </div>
        </div>
      )}
    </div>
  )
}
