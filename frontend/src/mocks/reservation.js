import { ApiError, isMocked } from '../api/client.js'
import { addDays, addMonths, endOfKoreaDay, isDate, koreaIso, koreaToday } from '../utils/dates.js'
import { AGE_TYPES, estimateAmount, MAX_TOTAL_AMOUNT, totalPax } from '../utils/estimate.js'
import {
  isReservationNo,
  isValidEmail,
  isValidPhone,
  normalizePhone,
  normalizeReservationNo,
} from '../utils/validation.js'
import { termsMock } from './content.js'
import { adminProductListMock, departuresMock, departureWithProductMock } from './product.js'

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

const PHONE_REASON = '휴대폰 번호를 확인해 주세요. 예: 010-1234-5678'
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

/** 미입금 자리 해제 기간(일). 운영 설정(A-49)에서 정한다 [가정: 기본 2일] */
const UNPAID_RELEASE_DAYS = 2

/**
 * 첫 입금 기한의 날짜 = 신청한 날 + 해제 기간. 단 출발 전날을 넘지 않고, 신청한 날보다 앞서지도 않는다
 * [가정: 출발이 코앞인 신청의 기한이 여행 시작 뒤가 되지 않게]
 */
export function depositDueDateOf(requestedDate, departureDate) {
  const byRelease = addDays(requestedDate, UNPAID_RELEASE_DAYS)
  const byDeparture = addDays(departureDate, -1)
  const due = byRelease < byDeparture ? byRelease : byDeparture
  return due < requestedDate ? requestedDate : due
}

/** 첫 입금 기한(그날 23:59:59, 한국 시간) */
function depositDueAtOf(requestedDate, departureDate) {
  return endOfKoreaDay(depositDueDateOf(requestedDate, departureDate))
}

/** 잔금 기한 = 출발일 − balanceDueDays, 그날 23:59:59 (한국 시간) */
function balanceDueAtOf(departureDate, balanceDueDays) {
  return endOfKoreaDay(addDays(departureDate, -balanceDueDays))
}

/** 지금 고를 수 있는 결제 방식. 잔금 기한이 첫 입금 기한보다 늦어야 예약금 방식을 고를 수 있다 */
export function paymentPlansOf(departureDate, balanceDueDays, today) {
  const balanceDueDate = addDays(departureDate, -balanceDueDays)
  return balanceDueDate > depositDueDateOf(today, departureDate) ? ['FULL', 'DEPOSIT'] : ['FULL']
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
    nights: product.nights,
    days: product.days,
    depositType: product.depositType,
    depositAmount: product.depositAmount,
    depositRate: product.depositRate,
    balanceDueDays: product.balanceDueDays,
    paymentPlans: paymentPlansOf(departure.departureDate, product.balanceDueDays, koreaToday(now)),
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
  const agreed = Array.isArray(input.agreedTermIds) ? input.agreedTermIds : []
  const required = terms.filter((t) => t.required && (t.appliesTo === 'ALL' || t.appliesTo === departure.regionType))
  if (agreed.some((id) => !terms.some((t) => t.id === id))) {
    add('agreedTermIds', '알 수 없는 약관입니다.')
  } else if (required.some((t) => !agreed.includes(t.id))) {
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
function buildReservation(reservationNo, departure, cancelPolicyHtml, request, now) {
  const pax = countPax(request.travelers)
  const estimate = estimateAmount(departure.prices, pax, departure)
  const priceOf = (ageType) => departure.prices.find((p) => p.ageType === ageType).price
  return {
    reservationNo,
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
    depositDueAt: depositDueAtOf(koreaToday(now), departure.departureDate),
    balanceDueAt:
      request.paymentPlan === 'DEPOSIT' ? balanceDueAtOf(departure.departureDate, departure.balanceDueDays) : null,
    payments: [],
    bookerName: request.bookerName.trim(),
    bookerPhone: normalizePhone(request.bookerPhone), // 숫자만
    bookerEmail: request.bookerEmail.trim(),
    customerRequest: text(request.customerRequest) || null,
    // 연령 순(성인·아동·유아)으로 보인다. 같은 연령끼리는 신청한 순서 그대로(정렬이 안정적이다)
    travelers: request.travelers
      .map((t) => ({
        ageType: t.ageType,
        name: t.name.trim(),
        birthDate: t.birthDate,
        gender: t.gender,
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

/** POST /api/reservations — 예약 신청. 돌려주는 값: ReservationCreated { reservationNo, accessToken, accessExpiresAt } */
export function createReservationMock(body, now = new Date()) {
  const input = typeof body === 'object' && body !== null ? body : {}
  const departureId = input.departureId
  if (typeof departureId !== 'number' || !Number.isInteger(departureId)) {
    throw invalidInput([{ field: 'departureId', reason: '출발일을 골라 주세요.' }])
  }
  const departure = bookingDepartureMock(departureId, now) // 없으면 404
  const today = koreaToday(now)

  const errors = validateCreate(input, departure, today)
  if (errors.length > 0) throw invalidInput(errors)

  if (!departure.bookable) {
    throw new ApiError(409, 'DEPARTURE_NOT_BOOKABLE', '마감되었거나 신청할 수 없는 출발일입니다. 다른 출발일을 골라 주세요.')
  }
  const pax = countPax(input.travelers)
  if (typeof departure.remainingPax === 'number' && totalPax(pax) > departure.remainingPax) {
    throw new ApiError(
      409,
      'DEPARTURE_FULL',
      `남은 자리(${departure.remainingPax}석)보다 많은 인원입니다. 인원을 줄이거나 다른 출발일을 골라 주세요.`,
    )
  }
  const { totalAmount, depositAmount } = estimateAmount(departure.prices, pax, departure)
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

  const s = mockStore()
  const { product } = findDeparture(departureId, now)
  const reservation = buildReservation(newReservationNo(today), departure, product.cancelPolicyHtml, input, now)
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
  if (!reservation || reservation.bookerPhone !== normalizePhone(body.bookerPhone)) {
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
function nextPaymentOf(r) {
  if (r.status !== 'REQUESTED' && r.status !== 'CONFIRMED') return null
  if (r.paymentStatus === 'UNPAID') {
    return r.paymentPlan === 'FULL'
      ? { paymentType: 'FULL', amount: r.totalAmount, dueAt: r.depositDueAt }
      : { paymentType: 'DEPOSIT', amount: r.depositAmount, dueAt: r.depositDueAt }
  }
  if (r.paymentStatus === 'DEPOSIT_PAID') {
    // 추가요금(EXTRA)은 총액에 들지 않으므로 잔금에서 빼지 않는다
    const paidTowardTotal = r.payments.filter((p) => p.paymentType !== 'EXTRA').reduce((sum, p) => sum + p.amount, 0)
    return {
      paymentType: 'BALANCE',
      amount: Math.max(0, r.totalAmount - paidTowardTotal),
      dueAt: r.balanceDueAt ?? r.depositDueAt,
    }
  }
  return null
}

/** 저장한 예약 → 응답(ReservationDetail). 연락처는 가리고, 화면이 다시 계산하지 않게 계산해 보낸다 */
function toDetail(r) {
  const paidAmount = r.payments.reduce((sum, p) => sum + p.amount, 0)
  return {
    reservationNo: r.reservationNo,
    status: r.status,
    paymentStatus: r.paymentStatus,
    paymentPlan: r.paymentPlan,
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
    nextPayment: nextPaymentOf(r),
    payments: r.payments,
    bookerName: r.bookerName,
    bookerPhone: maskPhone(r.bookerPhone),
    bookerEmail: maskEmail(r.bookerEmail),
    customerRequest: r.customerRequest,
    travelers: r.travelers,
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

/** 페이지 이동과 복수 경로를 확인할 수 있는 관리자 목록용 가짜 예약을 만든다. */
function adminSamples(now) {
  const { content: products } = adminProductListMock({ size: 100 }, now)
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
    const product = products[index % products.length]
    const requestedAt = koreaIso(now.getTime() - id * 3_600_000)
    return {
      id, status, paymentStatus, channel, requestedAt,
      reservationNo: `IE-${requestedAt.slice(2, 10).replaceAll('-', '')}-A30${String(id).padStart(3, '0')}`,
      departure: {
        productId: product.id,
        productName: product.name,
        departureDate: addDays(koreaToday(now), 2 + id),
      },
      bookerName: `시험 예약자 ${id}`,
      bookerPhone: `0100000${String(id).padStart(4, '0')}`,
      paxAdult: 2,
      paxChild: index % 2,
      paxInfant: index % 3 === 0 ? 1 : 0,
      totalAmount: (index + 2) * 49_000,
    }
  })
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

  ensureSeeded(now)
  const submitted = [...mockStore().reservations.values()].map((item, index) => ({ ...item, id: 1000 + index, channel: 'WEB' }))
  const textQuery = q.trim().toLowerCase()
  const phoneQuery = /^[\d\s-]+$/.test(textQuery) ? normalizePhone(textQuery) : ''
  const matching = [...submitted, ...adminSamples(now)].filter((row) => (
    (!textQuery || [row.reservationNo, row.bookerName].some((text) => text.toLowerCase().includes(textQuery)) ||
      (phoneQuery && row.bookerPhone.includes(phoneQuery))) &&
    (!productId || String(row.departure.productId) === String(productId)) &&
    (!status.length || status.includes(row.status)) &&
    (!paymentStatus.length || paymentStatus.includes(row.paymentStatus)) &&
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
      totalAmount: row.totalAmount, status: row.status, paymentStatus: row.paymentStatus, channel: row.channel,
    })),
    page: { size: pageSize, number, totalElements: matching.length, totalPages: Math.ceil(matching.length / pageSize) },
  }
}
