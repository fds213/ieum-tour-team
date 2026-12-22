// C-10. 수단 목록이 없는 이전 응답도 무통장입금만 가능하다.
export function cardOffered(paymentMethods) {
  return Array.isArray(paymentMethods) && paymentMethods.includes('CARD')
}

// 1인실을 반영한 예상 금액으로 실제 한 번씩 결제할 금액을 확인한다.
export function cardAmountError(plan, { totalAmount, depositAmount }) {
  if (plan === 'DEPOSIT') {
    if (depositAmount < 100) return '예약금이 100원 미만이라 테스트 카드를 선택할 수 없습니다.'
    if (totalAmount - depositAmount < 100) return '잔금이 100원 미만이라 테스트 카드를 선택할 수 없습니다.'
  } else if (totalAmount < 100) {
    return '총액이 100원 미만이라 테스트 카드를 선택할 수 없습니다.'
  }
  return null
}
