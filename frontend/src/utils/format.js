import { KOREA_OFFSET_MS } from './dates.js'

/*
 * 화면에 금액·날짜·시각을 보여 주는 함수. 화면은 값을 직접 바꾸지 말고 이 함수로 보여 준다.
 * 날짜+시각은 언제나 한국 시간으로 보여 준다(docs/api/README.md 「날짜·시각」).
 */

const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토']

/** 숫자 11자리인 휴대폰 번호에만 하이픈을 붙인다. */
export function formatPhone(value) {
  return typeof value === 'string' ? value.replace(/^(\d{3})(\d{4})(\d{4})$/, '$1-$2-$3') : value
}

/** 1290000 → "1,290,000원" */
export function formatPrice(amount) {
  return `${amount.toLocaleString('ko-KR')}원`
}

/** 0원이 「무료」인 금액. 0 → "무료", 59000 → "59,000원" */
export function formatPriceOrFree(amount) {
  return amount === 0 ? '무료' : formatPrice(amount)
}

/** 달력 칸처럼 좁은 곳의 금액. 489000 → "48.9만", 1190000 → "119만", 0 → "무료" */
export function formatPriceShort(amount) {
  if (amount === 0) return '무료'
  if (amount < 10000) return amount.toLocaleString('ko-KR')
  const man = Math.round(amount / 1000) / 10 // 만 원 단위, 소수 한 자리
  if (man >= 100) return `${Math.round(man).toLocaleString('ko-KR')}만`
  return `${man.toLocaleString('ko-KR')}만`
}

/** 개수. 1284 → "1,284" */
export function formatCount(count) {
  return count.toLocaleString('ko-KR')
}

/** "2026-12-24" → "2026.12.24 (목)" */
export function formatDate(date) {
  const [year, month, day] = date.split('-')
  return `${year}.${month}.${day} (${weekdayOf(date)})`
}

/** "2026-12-24" → "12.24 (목)" */
export function formatShortDate(date) {
  const [, month, day] = date.split('-')
  return `${month}.${day} (${weekdayOf(date)})`
}

/** "2026-12" → "2026년 12월" */
export function formatMonth(month) {
  const [year, monthNo] = month.split('-')
  return `${year}년 ${Number(monthNo)}월`
}

/**
 * 날짜+시각을 한국 시간으로. "2026-12-24T09:30:00+09:00" → "2026.12.24 (목) 09:30"
 * 읽을 수 없는 값이면 받은 글을 그대로 돌려준다(화면이 빈칸이 되지 않게).
 */
export function formatDateTime(value) {
  const time = Date.parse(value)
  if (Number.isNaN(time)) return value
  const korea = new Date(time + KOREA_OFFSET_MS).toISOString() // 한국 시각을 UTC 모양으로 꺼낸다
  return `${formatDate(korea.slice(0, 10))} ${korea.slice(11, 16)}`
}

/**
 * 날짜+시각의 한국 날짜만. "2026-11-20T10:00:00+09:00" → "2026.11.20" (공지 등록일·약관 시행일)
 * 읽을 수 없는 값이면 받은 글을 그대로 돌려준다.
 */
export function formatDateOfDateTime(value) {
  const time = Date.parse(value)
  if (Number.isNaN(time)) return value
  return new Date(time + KOREA_OFFSET_MS).toISOString().slice(0, 10).replaceAll('-', '.')
}

/** 생년월일. "1985-03-02" → "1985.03.02" */
export function formatBirthDate(date) {
  return date.replaceAll('-', '.')
}

/** 박·일. (2, 3) → "2박 3일", (0, 1) → "당일" */
export function formatTripLength(nights, days) {
  if (nights === 0) return days <= 1 ? '당일' : `${days}일`
  return `${nights}박 ${days}일`
}

/** "2026-12-24" → "목" */
function weekdayOf(date) {
  const [year, month, day] = date.split('-').map(Number)
  return WEEKDAYS[new Date(Date.UTC(year, month - 1, day)).getUTCDay()]
}
