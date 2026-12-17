import { ApiError } from '../api/client.js'

/*
 * 콘텐츠 영역의 가짜 데이터. 서버가 없을 때 src/api/content.js 의 함수가 이 값을 돌려준다.
 *
 * - 응답 모양·칸 이름은 명세(docs/api/content.md) 그대로다. 이 파일과 명세가 다르면 명세가 맞다.
 * - 사업자 정보·계좌·연락처·링크는 모두 지어낸 값이다. 실제 값은 코드·가짜 데이터·문서에 넣지 않는다 —
 *   운영할 때 관리자 화면(사이트 설정 A-49)에서 넣는다.
 * - 사이트 설정 예시는 db/04_content_values_sample.sql을 참고한다.
 */

/** 시티투어 메뉴·관련 링크의 개발용 가짜 주소. 실제 주소는 저장소에 적지 않는다(관리자가 A-49 에 넣는다) */
const CITY_TOUR_URL = 'https://example.com/city-tour'

// ── 사이트 설정 (GET /api/site-settings) ───────────────────────────

const CUSTOMER_ONLY_SETTINGS = new Set(['cityTourUrl', 'companyIntroHtml', 'lodgingMenuEnabled', 'passMenuEnabled'])
let savedSettings
let operation = { version: 0, unpaidReleaseDays: 2, infantOccupiesSeat: true, domesticFullPaymentLimitAmount: null }

/** 관리자 화면에는 A-49에 해당하는 값만 보낸다. */
export function adminSiteSettingsMock() {
  const editable = siteSettingsMock()
  for (const key of CUSTOMER_ONLY_SETTINGS) delete editable[key]
  return { ...editable, ...operation }
}

/** 가짜 서버에서도 저장한 공개 값과 관리자 전용 값을 구분한다. */
export function updateAdminSiteSettingsMock(settings) {
  const { version, unpaidReleaseDays, domesticFullPaymentLimitAmount, ...fields } = structuredClone(settings)
  if (!Number.isSafeInteger(version) || version < 0) throw new ApiError(400, 'INVALID_INPUT', '설정을 다시 불러와 주세요.')
  if (!Number.isInteger(unpaidReleaseDays) || unpaidReleaseDays < 0 || unpaidReleaseDays > 30) {
    throw new ApiError(400, 'INVALID_INPUT', '미입금 자리 해제 기간은 0일부터 30일까지 정수로 입력해 주세요.')
  }
  if (domesticFullPaymentLimitAmount !== null &&
      (!Number.isSafeInteger(domesticFullPaymentLimitAmount) || domesticFullPaymentLimitAmount < 0)) {
    throw new ApiError(400, 'INVALID_INPUT', '기준 금액을 확인해 주세요.')
  }
  if (version !== operation.version) {
    throw new ApiError(409, 'SITE_SETTINGS_CHANGED', '설정이 바뀌어 저장하지 못했습니다. 입력값을 따로 적어 두고 새로고침한 뒤 다시 확인해 주세요.')
  }
  const current = siteSettingsMock()
  for (const key of Object.keys(current)) {
    if (!CUSTOMER_ONLY_SETTINGS.has(key)) current[key] = fields[key]
  }
  savedSettings = current
  operation = { ...operation, version: version + 1, unpaidReleaseDays, domesticFullPaymentLimitAmount }
  return adminSiteSettingsMock()
}

/**
 * GET /api/site-settings — 고객에게 보여도 되는 사이트 설정(SiteSettings).
 * 로고(logoUrl)는 이 화면이 내주는 파일(public/brand/)을 가리킨다. 실제 서버는 관리자가 입력한 로고 주소를 준다.
 * 로고를 null 로 바꾸면 머리글이 상호 글자 로고(components/Logo.jsx)로 보인다.
 */
export function siteSettingsMock() {
  if (savedSettings) return structuredClone(savedSettings)
  return {
    companyName: '이음여행',
    ceoName: '홍길동',
    businessNo: '123-45-67890',
    tourismBusinessNo: '제2026-000001호',
    mailOrderBusinessNo: '제2026-0000호',
    guaranteeInsurance: '서울보증보험 영업보증 1억 원 가입',
    address: '(주소 준비 중)',
    phone: '031-000-0000',
    email: 'help@example.com',
    businessHours: '평일 09:00–18:00',
    lunchHours: '12:00~13:00',
    logoUrl: new URL('/brand/logo-horizontal.svg', globalThis.location?.origin ?? 'http://localhost:5173').href,
    bankAccount: { bankName: '예시은행', accountNo: '000-0000-0000-00', accountHolder: '이음여행(예시)' },
    // 비어 있으면 상담 안내(C-32)·메인 상담 칸에 카카오톡 단추가 나오지 않는다 [가정: 채널을 연 뒤 넣는다]
    kakaoChannelUrl: null,
    companyIntroHtml:
      '<p>이음여행은 가까운 바다와 갯벌부터 먼 나라의 초원까지, 여행하시는 분과 그 지역을 <strong>이어 드리는</strong> 여행을 만듭니다.</p>' +
      '<p>출발일과 남은 자리를 홈페이지에서 바로 보고 신청하시면, 담당자가 확인한 뒤 예약을 확정해 드립니다. 궁금한 점은 전화나 카카오톡으로 편하게 물어봐 주세요.</p>' +
      '<p><em>(예시 글) 화면을 확인하려고 넣은 자리 채움 글입니다. 실제 소개 글은 관리자 화면(A-51)에서 넣습니다.</em></p>',
    lodgingMenuEnabled: false,
    passMenuEnabled: false,
    cityTourUrl: CITY_TOUR_URL,
    relatedLinks: [
      { name: '시티투어 예약', url: CITY_TOUR_URL },
      { name: '지역 관광 안내', url: 'https://example.com/tour' },
      { name: '바닷길 물때표', url: 'https://example.com/tide' },
    ],
    snsLinks: [
      { type: 'INSTAGRAM', url: 'https://example.com/instagram' },
      { type: 'BLOG', url: 'https://example.com/blog' },
    ],
  }
}

// ── 약관 (GET /api/terms) ──────────────────────────────────────────
// 본문은 모두 자리 채움 글이다. 표준약관(국내·국외여행, 소비자분쟁해결기준)은 공정거래위원회 고시 문구를 그대로 싣는다 [가정].
// 이용약관·개인정보 문구는 운영할 때 관리자 화면(A-42)에서 넣는다 [미확정]. (docs/api/content.md 「약관」)

const SAMPLE_NOTE = '<p><strong>(예시 글) 화면을 확인하려고 넣은 자리 채움 글입니다. 실제 약관이 아닙니다.</strong></p>'
const EFFECTIVE_AT = '2026-11-01T00:00:00+09:00'
const VERSION = '2026-11-01 판'

/** 약관 한 판. flags = { required, agreeAtBooking, appliesTo, listed } — 종류별 성질은 명세의 표와 같다 */
function term(id, termsType, title, contentHtml, flags) {
  return { id, termsType, title, version: VERSION, effectiveAt: EFFECTIVE_AT, contentHtml, ...flags }
}

/** GET /api/terms — 지금 시행 중인 약관(Term[]), 명세의 순서 */
export function termsMock() {
  return [
    term(
      1,
      'SERVICE',
      '이용약관',
      `${SAMPLE_NOTE}<h3>제1조 (목적)</h3><p>이 약관은 이음여행이 운영하는 홈페이지에서 여행 상품을 소개하고 예약을 받는 데 필요한 사항을 정합니다.</p><h3>제2조 (예약의 성립)</h3><p>예약은 고객이 신청한 뒤 담당자가 확인하고 확정했을 때 성립합니다.</p>`,
      { required: true, agreeAtBooking: true, appliesTo: 'ALL', listed: true },
    ),
    term(
      2,
      'OVERSEAS_TRAVEL',
      '국외여행 표준약관',
      `${SAMPLE_NOTE}<p>이 자리에는 공정거래위원회가 고시한 국외여행 표준약관 전문이 들어갑니다.</p><h3>제1조 (목적)</h3><p>…</p>`,
      { required: true, agreeAtBooking: true, appliesTo: 'OVERSEAS', listed: true },
    ),
    term(
      3,
      'DOMESTIC_TRAVEL',
      '국내여행 표준약관',
      `${SAMPLE_NOTE}<p>이 자리에는 공정거래위원회가 고시한 국내여행 표준약관 전문이 들어갑니다.</p><h3>제1조 (목적)</h3><p>…</p>`,
      { required: true, agreeAtBooking: true, appliesTo: 'DOMESTIC', listed: true },
    ),
    term(
      4,
      'DISPUTE_RESOLUTION',
      '소비자분쟁해결기준',
      `${SAMPLE_NOTE}<p>이 자리에는 여행업 분야의 소비자분쟁해결기준이 들어갑니다. 취소·환불 수수료의 기준이 됩니다.</p>`,
      { required: false, agreeAtBooking: false, appliesTo: 'ALL', listed: true },
    ),
    term(
      5,
      'PRIVACY_POLICY',
      '개인정보처리방침',
      `${SAMPLE_NOTE}<h3>1. 수집하는 개인정보</h3><p>예약자·여행자의 이름, 생년월일, 성별, 연락처, 이메일.</p><h3>2. 보유 기간</h3><p>여행이 끝난 뒤 정해진 기간 동안 보관하고 파기합니다. [미확정: 보유 기간]</p>`,
      { required: false, agreeAtBooking: false, appliesTo: 'ALL', listed: true },
    ),
    term(
      6,
      'PRIVACY_CONSENT',
      '개인정보 수집·이용 동의',
      `${SAMPLE_NOTE}<ul><li>수집 항목: 예약자·여행자의 이름, 생년월일, 성별, 휴대폰번호, 이메일</li><li>이용 목적: 예약 확인, 여행 안내, 보험 가입, 분쟁 처리</li><li>보유 기간: 여행이 끝난 뒤 정해진 기간</li></ul><p>동의하지 않으면 예약을 신청할 수 없습니다.</p>`,
      { required: true, agreeAtBooking: true, appliesTo: 'ALL', listed: false },
    ),
    term(
      7,
      'MARKETING',
      '마케팅 정보 수신 동의',
      `${SAMPLE_NOTE}<p>이음여행의 새 상품·행사 소식을 문자·이메일로 받는 데 동의합니다. 동의하지 않아도 예약에는 영향이 없습니다.</p>`,
      { required: false, agreeAtBooking: true, appliesTo: 'ALL', listed: false },
    ),
    term(
      8,
      'SIGNUP_PRIVACY_CONSENT',
      '가입용 개인정보 수집·이용 동의',
      `${SAMPLE_NOTE}<p>회원가입에 필요한 개인정보 수집·이용 동의 화면을 확인하기 위한 예시입니다.</p>`,
      { required: false, agreeAtBooking: false, appliesTo: 'ALL', listed: false },
    ),
  ]
}

// ── 공지 (GET /api/notices, GET /api/notices/{id}) ─────────────────
// 메인(C-01)의 공지도 같은 데이터에서 앞 5개를 가져간다(mocks/product.js 의 mainMock).

/** 공지 한 건(표의 칸 + 숨김 여부). extra = { pinned, visible } */
function notice(id, title, createdAt, contentHtml, { pinned = false, visible = true } = {}) {
  return { id, title, createdAt, contentHtml, pinned, visible }
}

const NOTICES = [
  notice(
    12,
    '연말연시(12/31–1/1) 상담 시간 안내',
    '2026-11-20T10:00:00+09:00',
    '<p>12월 31일과 1월 1일은 상담을 쉽니다. 그 사이 신청하신 예약은 1월 2일부터 순서대로 확인해 드립니다.</p><p>급한 일정이 있으면 12월 30일까지 전화로 말씀해 주세요.</p>',
    { pinned: true },
  ),
  notice(
    11,
    '예약금 입금 안내 — 입금자명은 예약자 이름으로 해 주세요',
    '2026-11-02T09:00:00+09:00',
    '<p>예약을 신청하시면 담당자가 확인한 뒤 입금 안내를 드립니다.</p><ul><li>입금자명은 <strong>예약자 이름</strong>으로 해 주세요.</li><li>입금 기한이 지나면 자리가 풀릴 수 있습니다.</li></ul>',
    { pinned: true },
  ),
  notice(
    10,
    '제부도 바닷길 물때에 따른 일정 변경 안내',
    '2026-11-18T14:30:00+09:00',
    '<p>제부도 바닷길은 물때에 따라 열리는 시간이 달라 일정 순서가 바뀔 수 있습니다. 변경이 있으면 출발 전에 미리 연락드립니다.</p>',
  ),
  notice(
    9,
    '겨울 몽골 상품 방한 준비물 안내',
    '2026-11-10T11:00:00+09:00',
    '<p>겨울 몽골은 영하 30도까지 내려갑니다.</p><ul><li>두꺼운 패딩, 방한 장갑, 모자</li><li>핫팩, 보온병</li></ul>',
  ),
  notice(
    8,
    '이음여행 홈페이지를 새로 열었습니다',
    '2026-11-01T09:00:00+09:00',
    '<p>이음여행 홈페이지가 새로 열렸습니다. 출발일과 남은 자리를 보고 바로 신청하실 수 있습니다.</p>',
  ),
  notice(
    7,
    '개인정보처리방침 개정 안내',
    '2026-10-28T09:00:00+09:00',
    '<p>2026년 11월 1일부터 개인정보처리방침이 바뀝니다. 바뀐 내용은 약관·방침 화면에서 볼 수 있습니다.</p>',
  ),
  notice(6, '추석 연휴 상담 시간 안내', '2026-09-20T10:00:00+09:00', '<p>추석 연휴에는 상담을 쉽니다.</p>'),
  notice(
    5,
    '여름 성수기 취소 규정 안내',
    '2026-07-01T10:00:00+09:00',
    '<p>성수기 상품은 취소 규정이 다를 수 있습니다. 상품 상세의 취소 규정을 확인해 주세요.</p>',
  ),
  notice(
    4,
    '시티투어 운영 안내',
    '2026-05-10T10:00:00+09:00',
    '<p>시티투어는 지역의 시티투어 예약 사이트에서 예약하실 수 있습니다. 머리글의 시티투어 메뉴를 눌러 주세요.</p>',
  ),
  notice(
    3,
    '단체 여행 문의 안내',
    '2026-04-02T10:00:00+09:00',
    '<p>10명 이상 단체는 전화나 카카오톡으로 먼저 문의해 주세요.</p>',
  ),
  notice(
    2,
    '여행자 보험 가입 안내',
    '2026-03-15T10:00:00+09:00',
    '<p>상품에 따라 여행자 보험이 포함되어 있습니다. 포함 여부는 상품 상세에서 확인할 수 있습니다.</p>',
  ),
  notice(
    1,
    '이음여행 시험 운영을 시작합니다',
    '2026-03-01T10:00:00+09:00',
    '<p>시험 운영 기간에는 일부 기능이 바뀔 수 있습니다.</p>',
  ),
  // 숨긴 공지 — 목록에 나오지 않고, 상세를 부르면 404 (명세)
  notice(13, '(숨김) 내부 확인용 공지', '2026-11-22T10:00:00+09:00', '<p>고객에게 보이면 안 되는 공지입니다.</p>', {
    visible: false,
  }),
]

/** GET /api/notices — 공지 목록(PagedModel<NoticeListItem>). 한 쪽 기본 10개, 많아야 100개 */
export function noticeListMock(params = {}) {
  const size = Math.min(Math.max(params.size ?? 10, 1), 100)
  const page = Math.max(params.page ?? 0, 0)
  return noticePage(NOTICES.filter((n) => n.visible), page, size, ({ id, title, pinned, createdAt }) => ({
    id, title, pinned, createdAt,
  }))
}

/** 관리자 목록은 숨긴 공지도 포함하고 노출 여부를 함께 반환한다. */
export function adminNoticeListMock({ page = 0, size = 20 } = {}) {
  return noticePage(NOTICES, page, size, ({ id, title, pinned, visible, createdAt }) => ({
    id, title, pinned, visible, createdAt,
  }))
}

/** 두 공지 목록을 서버와 같은 고정 순서로 나눈다. */
function noticePage(notices, page, size, toListItem) {
  const all = notices.toSorted((a, b) => Number(b.pinned) - Number(a.pinned)
    || Date.parse(b.createdAt) - Date.parse(a.createdAt) || b.id - a.id)
  return {
    content: all.slice(page * size, page * size + size).map(toListItem),
    page: { size, number: page, totalElements: all.length, totalPages: Math.ceil(all.length / size) },
  }
}

/** GET /api/notices/{id} — 공지 상세(NoticeDetail). 없거나 숨긴 공지는 서버와 같은 404 */
export function noticeDetailMock(id) {
  const found = NOTICES.find((n) => n.id === Number(id) && n.visible)
  if (!found) throw new ApiError(404, 'NOTICE_NOT_FOUND', '없거나 삭제된 공지입니다.')
  const { title, pinned, createdAt, contentHtml } = found
  return { id: found.id, title, pinned, createdAt, contentHtml }
}

/** 관리자 상세는 숨긴 공지도 읽을 수 있다. */
export function adminNoticeDetailMock(id) {
  const found = NOTICES.find((n) => n.id === Number(id))
  if (!found) throw new ApiError(404, 'NOTICE_NOT_FOUND', '공지를 찾을 수 없습니다.')
  return found
}

/** 가짜 데이터 모드에서 새 공지를 현재 목록에 추가한다. */
export function createAdminNoticeMock(fields) {
  const id = Math.max(...NOTICES.map((n) => n.id)) + 1
  const saved = { ...mockNoticeFields(fields), id, createdAt: new Date().toISOString() }
  NOTICES.push(saved)
  return saved
}

/** 가짜 데이터 모드에서 기존 공지의 편집값을 바꾼다. */
export function updateAdminNoticeMock(id, fields) {
  return Object.assign(adminNoticeDetailMock(id), mockNoticeFields(fields))
}

/** 서버의 HTML 정리를 거치지 않는 가짜 데이터는 본문을 안전한 글자로만 보관한다. */
function mockNoticeFields({ title, contentHtml, pinned, visible }) {
  const paragraph = plainParagraph(contentHtml)
  if (!paragraph.textContent) {
    throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', [
      { field: 'contentHtml', reason: '공지 본문을 입력해 주세요.' },
    ])
  }
  return { title, contentHtml: paragraph.outerHTML, pinned, visible }
}

/** 가짜 데이터에는 편집기에서 받은 HTML 대신 안전한 본문 글자를 보관한다. */
function plainParagraph(html) {
  const template = document.createElement('template')
  template.innerHTML = html
  const paragraph = document.createElement('p')
  paragraph.textContent = template.content.textContent.trim()
  return paragraph
}

// ── FAQ (GET /api/faqs) ────────────────────────────────────────────

const FAQ_STORAGE_KEY = 'ieum-mock-admin-faqs'
const FAQ_LAST_ID_KEY = 'ieum-mock-admin-faq-last-id'

/** 처음 열 때 쓸 공개 질문 예시다. */
function samplePublicFaqs() {
  return [
    {
      id: 1,
      category: '예약·결제',
      question: '신청하면 바로 예약이 확정되나요?',
      answerHtml:
        '<p>아닙니다. 신청하시면 담당자가 자리와 일정을 확인한 뒤 확정해 드립니다. 확정되면 입금 방법을 안내해 드립니다.</p>',
    },
    {
      id: 2,
      category: '예약·결제',
      question: '입금은 어떻게 하나요?',
      answerHtml:
        '<p>안내받은 계좌로 입금해 주세요. 입금자명은 <strong>예약자 이름</strong>으로 해 주세요. 입금이 확인되면 알려 드립니다.</p>',
    },
    {
      id: 3,
      category: '예약·결제',
      question: '예약금만 먼저 내도 되나요?',
      answerHtml:
        '<p>상품에 따라 예약금을 먼저 내고 잔금은 출발 전에 내는 방식을 고를 수 있습니다. 신청서에서 결제 방식을 고르실 수 있는지 확인해 주세요.</p>',
    },
    {
      id: 4,
      category: '취소·환불',
      question: '취소하면 수수료는 얼마인가요?',
      answerHtml:
        '<p>상품 상세의 <strong>취소 규정</strong>을 따릅니다. 출발일에 가까울수록 수수료가 늘어납니다. 취소를 요청한 시각을 기준으로 합니다.</p>',
    },
    {
      id: 5,
      category: '취소·환불',
      question: '취소는 어떻게 요청하나요?',
      answerHtml:
        '<p>예약 조회에서 예약번호와 휴대폰번호로 확인한 뒤 <strong>취소 요청</strong>을 보내 주세요. 담당자가 확인하고 환불을 안내해 드립니다.</p>',
    },
    {
      id: 6,
      category: '여행 준비',
      question: '아이도 함께 신청할 수 있나요?',
      answerHtml: '<p>상품마다 만 나이 기준이 있습니다. 상품 상세의 유의사항과 신청서의 안내를 확인해 주세요.</p>',
    },
    {
      id: 7,
      category: '여행 준비',
      question: '해외 상품은 여권이 필요한가요?',
      answerHtml:
        '<p>네. 여권 정보는 예약이 확정된 뒤 담당자가 따로 받습니다. 여권 유효기간은 출발일 기준 6개월 이상 남아 있어야 하는 나라가 많습니다.</p>',
    },
  ]
}

/** 숨긴 질문을 포함한 관리자용 FAQ 예시다. */
function sampleAdminFaqs() {
  const updatedAt = '2026-12-14T10:00:00+09:00'
  return [
    {
      id: 8,
      category: '이용 안내',
      question: '(예시) 공개 전 확인할 질문입니다.',
      answerHtml: '<p>고객에게 보이지 않는 답변입니다.</p>',
      visible: false,
      updatedAt,
    },
    ...samplePublicFaqs().map((faq) => ({ ...faq, visible: true, updatedAt })),
  ]
}

/** GET /api/admin/faqs — 관리자에게 전체 순서와 수정 시각을 돌려준다. */
export function adminFaqsMock() {
  const saved = typeof window === 'undefined' ? null : window.localStorage.getItem(FAQ_STORAGE_KEY)
  return saved === null ? sampleAdminFaqs() : JSON.parse(saved)
}

/** GET /api/faqs — 같은 목록에서 공개 질문만 고객에게 보여 준다. */
export function faqsMock() {
  return adminFaqsMock().filter((faq) => faq.visible).map(({ id, category, question, answerHtml }) =>
    ({ id, category, question, answerHtml }))
}

/** 새 FAQ는 전체 목록의 맨 뒤에 남긴다. */
export function createAdminFaqMock(fields) {
  const values = mockFaqFields(fields)
  const faqs = adminFaqsMock()
  const id = Math.max(Number(window.localStorage.getItem(FAQ_LAST_ID_KEY)) || 0, ...faqs.map((faq) => faq.id)) + 1
  const updatedAt = new Date(Math.floor(Date.now() / 1000) * 1000).toISOString()
  const faq = { ...values, id, updatedAt }
  window.localStorage.setItem(FAQ_LAST_ID_KEY, String(id))
  window.localStorage.setItem(FAQ_STORAGE_KEY, JSON.stringify([...faqs, faq]))
  return faq
}

/** 이전 수정 시각을 대조하고 분류를 옮긴 질문은 전체 맨 뒤에 둔다. */
export function updateAdminFaqMock(id, fields) {
  const values = mockFaqFields(fields)
  const faqs = adminFaqsMock()
  const index = findFaqVersion(faqs, id, fields.updatedAt)
  const current = faqs[index]
  const now = Math.floor(Date.now() / 1000) * 1000
  const updatedAt = new Date(Math.max(now, Date.parse(current.updatedAt) + 1000)).toISOString()
  const faq = { ...values, id: current.id, updatedAt }
  if (current.category === faq.category) faqs[index] = faq
  else {
    faqs.splice(index, 1)
    faqs.push(faq)
  }
  window.localStorage.setItem(FAQ_STORAGE_KEY, JSON.stringify(faqs))
  return faq
}

/** 읽었던 전체 목록의 순서와 분류가 같은지 확인한 뒤 순서만 바꾼다. */
export function reorderAdminFaqsMock({ faqIds, before }) {
  const previousIds = new Set(before.map(({ id }) => id))
  if (faqIds.length === 0 || faqIds.length !== before.length || previousIds.size !== before.length
      || new Set(faqIds).size !== faqIds.length || faqIds.some((id) => !previousIds.has(id))) {
    throw new ApiError(400, 'INVALID_INPUT', '질문 순서를 확인해 주세요.')
  }
  const faqs = adminFaqsMock()
  if (faqs.length !== before.length || faqs.some(({ id, category }, index) => (
    id !== before[index].id || category !== before[index].category
  ))) {
    throw new ApiError(409, 'FAQ_CHANGED', '그사이 다른 관리자가 질문이나 순서를 바꿨습니다.')
  }
  const byId = new Map(faqs.map((faq) => [faq.id, faq]))
  const ordered = faqIds.map((id) => byId.get(id))
  window.localStorage.setItem(FAQ_STORAGE_KEY, JSON.stringify(ordered))
  return ordered
}

/** 현재 수정 시각이 다르면 삭제하지 않는다. */
export function deleteAdminFaqMock(id, updatedAt) {
  if (!Number.isSafeInteger(Number(id)) || Number(id) <= 0 || !Number.isFinite(Date.parse(updatedAt))) {
    throw new ApiError(400, 'INVALID_INPUT', '질문 번호와 수정 시각을 확인해 주세요.')
  }
  const faqs = adminFaqsMock()
  const index = findFaqVersion(faqs, id, updatedAt)
  const lastId = Number(window.localStorage.getItem(FAQ_LAST_ID_KEY)) || 0
  window.localStorage.setItem(FAQ_LAST_ID_KEY, String(Math.max(lastId, faqs[index].id)))
  faqs.splice(index, 1)
  window.localStorage.setItem(FAQ_STORAGE_KEY, JSON.stringify(faqs))
  return null
}

function findFaqVersion(faqs, id, updatedAt) {
  const index = faqs.findIndex((faq) => faq.id === Number(id))
  if (index < 0) throw new ApiError(404, 'FAQ_NOT_FOUND', '그사이 다른 관리자가 지운 질문입니다.')
  if (Date.parse(updatedAt) !== Date.parse(faqs[index].updatedAt)) {
    throw new ApiError(409, 'FAQ_CHANGED', '그사이 다른 관리자가 이 질문을 고쳤습니다.')
  }
  return index
}

/** 가짜 데이터에서도 분류·질문·답과 노출 여부를 검사한다. */
function mockFaqFields(fields) {
  const category = typeof fields.category === 'string' ? fields.category.trim() : ''
  const question = typeof fields.question === 'string' ? fields.question.trim() : ''
  const answer = plainParagraph(typeof fields.answerHtml === 'string' ? fields.answerHtml : '')
  const fieldErrors = []
  if (!category || [...category].length > 50) {
    fieldErrors.push({ field: 'category', reason: '분류를 1~50자로 입력해 주세요.' })
  }
  if (!question || [...question].length > 300) {
    fieldErrors.push({ field: 'question', reason: '질문을 1~300자로 입력해 주세요.' })
  }
  if (!answer.textContent) fieldErrors.push({ field: 'answerHtml', reason: '답을 입력해 주세요.' })
  if (typeof fields.visible !== 'boolean') {
    fieldErrors.push({ field: 'visible', reason: '노출 여부를 선택해 주세요.' })
  }
  if (fieldErrors.length > 0) throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', fieldErrors)
  return { category, question, answerHtml: answer.outerHTML, visible: fields.visible }
}

// ── 회사 연혁 (GET /api/company-histories) ─────────────────────────

/** GET /api/company-histories — 연혁(CompanyHistoryResponse[]). 최근 것 먼저 [가정: 명세의 기본 순서]. 화면은 다시 정렬하지 않는다 */
export function companyHistoriesMock() {
  return [
    { id: 6, year: 2026, month: 11, content: '(예시) 홈페이지 오픈' },
    { id: 5, year: 2026, month: 3, content: '(예시) 첫 상품 판매 시작' },
    { id: 4, year: 2025, month: 9, content: '(예시) 바닷길·요트 체험 상품 개발' },
    { id: 3, year: 2025, month: 1, content: '(예시) 관광사업자 등록' },
    { id: 2, year: 2024, month: null, content: '(예시) 단체 여행 상담 시작' },
    { id: 1, year: 2024, month: 5, content: '(예시) 회사 설립' },
  ]
}
