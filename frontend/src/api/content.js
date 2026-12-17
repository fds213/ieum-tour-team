import {
  adminFaqsMock,
  adminNoticeDetailMock,
  adminNoticeListMock,
  adminSiteSettingsMock,
  companyHistoriesMock,
  createAdminFaqMock,
  createAdminNoticeMock,
  deleteAdminFaqMock,
  faqsMock,
  noticeDetailMock,
  noticeListMock,
  reorderAdminFaqsMock,
  siteSettingsMock,
  termsMock,
  updateAdminFaqMock,
  updateAdminNoticeMock,
  updateAdminSiteSettingsMock,
} from '../mocks/content.js'
import { api, isMocked, mockResponse, toQueryString } from './client.js'

/*
 * 콘텐츠 영역 API (사이트 설정·약관·공지·FAQ·회사 연혁). 명세: docs/api/content.md — 칸을 바꾸려면 명세부터 고친다.
 * 실제 서버로 연결된 묶음도 가짜 데이터 모드에서는 예시 데이터를 쓴다.
 * 응답 칸 이름은 명세의 이름 그대로다.
 */

/** 없거나 숨긴 공지(404)의 오류 코드 */
export const NOTICE_NOT_FOUND = 'NOTICE_NOT_FOUND'

/**
 * 사이트 설정 중 고객에게 보여도 되는 것(머리글 C-50, 바닥글 C-51, 메인 상담 안내 C-01, 상담 C-32, 회사 소개 C-40).
 * 응답(SiteSettings): companyName, ceoName, businessNo, tourismBusinessNo, mailOrderBusinessNo, guaranteeInsurance,
 *   address, phone, email, businessHours, lunchHours, logoUrl, bankAccount({ bankName, accountNo, accountHolder } 또는 null),
 *   kakaoChannelUrl, companyIntroHtml, cityTourUrl, relatedLinks: [{ name, url }], snsLinks: [{ type, url }]
 *   — 비어 있는 설정은 null, 링크 목록이 비면 []. 화면은 null 인 줄을 그리지 않는다.
 */
export function getSiteSettings() {
  if (isMocked('site-settings')) return mockResponse(() => siteSettingsMock())
  return api.get('/api/site-settings')
}

/** 관리자 사이트 설정(A-49)을 운영 설정과 함께 읽는다. */
export function getAdminSiteSettings() {
  if (isMocked('admin/site-settings')) return mockResponse(adminSiteSettingsMock)
  return api.get('/api/admin/site-settings')
}

/** 편집 가능한 설정 전체를 보내고 저장된 값을 받는다. */
export function updateAdminSiteSettings(settings) {
  if (isMocked('admin/site-settings')) return mockResponse(() => updateAdminSiteSettingsMock(settings))
  return api.put('/api/admin/site-settings', settings)
}

/**
 * 지금 시행 중인 약관. 종류마다 한 판씩, 서버가 정한 순서로(약관·방침 C-41, 예약 신청서 C-10).
 * 응답(TermResponse[]): id, termsType("SERVICE" 등), title, version("2026-11-01 판"), effectiveAt, contentHtml,
 *   required, agreeAtBooking, appliesTo("ALL"·"DOMESTIC"·"OVERSEAS"), listed(C-41 에 싣는지)
 */
export function getTerms() {
  if (isMocked('terms')) return mockResponse(() => termsMock())
  return api.get('/api/terms')
}

/**
 * 공지 목록(C-30). 상단고정 먼저, 그다음 최신 등록 순 — 순서는 서버가 정한다.
 * params(모두 선택): page(0부터), size(기본 10, 최대 100)
 * 응답: { content: [{ id, title, pinned, createdAt }], page: { size, number, totalElements, totalPages } }
 */
export function getNotices(params = {}) {
  if (isMocked('notices')) return mockResponse(() => noticeListMock(params))
  return api.get(`/api/notices${toQueryString(params)}`)
}

/**
 * 공지 상세(C-30). 없거나 숨긴 공지면 ApiError(404, NOTICE_NOT_FOUND).
 * 응답(NoticeDetail): id, title, pinned, createdAt, contentHtml
 */
export function getNotice(id) {
  if (isMocked('notices')) return mockResponse(() => noticeDetailMock(id))
  return api.get(`/api/notices/${id}`)
}

/** 관리자 공지 목록(A-40). 공개·숨김을 모두 읽고 정렬은 서버에 맡긴다. */
export function getAdminNotices(params = {}) {
  if (isMocked('admin/notices')) return mockResponse(() => adminNoticeListMock(params))
  return api.get(`/api/admin/notices${toQueryString(params)}`)
}

/** 수정 양식에 넣을 공지의 본문과 노출 여부를 읽는다. */
export function getAdminNotice(id) {
  if (isMocked('admin/notices')) return mockResponse(() => adminNoticeDetailMock(id))
  return api.get(`/api/admin/notices/${id}`)
}

/** 제목, 본문, 고정·노출 여부를 보내 새 공지를 만든다. */
export function createAdminNotice(notice) {
  if (isMocked('admin/notices')) return mockResponse(() => createAdminNoticeMock(notice))
  return api.post('/api/admin/notices', notice)
}

/** 기존 공지의 편집값 전체를 바꾼다. */
export function updateAdminNotice(id, notice) {
  if (isMocked('admin/notices')) return mockResponse(() => updateAdminNoticeMock(id, notice))
  return api.put(`/api/admin/notices/${id}`, notice)
}

/**
 * FAQ(C-31). 관리자가 정한 순서대로. 화면이 분류(category)가 처음 나온 순서대로 묶는다.
 * 응답(FaqResponse[]): id, category, question, answerHtml
 */
export function getFaqs() {
  if (isMocked('faqs')) return mockResponse(() => faqsMock())
  return api.get('/api/faqs')
}

/** 관리자 FAQ 목록(A-41). 숨긴 질문을 포함해 서버가 정한 전체 순서로 읽는다. */
export function getAdminFaqs() {
  if (isMocked('admin/faqs')) return mockResponse(adminFaqsMock)
  return api.get('/api/admin/faqs')
}

/** A-41에서 FAQ를 새로 등록한다. */
export function createAdminFaq(fields) {
  if (isMocked('admin/faqs')) return mockResponse(() => createAdminFaqMock(fields))
  return api.post('/api/admin/faqs', fields)
}

/** 목록에서 받은 수정 시각과 함께 FAQ 내용을 저장한다. */
export function updateAdminFaq(id, fields) {
  if (isMocked('admin/faqs')) return mockResponse(() => updateAdminFaqMock(id, fields))
  return api.put(`/api/admin/faqs/${id}`, fields)
}

/** 숨긴 질문까지 모두 보내고, 옮기기 전의 분류와 순서를 대조한다. */
export function reorderAdminFaqs(before, ordered) {
  const body = {
    faqIds: ordered.map(({ id }) => id),
    before: before.map(({ id, category }) => ({ id, category })),
  }
  if (isMocked('admin/faqs')) return mockResponse(() => reorderAdminFaqsMock(body))
  return api.patch('/api/admin/faqs/order', body)
}

/** 서랍을 열 때 읽은 수정 시각이 아직 같은 질문만 지운다. */
export function deleteAdminFaq(id, updatedAt) {
  if (isMocked('admin/faqs')) return mockResponse(() => deleteAdminFaqMock(id, updatedAt))
  return api.delete(`/api/admin/faqs/${id}${toQueryString({ updatedAt })}`)
}

/**
 * 회사 연혁(C-40). 관리자가 정한 순서 그대로 — 화면이 다시 정렬하지 않는다.
 * 응답(CompanyHistoryResponse[]): id, year, month(1–12, 월을 특정하지 않으면 null), content(글만)
 */
export function getCompanyHistories() {
  if (isMocked('company-histories')) return mockResponse(() => companyHistoriesMock())
  return api.get('/api/company-histories')
}
