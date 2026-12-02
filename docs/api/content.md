# 콘텐츠 API 명세 (상품·콘텐츠 영역)

> 공통 규칙은 [README.md](README.md)를 따른다. 화면 ID: [screens.md](../screens.md) · 표: [erd.md](../erd.md) 3.15–3.20

| API | 화면 | 상태 |
|---|---|---|
| [`GET /api/site-settings`](#c-50-c-51-사이트-설정--get-apisite-settings) | C-50, C-51, C-01 | 명세 |
| [`GET /api/terms`](#c-10-c-41-약관--get-apiterms) | C-10, C-41 | 명세 |
| [`GET /api/notices`](#c-30-공지-목록--get-apinotices) | C-30 | 명세 |
| [`GET /api/notices/{id}`](#c-30-공지-상세--get-apinoticesid) | C-30 | 명세 |
| [`GET /api/faqs`](#c-31-faq--get-apifaqs) | C-31 | 명세 |
| [`GET /api/company-histories`](#c-40-회사-연혁--get-apicompany-histories) | C-40 | 명세 |

약관은 예약 신청서(C-10)의 약관 동의도 쓴다. 카카오톡 상담(C-32)은 따로 API가 없고 사이트 설정의 `kakaoChannelUrl`을 쓴다.

## 명세

### C-50, C-51 사이트 설정 — `GET /api/site-settings`

| 화면 | C-50 (머리글: 로고·시티투어 메뉴), C-51 (바닥글: 사업자 정보·입금 계좌·관련 링크), C-01 (상담 연락처) |
|---|---|
| 권한 | 누구나 |
| 상태 | 명세 |

**하는 일·업무 규칙**
- 관리자가 사이트 설정(A-49)에 넣은 값 중 **고객에게 보여도 되는 것만** 한 묶음으로 돌려준다. 운영 설정값(미입금 자리 해제 기간, 유아 좌석 포함 여부 등)은 보내지 않는다.
- 사이트 설정은 키-값 표(SITE_SETTING)다. 서버가 아래 칸으로 모아 보낸다. 키 이름과 칸의 짝은 [erd.md](../erd.md) 5.7.
- 비어 있는 설정은 `null`, 링크 목록이 비어 있으면 `[]`. 화면은 `null`인 줄을 그리지 않는다.
- 사업자 정보(상호·대표·사업자등록번호·관광사업자 등록번호·보증보험·통신판매업 신고번호)는 바닥글에 싣는다. 전자상거래법·관광진흥법상 표시 의무가 있는 값이다. 실제 값은 코드·가짜 데이터·문서에 넣지 않는다 — 아래 예시는 지어낸 값이다.

**요청**: 없음

**응답 `data`**: `SiteSettings`

| 칸 | 형식 | 설명 |
|---|---|---|
| `companyName` | 문자열 | 상호 |
| `ceoName` | 문자열? | 대표자 |
| `businessNo` | 문자열? | 사업자등록번호 `"123-45-67890"` |
| `tourismBusinessNo` | 문자열? | 관광사업자 등록번호 |
| `mailOrderBusinessNo` | 문자열? | 통신판매업 신고번호 |
| `guaranteeInsurance` | 문자열? | 보증보험 안내 글 |
| `address` | 문자열? | 주소 |
| `phone` | 문자열? | 상담 전화 |
| `email` | 문자열? | |
| `businessHours` | 문자열? | 상담 시간 글 [가정: A-49 상담 연락처에 함께 둔다] |
| `logoUrl` | URL? | 없으면 화면이 상호를 글자로 보인다 |
| `bankAccount` | 객체? | 입금 계좌 |
| `bankAccount.bankName` | 문자열 | 은행 |
| `bankAccount.accountNo` | 문자열 | 계좌번호 |
| `bankAccount.accountHolder` | 문자열 | 예금주 |
| `kakaoChannelUrl` | URL? | 카카오톡 채널(C-32) [가정: 채널을 연 뒤]. 비어 있으면 C-32는 전화 안내를 보인다 |
| `companyIntroHtml` | HTML? | 회사 소개 글(C-40). 관리자가 A-51에서 리치텍스트로 쓴다. 규칙은 [상품 API](product.md)의 `…Html`과 같다. 비어 있으면 C-40은 소개 글 줄을 그리지 않는다 |
| `cityTourUrl` | URL? | 머리글 시티투어 메뉴가 여는 기존 시티투어 예약 사이트 주소. 비어 있으면 메뉴를 그리지 않는다 |
| `relatedLinks` | 목록 | 패밀리 사이트·관련 링크(시티투어, 지역 관광 정보 등). 관리자가 넣은 순서대로 |
| `relatedLinks[].name` | 문자열 | |
| `relatedLinks[].url` | URL | |
| `snsLinks` | 목록 | |
| `snsLinks[].type` | 코드(`INSTAGRAM`·`FACEBOOK`·`THREADS`·`YOUTUBE`·`BLOG`) | 화면이 이름·그림을 붙인다 |
| `snsLinks[].url` | URL | |

```json
{
  "companyName": "이음여행",
  "ceoName": "홍길동",
  "businessNo": "123-45-67890",
  "tourismBusinessNo": "제2026-000001호",
  "mailOrderBusinessNo": "제2026-0000호",
  "guaranteeInsurance": "서울보증보험 영업보증 1억 원 가입",
  "address": "(주소 준비 중)",
  "phone": "031-000-0000",
  "email": "help@example.com",
  "businessHours": "평일 09:00–18:00 (점심 12:00–13:00)",
  "logoUrl": null,
  "bankAccount": { "bankName": "농협은행", "accountNo": "000-0000-0000-00", "accountHolder": "이음여행" },
  "kakaoChannelUrl": null,
  "companyIntroHtml": "<p>(예시 글) 회사 소개 …</p>",
  "cityTourUrl": "https://example.com/citytour",
  "relatedLinks": [{ "name": "지역 관광 안내", "url": "https://example.com/tour" }],
  "snsLinks": [{ "type": "INSTAGRAM", "url": "https://example.com/instagram" }]
}
```

**오류**: 없음

### C-10, C-41 약관 — `GET /api/terms`

| 화면 | C-10 (예약 신청서의 약관 동의), C-41 (약관·방침 화면) |
|---|---|
| 권한 | 누구나 |
| 상태 | 명세 |

**하는 일·업무 규칙**
- 약관 종류마다 **지금 시행 중인 판 하나씩**을 돌려준다. 시행일(`effectiveAt`)이 아직 오지 않은 판과 옛 판은 보내지 않는다. 약관은 관리자가 판(`version`)을 새로 등록하며(A-42), 옛 판은 지우지 않는다 — 예약마다 동의한 판의 `id`가 남는다(`TERMS_AGREEMENT`).
- 순서는 아래 표의 순서다.
- 표준약관(국내·국외여행, 소비자분쟁해결기준)은 공정거래위원회 고시 문구를 그대로 싣고 판을 표시한다 [가정]. 이용약관·개인정보 문구는 운영할 때 관리자 화면(A-42)에서 넣는다 [미확정]. 가짜 데이터에는 "(예시 글)"로 시작하는 자리 채움 글을 쓴다.
- `contentHtml`은 [상품 API](product.md)의 `…Html`과 같은 규칙이다.
- 종류별 성질은 서버가 정해 보낸다. 관리자가 바꾸지 않는다.

| `termsType` | 이름 | `required` | `agreeAtBooking` | `appliesTo` | `listed` |
|---|---|---|---|---|---|
| `SERVICE` | 이용약관 | ✓ | ✓ | `ALL` | ✓ |
| `OVERSEAS_TRAVEL` | 국외여행 표준약관 | ✓ | ✓ | `OVERSEAS` | ✓ |
| `DOMESTIC_TRAVEL` | 국내여행 표준약관 | ✓ | ✓ | `DOMESTIC` | ✓ |
| `DISPUTE_RESOLUTION` | 소비자분쟁해결기준 | | | `ALL` | ✓ |
| `PRIVACY_POLICY` | 개인정보처리방침 | | | `ALL` | ✓ |
| `PRIVACY_CONSENT` | 개인정보 수집·이용 동의 | ✓ | ✓ | `ALL` | |
| `MARKETING` | 마케팅 정보 수신 동의 [가정] | | ✓ | `ALL` | |

**요청**: 없음

**응답 `data`**: `Term[]` (개수가 정해진 목록 → 배열)

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 약관 판의 `id`. 예약 신청의 `agreedTermIds`에 쓴다 |
| `termsType` | 코드 | 위 표 |
| `title` | 문자열 | 화면에 보일 제목 |
| `version` | 문자열 | 판. 예: `"2026-11-01 판"` |
| `effectiveAt` | 날짜+시각 | 시행 시각 |
| `contentHtml` | HTML | 본문 |
| `required` | 참/거짓 | 신청서에서 동의해야 신청할 수 있다 |
| `agreeAtBooking` | 참/거짓 | 신청서(C-10)에서 동의를 받는다 |
| `appliesTo` | 코드(`ALL`·`DOMESTIC`·`OVERSEAS`) | 어느 상품에 적용되나. 신청서는 상품의 `regionType`이 같거나 `ALL`인 약관만 보인다 |
| `listed` | 참/거짓 | 약관·방침 화면(C-41)에 싣는다 |

```json
[
  {
    "id": 1,
    "termsType": "SERVICE",
    "title": "이용약관",
    "version": "2026-11-01 판",
    "effectiveAt": "2026-11-01T00:00:00+09:00",
    "contentHtml": "<h3>제1조 (목적)</h3><p>이 약관은 …</p>",
    "required": true,
    "agreeAtBooking": true,
    "appliesTo": "ALL",
    "listed": true
  },
  {
    "id": 7,
    "termsType": "MARKETING",
    "title": "마케팅 정보 수신 동의",
    "version": "2026-11-01 판",
    "effectiveAt": "2026-11-01T00:00:00+09:00",
    "contentHtml": "<p>이음여행의 새 상품·행사 소식을 문자·이메일로 받는 데 동의합니다.</p>",
    "required": false,
    "agreeAtBooking": true,
    "appliesTo": "ALL",
    "listed": false
  }
]
```

**오류**: 없음

### C-30 공지 목록 — `GET /api/notices`

| 화면 | C-30 (목록) |
|---|---|
| 권한 | 누구나 |
| 상태 | 명세 |

**하는 일·업무 규칙**
- 보이는 공지(`visible`)만, **상단고정(`pinned`) 먼저, 그다음 최신 등록 순**으로 돌려준다. 순서는 서버가 정하고 `sort`는 받지 않는다. 메인(C-01)의 `notices`도 같은 순서다([상품 API](product.md)).
- 쪽을 나눈다([README](README.md) 3.5). 한 쪽 기본 개수는 `10`이다. 상단고정 공지도 첫 쪽에만 있는 것이 아니라 위 순서대로 쪽에 걸쳐 나온다.
- [가정: 오픈 때는 공지가 적어 검색(`q`)은 두지 않는다]

**요청** (주소 뒤 값)

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `page` | 정수 | | 0부터. 기본 `0` |
| `size` | 정수 | | 기본 `10`, 최대 `100` |

**응답 `data`**: `PagedModel<NoticeListItem>`

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 공지 상세 주소에 쓴다 |
| `title` | 문자열 | |
| `pinned` | 참/거짓 | 상단고정 |
| `createdAt` | 날짜+시각 | 등록 시각 |

```json
{
  "content": [
    { "id": 12, "title": "연말연시(12/31–1/1) 상담 시간 안내", "pinned": true, "createdAt": "2026-11-20T10:00:00+09:00" },
    { "id": 10, "title": "물때에 따른 바닷길 일정 변경 안내", "pinned": false, "createdAt": "2026-11-18T14:30:00+09:00" }
  ],
  "page": { "size": 10, "number": 0, "totalElements": 14, "totalPages": 2 }
}
```

**오류**: 없음. 공지가 없으면 `content`가 `[]`이고 화면이 "공지가 없습니다"를 보인다.

### C-30 공지 상세 — `GET /api/notices/{id}`

| 화면 | C-30 (상세) |
|---|---|
| 권한 | 누구나 |
| 상태 | 명세 |

**하는 일·업무 규칙**
- 보이는 공지 하나를 돌려준다. 숨긴(`visible`이 거짓인) 공지는 없는 것과 같이 `404`다.

**요청**: 주소의 `id`

**응답 `data`**: `NoticeDetail`

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | |
| `title` | 문자열 | |
| `pinned` | 참/거짓 | |
| `createdAt` | 날짜+시각 | |
| `contentHtml` | HTML | 본문. 규칙은 [상품 API](product.md)의 `…Html`과 같다 |

```json
{
  "id": 12,
  "title": "연말연시(12/31–1/1) 상담 시간 안내",
  "pinned": true,
  "createdAt": "2026-11-20T10:00:00+09:00",
  "contentHtml": "<p>12월 31일과 1월 1일은 상담을 쉽니다. …</p>"
}
```

**오류**

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 404 | `NOTICE_NOT_FOUND` | 없거나 숨긴 공지. 화면은 "없는 주소" 화면을 보인다 |

### C-31 FAQ — `GET /api/faqs`

| 화면 | C-31 |
|---|---|
| 권한 | 누구나 |
| 상태 | 명세 |

**하는 일·업무 규칙**
- 보이는 FAQ(`visible`)만, 관리자가 정한 순서(`displayOrder`)대로 돌려준다. 개수가 정해진 목록이라 쪽을 나누지 않는다(배열).
- 분류(`category`)는 관리자가 FAQ마다 글로 적는다([erd.md](../erd.md) 3.18 FAQ). 화면은 **분류가 처음 나온 순서**대로 묶어 아코디언으로 보인다. 분류 목록을 따로 부르는 API는 없다.

**요청**: 없음

**응답 `data`**: `Faq[]`

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | |
| `category` | 문자열 | 분류 이름. 예: `"예약·결제"`, `"취소·환불"` |
| `question` | 문자열 | |
| `answerHtml` | HTML | 답. 규칙은 [상품 API](product.md)의 `…Html`과 같다 |

```json
[
  { "id": 1, "category": "예약·결제", "question": "신청하면 바로 예약이 확정되나요?", "answerHtml": "<p>신청 뒤 담당자가 확인하고 확정해 드립니다. …</p>" },
  { "id": 5, "category": "취소·환불", "question": "취소 수수료는 어떻게 되나요?", "answerHtml": "<p>상품 상세의 취소 규정에 따릅니다. …</p>" }
]
```

**오류**: 없음. FAQ가 없으면 `[]`이다.

### C-40 회사 연혁 — `GET /api/company-histories`

| 화면 | C-40 (회사 소개 글은 `GET /api/site-settings`의 `companyIntroHtml`) |
|---|---|
| 권한 | 누구나 |
| 상태 | 명세 |

**하는 일·업무 규칙**
- 관리자가 A-51에 넣은 연혁을 **관리자가 정한 순서대로** 돌려준다. [가정: 기본은 최근 것 먼저] 개수가 정해진 목록이라 쪽을 나누지 않는다(배열).
- 화면은 `year`가 처음 나온 순서대로 연도별로 묶고, 안에서는 받은 순서를 그대로 쓴다. 정렬은 화면이 다시 하지 않는다.
- `month`가 `null`이면 그 해의 일(월을 특정하지 않는 일)이다.
- 표는 COMPANY_HISTORY([erd.md](../erd.md) 3.19).

**요청**: 없음

**응답 `data`**: `CompanyHistory[]`

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | |
| `year` | 정수 | 연도. 예: `2026` |
| `month` | 정수? | 1–12. 월을 특정하지 않으면 `null` |
| `content` | 문자열 | 한 줄 내용 (글만, HTML 아님) |

```json
[
  { "id": 3, "year": 2026, "month": 11, "content": "(예시) 홈페이지 오픈" },
  { "id": 2, "year": 2026, "month": 3, "content": "(예시) 첫 상품 판매 시작" },
  { "id": 1, "year": 2025, "month": null, "content": "(예시) 회사 설립" }
]
```

**오류**: 없음. 연혁이 없으면 `[]`이고 화면은 연혁 줄을 그리지 않는다.
