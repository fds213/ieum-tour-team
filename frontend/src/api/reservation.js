import {
  adminReservationDetailMock,
  adminReservationListMock,
  bookingDepartureMock,
  cancelRequestMock,
  changeAdminReservationStatusMock,
  createReservationMock,
  createAdminRefundMock,
  DEMO_PHONE,
  DEMO_RESERVATIONS,
  lookupReservationMock,
  registerAdminPaymentMock,
  reservationDetailMock,
  voidAdminPaymentMock,
} from '../mocks/reservation.js'
import { api, ApiError, isMocked, mockResponse, toQueryString } from './client.js'
import { memberPreview } from './member.js'

/** 서버가 거절했을 때 오는 오류(status·code·message·fieldErrors)와 인증 오류 코드. 화면이 client.js 를 직접 가져오지 않게 여기서 내보낸다 */
export { ApiError, UNAUTHORIZED } from './client.js'

/*
 * 예약 영역 API (신청서용 출발건·예약 신청·비회원 조회·예약 상세·취소 요청). 명세: docs/api/reservation.md
 * — 칸을 바꾸려면 명세부터 고친다. 응답 칸 이름은 명세의 이름 그대로다.
 * 일반 실행에서는 신청서용 출발건과 고객·관리자 예약을 실제 서버로 연결한다.
 *
 * 조회 확인(accessToken)을 브라우저 어디에 두는지는 pages/reservation/reservationAccess.js 가 정한다.
 * 이 파일의 함수는 받은 토큰을 머리글(X-Reservation-Token)로 보낼 뿐이다.
 */

// ── 화면이 따로 처리하는 오류 코드 (명세의 오류 표) ─────────────────
// 가짜 데이터(mocks/reservation.js)가 같은 이름의 글을 쓴다. 이름을 바꾸면 둘 다 바꾼다.

/** 없거나 보이지 않는 출발건(404) */
export const DEPARTURE_NOT_FOUND = 'DEPARTURE_NOT_FOUND'
/** 남은 자리가 신청 인원보다 적다(409) */
export const DEPARTURE_FULL = 'DEPARTURE_FULL'
/** 그 사이 마감됐다(409) */
export const DEPARTURE_NOT_BOOKABLE = 'DEPARTURE_NOT_BOOKABLE'
/** 화면이 본 총액과 서버 계산이 다르다(409) */
export const RESERVATION_PRICE_CHANGED = 'RESERVATION_PRICE_CHANGED'
/** 예약번호와 휴대폰이 맞지 않는다(404) */
export const RESERVATION_LOOKUP_FAILED = 'RESERVATION_LOOKUP_FAILED'
/** 관리자 상세에서 예약을 찾을 수 없다(404) */
export const RESERVATION_NOT_FOUND = 'RESERVATION_NOT_FOUND'
/** 이 예약의 입금이 아니다(404) */
export const PAYMENT_NOT_FOUND = 'PAYMENT_NOT_FOUND'
/** 입금을 등록하거나 정정할 수 없는 상태다(409) */
export const PAYMENT_NOT_EDITABLE = 'PAYMENT_NOT_EDITABLE'
/** 같은 요청 번호로 다른 입금을 등록했다(409) */
export const PAYMENT_REQUEST_CONFLICT = 'PAYMENT_REQUEST_CONFLICT'
/** 이미 정정한 입금이다(409) */
export const PAYMENT_ALREADY_VOIDED = 'PAYMENT_ALREADY_VOIDED'
/** 조회 시도 횟수를 넘었다(429) */
export const RESERVATION_LOOKUP_LIMITED = 'RESERVATION_LOOKUP_LIMITED'
/** 조회 확인이 없거나 만료됐다(403) */
export const RESERVATION_ACCESS_DENIED = 'RESERVATION_ACCESS_DENIED'
/** 예약상태를 바꿀 수 없거나 화면에서 본 상태와 다르다(409) */
export const RESERVATION_INVALID_STATUS = 'RESERVATION_INVALID_STATUS'
/** 직접 거절·취소하려는 예약에 받은 돈이 남아 있다(409) */
export const RESERVATION_REFUND_REQUIRED = 'RESERVATION_REFUND_REQUIRED'
/** 환불 양식에서 확인한 입금 합계가 바뀌었다(409) */
export const REFUND_AMOUNT_CHANGED = 'REFUND_AMOUNT_CHANGED'

/** 조회 확인(accessToken)을 보내는 요청 머리글 이름 (명세 1.2) */
export const ACCESS_TOKEN_HEADER = 'X-Reservation-Token'
/** 로그인한 회원이 연 예약 신청서임을 서버에 알리는 요청 머리글 이름 (이슈 #492) */
export const MEMBER_RESERVATION_HEADER = 'X-Member-Reservation'
/** 회원 API만 체험용이고 예약 API는 실제 서버인 동안 체험 계정의 실제 예약 신청을 막는다 */
export const MEMBER_RESERVATION_UNAVAILABLE = 'MEMBER_RESERVATION_UNAVAILABLE'
export const MEMBER_PREVIEW_BLOCKED_MESSAGE =
  '현재 체험용 회원 계정으로는 실제 예약을 신청할 수 없습니다. 로그아웃한 뒤 비회원으로 신청해 주세요.'

/** 회원 API만 체험용이고 예약 API는 실제 서버인 조합인지 확인한다 */
export function isMemberReservationBlocked(preview = memberPreview, reservationsMocked = isMocked('reservations')) {
  return preview && !reservationsMocked
}

// ── 고객 화면 ───────────────────────────────────────────────────

/**
 * 신청서(C-10)용 출발건. 없거나 보이지 않으면 ApiError(404, DEPARTURE_NOT_FOUND). 예약할 수 없는 출발건도 돌려준다(bookable 거짓).
 * 응답(BookingDeparture): 출발건 한 줄(ProductDeparture)의 모든 칸 — id, departureDate, returnDate, startTime, departurePlace,
 *   flightInfo, status, remainingPax, bookable, bookingDeadline, prices — 에 더해
 *   productId, productName, thumbnailUrl, regionType, productType, nights, days, depositType, depositAmount, depositRate, balanceDueDays,
 *   paymentPlans(["FULL"] 또는 ["FULL", "DEPOSIT"] — 입금 기한에 따른 결제 방식),
 *   paymentMethods(결제 수단 목록 — "BANK_TRANSFER"와 허용할 때만 "CARD"),
 *   paymentLimitAmount(국내 상품의 전액 결제 기준 금액. 해외 상품이거나 기준 미설정이면 null),
 *   singleRoomOption({ optionId, name, price } 또는 null)
 */
export function getBookingDeparture(id) {
  if (isMocked('departures')) return mockResponse(() => bookingDepartureMock(id))
  return api.get(`/api/departures/${id}`)
}

/**
 * 예약 신청(C-10). 성공하면 C-11 로 간다.
 * request(ReservationCreateRequest): departureId, paymentPlan("FULL"·"DEPOSIT"), expectedTotalAmount(화면이 보여 준 총액),
 *   expectedDepositAmount(DEPOSIT일 때 화면이 보여 준 예약금, FULL이면 null),
 *   bookerName, bookerPhone, bookerEmail, travelers: [{ ageType, name, birthDate, gender("MALE"·"FEMALE"), phone, email }],
 *   customerRequest(없으면 null), agreedTermIds([약관 id]), options: [{ optionId, qty }](선택 시),
 *   paymentMethod("BANK_TRANSFER"·"CARD"), cashReceiptRequested(현금영수증 신청 여부, 카드면 false)
 * 응답(ReservationCreated): reservationNo, accessToken, accessExpiresAt
 * 오류: 400 INVALID_INPUT(fieldErrors — 칸 이름은 travelers[0].birthDate 모양), 401 UNAUTHORIZED(회원 신청 세션 만료),
 *   404 DEPARTURE_NOT_FOUND, 409 DEPARTURE_FULL · DEPARTURE_NOT_BOOKABLE · RESERVATION_PRICE_CHANGED
 * memberReservation 이 참이면 회원이 연 신청서임을 머리글(X-Member-Reservation: true)로 알린다. 본문에는 회원 번호를 넣지 않는다.
 */
export function createReservation(request, { memberReservation = false, previewBlocked = isMemberReservationBlocked() } = {}) {
  if (isMocked('reservations')) {
    return mockResponse(() => createReservationMock(request, undefined, { memberReservation }))
  }
  if (memberReservation && previewBlocked) {
    return Promise.reject(new ApiError(0, MEMBER_RESERVATION_UNAVAILABLE, MEMBER_PREVIEW_BLOCKED_MESSAGE))
  }
  return api.post(
    '/api/reservations',
    request,
    memberReservation ? { headers: { [MEMBER_RESERVATION_HEADER]: 'true' } } : undefined,
  )
}

/**
 * 비회원 예약 조회 확인(C-12). request: { reservationNo, bookerPhone }
 * 응답(ReservationAccess): reservationNo(정리한 값), accessToken, accessExpiresAt
 * 오류: 400 INVALID_INPUT, 404 RESERVATION_LOOKUP_FAILED(맞지 않음), 429 RESERVATION_LOOKUP_LIMITED(횟수 초과)
 */
export function lookupReservation(request) {
  if (isMocked('reservations')) return mockResponse(() => lookupReservationMock(request))
  return api.post('/api/reservations/lookup', request)
}

/**
 * 예약 상세(C-11, C-13, C-14). 조회 확인이 없거나 만료되면 ApiError(403, RESERVATION_ACCESS_DENIED).
 * 응답(ReservationDetail): reservationNo, status, paymentStatus, paymentPlan, requestedAt, confirmedAt, cancelRequestedAt,
 *   paymentMethod, cardPayment(카드 결제 안내, 무통장이면 null),
 *   cancelReason, cancelable, departure: { id, productId, productName, thumbnailUrl, nights, days, departureDate, returnDate,
 *   startTime, departurePlace, flightInfo }, paxAdult, paxChild, paxInfant, totalAmount, depositAmount, paidAmount,
 *   depositDueAt, balanceDueAt, nextPayment({ paymentType, amount, dueAt } 또는 null), payments: [{ paymentType, amount, paidAt }],
 *   bookerName, bookerPhone(가린 값), bookerEmail(가린 값), customerRequest,
 *   travelers: [{ ageType, name, birthDate, gender, price }], options: [{ name, qty, price, amount }], cancelPolicyHtml
 */
export function getReservation(reservationNo, accessToken) {
  if (isMocked('reservations')) return mockResponse(() => reservationDetailMock(reservationNo, accessToken))
  return api.get(`/api/reservations/${encodeURIComponent(reservationNo)}`, {
    headers: { [ACCESS_TOKEN_HEADER]: accessToken },
  })
}

// 카드 결제 준비·승인·결과 조회 공통 오류(C-11·C-13)
export const CARD_PAYMENT_NOT_FOUND = 'CARD_PAYMENT_NOT_FOUND'
export const CARD_PAYMENT_NOT_PAYABLE = 'CARD_PAYMENT_NOT_PAYABLE'
export const CARD_PAYMENT_IN_PROGRESS = 'CARD_PAYMENT_IN_PROGRESS'
export const CARD_PAYMENT_EXPIRED = 'CARD_PAYMENT_EXPIRED'
export const CARD_PAYMENT_CONFLICT = 'CARD_PAYMENT_CONFLICT'
export const CARD_PAYMENT_UNAVAILABLE = 'CARD_PAYMENT_UNAVAILABLE'

// 회원은 로그인 세션으로만, 비회원은 조회 확인을 보낸 예약에서만 결제한다.
function cardRequest({ reservationNo, payBy, accessToken }) {
  const member = payBy === 'MEMBER_SESSION'
  if (isMocked('reservations')) throw new ApiError(409, CARD_PAYMENT_UNAVAILABLE)
  if (!member && (payBy !== 'RESERVATION_TOKEN' || !accessToken)) {
    throw new ApiError(403, RESERVATION_ACCESS_DENIED)
  }
  return {
    path: `/api${member ? '/me' : ''}/reservations/${encodeURIComponent(reservationNo)}/card-payments`,
    options: member ? {} : { headers: { [ACCESS_TOKEN_HEADER]: accessToken } },
  }
}

// 낼 금액과 종류는 서버가 다시 정한다.
export async function prepareCardPayment(access) {
  const { path, options } = cardRequest(access)
  return api.post(path, undefined, options)
}

// 결제창에서 받은 값으로 이 주문의 승인을 요청한다.
export async function confirmCardPayment(access, orderId, { paymentKey, amount }) {
  const { path, options } = cardRequest(access)
  return api.post(`${path}/${encodeURIComponent(orderId)}/confirm`, { paymentKey, amount }, options)
}

// 승인을 요청한 주문의 결과를 읽는다.
export async function getCardPaymentResult(access, orderId) {
  const { path, options } = cardRequest(access)
  return api.get(`${path}/${encodeURIComponent(orderId)}`, options)
}

// 취소 요청 서버가 준비될 때까지 가짜 데이터 모드에서만 C-14 화면을 연다.
export const cancelRequestEnabled = import.meta.env?.MODE === 'mock'

/**
 * 취소 요청(C-14). reason 은 취소 사유(1–500자).
 * 응답(CancelRequestResult): reservationNo, status("CANCEL_REQUESTED"), cancelRequestedAt(접수 시각 — 서버 시각)
 * 오류: 400 INVALID_INPUT(reason), 403 RESERVATION_ACCESS_DENIED, 409 RESERVATION_INVALID_STATUS
 */
export function requestCancel(reservationNo, accessToken, reason) {
  if (isMocked('reservations')) return mockResponse(() => cancelRequestMock(reservationNo, accessToken, reason))
  return api.post(
    `/api/reservations/${encodeURIComponent(reservationNo)}/cancel-request`,
    { reason },
    { headers: { [ACCESS_TOKEN_HEADER]: accessToken } },
  )
}

/**
 * 예약 조회(C-12)에 보여 줄 시험용 예약(docs/ui/customer.md C-12 의 4). 서버 API 가 아니다 —
 * 가짜 데이터로 돌 때만 { phone, reservations: [{ reservationNo, state }] }, 실제 서버로 돌 때는 null.
 * 화면이 mocks/ 를 직접 가져오지 않게 여기서 건넨다.
 */
export function getLookupDemo() {
  if (!isMocked('reservations')) return null
  return { phone: DEMO_PHONE, reservations: DEMO_RESERVATIONS }
}

/** A-30 관리자 예약 목록. 공통 세션으로 조회하며 정렬은 서버의 신청 시각 최신순을 따른다. */
export function getAdminReservations({
  q, status, paymentStatus, productId, departureDateFrom, departureDateTo,
  requestedAtFrom, requestedAtTo, channel, page, size,
} = {}) {
  const query = {
    q, status, paymentStatus, productId, departureDateFrom, departureDateTo,
    requestedAtFrom, requestedAtTo, channel, page, size,
  }
  if (isMocked('admin/reservations')) return mockResponse(() => adminReservationListMock(query))
  return api.get(`/api/admin/reservations${toQueryString(query)}`)
}

/**
 * 관리자 예약 상세(A-31). 없는 예약은 404 RESERVATION_NOT_FOUND.
 * 응답(AdminReservationDetailResponse): id, reservationNo, channel, requestedAt, confirmedAt, status, paymentStatus, paymentPlan,
 *   paymentMethod, cardPayments(카드 주문 목록),
 *   departure: { id, productId, productName, departureDate, returnDate, status, maxPax, reservedPax }, infantOccupiesSeat,
 *   paxAdult, paxChild, paxInfant, travelers: [{ ageType, name, birthDate, gender, phone, email, price }],
 *   bookerName, bookerPhone, bookerEmail, customerRequest, cashReceiptRequested, cancelPolicyHtml,
 *   totalAmount, depositAmount, depositDueAt, balanceDueAt, options: [{ name, qty, price, amount }], paidAmount, balanceAmount,
 *   payments: [{ id, paymentType, amount, depositorName, paidAt, voidedAt, voidReason }],
 *   statusHistory: [{ field, fromValue, toValue, changedByType, changedById, changedByName, reason, createdAt }],
 *   memos: [{ id, adminId, adminName, content, createdAt }]
 */
export function getAdminReservation(id) {
  if (isMocked('admin/reservations')) return mockResponse(() => adminReservationDetailMock(id))
  return api.get(`/api/admin/reservations/${id}`)
}

/** A-31 예약 확정·거절·취소·여행완료·되돌리기. 예약접수에서 확정할 때만 상세에서 본 결제상태를 함께 보낸다. */
export function changeAdminReservationStatus(id, request) {
  if (isMocked('admin/reservations')) return mockResponse(() => changeAdminReservationStatusMock(id, request))
  return api.patch(`/api/admin/reservations/${id}/status`, request)
}

/** A-35 예약 거절·취소와 환불 대기 등록을 한 요청으로 처리한다. */
export function createAdminRefund(id, request) {
  if (isMocked('admin/reservations')) return mockResponse(() => createAdminRefundMock(id, request))
  return api.post(`/api/admin/reservations/${id}/refunds`, request)
}

/**
 * 입금 등록(A-32). request: { paymentType, amount, depositorName, paidAt, requestId } — 재전송도 같은 요청 번호를 쓴다.
 * 응답(AdminPaymentResult): id, reservationId, voidedAt, paidAmount, balanceAmount, paymentStatus
 * 오류: 400 INVALID_INPUT, 404 RESERVATION_NOT_FOUND, 409 PAYMENT_NOT_EDITABLE · PAYMENT_REQUEST_CONFLICT
 */
export function registerAdminPayment(id, request) {
  if (isMocked('admin/reservations')) return mockResponse(() => registerAdminPaymentMock(id, request))
  return api.post(`/api/admin/reservations/${id}/payments`, request)
}

/**
 * 입금 정정(A-32). reason 은 정정 사유(1–500자). 응답은 입금 등록과 같은 AdminPaymentResult.
 * 오류: 400 INVALID_INPUT, 404 RESERVATION_NOT_FOUND · PAYMENT_NOT_FOUND, 409 PAYMENT_NOT_EDITABLE · PAYMENT_ALREADY_VOIDED
 */
export function voidAdminPayment(id, paymentId, reason) {
  if (isMocked('admin/reservations')) return mockResponse(() => voidAdminPaymentMock(id, paymentId, reason))
  return api.patch(`/api/admin/reservations/${id}/payments/${paymentId}/void`, { reason })
}

/** A-31 카드 주문을 다시 확인한다. 거래 없음으로 끝낼 때만 시험 상점을 확인했다는 값을 보낸다. 가짜 예약에는 카드 주문이 없다. */
export function reconcileAdminCardPayment(id, orderId, action, reason, storeChecked) {
  if (isMocked('admin/reservations')) {
    return mockResponse(() => { throw new ApiError(404, 'CARD_PAYMENT_NOT_FOUND', '카드 주문을 찾을 수 없습니다.') })
  }
  return api.post(`/api/admin/reservations/${id}/card-payments/${encodeURIComponent(orderId)}/reconcile`,
    { action, reason, storeChecked })
}
