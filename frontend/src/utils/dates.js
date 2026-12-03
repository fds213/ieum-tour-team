/*
 * 날짜만 있는 값("2026-12-24")과 달("2026-12")을 다루는 함수. 규칙: docs/api/README.md 「날짜·시각」
 *
 * 날짜만 있는 값에는 시간대가 없다. 그래서 Date 로 바꿀 때는 언제나 UTC 자정으로 두고 UTC 함수로만 계산한다.
 * 브라우저가 어느 시간대에 있든 하루가 밀리지 않는다.
 */

/** 한국은 일광절약시간이 없어 언제나 UTC+9 다. */
export const KOREA_OFFSET_MS = 9 * 60 * 60 * 1000

/** 지금 한국 날짜 "YYYY-MM-DD". 컴퓨터 시간대가 한국이 아니어도 한국 날짜다. */
export function koreaToday(now = new Date()) {
  return new Date(now.getTime() + KOREA_OFFSET_MS).toISOString().slice(0, 10)
}

/** 시각을 한국 시간 날짜+시각 글로. → "2026-11-24T10:00:12+09:00" (API 가 보내는 모양) */
export function koreaIso(time = new Date()) {
  const ms = typeof time === 'number' ? time : time.getTime()
  return `${new Date(ms + KOREA_OFFSET_MS).toISOString().slice(0, 19)}+09:00`
}

/** 그날의 끝(한국 시간 23:59:59). 입금 기한처럼 "그날까지"인 기한에 쓴다. "2026-11-26" → "2026-11-26T23:59:59+09:00" */
export function endOfKoreaDay(date) {
  return `${date}T23:59:59+09:00`
}

/** 지금 한국 달 "YYYY-MM" */
export function koreaThisMonth(now = new Date()) {
  return koreaToday(now).slice(0, 7)
}

/** "YYYY-MM-DD" → UTC 자정의 Date */
function toUtcDate(date) {
  const [year, month, day] = date.split('-').map(Number)
  return new Date(Date.UTC(year, month - 1, day))
}

/** 날짜에 며칠을 더한다(빼려면 음수). */
export function addDays(date, days) {
  const value = toUtcDate(date)
  value.setUTCDate(value.getUTCDate() + days)
  return value.toISOString().slice(0, 10)
}

/** 요일. 0 = 일요일 … 6 = 토요일 */
export function dayOfWeek(date) {
  return toUtcDate(date).getUTCDay()
}

/** 달에 몇 달을 더한다(빼려면 음수). */
export function addMonths(month, months) {
  const [year, monthNo] = month.split('-').map(Number)
  return new Date(Date.UTC(year, monthNo - 1 + months, 1)).toISOString().slice(0, 7)
}

/** 그 달의 날 수 */
export function daysInMonth(month) {
  const [year, monthNo] = month.split('-').map(Number)
  return new Date(Date.UTC(year, monthNo, 0)).getUTCDate()
}

/** "YYYY-MM" 모양의 달인지. 주소 뒤 값처럼 사용자가 바꿀 수 있는 값을 검사할 때 쓴다. */
export function isMonth(value) {
  return typeof value === 'string' && /^\d{4}-(0[1-9]|1[0-2])$/.test(value)
}

/** "YYYY-MM-DD" 모양의 있는 날짜인지 */
export function isDate(value) {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false
  return toUtcDate(value).toISOString().slice(0, 10) === value
}
