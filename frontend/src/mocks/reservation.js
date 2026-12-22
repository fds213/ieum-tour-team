import { ApiError, isMocked } from '../api/client.js'
import { completionAction } from '../pages/admin/reservation/completion.js'
import { addDays, addMonths, endOfKoreaDay, isDate, koreaIso, koreaToday } from '../utils/dates.js'
import { AGE_TYPES, MAX_TOTAL_AMOUNT, totalPax } from '../utils/estimate.js'
import { estimateBooking } from '../pages/reservation/bookingEstimate.js'
import {
  isReservationNo,
  isValidEmail,
  isValidPhone,
  normalizePhone,
  normalizeReservationNo,
} from '../utils/validation.js'
import { adminSiteSettingsMock, termsMock } from './content.js'
import { memberMeMock, meMock } from './member.js'
import { mockRefundCompletedAt } from './refundState.js'
import { adminDeparturesMock, adminProductEditMock, adminProductListMock, departuresMock, departureWithProductMock } from './product.js'

/*
 * 예약 영역의 가짜 데이터(가짜 서버). 서버가 없을 때 src/api/reservation.js 의 함수가 이 값을 돌려준다.
 * 명세: docs/api/reservation.md — 이 파일과 명세가 다르면 명세가 맞다. 서버를 만들 때 규칙의 예시로 쓸 수 있다.
 *
 * - 서버가 할 일(입력 검사·금액 계산·좌석·조회 확인·조회 시도 횟수 제한)을 명세대로 흉내 낸다.
 * - 오류 코드는 src/api/reservation.js 가 같은 이름으로 내보낸다(DEPARTURE_FULL 등). 이름을 바꾸면 둘 다 바꾼다.
 * - 출발건·가격은 상품 가짜 데이터(mocks/product.js)에서 찾는다. 서버 예시 데이터(db/02_product_sample.sql)와
 *   번호·가격 규칙이 같아서, 상품만 실제 서버로 돌릴 때(npm run dev)도 같은 출발건이 나온다
 *   [가정: 예시 데이터를 고치거나 관리자가 출발건을 바꾸면 어긋난다 — 예약 서버 API가 생기면 이 문제는 없어진다].
 * - 함수의 now 는 "지금"이다. 시험할 때 시각을 고정하려고 받는다. 화면에서는 넘기지 않는다.
 */

const ACCESS_TTL_MS = 30 * 60 * 1000 // 조회 확인 유효 시간 (명세 1.2)
const LOOKUP_MAX_FAILURES = 5 // 연속으로 틀릴 수 있는 횟수 (명세 C-12)
const LOOKUP_BLOCK_MS = 10 * 60 * 1000 // 넘으면 막는 시간
// 국내 기준은 10만 원으로 둔다. 성인 5만 9천 원 상품은 한 명이면 전액만, 두 명이면 예약금도 가능하다.
const DOMESTIC_FULL_PAYMENT_LIMIT = 100_000

const PHONE_REASON = '휴대폰 번호는 010으로 시작하는 숫자 11자리로 입력해 주세요. 예: 010-1234-5678'
const EMAIL_REASON = '이메일 주소를 확인해 주세요. 예: ieum@example.com'

// ── 가짜 서버가 기억해 두는 것 (실제로는 서버의 DB) ──────────────────

/*
 * 예약·좌석·조회 확인·조회 실패 횟수. 브라우저 탭의 sessionStorage 에도 적어 둔다 —
 * 새로고침해도 신청한 예약을 다시 볼 수 있게(실제 서버처럼). 탭을 닫으면 사라지고, 다른 탭과는 나누지 않는다 [가정].
 * sessionStorage 를 쓸 수 없으면(시험용 Node 등) 메모리에만 둔다.
 */
const STORE_KEY = 'ieum-mock-reservation-store'
let store = null

/** 가짜 서버의 저장소. 처음 부를 때 sessionStorage 에서 꺼낸다 */
function mockStore() {
  if (store) return store
  let saved
  try {
    saved = JSON.parse(sessionStorage.getItem(STORE_KEY))
  } catch {
    saved = null
  }
  store = {
    // 출발건 id → 가짜 데이터가 정한 예약 인원에 더해 이 화면에서 신청받은 인원(남은 자리에서 뺀다)
    extraReserved: new Map(saved?.extraReserved ?? []),
    // 예약번호 → 저장한 예약(가리기 전 값 그대로)
    reservations: new Map(saved?.reservations ?? []),
    adminSamples: saved?.adminSamples,
    // 조회 확인 토큰 → { reservationNo, expiresAtMs }
    tokens: new Map(saved?.tokens ?? []),
    // 예약번호 → { count(연속으로 틀린 횟수), blockedUntilMs }
    lookupFailures: new Map(saved?.lookupFailures ?? []),
    seeded: saved?.seeded ?? false,
  }
  return store
}

/** 바꾼 저장소를 sessionStorage 에 적는다. 못 적으면(쓸 수 없는 환경) 메모리에만 남는다 */
function saveStore() {
  const s = mockStore()
  try {
    sessionStorage.setItem(
      STORE_KEY,
      JSON.stringify({
        extraReserved: [...s.extraReserved],
        reservations: [...s.reservations],
        adminSamples: s.adminSamples,
        tokens: [...s.tokens],
        lookupFailures: [...s.lookupFailures],
        seeded: s.seeded,
      }),
    )
  } catch {
    // 적지 못해도 이 탭의 메모리에는 남아 있다
  }
}

/** 시험에서 처음 상태로 되돌린다 */
export function resetReservationMock() {
  store = null
  try {
    sessionStorage.removeItem(STORE_KEY)
  } catch {
    // sessionStorage 가 없는 환경
  }
}

// ── 날짜 규칙 (명세 1.5) ────────────────────────────────────────

/** 첫 입금은 기본 48시간, 출발 전날까지. 0일 설정이거나 당일 출발이면 신청한 날까지다. */
function depositDueAtOf(requestedAt, departureDate) {
  const { unpaidReleaseDays } = adminSiteSettingsMock()
  const today = requestedAt.slice(0, 10)
  if (unpaidReleaseDays === 0 || departureDate <= today) return endOfKoreaDay(today)
  const due = koreaIso(Date.parse(requestedAt) + unpaidReleaseDays * 86_400_000)
  const limit = endOfKoreaDay(addDays(departureDate, -1))
  return due < limit ? due : limit
}

/** 잔금 기한 = 출발일 − balanceDueDays, 그날 23:59:59 (한국 시간) */
function balanceDueAtOf(departureDate, balanceDueDays) {
  return endOfKoreaDay(addDays(departureDate, -balanceDueDays))
}

/** 지금 고를 수 있는 결제 방식. 잔금 기한이 첫 입금 기한보다 늦어야 예약금 방식을 고를 수 있다 */
export function paymentPlansOf(departureDate, balanceDueDays, requestedAt) {
  return balanceDueAtOf(departureDate, balanceDueDays) > depositDueAtOf(requestedAt, departureDate)
    ? ['FULL', 'DEPOSIT'] : ['FULL']
}

// ── 신청서용 출발건 ─────────────────────────────────────────────

/** 출발건과 상품을 찾는다. 없거나 보이지 않으면 404 DEPARTURE_NOT_FOUND */
function findDeparture(id, now) {
  const found = departureWithProductMock(id, now, !isMocked('products'))
  if (!found) throw new ApiError(404, 'DEPARTURE_NOT_FOUND', '신청할 수 없는 출발일입니다.')
  return found
}

/**
 * GET /api/departures/{id} — 신청서(C-10)용 출발건(BookingDeparture). 없거나 보이지 않으면 404.
 * 남은 자리는 이 탭에서 신청받은 인원만큼 줄인다(상품 상세의 출발건 목록에는 줄지 않는다 — 상품 영역 가짜 데이터는 그대로 둔다).
 */
export function bookingDepartureMock(id, now = new Date()) {
  const { departure, product } = findDeparture(id, now)
  const remainingPax = typeof departure.remainingPax === 'number'
    ? Math.max(0, departure.remainingPax - (mockStore().extraReserved.get(departure.id) ?? 0))
    : null
  return {
    ...departure,
    remainingPax,
    bookable: departure.bookable && (remainingPax === null || remainingPax > 0),
    productId: product.id,
    productName: product.name,
    thumbnailUrl: product.thumbnailUrl,
    regionType: product.regionType,
    productType: adminProductEditMock(product.id).productType,
    nights: product.nights,
    days: product.days,
    depositType: product.depositType,
    depositAmount: product.depositAmount,
    depositRate: product.depositRate,
    balanceDueDays: product.balanceDueDays,
    paymentPlans: paymentPlansOf(departure.departureDate, product.balanceDueDays, koreaIso(now)),
    paymentMethods: ['BANK_TRANSFER'],
    paymentLimitAmount: product.regionType === 'DOMESTIC' ? DOMESTIC_FULL_PAYMENT_LIMIT : null,
    singleRoomOption: product.id === 3 ? { optionId: 12, name: '1인실 추가', price: 50_000 } : null,
  }
}

// ── 조회 확인 (명세 1.2) ────────────────────────────────────────

/** 헷갈리는 0·O·1·I 를 뺀 글자 */
const ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'

/** 무작위 글자. 알파벳이 32자라 256 % 32 == 0 — 치우침이 없다 */
function randomText(length) {
  const bytes = crypto.getRandomValues(new Uint8Array(length))
  return Array.from(bytes, (byte) => ALPHABET[byte % ALPHABET.length]).join('')
}

/** 이 예약에만 쓰는 조회 확인을 새로 만든다(ReservationAccess) */
function issueAccess(reservationNo, nowMs) {
  const { tokens } = mockStore()
  for (const [token, entry] of tokens) if (entry.expiresAtMs <= nowMs) tokens.delete(token) // 만료된 것을 치운다
  const accessToken = randomText(32)
  const expiresAtMs = nowMs + ACCESS_TTL_MS
  tokens.set(accessToken, { reservationNo, expiresAtMs })
  saveStore()
  return { reservationNo, accessToken, accessExpiresAt: koreaIso(expiresAtMs) }
}

/** 조회 확인이 이 예약번호의 것이고 만료되지 않았는지. 아니면 403 — 없는 예약번호도 같다(명세 1.2) */
function requireAccess(reservationNo, accessToken, nowMs) {
  const no = normalizeReservationNo(reservationNo)
  const entry = mockStore().tokens.get(accessToken)
  const reservation = mockStore().reservations.get(no)
  if (!entry || !reservation || entry.reservationNo !== no || entry.expiresAtMs <= nowMs) {
    throw new ApiError(
      403,
      'RESERVATION_ACCESS_DENIED',
      '예약 조회 확인이 끝났습니다. 예약번호와 휴대폰번호로 다시 확인해 주세요.',
    )
  }
  return reservation
}

// ── 예약 신청 ──────────────────────────────────────────────────

/** 글이면 앞뒤 빈칸을 지운 값, 아니면 빈 글 */
function text(value) {
  return typeof value === 'string' ? value.trim() : ''
}

/** 입력이 명세(docs/api/reservation.md C-10)에 맞는지. 틀린 칸을 모두 모은다 → [{ field, reason }] */
function validateCreate(input, departure, today) {
  const errors = []
  const add = (field, reason) => errors.push({ field, reason })

  if (!departure.paymentPlans.includes(input.paymentPlan)) {
    add('paymentPlan', '선택할 수 없는 결제 방식입니다.')
  }
  if (!departure.paymentMethods.includes(input.paymentMethod ?? 'BANK_TRANSFER')) {
    add('paymentMethod', '지금은 카드 결제를 신청할 수 없습니다.')
  }

  const bookerName = text(input.bookerName)
  if (!bookerName) add('bookerName', '예약자 이름을 입력해 주세요.')
  else if (bookerName.length > 50) add('bookerName', '이름은 50자 이하로 입력해 주세요.')
  if (!isValidPhone(text(input.bookerPhone))) add('bookerPhone', PHONE_REASON)
  if (!isValidEmail(text(input.bookerEmail))) add('bookerEmail', EMAIL_REASON)

  const travelers = Array.isArray(input.travelers) ? input.travelers : []
  if (travelers.length === 0) {
    add('travelers', '여행자 정보를 입력해 주세요.')
  } else {
    let adults = 0
    travelers.forEach((raw, i) => {
      const t = typeof raw === 'object' && raw !== null ? raw : {}
      const key = (field) => `travelers[${i}].${field}`
      const ageType = t.ageType
      if (!AGE_TYPES.includes(ageType) || !departure.prices.some((p) => p.ageType === ageType)) {
        add(key('ageType'), '선택할 수 없는 연령 구분입니다.')
      } else if (ageType === 'ADULT') {
        adults += 1
      }
      const name = text(t.name)
      if (!name) add(key('name'), '이름을 입력해 주세요.')
      else if (name.length > 50) add(key('name'), '이름은 50자 이하로 입력해 주세요.')
      const birthDate = t.birthDate
      if (!isDate(birthDate) || birthDate >= today || birthDate < '1900-01-01') {
        add(key('birthDate'), '생년월일을 확인해 주세요. 예: 1985-03-02')
      }
      if (t.gender !== 'MALE' && t.gender !== 'FEMALE') add(key('gender'), '성별을 골라 주세요.')
      if (!isValidPhone(text(t.phone))) add(key('phone'), PHONE_REASON)
      if (t.email != null && t.email !== '' && !isValidEmail(text(t.email))) add(key('email'), EMAIL_REASON)
    })
    if (adults === 0) add('travelers', '성인이 1명 이상 있어야 합니다.')
  }

  const expected = input.expectedTotalAmount
  if (typeof expected !== 'number' || !Number.isInteger(expected) || expected < 0) {
    add('expectedTotalAmount', '화면이 본 총액이 올바르지 않습니다.')
  }
  const expectedDeposit = input.expectedDepositAmount
  if (input.paymentPlan === 'DEPOSIT'
    && (typeof expectedDeposit !== 'number' || !Number.isInteger(expectedDeposit) || expectedDeposit < 0)) {
    add('expectedDepositAmount', '화면이 본 예약금이 올바르지 않습니다.')
  }

  if (typeof input.cashReceiptRequested !== 'boolean') {
    add('cashReceiptRequested', '현금영수증 신청 여부를 골라 주세요.')
  }

  const request = input.customerRequest
  if (request != null && (typeof request !== 'string' || request.length > 500)) {
    add('customerRequest', '요청사항은 500자 이하로 적어 주세요.')
  }

  const terms = termsMock()
    .filter((term) => term.agreeAtBooking && (term.appliesTo === 'ALL' || term.appliesTo === departure.regionType))
  const agreed = Array.isArray(input.agreedTermIds) ? input.agreedTermIds : []
  if (agreed.some((id) => !terms.some((t) => t.id === id))) {
    add('agreedTermIds', '이 예약에 적용되지 않는 약관입니다.')
  } else if (agreed.length === 0 || terms.some((term) => term.required && !agreed.includes(term.id))) {
    add('agreedTermIds', '필수 약관에 모두 동의해 주세요.')
  }
  return errors
}

/** 여행자 목록에서 연령별 인원을 센다 */
function countPax(travelers) {
  const pax = { ADULT: 0, CHILD: 0, INFANT: 0 }
  for (const traveler of travelers) pax[traveler.ageType] += 1
  return pax
}

/** 새 예약번호 IE-YYMMDD-XXXXXX (명세 1.1) */
function newReservationNo(today) {
  const { reservations } = mockStore()
  for (;;) {
    const no = `IE-${today.slice(2).replaceAll('-', '')}-${randomText(6)}`
    if (!reservations.has(no)) return no
  }
}

/** 신청 내용으로 저장할 예약을 만든다. 금액·기한은 서버가 계산한다(명세 1.5) */
function buildReservation(reservationNo, departure, cancelPolicyHtml, request, now, memberReservation = false, option = null) {
  const pax = countPax(request.travelers)
  const estimate = estimateBooking(departure, pax, option?.amount)
  const priceOf = (ageType) => departure.prices.find((p) => p.ageType === ageType).price
  return {
    reservationNo,
    memberReservation,
    status: 'REQUESTED',
    paymentStatus: 'UNPAID',
    paymentPlan: request.paymentPlan,
    requestedAt: koreaIso(now),
    confirmedAt: null,
    cancelRequestedAt: null,
    cancelReason: null,
    departure: {
      id: departure.id,
      productId: departure.productId,
      productName: departure.productName,
      thumbnailUrl: departure.thumbnailUrl,
      nights: departure.nights,
      days: departure.days,
      departureDate: departure.departureDate,
      returnDate: departure.returnDate,
      startTime: departure.startTime,
      departurePlace: departure.departurePlace,
      flightInfo: departure.flightInfo,
    },
    paxAdult: pax.ADULT,
    paxChild: pax.CHILD,
    paxInfant: pax.INFANT,
    totalAmount: estimate.totalAmount,
    depositAmount: estimate.depositAmount,
    depositDueAt: depositDueAtOf(koreaIso(now), departure.departureDate),
    balanceDueAt:
      request.paymentPlan === 'DEPOSIT' ? balanceDueAtOf(departure.departureDate, departure.balanceDueDays) : null,
    payments: [],
    options: option ? [option] : [],
    bookerName: request.bookerName.trim(),
    bookerPhone: normalizePhone(request.bookerPhone), // 숫자만
    bookerEmail: request.bookerEmail.trim(),
    customerRequest: text(request.customerRequest) || null,
    cashReceiptRequested: request.cashReceiptRequested ?? null,
    // 연령 순(성인·아동·유아)으로 보인다. 같은 연령끼리는 신청한 순서 그대로(정렬이 안정적이다)
    travelers: request.travelers
      .map((t) => ({
        ageType: t.ageType,
        name: t.name.trim(),
        birthDate: t.birthDate,
        gender: t.gender,
        phone: normalizePhone(t.phone),
        email: text(t.email) || null,
        price: priceOf(t.ageType),
      }))
      .sort((a, b) => AGE_TYPES.indexOf(a.ageType) - AGE_TYPES.indexOf(b.ageType)),
    cancelPolicyHtml,
    agreedTermIds: [...request.agreedTermIds],
  }
}

/** 입력 오류(400 INVALID_INPUT) — fieldErrors 는 [{ field, reason }] */
function invalidInput(fieldErrors) {
  return new ApiError(400, 'INVALID_INPUT', '입력한 내용을 확인해 주세요.', fieldErrors)
}

// 1인실 요청을 검사하고 신청 당시 표시 값을 저장한다.
function snapshotSingleRoom(options, available, pax) {
  if (options == null || (Array.isArray(options) && options.length === 0)) return null
  if (!Array.isArray(options) || options.length !== 1 || options[0] == null) {
    throw invalidInput([{ field: 'options', reason: '1인실 옵션은 한 종류만 선택할 수 있습니다.' }])
  }
  const { optionId, qty } = options[0]
  if (!Number.isSafeInteger(optionId) || optionId < 1) {
    throw invalidInput([{ field: 'options[0].optionId', reason: '옵션 번호는 양의 정수여야 합니다.' }])
  }
  if (!Number.isInteger(qty) || qty < 1) {
    throw invalidInput([{ field: 'options[0].qty', reason: '옵션 수량은 양의 정수여야 합니다.' }])
  }
  if (qty > pax.ADULT + pax.CHILD) {
    throw invalidInput([{ field: 'options', reason: '1인실 수량은 성인과 아동의 합계 이하여야 합니다.' }])
  }
  if (optionId !== available?.optionId) {
    throw invalidInput([{ field: 'options', reason: '선택한 1인실 옵션을 신청할 수 없습니다.' }])
  }
  const { name, price } = available
  return { name, qty, price, amount: price * qty }
}

/** 현재 가짜 회원 세션. 로그인해 있지 않으면 null */
function currentMemberMock() {
  try {
    return memberMeMock()
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) return null
    throw error
  }
}

/** POST /api/reservations — 예약 신청. 돌려주는 값: ReservationCreated { reservationNo, accessToken, accessExpiresAt } */
export function createReservationMock(body, now = new Date(), { memberReservation = false } = {}) {
  const member = currentMemberMock()
  if (memberReservation && !member) {
    throw new ApiError(401, 'UNAUTHORIZED', '로그인이 필요합니다.')
  }
  const input = typeof body === 'object' && body !== null ? body : {}
  const departureId = input.departureId
  if (typeof departureId !== 'number' || !Number.isInteger(departureId)) {
    throw invalidInput([{ field: 'departureId', reason: '출발일을 골라 주세요.' }])
  }
  const departure = bookingDepartureMock(departureId, now) // 없으면 404
  const today = koreaToday(now)

  const errors = validateCreate(input, departure, today)
  if (errors.length > 0) throw invalidInput(errors)

  const pax = countPax(input.travelers)
  const option = snapshotSingleRoom(input.options, departure.singleRoomOption, pax)
  if (!departure.bookable) {
    throw new ApiError(409, 'DEPARTURE_NOT_BOOKABLE', '마감되었거나 신청할 수 없는 출발일입니다. 다른 출발일을 골라 주세요.')
  }
  if (typeof departure.remainingPax === 'number' && totalPax(pax) > departure.remainingPax) {
    throw new ApiError(
      409,
      'DEPARTURE_FULL',
      `남은 자리(${departure.remainingPax}석)보다 많은 인원입니다. 인원을 줄이거나 다른 출발일을 골라 주세요.`,
    )
  }
  const { totalAmount, depositAmount } = estimateBooking(departure, pax, option?.amount)
  if (totalAmount > MAX_TOTAL_AMOUNT) {
    throw invalidInput([{ field: 'travelers', reason: '예약 총액은 1,000억 원을 넘을 수 없습니다. 인원을 줄여 주세요.' }])
  }
  if (input.paymentPlan === 'DEPOSIT' && depositAmount >= totalAmount) {
    // 예약금이 총액 이상이면 나눠 낼 잔금이 없다 (명세 1.5)
    throw invalidInput([{ field: 'paymentPlan', reason: '예약금이 총액과 같아 전액 결제만 선택할 수 있습니다.' }])
  }
  if (input.expectedTotalAmount !== totalAmount
    || (input.paymentPlan === 'DEPOSIT' && input.expectedDepositAmount !== depositAmount)) {
    throw new ApiError(
      409,
      'RESERVATION_PRICE_CHANGED',
      '총액이나 예약금이 바뀌었습니다. 새 금액을 확인하고 다시 신청해 주세요.',
    )
  }
  if (input.paymentPlan === 'DEPOSIT' && departure.paymentLimitAmount != null && totalAmount <= departure.paymentLimitAmount) {
    throw invalidInput([{ field: 'paymentPlan', reason: '예약 총액이 기준 금액 이하여서 전액 결제만 가능합니다.' }])
  }

  const s = mockStore()
  const { product } = findDeparture(departureId, now)
  const reservation = buildReservation(
    newReservationNo(today),
    departure,
    product.cancelPolicyHtml,
    input,
    now,
    Boolean(member),
    option,
  )
  s.reservations.set(reservation.reservationNo, reservation)
  s.extraReserved.set(departure.id, (s.extraReserved.get(departure.id) ?? 0) + totalPax(pax)) // 좌석을 잡는다
  saveStore()
  return issueAccess(reservation.reservationNo, now.getTime())
}

// ── 비회원 조회 ────────────────────────────────────────────────

/** POST /api/reservations/lookup — 조회 확인. 돌려주는 값: ReservationAccess */
export function lookupReservationMock(body, now = new Date()) {
  const reservationNo = normalizeReservationNo(text(body?.reservationNo))
  const errors = []
  if (!isReservationNo(reservationNo)) {
    errors.push({ field: 'reservationNo', reason: '예약번호를 확인해 주세요. 예: IE-261124-K7M3Q9' })
  }
  if (!isValidPhone(text(body?.bookerPhone))) errors.push({ field: 'bookerPhone', reason: PHONE_REASON })
  if (errors.length > 0) throw invalidInput(errors)

  ensureSeeded(now)
  const s = mockStore()
  const nowMs = now.getTime()
  const failure = s.lookupFailures.get(reservationNo)
  if (failure && failure.blockedUntilMs > nowMs) {
    throw new ApiError(
      429,
      'RESERVATION_LOOKUP_LIMITED',
      '조회를 여러 번 잘못 시도하셨습니다. 10분 뒤에 다시 시도해 주세요.',
    )
  }

  const reservation = s.reservations.get(reservationNo)
  if (!reservation || reservation.memberReservation || reservation.bookerPhone !== normalizePhone(body.bookerPhone)) {
    // 예약번호가 없는 것과 휴대폰이 틀린 것을 구별하지 않는다(명세 C-12). 없는 번호도 횟수를 센다
    const count = (failure?.count ?? 0) + 1
    s.lookupFailures.set(
      reservationNo,
      count >= LOOKUP_MAX_FAILURES ? { count: 0, blockedUntilMs: nowMs + LOOKUP_BLOCK_MS } : { count, blockedUntilMs: 0 },
    )
    saveStore()
    throw new ApiError(404, 'RESERVATION_LOOKUP_FAILED', '예약번호와 휴대폰번호가 맞지 않습니다. 다시 확인해 주세요.')
  }
  s.lookupFailures.delete(reservationNo)
  return issueAccess(reservation.reservationNo, nowMs)
}

// ── 예약 상세 ──────────────────────────────────────────────────

/** 숫자만인 휴대폰을 가린다. 01012345678 → 010-****-5678 (명세 1.3) */
export function maskPhone(digits) {
  return digits.length === 11
    ? `${digits.slice(0, 3)}-****-${digits.slice(7)}`
    : `${digits.slice(0, 3)}-***-${digits.slice(6)}`
}

/** ieum@example.com → ie***@example.com. 아이디가 2글자 이하면 1글자만 남긴다 (명세 1.3) */
export function maskEmail(email) {
  const [id, domain = ''] = email.split('@')
  return `${id.slice(0, id.length <= 2 ? 1 : 2)}***@${domain}`
}

/** 지금 낼 돈 (명세 1.5.1). 낼 것이 없으면 null */
function nextPaymentOf(r, balanceAmount) {
  if (r.status !== 'REQUESTED' && r.status !== 'CONFIRMED') return null
  if (r.paymentStatus === 'UNPAID') {
    return r.paymentPlan === 'FULL'
      ? { paymentType: 'FULL', amount: r.totalAmount, dueAt: r.depositDueAt }
      : { paymentType: 'DEPOSIT', amount: r.depositAmount, dueAt: r.depositDueAt }
  }
  if (r.paymentStatus === 'DEPOSIT_PAID' && balanceAmount > 0 && balanceAmount < r.totalAmount) {
    return {
      paymentType: 'BALANCE',
      amount: balanceAmount,
      dueAt: r.balanceDueAt ?? r.depositDueAt,
    }
  }
  return null
}

/** 저장한 예약 → 응답(ReservationDetail). 연락처는 가리고, 화면이 다시 계산하지 않게 계산해 보낸다 */
function toDetail(r) {
  const { active, paidAmount, balanceAmount } = paymentTotals(r)
  return {
    reservationNo: r.reservationNo,
    status: r.status,
    paymentStatus: r.refund?.refundedAt ? 'REFUNDED' : r.paymentStatus,
    paymentPlan: r.paymentPlan,
    paymentMethod: 'BANK_TRANSFER',
    cardPayment: null,
    requestedAt: r.requestedAt,
    confirmedAt: r.confirmedAt,
    cancelRequestedAt: r.cancelRequestedAt,
    cancelReason: r.cancelReason,
    cancelable: r.status === 'REQUESTED' || r.status === 'CONFIRMED',
    departure: r.departure,
    paxAdult: r.paxAdult,
    paxChild: r.paxChild,
    paxInfant: r.paxInfant,
    totalAmount: r.totalAmount,
    depositAmount: r.depositAmount,
    paidAmount,
    depositDueAt: r.depositDueAt,
    balanceDueAt: r.balanceDueAt,
    nextPayment: nextPaymentOf(r, balanceAmount),
    payments: active.sort((a, b) => Date.parse(a.paidAt) - Date.parse(b.paidAt))
      .map(({ paymentType, amount, paidAt }) => ({ paymentType, amount, paidAt })),
    bookerName: r.bookerName,
    bookerPhone: maskPhone(r.bookerPhone),
    bookerEmail: maskEmail(r.bookerEmail),
    customerRequest: r.customerRequest,
    travelers: r.travelers.map(({ ageType, name, birthDate, gender, price }) => ({ ageType, name, birthDate, gender, price })),
    options: r.options ?? [],
    cancelPolicyHtml: r.cancelPolicyHtml,
  }
}

/** GET /api/reservations/{reservationNo} — 예약 상세. 조회 확인이 없거나 만료되면 403 */
export function reservationDetailMock(reservationNo, accessToken, now = new Date()) {
  ensureSeeded(now)
  return toDetail(requireAccess(reservationNo, accessToken, now.getTime()))
}

// ── 취소 요청 ──────────────────────────────────────────────────

/** POST /api/reservations/{reservationNo}/cancel-request — 취소 요청. 돌려주는 값: CancelRequestResult */
export function cancelRequestMock(reservationNo, accessToken, reason, now = new Date()) {
  ensureSeeded(now)
  const reservation = requireAccess(reservationNo, accessToken, now.getTime())

  // 줄바꿈은 1자로 센다(명세 C-14) — \r\n 은 \n 하나로 바꾼 뒤 센다
  const cleaned = text(typeof reason === 'string' ? reason.replaceAll('\r\n', '\n') : reason)
  if (!cleaned) throw invalidInput([{ field: 'reason', reason: '취소 사유를 입력해 주세요.' }])
  if (cleaned.length > 500) {
    throw invalidInput([{ field: 'reason', reason: '취소 사유는 500자 이하로 적어 주세요.' }])
  }
  if (reservation.status !== 'REQUESTED' && reservation.status !== 'CONFIRMED') {
    throw new ApiError(
      409,
      'RESERVATION_INVALID_STATUS',
      '취소 요청을 할 수 없는 예약입니다. 이미 취소를 요청했거나 처리가 끝난 예약입니다.',
    )
  }
  // 서버의 지금 시각이 접수 시각이다 — 수수료를 가르는 기준 (명세 C-14)
  reservation.statusHistory?.unshift({
    field: 'STATUS', fromValue: reservation.status, toValue: 'CANCEL_REQUESTED', createdAt: koreaIso(now),
    changedByType: 'CUSTOMER', changedById: null, changedByName: null, reason: cleaned,
  })
  reservation.status = 'CANCEL_REQUESTED'
  reservation.cancelRequestedAt = koreaIso(now)
  reservation.cancelReason = cleaned
  saveStore()
  return {
    reservationNo: reservation.reservationNo,
    status: 'CANCEL_REQUESTED',
    cancelRequestedAt: reservation.cancelRequestedAt,
  }
}

// ── 시험용 예약 ────────────────────────────────────────────────

/** 시험용 예약의 예약자 휴대폰. 예약 조회 화면(가짜 데이터일 때)이 안내한다 */
export const DEMO_PHONE = '010-0000-0000'

/** 시험용 예약 넷 — 상태가 다르다. 예약 조회 화면(가짜 데이터일 때)이 안내한다 */
export const DEMO_RESERVATIONS = [
  { reservationNo: 'IE-DEMO-0001', state: '입금 대기' },
  { reservationNo: 'IE-DEMO-0002', state: '확정·예약금 입금' },
  { reservationNo: 'IE-DEMO-0003', state: '취소 요청 중' },
  { reservationNo: 'IE-DEMO-0004', state: '여행 완료' },
]

/** 시험용 예약의 출발건: 상품 3(제주)에서 30일 뒤 이후의 예약할 수 있는 첫 출발건 */
function demoDeparture(now) {
  const from = addDays(koreaToday(now), 30)
  for (const month of [from.slice(0, 7), addMonths(from.slice(0, 7), 1)]) {
    const found = departuresMock(3, month, now).find((d) => d.bookable && d.departureDate >= from)
    if (found) return found
  }
  return null
}

/**
 * 조회 화면을 바로 볼 수 있게 상태가 다른 예약 넷을 처음 부를 때 만든다.
 * 신청 → 입금대기 / 확정·예약금 입금 / 취소 요청 / 여행 완료. 좌석은 잡지 않는다(출발건 남은 자리가 변하지 않게).
 */
function ensureSeeded(now) {
  const s = mockStore()
  if (s.seeded) return
  s.seeded = true

  const found = demoDeparture(now)
  if (!found) {
    saveStore()
    return
  }
  const departure = bookingDepartureMock(found.id, now)
  const { product } = findDeparture(found.id, now)

  const hoursAgo = (hours) => new Date(now.getTime() - hours * 3_600_000)
  const traveler = (ageType, name, birthDate) => ({
    ageType,
    name,
    birthDate,
    gender: 'FEMALE',
    phone: DEMO_PHONE,
    email: 'demo@example.com',
  })
  const make = (reservationNo, travelers, plan, ago) =>
    buildReservation(
      reservationNo,
      departure,
      product.cancelPolicyHtml,
      {
        paymentPlan: plan,
        bookerName: '김이음(예시)',
        bookerPhone: DEMO_PHONE,
        bookerEmail: 'demo@example.com',
        travelers,
        customerRequest: null,
        agreedTermIds: [1, 3, 6],
      },
      ago,
    )
  const adults = [traveler('ADULT', '김이음', '1985-03-02'), traveler('ADULT', '박이음', '1983-07-19')]
  const [waitingNo, confirmedNo, cancellingNo, completedNo] = DEMO_RESERVATIONS.map((d) => d.reservationNo)

  // ① 신청 직후 — 입금 대기
  const waiting = make(waitingNo, [...adults, traveler('INFANT', '박아기', '2025-05-01')], 'DEPOSIT', hoursAgo(3))

  // ② 확정 + 예약금 입금
  const confirmed = make(confirmedNo, [...adults, traveler('CHILD', '박아이', '2018-05-01')], 'DEPOSIT', hoursAgo(50))
  confirmed.status = 'CONFIRMED'
  confirmed.paymentStatus = 'DEPOSIT_PAID'
  confirmed.confirmedAt = koreaIso(hoursAgo(40))
  confirmed.payments = [{ paymentType: 'DEPOSIT', amount: confirmed.depositAmount, paidAt: koreaIso(hoursAgo(44)) }]

  // ③ 취소 요청 중
  const cancelling = make(cancellingNo, adults, 'DEPOSIT', hoursAgo(120))
  cancelling.status = 'CANCEL_REQUESTED'
  cancelling.paymentStatus = 'DEPOSIT_PAID'
  cancelling.confirmedAt = koreaIso(hoursAgo(100))
  cancelling.payments = [{ paymentType: 'DEPOSIT', amount: cancelling.depositAmount, paidAt: koreaIso(hoursAgo(110)) }]
  cancelling.cancelRequestedAt = koreaIso(hoursAgo(24))
  cancelling.cancelReason = '가족 일정이 바뀌어 여행을 갈 수 없게 됐습니다.'

  // ④ 여행 완료 — 지난 출발건
  const completed = make(completedNo, adults, 'FULL', hoursAgo(24 * 60))
  completed.status = 'COMPLETED'
  completed.paymentStatus = 'PAID'
  completed.confirmedAt = koreaIso(hoursAgo(24 * 59))
  completed.payments = [{ paymentType: 'FULL', amount: completed.totalAmount, paidAt: koreaIso(hoursAgo(24 * 59)) }]
  const past = addDays(koreaToday(now), -30)
  completed.departure = {
    ...completed.departure,
    departureDate: past,
    returnDate: addDays(past, completed.departure.days - 1),
  }

  for (const reservation of [waiting, confirmed, cancelling, completed]) {
    s.reservations.set(reservation.reservationNo, reservation)
  }
  saveStore()
}

/** 상품 가짜 데이터에 실제로 있는 관리자 출발건을 상품별로 모은다. */
function availableAdminDepartures(products, now) {
  const baseMonth = koreaToday(now).slice(0, 7)
  const months = [0, 1, 2, 3, 4].map((offset) => addMonths(baseMonth, offset))
  return products
    .map((product) => ({
      product,
      departures: months.flatMap((month) => adminDeparturesMock({ productId: product.id, month }, now)),
    }))
    .filter(({ departures }) => departures.length > 0)
}

/** 페이지 이동과 복수 경로를 확인할 수 있는 관리자 목록용 가짜 예약을 만든다. */
function adminSamples(now) {
  const { content: products } = adminProductListMock({ size: 100 }, now)
  const departureGroups = availableAdminDepartures(products, now)
  const states = [
    ['REQUESTED', 'UNPAID', 'WEB'],
    ['CONFIRMED', 'DEPOSIT_PAID', 'PHONE'],
    ['CONFIRMED', 'PAID', 'EMAIL'],
    ['CANCEL_REQUESTED', 'PAID', 'KAKAO'],
    ['CANCELLED', 'REFUND_PENDING', 'NAVER'],
    ['COMPLETED', 'PAID', 'VISIT'],
    ['REJECTED', 'UNPAID', 'WEB'],
  ]
  return Array.from({ length: 24 }, (_, index) => {
    const id = index + 1
    const [status, paymentStatus, channel] = states[index % states.length]
    const group = departureGroups.length ? departureGroups[index % departureGroups.length] : null
    const product = group ? group.product : products[index % products.length]
    const linked = group ? group.departures[Math.floor(index / departureGroups.length) % group.departures.length] : null
    const completed = status === 'COMPLETED'
    const paxAdult = 2
    const paxChild = index % 2
    const paxInfant = index % 3 === 0 ? 1 : 0
    const seats = paxAdult + paxChild + paxInfant
    const holdsSeats = ['REQUESTED', 'CONFIRMED', 'CANCEL_REQUESTED'].includes(status)
    const requestedAt = koreaIso(now.getTime() - (id + (completed ? 30 * 24 : 0)) * 3_600_000)
    // 신청 뒤 몇 분이 지났는지로 입금·확정 시각을 정한다.
    const after = (minutes) => koreaIso(Date.parse(requestedAt) + minutes * 60_000)
    // shortcut: 상품 mock에 과거 출발건이 없어 COMPLETED는 지난 일정과 DEPARTED 상태를 유지한 채 같은 상품의 실제 출발건 번호를 가리킨다.
    const fallbackDate = addDays(koreaToday(now), completed ? -14 : 2 + id)
    const departureDate = completed || !linked ? fallbackDate : linked.departureDate
    const returnDate = completed || !linked ? addDays(departureDate, product.days - 1) : linked.returnDate
    const partial = paymentStatus === 'DEPOSIT_PAID'
    const row = {
      id, status, paymentStatus, channel, requestedAt,
      reservationNo: `IE-${requestedAt.slice(2, 10).replaceAll('-', '')}-A30${String(id).padStart(3, '0')}`,
      departure: {
        id: linked ? linked.id : id,
        departureDate,
        returnDate,
        productId: product.id,
        productName: product.name,
        status: completed ? 'DEPARTED' : (linked?.status ?? 'GUARANTEED'),
        maxPax: linked ? linked.maxPax : 20,
        reservedPax: linked ? (holdsSeats ? Math.max(linked.reservedPax, seats) : linked.reservedPax) : 18,
      },
      bookerName: `시험 예약자 ${id}`,
      bookerPhone: `0100000${String(id).padStart(4, '0')}`,
      bookerEmail: `sample${id}@example.com`,
      paxAdult,
      paxChild,
      paxInfant,
      confirmedAt: ['CONFIRMED', 'COMPLETED', 'CANCEL_REQUESTED'].includes(status) ? after(30) : null,
      paymentPlan: partial ? 'DEPOSIT' : 'FULL', payments: [],
      depositDueAt: depositDueAtOf(requestedAt, departureDate),
      balanceDueAt: partial ? balanceDueAtOf(departureDate, 1) : null,
      cashReceiptRequested: id % 2 === 0, customerRequest: id === 2 ? '창가 자리 부탁드립니다.\n아이가 동행합니다.' : null,
      options: id === 1 ? [{ name: '1인실 추가', qty: 1, price: 80000, amount: 80000 }] : [],
      memos: id === 1 ? [{ id: 1, adminId: 1, adminName: '이담당', content: '1인실 요청 확인\n유아 좌석 안내', createdAt: after(5) }] : [],
      cancelPolicyHtml: null,
    }
    // 신청 당시 연령별 가격과 연락처를 여행자마다 보관한다.
    const traveler = (ageType, name, birthDate, price, email = null) => ({
      ageType, name, birthDate, price, gender: 'FEMALE', phone: row.bookerPhone, email,
    })
    row.travelers = [
      traveler('ADULT', row.bookerName, '1985-03-02', 562000, row.bookerEmail),
      traveler('ADULT', '박이음', '1983-07-19', 562000),
    ]
    if (row.paxChild) row.travelers.push(traveler('CHILD', '박아이', '2018-05-01', 390000))
    if (row.paxInfant) row.travelers.push(traveler('INFANT', '박아기', '2025-05-01', 57000))
    row.totalAmount = row.travelers.reduce((sum, t) => sum + t.price, 0) + row.options.reduce((sum, o) => sum + o.amount, 0)
    row.depositAmount = row.travelers.reduce((sum, t) => sum + Math.min(t.price, 100000), 0)
    if (paymentStatus !== 'UNPAID') {
      const payment = {
        id: id * 10, paymentType: row.paymentPlan, amount: partial ? row.depositAmount : row.totalAmount,
        paidAt: after(10), depositorName: row.bookerName, voidedAt: null, voidReason: null,
      }
      row.payments.push(payment)
      if (id === 2) {
        row.payments.push({ ...payment, id: 21, voidedAt: after(15), voidReason: '중복 입력' })
        row.payments.push({ ...payment, id: 22, paymentType: 'EXTRA', amount: 5000, paidAt: after(20) })
      }
    }
    const statusHistory = adminHistory(row)
    // 지난 일정을 오늘 완료한 한 건으로 당일 되돌리기도 확인한다.
    if (id === 6 && completed) statusHistory[0].createdAt = koreaIso(now)
    return { ...row, statusHistory }
  })
}

/** 신청부터 현재 상태까지의 이력을 최신순으로 만든다. 서버처럼 신청 때는 예약상태만 남기고 결제상태는 바뀔 때부터 남긴다. */
function adminHistory(r) {
  const history = []
  // 관리자만 이름과 번호를 남긴다.
  function record(field, fromValue, toValue, createdAt, changedByType, reason = null) {
    const admin = changedByType === 'ADMIN'
    history.unshift({ field, fromValue, toValue, createdAt, changedByType, reason,
      changedById: admin ? 1 : null, changedByName: admin ? '이담당' : null })
  }
  record('STATUS', null, 'REQUESTED', r.requestedAt, r.channel === 'WEB' ? 'CUSTOMER' : 'ADMIN')
  if (r.payments.length) {
    const paid = r.paymentStatus === 'REFUND_PENDING' ? 'PAID' : r.paymentStatus
    record('PAYMENT_STATUS', 'UNPAID', paid, r.payments[0].paidAt, 'ADMIN')
  }
  if (r.confirmedAt) record('STATUS', 'REQUESTED', 'CONFIRMED', r.confirmedAt, 'ADMIN')
  const previous = r.confirmedAt ? 'CONFIRMED' : 'REQUESTED'
  const changedAt = r.cancelRequestedAt ?? koreaIso(Date.parse(r.requestedAt) + 45 * 60_000)
  if (r.status === 'COMPLETED') record('STATUS', previous, r.status, endOfKoreaDay(r.departure.returnDate), 'ADMIN')
  if (r.status === 'CANCEL_REQUESTED') record('STATUS', previous, r.status, changedAt, 'CUSTOMER', r.cancelReason ?? '일정 변경')
  if (r.status === 'REJECTED') record('STATUS', previous, r.status, changedAt, 'ADMIN', '좌석 부족')
  if (r.status === 'CANCELLED') {
    record('STATUS', previous, r.status, changedAt, 'ADMIN', '고객 요청')
    record('PAYMENT_STATUS', 'PAID', 'REFUND_PENDING', changedAt, 'SYSTEM')
  }
  return history
}

/** 이 탭의 신청과 시험용 예약 넷에 예시 24건을 더한다. 예시가 없던 탭도 처음 읽을 때 한 번만 채운다. */
function adminRows(now) {
  ensureSeeded(now)
  const s = mockStore()
  if (!s.adminSamples) {
    s.adminSamples = adminSamples(now)
    saveStore()
  }
  // 고객 상세와 같은 예약에 입금·이력을 남긴다. 예전 입금에도 처음부터 같은 번호를 쓴다.
  const submitted = [...s.reservations.values()]
  submitted.forEach((item, index) => {
    item.id = 1000 + index
    item.channel = 'WEB'
    item.payments.forEach((p, i) => { p.id ??= item.id * 10 + i })
  })
  return [...submitted, ...s.adminSamples]
}

/** 고객 신청은 저장 당시의 일정에 현재 출발건 상태와 이 탭에서 잡은 좌석을 반영한다. */
function adminDeparture({ departure, travelers }, now) {
  if (departure.status) return departure
  const { id, productId, productName, departureDate, returnDate } = departure
  const month = departureDate.slice(0, 7)
  const current = adminDeparturesMock({ productId, month }, now).find((d) => d.id === id)
  const extra = mockStore().extraReserved.get(id) ?? 0
  return {
    id, productId, productName, departureDate, returnDate,
    status: current?.status ?? (departureDate < koreaToday(now) ? 'DEPARTED' : 'OPEN'),
    maxPax: current?.maxPax ?? null, reservedPax: current ? current.reservedPax + extra : travelers.length,
  }
}

/** 목록에서 받은 번호로 저장된 예약을 찾는다. */
function adminReservation(id, now) {
  const r = adminRows(now).find((row) => row.id === id)
  if (!r) throw new ApiError(404, 'RESERVATION_NOT_FOUND', '예약을 찾을 수 없습니다.')
  return r
}

/** 정정한 입금은 합계에서 빼고 추가요금은 받은 돈에만 넣는다. */
function paymentTotals(r) {
  const active = r.payments.filter((p) => !p.voidedAt)
  const paidAmount = active.reduce((sum, p) => sum + p.amount, 0)
  const regular = active.filter((p) => p.paymentType !== 'EXTRA').reduce((sum, p) => sum + p.amount, 0)
  return { active, paidAmount, regular, balanceAmount: Math.max(0, r.totalAmount - regular) }
}

/** A-35 완료 기록을 관리자 예약 목록과 상세의 결제상태에 반영한다. */
function mockReservationRefundedAt(row, history = row.statusHistory ?? adminHistory(row)) {
  const pendingAt = history.find((entry) => entry.field === 'PAYMENT_STATUS' && entry.toValue === 'REFUND_PENDING')?.createdAt
  return row.refund?.refundedAt ?? mockRefundCompletedAt(row.id, pendingAt)
}

function adminPaymentStatus(row) {
  return mockReservationRefundedAt(row) ? 'REFUNDED' : row.paymentStatus
}

/** A-31 관리자 상세. 입금 기록에 요청 번호와 처리자 번호는 내보내지 않는다. */
export function adminReservationDetailMock(id, now = new Date()) {
  const r = adminReservation(id, now)
  const payments = r.payments.map(({ id, paymentType, amount, depositorName = r.bookerName, paidAt, voidedAt = null, voidReason = null }) =>
    ({ id, paymentType, amount, depositorName, paidAt, voidedAt, voidReason })
  ).sort((a, b) => Date.parse(b.paidAt) - Date.parse(a.paidAt) || b.id - a.id)
  const { paidAmount, balanceAmount } = paymentTotals(r)
  const statusHistory = r.statusHistory ?? adminHistory(r)
  const refundedAt = mockReservationRefundedAt(r, statusHistory)
  const paymentStatus = refundedAt ? 'REFUNDED' : r.paymentStatus
  const refundHistory = {
    field: 'PAYMENT_STATUS', fromValue: r.paymentStatus, toValue: paymentStatus, createdAt: refundedAt,
    changedByType: 'ADMIN', changedById: null, changedByName: null, reason: null,
  }
  return {
    id, reservationNo: r.reservationNo, channel: r.channel, requestedAt: r.requestedAt, confirmedAt: r.confirmedAt,
    status: r.status, paymentStatus, paymentPlan: r.paymentPlan,
    paymentMethod: 'BANK_TRANSFER', cardPayments: [],
    departure: adminDeparture(r, now), infantOccupiesSeat: true,
    paxAdult: r.paxAdult, paxChild: r.paxChild, paxInfant: r.paxInfant,
    travelers: r.travelers.map((t) => ({ phone: null, email: null, ...t })),
    bookerName: r.bookerName, bookerPhone: r.bookerPhone, bookerEmail: r.bookerEmail,
    customerRequest: r.customerRequest, cashReceiptRequested: r.cashReceiptRequested ?? null,
    totalAmount: r.totalAmount, depositAmount: r.depositAmount, depositDueAt: r.depositDueAt, balanceDueAt: r.balanceDueAt,
    options: r.options ?? [], payments, paidAmount, balanceAmount,
    statusHistory: refundedAt ? [refundHistory, ...statusHistory] : statusHistory,
    memos: r.memos ?? [], cancelPolicyHtml: r.cancelPolicyHtml,
  }
}

/** 관리자 예시에는 자체 좌석 수가 있다. 조회용 예시 넷은 신청 때 좌석을 잡지 않았다. */
function releaseReservationSeats(r) {
  const seats = r.paxAdult + r.paxChild + r.paxInfant
  if (r.departure.status) {
    r.departure.reservedPax = Math.max(0, r.departure.reservedPax - seats)
  } else if (!DEMO_RESERVATIONS.some((sample) => sample.reservationNo === r.reservationNo)) {
    const { extraReserved } = mockStore()
    const id = r.departure.id
    extraReserved.set(id, extraReserved.get(id) - seats)
  }
}

const RESERVATION_STATUSES = ['REQUESTED', 'CONFIRMED', 'REJECTED', 'CANCELLED', 'CANCEL_REQUESTED', 'COMPLETED']

/** A-31 확정은 결제상태를 비교하고, 직접 거절·취소는 정정되지 않은 입금 합계를 확인한다. */
export function changeAdminReservationStatusMock(id, request, now = new Date()) {
  const { fromStatus, fromPaymentStatus, status } = request ?? {}
  const reason = text(request?.reason)
  if (!reason || reason.length > 500) throw invalidInput([{ field: 'reason', reason: '처리 사유를 1–500자로 입력해 주세요.' }])
  const payments = ['UNPAID', 'DEPOSIT_PAID', 'PAID', 'REFUND_PENDING', 'REFUNDED']
  if (!RESERVATION_STATUSES.includes(status) || !RESERVATION_STATUSES.includes(fromStatus)) {
    throw invalidInput([{ field: 'status', reason: '예약상태를 확인해 주세요.' }])
  }
  const confirming = fromStatus === 'REQUESTED' && status === 'CONFIRMED'
  if ((confirming || fromPaymentStatus != null) && !payments.includes(fromPaymentStatus)) {
    throw invalidInput([{ field: 'fromPaymentStatus', reason: '상세에서 확인한 결제상태가 필요합니다.' }])
  }
  const r = adminReservation(id, now)
  const cancelling = ['REJECTED', 'CANCELLED'].includes(status)
  const allowed = confirming
    ? r.status === 'REQUESTED' && r.paymentStatus === fromPaymentStatus
    : cancelling
      ? r.status === 'REQUESTED' || (r.status === 'CONFIRMED' && status === 'CANCELLED')
      : completionAction(adminReservationDetailMock(id, now), koreaToday(now)) === status
  if (r.status !== fromStatus || !allowed) {
    throw new ApiError(409, 'RESERVATION_INVALID_STATUS', '현재 예약 상태에서 이 작업을 할 수 없습니다.')
  }
  if (cancelling && paymentTotals(r).paidAmount > 0) {
    throw new ApiError(409, 'RESERVATION_REFUND_REQUIRED', '받은 돈이 있어 환불 처리가 필요합니다.')
  }
  recordAdminStatus(r, status, reason, cancelling, now, meMock())
  saveStore()
  return { id, status, paymentStatus: r.paymentStatus }
}

/** 검증된 상태 변경을 기록하고 직접 취소·거절이면 좌석을 반환한다. */
function recordAdminStatus(r, status, reason, cancelling, now, admin) {
  const fromStatus = r.status
  r.statusHistory ??= adminHistory(r)
  r.status = status
  if (fromStatus === 'REQUESTED' && status === 'CONFIRMED') r.confirmedAt = koreaIso(now)
  else if (cancelling) releaseReservationSeats(r)
  r.statusHistory.unshift({
    field: 'STATUS', fromValue: fromStatus, toValue: status, changedByType: 'ADMIN', changedById: admin.id,
    changedByName: admin.name, reason, createdAt: koreaIso(now),
  })
}

/** A-35 받은 돈과 상태를 확인한 뒤 거절·취소와 환불 대기를 함께 저장한다. */
export function createAdminRefundMock(id, request, now = new Date()) {
  const { fromStatus, status, reasonType, expectedPaidTotal, cancelFee } = request ?? {}
  const reason = text(request?.reason)
  const errors = []
  if (!RESERVATION_STATUSES.includes(status) || !RESERVATION_STATUSES.includes(fromStatus)) {
    errors.push({ field: 'status', reason: '예약상태를 확인해 주세요.' })
  }
  if (!['CUSTOMER', 'AGENCY', 'ETC'].includes(reasonType)) errors.push({ field: 'reasonType', reason: '사유 유형을 확인해 주세요.' })
  if (!reason || reason.length > 500) errors.push({ field: 'reason', reason: '사유를 1~500자로 입력해 주세요.' })
  if (!Number.isSafeInteger(expectedPaidTotal) || expectedPaidTotal <= 0) {
    errors.push({ field: 'expectedPaidTotal', reason: '받은 돈을 확인해 주세요.' })
  }
  if (!Number.isSafeInteger(cancelFee) || cancelFee < 0) errors.push({ field: 'cancelFee', reason: '0원 이상 정수로 입력해 주세요.' })
  if (errors.length) throw invalidInput(errors)

  const r = adminReservation(id, now)
  const allowed = (status === 'REJECTED' && r.status === 'REQUESTED')
    || (status === 'CANCELLED' && ['REQUESTED', 'CONFIRMED'].includes(r.status))
  if (r.status !== fromStatus || !allowed) {
    throw new ApiError(409, 'RESERVATION_INVALID_STATUS', '현재 예약 상태에서 이 작업을 할 수 없습니다.')
  }
  const { paidAmount } = paymentTotals(r)
  if (paidAmount !== expectedPaidTotal) throw new ApiError(409, 'REFUND_AMOUNT_CHANGED', '받은 돈이 바뀌었습니다. 다시 확인해 주세요.')
  if (cancelFee > paidAmount || ((status === 'REJECTED' || reasonType === 'AGENCY') && cancelFee !== 0)) {
    throw invalidInput([{ field: 'cancelFee', reason: '받은 돈과 사유에 맞는 수수료를 입력해 주세요.' }])
  }

  const admin = meMock()
  const refundAmount = paidAmount - cancelFee
  recordAdminStatus(r, status, reason, true, now, admin)
  if (refundAmount > 0) {
    const fromValue = r.paymentStatus
    r.refund = { id: r.id, status: 'PENDING', reasonType, paidTotal: paidAmount, cancelFee, refundAmount }
    r.paymentStatus = 'REFUND_PENDING'
    if (fromValue !== r.paymentStatus) {
      r.statusHistory.unshift({
        field: 'PAYMENT_STATUS', fromValue, toValue: r.paymentStatus, changedByType: 'ADMIN', changedById: admin.id,
        changedByName: admin.name, reason, createdAt: koreaIso(now),
      })
    }
  }
  saveStore()
  return {
    id: r.refund?.id ?? null, status: r.refund?.status ?? null, reservationId: id,
    reservationStatus: status, paymentStatus: r.paymentStatus, refundAmount,
  }
}

/** 등록한 환불을 이 탭의 예약 저장소에서 읽는다. */
export function registeredRefundsMock(now = new Date()) {
  return adminRows(now).filter((row) => row.refund).map((row) => ({
    ...row.refund, reservationId: row.id, refundedAt: row.refund.refundedAt ?? null,
  }))
}

/** 등록한 환불의 완료 시각을 예약과 같은 저장소에 남긴다. */
export function saveRegisteredRefundCompletionMock(reservationId, refundedAt, now) {
  adminReservation(reservationId, now).refund.refundedAt = refundedAt
  saveStore()
}

/** A-30 필터를 검증하고 일치하는 행의 필요한 값만 돌려준다. */
export function adminReservationListMock(params = {}, now = new Date()) {
  const { q = '', status = [], paymentStatus = [], productId, channel = [], page = 0, size = 20 } = params
  const bounds = [
    ['departureDateFrom', 'departureDateTo'],
    ['requestedAtFrom', 'requestedAtTo'],
  ]
  const errors = []
  for (const [start, end] of bounds) {
    const from = params[start]
    const to = params[end]
    for (const name of [start, end]) {
      if (params[name] && !isDate(params[name])) errors.push({ field: name, reason: '날짜 형식을 확인해 주세요.' })
    }
    if (isDate(from) && isDate(to) && from > to) {
      errors.push({ field: end, reason: '종료일은 시작일보다 앞설 수 없습니다.' })
    }
  }
  if (productId && !/^[1-9]\d*$/.test(String(productId))) {
    errors.push({ field: 'productId', reason: '상품 번호는 양수여야 합니다.' })
  }
  if (errors.length) throw invalidInput(errors)

  const textQuery = q.trim().toLowerCase()
  const phoneQuery = /^[\d\s-]+$/.test(textQuery) ? normalizePhone(textQuery) : ''
  const matching = adminRows(now).filter((row) => (
    (!textQuery || [row.reservationNo, row.bookerName].some((text) => text.toLowerCase().includes(textQuery)) ||
      (phoneQuery && row.bookerPhone.includes(phoneQuery))) &&
    (!productId || String(row.departure.productId) === String(productId)) &&
    (!status.length || status.includes(row.status)) &&
    (!paymentStatus.length || paymentStatus.includes(adminPaymentStatus(row))) &&
    (!channel.length || channel.includes(row.channel)) &&
    [row.departure.departureDate, row.requestedAt.slice(0, 10)].every((date, i) => {
      const [start, end] = bounds[i]
      return (!params[start] || date >= params[start]) && (!params[end] || date <= params[end])
    })
  )).sort((a, b) => Date.parse(b.requestedAt) - Date.parse(a.requestedAt) || b.id - a.id)

  const number = Math.max(page, 0)
  const pageSize = Math.min(100, Math.max(1, size))
  return {
    content: matching.slice(number * pageSize, (number + 1) * pageSize).map((row) => ({
      id: row.id, reservationNo: row.reservationNo, requestedAt: row.requestedAt,
      productName: row.departure.productName, departureDate: row.departure.departureDate,
      bookerName: row.bookerName, bookerPhone: maskPhone(row.bookerPhone),
      paxAdult: row.paxAdult, paxChild: row.paxChild, paxInfant: row.paxInfant,
      totalAmount: row.totalAmount, status: row.status, paymentStatus: adminPaymentStatus(row), channel: row.channel,
    })),
    page: { size: pageSize, number, totalElements: matching.length, totalPages: Math.ceil(matching.length / pageSize) },
  }
}

/** 새 등록·정정만 상태를 검사하고, 변경 전 이력과 로그인 관리자를 확보한다. */
function paymentEditor(r) {
  if (!['REQUESTED', 'CONFIRMED'].includes(r.status) || ['REFUND_PENDING', 'REFUNDED'].includes(r.paymentStatus)) {
    throw new ApiError(409, 'PAYMENT_NOT_EDITABLE', '이 예약은 입금을 등록하거나 정정할 수 없습니다.')
  }
  r.statusHistory ??= adminHistory(r)
  return meMock()
}

/** 입금이 바뀐 경우에만 저장한다. 같은 키를 다시 받으면 현재 상태와 합계만 돌려준다. */
function paymentResult(r, payment, now, admin) {
  const { paidAmount, regular, balanceAmount } = paymentTotals(r)
  if (admin) {
    const fromValue = r.paymentStatus
    const toValue = regular === 0 ? 'UNPAID' : balanceAmount > 0 ? 'DEPOSIT_PAID' : 'PAID'
    if (fromValue !== toValue) {
      r.paymentStatus = toValue
      r.statusHistory.unshift({
        field: 'PAYMENT_STATUS', fromValue, toValue, changedByType: 'ADMIN', changedById: admin.id,
        changedByName: admin.name, reason: null, createdAt: koreaIso(now),
      })
    }
    saveStore()
  }
  return { id: payment.id, reservationId: r.id, voidedAt: payment.voidedAt, paidAmount, balanceAmount, paymentStatus: r.paymentStatus }
}

/** A-32 등록. 형식을 확인하고 예약에서 같은 키를 먼저 찾아, 취소·정정 뒤에도 원래 결과를 알려 준다. */
export function registerAdminPaymentMock(id, request, now = new Date()) {
  const { paymentType, amount, paidAt, requestId } = request ?? {}
  const depositorName = text(request?.depositorName)
  const errors = []
  if (!['DEPOSIT', 'BALANCE', 'FULL'].includes(paymentType)) errors.push({ field: 'paymentType', reason: '입금 유형을 확인해 주세요.' })
  if (!Number.isSafeInteger(amount) || amount < 1) errors.push({ field: 'amount', reason: '1원 이상 정수로 입력해 주세요.' })
  if (!depositorName) errors.push({ field: 'depositorName', reason: '입금자명을 입력해 주세요.' })
  const timeWithZone = /^T([01]\d|2[0-3]):[0-5]\d(:[0-5]\d(\.\d+)?)?(Z|[+-]\d\d:\d\d)$/
  if (typeof paidAt !== 'string' || !isDate(paidAt.slice(0, 10)) || !timeWithZone.test(paidAt.slice(10))
    || !Number.isFinite(Date.parse(paidAt))) errors.push({ field: 'paidAt', reason: '입금일시를 확인해 주세요.' })
  if (typeof requestId !== 'string' || !/^[\da-f]{8}(-[\da-f]{4}){3}-[\da-f]{12}$/i.test(requestId)) {
    errors.push({ field: 'requestId', reason: '요청 번호를 확인해 주세요.' })
  }
  if (errors.length) throw invalidInput(errors)
  const r = adminReservation(id, now)
  const prior = r.payments.find((p) => p.requestId === requestId.toLowerCase())
  if (prior) {
    if (prior.paymentType !== paymentType || prior.amount !== amount || prior.depositorName !== depositorName
      || Date.parse(prior.paidAt) !== Date.parse(paidAt)) {
      throw new ApiError(409, 'PAYMENT_REQUEST_CONFLICT', '같은 요청 번호로 다른 입금이 등록돼 있습니다.')
    }
    return paymentResult(r, prior, now)
  }
  const admin = paymentEditor(r)
  const nextId = 1 + Math.max(0, ...adminRows(now).flatMap((row) => row.payments.map((p) => p.id)))
  const payment = { id: nextId, paymentType, amount, depositorName, paidAt, requestId: requestId.toLowerCase(),
    recordedBy: admin.id, voidedAt: null, voidReason: null }
  r.payments.push(payment)
  return paymentResult(r, payment, now, admin)
}

/** A-32 정정. 원래 입금에 처리 시각·관리자·사유를 남긴다. */
export function voidAdminPaymentMock(id, paymentId, reason, now = new Date()) {
  const voidReason = text(reason)
  if (!voidReason || voidReason.length > 500) throw invalidInput([{ field: 'reason', reason: '정정 사유를 1–500자로 입력해 주세요.' }])
  const r = adminReservation(id, now)
  const payment = r.payments.find((p) => p.id === paymentId)
  if (!payment) throw new ApiError(404, 'PAYMENT_NOT_FOUND', '입금 기록을 찾을 수 없습니다.')
  if (payment.voidedAt) throw new ApiError(409, 'PAYMENT_ALREADY_VOIDED', '이미 정정된 입금입니다.')
  const admin = paymentEditor(r)
  Object.assign(payment, { voidedAt: koreaIso(now), voidedBy: admin.id, voidReason })
  return paymentResult(r, payment, now, admin)
}
