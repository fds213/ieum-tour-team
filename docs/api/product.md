# 상품 API 명세 (상품 영역)

> 공통 규칙(주소·칸 이름·날짜·금액·목록·오류)은 [README.md](README.md)를 따른다. 화면 ID: [screens.md](../screens.md) · 상태 코드: [user-flow.md](../user-flow.md) 4.3 · 표: [erd.md](../erd.md) 3.1–3.6

| API | 화면 | 상태 |
|---|---|---|
| [`GET /api/main`](#c-01-메인--get-apimain) | C-01 | 명세 |
| [`GET /api/categories`](#c-50-카테고리-메뉴--get-apicategories) | C-50, C-01, C-02 | 서버 |
| [`GET /api/products`](#c-02-상품-목록검색--get-apiproducts) | C-02, C-03 | 서버 |
| [`GET /api/products/{id}`](#c-04-상품-상세--get-apiproductsid) | C-04 | 서버 |
| [`GET /api/products/{id}/departures`](#c-04-출발일--get-apiproductsiddepartures) | C-04 | 서버 |
| [`GET /api/admin/products`](#a-10-상품-목록--get-apiadminproducts) | A-10 | 서버 |
| [`GET /api/admin/products/{id}`](#a-11-상품-편집-조회--get-apiadminproductsid) | A-11, A-12 | 가짜 데이터 |
| [`POST /api/admin/products`](#a-11-상품-등록--post-apiadminproducts) | A-11 | 가짜 데이터 |
| [`PUT /api/admin/products/{id}`](#a-11-상품-수정--put-apiadminproductsid) | A-11 | 가짜 데이터 |
| [`PUT /api/admin/products/{id}/detail`](#a-12-상품-상세내용-수정--put-apiadminproductsiddetail) | A-12 | 명세 |
| [`GET /api/admin/categories`](#a-10-a-16-카테고리--get-apiadmincategories) | A-10, A-16 | 서버 |

관리자 API는 관리자 화면을 만들 때마다 3장에 더한다. A-10의 노출순서는 상품 수정(A-11)에서 조정한다. 판매상태 전이와 복사 방식은 [미확정].

## 1. 이 영역의 공통 규칙

고객 API는 모두 이 규칙으로 무엇을 보여 줄지 정한다. "오늘"은 한국 날짜다.

| 말 | 뜻 |
|---|---|
| 보이는 상품 | `status`가 `ON_SALE`이고 `visible`이 참인 상품. 그 밖의 상품은 목록에 나오지 않고, 상세를 부르면 `404`다 |
| 보이는 출발건 | 보이는 상품의 출발건 중 `status`가 `OPEN`·`GUARANTEED`·`CLOSED`이고 출발일이 오늘 이후(오늘 포함)인 것. `READY`·`CANCELLED`·`DEPARTED`는 보내지 않는다 [가정: 행사취소된 출발건은 고객에게 알리지 않는다] |
| 예약할 수 있는 출발건 | 보이는 출발건 중 `status`가 `OPEN`·`GUARANTEED`이고, 남은 자리가 1 이상이고, 마감일시(`bookingDeadline`)가 지나지 않은 것. 마감일시가 비어 있으면 출발일 전날까지(한국 날짜 — 출발일 0시 전) [가정] |
| 남은 자리 | `maxPax − reservedPax`. 0보다 작으면 0. `reservedPax`를 세는 기준은 [erd.md](../erd.md) 5.2 [가정 P8] |
| 최저가 | 예약할 수 있는 출발건들의 성인(`ADULT`) 1인 가격 중 가장 낮은 값. 그런 출발건이 없으면 `null` |

- 출발건마다 가격이 다르다. 성수기·비수기는 기간을 나눠 출발건을 등록하므로 출발건 가격이 곧 그 날의 가격이다(A-22).
- `…Html` 칸은 관리자가 리치텍스트 편집기로 쓴 HTML이다. 서버가 저장할 때 허용한 태그만 남기고(`<script>`·`on…` 속성 제거), 고객 화면은 받은 그대로 그린다. [미확정: 거르는 방법은 A-12를 만들 때 정한다]

## 2. 고객 화면 명세

### C-01 메인 — `GET /api/main`

| 화면 | C-01 |
|---|---|
| 권한 | 누구나 |
| 상태 | 명세 |

**하는 일·업무 규칙**
- 메인 화면의 상품·출발건·공지 묶음을 한 번에 돌려준다.
- 대표 상품(`featuredProducts`): 보이는 상품을 노출순서(`display_order`) 오름차순으로 8개까지. 같으면 최근 등록 먼저. [가정: 대표 상품을 관리자가 따로 골라야 하면 `featured` 칸을 더한다([erd.md](../erd.md) 3.2)]
- 곧 출발하는 여행(`upcomingDepartures`): 예약할 수 있는 출발건 중 출발일이 오늘부터 30일 안(오늘 ~ 오늘+30일, 양 끝 포함)인 것을 출발일·시작 시각 순으로 8개까지. 한 상품에서는 가장 이른 출발건 하나만 넣는다. 출발확정(`GUARANTEED`)인 출발건은 화면이 "출발확정" 배지를 붙인다. [가정: 30일]
- 공지(`notices`): 보이는 공지를 상단고정 먼저, 그다음 최신 등록 순으로 5개까지.
- 카테고리 바로가기와 상담 연락처는 머리글이 부르는 [`GET /api/categories`](#c-50-카테고리-메뉴--get-apicategories)·[`GET /api/site-settings`](content.md#c-50-c-51-사이트-설정--get-apisite-settings) 값을 같이 쓴다. 이 API에는 넣지 않는다.

**요청**: 없음

**응답 `data`**: `MainResponse`

| 칸 | 형식 | 설명 |
|---|---|---|
| `featuredProducts` | 목록 | `ProductListItem` — [상품 목록](#c-02-상품-목록검색--get-apiproducts)의 한 줄과 같은 모양 |
| `upcomingDepartures` | 목록 | `UpcomingDeparture` |
| `upcomingDepartures[].departureId` | 정수 | 출발건 `id` |
| `upcomingDepartures[].productId` | 정수 | |
| `upcomingDepartures[].productName` | 문자열 | |
| `upcomingDepartures[].thumbnailUrl` | URL? | 상품 대표 이미지 |
| `upcomingDepartures[].nights` | 정수 | 박. 당일이면 `0` |
| `upcomingDepartures[].days` | 정수 | 일 |
| `upcomingDepartures[].departureDate` | 날짜 | |
| `upcomingDepartures[].startTime` | 시각? | 체험 상품의 회차 시작 시각 |
| `upcomingDepartures[].status` | 코드(`OPEN`·`GUARANTEED`) | |
| `upcomingDepartures[].remainingPax` | 정수 | 남은 자리 |
| `upcomingDepartures[].adultPrice` | 금액 | 그 출발건의 성인 1인 가격 |
| `notices` | 목록 | `MainNotice` |
| `notices[].id` | 정수 | 공지 상세(C-30) 주소에 쓴다 |
| `notices[].title` | 문자열 | |
| `notices[].pinned` | 참/거짓 | 상단고정 |
| `notices[].createdAt` | 날짜+시각 | 등록 시각 |

```json
{
  "featuredProducts": [
    {
      "id": 3,
      "productCode": "JJ-001",
      "name": "제주 동쪽 오름과 우도 3일",
      "summary": "다랑쉬오름 일출, 우도 자전거, 성산 해녀의 집까지",
      "thumbnailUrl": "https://cdn.example.com/products/3/thumb.jpg",
      "regionType": "DOMESTIC",
      "countryRegion": "제주 동부",
      "nights": 2,
      "days": 3,
      "minPrice": 489000,
      "nextDepartureDate": "2026-12-04",
      "guaranteed": true
    }
  ],
  "upcomingDepartures": [
    {
      "departureId": 301,
      "productId": 3,
      "productName": "제주 동쪽 오름과 우도 3일",
      "thumbnailUrl": "https://cdn.example.com/products/3/thumb.jpg",
      "nights": 2,
      "days": 3,
      "departureDate": "2026-12-04",
      "startTime": null,
      "status": "GUARANTEED",
      "remainingPax": 6,
      "adultPrice": 489000
    }
  ],
  "notices": [
    {
      "id": 12,
      "title": "연말연시 상담 시간 안내",
      "pinned": true,
      "createdAt": "2026-11-20T10:00:00+09:00"
    }
  ]
}
```

**오류**: 없음

### C-50 카테고리 메뉴 — `GET /api/categories`

| 화면 | C-50 (머리글 메뉴), C-01 (카테고리 바로가기), C-02 (카테고리 고르기) |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 보이는(`visible`) 카테고리를 2단계 나무 모양으로 돌려준다. 같은 단계는 노출순서(`display_order`) 오름차순.
- 상위 카테고리가 숨김이면 그 하위 카테고리도 보내지 않는다.
- 상품이 없는 카테고리도 보낸다. 상품을 올릴 자리를 먼저 마련한다. [미확정: 국내 지역 목록]
- 시티투어 메뉴는 카테고리가 아니다. 머리글이 사이트 설정의 `cityTourUrl`로 바깥 사이트를 연다.

**요청**: 없음

**응답 `data`**: `CategoryResponse[]` (개수가 정해진 목록 → 배열)

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 상품 목록의 `categoryId` 조건에 쓴다 |
| `name` | 문자열 | |
| `children` | 목록 | 하위 카테고리. 모양은 같고, 하위 카테고리의 `children`은 언제나 `[]` |

```json
[
  {
    "id": 1,
    "name": "국내여행",
    "children": [
      { "id": 11, "name": "화성", "children": [] },
      { "id": 12, "name": "제주", "children": [] }
    ]
  },
  { "id": 3, "name": "체험", "children": [] }
]
```

**오류**: 없음

### C-02 상품 목록·검색 — `GET /api/products`

| 화면 | C-02 (카테고리 목록), C-03 (검색 결과 — 같은 화면) |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 보이는 상품을 조건에 맞춰 쪽을 나눠 돌려준다. 조건을 여러 개 보내면 모두 맞는 상품만.
- 지역 필터는 하위 카테고리로 한다(국내여행 › 제주). 카테고리가 지역 역할을 한다. [가정]
- `month`·`departureStatus`를 보내면 `minPrice`·`nextDepartureDate`·`guaranteed`도 **그 조건에 맞는 출발건으로** 계산한다. 예: `month=2027-01`이면 카드의 최저가와 출발일이 1월 출발건 기준이다.
- `month`·`departureStatus`를 보내지 않으면 예약할 수 있는 출발건이 하나도 없는 상품도 목록에 나온다. 화면은 "출발일 준비 중"으로 보인다. 두 조건 중 하나라도 보내면 그 조건에 맞는 출발건이 있는 상품만 나온다.

**요청** (주소 뒤 값)

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `categoryId` | 정수 | | 이 카테고리와 그 하위 카테고리의 상품 |
| `q` | 문자열 | | 상품명·지역(`countryRegion`)·상품코드에 이 글자가 들어간 상품. 대소문자를 가리지 않는다. 앞뒤 빈칸은 지우고, 지운 뒤 비면 조건 없음 |
| `daysFrom`, `daysTo` | 정수 | | 여행 일수(`days`) 범위. 양 끝 포함 |
| `month` | 달 | | 이 달에 예약할 수 있는 출발건이 있는 상품 |
| `departureStatus` | 코드(`GUARANTEED`) | | `GUARANTEED`이면 출발확정이면서 예약할 수 있는 출발건이 있는 상품 |
| `page`, `size` | 정수 | | [README.md](README.md) 3.5. 기본 `0`, `20` |
| `sort` | 문자열 | | 아래 표. 보내지 않으면 추천순 |

| `sort` | 순서 |
|---|---|
| (보내지 않음) | 추천순: 노출순서 오름차순, 같으면 최근 등록 먼저 |
| `minPrice,asc` / `minPrice,desc` | 최저가. 최저가가 `null`인 상품은 맨 뒤 |
| `nextDepartureDate,asc` | 가장 가까운 출발일. `null`인 상품은 맨 뒤 |

- 값이 같으면 추천순(노출순서 → 최근 등록 → `id`)으로 잇는다. 둘째 기준이 없으면 쪽을 넘길 때 같은 상품이 두 번 나오거나 빠질 수 있다.
- 위 표에 없는 `sort`는 `400`이다.

**응답 `data`**: `PagedModel<ProductListItem>`

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | |
| `productCode` | 문자열 | 상품코드 |
| `name` | 문자열 | |
| `summary` | 문자열? | 한 줄 소개 |
| `thumbnailUrl` | URL? | 대표 이미지(`THUMBNAIL`)의 첫 장. 없으면 `null` — 화면이 빈 그림을 보인다 |
| `regionType` | 코드(`DOMESTIC`·`OVERSEAS`) | 국내·해외. 둘 다 판다([requirements.md](../requirements.md) 7장 P1) |
| `countryRegion` | 문자열? | 지역(자유 글) |
| `nights` | 정수 | 박. 당일이면 `0` |
| `days` | 정수 | 일 |
| `minPrice` | 금액? | 최저가(1장) |
| `nextDepartureDate` | 날짜? | 예약할 수 있는 출발건 중 가장 이른 출발일 |
| `guaranteed` | 참/거짓 | 출발확정이면서 예약할 수 있는 출발건이 하나라도 있다 |

```json
{
  "content": [
    {
      "id": 3,
      "productCode": "JJ-001",
      "name": "제주 동쪽 오름과 우도 3일",
      "summary": "다랑쉬오름 일출, 우도 자전거, 성산 해녀의 집까지",
      "thumbnailUrl": "https://cdn.example.com/products/3/thumb.jpg",
      "regionType": "DOMESTIC",
      "countryRegion": "제주 동부",
      "nights": 2,
      "days": 3,
      "minPrice": 489000,
      "nextDepartureDate": "2026-12-04",
      "guaranteed": true
    }
  ],
  "page": { "size": 20, "number": 0, "totalElements": 1, "totalPages": 1 }
}
```

**오류**: 화면이 따로 처리하는 것 없음. 틀린 조건(`400`)은 화면이 만들지 않는다.

### C-04 상품 상세 — `GET /api/products/{id}`

| 화면 | C-04 |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 보이는 상품 하나의 내용·이미지·일정과 예약금 규칙을 돌려준다. 출발건은 달마다 [`GET /api/products/{id}/departures`](#c-04-출발일--get-apiproductsiddepartures)로 따로 부른다.
- 화면의 탭: 상품정보(`highlightsHtml`·`detailHtml`) / 일정(`itineraries`) / 포함·불포함 / 유의사항 / 취소규정. 후기 탭은 P2.
- **예약금**은 상품마다 정액 또는 비율이다 [가정]. 표의 칸은 [erd.md](../erd.md) 3.2.
  - `FIXED`: 1인 예약금 `depositAmount`. 한 사람의 예약금은 그 사람의 가격을 넘지 않는다(유아 가격이 예약금보다 싸면 유아 가격).
  - `RATE`: 총액의 `depositRate`%. 원 단위 아래는 버린다.
  - 화면의 "예상 금액"은 이 규칙으로 계산한 값이다. 실제 금액은 예약 신청(C-10) 때 서버가 다시 계산한다. 전액·예약금 중 무엇으로 낼지는 C-10에서 고른다.

**요청**

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `id` (주소) | 정수 | ✓ | 상품 `id` |

**응답 `data`**: `ProductDetail`

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | |
| `productCode` | 문자열 | |
| `name` | 문자열 | |
| `summary` | 문자열? | 한 줄 소개 |
| `categoryId` | 정수 | 화면이 카테고리 나무에서 경로(국내여행 › 제주)를 찾는다 |
| `regionType` | 코드(`DOMESTIC`·`OVERSEAS`) | |
| `countryRegion` | 문자열? | |
| `nights` | 정수 | |
| `days` | 정수 | |
| `minPrice` | 금액? | 최저가(1장, 조건 없음) |
| `depositType` | 코드(`FIXED`·`RATE`) | 예약금 방식 |
| `depositAmount` | 금액? | `FIXED`일 때 1인 예약금. `RATE`이면 `null` |
| `depositRate` | 정수? | `RATE`일 때 총액의 몇 %. `FIXED`이면 `null` |
| `balanceDueDays` | 정수 | 잔금은 출발 며칠 전까지 [가정 PAY4] |
| `highlightsHtml` | HTML? | 핵심 포인트 |
| `detailHtml` | HTML? | 상품 소개 |
| `includedHtml` | HTML? | 포함 |
| `excludedHtml` | HTML? | 불포함 |
| `noticeHtml` | HTML? | 유의사항(준비물·미팅 장소·쇼핑·선택관광) |
| `cancelPolicyHtml` | HTML? | 취소·환불 규정 |
| `images` | 목록 | `ProductImageResponse`. `THUMBNAIL` 먼저, 그다음 `GALLERY`, 각각 노출순서대로 |
| `images[].imageType` | 코드(`THUMBNAIL`·`GALLERY`) | |
| `images[].fileUrl` | URL | |
| `images[].altText` | 문자열? | 그림 설명. 없으면 화면이 상품명을 쓴다 |
| `itineraries` | 목록 | `ProductItineraryResponse`. `dayNo` 순 |
| `itineraries[].dayNo` | 정수 | 1, 2, 3 … |
| `itineraries[].title` | 문자열 | "인천 → 오사카" |
| `itineraries[].contentHtml` | HTML? | 그날 일정 |
| `itineraries[].hotel` | 문자열? | 숙소 |
| `itineraries[].mealBreakfast` | 문자열? | 아침 (포함·불포함·현지식 같은 글) |
| `itineraries[].mealLunch` | 문자열? | 점심 |
| `itineraries[].mealDinner` | 문자열? | 저녁 |
| `departureMonths` | 목록(달) | 예약할 수 있는 출발건이 있는 달, 이른 순. 출발일 달력이 처음 열 달과 달 이동에 쓴다 |

```json
{
  "id": 3,
  "productCode": "JJ-001",
  "name": "제주 동쪽 오름과 우도 3일",
  "summary": "다랑쉬오름 일출, 우도 자전거, 성산 해녀의 집까지",
  "categoryId": 12,
  "regionType": "DOMESTIC",
  "countryRegion": "제주 동부",
  "nights": 2,
  "days": 3,
  "minPrice": 489000,
  "depositType": "FIXED",
  "depositAmount": 100000,
  "depositRate": null,
  "balanceDueDays": 14,
  "highlightsHtml": "<ul><li>다랑쉬오름 일출</li><li>우도 자전거 한 바퀴</li></ul>",
  "detailHtml": "<p>제주 동쪽의 오름과 바다를 천천히 걷는 3일입니다.</p>",
  "includedHtml": "<ul><li>왕복 항공</li><li>숙박 2박</li></ul>",
  "excludedHtml": "<ul><li>개인 경비</li></ul>",
  "noticeHtml": "<p>편한 신발을 준비해 주세요.</p>",
  "cancelPolicyHtml": "<p>국내여행 표준약관에 따릅니다.</p>",
  "images": [
    { "imageType": "THUMBNAIL", "fileUrl": "https://cdn.example.com/products/3/thumb.jpg", "altText": "다랑쉬오름 능선" },
    { "imageType": "GALLERY", "fileUrl": "https://cdn.example.com/products/3/1.jpg", "altText": "우도 해안도로" }
  ],
  "itineraries": [
    {
      "dayNo": 1,
      "title": "김포 → 제주, 성산",
      "contentHtml": "<p>제주 도착 후 성산일출봉에 오릅니다.</p>",
      "hotel": "성산 바다호텔 또는 동급",
      "mealBreakfast": "불포함",
      "mealLunch": "현지식",
      "mealDinner": "흑돼지 구이"
    }
  ],
  "departureMonths": ["2026-12", "2027-01", "2027-02"]
}
```

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 404 | `PRODUCT_NOT_FOUND` | 없거나 보이지 않는 상품(판매중지·숨김) · "판매가 끝났거나 없는 상품" 화면을 보인다 |

### C-04 출발일 — `GET /api/products/{id}/departures`

| 화면 | C-04 (출발일 달력·출발건 목록·인원 선택·예상 금액) |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 한 상품의 한 달 치 **보이는 출발건**을 출발일·시작 시각 순으로 돌려준다.
- 서버가 `remainingPax`·`bookable`을 계산해 보낸다. 화면은 다시 계산하지 않는다.
- **달력**: 날짜마다 그날 예약할 수 있는 출발건의 성인 가격 중 가장 낮은 값을 보인다. 출발건은 있지만 모두 예약할 수 없으면 "마감". 처음 여는 달은 상세의 `departureMonths` 첫 달이고, 비어 있으면 이번 달에 "예정된 출발일이 없습니다".
- **출발건 목록**: 날짜를 고르면 그날의 출발건을, 고르지 않으면 그 달 전체를 보인다. 줄마다 출발·귀국일, 시작 시각, 항공, 출발지, 남은 자리, 상태 배지(모객중·출발확정·마감)와 성인 가격.
- **인원 선택**: 출발건을 고르면 연령별 인원을 고른다. `prices`에 있는 연령만 고를 수 있다. 성인 1명 이상 [가정], 합계는 `remainingPax` 이하. 유아도 자리를 차지하는지는 사이트 설정(A-49 `infant_occupies_seat`)이고 기본은 차지한다 [가정: [erd.md](../erd.md) 5.2].
- **예상 금액**: 총액 = 연령별 1인 가격 × 인원의 합. 예약금은 [상세](#c-04-상품-상세--get-apiproductsid)의 예약금 규칙.
- **예약하기**: 고른 출발건 `id`와 인원을 예약 신청서(C-10)로 넘긴다. 주소는 `/reservations/new?departureId=&adult=&child=&infant=`다. 신청서는 출발건을 [`GET /api/departures/{id}`](reservation.md#c-10-신청서용-출발건--get-apideparturesid)로 불러온다.

**요청**

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `id` (주소) | 정수 | ✓ | 상품 `id` |
| `month` | 달 | ✓ | 출발일이 이 달인 출발건 |

**응답 `data`**: `ProductDeparture[]` (개수가 정해진 목록 → 배열)

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 출발건 `id`. 예약 신청에 넘긴다 |
| `departureDate` | 날짜 | |
| `returnDate` | 날짜 | 당일 상품이면 출발일과 같다 |
| `startTime` | 시각? | 체험 상품의 회차 시작 시각 [가정] |
| `departurePlace` | 문자열? | 출발지 [미확정: erd 3.5] |
| `flightInfo` | 문자열? | 항공편(자유 글) |
| `status` | 코드(`OPEN`·`GUARANTEED`·`CLOSED`) | 모객중·출발확정·예약마감 |
| `remainingPax` | 정수 | 남은 자리 |
| `bookable` | 참/거짓 | 예약할 수 있는 출발건인지(1장) |
| `bookingDeadline` | 날짜+시각? | 예약 마감 일시 |
| `prices` | 목록 | `DeparturePriceResponse`. `ADULT`·`CHILD`·`INFANT` 순. `ADULT`는 언제나 있다(출발일 등록 A-21에서 성인 가격은 필수). 연령 구분이 없으면 `ADULT` 하나 |
| `prices[].ageType` | 코드(`ADULT`·`CHILD`·`INFANT`) | 성인·아동·유아 |
| `prices[].price` | 금액 | 1인 가격 |
| `prices[].ageRuleText` | 문자열? | "만 12세 이상" 같은 기준 글 |

```json
[
  {
    "id": 301,
    "departureDate": "2026-12-04",
    "returnDate": "2026-12-06",
    "startTime": null,
    "departurePlace": "김포",
    "flightInfo": "가는 편 07:30 김포 출발 · 오는 편 19:40 제주 출발",
    "status": "GUARANTEED",
    "remainingPax": 6,
    "bookable": true,
    "bookingDeadline": "2026-11-30T18:00:00+09:00",
    "prices": [
      { "ageType": "ADULT", "price": 489000, "ageRuleText": "만 12세 이상" },
      { "ageType": "CHILD", "price": 449000, "ageRuleText": "만 2세 이상 12세 미만" },
      { "ageType": "INFANT", "price": 50000, "ageRuleText": "만 2세 미만" }
    ]
  }
]
```

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 404 | `PRODUCT_NOT_FOUND` | 상세와 같다 |

## 3. 관리자 화면 명세

관리자 API는 판매상태·노출과 상관없이 모든 상품·카테고리를 다룬다. 권한은 관리자다. 로그인하지 않으면 `401`, 관리자가 아니면 `403`이다([README.md](README.md) 3.3).

### A-10 상품 목록 — `GET /api/admin/products`

| 화면 | A-10 |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 모든 상품(준비중·판매중지·보관·숨김 포함)을 조건에 맞춰 쪽을 나눠 돌려준다.
- `minPrice`·`nextDepartureDate`는 1장의 "예약할 수 있는 출발건"으로 계산하되, **상품의 판매상태·노출은 따지지 않는다**(출발건의 상태·남은 자리·마감일시·출발일만 본다). 판매중으로 바꾸기 전에 출발건이 준비됐는지 볼 수 있게 한다.
- 화면의 표: 상품코드, 상품명, 카테고리, 유형, 국내·해외, 박·일, 판매상태, 노출, 노출순서, 최저가, 다음 출발일, 수정 시각.
- 노출순서는 [상품 수정(A-11)](#a-11-상품-수정--put-apiadminproductsid)에서 조정한다. 판매상태 전이와 복사 방식은 [미확정].

**요청** (주소 뒤 값)

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `q` | 문자열 | | 상품명·상품코드에 이 글자가 들어간 상품. 대소문자를 가리지 않는다. 앞뒤 빈칸은 지우고, 지운 뒤 비면 조건 없음 |
| `categoryId` | 정수 | | 이 카테고리와 그 하위 카테고리의 상품(숨긴 카테고리도) |
| `status` | 코드(`DRAFT`·`ON_SALE`·`STOPPED`·`ARCHIVED`) | | 여럿이면 같은 이름을 여러 번. 그중 하나인 상품 |
| `visible` | 참/거짓 | | 노출 여부 |
| `page`, `size` | 정수 | | [README.md](README.md) 3.5. 기본 `0`, `20` |
| `sort` | 문자열 | | `displayOrder`·`productCode`·`name`·`updatedAt`에 `,asc` 또는 `,desc`. 보내지 않으면 `displayOrder,asc` |

- 값이 같으면 `id` 내림차순(최근 등록 먼저)으로 잇는다. 위에 없는 칸으로 정렬하면 `400`이다.

**응답 `data`**: `PagedModel<AdminProductListItem>`

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | |
| `productCode` | 문자열 | |
| `name` | 문자열 | |
| `categoryId` | 정수 | |
| `categoryPath` | 문자열 | 상위 › 하위 이름(`국내여행 › 제주`). 상위 카테고리면 그 이름 하나 |
| `productType` | 코드(`PACKAGE`·`FREE`·`ACTIVITY`) | 패키지·자유여행·체험 |
| `regionType` | 코드(`DOMESTIC`·`OVERSEAS`) | |
| `nights` | 정수 | |
| `days` | 정수 | |
| `status` | 코드(`DRAFT`·`ON_SALE`·`STOPPED`·`ARCHIVED`) | 준비중·판매중·판매중지·보관 |
| `visible` | 참/거짓 | |
| `displayOrder` | 정수 | 추천순(오름차순) |
| `minPrice` | 금액? | 위 규칙의 최저가. 없으면 `null` |
| `nextDepartureDate` | 날짜? | 위 규칙의 가장 이른 출발일. 없으면 `null` |
| `updatedAt` | 날짜+시각 | 마지막으로 고친 시각 |

```json
{
  "content": [
    {
      "id": 3,
      "productCode": "JJ-001",
      "name": "제주 동쪽 오름과 우도 3일",
      "categoryId": 12,
      "categoryPath": "국내여행 › 제주",
      "productType": "PACKAGE",
      "regionType": "DOMESTIC",
      "nights": 2,
      "days": 3,
      "status": "ON_SALE",
      "visible": true,
      "displayOrder": 1,
      "minPrice": 489000,
      "nextDepartureDate": "2026-12-04",
      "updatedAt": "2026-11-24T10:00:00+09:00"
    }
  ],
  "page": { "size": 20, "number": 0, "totalElements": 1, "totalPages": 1 }
}
```

**오류**: 화면이 따로 처리하는 것 없음. 틀린 조건(`400`)은 화면이 만들지 않는다.

### A-11 상품 편집 조회 — `GET /api/admin/products/{id}`

| 항목 | 값 |
|---|---|
| 화면 | A-11 기본정보, A-12 상세내용 |
| 권한 | 관리자 |
| 상태 | 가짜 데이터 |

**하는 일·업무 규칙**

- 등록한 상품의 수정 화면을 열 때 기본정보와 상세내용의 기존 값을 한 번에 읽는다. 모든 판매상태와 노출 여부의 상품을 읽을 수 있다.

**요청**

- 주소: `id` (양의 정수, 필수).

**응답 `data`**: `AdminProductEditResponse` (성공 `200`)

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 상품 번호. 두 탭의 저장 주소에 쓴다. |
| 기본정보 18칸 | [A-11 등록 요청](#a-11-상품-등록--post-apiadminproducts)과 같은 칸 이름·형식 | `displayOrder`도 응답에 포함한다. `status`는 `DRAFT`·`ON_SALE`·`STOPPED`·`ARCHIVED` 중 하나다. |
| 상세내용 6칸 | [A-12 수정 요청](#a-12-상품-상세내용-수정--put-apiadminproductsiddetail)과 같은 칸 이름·형식 | 저장된 HTML을 돌려준다. |

응답의 각 칸은 한 객체에 담는다. 값이 비어 있는 칸은 `null`을 돌려준다.

```json
{
  "id": 11,
  "productCode": "JJ-NEW-001",
  "name": "제주 오름 3일",
  "summary": "제주 동쪽 오름을 걷는 2박 3일 여행",
  "categoryId": 12,
  "productType": "PACKAGE",
  "regionType": "DOMESTIC",
  "countryRegion": "제주 동부",
  "nights": 2,
  "days": 3,
  "defaultMinPax": 6,
  "defaultMaxPax": 20,
  "depositType": "FIXED",
  "depositAmount": 100000,
  "depositRate": null,
  "balanceDueDays": 14,
  "status": "DRAFT",
  "visible": false,
  "displayOrder": 10,
  "highlightsHtml": "<p>제주 동쪽의 오름을 걷습니다.</p>",
  "detailHtml": "<p>제주 오름과 우도를 둘러보는 2박 3일 여행입니다.</p>",
  "includedHtml": null,
  "excludedHtml": null,
  "noticeHtml": null,
  "cancelPolicyHtml": null
}
```

**오류와 화면 처리**

- `404 PRODUCT_NOT_FOUND`면 상품이 없다는 안내를 표시하고 상품 목록으로 돌아갈 수 있게 한다.

### A-11 상품 등록 — `POST /api/admin/products`

| 항목 | 값 |
|---|---|
| 화면 | A-11 기본정보 |
| 권한 | 관리자 |
| 상태 | 가짜 데이터 |

**하는 일·업무 규칙**

- 카테고리는 [관리자 카테고리 조회](#a-10-a-16-카테고리--get-apiadmincategories)로 고른다. 저장할 때 카테고리 존재 여부를 검사한다.
- 상품 기본정보를 먼저 저장하고 새 상품 번호를 돌려준다. 화면은 이 번호로 이미지(A-13)·일정(A-14) 탭을 연다. 고객 상세(C-04)는 판매중·노출 상품에서 열 수 있다.
- 상품이 `ON_SALE`이고 `visible`이 참이면 고객에게 보인다. 출발건은 A-21에서 등록한다. 예약할 수 있는 출발건이 없는 상품은 출발월·출발확정 필터를 쓰지 않은 목록에서 「출발일 준비 중」으로 표시된다.
- 상품 번호는 DB가 발급한다. 작성자·수정자 번호는 로그인한 관리자에서 가져오고, 기록 시각은 서버가 정한다. 관리자 번호를 가져오는 방식은 관리자 계정 작업과 맞춘다.

**요청 본문**: `ProductBasicInfoRequest` (JSON)

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `productCode` | 문자열 | ✓ | 최대 30자, 다른 상품과 중복할 수 없다. [미확정] 입력 방식(수동·자동 발급)과 대소문자 처리 기준. |
| `name` | 문자열 | ✓ | 최대 200자. 이름과 코드는 빈칸만 입력할 수 없다. |
| `summary` | 문자열? | | 한 줄 소개, 최대 300자. |
| `categoryId` | 정수 | ✓ | 존재하는 카테고리 번호. 상위·숨긴 카테고리 선택 규칙은 [미확정]. |
| `productType` | 코드(`PACKAGE`·`FREE`·`ACTIVITY`) | ✓ | 패키지·자유여행·체험. |
| `regionType` | 코드(`DOMESTIC`·`OVERSEAS`) | ✓ | 국내·해외. |
| `countryRegion` | 문자열? | | 지역 설명, 최대 100자. |
| `nights`, `days` | 정수 | ✓ | 숙박은 0 이상, 기간은 1 이상. 예: 당일은 0박 1일. |
| `defaultMinPax`, `defaultMaxPax` | 정수 | ✓ | 출발건의 기본 인원. `1 ≤ defaultMinPax ≤ defaultMaxPax`. |
| `depositType` | 코드(`FIXED`·`RATE`) | ✓ | 정액·비율. 상품별 설정은 [가정 PAY3]. |
| `depositAmount` | 금액? | 정액일 때 | 1인 예약금, 원 단위 0 이상. 비율이면 `null`. |
| `depositRate` | 정수? | 비율일 때 | 1~100(%). 정액이면 `null`. |
| `balanceDueDays` | 정수 | ✓ | 출발 며칠 전까지 잔금을 받는지, 0 이상. 상품별 설정은 [가정 PAY4]. |
| `status` | 코드(`DRAFT`·`ON_SALE`) | ✓ | 준비중·판매중. 최초 등록에서 선택할 상태는 [미확정]. |
| `visible` | 참/거짓 | ✓ | 노출 여부. |
| `displayOrder` | 정수 | | 추천 목록에서의 순서. 등록 요청에서 생략하면 서버가 `0`으로 채운다. |

- 기본 최소·최대 인원은 A-11에서 받는다. 출발건(A-21)을 처음 만들 때 이 값을 기본으로 채우며, 출발건마다 인원을 수정할 수 있다. 출발지(`departurePlace`)는 A-21에서 받는다.
- 쓰기 요청의 CSRF 헤더와 공통 응답은 [공통 규칙](README.md) 3.2~3.3을 따른다.

예시 요청(개발용 카테고리 `12`, 제주):

```json
{
  "productCode": "JJ-NEW-001",
  "name": "제주 오름 3일",
  "summary": "제주 동쪽 오름을 걷는 2박 3일 여행",
  "categoryId": 12,
  "productType": "PACKAGE",
  "regionType": "DOMESTIC",
  "countryRegion": "제주 동부",
  "nights": 2,
  "days": 3,
  "defaultMinPax": 6,
  "defaultMaxPax": 20,
  "depositType": "FIXED",
  "depositAmount": 100000,
  "depositRate": null,
  "balanceDueDays": 14,
  "status": "ON_SALE",
  "visible": true,
  "displayOrder": 10
}
```

**응답 `data`**: `AdminProductSaveResponse` (성공 `200`)

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | DB가 발급한 상품 번호. 다음 편집 탭과 판매중·노출 상품의 고객 상세 주소에 쓴다. |
| `productCode` | 문자열 | 저장된 상품코드. |
| `name` | 문자열 | 저장된 상품명. |
| `status` | 코드(`DRAFT`·`ON_SALE`·`STOPPED`·`ARCHIVED`) | 저장된 판매상태. |
| `visible` | 참/거짓 | 저장된 노출 여부. |

```json
{
  "id": 11,
  "productCode": "JJ-NEW-001",
  "name": "제주 오름 3일",
  "status": "ON_SALE",
  "visible": true
}
```

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 필수값·형식·범위, 카테고리 참조, 인원·예약금 조합 오류. `fieldErrors`를 입력칸 아래에 표시한다. |
| 409 | `PRODUCT_CODE_DUPLICATE` [미확정] | 기존 상품과 코드가 겹친다. 코드 입력칸을 표시하고 다른 코드를 입력할 수 있게 한다. |

- 관리자 인증·권한 오류는 [공통 규칙](README.md) 3.3을 따른다.
- 같은 상품코드를 동시에 저장해도 DB의 유일성 제약으로 한 건만 저장된다. 상품코드 유일성 제약에 걸린 요청은 `409`로 응답한다.

**서버 구현 시 확인**

- 입력한 카테고리가 없거나 인원·예약금 조합이 틀리면, 관련 입력칸에 `fieldErrors`를 붙여 `400`으로 응답한다. 인원·예약금 조합은 요청값 검증에 포함하는 방안을 검토한다. 카테고리 존재 검사처럼 서비스에서 발생한 입력 오류에 칸 이름을 붙이는 방법은 서버 공통 담당과 합의한다 [미확정].
- 등록·수정 시 DB에 즉시 반영해 제약 위반을 확인하는 방법(`saveAndFlush`)을 검토한다. `DataIntegrityViolationException` 중 상품코드 유일성 제약 위반만 중복 오류(`409`)로 처리한다.

### A-11 상품 수정 — `PUT /api/admin/products/{id}`

| 항목 | 값 |
|---|---|
| 화면 | A-11 기본정보 |
| 권한 | 관리자 |
| 상태 | 가짜 데이터 |

**하는 일·업무 규칙**

- 주소의 상품 번호로 수정할 상품을 찾는다. 고객에게 숨긴 상품도 관리자가 수정할 수 있다.
- 한 줄 소개·지역을 비울 때는 `null`을 보낸다. 기본정보만 고치면 A-12 상세내용과 이미지·일차별 일정·출발건은 유지한다.
- 상품코드를 바꾸는 경우 자기 번호를 제외하고 다른 상품과 중복하는지 검사한다. 기존 작성자·등록 시각을 보존하고 수정자·수정 시각을 서버에서 갱신한다.
- 같은 판매상태를 유지하면서 기본정보와 노출 여부를 고칠 수 있다. 판매상태 사이에 허용하는 전이와 보관 상품의 수정 범위는 [미확정]. 상태 변경 규칙은 A-10의 판매상태 변경에도 함께 적용한다.

- 수정 화면은 [상품 편집 조회](#a-11-상품-편집-조회--get-apiadminproductsid)로 기존 값을 읽는다. 기본정보는 아래 `PUT` 요청으로, 상세내용은 [A-12 별도 주소](#a-12-상품-상세내용-수정--put-apiadminproductsiddetail)로 저장한다.

**요청**

- 주소: `id` (양의 정수, 필수).
- 본문: 등록과 같은 `ProductBasicInfoRequest`. 상품 번호는 주소로 받는다. 수정 폼에서 노출순서까지 보내므로 `displayOrder`는 필수다.
- `status`는 `DRAFT`·`ON_SALE`·`STOPPED`·`ARCHIVED` 중 보낸다. 값의 형식과 상태를 바꿀 수 있는지는 각각 검사한다.

**응답 `data`**: `AdminProductSaveResponse` (성공 `200`)

등록과 같은 모양으로 수정한 상품의 `id`, `productCode`, `name`, `status`, `visible`을 돌려준다.

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 등록과 같은 입력 검증. `fieldErrors`를 입력칸 아래에 표시한다. |
| 404 | `PRODUCT_NOT_FOUND` | 요청한 상품이 없다는 안내를 표시하고 상품 목록으로 돌아갈 수 있게 한다. |
| 409 | `PRODUCT_CODE_DUPLICATE` [미확정] | 상품코드가 다른 상품과 겹친다. |
| 409 | `PRODUCT_INVALID_STATUS` [미확정] | 합의된 규칙에서 허용하지 않는 상태 변경이다. 오류를 표시하고 수정 폼을 유지한다. |

**첫 주 검증**

- 관리자가 상품을 판매중·노출로 등록하면 A-10과 C-02에 나오고, 응답의 `id`로 C-04를 열 수 있다.
- 준비중·판매중지·보관 또는 숨김 상품도 관리자가 조회하면 수정 폼의 기본정보와 상세내용을 채울 수 있다.
- 기본정보를 수정해도 기존 상품 번호와 상세·이미지·일정·출발건은 유지된다. 자기 상품코드는 그대로 저장할 수 있다.
- A-12를 저장해도 기본정보는 유지된다. 상세내용 한 칸을 `null`로 보내면 그 칸을 비운다.
- 이미 쓰는 상품코드를 저장하면 `409`가 나오고, 같은 코드가 동시에 들어온 경우에도 한 건만 저장된다. 없는 상품 번호를 수정하면 `404`가 나온다. 카테고리가 없거나 인원·예약금 조합이 틀리면 해당 칸에 오류가 나온다.

### A-12 상품 상세내용 수정 — `PUT /api/admin/products/{id}/detail`

| 항목 | 값 |
|---|---|
| 화면 | A-12 상세내용 |
| 권한 | 관리자 |
| 상태 | 명세 |

**하는 일·업무 규칙**

- 상품 번호로 상세내용 여섯 칸을 저장하고 수정자·수정 시각을 갱신한다. A-11 기본정보, 이미지, 일차별 일정, 출발건은 유지한다.
- 서버는 1장의 공통 규칙에 따라 HTML을 걸러 저장한다.

**요청**

- 주소: `id` (양의 정수, 필수).
- 본문: `ProductDetailUpdateRequest` (JSON). 상세내용 폼의 여섯 칸을 모두 보낸다. 비울 칸은 `null`을 보낸다.

| 이름 | 형식 | 설명 |
|---|---|---|
| `highlightsHtml` | HTML? | 핵심 포인트 |
| `detailHtml` | HTML? | 상품 소개 |
| `includedHtml` | HTML? | 포함 |
| `excludedHtml` | HTML? | 불포함 |
| `noticeHtml` | HTML? | 유의사항 |
| `cancelPolicyHtml` | HTML? | 취소·환불 규정 |

```json
{
  "highlightsHtml": "<p>제주 동쪽의 오름을 걷습니다.</p>",
  "detailHtml": "<p>제주 오름과 우도를 둘러보는 2박 3일 여행입니다.</p>",
  "includedHtml": null,
  "excludedHtml": null,
  "noticeHtml": null,
  "cancelPolicyHtml": null
}
```

**응답 `data`**: `AdminProductSaveResponse` (성공 `200`)

[A-11 등록](#a-11-상품-등록--post-apiadminproducts)과 같은 모양으로 `id`, `productCode`, `name`, `status`, `visible`을 돌려준다.

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 누락·형식 오류를 `fieldErrors`의 해당 칸에 표시한다. |
| 404 | `PRODUCT_NOT_FOUND` | 상품이 없다는 안내를 표시하고 상품 목록으로 돌아갈 수 있게 한다. |

### A-10, A-16 카테고리 — `GET /api/admin/categories`

| 화면 | A-10 (카테고리로 찾기), A-16 (카테고리 관리) |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 모든 카테고리(숨김 포함)를 2단계 나무 모양으로 돌려준다. 같은 단계는 노출순서 오름차순, 같으면 `id` 오름차순.
- 카테고리 관리(A-16)를 만들 때 등록·수정 API를 더한다.

**요청**: 없음

**응답 `data`**: `AdminCategory[]` (개수가 정해진 목록 → 배열)

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | |
| `name` | 문자열 | |
| `visible` | 참/거짓 | 숨긴 상위 카테고리의 하위는 이 값과 상관없이 고객에게 보이지 않는다 |
| `displayOrder` | 정수 | |
| `children` | 목록 | 하위 카테고리. 모양은 같고, 하위 카테고리의 `children`은 언제나 `[]` |

```json
[
  {
    "id": 1,
    "name": "국내여행",
    "visible": true,
    "displayOrder": 1,
    "children": [
      { "id": 11, "name": "화성", "visible": true, "displayOrder": 1, "children": [] }
    ]
  }
]
```

**오류**: 없음
