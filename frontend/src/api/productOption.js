/** A-15의 1인·전체 일정 기준 추가요금은 0원 이상 1억 원 이하의 원 단위 정수다. */
export function isSingleRoomOptionPrice(price) {
  return Number.isSafeInteger(price) && price >= 0 && price <= 100_000_000
}
