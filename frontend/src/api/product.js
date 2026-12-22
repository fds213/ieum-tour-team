import { snapshot } from './productImageSnapshot.js'
import {
  adminCategoriesMock,
  adminDepartureMock,
  adminDepartureReservationsMock,
  adminDepartureRosterMock,
  createAdminDeparturesBulkMock,
  adminDeparturesMock,
  adminProductImagesMock,
  uploadAdminProductImageMock,
  saveAdminProductImagesMock,
  deleteAdminProductImageMock,
  adminItinerariesMock,
  adminSingleRoomOptionMock,
  cancelAdminDepartureMock,
  changeAdminDepartureStatusMock,
  changeAdminProductStatusMock,
  adminProductListMock,
  categoriesMock,
  collectionsMock,
  createAdminCategoryMock,
  deleteAdminCategoryMock,
  reorderAdminCategoriesMock,
  updateAdminCategoryMock,
  createAdminProductMock,
  adminProductEditMock,
  departuresMock,
  mainMock,
  productDetailMock,
  productListMock,
  saveAdminDepartureMock,
  saveAdminItinerariesMock,
  saveAdminSingleRoomOptionMock,
  updateAdminProductDetailMock,
  updateAdminProductMock,
} from '../mocks/product.js'
import { promotionDemoMock } from '../mocks/promotions.js'
import { AGE_TYPE_LABEL, GENDER_LABEL, RESERVATION_STATUS_LABEL } from '../utils/labels.js'
import { api, downloadFile, isMocked, mockResponse, toQueryString } from './client.js'

/*
 * 상품 영역 API (상품·출발일·카테고리). 명세: docs/api/product.md — 칸을 바꾸려면 명세부터 고친다.
 * 서버 코드: backend 의 com.ieumtour.product.controller (ProductController, AdminProductController)
 *
 * 함수마다 "서버가 없으면 가짜 데이터, 있으면 실제 API"를 고른다(client.js 의 isMocked — 주소의 /api/ 다음 마디가 묶음 이름).
 * 화면은 이 함수만 부르므로 서버를 붙여도 화면을 고치지 않는다.
 * 응답 칸 이름은 서버 DTO(com.ieumtour.product.dto)의 이름 그대로다.
 */

/** 없거나 고객에게 보이지 않는 상품(404)의 오류 코드 */
export const PRODUCT_NOT_FOUND = 'PRODUCT_NOT_FOUND'
export const PRODUCT_DRAFT_NOT_FOUND = 'PRODUCT_DRAFT_NOT_FOUND'
export const PRODUCT_DRAFT_REGISTERED = 'PRODUCT_DRAFT_REGISTERED'

// ── 고객 화면 ───────────────────────────────────────────────────

/**
 * 메인(C-01)의 상품·출발건·공지 묶음. 명세: docs/api/product.md 「C-01 메인」.
 * 응답(MainResponse):
 *   collections: [{ id, name, products: [ProductListItem] }] — 노출 묶음마다 공개 상품 8개까지
 *   upcomingDepartures: [{ departureId, productId, productName, thumbnailUrl, nights, days, departureDate,
 *     startTime, status("OPEN"·"GUARANTEED"), remainingPax, adultPrice }] — 30일 안에 출발, 8개까지
 *   notices: [{ id, title, pinned, createdAt }] — 공지 5개까지(공지 목록 C-30 과 같은 순서)
 */
export function getMain() {
  if (isMocked('main')) return mockResponse(() => mainMock())
  return api.get('/api/main')
}

/**
 * 카테고리 메뉴(C-50): 보이는 카테고리 2단계 나무.
 * 응답: [{ id, name, children: [{ id, name, children: [] }] }] (CategoryResponse)
 */
export function getCategories() {
  if (isMocked('categories')) return mockResponse(() => categoriesMock())
  return api.get('/api/categories')
}

/** 기획전 메뉴와 상품 목록의 제목에 쓸 노출 묶음 [{ id, name }]. */
export function getCollections() {
  if (isMocked('collections')) return mockResponse(() => collectionsMock())
  return api.get('/api/collections')
}

/**
 * 기획전·이벤트(C-05·C-06)의 예시. 서버 API가 아니다 — 이벤트 표·API가 없어 가짜 데이터로 돌 때만 값을 주고, 실제 서버로 돌 때는 null이다.
 * { exhibitions: { [묶음 번호]: { description, benefit, start, end } }, events: [{ id, title, image, start, end }] } — 화면은 null이면 이벤트를 보이지 않는다.
 */
export function getPromotionDemo(today) {
  return isMocked('collections') ? promotionDemoMock(today) : null
}

/**
 * 상품 목록·검색(C-02, C-03).
 * params(모두 선택): categoryId, collectionId, q, daysFrom, daysTo, month("2027-01"), date("2027-01-12"),
 *   returnDate("2027-01-14"), theme(true이면 테마·골프·허니문 상품만), departureStatus("GUARANTEED"),
 *   productType, soon, page(0부터), size, sort("minPrice,asc" · "minPrice,desc" · "nextDepartureDate,asc" — 보내지 않으면 추천순)
 * 응답: { content: [ProductListItem], page: { size, number, totalElements, totalPages } }
 *   ProductListItem: id, productCode, name, summary, thumbnailUrl, regionType, countryRegion, nights, days,
 *   minPrice(없으면 null), nextDepartureDate(없으면 null), guaranteed
 */
export function getProducts(params = {}) {
  if (usesProductMock()) return mockResponse(() => productListMock(params))
  return api.get(`/api/products${toQueryString(params)}`)
}

// 공개 상품 mock에서만 상세 여행 검색 조건을 적용한다.
export function usesProductMock() {
  return isMocked('products')
}

/**
 * 상품 상세(C-04). 없거나 보이지 않으면 ApiError(404, PRODUCT_NOT_FOUND).
 * 응답(ProductDetail): id, productCode, name, summary, categoryId, regionType, countryRegion, nights, days, minPrice,
 *   depositType("FIXED"·"RATE"), depositAmount, depositRate, balanceDueDays,
 *   highlightsHtml, detailHtml, includedHtml, excludedHtml, noticeHtml, cancelPolicyHtml,
 *   images: [{ imageType, fileUrl, altText }], itineraries: [{ dayNo, title, contentHtml, hotel, mealBreakfast, mealLunch, mealDinner }],
 *   departureMonths: ["2026-12", …] — 예약할 수 있는 출발건이 있는 달
 */
export function getProduct(id) {
  if (isMocked('products')) return mockResponse(() => productDetailMock(id))
  return api.get(`/api/products/${id}`)
}

/**
 * 한 상품의 한 달 치 출발건(C-04 출발일). month 는 "2026-12" 모양(필수).
 * 응답(ProductDeparture[]): id, departureDate, returnDate, startTime("10:00"·null), departurePlace, flightInfo,
 *   status("OPEN"·"GUARANTEED"·"CLOSED"), remainingPax(인원 선택 상한에만), bookable, bookingDeadline,
 *   prices: [{ ageType("ADULT"·"CHILD"·"INFANT"), price, ageRuleText }],
 *   bookedTravelers(홈페이지 신청의 활성 예약 여행자 수, 없으면 0 — #407), minPax
 */
export function getProductDepartures(id, month) {
  if (isMocked('products')) return mockResponse(() => departuresMock(id, month))
  return api.get(`/api/products/${id}/departures${toQueryString({ month })}`)
}

// ── 관리자 화면 (관리자로 로그인해야 부를 수 있다 — 아니면 401) ──────

/**
 * 관리자 상품 목록(A-10). 판매상태·노출과 상관없이 모든 상품.
 * params(모두 선택): q, categoryId, status(["DRAFT", "STOPPED"] — 여럿), visible(true·false), page, size,
 *   sort("displayOrder"·"productCode"·"name"·"updatedAt" 에 ",asc"·",desc" — 보내지 않으면 노출순서)
 * 응답: { content: [AdminProductListItem], page } — AdminProductListItem: id, productCode, name, categoryId, categoryPath,
 *   productType, regionType, nights, days, status, visible, displayOrder, minPrice, nextDepartureDate, updatedAt
 */
export function getAdminProducts(params = {}) {
  if (isMocked('admin/products')) return mockResponse(() => adminProductListMock(params))
  return api.get(`/api/admin/products${toQueryString(params)}`)
}

/** A-10·A-11 판매상태 변경. 화면에서 본 fromStatus와 바꿀 status를 보내며 성공 응답은 null이다. */
export function changeAdminProductStatus(id, request) {
  if (isMocked('admin/products')) return mockResponse(() => changeAdminProductStatusMock(id, request))
  return api.patch(`/api/admin/products/${id}/status`, request)
}

/** A-11 등록·수정 화면은 실제 서버와 가짜 데이터 모드에서 모두 열린다. */
export function canPreviewAdminProductForm() {
  return true
}

/** A-11 수정 폼을 채울 상품 기본정보와 상세내용을 읽는다. */
export function getAdminProductForEdit(id) {
  if (isMocked('admin/products')) return mockResponse(() => adminProductEditMock(id))
  return api.get(`/api/admin/products/${id}`)
}

/** A-11 신규 상품 기본정보를 저장하고 상품 번호를 받는다. */
export function createAdminProduct(request) {
  if (isMocked('admin/products')) {
    if (request.draftId != null) return withDraftMock((mock) => mock.registerAdminProductMock(request))
    return mockResponse(() => createAdminProductMock(request))
  }
  return api.post('/api/admin/products', request)
}

/** A-11 기존 상품의 기본정보만 수정한다. */
export function updateAdminProduct(id, request) {
  if (isMocked('admin/products')) return mockResponse(() => updateAdminProductMock(id, request))
  return api.put(`/api/admin/products/${id}`, request)
}

const PRODUCT_DRAFTS_PATH = '/api/admin/product-drafts'

/** 임시저장 가짜 데이터는 가짜 모드의 호출에서만 불러온다. */
function withDraftMock(action) {
  return import('../mocks/productDraft.js').then((mock) => mockResponse(() => action(mock)))
}

/** A-11 등록 전 임시저장 목록. 쪽 번호는 0부터 센다. */
export function getAdminProductDrafts(params = {}) {
  if (isMocked('admin/product-drafts')) return withDraftMock((mock) => mock.adminProductDraftListMock(params))
  return api.get(PRODUCT_DRAFTS_PATH + toQueryString(params))
}

/** A-11 임시저장과 연결된 상품 번호를 읽는다. */
export function getAdminProductDraft(id) {
  if (isMocked('admin/product-drafts')) return withDraftMock((mock) => mock.adminProductDraftMock(id))
  return api.get(PRODUCT_DRAFTS_PATH + '/' + id)
}

/** A-11 입력 중인 폼을 새 임시저장으로 보관한다. */
export function createAdminProductDraft(request) {
  if (isMocked('admin/product-drafts')) return withDraftMock((mock) => mock.createAdminProductDraftMock(request))
  return api.post(PRODUCT_DRAFTS_PATH, request)
}

/** A-11 기존 임시저장의 폼을 통째로 바꾼다. */
export function updateAdminProductDraft(id, request) {
  if (isMocked('admin/product-drafts')) return withDraftMock((mock) => mock.updateAdminProductDraftMock(id, request))
  return api.put(PRODUCT_DRAFTS_PATH + '/' + id, request)
}

/** A-11 등록되지 않은 임시저장을 버린다. */
export function deleteAdminProductDraft(id) {
  if (isMocked('admin/product-drafts')) return withDraftMock((mock) => mock.deleteAdminProductDraftMock(id))
  return api.delete(PRODUCT_DRAFTS_PATH + '/' + id)
}

/**
 * A-12 상세내용 여섯 칸만 저장한다(기본정보·이미지·일정은 그대로). 명세: docs/api/product.md 「A-12 상품 상세내용 수정」.
 * request: { highlightsHtml, detailHtml, includedHtml, excludedHtml, noticeHtml, cancelPolicyHtml } — 여섯 칸을 모두 보내고 비울 칸은 null.
 *   서버가 HTML을 걸러 저장하고, 거른 뒤 빈 글은 null 로 저장한다.
 * 응답(AdminProductSaveResponse): id, productCode, name, status, visible. 없는 상품이면 ApiError(404, PRODUCT_NOT_FOUND).
 */
export function updateAdminProductDetail(id, request) {
  if (isMocked('admin/products')) return mockResponse(() => updateAdminProductDetailMock(id, request))
  return api.put(`/api/admin/products/${id}/detail`, request)
}

/** A-13 대표·상세 사진을 편집 순서대로 읽는다. */
export function getAdminProductImages(id) {
  if (isMocked('admin/products')) return mockResponse(() => adminProductImagesMock(id))
  return api.get(`/api/admin/products/${id}/images`)
}

/** A-13 한 요청에 사진 한 장만 올린다. */
export function uploadAdminProductImage(id, file) {
  if (isMocked('admin/products')) return mockResponse(() => uploadAdminProductImageMock(id, file))
  const data = new FormData()
  data.append('file', file)
  return api.post(`/api/admin/products/${id}/images`, data)
}

/** A-13 편집 전후의 사진 번호·종류·대체 글을 표시 순서대로 보낸다. */
export function saveAdminProductImages(id, { base, images }) {
  const body = { base: snapshot(base), images: snapshot(images) }
  if (isMocked('admin/products')) return mockResponse(() => saveAdminProductImagesMock(id, body))
  return api.put(`/api/admin/products/${id}/images`, body)
}

/** A-13 선택한 사진 한 장을 바로 지운다. */
export function deleteAdminProductImage(id, imageId) {
  if (isMocked('admin/products')) return mockResponse(() => deleteAdminProductImageMock(id, imageId))
  return api.delete(`/api/admin/products/${id}/images/${imageId}`)
}

/**
 * A-14 상품의 일정을 1일차부터 모두 읽는다(판매상태·노출과 상관없이). 명세: docs/api/product.md 「A-14 일정 조회」.
 * 응답(AdminItineraryResponse[]): [{ dayNo, title, contentHtml, hotel, mealBreakfast, mealLunch, mealDinner }] — 일정이 없으면 [].
 * 없는 상품이면 ApiError(404, PRODUCT_NOT_FOUND).
 */
export function getAdminItineraries(id) {
  if (isMocked('admin/products')) return mockResponse(() => adminItinerariesMock(id))
  return api.get(`/api/admin/products/${id}/itineraries`)
}

/**
 * A-14 일정을 통째로 저장한다. 명세: docs/api/product.md 「A-14 일정 저장」.
 * request: { days: [{ title, contentHtml, hotel, mealBreakfast, mealLunch, mealDinner }] } — 1일차부터 차례대로, dayNo 는 보내지 않는다.
 *   보낸 순서대로 서버가 dayNo 를 1부터 다시 매기고, 보내지 않은 일차는 지운다. 빈 목록이면 일정을 모두 지운다.
 * 응답: 저장한 뒤의 일정(조회와 같은 모양). 칸 오류는 ApiError(400, INVALID_INPUT)의 fieldErrors — 칸 이름 `days[0].title`(0부터).
 */
export function saveAdminItineraries(id, request) {
  if (isMocked('admin/products')) return mockResponse(() => saveAdminItinerariesMock(id, request))
  return api.put(`/api/admin/products/${id}/itineraries`, request)
}

/** A-15 관리자 상품 옵션을 조회한다. 설정한 적이 없으면 null이다. */
export function getAdminSingleRoomOption(id) {
  if (isMocked('admin/products')) return mockResponse(() => adminSingleRoomOptionMock(id))
  return api.get(`/api/admin/products/${id}/single-room-option`)
}

/** A-15 이름·추가요금·노출을 같은 옵션 ID에 저장한다. */
export function saveAdminSingleRoomOption(id, request) {
  if (isMocked('admin/products')) return mockResponse(() => saveAdminSingleRoomOptionMock(id, request))
  return api.put(`/api/admin/products/${id}/single-room-option`, request)
}

/**
 * A-20 한 상품의 한 달 치 출발건(상태와 상관없이 모두). 명세: docs/api/product.md 「A-20 출발일 목록」.
 * params: productId, month("2026-12") — 둘 다 필수.
 * 응답(AdminDepartureListItem[]): id, departureCode, departureDate, returnDate, startTime, flightInfo,
 *   status("READY"·"OPEN"·"GUARANTEED"·"CLOSED"·"CANCELLED"·"DEPARTED"), reservedPax, minPax, maxPax(비면 null — 인원 제한 없음),
 *   remainingPax(인원 제한 없으면 null), bookable, adultPrice, bookingDeadline
 */
export function getAdminDepartures(params) {
  if (isMocked('admin/departures')) return mockResponse(() => adminDeparturesMock(params))
  return api.get(`/api/admin/departures${toQueryString(params)}`)
}

/**
 * A-20 출발건 상태 바꾸기. request: { fromStatus(화면이 본 지금 상태), status("OPEN"·"GUARANTEED"·"CLOSED") }.
 * 응답 null. 다른 관리자가 먼저 바꿨거나 갈 수 없는 방향이면 ApiError(409, DEPARTURE_INVALID_STATUS).
 */
export function changeAdminDepartureStatus(id, request) {
  if (isMocked('admin/departures')) return mockResponse(() => changeAdminDepartureStatusMock(id, request))
  return api.patch(`/api/admin/departures/${id}/status`, request)
}

/**
 * A-24 출발건 행사취소. request: { fromStatus(화면이 본 지금 상태), reasonType("MIN_PAX_NOT_MET"·"AGENCY"), confirmationDate(입력한 출발일) }.
 * 응답 { id, status, cancelledReservationCount, pendingRefundCount }. 확인 날짜가 출발일과 다르면 ApiError(400, INVALID_INPUT, fieldErrors confirmationDate),
 * 없으면 ApiError(404, DEPARTURE_NOT_FOUND), 상태가 바뀌었거나 이미 행사취소·지난 출발건·여행완료 예약이 있으면 ApiError(409, DEPARTURE_INVALID_STATUS).
 */
export function cancelAdminDeparture(id, request) {
  if (isMocked('admin/departures')) return mockResponse(() => cancelAdminDepartureMock(id, request))
  return api.post(`/api/admin/departures/${id}/cancel`, request)
}

/**
 * A-21 수정 양식을 채울 출발건 하나. 명세: docs/api/product.md 「A-21 출발건 하나」.
 * 응답(AdminDeparture): 목록 칸 + productId, productCode, productName, departurePlace, adminNote, createdAt, updatedAt,
 *   prices: [{ ageType, price, listPrice, ageRuleText }]. 없으면 ApiError(404, DEPARTURE_NOT_FOUND).
 */
export function getAdminDeparture(id) {
  if (isMocked('admin/departures')) return mockResponse(() => adminDepartureMock(id))
  return api.get(`/api/admin/departures/${id}`)
}

/**
 * A-21 출발일 등록(첫 상태는 언제나 준비중). 명세: docs/api/product.md 「A-21 출발일 등록」.
 * request(AdminDepartureSaveRequest): productId, departureCode, departureDate, returnDate, startTime, departurePlace, flightInfo,
 *   minPax, maxPax(비우면 null), bookingDeadline(비우면 null — 서버가 출발 3일 전 23:59:59로 채운다), adminNote,
 *   prices: [{ ageType, price, listPrice, ageRuleText }] — 비운 연령은 넣지 않는다.
 * 응답: { id }. 칸 오류는 ApiError(400, INVALID_INPUT)의 fieldErrors — 가격 칸 이름은 `prices[0].price` 모양.
 */
export function createAdminDeparture(request) {
  if (isMocked('admin/departures')) return mockResponse(() => saveAdminDepartureMock(null, request))
  return api.post('/api/admin/departures', request)
}

/**
 * A-22 출발일 일괄 등록. 명세: docs/api/product.md 「A-22 출발일 일괄 등록」.
 * request: { requestId(UUID — 같은 미리 보기의 재시도는 같은 값), productId, openNow, departures: [A-21 등록 모양에서 productId 뺀 것] }.
 * 응답 { ids } — 보낸 줄 순서. 같은 키에 다른 내용이면 ApiError(409, DEPARTURE_BULK_REQUEST_MISMATCH).
 * 칸 오류 이름은 departures[3].prices[0].price 모양.
 */
export function createAdminDeparturesBulk(request) {
  if (isMocked('admin/departures')) return mockResponse(() => createAdminDeparturesBulkMock(request))
  return api.post('/api/admin/departures/bulk', request)
}

/**
 * A-21 출발일 수정(가격까지 통째로). request 는 등록과 같고 productId 는 보내도 무시한다. 응답 null.
 * 정원을 예약 인원보다 작게 줄이면 ApiError(409, DEPARTURE_MAX_PAX_TOO_SMALL),
 * 행사취소했거나 지난 출발건이면 ApiError(409, DEPARTURE_NOT_EDITABLE).
 * 출발일이 오늘인 출발건의 출발일·귀국일을 바꿔도 ApiError(409, DEPARTURE_NOT_EDITABLE).
 */
export function updateAdminDeparture(id, request) {
  if (isMocked('admin/departures')) return mockResponse(() => saveAdminDepartureMock(id, request))
  return api.put(`/api/admin/departures/${id}`, request)
}

/**
 * A-23 인쇄 명단과 합계. 명세: docs/api/product.md 「A-23 출발건 명단·합계」.
 * 응답(AdminDepartureRoster): departureId,
 *   travelers: [{ reservationId, reservationNo, name, ageType, birthDate, gender }] — 취소완료·예약불가를 뺀 여행자 전체(쪽 없음),
 *   summary: { reservationCount, travelerCount, totalAmount, paidAmount(추가요금 포함), extraPaidAmount } — 출발건 전체의 활성 예약.
 * 없으면 ApiError(404, DEPARTURE_NOT_FOUND).
 */
export function getAdminDepartureRoster(id) {
  if (isMocked('admin/departures')) return mockResponse(() => adminDepartureRosterMock(id))
  return api.get(`/api/admin/departures/${id}/roster`)
}

const ROSTER_FILE_TYPES = {
  xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  csv: 'text/csv',
}

/** A-25 출발건 명단 파일. 가짜 데이터에서는 형식과 관계없이 CSV를 받는다. */
export function downloadAdminDepartureRosterFile(id, format = 'xlsx') {
  if (isMocked('admin/departures')) return mockResponse(() => mockRosterCsv(id))
  const extension = format || 'xlsx'
  return downloadFile(
    `/api/admin/departures/${id}/roster/file${toQueryString({ format })}`,
    `roster-${id}.${extension}`,
    ROSTER_FILE_TYPES[extension],
  )
}

/** 가짜 인쇄 명단 순서대로 일행을 매기고, 예약 목록에서 상태와 예약자를 가져온다. */
function mockRosterCsv(id) {
  const { travelers } = adminDepartureRosterMock(id)
  const reservations = new Map()
  for (let page = 0; ; page++) {
    const result = adminDepartureReservationsMock(id, { page, size: 100, forRosterFile: true })
    for (const row of result.content) reservations.set(row.id, row)
    if (page + 1 >= result.page.totalPages) break
  }
  const groups = new Map()
  const lines = ['번호,일행,예약상태,이름,구분,생년월일,성별,휴대폰,예약자,예약자 휴대폰,요청사항,객실,1인실']
  for (const [i, t] of travelers.entries()) {
    const r = reservations.get(t.reservationId)
    if (!groups.has(r.id)) groups.set(r.id, groups.size + 1)
    // 가짜 명단에는 여행자 연락처가 없어 일행 모두 예약자의 가짜 번호를 쓴다.
    const phone = r.bookerPhone.replace('****', '0000')
    const values = [
      i + 1, groups.get(r.id), RESERVATION_STATUS_LABEL[r.status], t.name, AGE_TYPE_LABEL[t.ageType],
      t.birthDate, GENDER_LABEL[t.gender], phone, r.bookerName, phone, r.customerRequest, '', r.singleRoomQty,
    ]
    lines.push(values.map(csvValue).join(','))
  }
  const blob = new Blob(['\uFEFF', lines.join('\r\n'), '\r\n'], { type: 'text/csv;charset=UTF-8' })
  return { blob, filename: `roster-${id}.csv` }
}

/** CSV 수식 기호를 먼저 막은 뒤 쉼표·따옴표·줄바꿈이 있는 값을 감싼다. */
function csvValue(value) {
  let text = String(value ?? '')
  if (/^[\t\r\n]|^\s*[=+@＝＋－＠-]/u.test(text)) text = "'" + text
  return /[,"\r\n]/.test(text) ? `"${text.replaceAll('"', '""')}"` : text
}

/**
 * A-23 출발건 예약 목록 한 쪽. 명세: 「A-23 출발건 예약 목록」. params: page(0부터), size(최대 100). 정렬은 신청 시각 순으로 정해져 있다.
 * 응답(PagedModel): content: [{ id, reservationNo, requestedAt, bookerName, bookerPhone(가림), paxAdult, paxChild, paxInfant,
 *   status, paymentStatus, totalAmount, paidAmount, extraPaidAmount }], page: { size, number, totalElements, totalPages }.
 */
export function getAdminDepartureReservations(id, params) {
  if (isMocked('admin/departures')) return mockResponse(() => adminDepartureReservationsMock(id, params))
  return api.get(`/api/admin/departures/${id}/reservations${toQueryString(params)}`)
}

/**
 * 관리자 카테고리 나무(A-10 카테고리로 찾기, A-16). 숨긴 카테고리도 담는다.
 * 응답(AdminCategory[]): [{ id, name, visible, displayOrder, children: [...] }]
 */
export function getAdminCategories() {
  if (isMocked('admin/categories')) return mockResponse(() => adminCategoriesMock())
  return api.get('/api/admin/categories')
}

/** A-16 없는 카테고리(404) · 하위나 상품이 있어 지울 수 없는 카테고리(409)의 오류 코드 */
export const CATEGORY_NOT_FOUND = 'CATEGORY_NOT_FOUND'
export const CATEGORY_IN_USE = 'CATEGORY_IN_USE'

/**
 * A-16 카테고리 등록. 같은 단계의 맨 뒤에 붙는다. 명세: docs/api/product.md 「A-16 카테고리 등록」.
 * request: { name, parentId(최상위면 null — 칸은 빼지 않는다), visible }
 * 응답(AdminCategory): { id, name, visible, displayOrder, children: [] }. 칸 오류는 ApiError(400, INVALID_INPUT)의 fieldErrors(name·parentId).
 */
export function createAdminCategory(request) {
  if (isMocked('admin/categories')) return mockResponse(() => createAdminCategoryMock(request))
  return api.post('/api/admin/categories', request)
}

/**
 * A-16 카테고리 수정 — 이름·상위·노출을 통째로. 상위가 그대로여도 parentId 를 보낸다(빼면 400).
 * 상위를 바꾸면 새 단계의 맨 뒤로 간다. 응답(AdminCategory): 고친 뒤의 카테고리(하위 포함).
 * 없는 카테고리면 ApiError(404, CATEGORY_NOT_FOUND), 칸 오류는 400(자기 자신·3단계가 되는 parentId 포함).
 */
export function updateAdminCategory(id, request) {
  if (isMocked('admin/categories')) return mockResponse(() => updateAdminCategoryMock(id, request))
  return api.put(`/api/admin/categories/${id}`, request)
}

/**
 * A-16 한 단계(같은 상위 아래, 또는 최상위끼리) 안의 순서 바꾸기. 명세: 「A-16 카테고리 순서 바꾸기」.
 * request: { parentId(최상위끼리면 null), categoryIds: 그 단계의 번호를 새 순서대로 모두 }
 * 응답(AdminCategory[]): 바뀐 뒤의 전체 나무. 번호가 그 단계와 맞지 않으면 ApiError(400, INVALID_INPUT) — 나무를 다시 불러온다.
 */
export function reorderAdminCategories(request) {
  if (isMocked('admin/categories')) return mockResponse(() => reorderAdminCategoriesMock(request))
  return api.patch('/api/admin/categories/order', request)
}

/**
 * A-16 카테고리 삭제. 하위도 상품도 없는 카테고리만 지운다. 응답 data 는 null.
 * 하위나 상품이 있으면 ApiError(409, CATEGORY_IN_USE), 없으면 ApiError(404, CATEGORY_NOT_FOUND).
 */
export function deleteAdminCategory(id) {
  if (isMocked('admin/categories')) return mockResponse(() => deleteAdminCategoryMock(id))
  return api.delete(`/api/admin/categories/${id}`)
}
