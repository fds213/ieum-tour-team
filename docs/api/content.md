# 콘텐츠 API 명세 (콘텐츠·운영 영역)

> 공통 규칙은 [README.md](README.md)를 따른다. 화면 ID: [screens.md](../screens.md) · 표: [erd.md](../erd.md) 3.15–3.20

| API | 화면 | 상태 |
|---|---|---|
| [`GET /api/site-settings`](#c-50-c-51-사이트-설정--get-apisite-settings) | C-50, C-51, C-01, C-32 | 서버 |
| [`GET /api/admin/site-settings`](#a-49-관리자-사이트-설정--get-apiadminsite-settings) | A-49 | 서버 |
| [`PUT /api/admin/site-settings`](#a-49-관리자-사이트-설정-저장--put-apiadminsite-settings) | A-49 | 서버 |
| [`GET /api/terms`](#c-10-c-41-약관--get-apiterms) | C-10, C-41 | 서버 |
| [`GET /api/notices`](#c-30-공지-목록--get-apinotices) | C-30 | 서버 |
| [`GET /api/notices/{id}`](#c-30-공지-상세--get-apinoticesid) | C-30 | 서버 |
| [`GET /api/admin/notices`](#a-40-관리자-공지-목록--get-apiadminnotices) | A-40 | 서버 |
| [`GET /api/admin/notices/{id}`](#a-40-관리자-공지-상세--get-apiadminnoticesid) | A-40 | 서버 |
| [`POST /api/admin/notices`](#a-40-관리자-공지-등록--post-apiadminnotices) | A-40 | 명세 [제안] |
| [`PUT /api/admin/notices/{id}`](#a-40-관리자-공지-수정--put-apiadminnoticesid) | A-40 | 명세 [제안] |
| [`GET /api/faqs`](#c-31-faq--get-apifaqs) | C-31 | 서버 |
| [`GET /api/company-histories`](#c-40-회사-연혁--get-apicompany-histories) | C-40 | 서버 |

약관은 예약 신청서(C-10)의 약관 동의도 쓴다. 카카오톡 상담(C-32)은 따로 API가 없고 사이트 설정의 `kakaoChannelUrl`을 쓴다.

## 명세

### C-50, C-51 사이트 설정 — `GET /api/site-settings`

| 화면 | C-50 (머리글: 로고·시티투어 메뉴), C-51 (바닥글: 사업자 정보·상담·입금 계좌·관련 링크), C-01·C-32 (상담 안내) |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 관리자가 사이트 설정(A-49)에 넣은 값 중 **고객에게 보여도 되는 것만** 한 묶음으로 돌려준다. 운영 설정값(미입금 자리 해제 기간, 유아 좌석 포함 여부 등)은 보내지 않는다.
- 사이트 설정은 키-값 표(SITE_SETTING)다. 서버가 아래 칸으로 모아 보낸다. 키 이름과 칸의 짝은 [erd.md](../erd.md) 5.7.
- 비어 있는 선택 설정은 `null`, 링크 목록이 비어 있으면 `[]`. 화면은 `null`인 줄을 그리지 않는다. 은행명·계좌번호·예금주 중 하나라도 비어 있으면 `bankAccount`는 `null`이다.
- 상담 시간은 `business_hours`, 점심시간은 `lunch_hours` 키에 각각 저장한다(#94). 바닥글(C-51)·메인(C-01)·상담 안내(C-32)에서 `lunchHours`가 있으면 상담 시간과 별도로 「점심시간 12:00~13:00」처럼 표시한다.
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
| `businessHours` | 문자열? | 상담 시간. 예: `평일 09:00–18:00` |
| `lunchHours` | 문자열? | 점심시간. 24시 표기 `HH:mm~HH:mm` |
| `logoUrl` | URL? | 없으면 화면이 상호를 글자로 보인다 |
| `bankAccount` | 객체? | 입금 계좌 |
| `bankAccount.bankName` | 문자열 | 은행 |
| `bankAccount.accountNo` | 문자열 | 계좌번호 |
| `bankAccount.accountHolder` | 문자열 | 예금주 |
| `kakaoChannelUrl` | URL? | 카카오톡 채널(C-32) [가정: 채널을 연 뒤]. 비어 있으면 C-32는 전화 안내를 보인다 |
| `companyIntroHtml` | HTML? | 회사 소개 글(C-40). 관리자가 A-51에서 리치텍스트로 쓴다(A-51은 이번에 만들지 않아(#357) 지금은 DB에 넣은 값을 보낸다). 규칙은 [상품 API](product.md)의 `…Html`과 같다. 비어 있으면 C-40은 「소개 글을 준비하고 있습니다.」를 보인다 |
| `lodgingMenuEnabled`, `passMenuEnabled` | 참/거짓 | DB의 `lodging_menu_enabled`, `pass_menu_enabled`가 `Y`일 때만 참 |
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
  "businessHours": "평일 09:00–18:00",
  "lunchHours": "12:00~13:00",
  "logoUrl": null,
  "bankAccount": { "bankName": "농협은행", "accountNo": "000-0000-0000-00", "accountHolder": "이음여행" },
  "kakaoChannelUrl": null,
  "companyIntroHtml": "<p>(예시 글) 회사 소개 …</p>",
  "cityTourUrl": "https://example.com/citytour",
  "relatedLinks": [{ "name": "지역 관광 안내", "url": "https://example.com/tour" }],
  "snsLinks": [{ "type": "INSTAGRAM", "url": "https://example.com/instagram" }]
}
```

**오류**: 별도 요청 오류는 없다. 필수 설정인 `company_name`이 비어 있거나 저장된 링크 목록을 읽을 수 없으면 공통 서버 오류(`500 INTERNAL_ERROR`)를 반환한다.

#### 예약 신청용 국내 상품 전액 결제 기준 금액(서버 내부)

- 국내 상품의 신청서용 출발건 조회는 `SiteSettingService.getDomesticFullPaymentLimitAmount()`로 `domestic_full_payment_limit_amount`를 읽어 `paymentLimitAmount`로 보낸다(#94, #108). 국내 상품은 신청서의 예상 총액이 기준 금액 이하면 전액 결제만 보여 준다. 예약 등록 시 서버가 계산한 예약 총액이 기준 금액 이하면 전액 결제만 받는다. 기준 금액이 비어 있거나 해외 상품이면 이 기준을 적용하지 않는다. 잔금 기한과 예약금 규칙은 그대로 적용한다([예약 명세](reservation.md) 1.5).
- 반환형은 `OptionalLong`이다. 설정 행이 없거나 값이 비면 `OptionalLong.empty()`이며, `0`은 설정된 금액으로 돌려준다. 음수·정수가 아닌 값·`bigint` 범위를 벗어난 값은 서버 설정 오류로 처리한다.
- 이 값은 고객용 `GET /api/site-settings` 응답에서 제외한다.

### A-49 관리자 사이트 설정 — `GET /api/admin/site-settings`

> #94에서 정한 국내 상품 전액 결제 기준 금액과 점심시간을 반영했다. 확인할 사항은 저장 규칙 아래에 적었다.

| 화면 | A-49 ([화면 설계](../ui/admin.md#a-49-사이트-설정)) |
|---|---|
| 권한 | `SUPER`. MVP에서는 기존 단일 관리자 권한으로 확인한다. |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 저장 화면을 열 때 [SITE_SETTING](../erd.md#320-site_setting-mvp)의 값을 한 번에 읽는다. 고객용 `GET /api/site-settings`와 공통인 칸은 같은 이름과 형식을 쓴다.
- 아래 표는 A-49의 조회 필드다. 비어 있는 선택 값은 `null`, 비어 있는 링크 목록은 `[]`로 돌려준다. 은행명·계좌번호·예금주 중 하나라도 없으면 `bankAccount`는 `null`이다.
- `unpaidReleaseDays`와 `infantOccupiesSeat`는 관리자 조회와 서버 내부 운영 설정에서만 읽는다. 기본값 `2`, `true`는 ERD 5.7의 가정이다.

**요청**: 없음

**응답 `data`**: `AdminSiteSettingsResponse`

| 화면 요소 | 칸 | 형식·설명 |
|---|---|---|
| 1. 로고·사업자 정보 | `logoUrl` | URL? · 저장된 로고 주소 |
| 1. 로고·사업자 정보 | `companyName` | 문자열 · 상호 |
| 1. 로고·사업자 정보 | `ceoName`, `businessNo`, `tourismBusinessNo`, `mailOrderBusinessNo`, `address`, `guaranteeInsurance` | 문자열? · 고객 설정과 같은 형식 |
| 2. 상담 | `phone`, `businessHours`, `email` | 문자열? |
| 2. 상담 | `lunchHours` | 문자열? · 상담 시간과 별도 입력. 24시 표기 `HH:mm~HH:mm` |
| 2. 상담 | `kakaoChannelUrl` | URL? |
| 3. 입금 계좌 | `bankAccount` | 객체? · `bankName`, `accountNo`, `accountHolder`는 모두 문자열 |
| 4. 관련 링크·SNS | `relatedLinks`, `snsLinks` | 목록 · 고객 설정과 같은 항목 형식과 코드. 목록 안의 순서 유지 |
| 5. 운영 설정 | `unpaidReleaseDays` | 정수 · 미입금 자리 해제 기간(일). 값이 없으면 `2` [가정] |
| 5. 운영 설정 | `domesticFullPaymentLimitAmount` | 0~9,007,199,254,740,991원 또는 `null`(기준 없음). 고객 사이트 설정에서는 공개하지 않는다 |
| 5. 운영 설정 | `infantOccupiesSeat` | 참/거짓 · 유아 좌석 포함 여부. 읽기 전용 [가정]. 값이 없으면 `true` [가정] |
| 저장 | `version` | 설정 전체의 버전(정수). 첫 저장 전에는 `0`이고 저장할 때마다 1씩 늘어난다. 관리자만 조회한다 |

```json
{
  "logoUrl": "https://example.com/logo.png",
  "companyName": "이음여행(예시)",
  "ceoName": "홍길동",
  "businessNo": "123-45-67890",
  "tourismBusinessNo": "제2026-000001호",
  "mailOrderBusinessNo": null,
  "address": "(예시 주소)",
  "guaranteeInsurance": "(예시 보증보험 안내)",
  "phone": "031-000-0000",
  "businessHours": "평일 09:00–18:00",
  "lunchHours": "12:00~13:00",
  "email": "help@example.com",
  "kakaoChannelUrl": null,
  "bankAccount": { "bankName": "예시은행", "accountNo": "000-0000-0000-00", "accountHolder": "이음여행(예시)" },
  "relatedLinks": [],
  "snsLinks": [{ "type": "INSTAGRAM", "url": "https://example.com/instagram" }],
  "unpaidReleaseDays": 2,
  "domesticFullPaymentLimitAmount": null,
  "version": 0,
  "infantOccupiesSeat": true
}
```

**오류**: 미로그인 `401 UNAUTHORIZED`, 권한 없음 `403 FORBIDDEN`.

### A-49 관리자 사이트 설정 저장 — `PUT /api/admin/site-settings`

| 화면 | A-49 저장 버튼 |
|---|---|
| 권한 | 조회와 같음 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 저장 버튼은 위 표의 편집 가능한 필드 전체를 `PUT`으로 한 번에 보낸다. 편집 가능한 필드가 하나라도 누락되면 `400 INVALID_INPUT`을 반환한다. 서버는 요청 전체가 검증을 통과했을 때 한 트랜잭션에서 저장한다.
- [가정] `infantOccupiesSeat`는 읽기 전용이다. 값을 변경하면 [ERD 5.2](../erd.md#52-예약인원과-초과-예약-막기)에 따라 출발일이 지나지 않은 출발건의 예약 인원을 다시 계산해야 한다. 저장 요청에 이 필드가 포함되면 `400 INVALID_INPUT`을 반환한다.
- `domesticFullPaymentLimitAmount`는 브라우저가 정확히 표현할 수 있는 0~9,007,199,254,740,991원의 JSON 정수 또는 `null`이다. 범위 밖의 값·소수·문자열은 `400 INVALID_INPUT`과 해당 칸 오류를 돌려준다.
- `unpaidReleaseDays`는 0일부터 30일까지의 JSON 정수다. 0일은 신청 당일을 뜻한다. 범위를 벗어나면 `400 INVALID_INPUT`을 반환한다. 현재 예약에는 저장한 값과 관계없이 2일을 쓴다.
- `companyName`은 공백만으로 저장할 수 없다. 입금 계좌는 세 칸을 모두 채우거나 `bankAccount`를 `null`로 보낸다. 관련 링크와 SNS의 항목 순서는 요청 배열 순서를 유지한다.
- `lunchHours`는 24시 표기 `HH:mm~HH:mm` 또는 `null`로 보낸다. 비우면 점심시간 설정을 해제하고, 형식이 틀리면 `400 INVALID_INPUT`의 `lunchHours` 칸 오류를 반환한다.
- `logoUrl`, `kakaoChannelUrl`, `relatedLinks[].url`, `snsLinks[].url`에 입력한 주소는 호스트가 있는 `http` 또는 `https` 절대 URL이어야 한다. 포트 번호는 생략하거나 0부터 65535까지 숫자로 쓴다. `:-1`처럼 부호가 붙거나 사용자 이름·비밀번호가 들어간 주소는 거절한다. `snsLinks[].type`은 `INSTAGRAM`·`FACEBOOK`·`THREADS`·`YOUTUBE`·`BLOG` 중 하나여야 한다. 형식이나 코드가 잘못되면 `400 INVALID_INPUT`을 반환한다.
- 편집을 시작할 때 읽은 `version`과 편집 가능한 필드만 받는다. 회사 소개 글(`companyIntroHtml`)은 A-51에서 편집한다(A-51은 이번에 만들지 않음 — #357). `cityTourUrl`은 전용 입력 위치가 확인되면 편집 범위에 넣을지 정한다.
- 저장 잠금을 얻은 뒤 버전을 비교하고 일치할 때만 설정과 버전을 함께 갱신한다. 바뀐 키에만 수정자와 수정 시각을 기록한다.

**요청**: `AdminSiteSettingsUpdateRequest` · 조회 표에서 읽기 전용인 `infantOccupiesSeat`를 제외한 필드의 JSON 객체. 선택 값을 비울 때는 `null`, 링크 목록을 비울 때는 `[]`를 보낸다. 저장 요청에는 공통 CSRF 헤더 `X-XSRF-TOKEN`을 사용한다.

**응답 `data`**: `AdminSiteSettingsResponse` · 저장 후 읽기 전용 값을 포함한 관리자 조회 응답을 돌려준다(`200`). 응답 예시는 위 조회 명세와 같다.

**오류**: 버전이 다르면 계좌를 포함해 아무 값도 바꾸지 않고 `409 SITE_SETTINGS_CHANGED`를 돌려준다. 최신 설정을 다시 읽고 수정한다. 입력 오류는 `400 INVALID_INPUT`과 칸별 `fieldErrors`를 돌려준다. 미로그인은 `401 UNAUTHORIZED`, 권한 없음 또는 CSRF 오류는 공통 규칙을 따른다.

**요구사항을 받은 뒤 확인할 항목**

- [가정] 대표·사업자등록번호·관광사업자 등록번호·주소·보증보험·입금 계좌는 비울 수 있다.
- [미확정] 인원 미달 취소 결정 기한(`min_pax_cancel_notice`)의 값 형식과, 유아 좌석 포함을 편집 가능하게 할 때의 좌석 수 재계산 방식을 관련 영역과 정한다.
- [미확정] 로고 파일 업로드 방식과 시티투어 주소의 편집 위치를 확인한다. 위 요청에는 로고의 저장된 URL만 들어간다. 회사 소개 글은 A-51에서 편집하며 저장 계약은 해당 명세에서 정한다(A-51은 이번에 만들지 않음 — #357).

### C-10, C-41 약관 — `GET /api/terms`

| 화면 | C-10 (예약 신청서의 약관 동의), C-41 (약관·방침 화면) |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 약관 종류마다 **지금 시행 중인 최신 판 하나씩**을 돌려준다. 시행 시각(`effectiveAt`)이 요청 시각 이하인 판을 고르며, 같은 종류에서 시행 시각이 같으면 `id`가 큰 판을 고른다([erd.md](../erd.md) 3.15 [가정]). 시행 중인 판이 없으면 빈 배열을 돌려준다. 약관은 관리자가 판(`version`)을 새로 등록하며(A-42), 옛 판은 지우지 않는다 — 예약마다 동의한 판의 `id`가 남는다(`TERMS_AGREEMENT`).
- 순서는 아래 표의 순서다.
- 이용약관과 국내·국외 여행약관은 공정거래위원회 표준약관 문구를 그대로 싣고 판을 표시한다 [확정] (#94). 다국어 화면에서도 약관은 한국어 원문을 표시한다.
- 소비자분쟁해결기준은 공정거래위원회 고시 문구를 그대로 싣고 판을 표시한다 [가정]. 개인정보처리방침 문구는 [미확정]이다. 가짜 데이터에는 "(예시 글)"로 시작하는 자리 채움 글을 쓴다.
- `contentHtml`은 [상품 API](product.md)의 `…Html`과 같은 규칙이다.
- 종류별 성질은 서버가 정해 보낸다. 관리자가 바꾸지 않는다. 예약의 마케팅 정보 수신 동의는 선택이다 [확정].
- 약관 관리(A-42)는 이번에 만들지 않는다(#357). 판은 DB에 넣은 것을 돌려주며, 지금은 개발용 예시 데이터에만 있다([mvp-scope.md](../mvp-scope.md) 0장). 예시 데이터 없이 만든 DB에는 [architecture.md](../architecture.md) 6.2의 등록 SQL로 넣는다 [제안]. 위 첫 줄의 「관리자가 새로 등록(A-42)」은 A-42를 만들 때의 기준이다.

| `termsType` | 이름 | `required` | `agreeAtBooking` | `appliesTo` | `listed` |
|---|---|---|---|---|---|
| `SERVICE` | 이용약관 | ✓ | ✓ | `ALL` | ✓ |
| `OVERSEAS_TRAVEL` | 국외여행 표준약관 | ✓ | ✓ | `OVERSEAS` | ✓ |
| `DOMESTIC_TRAVEL` | 국내여행 표준약관 | ✓ | ✓ | `DOMESTIC` | ✓ |
| `DISPUTE_RESOLUTION` | 소비자분쟁해결기준 | | | `ALL` | ✓ |
| `PRIVACY_POLICY` | 개인정보처리방침 | | | `ALL` | ✓ |
| `PRIVACY_CONSENT` | 개인정보 수집·이용 동의 | ✓ | ✓ | `ALL` | |
| `MARKETING` | 마케팅 정보 수신 동의 | | ✓ | `ALL` | |

**요청**: 없음

**응답 `data`**: `TermResponse[]` (개수가 정해진 목록 → 배열)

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

#### C-10 예약 약관 동의 기록(서버 내부)

- [예약 신청](reservation.md#c-10-예약-신청--post-apireservations)에서 예약을 먼저 저장하고, 같은 트랜잭션 안에서 `TermService.recordAgreements(long reservationId, RegionType regionType, List<Long> agreedTermIds)`를 호출한다. `reservationId`는 저장한 예약의 내부 ID, `regionType`은 예약 상품의 국내·국외 구분이다.
- 이용약관·개인정보 수집·이용 동의·상품 지역의 여행약관은 필수다. 선택한 마케팅 동의도 함께 저장한다. 목록에는 위 조회와 같은 기준의 최신 시행 판 중 해당 예약에서 동의를 받는 약관만 보낼 수 있다.
- 필수 동의가 빠졌거나, 시행 전·구버전·없는 약관 또는 해당 예약에서 동의를 받지 않는 약관이 포함되면 `400 INVALID_INPUT`의 `agreedTermIds` 칸 오류로 응답한다. 같은 판이 목록에 여러 번 있으면 한 행만 남긴다.
- 검증이 끝나면 `TERMS_AGREEMENT`에 약관 판 ID와 서버 동의 시각을 기록한다. 예약 트랜잭션이 실패하면 기록도 함께 롤백한다.

### C-30 공지 목록 — `GET /api/notices`

| 화면 | C-30 (목록) |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 보이는 공지(`visible`)만, **상단고정(`pinned`) 먼저, 그다음 최신 등록 순**으로 돌려준다. 등록 시각이 같으면 `id`가 큰 공지가 먼저다([ERD 3.17](../erd.md#317-notice-mvp)). 순서는 서버가 정하고 `sort`는 받지 않는다. 메인(C-01)의 `notices`도 같은 순서다([상품 API](product.md)).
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

**오류**: `sort`를 보내면 `400 INVALID_INPUT`이고 `fieldErrors`에 `sort`를 담는다. 공지가 없으면 `content`가 `[]`이고 화면이 "공지가 없습니다"를 보인다.

### C-30 공지 상세 — `GET /api/notices/{id}`

| 화면 | C-30 (상세) |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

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

### A-40 관리자 공지 목록 — `GET /api/admin/notices`

| 화면 | A-40 ([공지사항 관리](../ui/admin.md#a-40-공지사항-관리)) |
|---|---|
| 권한 | 관리자 세션 |
| 상태 | 서버 |

- 공개·숨김 공지를 모두 읽는다. 상단고정 먼저, 그다음 등록 시각과 ID의 내림차순으로 정렬한다. 화면에서 정렬이나 검색 조건(`sort`, `q`)을 보내지 않는다.
- [공통 목록 규칙](README.md#35-목록)에 따라 쪽을 나눈다. 공지가 없으면 `content`는 `[]`다.

**요청** (주소 뒤 값)

| 이름 | 형식 | 설명 |
|---|---|---|
| `page` | 정수 | 0부터. 기본 `0` |
| `size` | 정수 | 기본 `20`, 1~100 |

**응답 `data`**는 `PagedModel<AdminNoticeListItem>`이다.

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 관리자 상세·수정에서 사용한다 |
| `title` | 문자열 | 제목 |
| `pinned` | 참/거짓 | 상단고정 여부 |
| `visible` | 참/거짓 | 고객 노출 여부 |
| `createdAt` | 날짜+시각 | 등록 시각 |

`page`·`size`가 허용 범위를 벗어나거나 `sort`를 보내면 `400 INVALID_INPUT`으로 응답한다. 칸 이름은 `fieldErrors`에 담는다.

### A-40 관리자 공지 상세 — `GET /api/admin/notices/{id}`

| 화면 | A-40 (수정 양식의 기존 값) |
|---|---|
| 권한 | 관리자 세션 |
| 상태 | 서버 |

- 주소의 `id`로 공지를 읽으며, 숨긴 공지도 조회할 수 있다. 공지가 없으면 `404 NOTICE_NOT_FOUND`를 반환한다.
- 응답 `data`는 `AdminNoticeDetail`이며, `AdminNoticeListItem`의 칸에 본문 `contentHtml`(HTML)을 더한다.
- 저장된 공개 공지의 「사이트에서 보기」는 `/notices/{id}`를 새 탭에서 연다. 숨긴 공지는 고객 상세(C-30)에서 `404 NOTICE_NOT_FOUND`이므로 링크를 표시하지 않는다.

### A-40 관리자 공지 등록 — `POST /api/admin/notices`

| 화면 | A-40 (등록 저장) |
|---|---|
| 권한 | 관리자 세션, `X-XSRF-TOKEN` 헤더 |
| 상태 | 명세 [제안] |

**요청** (JSON, 네 칸 모두 필수)

| 칸 | 형식 | 입력 규칙 |
|---|---|---|
| `title` | 문자열 | 앞뒤 공백을 제거한 뒤 1~200자 |
| `contentHtml` | HTML | 공통 `HtmlSanitizer`로 정리해 저장한다. 정리한 뒤 표시할 글자가 없으면(예: `<p><br></p>`) 입력 오류다 |
| `pinned` | 참/거짓 | 상단고정 여부 |
| `visible` | 참/거짓 | 고객 노출 여부 |

- [가정] 등록 화면에서 `pinned`와 `visible`의 초기 선택값은 모두 `false`다. 서버에 저장할 값은 화면이 각각 명시한다.
- 서버가 등록·수정 시각(`createdAt`, `updatedAt`)과 세션의 관리자 ID(`createdBy`, `updatedBy`)를 기록한다.
- 성공하면 `200`과 저장한 공지의 `AdminNoticeDetail`을 반환한다. 필수값 누락·`null`·형식 오류나 제목·본문 검증 실패에는 `400 INVALID_INPUT`을 반환한다. 화면은 `fieldErrors`의 이유를 해당 입력칸 아래에 표시한다.

### A-40 관리자 공지 수정 — `PUT /api/admin/notices/{id}`

| 화면 | A-40 (수정 저장) |
|---|---|
| 권한 | 관리자 세션, `X-XSRF-TOKEN` 헤더 |
| 상태 | 명세 [제안] |

- 주소의 `id`에 해당하는 공지의 편집값 네 칸을 모두 보낸다. 요청·검증은 등록과 같다. 성공하면 `200`과 수정된 `AdminNoticeDetail`을 반환한다. 공지가 없으면 `404 NOTICE_NOT_FOUND`를 반환한다.
- 최초 등록 시각·관리자를 보존하고, 서버가 수정 시각·관리자를 기록한다.
- `visible`을 `false`로 저장하면 고객 목록(C-30)과 메인(C-01)에서 제외되며 고객 상세는 `404 NOTICE_NOT_FOUND`가 된다. `pinned`는 고객에게 노출되는 공지의 정렬에 적용된다.

### C-31 FAQ — `GET /api/faqs`

| 화면 | C-31 |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 보이는 FAQ(`visible`)만, 관리자가 정한 순서(`displayOrder`)대로 돌려준다. 개수가 정해진 목록이라 쪽을 나누지 않는다(배열).
- 분류(`category`)는 관리자가 FAQ마다 글로 적는다([erd.md](../erd.md) 3.18 FAQ). 화면은 **분류가 처음 나온 순서**대로 묶어 아코디언으로 보인다. 분류 목록을 따로 부르는 API는 없다.

**요청**: 없음

**응답 `data`**: `FaqResponse[]`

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
| 상태 | 서버 |

**하는 일·업무 규칙**
- 관리자가 A-51에 넣은 연혁을 `displayOrder` 오름차순으로 돌려준다(A-51은 이번에 만들지 않아(#357) 지금은 DB에 넣은 연혁). 같은 순서의 항목은 `id` 오름차순이다. [가정: 기본은 최근 것 먼저] 개수가 정해진 목록이라 쪽을 나누지 않는다(배열).
- 화면은 `year`가 처음 나온 순서대로 연도별로 묶고, 안에서는 받은 순서를 그대로 쓴다. 정렬은 화면이 다시 하지 않는다.
- `month`가 `null`이면 그 해의 일(월을 특정하지 않는 일)이다.
- 표는 COMPANY_HISTORY([erd.md](../erd.md) 3.19).

**요청**: 없음

**응답 `data`**: `CompanyHistoryResponse[]`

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
