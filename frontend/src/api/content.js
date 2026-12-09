import {
  companyHistoriesMock,
  faqsMock,
  noticeDetailMock,
  noticeListMock,
  siteSettingsMock,
  termsMock,
} from '../mocks/content.js'
import { api, isMocked, mockResponse, toQueryString } from './client.js'

/*
 * 콘텐츠 영역 API (사이트 설정·약관·공지·FAQ·회사 연혁). 명세: docs/api/content.md — 칸을 바꾸려면 명세부터 고친다.
 * 사이트 설정은 실제 서버를 부른다. 약관도 서버에 있지만 가짜 예약 신청이 가짜 약관 번호를 검사하므로 예약과 함께 전환한다.
 * 공지·FAQ·회사 연혁은 서버 API가 아직 없다. 각 묶음의 호출이 모두 준비되면 API 담당자가 그 PR에서 해당 묶음을 전환한다.
 * client.js 의 MOCK_API_GROUPS 에는 콘텐츠 묶음(terms·notices·faqs·company-histories)이 있다.
 * 응답 칸 이름은 명세의 이름 그대로다.
 */

/** 없거나 숨긴 공지(404)의 오류 코드 */
export const NOTICE_NOT_FOUND = 'NOTICE_NOT_FOUND'

/**
 * 사이트 설정 중 고객에게 보여도 되는 것(머리글 C-50, 바닥글 C-51, 메인 상담 안내 C-01, 상담 C-32, 회사 소개 C-40).
 * 응답(SiteSettings): companyName, ceoName, businessNo, tourismBusinessNo, mailOrderBusinessNo, guaranteeInsurance,
 *   address, phone, email, businessHours, logoUrl, bankAccount({ bankName, accountNo, accountHolder } 또는 null),
 *   kakaoChannelUrl, companyIntroHtml, cityTourUrl, relatedLinks: [{ name, url }], snsLinks: [{ type, url }]
 *   — 비어 있는 설정은 null, 링크 목록이 비면 []. 화면은 null 인 줄을 그리지 않는다.
 */
export function getSiteSettings() {
  if (isMocked('site-settings')) return mockResponse(() => siteSettingsMock())
  return api.get('/api/site-settings')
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

/**
 * FAQ(C-31). 관리자가 정한 순서대로. 화면이 분류(category)가 처음 나온 순서대로 묶는다.
 * 응답(Faq[]): id, category, question, answerHtml
 */
export function getFaqs() {
  if (isMocked('faqs')) return mockResponse(() => faqsMock())
  return api.get('/api/faqs')
}

/**
 * 회사 연혁(C-40). 관리자가 정한 순서 그대로 — 화면이 다시 정렬하지 않는다.
 * 응답(CompanyHistory[]): id, year, month(1–12, 월을 특정하지 않으면 null), content(글만)
 */
export function getCompanyHistories() {
  if (isMocked('company-histories')) return mockResponse(() => companyHistoriesMock())
  return api.get('/api/company-histories')
}
