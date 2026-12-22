// A-31 상세 재조회와 직접 거절·취소

/** 앞서 받은 상세가 화면에 남아 있어도 최신 조회가 성공해야 다시 처리할 수 있다. */
export function detailState(loaded, retry) {
  const pending = loaded.retry !== retry
  return { pending, blocked: pending || !!loaded.error }
}

/** 입금과 좌석 반환이 엇갈릴 수 있는 주문인지 확인한다. */
export function checkingCard({ status }) {
  return status === 'CONFIRMING' || status === 'CHECK_REQUIRED'
}

/** 예약상태와 조회 상태에 따라 직접 거절·취소 동작을 정한다. */
export function directActions({ status, cardPayments }, blocked) {
  if (blocked || cardPayments?.some(checkingCard)) return []
  if (status === 'REQUESTED') return ['REJECTED', 'CANCELLED']
  return status === 'CONFIRMED' ? ['CANCELLED'] : []
}

/** 충돌 뒤 최신 상세에서도 같은 동작과 환불 등록이 가능할 때만 양식을 연다. */
export function canRegisterRefund(reservation, target) {
  return reservation.paidAmount > 0 && directActions(reservation, false).includes(target)
}
