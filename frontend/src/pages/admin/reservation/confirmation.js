/** 추가요금만 받은 예약도 입금대기다. 관리자가 동의한 시점의 두 상태를 함께 보낸다. */
export function confirmationRequest({ status, paymentStatus }, reason, ask) {
  if (status !== 'REQUESTED') return null
  if (paymentStatus === 'UNPAID' && !ask('예약대금이 아직 입금되지 않았습니다. 입금 전에 예약을 확정하시겠습니까?')) {
    return null
  }
  return { fromStatus: status, fromPaymentStatus: paymentStatus, status: 'CONFIRMED', reason: reason.trim() }
}
