import { estimateAmount } from '../../utils/estimate.js'

// 정액은 연령별 예약금을 유지하고, 비율은 1인실 추가 요금을 더한 뒤 원 미만을 버린다.
export function estimateBooking(departure, pax, optionAmount = 0) {
  const estimate = estimateAmount(departure.prices, pax, departure)
  const totalAmount = estimate.totalAmount + optionAmount
  const depositAmount = departure.depositType === 'RATE'
    ? Math.floor((totalAmount * (departure.depositRate ?? 0)) / 100)
    : estimate.depositAmount
  return { ...estimate, totalAmount, depositAmount }
}
