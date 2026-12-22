# 상품 API 명세 (상품 영역)

> 공통 규칙(주소·칸 이름·날짜·금액·목록·오류)은 [README.md](README.md)를 따른다. 화면 ID: [screens.md](../screens.md) · 상태 코드: [user-flow.md](../user-flow.md) 4.3 · 표: [erd.md](../erd.md) 3.1–3.6

| API | 화면 | 상태 |
|---|---|---|
| [`GET /api/main`](#c-01-메인--get-apimain) | C-01, C-05 | 서버 |
| [`GET /api/categories`](#c-50-카테고리-메뉴--get-apicategories) | C-50, C-01, C-02 | 서버 |
| [`GET /api/collections`](#c-50-기획전-메뉴--get-apicollections) | C-50, C-05, C-02 | 서버 |
| [`GET /api/products`](#c-02-상품-목록검색--get-apiproducts) | C-02, C-03, C-50 | 서버 |
| [`GET /api/products/{id}`](#c-04-상품-상세--get-apiproductsid) | C-04 | 서버 |
| [`GET /api/products/{id}/departures`](#c-04-출발일--get-apiproductsiddepartures) | C-04 | 서버 |
| [`GET /api/admin/products`](#a-10-상품-목록--get-apiadminproducts) | A-10 | 서버 |
| [`PATCH /api/admin/products/{id}/status`](#a-10a-11-판매상태-바꾸기--patch-apiadminproductsidstatus) | A-10, A-11 | 서버 [제안] |
| [`GET /api/admin/products/{id}`](#a-11-상품-편집-조회--get-apiadminproductsid) | A-11, A-12 | 서버 |
| [`POST /api/admin/products`](#a-11-상품-등록--post-apiadminproducts) | A-11 | 서버 |
| [`GET /api/admin/product-drafts`](#a-11-임시저장-목록--get-apiadminproduct-drafts) | A-11 | 서버 |
| [`POST /api/admin/product-drafts`](#a-11-임시저장-만들기--post-apiadminproduct-drafts) | A-11 | 서버 |
| [`GET /api/admin/product-drafts/{id}`](#a-11-임시저장-열기--get-apiadminproduct-draftsid) | A-11 | 서버 |
| [`PUT /api/admin/product-drafts/{id}`](#a-11-임시저장-덮어쓰기--put-apiadminproduct-draftsid) | A-11 | 서버 |
| [`DELETE /api/admin/product-drafts/{id}`](#a-11-임시저장-버리기--delete-apiadminproduct-draftsid) | A-11 | 서버 |
| [`PUT /api/admin/products/{id}`](#a-11-상품-수정--put-apiadminproductsid) | A-11 | 서버 |
| [`PUT /api/admin/products/{id}/detail`](#a-12-상품-상세내용-수정--put-apiadminproductsiddetail) | A-12 | 서버 |
| [`GET /api/admin/products/{id}/images`](#a-13-이미지-목록--get-apiadminproductsidimages) | A-13 | 서버 [제안] |
| [`POST /api/admin/products/{id}/images`](#a-13-이미지-올리기--post-apiadminproductsidimages) | A-13 | 서버 [제안] |
| [`PUT /api/admin/products/{id}/images`](#a-13-이미지-배치-저장--put-apiadminproductsidimages) | A-13 | 서버 [제안] |
| [`DELETE /api/admin/products/{id}/images/{imageId}`](#a-13-이미지-지우기--delete-apiadminproductsidimagesimageid) | A-13 | 서버 [제안] |
| [`GET /api/admin/products/{id}/itineraries`](#a-14-일정-조회--get-apiadminproductsiditineraries) | A-14 | 서버 |
| [`PUT /api/admin/products/{id}/itineraries`](#a-14-일정-저장--put-apiadminproductsiditineraries) | A-14 | 서버 |
| [`GET /api/admin/products/{id}/single-room-option`](#a-15-1인실-옵션-조회저장) | A-15 | 서버 |
| [`PUT /api/admin/products/{id}/single-room-option`](#a-15-1인실-옵션-조회저장) | A-15 | 서버 |
| [`GET /api/admin/categories`](#a-10-a-16-카테고리--get-apiadmincategories) | A-10, A-16 | 서버 |
| [`POST /api/admin/categories`](#a-16-카테고리-등록--post-apiadmincategories) | A-16 | 서버 |
| [`PUT /api/admin/categories/{id}`](#a-16-카테고리-수정--put-apiadmincategoriesid) | A-16 | 서버 |
| [`PATCH /api/admin/categories/order`](#a-16-카테고리-순서-바꾸기--patch-apiadmincategoriesorder) | A-16 | 서버 |
| [`DELETE /api/admin/categories/{id}`](#a-16-카테고리-삭제--delete-apiadmincategoriesid) | A-16 | 서버 |
| [`GET /api/admin/departures`](#a-20-출발일-목록--get-apiadmindepartures) | A-20 | 서버 |
| [`PATCH /api/admin/departures/{id}/status`](#a-20-출발건-상태-바꾸기--patch-apiadmindeparturesidstatus) | A-20 | 서버 |
| [`GET /api/admin/departures/{id}`](#a-21-출발건-하나--get-apiadmindeparturesid) | A-21 | 서버 |
| [`POST /api/admin/departures`](#a-21-출발일-등록--post-apiadmindepartures) | A-21 | 서버 |
| [`PUT /api/admin/departures/{id}`](#a-21-출발일-수정--put-apiadmindeparturesid) | A-21 | 서버 |
| [`POST /api/admin/departures/bulk`](#a-22-출발일-일괄-등록--post-apiadmindeparturesbulk) | A-22 | 서버 |
| [`GET /api/admin/departures/{id}/roster`](#a-23-출발건-명단합계--get-apiadmindeparturesidroster) | A-23 | 서버 |
| [`GET /api/admin/departures/{id}/reservations`](#a-23-출발건-예약-목록--get-apiadmindeparturesidreservations) | A-23 | 서버 |
| [`POST /api/admin/departures/{id}/cancel`](#a-24-출발건-행사취소--post-apiadmindeparturesidcancel) | A-24 | 서버 |
| [`GET /api/admin/departures/{id}/roster/file`](#a-25-명단-파일-받기--get-apiadmindeparturesidrosterfile) | A-25 | 서버 |

관리자 API는 관리자 화면을 만들 때마다 3장에 더한다. A-10의 노출순서는 상품 수정(A-11)에서 조정한다. [판매상태 바꾸기](#a-10a-11-판매상태-바꾸기--patch-apiadminproductsidstatus)는 [제안] #227, 복사 방식은 [미확정]이고 복사는 이번에 만들지 않는다(#357).

## 1. 이 영역의 공통 규칙

고객 API는 모두 이 규칙으로 무엇을 보여 줄지 정한다. "오늘"은 한국 날짜다.

| 말 | 뜻 |
|---|---|
| 보이는 상품 | `status`가 `ON_SALE`이고 `visible`이 참인 상품. 그 밖의 상품은 목록에 나오지 않고, 상세를 부르면 `404`다 |
| 보이는 출발건 | 보이는 상품의 출발건 중 `status`가 `OPEN`·`GUARANTEED`·`CLOSED`이고 출발일이 오늘 이후(오늘 포함)인 것. `READY`·`CANCELLED`·`DEPARTED`는 보내지 않는다 [가정: 행사취소된 출발건은 고객에게 알리지 않는다] |
| 예약할 수 있는 출발건 | 보이는 출발건 중 `status`가 `OPEN`·`GUARANTEED`이고, 남은 자리가 1 이상이고(최대 인원이 비면 인원 제한 없음 — #110), 마감일시(`bookingDeadline`)가 지나지 않은 것. 마감일시가 비어 있으면 출발일 전날까지(한국 날짜 — 출발일 0시 전) [가정] |
| 남은 자리 | `maxPax − reservedPax`. 0보다 작으면 0. `maxPax`가 비어 있으면(인원 제한 없음) `null`이다(#110). `reservedPax`를 세는 기준은 [erd.md](../erd.md) 5.2 [가정 P8] |
| 최저가 | 예약할 수 있는 출발건들의 성인(`ADULT`) 1인 가격 중 가장 낮은 값. 그런 출발건이 없으면 `null` |

- 출발건마다 가격이 다르다. 성수기·비수기는 기간을 나눠 출발건을 등록하므로 출발건 가격이 곧 그 날의 가격이다(A-22).
- `…Html` 칸은 관리자가 리치텍스트 편집기로 쓴 HTML이다. 서버가 저장할 때 허용한 태그만 남기고(`<script>`·`on…` 속성 제거), 고객 화면은 받은 그대로 그린다. 거르는 것은 공통 `HtmlSanitizer`(#157)로 하고, 허용 목록은 그 클래스 설명에 있다.

## 2. 고객 화면 명세

### C-01 메인 — `GET /api/main`

| 화면 | C-01, C-05 (묶음의 첫 상품 사진·요약) |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 메인 화면의 상품 묶음·출발건·공지 요약을 한 번에 돌려준다.
- 상품 묶음(`collections`): 관리자가 노출한 묶음(`visible = true`) 중 보이는 상품이 있는 묶음만 보내고, 묶음의 노출순서(`display_order`) 오름차순으로 정렬한다. 같은 순서면 묶음 `id`가 작은 것이 먼저다.
  - 묶음에 넣은 상품 중 1장의 「보이는 상품」만 묶음 안 순서(`product_collection_item.display_order` 오름차순, 같으면 연결 행 `id` 오름차순)로 최대 8개까지 보낸다 [가정: 묶음당 8개]. 상품을 먼저 거른 뒤 개수 제한을 적용한다.
  - 보이는 상품이 있는 노출 묶음이 없으면 `collections: []`를 보낸다. 화면의 묶음별 「전체 보기」는 `/products?collectionId={id}`로 연결한다.
- 곧 출발하는 여행(`upcomingDepartures`): 예약할 수 있는 출발건 중 출발일이 오늘부터 30일 안(오늘 ~ 오늘+30일, 양 끝 포함)인 것을 출발일·시작 시각 순으로 8개까지. 한 상품에서는 가장 이른 출발건 하나만 넣는다. 출발확정(`GUARANTEED`)인 출발건은 화면이 "출발확정" 배지를 붙인다. [가정: 30일]
- 공지(`notices`): 보이는 공지를 상단고정 먼저, 그다음 최신 등록 순으로 5개까지.
- 카테고리 바로가기와 상담 연락처는 머리글이 부르는 [`GET /api/categories`](#c-50-카테고리-메뉴--get-apicategories)·[`GET /api/site-settings`](content.md#c-50-c-51-사이트-설정--get-apisite-settings) 값을 같이 쓴다. 이 API에는 넣지 않는다.

**요청**: 없음

**응답 `data`**: `MainResponse`

| 칸 | 형식 | 설명 |
|---|---|---|
| `collections` | 목록 | 메인에 표시하는 상품 묶음 |
| `collections[].id` | 정수 | 묶음 번호. C-02 `collectionId`에 쓴다 |
| `collections[].name` | 문자열 | 메인 묶음 제목 |
| `collections[].products` | 목록 | `ProductListItem` — [상품 목록](#c-02-상품-목록검색--get-apiproducts)의 한 줄과 같은 모양 |
| `upcomingDepartures` | 목록 | `UpcomingDeparture` |
| `upcomingDepartures[].departureId` | 정수 | 출발건 `id` |
| `upcomingDepartures[].productId` | 정수 | |
| `upcomingDepartures[].productName` | 문자열 | |
| `upcomingDepartures[].thumbnailUrl` | URL? | 상품 대표 이미지 |
| `upcomingDepartures[].nights` | 정수 | 박. 당일이면 `0` |
| `upcomingDepartures[].days` | 정수 | 일 |
| `upcomingDepartures[].departureDate` | 날짜 | |
| `upcomingDepartures[].startTime` | 시각? | 출발건의 시작 시각(선택) |
| `upcomingDepartures[].status` | 코드(`OPEN`·`GUARANTEED`) | |
| `upcomingDepartures[].remainingPax` | 정수? | 남은 자리. 인원 제한 없음이면 `null`(1장) |
| `upcomingDepartures[].adultPrice` | 금액 | 그 출발건의 성인 1인 가격 |
| `notices` | 목록 | `MainNotice` |
| `notices[].id` | 정수 | 공지 상세(C-30) 주소에 쓴다 |
| `notices[].title` | 문자열 | |
| `notices[].pinned` | 참/거짓 | 상단고정 |
| `notices[].createdAt` | 날짜+시각 | 등록 시각 |

```json
{
  "collections": [
    {
      "id": 1,
      "name": "추천 상품",
      "products": [
        {
          "id": 3,
          "productCode": "JJ-001",
          "name": "제주 동쪽 오름과 우도 3일",
          "summary": "다랑쉬오름 일출, 우도 자전거, 성산 해녀의 집까지",
          "thumbnailUrl": "https://cdn.example.com/products/3/thumb.jpg",
          "productType": "PACKAGE",
          "regionType": "DOMESTIC",
          "countryRegion": "제주 동부",
          "nights": 2,
          "days": 3,
          "minPrice": 489000,
          "nextDepartureDate": "2026-12-04",
          "guaranteed": true
        }
      ]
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
- 상품이 없는 카테고리도 보낸다. 상품을 올릴 자리를 먼저 마련한다.
- 국내여행의 하위 카테고리는 지역 다섯(화성·제주·서울·강원도·남부(대한민국 남부))과 체험이다([requirements.md](../requirements.md) 4.3). 다섯 지역에는 숙박 상품을 두고, 체험에는 지역에 관계없이 국내 체험(`ACTIVITY`) 상품을 모은다. 관리자가 A-16에서 국내여행의 하위 카테고리로 만들어 관리하고, 이 API는 그중 보이는(`visible`) 것만 돌려준다 — 예를 들어 남부를 숨기면 남부만 빠진다. 체험에 상품이 하나도 없어도 보낸다(위 「상품이 없는 카테고리도 보낸다」). 카테고리는 데이터라 코드에 이름을 적지 않는다.
- 체험 카테고리에 넣는 상품이 국내·당일인지를 등록할 때 검사로 막을지는 [미확정]이다([requirements.md](../requirements.md) 4.3).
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
      { "id": 12, "name": "제주", "children": [] },
      { "id": 3, "name": "체험", "children": [] }
    ]
  },
  {
    "id": 2,
    "name": "해외여행",
    "children": [
      { "id": 21, "name": "일본", "children": [] }
    ]
  }
]
```

**오류**: 없음

### C-50 기획전 메뉴 — `GET /api/collections`

| 화면 | C-50 (기획전·이벤트 메뉴를 보일지), C-05 (묶음 카드), C-02 (묶음 이름) |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 관리자가 노출한(`visible=true`) 상품 묶음의 `id`와 `name`을 돌려준다. 보이는 상품이 없는 묶음도 포함한다.
- 묶음의 노출순서(`display_order`) 오름차순으로 돌려준다. 순서가 같으면 묶음 `id` 오름차순으로 정렬한다.
- 머리글은 [카테고리 메뉴](#c-50-카테고리-메뉴--get-apicategories)와 따로 불러온다. 묶음이 없거나 불러오지 못하면 「기획전·이벤트」 메뉴만 숨긴다.
- 메뉴를 누르면 기획전·이벤트(C-05)를 열고, 거기서 묶음을 고르면 `/products?collectionId={id}`로 [상품 목록(C-02)](#c-02-상품-목록검색--get-apiproducts)을 연다.

**요청**: 없음

**응답 `data`**: `ProductCollectionResponse[]`. 노출한 묶음이 없으면 `[]`.

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 상품 목록의 `collectionId`에 쓴다 |
| `name` | 문자열 | C-05 묶음 카드와 묶음 목록 제목에 쓴다 |

```json
[
  { "id": 1, "name": "추천 상품" },
  { "id": 2, "name": "가성비 상품" }
]
```

**오류**: 화면이 따로 처리하는 것 없음.

### C-02 상품 목록·검색 — `GET /api/products`

| 화면 | C-02 (카테고리·기획전 묶음 목록), C-03 (검색 결과 — 같은 화면), C-50 (해외·국내 메뉴의 추천 상품 — `categoryId`, `size=1`) |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 보이는 상품을 조건에 맞춰 쪽을 나눠 돌려준다. 조건을 여러 개 보내면 모두 맞는 상품만.
- `collectionId`를 보내면 해당 묶음에 속한 보이는 상품만 돌려준다. 지역·출발월 같은 다른 조건과 함께 쓸 수 있다.
- 묶음이 숨김이거나 없거나 보이는 상품이 없으면 `200`과 빈 목록을 돌려준다(`data.content`는 `[]`, `data.page.totalElements`는 `0`).
- 기획전에서 연 목록의 제목에는 [`GET /api/collections`](#c-50-기획전-메뉴--get-apicollections)에서 찾은 묶음 이름을 쓴다. 이름을 찾지 못하면 「기획전 상품」을 쓴다.
- 지역 필터는 하위 카테고리로 한다(국내여행 › 제주). 카테고리가 지역 역할을 한다. [가정]
- `date`를 보내면 그날 예약할 수 있는 출발건이 있는 상품만 반환한다. `month`를 함께 보내면 두 조건을 모두 만족해야 한다.
- `date`·`returnDate`·`month`·`departureStatus`·`soon=true`를 보내면 `minPrice`·`nextDepartureDate`·`guaranteed`도 **그 조건에 맞는 출발건으로** 계산한다. 예: `month=2027-01`이면 카드의 최저가와 출발일이 1월 출발건 기준이다.
- `date`·`returnDate`·`month`·`departureStatus`·`soon=true` 조건이 없으면 예약할 수 있는 출발건이 하나도 없는 상품도 목록에 나온다. 화면은 "출발일 준비 중"으로 보인다. 이 조건 중 하나라도 보내면 그 조건에 맞는 출발건이 있는 상품만 나온다.

**요청** (주소 뒤 값)

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `categoryId` | 정수 | | 이 카테고리와 그 하위 카테고리의 상품 |
| `collectionId` | 정수 | | 이 묶음에 속한 상품 |
| `productType` | 코드(`PACKAGE`·`FREE`·`ACTIVITY`) | | 기존 상품 유형으로 거른다. |
| `soon` | 참/거짓 | | `true`이면 한국 오늘부터 30일 뒤까지(양 끝 포함) 예약 가능한 출발건으로 거른다. |
| `q` | 문자열 | | 상품명·지역(`countryRegion`)·상품코드에 이 글자가 들어간 상품. 대소문자를 가리지 않는다. 앞뒤 빈칸은 지우고, 지운 뒤 비면 조건 없음 |
| `daysFrom`, `daysTo` | 정수 | | 여행 일수(`days`) 범위. 양 끝 포함 |
| `month` | 달 | | 이 달에 예약할 수 있는 출발건이 있는 상품 |
| `date` | 날짜(YYYY-MM-DD) | | 이 날에 예약할 수 있는 출발건이 있는 상품 |
| `returnDate` | 날짜(YYYY-MM-DD) | | 귀환일이 이 날과 같은 예약 가능한 출발건이 있는 상품 |
| `theme` | 참/거짓 | | `true`이면 상품명·지역(`countryRegion`)·상품코드 중 어느 한 곳에 ‘테마’, ‘골프’, ‘허니문’ 중 하나 이상이 들어 있는 상품만 돌려준다 |
| `departureStatus` | 코드(`GUARANTEED`) | | `GUARANTEED`이면 출발확정이면서 예약할 수 있는 출발건이 있는 상품 |
| `page`, `size` | 정수 | | [README.md](README.md) 3.5. 기본 `0`, `20` |
| `sort` | 문자열 | | 아래 표. 보내지 않으면 추천순 |

| `sort` | 순서 |
|---|---|
| (보내지 않음, `collectionId` 없음) | 추천순: 상품 노출순서 오름차순, 같으면 최근 등록 먼저 |
| (보내지 않음, `collectionId` 있음) | 추천순: 묶음 안 상품의 `display_order` 오름차순, 같으면 연결 행 `id` 오름차순 [가정] |
| `minPrice,asc` / `minPrice,desc` | 최저가. 최저가가 `null`인 상품은 맨 뒤 |
| `nextDepartureDate,asc` | 가장 가까운 출발일. `null`인 상품은 맨 뒤 |

- 명시한 정렬의 값이 같으면 기존 상품 순서(상품 노출순서 → 최근 등록 → 상품 `id`)로 잇는다. 둘째 기준이 없으면 쪽을 넘길 때 같은 상품이 두 번 나오거나 빠질 수 있다.
- 위 표에 없는 `sort`는 `400`이다.

**응답 `data`**: `PagedModel<ProductListItem>`

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | |
| `productCode` | 문자열 | 상품코드 |
| `name` | 문자열 | |
| `summary` | 문자열? | 한 줄 소개 |
| `thumbnailUrl` | URL? | 대표 이미지(`THUMBNAIL`)의 첫 장. 없으면 `null` — 화면이 빈 그림을 보인다 |
| `productType` | 코드(`PACKAGE`·`FREE`·`ACTIVITY`) | 상품 유형. |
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
      "productType": "PACKAGE",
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
- 보이는 상품 하나의 내용·이미지·일정과 예약금 규칙, 공개 1인실 옵션(`singleRoomOption`)을 돌려준다. 출발건은 달마다 [`GET /api/products/{id}/departures`](#c-04-출발일--get-apiproductsiddepartures)로 따로 부른다.
- **1인실**: 해당 상품에 노출 중인 옵션이 있을 때만 `SingleRoomOption`의 번호·이름·단가를 준다. 설정하지 않았거나 노출을 끈 옵션이면 `singleRoomOption: null`이다. 무료 옵션은 객체의 `price`가 `0`이다. A-15에서 저장한 값과 같은 번호를 쓴다([#141](https://github.com/fds213/ieum-tour-team/issues/141)). 고객은 C-04에서 고르고 C-10으로 넘겨 신청과 함께 저장한다.
- 화면의 탭: 상품정보(`highlightsHtml`·`detailHtml`) / 일정(`itineraries`) / 포함·불포함 / 유의사항 / 취소규정. 후기 탭은 P2.
- **예약금**은 상품마다 정액 또는 비율이다 [가정]. 표의 칸은 [erd.md](../erd.md) 3.2.
  - `FIXED`: 1인 예약금 `depositAmount`. 한 사람의 예약금은 그 사람의 가격을 넘지 않는다(유아 가격이 예약금보다 싸면 유아 가격). 1인실 추가요금은 정액 예약금에 포함하지 않는다.
  - `RATE`: 1인실 추가요금을 포함한 총액의 `depositRate`%. 원 단위 아래는 버린다.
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
| `singleRoomOption` | 객체? | `SingleRoomOption`. 미설정·숨김이면 `null` |
| `singleRoomOption.optionId` | 정수 | 상품 옵션 ID. C-10 신청 요청의 `options[].optionId`로 전달한다 |
| `singleRoomOption.name` | 문자열 | 화면 표시용 옵션 이름 |
| `singleRoomOption.price` | 금액 | 1인·전체 일정 추가요금(0원 이상 100,000,000원 이하의 정수, 무료면 0원) |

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
    { "imageType": "THUMBNAIL", "fileUrl": "/files/cb38939e-ef10-4b1e-a94e-c4744ccdaed4.jpg", "altText": "다랑쉬오름 능선" },
    { "imageType": "GALLERY", "fileUrl": "/files/527a8c6e-7c80-45b6-90c3-323139591b9c.jpg", "altText": "우도 해안도로" }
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
  "departureMonths": ["2026-12", "2027-01", "2027-02"],
  "singleRoomOption": { "optionId": 12, "name": "1인실 추가", "price": 50000 }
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
- **출발건 목록**: 날짜를 고르면 그날의 출발건을, 고르지 않으면 그 달 전체를 보인다. 줄마다 출발·귀국일, 시작 시각, 항공, 출발지, 「예약 N명 (최소출발 M명)」, 상태 배지(모객중·출발확정·마감)와 성인 가격. 남은 자리 수는 보이지 않는다(#407).
- **예약 인원**(`bookedTravelers`): 홈페이지로 신청한(`channel = WEB`) 예약 가운데 예약접수·예약확정·취소요청·여행완료 예약의 여행자 수(성인·아동·유아 모두)다. 취소완료·예약불가는 세지 않는다. 좌석 수(`reserved_pax`, 유아 좌석 설정을 따른다)와 따로 센다. 최소 인원이 차도 상태 배지는 담당자가 바꾼 상태를 따른다(#407).
- **인원 선택**: 출발건을 고르면 연령별 인원을 고른다. `prices`에 있는 연령만 고를 수 있다. 성인은 1명 이상이고 [확정], 합계는 `remainingPax` 이하(`null`이면 출발편 정원으로 제한하지 않음)이고, 정원과 상관없이 [한 건에 99명](reservation.md#16-좌석) 이하다. 좌석을 쓰지 않거나 무료인 유아도 한 명으로 센다([#417](https://github.com/fds213/ieum-tour-team/issues/417)). 유아도 자리를 차지하는지는 사이트 설정(A-49 `infant_occupies_seat`)이고 기본은 차지한다 [가정: [erd.md](../erd.md) 5.2].
- **예상 금액**: 총액 = 연령별 1인 가격 × 인원의 합 + 1인실 추가요금(선택 시 `singleRoomOption.price × optionQty`). 선택 수량은 성인+아동 인원 이하다. 예약금은 [상세](#c-04-상품-상세--get-apiproductsid)의 예약금 규칙.
- C-04의 예상 총액이 100,000,000,000원 이하이면 금액 조건을 통과한다. 1원이라도 넘으면 인원을 줄이라는 안내와 비활성 「예약 신청하기」 버튼을 표시한다. 1인실 추가 요금을 포함한 최종 예약 총액은 [예약 API 1.5](reservation.md#15-결제-방식과-금액)의 상한을 적용한다.
- **예약하기**: 고른 출발건 `id`와 인원을 예약 신청서(C-10)로 넘긴다. 주소는 `/reservations/new?departureId=&adult=&child=&infant=`다. 1인실을 1명 이상 선택한 경우 `optionId`·`optionQty`도 넘긴다(무료 옵션 포함). 신청서는 출발건을 [`GET /api/departures/{id}`](reservation.md#c-10-신청서용-출발건--get-apideparturesid)로 불러온다.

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
| `startTime` | 시각? | 출발건의 시작 시각(선택) [가정] |
| `departurePlace` | 문자열? | 출발지 [미확정: erd 3.5] |
| `flightInfo` | 문자열? | 항공편(자유 글) |
| `status` | 코드(`OPEN`·`GUARANTEED`·`CLOSED`) | 모객중·출발확정·예약마감 |
| `remainingPax` | 정수? | 남은 자리. 인원 제한 없음이면 `null`(1장). 화면에 수로 보이지 않고 인원 선택 상한에만 쓴다 |
| `bookable` | 참/거짓 | 예약할 수 있는 출발건인지(1장) |
| `bookedTravelers` | 정수 | 예약 인원(위 「예약 인원」). 예약이 없으면 0 |
| `minPax` | 정수 | 최소 출발 인원 |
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
    "bookedTravelers": 6,
    "minPax": 9,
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

관리자는 판매상태·노출과 상관없이 모든 상품·카테고리를 조회할 수 있다. 권한은 관리자다. 로그인하지 않으면 `401`, 관리자가 아니면 `403`이다([README.md](README.md) 3.3).

### A-10 상품 목록 — `GET /api/admin/products`

| 화면 | A-10 |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 모든 상품(준비중·판매중지·보관·숨김 포함)을 조건에 맞춰 쪽을 나눠 돌려준다.
- `minPrice`·`nextDepartureDate`는 1장의 "예약할 수 있는 출발건"으로 계산하되, **상품의 판매상태·노출은 따지지 않는다**(출발건의 상태·남은 자리·마감일시·출발일만 본다). 판매중으로 바꾸기 전에 출발건이 준비됐는지 볼 수 있게 한다.
- 화면의 표: 상품코드, 상품명, 카테고리, 유형, 국내·해외, 박·일, 판매상태, 노출, 노출순서, 최저가, 다음 출발일, 수정 시각.
- 노출순서는 [상품 수정(A-11)](#a-11-상품-수정--put-apiadminproductsid)에서 조정한다. [판매상태 바꾸기](#a-10a-11-판매상태-바꾸기--patch-apiadminproductsidstatus)는 [제안] #227, 복사 방식은 [미확정]이고 복사는 이번에 만들지 않는다(#357).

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

### A-10·A-11 판매상태 바꾸기 — `PATCH /api/admin/products/{id}/status`

| 화면 | A-10 상품 목록, A-11 기본정보 수정 |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 · 변경 규칙은 [제안] #227 |

**요청**: 주소의 상품 번호와 본문의 두 판매상태는 모두 필수다. `fromStatus`는 화면에서 본 값, `status`는 바꿀 값이다.

```json
{ "fromStatus": "DRAFT", "status": "ON_SALE" }
```

| 지금 | 바꿀 수 있는 상태 [제안] |
|---|---|
| 준비중(`DRAFT`) | 판매중(`ON_SALE`), 보관(`ARCHIVED`) |
| 판매중(`ON_SALE`) | 판매중지(`STOPPED`), 보관(`ARCHIVED`) |
| 판매중지(`STOPPED`) | 판매중(`ON_SALE`), 보관(`ARCHIVED`) |
| 보관(`ARCHIVED`) | 판매중지(`STOPPED`)로 보관 풀기 |

- 상품 행을 잠가 읽고 현재 상태가 `fromStatus`와 같은지, 표에서 허용하는 방향인지 확인한다. 판매상태와 수정자·수정 시각만 바꾼다.
- 판매중이 아니면 고객에게 보이지 않는다. 예약 신청은 상품을 조회할 때 판매중이고 노출 상태인지 확인한다. 노출 여부, 기존 예약과 출발건은 그대로 둔다.
- 보관 상품은 보관을 풀어야 기본정보·상세내용·일정을 저장할 수 있다.

**응답 `data`**: 출발건 상태 변경과 같이 `null`. 목록에서는 바꾼 줄에 먼저 반영하고, 표를 유지한 채 현재 조건으로 다시 조회해 수정 시각과 검색·정렬 결과를 맞춘다.

**오류와 화면 처리**

| HTTP | 코드 | 언제 · 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 상태가 비었거나 네 코드 중 하나가 아니다. |
| 404 | `PRODUCT_NOT_FOUND` | 상품이 없다. |
| 409 | `PRODUCT_INVALID_STATUS` | 화면과 현재 상태가 다르거나 표에 없는 방향이다. 안내한 뒤 목록에서는 현재 조건으로 다시 조회한다. 수정 화면에서는 입력을 유지하고 판매상태를 다시 읽는다. |

### A-11 상품 편집 조회 — `GET /api/admin/products/{id}`

| 항목 | 값 |
|---|---|
| 화면 | A-11 기본정보, A-12 상세내용 |
| 권한 | 관리자 |
| 상태 | 서버 |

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
| 상태 | 서버 |

**하는 일·업무 규칙**

- 카테고리는 [관리자 카테고리 조회](#a-10-a-16-카테고리--get-apiadmincategories)로 고른다. 저장할 때 카테고리 존재 여부를 검사한다.
- 상품 기본정보를 먼저 저장하고 새 상품 번호를 돌려준다. 화면은 이 번호로 이미지(A-13)·일정(A-14) 탭을 연다. 고객 상세(C-04)는 판매중·노출 상품에서 열 수 있다.
- 상품이 `ON_SALE`이고 `visible`이 참이면 고객에게 보인다. 출발건은 A-21에서 등록한다. 예약할 수 있는 출발건이 없는 상품은 출발월·출발확정·곧 출발 필터를 쓰지 않은 목록에서 「출발일 준비 중」으로 표시된다.
- 상품 번호는 DB가 발급한다. 작성자·수정자 번호는 로그인한 관리자에서 가져오고, 기록 시각은 서버가 정한다. 관리자 번호를 가져오는 방식은 관리자 계정 작업과 맞춘다.
- **임시저장에서 등록**: 본문에 `draftId`(정수?)를 더해 보낸다. 빼거나 `null`이면 임시저장 없이 등록한다. 있으면 한 트랜잭션에서 ① 그 임시저장 행을 잠가 읽고([임시저장 공통 규칙](#a-11-임시저장--공통-규칙)) ② 이미 등록됐으면 `409 PRODUCT_DRAFT_REGISTERED` ③ 아래 요청 본문으로 등록 검사를 거쳐 상품을 만들고 ④ 만든 상품 번호를 임시저장에 잇는다.
  - 등록은 요청 본문의 값(화면 폼에 있는 값)으로 한다. 임시저장에 저장된 값은 쓰지 않는다.
  - 등록 검사에 걸리면(`400`, `409 PRODUCT_CODE_DUPLICATE`) 트랜잭션이 되돌려져 임시저장은 마지막으로 저장한 그대로다. 같은 임시저장으로 다시 등록해도 상품은 하나만 생긴다.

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
| `defaultMinPax` | 정수 | ✓ | 출발건의 기본 최소 인원, 1 이상. |
| `defaultMaxPax` | 정수? | | 출발건의 기본 최대 인원. 비우면(`null`) 인원 제한 없음이다(#95). 값이 있으면 1 이상이고 `defaultMinPax` 이상이다. |
| `depositType` | 코드(`FIXED`·`RATE`) | ✓ | 정액·비율. 상품별 설정은 [가정 PAY3]. |
| `depositAmount` | 금액? | 정액일 때 | 1인 예약금, 원 단위 0 이상. 비율이면 `null`. |
| `depositRate` | 정수? | 비율일 때 | 1~100(%). 정액이면 `null`. |
| `balanceDueDays` | 정수 | ✓ | 출발 며칠 전까지 잔금을 받는지, 0 이상. 상품별 설정은 [가정 PAY4]. |
| `status` | 코드(`DRAFT`·`ON_SALE`) | ✓ | 준비중·판매중. 최초 등록에서 선택할 상태는 [미확정]. |
| `visible` | 참/거짓 | ✓ | 노출 여부. |
| `displayOrder` | 정수 | | 추천 목록에서의 순서. 등록 요청에서 생략하면 서버가 `0`으로 채운다. |
| `draftId` | 정수? | | 임시저장에서 등록할 때만 그 임시저장 번호를 보낸다(위 「임시저장에서 등록」). 빼거나 `null`이면 임시저장 없이 등록한다. 등록에만 있다(수정에서는 보내도 쓰지 않는다). |

- 기본 최소·최대 인원은 A-11에서 받는다. 출발건(A-21)을 처음 만들 때 이 값을 기본으로 채우며(기본 최대 인원이 비었으면 최대 인원 칸도 비운다), 출발건마다 인원을 수정할 수 있다. 출발지(`departurePlace`)는 A-21에서 받는다.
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
| 409 | `PRODUCT_CODE_DUPLICATE` | 기존 상품과 코드가 겹친다. 코드 입력칸을 표시하고 다른 코드를 입력할 수 있게 한다. |
| 404 | `PRODUCT_DRAFT_NOT_FOUND` | `draftId`의 임시저장이 없다(그사이 버려짐). 안내를 보인다. 폼의 값은 그대로라 `draftId` 없이 다시 등록할 수 있다. |
| 409 | `PRODUCT_DRAFT_REGISTERED` | 같은 임시저장으로 이미 등록됐다. [임시저장 열기](#a-11-임시저장-열기--get-apiadminproduct-draftsid)의 `productId`로 그 상품의 수정 화면으로 가는 안내를 보인다. |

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
| 상태 | 서버 |

**하는 일·업무 규칙**

- 주소의 상품 번호로 수정할 상품을 찾는다. 고객에게 숨긴 상품도 관리자가 수정할 수 있다.
- 한 줄 소개·지역·기본 최대 인원을 비울 때는 `null`을 보낸다. 기본정보만 고치면 A-12 상세내용과 이미지·일차별 일정·출발건은 유지한다.
- 상품코드를 바꾸는 경우 자기 번호를 제외하고 다른 상품과 중복하는지 검사한다. 기존 작성자·등록 시각을 보존하고 수정자·수정 시각을 서버에서 갱신한다.
- [제안] #227 — 수정 폼의 판매상태는 읽기 전용이다. 기본정보 저장은 같은 상태에서만 하고 보관 상품은 저장할 수 없다. 상태는 옆의 「판매상태 바꾸기」에서 별도로 바꾼다.

- 수정 화면은 [상품 편집 조회](#a-11-상품-편집-조회--get-apiadminproductsid)로 기존 값을 읽는다. 기본정보는 아래 `PUT` 요청으로, 상세내용은 [A-12 별도 주소](#a-12-상품-상세내용-수정--put-apiadminproductsiddetail)로 저장한다.

**요청**

- 주소: `id` (양의 정수, 필수).
- 본문: 등록과 같은 `ProductBasicInfoRequest`. `draftId`는 등록에만 있다(보내도 쓰지 않는다). 상품 번호는 주소로 받는다. 수정 폼에서 노출순서까지 보내므로 `displayOrder`는 필수다.
- `status`는 `DRAFT`·`ON_SALE`·`STOPPED`·`ARCHIVED` 중 보낸다. 현재 판매상태를 그대로 보내야 한다 [제안] #227.

**응답 `data`**: `AdminProductSaveResponse` (성공 `200`)

등록과 같은 모양으로 수정한 상품의 `id`, `productCode`, `name`, `status`, `visible`을 돌려준다.

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 등록과 같은 입력 검증. `fieldErrors`를 입력칸 아래에 표시한다. |
| 404 | `PRODUCT_NOT_FOUND` | 요청한 상품이 없다는 안내를 표시하고 상품 목록으로 돌아갈 수 있게 한다. |
| 409 | `PRODUCT_CODE_DUPLICATE` | 상품코드가 다른 상품과 겹친다. |
| 409 | `PRODUCT_INVALID_STATUS` [제안] | 보관 상품이거나 `status`가 현재 상태와 다르다. 오류를 표시하고 수정 폼을 유지한다. |

**첫 주 검증**

- 관리자가 상품을 판매중·노출로 등록하면 A-10과 C-02에 나오고, 응답의 `id`로 C-04를 열 수 있다.
- 준비중·판매중지·보관 또는 숨김 상품도 관리자가 조회하면 수정 폼의 기본정보와 상세내용을 채울 수 있다.
- 기본정보를 수정해도 기존 상품 번호와 상세·이미지·일정·출발건은 유지된다. 자기 상품코드는 그대로 저장할 수 있다.
- A-12를 저장해도 기본정보는 유지된다. 상세내용 한 칸을 `null`로 보내면 그 칸을 비운다.
- 이미 쓰는 상품코드를 저장하면 `409`가 나오고, 같은 코드가 동시에 들어온 경우에도 한 건만 저장된다. 없는 상품 번호를 수정하면 `404`가 나온다. 카테고리가 없거나 인원·예약금 조합이 틀리면 해당 칸에 오류가 나온다.

### A-11 임시저장 — 공통 규칙

상품 등록 화면(A-11)에서 다 채우지 못한 기본정보를 따로 보관했다가 이어서 쓰고 등록한다([requirements.md](../requirements.md) 4.3, 설계는 #155). 아래 다섯 API가 이 규칙을 따른다.

- **보관하는 곳**: 표 `product_draft`([erd.md](../erd.md) 3.23). 상품 표(`travel_product`)의 필수 칸·검사와 고객 API는 바꾸지 않는다. 임시저장은 고객에게 보이지 않는다.
- **담는 칸**: A-11 기본정보 18칸([A-11 등록 요청](#a-11-상품-등록--post-apiadminproducts)과 같은 칸 이름·형식)이고 모두 비울 수 있다. 상세내용·이미지·일정은 지금처럼 등록한 뒤 탭에서 쓰므로 담지 않는다.
- **등록 전 / 등록됨**: 임시저장으로 상품을 등록하면([`draftId`](#a-11-상품-등록--post-apiadminproducts)) 만든 상품 번호(`productId`)가 이어진다. 이어진 임시저장은 목록에서 빠지고, 덮어쓰기·버리기를 할 수 없다(`409`). 같은 임시저장으로 상품이 둘 생기지 않는다.
- **관리자는 모두 같은 임시저장을 본다**(MVP는 권한이 하나 — A-48은 P2).

**저장할 때 검사**(만들기·덮어쓰기)

- 등록 요청의 검사에서 「반드시 넣기」만 뺀 것이다. 넣은 칸만 본다.
  - 길이: `productCode` 30자, `name` 200자, `summary` 300자, `countryRegion` 100자까지.
  - 범위: `nights` 0 이상, `days`·`defaultMinPax`·`defaultMaxPax` 1 이상, `depositAmount` 0 이상, `depositRate` 1~100, `balanceDueDays` 0 이상.
  - 코드 값: `productType`·`regionType`·`depositType`은 등록과 같고, `status`는 `DRAFT`·`ON_SALE`만.
  - `categoryId`가 있으면 그 카테고리가 있어야 한다(열어 둔 화면에서 그사이 지워진 카테고리를 보내도 `500`이 나지 않게).
- 칸끼리 맞추는 검사(최소 ≤ 최대 인원, 정액·비율 예약금 짝)는 하지 않는다. 예약금 방식만 골라 둔 임시저장도 저장된다. 이 검사는 등록할 때 한다.
- 글 칸(`productCode`·`name`·`summary`·`countryRegion`)은 앞뒤 빈칸을 지우고, 지운 뒤 비면 `null`로 둔다.
- 화면은 폼의 18칸을 모두 보내고 비운 칸은 `null`로 보낸다([README.md](README.md) 3.4). 빠진 칸은 `null`로 본다 — 덮어쓰기에서는 그 칸이 빈다.
- 칸별 오류는 `400 INVALID_INPUT`의 `fieldErrors`(칸 이름은 요청 칸 이름).

**쓰기는 모두 행을 잠가 읽는다**(등록·덮어쓰기·버리기)

- 세 쓰기는 같은 잠금 조회(`PESSIMISTIC_WRITE`, 본보기 `DepartureRepository.findByIdForUpdate`)로 임시저장 행을 먼저 읽고, 잠근 뒤 다시 읽는다(같은 트랜잭션에서 먼저 읽어 둔 객체에 옛 `productId`가 남지 않게 — 본보기 `DepartureSeatService`의 `lock`).
- 그래서 같은 임시저장으로 동시에 등록하거나 등록과 덮어쓰기·버리기가 겹쳐도 하나씩 차례로 처리된다. 「조회해 보고 → 저장」으로는 둘 다 통과한다([AGENTS.md](../../AGENTS.md) 「핵심 로직」).
- 없으면 `404 PRODUCT_DRAFT_NOT_FOUND`, 이미 등록됐으면 `409 PRODUCT_DRAFT_REGISTERED`.
- 알아 둘 것: 임시저장으로 등록하는 순간 다른 관리자가 같은 카테고리를 지우면 DB가 한쪽을 교착 오류로 되돌릴 수 있다. 데이터는 깨지지 않고 다시 하면 맞게 되어 따로 막지 않는다(#155).

**오류 코드**

| HTTP | `error.code` | 언제 · 화면이 하는 일 |
|---|---|---|
| 404 | `PRODUCT_DRAFT_NOT_FOUND` | 없는 임시저장(그사이 다른 관리자가 버림). 안내를 보이고 목록을 다시 불러온다. |
| 409 | `PRODUCT_DRAFT_REGISTERED` | 이미 등록된 임시저장. [임시저장 열기](#a-11-임시저장-열기--get-apiadminproduct-draftsid)의 `productId`로 그 상품의 수정 화면으로 가는 안내를 보인다. |

- 서버 시험에서 볼 것은 #155 5절(같은 임시저장 두 번·동시에 두 번 등록, 등록된 건 덮어쓰기·버리기, 먼저 읽은 뒤 잠그기, 저장 검사, 카테고리 삭제).

### A-11 임시저장 목록 — `GET /api/admin/product-drafts`

| 항목 | 값 |
|---|---|
| 화면 | A-11 등록 화면의 「임시저장 불러오기」 창 |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 등록 전 임시저장만 돌려준다. 언제나 최근 수정 먼저(`updatedAt` 내림차순, 같으면 `id` 내림차순)이고 `sort`는 받지 않는다.

**요청** (주소 뒤 값): `page`, `size`([README.md](README.md) 3.5).

**응답 `data`**: `PagedModel<AdminProductDraftListItem>`

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 임시저장 번호 |
| `productCode` | 문자열? | |
| `name` | 문자열? | |
| `categoryPath` | 문자열? | 상위 › 하위 이름(`국내여행 › 제주`). [A-10 상품 목록](#a-10-상품-목록--get-apiadminproducts)과 같다 |
| `updatedAt` | 날짜+시각 | 마지막으로 저장한 때 |

```json
{
  "content": [
    { "id": 3, "productCode": null, "name": "제주 겨울 오름 3일", "categoryPath": "국내여행 › 제주", "updatedAt": "2026-12-09T10:20:00+09:00" },
    { "id": 1, "productCode": "SE-NEW-01", "name": null, "categoryPath": null, "updatedAt": "2026-12-08T17:05:00+09:00" }
  ],
  "page": { "size": 20, "number": 0, "totalElements": 2, "totalPages": 1 }
}
```

**오류**: 없음

### A-11 임시저장 만들기 — `POST /api/admin/product-drafts`

| 항목 | 값 |
|---|---|
| 화면 | A-11 등록 화면의 「임시저장」(처음 누를 때) |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 새 임시저장을 만든다. 검사는 [공통 규칙](#a-11-임시저장--공통-규칙)의 「저장할 때 검사」. 모두 비워도 저장된다.
- 만든 사람·수정한 사람은 로그인한 관리자, 시각은 서버가 정한다.
- 화면은 돌려받은 `id`를 들고 있다가 다음 「임시저장」부터 [덮어쓰기](#a-11-임시저장-덮어쓰기--put-apiadminproduct-draftsid)를 부른다.

**요청**

- 본문: `AdminProductDraftSaveRequest` (JSON). A-11 기본정보 18칸, 모두 `?`.

```json
{
  "productCode": null,
  "name": "제주 겨울 오름 3일",
  "summary": null,
  "categoryId": 12,
  "productType": "PACKAGE",
  "regionType": "DOMESTIC",
  "countryRegion": null,
  "nights": 2,
  "days": 3,
  "defaultMinPax": 4,
  "defaultMaxPax": null,
  "depositType": "FIXED",
  "depositAmount": null,
  "depositRate": null,
  "balanceDueDays": null,
  "status": "DRAFT",
  "visible": false,
  "displayOrder": null
}
```

**응답 `data`**: `AdminProductDraftSaveResponse` (성공 `200`)

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 임시저장 번호 |
| `updatedAt` | 날짜+시각 | 저장한 때. 화면에 「10:20에 임시저장함」처럼 보인다 |

```json
{ "id": 3, "updatedAt": "2026-12-09T10:20:00+09:00" }
```

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 길이·범위·코드 값, 없는 `categoryId`. `fieldErrors`를 입력칸 아래에 표시한다. |

### A-11 임시저장 열기 — `GET /api/admin/product-drafts/{id}`

| 항목 | 값 |
|---|---|
| 화면 | A-11 등록 화면 — 「임시저장 불러오기」 창에서 고른 뒤 |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 임시저장 하나를 읽어 등록 폼을 채운다. 등록된 임시저장도 읽을 수 있다(`productId`가 차 있다 — 화면은 그 상품의 수정 화면으로 보낸다).

**요청**

- 주소: `id` (양의 정수, 필수).

**응답 `data`**: `AdminProductDraftResponse` (성공 `200`)

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 임시저장 번호 |
| 기본정보 18칸 | [A-11 등록 요청](#a-11-상품-등록--post-apiadminproducts)과 같은 칸 이름·형식, 모두 `?` | 저장한 값. 비운 칸은 `null` |
| `productId` | 정수? | 이 임시저장으로 등록한 상품 번호. 등록 전이면 `null` |
| `updatedAt` | 날짜+시각 | 마지막으로 저장한 때 |

```json
{
  "id": 3,
  "productCode": null,
  "name": "제주 겨울 오름 3일",
  "summary": null,
  "categoryId": 12,
  "productType": "PACKAGE",
  "regionType": "DOMESTIC",
  "countryRegion": null,
  "nights": 2,
  "days": 3,
  "defaultMinPax": 4,
  "defaultMaxPax": null,
  "depositType": "FIXED",
  "depositAmount": null,
  "depositRate": null,
  "balanceDueDays": null,
  "status": "DRAFT",
  "visible": false,
  "displayOrder": null,
  "productId": null,
  "updatedAt": "2026-12-09T10:20:00+09:00"
}
```

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 404 | `PRODUCT_DRAFT_NOT_FOUND` | 그사이 버려진 임시저장. 안내를 보이고 목록을 다시 불러온다. |

### A-11 임시저장 덮어쓰기 — `PUT /api/admin/product-drafts/{id}`

| 항목 | 값 |
|---|---|
| 화면 | A-11 등록 화면의 「임시저장」(두 번째부터, 또는 불러온 임시저장에서) |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 같은 임시저장의 18칸을 통째로 바꾼다. 검사는 만들기와 같다. 수정한 사람·시각을 바꾼다.
- 행을 잠가 읽고, 등록된 임시저장이면 바꾸지 않는다([공통 규칙](#a-11-임시저장--공통-규칙)). 잠그지 않으면 등록이 끝난 사이에 덮어쓰기가 `productId`를 다시 비워 등록된 건이 목록에 다시 나온다.
- 두 관리자가 같은 임시저장을 고치면 나중에 저장한 값이 남는다 [가정].

**요청**

- 주소: `id` (양의 정수, 필수).
- 본문: 만들기와 같은 `AdminProductDraftSaveRequest`.

**응답 `data`**: `AdminProductDraftSaveResponse` (성공 `200`) — 만들기와 같다.

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 만들기와 같다. |
| 404 | `PRODUCT_DRAFT_NOT_FOUND` | 그사이 버려진 임시저장. 「새로 임시저장」할 수 있게 들고 있던 `id`를 비운다. |
| 409 | `PRODUCT_DRAFT_REGISTERED` | 이미 등록된 임시저장. 공통 규칙의 오류 코드대로 상품 수정 화면으로 가는 안내를 보인다. |

### A-11 임시저장 버리기 — `DELETE /api/admin/product-drafts/{id}`

| 항목 | 값 |
|---|---|
| 화면 | A-11 「임시저장 불러오기」 창의 「버리기」 |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 등록 전 임시저장을 지운다. 임시저장은 운영 데이터가 아니라 행을 지운다([README.md](README.md) 3.2 `DELETE`).
- 행을 잠가 읽고, 등록된 임시저장은 지우지 않는다(상품과의 연결이 남아야 같은 임시저장으로 다시 등록해도 상품이 하나다).

**요청**

- 주소: `id` (양의 정수, 필수).

**응답 `data`**: `null` (성공 `200`)

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 404 | `PRODUCT_DRAFT_NOT_FOUND` | 이미 버려졌다. 목록을 다시 불러온다. |
| 409 | `PRODUCT_DRAFT_REGISTERED` | 그사이 등록됐다. 목록을 다시 불러온다(목록에서 빠진다). |

### A-12 상품 상세내용 수정 — `PUT /api/admin/products/{id}/detail`

| 항목 | 값 |
|---|---|
| 화면 | A-12 상세내용 |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 상품 번호로 상세내용 여섯 칸을 저장하고 수정자·수정 시각을 갱신한다. A-11 기본정보, 이미지, 일차별 일정, 출발건은 유지한다.
- 서버는 1장의 공통 규칙에 따라 HTML을 걸러 저장한다. 거른 뒤 앞뒤 빈칸을 지우고, 남는 것이 없으면 `null`로 저장한다(빈 편집기는 `''`를 보낸다).
- 기본정보(A-11)와 상세내용을 두 관리자가 동시에 저장해도 서로의 칸을 옛 값으로 되돌리지 않는다(각자 바꾼 칸만 쓴다).

**요청**

- 주소: `id` (양의 정수, 필수).
- 본문: `ProductDetailUpdateRequest` (JSON). 상세내용 폼의 여섯 칸을 모두 보낸다. 비울 칸은 `null`을 보낸다. 값은 비울 수 있지만 칸은 빼지 않는다([README.md](README.md) 3.4) — 칸이 하나라도 빠지면 `400`이고 아무것도 바꾸지 않는다(빠진 칸을 비우는 것으로 읽지 않는다).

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
| 409 | `PRODUCT_INVALID_STATUS` [제안] | 보관 상품이다. 보관을 풀어야 저장할 수 있다. |

### A-13 이미지 목록 — `GET /api/admin/products/{id}/images`
- [제안] #226. 기본정보를 저장한 상품의 관리자 전용 API 네 개는 모두 성공하면 `200`과 현재 목록(`AdminProductImageResponse[]`)을 돌려준다. 상품이 없으면 `404 PRODUCT_NOT_FOUND`다. 보관 상품은 조회만 가능하다(`409 PRODUCT_INVALID_STATUS`, #227 [제안]). 변경할 때는 상품 행을 잠근 뒤 사진을 읽고 상품 수정자와 수정 시각도 기록한다.
- 대표(`THUMBNAIL`) 다음에 상세(`GALLERY`)를 표시 순서대로 보낸다. 사진이 없으면 `[]`다. 한 장은 `{ id, imageType, fileUrl, altText, displayOrder }`다. 번호와 순서는 정수, 주소와 대체 글은 문자열이다. 대체 글이 `null`이면 고객 화면은 상품명을 쓴다.

### A-13 이미지 올리기 — `POST /api/admin/products/{id}/images`
- [제안] `multipart/form-data`의 `file`로 한 장씩 받는다. 여러 장은 화면에서 차례로 보내며 실패한 장에 오류를 표시하고 계속한다. 대표가 없으면 대표로, 있으면 상세 맨 뒤에 넣는다. 상세 30장 [가정] 초과는 `400 INVALID_INPUT`(칸 `images`)이다.
- [파일 공통 규칙](README.md#37-파일-올리기와-그림-주소)에 따라 JPEG·PNG·WebP만 받는다. 10MB 초과는 `413 FILE_TOO_LARGE`, 확장자와 내용이 다르거나 미지원 형식이면 `400 INVALID_IMAGE`다. 한 장마다 트랜잭션 밖에서 파일을 새로 저장하고 DB에 넣지 못하면 그 파일을 지운다.

### A-13 이미지 배치 저장 — `PUT /api/admin/products/{id}/images`
- [제안] #226의 배열 본문을 편집 전 목록(`base`)과 저장할 목록(`images`)으로 바꾼다. 예를 들어 대체 글만 바꾸면 `{ "base": [{ "id": 42, "imageType": "THUMBNAIL", "altText": null }], "images": [{ "id": 42, "imageType": "THUMBNAIL", "altText": "제주 해안" }] }`를 보낸다.
- 상품을 잠근 뒤 읽은 사진의 번호·순서·종류·대체 글이 `base`와 다르면 저장하지 않고 `409 PRODUCT_IMAGES_CHANGED`를 보낸다. 화면은 편집본을 유지하고 다시 불러오기를 안내한다.
- 두 목록과 각 사진의 `altText`는 필수다. `images`에는 현재 사진을 하나씩 모두 담는다. 대표는 0~1장, 상세는 최대 30장 [가정]이다. 순서는 종류별로 1부터 다시 매긴다. 대체 글은 앞뒤 공백을 지운 뒤 200자까지며 비우면 `null`이다. 누락·위반은 `400 INVALID_INPUT`(목록 검증 오류 칸 `images`)이다.

### A-13 이미지 지우기 — `DELETE /api/admin/products/{id}/images/{imageId}`
- [제안] 선택한 사진을 바로 지운다. 해당 상품의 사진이 아니면 `404 PRODUCT_IMAGE_NOT_FOUND`다. 대표를 지워도 다른 사진을 대표로 지정하지 않는다. 커밋 뒤에만 `/files/` 아래 파일을 지우고 실패하면 로그를 남긴다. 다른 주소는 행만 지운다.

### A-14 일정 조회 — `GET /api/admin/products/{id}/itineraries`

| 항목 | 값 |
|---|---|
| 화면 | A-14 일정 |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 일정 탭을 열 때 상품의 일차별 일정을 `dayNo` 오름차순으로 모두 읽는다. 모든 판매상태와 노출 여부의 상품을 읽을 수 있다.
- 일정이 없으면 빈 목록 `[]`을 돌려준다.

**요청**

- 주소: `id` (양의 정수, 필수).

**응답 `data`**: `AdminItineraryResponse[]` (개수가 정해진 목록 → 배열, 성공 `200`)

| 칸 | 형식 | 설명 |
|---|---|---|
| `dayNo` | 정수 | 1, 2, 3 … |
| `title` | 문자열 | "김포 → 제주, 성산" |
| `contentHtml` | HTML? | 그날 일정 |
| `hotel` | 문자열? | 숙소 |
| `mealBreakfast` | 문자열? | 아침 (포함·불포함·현지식 같은 글) |
| `mealLunch` | 문자열? | 점심 |
| `mealDinner` | 문자열? | 저녁 |

```json
[
  {
    "dayNo": 1,
    "title": "김포 → 제주, 성산",
    "contentHtml": "<p>제주 도착 후 성산일출봉에 오르고 섭지코지를 걷습니다.</p>",
    "hotel": "성산 바다호텔 또는 동급",
    "mealBreakfast": "불포함",
    "mealLunch": "고기국수",
    "mealDinner": "흑돼지 구이"
  },
  {
    "dayNo": 2,
    "title": "우도",
    "contentHtml": null,
    "hotel": null,
    "mealBreakfast": "호텔식",
    "mealLunch": null,
    "mealDinner": null
  }
]
```

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 404 | `PRODUCT_NOT_FOUND` | 상품이 없다는 안내를 표시하고 상품 목록으로 돌아갈 수 있게 한다. |

### A-14 일정 저장 — `PUT /api/admin/products/{id}/itineraries`

| 항목 | 값 |
|---|---|
| 화면 | A-14 일정 |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 일정 탭의 모든 일차를 한 번에 저장한다(통째로 바꾸기). 화면의 순서 바꾸기(↑·↓)·일차 추가·삭제는 「저장」을 누를 때 함께 반영된다 [가정: 제안].
- 화면이 보낸 순서대로 서버가 `dayNo`를 1부터 다시 매긴다. 화면은 `dayNo`를 보내지 않는다.
- 보내지 않은 일차는 지운다. 빈 목록을 보내면 일정을 모두 지운다.
- 기존 일차 지우기, 새 일차 넣기, 상품 수정자·수정 시각 갱신을 한 트랜잭션으로 한다. 중간에 실패하면 모두 되돌려 이전 일정이 그대로 남는다.
- 일차 수가 상품의 박/일과 달라도 막지 않는다 [가정].
- A-11 기본정보, A-12 상세내용, 이미지, 출발건은 유지한다. 상품의 수정자·수정 시각을 갱신한다 [가정: A-10 목록의 수정 시각에 일정 수정도 보인다].
- `contentHtml`은 1장의 공통 규칙에 따라 걸러 저장한다. 화면의 내용 칸은 리치텍스트 편집기로 쓴다(#145).
- `title` 말고 다른 칸(`contentHtml`·`hotel`·`meal…`)은 앞뒤 빈칸을 지우고, 지운 뒤 비면 `null`로 저장한다(거른 뒤 빈 `contentHtml`도).
- 0 이하의 `id`는 없는 상품으로 보아 `404`다.

**요청**

- 주소: `id` (양의 정수, 필수).
- 본문: `AdminItinerarySaveRequest` (JSON).

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `days` | 목록 | ✓ | 1일차부터 차례대로. 빈 목록이면 일정을 모두 지운다 |
| `days[].title` | 문자열 | ✓ | 200자까지. 앞뒤 빈칸을 지운 뒤 비면 오류 |
| `days[].contentHtml` | HTML? | | 그날 일정 |
| `days[].hotel` | 문자열? | | 200자까지 |
| `days[].mealBreakfast` | 문자열? | | 100자까지 |
| `days[].mealLunch` | 문자열? | | 100자까지 |
| `days[].mealDinner` | 문자열? | | 100자까지 |

```json
{
  "days": [
    {
      "title": "김포 → 제주, 성산",
      "contentHtml": "<p>제주 도착 후 성산일출봉에 오르고 섭지코지를 걷습니다.</p>",
      "hotel": "성산 바다호텔 또는 동급",
      "mealBreakfast": "불포함",
      "mealLunch": "고기국수",
      "mealDinner": "흑돼지 구이"
    },
    {
      "title": "우도",
      "contentHtml": null,
      "hotel": null,
      "mealBreakfast": "호텔식",
      "mealLunch": null,
      "mealDinner": null
    }
  ]
}
```

**응답 `data`**: `AdminItineraryResponse[]` (성공 `200`)

저장한 뒤의 일정을 [일정 조회](#a-14-일정-조회--get-apiadminproductsiditineraries)와 같은 모양으로 돌려준다. 화면은 이 값으로 일차 번호를 다시 그린다.

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 누락·길이 오류를 `fieldErrors`의 해당 칸에 표시한다(칸 이름은 `days[1].title` 모양. 번호는 0부터 센다 — `days[0]`이 1일차). |
| 404 | `PRODUCT_NOT_FOUND` | 상품이 없다는 안내를 표시하고 상품 목록으로 돌아갈 수 있게 한다. |
| 409 | `PRODUCT_INVALID_STATUS` [제안] | 보관 상품이다. 보관을 풀어야 저장할 수 있다. |

### A-15 1인실 옵션 조회·저장

관리자가 기본정보를 저장한 상품에서 `GET`·`PUT /api/admin/products/{id}/single-room-option`을 호출한다. `id`는 양의 정수 상품 ID다. 관리자 권한과 CSRF는 [API 공통 규칙](README.md)을 따른다.

| 메서드 | 성공 응답 | 동작 |
|---|---|---|
| `GET` | `200` · `AdminSingleRoomOption` 또는 `data: null` | 숨긴 옵션과 보관 상품의 옵션도 조회한다. 상품은 있고 옵션을 설정한 적이 없으면 `null`을 돌려준다. |
| `PUT` | `200` · `AdminSingleRoomOption` | 최초에는 옵션을 한 개 만들고 이후에는 같은 옵션 ID로 갱신한다. 숨겨도 행을 보존한다. |

**`PUT` 요청 본문**

| 칸 | 형식 | 검증 |
|---|---|---|
| `name` | 문자열 | 필수. 앞뒤 공백을 지운 뒤 1~50자 |
| `price` | 금액 | 필수. 1명·전체 일정 기준으로 0원 이상 100,000,000원 이하의 원 단위 정수. 1원이라도 초과하면 `400 INVALID_INPUT`의 `price` 필드 오류를 돌려준다. 옵션을 포함한 예약 총액은 [예약 API 1.5](reservation.md#15-결제-방식과-금액)의 상한을 적용한다. |
| `visible` | 참/거짓 | 필수. 첫 설정 화면과 DB의 기본값은 `true`다. 관리자가 노출을 끄면 `false`를 보낸다. |

**성공 응답 `data` 예시**

```json
{ "optionId": 12, "name": "1인실 추가", "price": 50000, "visible": true }
```

| HTTP | 코드 | 언제 · 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 잘못된 상품 ID 또는 요청 값. 폼의 해당 칸에 오류를 표시한다. |
| 404 | `PRODUCT_NOT_FOUND` | 상품이 없다. 상품 목록으로 돌아가도록 안내한다. |
| 409 | `PRODUCT_INVALID_STATUS` | `PUT`으로 보관 상품을 수정하려고 했다. 입력을 유지하고 상품 상태를 확인하도록 안내한다. |

저장 트랜잭션에서 먼저 상품 행을 잠그고 보관 상태와 옵션 유무를 확인한다. `PRODUCT_OPTION`의 `(product_id, option_type)` 고유 제약으로 상품당 `SINGLE_ROOM` 한 행을 보장한다. [DB 협의 #141](https://github.com/fds213/ieum-tour-team/issues/141)

상품과 예약 영역은 공개 옵션을 읽을 때 `ProductOptionService.findSingleRoomOption(productId)`를 사용한다. 고객은 C-04에서 고르고, C-10이 넘겨받은 값을 다시 확인해 신청과 함께 저장한다.

### A-10, A-16 카테고리 — `GET /api/admin/categories`

| 화면 | A-10 (카테고리로 찾기), A-16 (카테고리 관리) |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 모든 카테고리(숨김 포함)를 2단계 나무 모양으로 돌려준다. 같은 단계는 노출순서 오름차순, 같으면 `id` 오름차순.
- 고치는 API는 아래 A-16 등록·수정·순서 바꾸기·삭제다.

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

### A-16 카테고리 등록 — `POST /api/admin/categories`

| 항목 | 값 |
|---|---|
| 화면 | A-16 카테고리 관리 (「+ 최상위 추가」·「+ 하위 추가」) |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 카테고리 하나를 만든다. `parentId`가 비면 최상위, 있으면 그 아래 하위 카테고리다.
- **2단계까지**: `parentId`는 최상위 카테고리(자기 상위가 없는 것)여야 한다.
- 새 카테고리는 같은 단계의 맨 뒤에 붙는다(노출순서 = 같은 단계의 가장 큰 값 + 1). 순서는 [순서 바꾸기](#a-16-카테고리-순서-바꾸기--patch-apiadmincategoriesorder)로 고친다.
- 같은 단계에 같은 이름이 있어도 막지 않는다 [가정].

**요청**

- 본문: `AdminCategorySaveRequest` (JSON).

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `name` | 문자열 | ✓ | 50자까지. 앞뒤 빈칸을 지운 뒤 비면 오류 |
| `parentId` | 정수? | ✓ | 상위 카테고리. 최상위면 `null`. 값은 비울 수 있지만 칸은 빼지 않는다([README.md](README.md) 3.4) — 칸이 빠지면 `400` |
| `visible` | 참/거짓 | ✓ | 고객 화면에 보일지 |

```json
{ "name": "남부", "parentId": 1, "visible": true }
```

**응답 `data`**: `AdminCategory` (성공 `200`)

[카테고리 읽기](#a-10-a-16-카테고리--get-apiadmincategories)의 한 칸과 같은 모양이다. 새 카테고리라 `children`은 `[]`다.

```json
{ "id": 15, "name": "남부", "visible": true, "displayOrder": 5, "children": [] }
```

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 누락·길이 오류, 없거나 하위인 `parentId`. `fieldErrors`의 해당 칸에 표시한다. `parentId` 칸 자체가 빠진 요청은 요청 모양 오류라 `fieldErrors`가 없다(화면 버그). |

### A-16 카테고리 수정 — `PUT /api/admin/categories/{id}`

| 항목 | 값 |
|---|---|
| 화면 | A-16 카테고리 관리 (수정 칸의 「저장」) |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 이름·상위·노출을 통째로 고친다. 요청 모양과 검사는 [등록](#a-16-카테고리-등록--post-apiadmincategories)과 같다.
- 상위가 그대로여도 `parentId`를 보낸다(최상위면 `null`). 이름만 고치려고 `parentId` 칸을 빼고 보내면 「최상위로 옮겨라」로 읽지 않고 `400 INVALID_INPUT`을 돌려준다 — 빠진 칸과 `null`을 같게 읽으면 하위 카테고리가 모르게 최상위로 올라간다.
- 자기 자신을 상위로 둘 수 없다. 하위 카테고리가 있는 카테고리는 다른 카테고리 아래로 옮길 수 없다(3단계가 된다).
- 상위를 바꾸면 새 단계의 맨 뒤로 간다. 상위가 그대로면 노출순서는 바뀌지 않는다.
- 숨기면(`visible` 거짓) 고객 메뉴에서 빠진다. 상위를 숨기면 하위도 고객에게 보내지 않는다([C-50](#c-50-카테고리-메뉴--get-apicategories)). 달린 상품은 그대로다.

**요청**

- 주소: `id` (양의 정수, 필수).
- 본문: `AdminCategorySaveRequest` — 등록과 같다.

**응답 `data`**: `AdminCategory` (성공 `200`) — 고친 뒤의 카테고리. 하위가 있으면 `children`에 함께 담는다.

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 등록과 같은 검사(`parentId` 칸이 빠진 요청 포함), 그리고 자기 자신이나 3단계가 되는 `parentId`. `fieldErrors`의 해당 칸에 표시한다. |
| 404 | `CATEGORY_NOT_FOUND` | 카테고리가 없다는 안내를 보이고 나무를 다시 불러온다. |

### A-16 카테고리 순서 바꾸기 — `PATCH /api/admin/categories/order`

| 항목 | 값 |
|---|---|
| 화면 | A-16 카테고리 관리 (나무에서 끌어 놓기) |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 한 단계(같은 상위 아래, 또는 최상위끼리) 안의 순서를 바꾼다. 화면은 끌어 놓은 뒤 그 단계의 카테고리 번호를 모두 새 순서대로 보낸다.
- 화면이 보낸 순서대로 서버가 노출순서를 1부터 다시 매긴다.
- 보낸 번호들이 그 단계의 카테고리와 정확히 같아야 한다(빠지거나 남는 번호, 다른 단계의 번호가 있으면 오류). 다른 단계로 옮기는 것은 [수정](#a-16-카테고리-수정--put-apiadmincategoriesid)의 `parentId`로 한다.

**요청**

- 본문: `AdminCategoryOrderRequest` (JSON).

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `parentId` | 정수? | | 순서를 바꿀 단계의 상위. 비면 최상위끼리 |
| `categoryIds` | 목록(정수) | ✓ | 그 단계의 카테고리 번호를 새 순서대로 모두 |

```json
{ "parentId": 1, "categoryIds": [12, 11, 13, 14, 15] }
```

**응답 `data`**: `AdminCategory[]` (성공 `200`) — 바뀐 뒤의 전체 나무. [카테고리 읽기](#a-10-a-16-카테고리--get-apiadmincategories)와 같은 모양이다.

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 400 | `INVALID_INPUT` | 보낸 번호가 그 단계와 맞지 않는다(다른 관리자가 그사이 바꿨을 수 있다). 안내를 보이고 나무를 다시 불러온다. |

### A-16 카테고리 삭제 — `DELETE /api/admin/categories/{id}`

| 항목 | 값 |
|---|---|
| 화면 | A-16 카테고리 관리 (수정 칸의 「삭제」) |
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 쓰이지 않는 카테고리만 지운다. 하위 카테고리가 있거나, 판매상태·노출과 상관없이 상품이 하나라도 달려 있으면 지우지 않는다 [가정: 제안 — `docs/ui/admin.md` A-16]. 쓰이는 카테고리를 고객에게서 감추려면 숨긴다(`visible` 거짓).
- 카테고리는 운영 데이터(상품·출발건·예약·결제·환불)가 아니라 행을 지운다([README.md](README.md) 3.2 `DELETE`).

**요청**

- 주소: `id` (양의 정수, 필수).

**응답 `data`**: `null` (성공 `200`)

**오류와 화면 처리**

| HTTP | `error.code` | 화면 동작 |
|---|---|---|
| 404 | `CATEGORY_NOT_FOUND` | 카테고리가 없다는 안내를 보이고 나무를 다시 불러온다. |
| 409 | `CATEGORY_IN_USE` | "하위 카테고리나 상품이 있어 지울 수 없습니다. 숨기기를 쓰세요."처럼 서버 문장을 보인다. |

### A-20 출발일 목록 — `GET /api/admin/departures`

| 화면 | A-20 (출발일관리 — 목록 보기) |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 한 상품의 한 달 치 출발건을 **상태와 상관없이 모두**(준비중·행사취소·출발일이 지난 것 포함) 출발일 → 시작 시각(없는 것 먼저) → `id` 순으로 돌려준다.
- 화면에는 지금 목록 보기만 있다. 달력 보기를 만들면 같은 응답으로 날짜 칸마다 출발건의 상태와 `reservedPax`/`maxPax`를 보인다.
- `remainingPax`·`bookable`은 서버가 1장의 규칙으로 계산해 보낸다. 이때 상품의 판매상태·노출은 따지지 않는다(A-10과 같다).
- **자동 마감 표시**: 상태가 `OPEN`·`GUARANTEED`인데 `bookable`이 거짓이면 화면은 "예약마감"과 그 이유를 보인다. 이유는 `remainingPax`가 0이면 "정원 참 — 자동", 아니면 "마감일시 지남 — 자동"이다. 상태 칸은 바꾸지 않는다([user-flow.md](../user-flow.md) 4.3).
- **출발완료**: 출발일이 오늘(한국 날짜)보다 앞이고 칸 값이 `OPEN`·`GUARANTEED`·`CLOSED`인 출발건은 `status`를 `DEPARTED`로 보고 거르고 돌려준다([erd.md](../erd.md) 3.5). `READY`·`CANCELLED`는 떠난 적이 없으므로 출발일이 지나도 칸 값 그대로다. 출발완료는 자동 마감보다 먼저 보인다.
- 정원이 차서 자동 마감된 줄(`remainingPax` 0)에는 「정원 늘리기」 단추도 보인다. 누르면 수정 양식(A-21)으로 간다.
- 「상태 바꾸기」 단추는 [`PATCH …/status`](#a-20-출발건-상태-바꾸기--patch-apiadmindeparturesidstatus)를 부른다. 단추는 그 상태에서 갈 수 있는 상태만 보인다.

**요청** (주소 뒤 값)

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `productId` | 정수 | ✓ | 상품 `id`. 판매상태·노출과 상관없이 모든 상품 |
| `month` | 달 | ✓ | 출발일이 이 달인 출발건 |
| `status` | 코드(`READY`·`OPEN`·`GUARANTEED`·`CLOSED`·`CANCELLED`·`DEPARTED`) | | 여럿이면 같은 이름을 여러 번. 그중 하나인 출발건. 출발일이 지난 `OPEN`·`GUARANTEED`·`CLOSED`는 `DEPARTED`로 보고 거른다 |

**응답 `data`**: `AdminDepartureListItem[]` (한 상품의 한 달 치 → 배열, [README.md](README.md) 3.5)

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 출발건 `id` |
| `departureCode` | 문자열? | 표시용 행사코드 |
| `departureDate` | 날짜 | |
| `returnDate` | 날짜 | |
| `startTime` | 시각? | 출발건의 시작 시각(선택) [가정] |
| `flightInfo` | 문자열? | 항공편(자유 글). 표의 「가는 편」 칸에 보인다 |
| `status` | 코드(`READY`·`OPEN`·`GUARANTEED`·`CLOSED`·`CANCELLED`·`DEPARTED`) | 출발건상태. 출발일이 지난 `OPEN`·`GUARANTEED`·`CLOSED`는 `DEPARTED` |
| `reservedPax` | 정수 | 예약 인원 |
| `minPax` | 정수 | 최소 출발 인원 |
| `maxPax` | 정수? | 정원. 비면 인원 제한 없음 |
| `remainingPax` | 정수? | 남은 자리(1장). 인원 제한 없음이면 `null` |
| `bookable` | 참/거짓 | 예약할 수 있는 출발건인지(1장). 상품의 판매상태·노출은 따지지 않는다 |
| `adultPrice` | 금액 | 성인 1인 가격(언제나 있다 — A-21) |
| `bookingDeadline` | 날짜+시각? | 예약 마감 일시. 비면 출발일 전날까지 [가정] |

```json
[
  {
    "id": 301,
    "departureCode": null,
    "departureDate": "2026-12-03",
    "returnDate": "2026-12-05",
    "startTime": null,
    "flightInfo": "김포 07:30 → 제주 08:40",
    "status": "OPEN",
    "reservedPax": 6,
    "minPax": 8,
    "maxPax": 20,
    "remainingPax": 14,
    "bookable": true,
    "adultPrice": 489000,
    "bookingDeadline": "2026-12-02T23:59:00+09:00"
  },
  {
    "id": 303,
    "departureCode": null,
    "departureDate": "2026-12-24",
    "returnDate": "2026-12-26",
    "startTime": null,
    "flightInfo": "김포 07:30 → 제주 08:40",
    "status": "OPEN",
    "reservedPax": 20,
    "minPax": 8,
    "maxPax": 20,
    "remainingPax": 0,
    "bookable": false,
    "adultPrice": 549000,
    "bookingDeadline": "2026-12-23T23:59:00+09:00"
  }
]
```

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 404 | `PRODUCT_NOT_FOUND` | 상품이 없다. 상품 고르기로 돌아간다 |

### A-20 출발건 상태 바꾸기 — `PATCH /api/admin/departures/{id}/status`

| 화면 | A-20 (상태 바꾸기 단추), A-23 (출발확정·마감 단추) |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 출발건상태를 [user-flow.md](../user-flow.md) 4.3이 허용한 방향으로만 바꾼다. 모객 시작·출발확정·마감·다시 열기는 이 API에서, 행사취소는 A-24에서 처리한다.
- 이 API로 바꿀 수 있는 것:

| 지금 | 바꿀 수 있는 상태 | 화면 단추 |
|---|---|---|
| `READY` | `OPEN` | 모객 시작 |
| `OPEN` | `GUARANTEED`, `CLOSED` | 출발확정, 마감 |
| `GUARANTEED` | `CLOSED` | 마감 |
| `CLOSED` | `OPEN`, `GUARANTEED` | 다시 열기(관리자가 고른다 — 닫기 전 상태는 저장하지 않는다) |

- `CANCELLED`(행사취소)로는 이 API로 바꾸지 않는다. 소속 예약을 함께 취소해야 하므로 A-24(`POST /api/admin/departures/{id}/cancel`)로만 간다. `DEPARTED`는 칸에 저장하지 않고, 출발일이 지났는지 읽을 때 계산한다([erd.md](../erd.md) 3.5).
- 출발일이 지난 출발건은 바꿀 수 없다(`409 DEPARTURE_INVALID_STATUS`). 화면에 `READY`·`CANCELLED`로 보이는 지난 출발건도 같다.
- 출발건을 잠금 조회(`@Lock(PESSIMISTIC_WRITE)`, 좌석 잡기와 같은 조회)로 읽은 뒤, 지금 상태가 `fromStatus`와 같은지와 그 방향으로 갈 수 있는지 확인하고 바꾼다. 다른 관리자가 먼저 바꿨으면 `409`다.
- 출발확정은 최소인원에 닿아도 자동으로 하지 않고 관리자가 누른다([user-flow.md](../user-flow.md) 3장 [가정]). 최소인원에 못 미쳐도 누를 수 있다 [가정: 제안 — 발권 판단은 사람이 한다].
- 같은 상태로 바꾸면(`OPEN` → `OPEN`) 허용하지 않는다.

**요청** (본문)

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `id` (주소) | 정수 | ✓ | 출발건 `id` |
| `fromStatus` | 코드 | ✓ | 화면이 본 지금 상태. 서버의 지금 상태와 다르면 `409` |
| `status` | 코드(`OPEN`·`GUARANTEED`·`CLOSED`) | ✓ | 바꿀 상태 |

```json
{ "fromStatus": "OPEN", "status": "GUARANTEED" }
```

**응답 `data`**: `null`. 화면은 목록을 다시 불러온다.

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 400 | `INVALID_INPUT` | `status`가 `OPEN`·`GUARANTEED`·`CLOSED`가 아니거나 `fromStatus`가 비었다 |
| 404 | `DEPARTURE_NOT_FOUND` | 출발건이 없다. 목록을 다시 불러온다 |
| 409 | `DEPARTURE_INVALID_STATUS` | 지금 상태가 `fromStatus`와 다르거나(다른 관리자가 먼저 바꿈) 그 상태로 갈 수 없다(출발일이 지난 출발건 포함). `error.message`를 보이고 목록을 다시 불러온다 |

### A-21 출발건 하나 — `GET /api/admin/departures/{id}`

| 화면 | A-21 (수정 양식 채우기), A-23 (출발건 칸) |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 출발건 하나의 모든 칸과 연령별 가격을 돌려준다. 수정 양식(A-21)이 이 값으로 칸을 채운다.
- A-23(출발건 상세·명단)도 출발건 칸은 이 주소로 읽는다. 여행자 명단·금액 합계([A-23 명단·합계](#a-23-출발건-명단합계--get-apiadmindeparturesidroster))와 예약 목록([A-23 예약 목록](#a-23-출발건-예약-목록--get-apiadmindeparturesidreservations))은 이 응답에 더하지 않고 따로 읽는다(#254).

**요청**

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `id` (주소) | 정수 | ✓ | 출발건 `id` |

**응답 `data`**: `AdminDeparture`

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | |
| `productId` | 정수 | |
| `productCode` | 문자열 | 화면 제목(「출발일 수정 — JJ-001 · 12.03」)에 쓴다 |
| `productName` | 문자열 | |
| `departureCode` | 문자열? | |
| `departureDate` | 날짜 | |
| `returnDate` | 날짜 | |
| `startTime` | 시각? | |
| `departurePlace` | 문자열? | |
| `flightInfo` | 문자열? | |
| `minPax` | 정수 | |
| `maxPax` | 정수? | 비면 인원 제한 없음 |
| `reservedPax` | 정수 | 바꿀 수 없다. 정원을 줄일 때 이보다 작게 고칠 수 없음을 화면이 미리 알린다 |
| `remainingPax` | 정수? | 인원 제한 없음이면 `null` |
| `bookable` | 참/거짓 | |
| `bookingDeadline` | 날짜+시각? | |
| `status` | 코드 | 수정 양식에서는 보이기만 한다. 바꾸는 것은 [`PATCH …/status`](#a-20-출발건-상태-바꾸기--patch-apiadmindeparturesidstatus)(행사취소는 [A-24](#a-24-출발건-행사취소--post-apiadmindeparturesidcancel)) |
| `adminNote` | 문자열? | 내부 메모. 고객 API에는 보내지 않는다 |
| `prices` | 목록 | 연령별 가격. `ADULT`·`CHILD`·`INFANT` 순. C-04 가격 모양(`ageType`·`price`·`ageRuleText`)에 `listPrice`(정가, 없으면 `null`)를 더한다 |
| `createdAt` | 날짜+시각 | |
| `updatedAt` | 날짜+시각 | |

```json
{
  "id": 301,
  "productId": 3,
  "productCode": "JJ-001",
  "productName": "제주 동쪽 오름과 우도 3일",
  "departureCode": null,
  "departureDate": "2026-12-03",
  "returnDate": "2026-12-05",
  "startTime": null,
  "departurePlace": "김포공항",
  "flightInfo": "김포 07:30 → 제주 08:40 (OZ8901) · 제주 19:40 → 김포 20:50",
  "minPax": 8,
  "maxPax": 20,
  "reservedPax": 6,
  "remainingPax": 14,
  "bookable": true,
  "bookingDeadline": "2026-12-02T23:59:00+09:00",
  "status": "OPEN",
  "adminNote": null,
  "prices": [
    { "ageType": "ADULT", "price": 489000, "listPrice": 529000, "ageRuleText": "만 12세 이상" },
    { "ageType": "CHILD", "price": 459000, "listPrice": null, "ageRuleText": "만 2-11세" },
    { "ageType": "INFANT", "price": 50000, "listPrice": null, "ageRuleText": "만 2세 미만" }
  ],
  "createdAt": "2026-11-20T10:00:00+09:00",
  "updatedAt": "2026-11-24T15:30:00+09:00"
}
```

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 404 | `DEPARTURE_NOT_FOUND` | 출발건이 없다. 목록(A-20)으로 돌아간다 |

### A-21 출발일 등록 — `POST /api/admin/departures`

| 화면 | A-21 (출발일 등록) |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 상품 하나에 출발건 하나와 그 연령별 가격을 함께 만든다. 출발건과 가격은 한 트랜잭션에 저장한다. 하나라도 실패하면 아무것도 저장하지 않는다.
- 상품의 판매상태·노출과 상관없이 등록할 수 있다. 판매중으로 바꾸기 전에 출발건을 미리 준비할 수 있게 한다.
- 첫 상태는 언제나 `READY`(준비중)다([user-flow.md](../user-flow.md) 4.3 「등록」). 모객은 [`PATCH …/status`](#a-20-출발건-상태-바꾸기--patch-apiadmindeparturesidstatus)로 연다.
- `reservedPax`는 0으로 시작한다. 관리자가 정하지 않는다([erd.md](../erd.md) 3.5).
- `bookingDeadline`을 비우면 서버가 **출발일 3일 전 23:59:59(한국 시간)**로 채워 저장한다(#91·#101). 출발일이 가까워 이 값이 이미 지났어도 그대로 저장한다 — 모객을 열면 「마감일시 지남 — 자동」으로 보인다. 화면이 저장 전에 경고를 보일지 [미확정].
- 양식을 처음 열면 화면이 상품의 기본 인원(`defaultMinPax`·`defaultMaxPax`)을 최소·최대 인원 칸에 미리 넣는다. 관리자는 고칠 수 있다([erd.md](../erd.md) 3.5). 기본 인원은 [상품 편집 조회](#a-11-상품-편집-조회--get-apiadminproductsid)로 읽는다.
- **입력 검사** (어기면 `400 INVALID_INPUT`, 칸별 이유는 `fieldErrors`)
  - `returnDate`는 `departureDate`와 같거나 뒤다.
  - `departureDate`는 오늘(한국 날짜)이거나 뒤다. [가정]
  - `minPax` ≥ 1. `maxPax`는 비울 수 있고(인원 제한 없음), 값이 있으면 `maxPax` ≥ `minPax`.
  - `bookingDeadline`은 출발일 0시(한국 시간)보다 앞이다. [가정]
  - `prices`에 `ADULT`가 꼭 하나 있다. 같은 `ageType`이 두 번 나오지 않는다.
  - 성인·아동·유아의 1인 판매가(`price`)는 0원부터 100,000,000원까지다([예약 API 1.5](reservation.md#15-결제-방식과-금액)). 1원이라도 넘으면 `400 INVALID_INPUT`이고 `fieldErrors`에 해당 칸(예: `prices[1].price`)을 담는다. 정가에는 이 상한을 적용하지 않는다.
  - `listPrice`를 넣었으면 `price`보다 크다(칸 이름 `prices[0].listPrice` 모양). 같으면 할인이 아니므로 비운다.
  - 비운 연령(아동·유아)은 `prices`에 넣지 않는다. 그 연령은 고객이 고를 수 없다(C-04).

**요청** (본문): `AdminDepartureSaveRequest`

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `productId` | 정수 | ✓ | 상품 `id` |
| `departureCode` | 문자열? | | 표시용 행사코드. 50자까지 |
| `departureDate` | 날짜 | ✓ | |
| `returnDate` | 날짜 | ✓ | 당일 상품이면 출발일과 같다 |
| `startTime` | 시각? | | 출발건의 시작 시각(선택) [가정]. 체험은 시간 회차 없이 날짜로 예약한다([requirements.md](../requirements.md) 4.3) |
| `departurePlace` | 문자열? | | 출발지. 100자까지 |
| `flightInfo` | 문자열? | | 항공편 자유 글. 300자까지 |
| `minPax` | 정수 | ✓ | |
| `maxPax` | 정수? | | 비우면(`null`) 인원 제한 없음 — 마감일시까지 계속 받는다(#110). 값이 있으면 1 이상 |
| `bookingDeadline` | 날짜+시각? | | 비우면 서버가 출발일 3일 전 23:59:59(한국 시간)로 채운다 |
| `adminNote` | 문자열? | | 내부 메모 |
| `prices` | 목록 | ✓ | 연령별 1인 가격 |
| `prices[].ageType` | 코드(`ADULT`·`CHILD`·`INFANT`) | ✓ | |
| `prices[].price` | 금액 | ✓ | 판매가(할인했으면 할인가) — 예약 총액에 쓰는 값. 0원 이상 100,000,000원 이하의 정수 |
| `prices[].listPrice` | 금액? | | 정가. 비우면 할인 없음. 있으면 `price`보다 크다. 금액 계산에는 쓰지 않는다 |
| `prices[].ageRuleText` | 문자열? | | "만 12세 이상" 같은 기준 글. 100자까지 |

```json
{
  "productId": 3,
  "departureCode": null,
  "departureDate": "2026-12-03",
  "returnDate": "2026-12-05",
  "startTime": null,
  "departurePlace": "김포공항",
  "flightInfo": "김포 07:30 → 제주 08:40 (OZ8901) · 제주 19:40 → 김포 20:50",
  "minPax": 8,
  "maxPax": 20,
  "bookingDeadline": null,
  "adminNote": null,
  "prices": [
    { "ageType": "ADULT", "price": 489000, "listPrice": 529000, "ageRuleText": "만 12세 이상" },
    { "ageType": "CHILD", "price": 459000, "listPrice": null, "ageRuleText": "만 2-11세" }
  ]
}
```

**응답 `data`**: 만든 출발건의 `id`

```json
{ "id": 305 }
```

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 400 | `INVALID_INPUT` | 입력 검사에 걸렸다. `fieldErrors`의 칸 옆에 이유를 보인다(가격 칸 이름은 `prices[1].price` 모양) |
| 404 | `PRODUCT_NOT_FOUND` | 상품이 없다 |

### A-21 출발일 수정 — `PUT /api/admin/departures/{id}`

| 화면 | A-21 (출발일 수정) |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 등록 양식 전체를 통째로 고친다. 연령별 가격도 보낸 목록으로 통째로 바꾼다(빠진 연령의 가격은 지운다).
- 본문은 등록과 같은 `AdminDepartureSaveRequest`이되, **`productId`는 받지 않는다**(보내면 무시한다). 출발건을 다른 상품으로 옮기지 않는다 [가정]. 상태는 수정 양식에서 보이기만 하고, [`PATCH …/status`](#a-20-출발건-상태-바꾸기--patch-apiadmindeparturesidstatus)로 바꾼다(행사취소는 [A-24](#a-24-출발건-행사취소--post-apiadmindeparturesidcancel)).
- 입력 검사는 등록과 같다. 연령별 1인 판매가가 100,000,000원을 넘으면 `400 INVALID_INPUT`이고 `fieldErrors`에 해당 칸(예: `prices[1].price`)을 담는다.
- 정원은 **줄일 때만** 예약 인원과 견준다: 새 `maxPax`가 지금 `maxPax`보다 작고 `reservedPax`보다도 작으면 `409 DEPARTURE_MAX_PAX_TOO_SMALL`. 비어 있던(인원 제한 없음) `maxPax`에 숫자를 넣는 것도 줄이는 것으로 보고, `maxPax`를 비우는 것은 줄이는 것이 아니다(#110). 관리자가 정원을 넘겨 받은 출발건(#91)도 정원을 그대로 두거나 늘리는 수정은 된다. 정원이 찬 출발건을 다시 열려면 정원을 늘린다([user-flow.md](../user-flow.md) 4.3).
- 마감일시를 비워 보내면 등록과 같은 기본값(출발일 3일 전 23:59:59)으로 채운다 [가정].
- 출발건을 잠금 조회(`@Lock(PESSIMISTIC_WRITE)`, 좌석 잡기와 같은 조회)로 읽은 뒤 검사하고 저장한다. 정원을 줄이는 수정과 고객 신청이 겹쳐도 늦게 온 쪽이 앞의 결과를 보고 판단한다([AGENTS.md](../../AGENTS.md) 「핵심 로직」).
- 행사취소(`CANCELLED`)했거나 출발일이 지난 출발건은 고치지 않는다 [가정].
- 출발일이 오늘(서버 시계의 한국 날짜)인 출발건은 출발일·귀국일을 바꾸지 않는다. 날짜를 그대로 보내면 가격·정원 등 다른 칸은 고칠 수 있다. 당일치기 출발건은 그날 여행완료할 수 있는데([reservation.md](reservation.md) 「A-31 여행완료」), 날짜를 미루면 귀국일이 미래인 여행완료 예약이 남기 때문이다(#382). 여행완료는 귀국일이 오늘이거나 지난 출발건에만 되므로 출발일이 오늘인 출발건만 막으면 된다. 출발 당일에 날짜를 미뤄야 하면 행사취소(A-24)하고 새 출발건을 만든다. 여행완료 예약이 있으면 행사취소가 409이므로 그날 안에 여행완료를 먼저 되돌린다([reservation.md](reservation.md) 「출발건 날짜를 미룰 때」).
- 이미 예약이 있는 출발건의 가격을 고쳐도 이미 신청한 예약의 금액은 바뀌지 않는다(예약은 신청한 순간의 가격을 복사해 둔다 — [erd.md](../erd.md) 5.1).

**요청** (본문): `AdminDepartureSaveRequest` (위 표에서 `productId` 뺀 것)

**응답 `data`**: `null`

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 400 | `INVALID_INPUT` | 등록과 같다 |
| 404 | `DEPARTURE_NOT_FOUND` | 출발건이 없다. 목록(A-20)으로 돌아간다 |
| 409 | `DEPARTURE_MAX_PAX_TOO_SMALL` | 정원을 줄였는데 예약 인원보다 작다. `error.message`를 보이고 정원 칸을 다시 입력받는다 |
| 409 | `DEPARTURE_NOT_EDITABLE` | 행사취소했거나 출발일이 지난 출발건이다. 또는 출발일이 오늘인 출발건의 출발일·귀국일을 바꿨다 — `error.message`를 보인다 |

### A-20, A-21 아직 정하지 않은 것

| 무엇 | 누구와 · 언제 |
|---|---|
| 와이어프레임(A-21)은 「가는 편」·「오는 편」을 따로 받지만 표([erd.md](../erd.md) 3.5)는 `flight_info` 한 칸이다. 이 명세는 한 칸(자유 글)으로 두었다. 칸을 나눌지 | DB 담당 · 첫 회의 |
| 예약이 있는 출발건의 출발일·귀국일을 고칠 수 있는지 | 예약 담당(wishufeelthesame·jbjsw0716) |

### A-22 출발일 일괄 등록 — `POST /api/admin/departures/bulk`

| 화면 | A-22 (출발일 일괄 등록) |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 상품 하나에 출발건 여럿과 그 연령별 가격을 한꺼번에 만든다. 매일·매주 출발하는 상품을 한 시즌씩 넣는 데 쓴다. 성수기·비수기는 기간을 나눠 따로 등록한다(1장).
- **줄은 화면이 만든다.** 화면이 기간(시작일~종료일)과 요일로 날짜를 뽑고, 공통 값(인원·가격·교통·마감일시)을 줄마다 채워 미리 보기로 보인다. 관리자는 줄마다 고치거나 뺀 뒤 등록한다. 서버는 받은 줄을 그대로 만든다.
  - 귀국일은 화면이 상품의 `days`로 채운다(출발일 + `days` − 1). 상품의 `days`·기본 인원은 [상품 편집 조회](#a-11-상품-편집-조회--get-apiadminproductsid)로 읽는다.
  - 같은 상품에 이미 출발건이 있는 날짜는 미리 보기에 표시하고 처음부터 뺀 채로 둔다. 화면은 기간의 달마다 [출발일 목록](#a-20-출발일-목록--get-apiadmindepartures)으로 읽는다. 서버는 같은 날 출발건을 막지 않는다(같은 날 항공편이 다른 출발건이 있을 수 있다 — [erd.md](../erd.md) 3.5).
  - 미리 보기는 줄마다 예약 마감을 보인다. 마감일시를 비웠으면 서버가 채울 기본값(출발 3일 전 23:59:59)을 계산해 보인다. 마감이 이미 지난 줄은 "마감 지남 — 모객을 시작해도 신청할 수 없음"으로 표시한다(막지는 않는다).
- 줄 하나하나는 [A-21 등록](#a-21-출발일-등록--post-apiadmindepartures)과 같은 규칙을 따른다: 입력 검사, `bookingDeadline`을 비우면 출발일 3일 전 23:59:59(한국 시간), `reservedPax`는 0.
- **첫 상태**: `openNow`가 거짓(기본)이면 모두 `READY`(준비중), 참이면 모두 `OPEN`(모객중)으로 만든다. 참은 등록한 뒤 줄마다 「모객 시작」을 누르는 것과 같다([user-flow.md](../user-flow.md) 4.3). 미리 보기가 열기 전 확인을 대신한다. 화면의 「바로 모객 시작」 체크는 기본으로 꺼 둔다.
- **모두 만들거나 하나도 만들지 않는다.** 한 트랜잭션에 저장하고, 줄 하나라도 검사에 걸리면 아무것도 저장하지 않는다.
- 한 번에 1줄부터 366줄까지(1년 매일 출발) 받는다 [가정].
- **같은 제출을 다시 보내도 한 번만 만든다(요청 키).** 저장은 끝났는데 응답이 끊겨 관리자가 「등록」을 다시 누르면, 미리 보기의 기존 날짜 확인을 다시 거치지 않아 같은 출발건이 한 묶음 더 생길 수 있다. `openNow`가 참이면 같은 출발편이 두 번 열려 각각 예약을 받는다. 그래서:
  1. 화면은 미리 보기를 만들 때(기간·요일·공통 값을 바꿔 다시 만들 때마다) 새 `requestId`(UUID, `crypto.randomUUID()`)를 만들고, 그 미리 보기로 보내는 등록은 재시도를 포함해 모두 같은 키로 보낸다. 등록이 성공하면 키를 버린다.
  2. 서버는 만든 출발건마다 요청 키, 줄 번호(0부터), **요청 지문**을 저장한다. 요청 지문은 검사·정리를 마친 요청 전체(`productId`, `openNow` — 비우면 거짓, 줄마다 모든 칸과 가격 — 가격은 `ADULT`·`CHILD`·`INFANT` 순)를 정해진 순서로 이어 만든 SHA-256 값이다. `requestId`는 넣지 않는다.
  3. 같은 키가 다시 오면 새로 만들지 않고 지문을 비교한다. 같으면 처음 만든 출발건 `id`를 줄 순서대로 그대로 돌려준다(`200`, 응답 모양 같음). 하나라도 다르면(예: 같은 미리 보기에서 한 줄의 성인가만 65,000원 → 69,000원으로 고쳐 다시 보냄) `409 DEPARTURE_BULK_REQUEST_MISMATCH`이고 아무것도 만들지 않는다 — 처음 제출이 이미 저장됐을 수 있으니 고친 값이 적용된 것처럼 성공을 돌려주지 않는다.
  4. 같은 키 두 요청이 동시에 와도 하나만 만든다 — 요청 키와 줄 번호의 묶음이 DB에서 유일하다. 늦은 쪽은 유일 제약에 걸려 되돌린 뒤 먼저 만든 출발건의 지문과 3번처럼 비교한다(같으면 그 `id`, 다르면 `409`).
  - 지문은 저장할 때의 요청으로만 만든다. 그 뒤 출발건을 고치거나(A-21), 예약이 들어와 상태가 바뀌어도 같은 재시도는 같다고 판단한다.
  - 같은 날 다른 항공편은 새 미리 보기(새 키)로 그대로 등록할 수 있다. 개별 등록(A-21)은 요청 키를 쓰지 않는다.
  - 표 칸은 `travel_departure`에 `bulk_request_id`(UUID)·`bulk_seq`(정수)·`bulk_request_hash`(SHA-256 16진 64자)로 두고, 셋 다 비거나 셋 다 차 있으며 (`bulk_request_id`, `bulk_seq`)가 유일하다(`db/19_departure_bulk_request.sql`, [erd.md](../erd.md) 3.5). 같은 키와 다른 입력을 구분하는 것은 예약 쪽 입금 등록(A-32)과 같다.

**요청** (본문): `AdminDepartureBulkRequest`

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `requestId` | 문자열(UUID) | ✓ | 요청 키. 같은 미리 보기의 재시도는 같은 값(위 규칙) |
| `productId` | 정수 | ✓ | 상품 `id`. 모든 줄에 같다 |
| `openNow` | 참/거짓 | | 참이면 모객중으로 만든다. 비우면 거짓 |
| `departures` | 목록 | ✓ | 만들 출발건. 1–366줄 |
| `departures[]` | | | [A-21 등록](#a-21-출발일-등록--post-apiadmindepartures)의 `AdminDepartureSaveRequest`에서 `productId`를 뺀 모양 |
| `departures[].prices[].price` | 금액 | ✓ | 연령별 1인 판매가. 0원 이상 100,000,000원 이하의 정수. 상한을 넘으면 `400 INVALID_INPUT`이고 `fieldErrors`에 해당 줄과 칸(예: `departures[1].prices[0].price`)을 담는다 |

```json
{
  "requestId": "6f1c2b9e-3d4a-4e8f-9b7c-0a1d2e3f4a5b",
  "productId": 2,
  "openNow": false,
  "departures": [
    {
      "departureCode": null,
      "departureDate": "2027-01-02",
      "returnDate": "2027-01-02",
      "startTime": null,
      "departurePlace": "전곡항 마리나",
      "flightInfo": null,
      "minPax": 2,
      "maxPax": 12,
      "bookingDeadline": null,
      "adminNote": null,
      "prices": [{ "ageType": "ADULT", "price": 65000, "listPrice": null, "ageRuleText": "만 12세 이상" }]
    },
    {
      "departureCode": null,
      "departureDate": "2027-01-03",
      "returnDate": "2027-01-03",
      "startTime": null,
      "departurePlace": "전곡항 마리나",
      "flightInfo": null,
      "minPax": 2,
      "maxPax": 12,
      "bookingDeadline": null,
      "adminNote": null,
      "prices": [{ "ageType": "ADULT", "price": 65000, "listPrice": null, "ageRuleText": "만 12세 이상" }]
    }
  ]
}
```

**응답 `data`**: `AdminDepartureBulkResponse` — 만든 출발건 `id`를 보낸 줄 순서대로. 같은 키의 재시도도 처음 만든 `id`를 같은 순서로 돌려준다

| 이름 | 형식 | 설명 |
|---|---|---|
| `ids` | 목록(정수) | 출발건 `id`. `departures[]`와 같은 순서 |

```json
{ "ids": [306, 307] }
```

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 400 | `INVALID_INPUT` | 입력 검사에 걸렸다. 칸 이름은 `departures[3].departureDate`·`departures[3].prices[0].price` 모양이라 미리 보기의 그 줄·칸 옆에 이유를 보인다. 줄 수가 범위를 벗어나면 `departures` |
| 404 | `PRODUCT_NOT_FOUND` | 상품이 없다 |
| 409 | `DEPARTURE_BULK_REQUEST_MISMATCH` | 같은 `requestId`로 처음과 다른 내용(`openNow`·상품·줄·칸·가격 중 하나라도)을 보냈다. 처음 제출이 이미 저장됐을 수 있다. 화면은 "처음 등록이 이미 저장됐을 수 있습니다. 출발일 목록에서 먼저 확인해 주세요"라고 안내하고 [출발일 목록](#a-20-출발일-목록--get-apiadmindepartures)으로 가는 링크를 보인다. 다시 등록하려면 미리 보기를 새로 만든다(새 키 — 이미 있는 날짜는 미리 보기에서 빠진다) |

[미확정] 목록(A-20)에서 여러 출발건을 골라 한 번에 모객 시작하는 기능은 두지 않는다. 일괄 등록의 `openNow`로 부족하면 회의에서 정한다.

### A-23 출발건 명단·합계 — `GET /api/admin/departures/{id}/roster`

| 화면 | A-23 (출발건 상세·명단) |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙** (#254에서 출발건 담당 `kddong991121`·예약 담당 `jbjsw0716`이 정했다)
- A-23은 세 주소를 함께 부른다. 출발건 칸(날짜·교통·인원·상태)은 [A-21 출발건 하나](#a-21-출발건-하나--get-apiadmindeparturesid), 인쇄할 여행자 명단과 금액 합계는 이 주소, 예약 목록은 [A-23 출발건 예약 목록](#a-23-출발건-예약-목록--get-apiadmindeparturesidreservations)(쪽을 나눔)으로 읽는다. A-21 응답은 바꾸지 않는다. 같은 명단을 파일로 받는 것은 [A-25](#a-25-명단-파일-받기--get-apiadmindeparturesidrosterfile)다.
- 상품 쪽의 읽기 전용 조회다. 예약·여행자·입금 표를 읽기만 하고 예약 Service 메서드는 부르지 않는다([AGENTS.md](../../AGENTS.md) 「수정 범위」).
- **활성 예약**: 취소완료(`CANCELLED`)·예약불가(`REJECTED`)를 뺀 예약이다(`REQUESTED`·`CONFIRMED`·`CANCEL_REQUESTED`·`COMPLETED` — [user-flow.md](../user-flow.md) 4.1). 여행자 명단과 합계는 같은 활성 예약만 쓴다.
- **여행자 명단**(`travelers`): 활성 예약의 여행자를 **모두** 담는다. 쪽을 나누지 않는다 — 인쇄 명단은 예약 목록의 쪽과 상관없이 활성 여행자 전체다. 취소된 예약은 빠지므로 줄 수는 활성 예약의 인원 합이고, 좌석을 잡고 있는 예약만 남아 정원과 함께 묶인다(정원을 비운 출발건은 예약된 만큼). 순서는 신청 시각(`requestedAt`) 오름차순, 같으면 예약 `id` 오름차순, 같은 예약 안에서는 여행자 `id` 오름차순. 여행자 휴대폰·이메일은 넣지 않는다 [가정: 인쇄에 필요하다고 확인되면 더한다].
- **합계**(`summary`): 출발건 전체의 활성 예약으로 센다. 예약 목록의 쪽과 상관없다.
- **입금 금액**: [A-31 예약 상세](reservation.md#a-31-관리자-예약-상세--get-apiadminreservationsid)와 같은 뜻으로 쓴다. 입금이 없으면 0이다.
  - `paidAmount`: 정정하지 않은 입금의 합(추가요금 `EXTRA` 포함) — 실제 받은 돈.
  - `extraPaidAmount`: 그중 추가요금(`EXTRA`). 예약대금에 반영된 일반 입금은 `paidAmount − extraPaidAmount`이다(결제상태 기준 — [user-flow.md](../user-flow.md) 4.2).
  - 정정된 입금(`voided_at`이 있는 행)은 어느 합에도 넣지 않는다.
- **예약별로 먼저 합산한다.** 여행자와 입금을 한 번에 조인하면 여행자 2명·입금 2건인 예약의 입금이 두 번 더해진다. 입금은 예약별로 합한 뒤 더하고, 여행자는 따로 읽는다.

**요청**

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `id` (주소) | 정수 | ✓ | 출발건 `id` |

**응답 `data`**: `AdminDepartureRoster`

| 칸 | 형식 | 설명 |
|---|---|---|
| `departureId` | 정수 | |
| `travelers` | 목록 | `AdminDepartureRosterTraveler`. 활성 예약의 여행자 전체. 없으면 `[]` |
| `travelers[].reservationId` | 정수 | |
| `travelers[].reservationNo` | 문자열 | |
| `travelers[].name` | 문자열 | |
| `travelers[].ageType` | 코드 | `ADULT`·`CHILD`·`INFANT` |
| `travelers[].birthDate` | 날짜 | |
| `travelers[].gender` | 코드 | `MALE`·`FEMALE` |
| `summary` | 객체 | 출발건 전체의 활성 예약만 더한 합계 |
| `summary.reservationCount` | 정수 | 활성 예약 수 |
| `summary.travelerCount` | 정수 | 명단 줄 수(성인·아동·유아 모두) |
| `summary.totalAmount` | 금액 | 활성 예약 총액의 합 |
| `summary.paidAmount` | 금액 | 활성 예약 `paidAmount`의 합 |
| `summary.extraPaidAmount` | 금액 | 활성 예약 `extraPaidAmount`의 합 |

예시 — 예약 셋 가운데 활성 예약 둘(7번·12번). 7번은 입금 두 건 가운데 한 건(100,000원)을 정정했다. 9번은 취소완료라 명단·합계에서 빠진다(그 줄은 아래 예약 목록 예시에 있다).

```json
{
  "departureId": 301,
  "travelers": [
    { "reservationId": 7, "reservationNo": "IE-261124-K7M3Q9", "name": "김이음", "ageType": "ADULT", "birthDate": "1990-03-01", "gender": "FEMALE" },
    { "reservationId": 7, "reservationNo": "IE-261124-K7M3Q9", "name": "김하늘", "ageType": "ADULT", "birthDate": "1988-07-15", "gender": "MALE" },
    { "reservationId": 12, "reservationNo": "IE-261126-Q4N7RT", "name": "이바다", "ageType": "ADULT", "birthDate": "1985-11-20", "gender": "MALE" },
    { "reservationId": 12, "reservationNo": "IE-261126-Q4N7RT", "name": "이솔", "ageType": "CHILD", "birthDate": "2018-05-05", "gender": "FEMALE" }
  ],
  "summary": { "reservationCount": 2, "travelerCount": 4, "totalAmount": 1926000, "paidAmount": 205000, "extraPaidAmount": 5000 }
}
```

예약이 없는 출발건:

```json
{ "departureId": 302, "travelers": [], "summary": { "reservationCount": 0, "travelerCount": 0, "totalAmount": 0, "paidAmount": 0, "extraPaidAmount": 0 } }
```

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 404 | `DEPARTURE_NOT_FOUND` | 출발건이 없다. 목록(A-20)으로 돌아간다 |

### A-23 출발건 예약 목록 — `GET /api/admin/departures/{id}/reservations`

| 화면 | A-23 (출발건 상세·명단 — 예약 목록) |
|---|---|
| 권한 | 관리자 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 이 출발건의 예약을 쪽으로 나눠 돌려준다. 취소완료·예약불가도 담는다(지난 입금과 처리 이력을 그 줄에서 확인한다). 취소와 새 예약이 쌓이면 정원보다 길어지므로 늘어나는 목록이다([README.md](README.md) 3.5).
- 순서는 신청 시각(`requestedAt`) 오름차순, 같으면 예약 `id` 오름차순으로 정해 두고 `sort`는 받지 않는다. 보내면 `400 INVALID_INPUT`.
- 입금 금액은 [명단·합계](#a-23-출발건-명단합계--get-apiadmindeparturesidroster)와 같은 뜻이다. 입금이 없으면 0. 입금은 예약별로 합한 뒤 줄에 붙인다.
- 예약자 휴대폰은 A-30처럼 서버가 가려서 보낸다(`010-****-5678` — [reservation.md](reservation.md#13-연락처개인정보) 1.3). 예약자 이메일은 넣지 않는다.
- 쪽을 바꿔도 합계와 인쇄 명단은 바뀌지 않는다(명단·합계 주소에서 읽는다).

**요청**

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `id` (주소) | 정수 | ✓ | 출발건 `id` |
| `page` | 정수 | | 0부터. 기본 `0` |
| `size` | 정수 | | 기본 `20`, 최대 `100` |

**응답 `data`**: `PagedModel<AdminDepartureReservationItem>`

| 칸 | 형식 | 설명 |
|---|---|---|
| `content[].id` | 정수 | 예약 `id`. 누르면 A-31 |
| `content[].reservationNo` | 문자열 | |
| `content[].requestedAt` | 날짜+시각 | |
| `content[].bookerName` | 문자열 | |
| `content[].bookerPhone` | 문자열 | 가린 값 |
| `content[].paxAdult`, `paxChild`, `paxInfant` | 정수 | |
| `content[].status` | 코드 | 예약상태 |
| `content[].paymentStatus` | 코드 | 결제상태(예약 표에 저장된 값) |
| `content[].totalAmount` | 금액 | |
| `content[].paidAmount` | 금액 | 실제 받은 돈(정정 제외, 추가요금 포함) |
| `content[].extraPaidAmount` | 금액 | 그중 추가요금 |
| `page` | 객체 | `size`·`number`·`totalElements`·`totalPages` |

예시 — 위 명단·합계 예시와 같은 출발건. 9번은 취소완료라 명단·합계에서는 빠졌지만 이 목록에는 있고, 지난 입금 200,000원이 그 줄에만 보인다.

```json
{
  "content": [
    {
      "id": 7, "reservationNo": "IE-261124-K7M3Q9", "requestedAt": "2026-11-24T10:00:12+09:00",
      "bookerName": "김이음", "bookerPhone": "010-****-5678",
      "paxAdult": 2, "paxChild": 0, "paxInfant": 0,
      "status": "CONFIRMED", "paymentStatus": "DEPOSIT_PAID",
      "totalAmount": 978000, "paidAmount": 200000, "extraPaidAmount": 0
    },
    {
      "id": 9, "reservationNo": "IE-261125-P2X8LA", "requestedAt": "2026-11-25T09:12:40+09:00",
      "bookerName": "박여행", "bookerPhone": "010-****-1234",
      "paxAdult": 1, "paxChild": 0, "paxInfant": 0,
      "status": "CANCELLED", "paymentStatus": "REFUNDED",
      "totalAmount": 489000, "paidAmount": 200000, "extraPaidAmount": 0
    },
    {
      "id": 12, "reservationNo": "IE-261126-Q4N7RT", "requestedAt": "2026-11-26T14:30:05+09:00",
      "bookerName": "이바다", "bookerPhone": "010-****-9012",
      "paxAdult": 1, "paxChild": 1, "paxInfant": 0,
      "status": "REQUESTED", "paymentStatus": "UNPAID",
      "totalAmount": 948000, "paidAmount": 5000, "extraPaidAmount": 5000
    }
  ],
  "page": { "size": 20, "number": 0, "totalElements": 3, "totalPages": 1 }
}
```

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 400 | `INVALID_INPUT` | `size`가 100을 넘거나 `sort`를 보냈다 |
| 404 | `DEPARTURE_NOT_FOUND` | 출발건이 없다. 목록(A-20)으로 돌아간다 |

- 서버 시험에서 볼 것(#254, 두 주소 함께): 예약이 없는 출발건, 정정된 입금이 있는 예약(정정분이 빠지는지), 취소·거절 예약(목록에는 있고 명단·합계에서 빠지는지), 여행자 2명·입금 2건인 예약(입금이 두 번 더해지지 않는지), 예약이 한 쪽보다 많을 때 둘째 쪽을 불러도 합계·명단이 출발건 전체인지, 로그인 없이·일반 사용자로 부르면 거절.

### A-24 출발건 행사취소 — `POST /api/admin/departures/{id}/cancel`

**서버** · `POST /api/admin/departures/{id}/cancel`. 관리자 세션과 공통 CSRF 머리글을 쓴다. 관리자 출발건 상세에서 사유와 영향을 확인한 뒤 한 번 호출한다. A-20의 일반 상태 변경과 구분한다.

| 필수 입력 | 뜻 |
|---|---|
| `id` (경로) | 취소할 출발건 ID |
| `fromStatus` | 화면에서 본 출발건 상태. `READY`·`OPEN`·`GUARANTEED`·`CLOSED` 중 하나. 서버의 지금 상태와 다르면 409 |
| `reasonType` | 인원 미달 `MIN_PAX_NOT_MET` 또는 여행사 사정 `AGENCY`. 환불 기록의 사유 코드와 같다 |
| `confirmationDate` | 담당자가 화면에서 보고 직접 입력한 출발일(`YYYY-MM-DD`). 서버가 잠금 조회한 출발일과 비교한다 |

```json
{ "fromStatus": "OPEN", "reasonType": "MIN_PAX_NOT_MET", "confirmationDate": "2026-12-22" }
```

**처리 흐름**

1. 상품 Service가 트랜잭션을 열고 A-20과 같은 잠금 조회로 출발건을 읽는다. 현재 상태가 `fromStatus`와 다르거나 이미 행사취소됐거나 출발일이 한국 날짜로 오늘보다 앞이면 `409 DEPARTURE_INVALID_STATUS`다. 출발 당일은 행사취소할 수 있다.
2. 위 검사를 통과하면 `confirmationDate`를 잠금 조회한 출발일과 비교한다. 날짜가 다르면 `400 INVALID_INPUT`을 반환하고 취소를 멈춘다. 두 날짜가 같으면 출발건을 행사취소로 바꾸고, 예약 담당의 일괄 취소 메서드에 출발건 ID·사유·세션의 관리자 ID를 넘긴다.
3. 예약 담당은 소속 예약을 잠근 뒤 상태를 확인한다. 취소할 수 있는 출발건(당일 포함)에 여행완료 예약이 하나라도 있으면 출발건 변경을 포함해 트랜잭션 전체를 되돌리고 `409 DEPARTURE_INVALID_STATUS`를 반환한다. 예약접수·예약확정·취소요청인 예약의 상태를 바꾸기 전에 카드 주문을 잠근다. 승인 중이거나 확인이 필요한 주문이 하나라도 있으면 같은 오류로 전체를 되돌린다. 준비만 한 주문은 같은 트랜잭션에서 닫는다. 대상 예약은 취소완료로 바꾸고 각각 이력을 남긴다. 이미 취소완료·예약불가인 예약은 그대로 둔다. 이번에 취소한 예약이 잡고 있던 좌석만 예약 쪽에서 `DepartureSeatService.releaseSeats`로 한 번 반환한다. 확보 좌석 수(`reservedPax`)는 실제 반환한 만큼만 줄인다.
4. 이번에 취소한 예약마다 예약 행을 잠근 상태에서 정정되지 않은 입금(일반 입금과 추가요금)을 합산한다. 수수료는 0원이다. 합계가 양수이면 환불 담당의 메서드가 그 금액으로 환불 대기 한 건을 만들고 ID를 반환한다. 호출한 예약 쪽에서 결제상태와 이력을 갱신한다. 합계가 0원이면 환불 건을 만들지 않는다. 실제 이체·완료 기록은 A-35에서 한다. 이번 명세의 환불액은 유효 입금 전액이며, 여행사 배상은 이번 명세 범위에서 제외한다.
5. 출발건·예약·좌석·환불·이력 중 하나라도 저장에 실패하면 전체를 되돌린다. 동시에 들어온 예약 신청과 행사취소는 같은 출발건 잠금 아래 현재 상태를 다시 확인한다. 취소 뒤 들어온 신청은 거절하며, 먼저 신청이 끝났다면 그 예약도 이번 취소에 포함한다. [제안] 직접 취소·거절과 같은 출발건 → 예약 순서를 쓰고 소속 예약은 ID 순으로 잠근다. 입금·정정은 같은 예약 잠금으로 앞뒤를 구분한다. 중복 호출은 이미 취소된 상태에서 409로 끝낸다.

**응답과 확인 예시**

성공하면 200과 `AdminDepartureCancelResult`를 반환한다.

- `cancelledReservationCount`는 이번 요청에서 취소완료로 바뀐 예약 수다.
- `pendingRefundCount`는 이번 요청에서 새로 저장한 양수 환불 대기 건수다.

취소 대상 예약 두 건 중 한 건이 미입금이고 다른 한 건은 추가요금 5,000원만 냈다면, 두 건 모두 취소하고 두 번째 예약에만 5,000원 환불 대기 한 건을 만든다.

```json
{ "id": 302, "status": "CANCELLED", "cancelledReservationCount": 2, "pendingRefundCount": 1 }
```

소속 예약이 하나도 없으면 출발건만 취소하고 두 건수는 모두 0이다.

| 오류 | 화면에서 할 일 |
|---|---|
| `400 INVALID_INPUT` | 필수값 누락·형식 오류·허용하지 않는 코드의 이유를 표시한다. 입력한 날짜와 잠금 조회한 출발일이 달라도 서버는 이 코드를 반환하고 `error.fieldErrors`에 칸 이름 `confirmationDate`를 담는다. 화면은 이 칸의 오류이면 형식 오류와 날짜 불일치 모두 최신 출발건 상세를 다시 불러와 출발일을 다시 입력받는다 |
| `404 DEPARTURE_NOT_FOUND` | 출발건 목록을 다시 연다 |
| `409 DEPARTURE_INVALID_STATUS` | 화면을 연 뒤 상태가 바뀌었거나 이미 행사취소됐거나 한국 날짜로 출발일이 어제 또는 그 이전이면 출발건 상세를 다시 읽는다. 여행완료 예약이 섞인 경우(출발 당일 포함)에도 같은 코드를 쓴다. 이때 서버는 “여행완료 예약이 있어 행사취소할 수 없습니다. 출발건 상세에서 예약 목록을 확인해 주세요.”라는 문장을 보낸다. 카드 승인 중이거나 확인이 필요한 주문이 있으면 같은 코드와 “카드 결제를 확인하고 있는 예약이 있어 행사취소할 수 없습니다. 예약 상세에서 결제를 확인해 주세요.”를 보낸다. 화면은 서버 문장을 표시한 뒤 상세를 다시 읽는다 |

일괄 취소는 예약의 `ReservationService.cancelForDeparture`가 한다. 이름·반환값과 잠금 순서를 정한 과정은 [행사취소 메서드 이슈 #253](https://github.com/fds213/ieum-tour-team/issues/253)에 있다. 행사취소로 새로 취소된 예약마다 저장이 확정된 뒤 취소 알림톡을 모의 발송한다. 고객에게는 담당자가 전화로 안내한다. [행사취소 화면](../ui/admin.md) · [취소 처리 흐름](../user-flow.md) · [좌석·환불 표 설계](../erd.md)

### A-25 명단 파일 받기 — `GET /api/admin/departures/{id}/roster/file`

| 화면 | A-23 (출발건 상세·명단)의 「명단 받기」 단추 |
|---|---|
| 권한 | 관리자 (P2에서 역할을 나누면 여행자 개인정보 열람이라 `RESERVATION`·`SUPER` — [user-flow.md](../user-flow.md) 1.1) |
| 상태 | 서버 |

**하는 일·업무 규칙**
- A-23 여행자 명단을 엑셀 파일(`xlsx`)이나 CSV 파일로 내려받는다. 발권·보험·현지 전달에 쓴다. 주소 하나에서 `format`으로 고른다.
- 줄은 [A-23 명단](#a-23-출발건-명단합계--get-apiadmindeparturesidroster)과 같다 — 활성 예약(취소완료·예약불가를 뺀 예약)의 여행자 전체, 같은 순서(신청 시각 → 예약 `id` → 여행자 `id` 오름차순). 쪽을 나누지 않는다.
- 상품 쪽의 읽기 전용 조회다. 예약·여행자 표를 읽기만 하고 예약 Service 메서드는 부르지 않는다(A-23과 같다).
- 칸 이름과 코드 값은 파일 안에서 한글로 쓴다(성인·아동·유아, 남·여, 예약접수·예약확정·취소요청·여행완료 — 화면의 `src/utils/labels.js`와 같은 글). 값이 비어 있으면(`null`) 빈 칸이다.
- **명단 칸**(두 형식 모두 다음 순서로 13칸):

| 칸 | 값 |
|---|---|
| 번호 | 1부터(숫자 셀) |
| 일행 | 같은 예약의 여행자끼리 같은 번호. 파일 안에서 예약 순서대로 1부터 매긴다(숫자 셀). 예약번호(`reservation_no`)는 넣지 않는다 — 예약번호와 예약자 휴대폰이 한 파일에 있으면 파일을 받은 사람이 비회원 예약 조회([reservation.md](reservation.md) C-12)로 예약 상세를 열 수 있어서다 |
| 예약상태 | 예약의 상태(한글) |
| 이름 | 여행자 이름 |
| 구분 | 성인·아동·유아 |
| 생년월일 | `YYYY-MM-DD` |
| 성별 | 남·여 |
| 휴대폰 | 여행자 휴대폰. 저장된 숫자에 하이픈을 넣는다 — 11자리는 `010-1234-5678`, 10자리는 `011-123-4567` |
| 예약자 | 예약자 이름 |
| 예약자 휴대폰 | 여행자 휴대폰과 같은 꼴 |
| 요청사항 | 예약의 요청사항. 같은 예약의 여행자 줄마다 같은 값 |
| 객실 | 언제나 빈 칸. 사이트는 객실 배정을 저장하지 않는다 — 담당자가 받은 파일에 직접 적는다 [제안] |
| 1인실 | 신청 때 고른 1인실 수량(숫자 셀, 없으면 빈 칸). 파일에서만 상품 옵션(`PRODUCT_OPTION`)의 1인실을 찾아 예약 옵션(`RESERVATION_OPTION.qty`)에 저장한 수량을 읽는다. 상품 옵션을 숨긴 뒤에도 같은 예약의 여행자 줄마다 같은 값을 적는다 |

- **개인정보**: 휴대폰을 가리지 않는다. 발권·보험·현지 전달에 원문이 필요해서다 — 관리자 목록은 가리고 원문은 상세 API에서만 보낸다는 규칙([README.md](README.md) 3.4, [erd.md](../erd.md) 5.4)의 예외로 이 주소만 더한다. 여권 정보는 받지 않으므로 칸이 없다([erd.md](../erd.md) 3.8). 파일은 요청마다 메모리에서 만들어 바로 보내고 서버 디스크(`FileStorage`·임시 폴더)에 남기지 않는다. 서버 로그에 명단 내용을 남기지 않는다. 대신 받을 때마다 접근 기록 한 줄을 `INFO`로 남긴다 — 관리자 `id`·출발건 `id`·형식·줄 수만(이름·휴대폰 없이). 받은 기록을 표에 쌓아 화면에서 보는 것은 P2다.
- **수식 막기**: 받은 파일을 엑셀로 열 때 고객이 쓴 글(이름·요청사항)이 수식으로 실행되지 않게 한다.
  - `xlsx`: 두 시트 모두 글 칸은 문자열 셀로 쓴다(수식 셀을 만들지 않는다). 숫자 셀은 「명단」의 번호·일행·1인실 수량과 「출발·숙소」의 일차·인원 수뿐이고, 날짜 칸은 날짜 셀(`yyyy-mm-dd` 표시)이다.
  - `csv`: 값마다 ① 맨 앞이 `=`·`+`·`-`·`@`·탭·CR·LF이거나, 앞의 공백(전각 공백 포함)을 건너뛴 첫 글자가 `=`·`+`·`-`·`@` 또는 전각 `＝`·`＋`·`－`·`＠`이면 맨 앞에 `'`를 붙이고, ② 그 결과에 쉼표·큰따옴표·CR·LF가 있으면 큰따옴표로 감싸고 안의 큰따옴표는 두 번 쓴다. 이 순서대로 한다.
- **`xlsx`** 는 시트가 둘이다.
  - 「명단」: 첫 줄이 칸 이름, 둘째 줄부터 여행자.
  - 「출발·숙소」: 1–8행은 A열에 항목 이름, B열에 값이다 — 상품명, 상품코드, 출발일, 귀국일, 항공·교통(`flight_info`), 활성 예약 수, 여행자 수, 받은 시각(한국 시각 `YYYY-MM-DD HH:mm`). 9행은 비우고, 10행이 일정 표의 칸 이름(일차·날짜·제목·숙소·아침·점심·저녁), 11행부터 일차(`day_no`) 오름차순이다. 날짜는 출발일 + (일차 − 1)일이다. 숙소·식사는 상품 일정(A-14 `hotel`·`meal_*`) 그대로다. 일정이 없으면 10행의 칸 이름만 있다.
- **`csv`** 는 「명단」 칸만 담는다(숙소·출발 정보는 `xlsx`에만). UTF-8에 BOM을 붙이고(엑셀에서 한글이 깨지지 않게) 줄바꿈은 CRLF다.
- 활성 여행자가 없는 출발건(예약이 없거나 취소완료·예약불가뿐)도 오류가 아니다. 「명단」 시트와 CSV는 칸 이름 줄만 있고, `xlsx`의 「출발·숙소」 시트는 그대로 채운다(활성 예약 수·여행자 수는 0).
- **쓰는 법**: 객실을 적거나 고쳐서 다시 보낼 파일은 `xlsx`를 쓴다. CSV는 다른 프로그램에 넣거나 읽기만 할 때 쓴다 — 엑셀에서 CSV를 고쳐 다시 저장하면 앞에 붙인 `'`가 사라져 수식 막기가 풀릴 수 있다. 화면의 형식 고르기 옆에 이 안내를 한 줄 보인다.
- 라이브러리: `xlsx`는 Apache POI(`poi-ooxml`)로 만든다. CSV는 라이브러리 없이 위 규칙으로 쓴다.

**요청**

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `id` (주소) | 정수 | ✓ | 출발건 `id`. 1 이상(A-23과 같이 0 이하는 `400 INVALID_INPUT`) |
| `format` | 코드 | | 소문자 `xlsx` · `csv`. 빼거나 비우면 `xlsx` |

**응답** — 이 주소는 성공하면 공통 응답 형식이 아니라 파일 바이트다([README.md](README.md) 3.3). 실패는 공통 응답 형식의 오류(`application/json`)다 — 서버는 성공 형식(`produces`)을 파일 형식으로만 묶지 않아 실패 응답이 `406`으로 바뀌지 않게 한다.

| 머리글 | 값 |
|---|---|
| `Content-Type` | `xlsx`: `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet` · `csv`: `text/csv; charset=UTF-8` |
| `Content-Disposition` | `attachment`에 파일 이름 `명단_<상품코드>_<출발일 YYYYMMDD>.<확장자>`. 상품코드의 영문·숫자·한글·`-`·`_` 밖 글자는 `_`로 바꾼다. 서버는 Spring `ContentDisposition.attachment().filename(이름, UTF-8)`로 만든다 — `filename*`는 UTF-8 퍼센트 인코딩(공백은 `%20`)이고, 함께 붙는 `filename`은 그 빌더가 만든 대체값을 그대로 쓴다 |
| `Cache-Control` | `no-store` (개인정보) |
| `X-Content-Type-Options` | `nosniff` |

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 400 | `INVALID_INPUT` | `format`이 `xlsx`·`csv` 밖이다(`fieldErrors`에 `format`) |
| 404 | `DEPARTURE_NOT_FOUND` | 출발건이 없다. 목록(A-20)으로 돌아간다 |

- 화면: `src/api/product.js`의 함수가 화면 공통의 파일 받기 함수(`src/api/client.js` — [README.md](README.md) 3.3)로 부른다. 실패하면 오류 메시지를 보이고, 401·403은 다른 관리자 API와 같이 화면 공통이 처리한다. 저장 이름은 `filename*`를 먼저 풀고, 없거나 풀 수 없으면 `filename`을, 그것도 없으면 `roster-<출발건 id>.<확장자>`를 쓴다. 가짜 데이터는 A-23 명단과 같은 묶음이고, `npm run dev:mock`에서는 고른 형식과 상관없이 가짜 명단으로 만든 CSV를 준다.
- 서버 시험에서 볼 것: 두 형식의 칸 이름·순서(13칸 — 예약번호가 없고 같은 예약의 일행 번호와 1인실 수량이 같은지, 1인실을 고르지 않으면 빈 칸인지), 취소·거절 예약이 빠지는지, 활성 여행자가 없는 출발건(「출발·숙소」는 채우고 수는 0), 「출발·숙소」의 항목·일차별 날짜·일정이 없을 때, 수식 막기(`=1+1`, 앞에 공백이 있는 `=`, 줄바꿈 뒤 `=`, 전각 `＝`, 쉼표·큰따옴표가 든 요청사항 — CSV는 `'`와 감싸기 순서, `xlsx`는 문자열 셀), 10·11자리 휴대폰 꼴, 상품코드에 `/`·`"`가 있을 때의 파일 이름(`filename*` 값), 머리글 넷, 접근 기록 한 줄에 이름·휴대폰이 없는지, `format=pdf`는 400, 없는 출발건 404, 로그인 없이·일반 사용자로 부르면 거절.
