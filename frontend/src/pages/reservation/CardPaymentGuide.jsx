// C-11·C-13 카드 결제 안내. 승인과 결과 조회까지 준비한 뒤 서버가 허용한 예약만 결제한다. 현재 시각은 기한 표시에만 쓴다.
import { useContext, useEffect, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import {
  CARD_PAYMENT_CONFLICT, CARD_PAYMENT_EXPIRED, CARD_PAYMENT_IN_PROGRESS, CARD_PAYMENT_NOT_FOUND,
  CARD_PAYMENT_NOT_PAYABLE, RESERVATION_ACCESS_DENIED, prepareCardPayment,
} from '../../api/reservation.js'
import { formatDateTime, formatPrice } from '../../utils/format.js'
import { PAYMENT_TYPE_LABEL } from '../../utils/labels.js'
import { memberReservationLink } from '../member/reservationLinks.js'
import { CARD_PAYMENT_SESSION, CardPaymentReturnReady, saveCardPayment } from './cardPaymentSession.js'
import { readAccess } from './reservationAccess.js'
import { loadTossPayments, openCardPayment, TEST_CARD } from './tossPayments.js'
import styles from './Reservation.module.css'

const unavailable = '지금은 카드로 결제할 수 없습니다. 잠시 뒤 다시 시도해 주세요.'
// 회원 상세는 창에 돌아올 때마다 다시 그린다. 지금 연 화면에서만 안내를 이어 간다.
const notices = new WeakMap()
const refreshErrors = [CARD_PAYMENT_NOT_FOUND, CARD_PAYMENT_NOT_PAYABLE, CARD_PAYMENT_EXPIRED, CARD_PAYMENT_CONFLICT, RESERVATION_ACCESS_DENIED]

// 창을 열기만 한 주문이나 다른 예약의 주문으로 재결제를 권하지 않는다.
function returnedOrder(reservationNo, payBy) {
  try {
    const raw = sessionStorage.getItem(CARD_PAYMENT_SESSION)
    const order = JSON.parse(raw)
    if (order?.returned && order.reservationNo === reservationNo && order.payBy === payBy) {
      return { ...order, raw }
    }
  } catch {
    // 저장소를 쓸 수 없어도 서버가 준 결제 안내는 보인다.
  }
}

// 마감 시각과 같은 초까지는 기한 안이다. 뒤로 가기로 결제 전 화면이 복원되면 다시 조회한다.
export function CardPaymentGuide({ reservation, member, refresh, heading: Heading }) {
  const { reservationNo, cardPayment, nextPayment } = reservation
  const ready = useContext(CardPaymentReturnReady)
  const page = useLocation()
  const [order] = useState(() => notices.get(page) ?? returnedOrder(reservationNo, cardPayment?.payBy))
  const [progress, setProgress] = useState('idle')
  const state = progress === 'confirming' ? 'CONFIRMING' : cardPayment?.state
  const payBy = cardPayment?.payBy
  const toMember = payBy === 'MEMBER_SESSION' && !member
  useEffect(() => {
    if (!order || toMember) {
      return
    }
    if (state === 'PAYABLE') {
      const { paymentType, amount, declined, unavailable } = order
      notices.set(page, { paymentType, amount, declined, unavailable })
    } else {
      notices.delete(page)
      if (!order.failed && ['CONFIRMING', 'CHECK_REQUIRED', 'UNAVAILABLE'].includes(state)) {
        return
      }
    }
    try {
      if (sessionStorage.getItem(CARD_PAYMENT_SESSION) === order.raw) {
        sessionStorage.removeItem(CARD_PAYMENT_SESSION)
      }
    } catch {
      // 화면을 연 뒤 저장소 접근이 막힌 경우에도 상세는 그대로 둔다.
    }
  }, [order, state, page, toMember])
  const opening = useRef(false)
  const [now, setNow] = useState(Date.now)
  const cutoff = (Math.floor(Date.parse(nextPayment?.dueAt) / 1000) + 1) * 1000
  useEffect(() => {
    if (cutoff > now) {
      const timer = setTimeout(() => setNow(Date.now()), Math.min(cutoff - now, 2147483647))
      return () => clearTimeout(timer)
    }
  }, [now, cutoff])
  useEffect(() => {
    const restore = (event) => { if (event.persisted) refresh() }
    window.addEventListener('pageshow', restore)
    return () => window.removeEventListener('pageshow', restore)
  }, [refresh])

  if (state === 'NONE') return null
  const first = nextPayment && nextPayment.paymentType !== 'BALANCE'
  const retry = order && order.paymentType === nextPayment?.paymentType && order.amount === nextPayment?.amount
  const depositPaid = order?.paymentType === 'DEPOSIT' && nextPayment?.paymentType === 'BALANCE'
  const failure = order?.declined ? '카드 승인이 거절되었습니다.' : '결제가 완료되지 않았습니다.'

  // 화면을 떠나거나 회원 상세가 새로 열리면 앞선 요청으로 결제창을 열지 않는다.
  async function pay(event) {
    if (!ready || opening.current) return
    opening.current = true
    const button = event.currentTarget
    setProgress('opening')
    const access = { reservationNo, payBy }
    if (!member) access.accessToken = readAccess(reservationNo)
    let discard
    try {
      const order = await prepareCardPayment(access)
      if (!button.isConnected) return
      if (order.paymentType !== nextPayment.paymentType || order.amount !== nextPayment.amount) return refresh()
      if (!/^test_ck\S+$/.test(order.clientKey)) return setProgress('error')
      const sdk = await loadTossPayments()
      if (!button.isConnected) return
      discard = saveCardPayment(access, order)
      await openCardPayment(sdk, order)
      setProgress('idle')
    } catch (error) {
      if (!button.isConnected) return
      if (refreshErrors.includes(error?.code) || error?.status === 401) refresh()
      else setProgress(error?.code === CARD_PAYMENT_IN_PROGRESS ? 'confirming' : 'error')
      discard?.()
    } finally {
      opening.current = false
    }
  }

  let content
  if (state === 'PAYABLE' && nextPayment) {
    content = (
      <>
        {depositPaid && <p>예약금이 입금되었습니다.</p>}
        {retry && !order.unavailable && <p>{failure}</p>}
        <p className={`${styles.paymentAmount} num`}>{PAYMENT_TYPE_LABEL[nextPayment.paymentType]} {formatPrice(nextPayment.amount)}</p>
        <p className={styles.paymentDue}>결제 기한 <strong>{formatDateTime(nextPayment.dueAt)}</strong>
          {now >= cutoff && ' · 기한이 지났습니다.'}</p>
        {ready && <p>{TEST_CARD.name}로만 시험할 수 있습니다. 실제 돈은 나가지 않습니다.</p>}
        {(progress === 'error' || (retry && order.unavailable)) && <p role="alert">{unavailable}</p>}
        {!ready ? (
          <p>지금은 카드 결제를 이용할 수 없습니다. 담당자에게 문의해 주세요.</p>
        ) : toMember ? (
          <Link className={styles.primaryButton} to={memberReservationLink(1, reservationNo)}>내 예약에서 결제</Link>
        ) : (
          <button type="button" className={styles.primaryButton} disabled={progress === 'opening'} onClick={pay}>
            {progress === 'opening' ? '결제창을 여는 중…' : retry ? '다시 결제하기' : '테스트 결제'}
          </button>
        )}
        {first && now < cutoff && <p className={styles.paymentNote}>기한까지 입금이 확인되지 않으면 잡아 둔 자리가 풀릴 수 있습니다.</p>}
      </>
    )
  } else if (state === 'CONFIRMING') {
    content = (
      <>
        <p>결제를 확인하고 있습니다. 다시 결제하지 마세요.</p>
        <button type="button" className={styles.outlineButton} onClick={refresh}>결과 새로 보기</button>
      </>
    )
  } else if (state === 'CHECK_REQUIRED') {
    content = <p>담당자가 결제를 확인하고 있습니다. 다시 결제하지 마세요. 문의하실 때는 상담 전화로 예약번호를 알려 주세요.</p>
  } else if (state === 'CLOSED') {
    content = <p>{first && now >= cutoff && '첫 입금 기한이 지났습니다. '}지금은 이 예약을 카드로 결제할 수 없습니다. 담당자에게 문의해 주세요.</p>
  } else {
    content = <p>{unavailable}</p>
  }
  return (
    <section aria-labelledby="payment-guide-title" className={`${styles.payment} ${styles.stack} ${styles.cardGuide}`} aria-live="polite">
      <Heading id="payment-guide-title" className={styles.paymentTitle}>카드 결제 안내</Heading>
      {state === 'CLOSED' && order?.failed && <p>{failure}</p>}
      {content}
    </section>
  )
}
