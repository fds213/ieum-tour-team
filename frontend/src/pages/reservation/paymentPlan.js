// C-10 예약 신청서에서 전액만 가능한 이유를 하나 고른다. 예약금도 고를 수 있으면 null이다.
export function fullPaymentOnlyReason({ paymentPlans, paymentLimitAmount }, { totalAmount, depositAmount }) {
  if (!paymentPlans.includes('DEPOSIT')) return '출발이 가까워 예약금과 잔금을 나누어 낼 수 없습니다.'
  if (paymentLimitAmount != null && totalAmount <= paymentLimitAmount) {
    return '예약 총액이 기준 금액 이하여서 전액 결제만 가능합니다.'
  }
  if (depositAmount >= totalAmount) return '예약금이 총액과 같습니다.'
  return null
}
