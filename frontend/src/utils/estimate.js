/*
 * 예상 금액과 인원 선택 규칙. 상품 상세(C-04)의 인원·예상 금액, 예약 신청서(C-10)의 결제 금액,
 * 예약 가짜 데이터(mocks/reservation.js — 서버 대신 금액을 계산한다)가 같이 쓴다.
 * 규칙: docs/api/product.md 「C-04 상품 상세」 예약금 규칙 · 「C-04 출발일」 인원 선택
 *
 * 실제 금액은 예약 신청(C-10) 때 서버가 다시 계산한다 — 이 값은 고객이 미리 보는 값이다.
 * 서버와 계산이 다르면 신청이 거절된다(RESERVATION_PRICE_CHANGED). 규칙을 바꾸면 명세와 서버도 같이 바꾼다.
 *
 * 값의 모양
 * - pax(인원): { ADULT: 2, CHILD: 0, INFANT: 1 }
 * - prices(출발건의 연령별 1인 가격): [{ ageType: 'ADULT', price: 489000, ageRuleText }]
 * - rule(예약금 규칙): { depositType: 'FIXED'·'RATE', depositAmount, depositRate } — 상품 상세의 칸
 */

/** 연령 구분의 순서(성인 → 아동 → 유아) */
export const AGE_TYPES = ['ADULT', 'CHILD', 'INFANT']

/** 예약 총액 상한(docs/api/reservation.md 1.5). 같으면 되고 넘으면 신청할 수 없다. 서버 ReservationPriceCalculator와 같은 값 */
export const MAX_TOTAL_AMOUNT = 100_000_000_000

/** 예약 한 건의 여행자 수 상한(docs/api/reservation.md 1.6). 좌석을 쓰지 않거나 무료인 유아도 한 명으로 센다 */
export const MAX_TRAVELERS = 99

/**
 * 예상 금액. 돌려주는 값: { lines: [{ ageType, count, price, amount }], totalAmount, depositAmount }
 * lines 는 연령별 줄이고 인원이 0인 연령은 빠진다.
 */
export function estimateAmount(prices, pax, rule) {
  const lines = AGE_TYPES.flatMap((ageType) => {
    const count = pax[ageType]
    const price = prices.find((p) => p.ageType === ageType)?.price
    if (!count || price === undefined) return []
    return [{ ageType, count, price, amount: price * count }]
  })
  const totalAmount = lines.reduce((sum, line) => sum + line.amount, 0)

  let depositAmount
  if (rule.depositType === 'RATE') {
    // 총액의 N%. 원 단위 아래는 버린다
    depositAmount = Math.floor((totalAmount * (rule.depositRate ?? 0)) / 100)
  } else {
    // 1인 정액. 한 사람의 예약금은 그 사람의 가격을 넘지 않는다(유아 가격이 예약금보다 쌀 때)
    const perPerson = rule.depositAmount ?? 0
    depositAmount = lines.reduce((sum, line) => sum + Math.min(perPerson, line.price) * line.count, 0)
  }
  return { lines, totalAmount, depositAmount }
}

/**
 * 인원을 하나 더할 수 있는지. 규칙: docs/api/product.md 「C-04 출발일」 인원 선택
 * - 가격이 있는 연령만 고를 수 있다
 * - 합계는 남은 자리 이하 [미확정: 유아도 자리를 차지하는지 — 지금은 차지한다]
 * - 남은 자리가 null이면(최대 인원을 비운 출발건 — 정원 없음, #110) 정원으로는 합계를 묶지 않는다
 * - 정원과 상관없이 한 건에 MAX_TRAVELERS명까지다(#417)
 */
export function canAddPax(prices, pax, ageType, remainingPax) {
  if (!prices.some((p) => p.ageType === ageType)) return false
  if (totalPax(pax) >= MAX_TRAVELERS) return false
  return remainingPax == null || totalPax(pax) < remainingPax
}

/** 인원을 하나 뺄 수 있는지. 성인은 1명 이상 [확정] */
export function canRemovePax(pax, ageType) {
  return ageType === 'ADULT' ? pax.ADULT > 1 : pax[ageType] > 0
}

/** 인원 합계 */
export function totalPax(pax) {
  return pax.ADULT + pax.CHILD + pax.INFANT
}
