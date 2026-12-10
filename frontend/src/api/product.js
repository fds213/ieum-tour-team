import {
  adminCategoriesMock,
  adminItinerariesMock,
  adminProductListMock,
  categoriesMock,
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
  saveAdminItinerariesMock,
  updateAdminProductDetailMock,
  updateAdminProductMock,
} from '../mocks/product.js'
import { api, isMocked, mockResponse, toQueryString } from './client.js'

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

// ── 고객 화면 ───────────────────────────────────────────────────

/**
 * 메인(C-01)의 상품·출발건·공지 묶음. 명세: docs/api/product.md 「C-01 메인」(상태: 명세 — 서버 API는 아직 없다).
 * 응답(MainResponse):
 *   featuredProducts: [ProductListItem] — 상품 목록의 한 줄과 같은 모양, 노출순서대로 8개까지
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

/**
 * 상품 목록·검색(C-02, C-03).
 * params(모두 선택): categoryId, q, daysFrom, daysTo, month("2027-01"), departureStatus("GUARANTEED"),
 *   page(0부터), size, sort("minPrice,asc" · "minPrice,desc" · "nextDepartureDate,asc" — 보내지 않으면 추천순)
 * 응답: { content: [ProductListItem], page: { size, number, totalElements, totalPages } }
 *   ProductListItem: id, productCode, name, summary, thumbnailUrl, regionType, countryRegion, nights, days,
 *   minPrice(없으면 null), nextDepartureDate(없으면 null), guaranteed
 */
export function getProducts(params = {}) {
  if (isMocked('products')) return mockResponse(() => productListMock(params))
  return api.get(`/api/products${toQueryString(params)}`)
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
 *   status("OPEN"·"GUARANTEED"·"CLOSED"), remainingPax, bookable, bookingDeadline,
 *   prices: [{ ageType("ADULT"·"CHILD"·"INFANT"), price, ageRuleText }]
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
  if (isMocked('admin/products')) return mockResponse(() => createAdminProductMock(request))
  return api.post('/api/admin/products', request)
}

/** A-11 기존 상품의 기본정보만 수정한다. */
export function updateAdminProduct(id, request) {
  if (isMocked('admin/products')) return mockResponse(() => updateAdminProductMock(id, request))
  return api.put(`/api/admin/products/${id}`, request)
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
