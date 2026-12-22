// C-11·C-13 결제창에서 돌아왔을 때 이 탭에서 시작한 주문과 대조한다.
import { createContext } from 'react'

// 복귀 화면과 승인·결과 조회 API를 모두 갖춘 앱에서만 켠다. 그 전에는 결제창을 열지 않는다.
export const CardPaymentReturnReady = createContext(false)
export const CARD_PAYMENT_SESSION = 'ieum-card-payment'

// 토큰과 업체 키를 복사하지 않는다. 탭에 저장할 수 없으면 결제창도 열지 않는다.
export function saveCardPayment({ reservationNo, payBy }, { orderId, paymentType, amount }) {
  const saved = JSON.stringify({ reservationNo, payBy, orderId, paymentType, amount })
  sessionStorage.setItem(CARD_PAYMENT_SESSION, saved)
  // 열지 못한 주문만 지운다. 다른 예약에서 새로 저장한 주문은 남긴다.
  return () => {
    if (sessionStorage.getItem(CARD_PAYMENT_SESSION) === saved) sessionStorage.removeItem(CARD_PAYMENT_SESSION)
  }
}
