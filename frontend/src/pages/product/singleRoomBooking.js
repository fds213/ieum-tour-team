import { estimateAmount } from '../../utils/estimate.js'

/** 1인실을 선택할 수 있는 여행자는 성인과 아동이다. */
export function singleRoomLimit(pax) {
  return pax.ADULT + pax.CHILD
}

/** 인원을 고치면서 1인실 수량이 새 상한을 넘으면 같이 줄인다. */
export function changeBookingPax(selection, ageType, delta) {
  const pax = { ...selection.pax, [ageType]: selection.pax[ageType] + delta }
  const singleRoomQty = Math.min(selection.singleRoomQty, singleRoomLimit(pax))
  return {
    pax,
    singleRoomQty,
    adjustedQty: singleRoomQty < selection.singleRoomQty ? singleRoomQty : null,
  }
}

/** 추가요금은 총액과 비율 예약금에 반영한다. 정액 예약금은 기존 연령별 계산을 따른다. */
export function estimateWithSingleRoom(prices, pax, depositRule, option, quantity) {
  const base = estimateAmount(prices, pax, depositRule)
  const singleRoomAmount = option ? option.price * quantity : 0
  const totalAmount = base.totalAmount + singleRoomAmount
  const depositAmount = depositRule.depositType === 'RATE'
    ? Math.floor(totalAmount * (depositRule.depositRate ?? 0) / 100)
    : base.depositAmount
  return { singleRoomAmount, totalAmount, depositAmount }
}

/** 0명일 때는 기존 예약 주소를 쓰고, 무료라도 선택했다면 옵션 ID와 수량을 같이 넘긴다. */
export function bookingHref(departureId, pax, option, quantity) {
  const query = new URLSearchParams({
    departureId,
    adult: pax.ADULT,
    child: pax.CHILD,
    infant: pax.INFANT,
  })
  if (option && quantity > 0) {
    query.set('optionId', option.optionId)
    query.set('optionQty', quantity)
  }
  return '/reservations/new?' + query.toString()
}
