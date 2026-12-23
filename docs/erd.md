# 데이터 모델

> - 기준: 설계 v0.2(2026-11-23). 팀 저장소로 옮겼다(2026-12-02). DB는 PostgreSQL이고, 아래 타입은 PostgreSQL 타입이다.
> - 표는 저장소 맨 위 `db/`의 번호 붙은 SQL 스크립트로 만든다(DB 컨테이너를 처음 만들 때 차례로 돈다 — [AGENTS.md](../AGENTS.md) 「DB」). 칸 타입과 길이·기본값·키·색인·검사 제약은 그 스크립트가 원본이다. 어느 표를 어느 파일에서 만들고 바꿨는지는 파일 이름과 파일 맨 위 주석에 있고, 파일은 번호 차례로 돈다(지금 `01`–`29`). 이름이 `_sample.sql`로 끝나는 파일은 개발용 예시 데이터다. 1장의 표 가운데 `RESERVATION_MEMO`·`POINT_HISTORY`·`REVIEW`·`INQUIRY`·`BANNER`·`WAITLIST`와 번역 표는 아직 스크립트가 없고, 만들 때 새 번호의 스크립트로 더한다. `created_by`·`updated_by` FK는 그 표의 스크립트에서 건다(상품 여섯 표만 `db/03_admin_account.sql`에서 걸었다).
> - 칸 이름은 snake_case다. API의 칸 이름은 이것을 camelCase로 바꾼 것이다([api/README.md](api/README.md) 3.4). 참/거짓 칸에는 `is_`를 붙이지 않는다(`visible`, `pinned`).
> - 상태 코드의 뜻과 바뀌는 순서는 [user-flow.md](user-flow.md) 4장, API 모양은 [api/](api/README.md)의 영역 명세가 기준이다. 이 문서와 명세가 다르면 명세를 따르고 이 문서를 고친다.
> - 표기: **[가정]** 확인 전에 정해 둔 것 / **[미확정]** 아직 정하지 않은 것 / **[조건부]** 필요하다고 확인되면 더하는 것 / 단계 MVP·P2·P3

## 0. 공통 규칙

### 0.1 타입

| 이 문서의 타입 | PostgreSQL | 비고 |
|---|---|---|
| id | `bigint` (identity) | 모든 표의 기본 키 `id` |
| 문자열 | `varchar(n)` | 길이는 DDL에서 |
| 긴 글 / HTML | `text` | HTML 칸은 이름이 `…_html`. 저장할 때 허용한 태그만 남긴다([api/product.md](api/product.md) 1장) |
| 코드 | `varchar` + 검사 제약(`check`) | 대문자 코드. JPA는 `@Enumerated(EnumType.STRING)`으로 읽는다 |
| 금액 | `bigint` | 원 단위 정수. 해외 상품도 원화 [가정] |
| 정수 | `integer` | |
| 날짜 | `date` | 출발일·생년월일 |
| 시각 | `time` | 그 장소의 시각. 시간대 없음 |
| 일시 | `timestamptz` | API로는 `+09:00`을 붙여 보낸다([api/README.md](api/README.md) 3.4) |
| 참/거짓 | `boolean` | |

- 코드를 PostgreSQL `enum` 타입으로 만들지 않는다. 값을 더할 때 표 구조를 바꾸는 일이 줄고, 다른 DB로 옮겨도 같은 모양으로 쓸 수 있다.

### 0.2 모든 표에 있는 칸

| 칸 | 어느 표 | 설명 |
|---|---|---|
| `id` | 모든 표 | 순번. **고객 API에 예약의 `id`는 내보내지 않는다**(5.5) |
| `created_at`, `updated_at` | 모든 표(이력·기록 표는 `created_at`만) | |
| `created_by`, `updated_by` | 관리자가 입력·수정하는 표 | `ADMIN_USER.id`. 고객이 만든 행(웹 예약 등)은 비운다 |

## 1. 표 목록

| 표 | 단계 | 하는 일 | 화면 · 명세 |
|---|---|---|---|
| CATEGORY | MVP | 2단계 메뉴·필터(국내여행 › 제주). 지역 필터를 겸한다 | C-50, C-02, A-16 · [product.md](api/product.md) |
| TRAVEL_PRODUCT | MVP | 상품 | C-01–C-04, A-10–A-12, A-25 · product.md |
| PRODUCT_IMAGE | MVP | 대표·상세 이미지 | C-04, A-13 |
| PRODUCT_ITINERARY | MVP | 일차별 일정 | C-04, A-14, A-25 |
| TRAVEL_DEPARTURE | MVP | 출발건(출발일) | C-04, A-20–A-25 |
| DEPARTURE_PRICE | MVP | 출발건 × 연령 구분 가격 | C-04, A-21 |
| PRODUCT_DRAFT | MVP | 상품 임시저장(등록 전 A-11 기본정보) | A-11 · product.md |
| PRODUCT_COLLECTION | MVP | 상품 묶음(추천·이벤트·가성비 등) | C-01, C-02, C-50, A-16 · product.md |
| PRODUCT_COLLECTION_ITEM | MVP | 묶음에 넣은 상품 | C-01, C-02, A-16 |
| RESERVATION | MVP | 예약 | C-10–C-14, A-25, A-30–A-34 · [reservation.md](api/reservation.md) |
| RESERVATION_TRAVELER | MVP | 여행자 | C-10, C-13, A-23, A-25, A-31 |
| PAYMENT | MVP | 입금 기록(예약금·잔금 각각 한 행) | C-11, C-13, A-31, A-32 |
| REFUND | MVP | 환불 기록 | A-24, A-35 |
| CARD_PAYMENT_ATTEMPT | MVP | 테스트 카드 주문과 승인 시도 | C-11, C-13, A-31 |
| CARD_CANCELLATION | MVP | 환불 한 건에서 입금별로 취소할 금액과 결과 | A-24, A-35 |
| RESERVATION_STATUS_HISTORY | MVP | 예약상태·결제상태가 바뀐 이력 | C-14, A-31 |
| RESERVATION_MEMO | MVP | 예약별 관리자 메모. 표를 아직 만들지 않았다([mvp-scope.md](mvp-scope.md) 0장 「시간 되면」) | A-31 |
| TERMS | MVP | 약관 판 | C-10, C-20, C-41, A-42 · [content.md](api/content.md) |
| TERMS_AGREEMENT | MVP | 예약·가입 약관 동의 기록 | C-10, C-20 |
| NOTICE | MVP | 공지 | C-01, C-30, A-40 · content.md |
| FAQ | MVP | FAQ | C-31, A-41 · content.md |
| COMPANY_HISTORY | MVP | 회사 연혁 | C-40, A-51 · content.md |
| SITE_SETTING | MVP | 사이트 설정(키-값) | C-50, C-51, C-40, A-49, A-51 · content.md |
| ADMIN_USER | MVP | 관리자 계정 | A-01, A-47 |
| PRODUCT_OPTION | MVP | 상품 추가요금 — 이번에는 1인실(`SINGLE_ROOM`)만 | A-15, C-04, C-10 |
| RESERVATION_OPTION | MVP | 예약이 고른 추가요금 — 이번에는 1인실만 | C-10, C-13, C-23, A-25, A-31 |
| MEMBER | P2 | 고객 계정 | C-20, C-21, C-22, C-23, C-25 · [member.md](api/member.md) |
| MEMBER_SOCIAL_ACCOUNT | P2 | 소셜 로그인 연결(카카오·네이버·구글) | C-25 |
| POINT_HISTORY | P2 | 포인트 적립·사용 | C-27 |
| REVIEW | P2 | 여행후기 | C-33, A-44 |
| INQUIRY | P2 | 단체 견적 문의 | C-34 |
| BANNER | P2 | 메인 배너 | A-45 |
| WAITLIST | P2 | 대기예약 | A-36 |
| `…_TRANSLATION` | P2 | 다국어(영·중·일) 번역 | 4장 |

## 2. 관계

### 2.1 핵심 사슬

```
TRAVEL_PRODUCT 1 ── N TRAVEL_DEPARTURE 1 ── N RESERVATION 1 ── N RESERVATION_TRAVELER
                                          └── N DEPARTURE_PRICE
```

- 예약은 **상품이 아니라 출발건을 참조**한다. 상품은 출발건을 거쳐 찾는다(조회 편의를 위해 `RESERVATION.product_id`를 중복 저장한다).
- 예약 1건 = 예약자 1명 + 여행자 N명. 예약자가 여행자에 들지 않을 수 있다(부모가 자녀 여행을 예약). 신청서의 "예약자와 동일"은 첫 여행자 칸을 채워 주는 화면 기능이고, 저장할 때는 따로 표시하지 않는다.

### 2.2 MVP 표

```mermaid
erDiagram
    CATEGORY ||--o{ CATEGORY : "parent"
    CATEGORY ||--o{ TRAVEL_PRODUCT : classifies
    TRAVEL_PRODUCT ||--o{ PRODUCT_IMAGE : has
    TRAVEL_PRODUCT ||--o{ PRODUCT_ITINERARY : has
    TRAVEL_PRODUCT ||--o{ TRAVEL_DEPARTURE : "sold as"
    TRAVEL_DEPARTURE ||--|{ DEPARTURE_PRICE : priced
    CATEGORY |o--o{ PRODUCT_DRAFT : "drafted in"
    TRAVEL_PRODUCT |o--o| PRODUCT_DRAFT : "registered from"
    PRODUCT_COLLECTION ||--o{ PRODUCT_COLLECTION_ITEM : contains
    TRAVEL_PRODUCT ||--o{ PRODUCT_COLLECTION_ITEM : "collected in"
    TRAVEL_PRODUCT ||--o{ PRODUCT_OPTION : "may have (현재 1인실 최대 1개)"
    TRAVEL_DEPARTURE ||--o{ RESERVATION : receives
    RESERVATION ||--|{ RESERVATION_TRAVELER : includes
    RESERVATION ||--o{ PAYMENT : "paid by"
    RESERVATION ||--o{ REFUND : "refunded by"
    RESERVATION ||--o{ CARD_PAYMENT_ATTEMPT : orders
    CARD_PAYMENT_ATTEMPT |o--o| PAYMENT : "approved as"
    REFUND ||--o{ CARD_CANCELLATION : allocates
    PAYMENT ||--o{ CARD_CANCELLATION : reverses
    ADMIN_USER |o--o{ CARD_PAYMENT_ATTEMPT : "reconciled by"
    ADMIN_USER |o--o{ CARD_CANCELLATION : "processed by"
    RESERVATION ||--o{ RESERVATION_STATUS_HISTORY : logs
    RESERVATION ||--o{ RESERVATION_MEMO : notes
    RESERVATION ||--o{ RESERVATION_OPTION : "may add"
    PRODUCT_OPTION ||--o{ RESERVATION_OPTION : chosen
    RESERVATION |o--o{ TERMS_AGREEMENT : "booking consent"
    TERMS ||--o{ TERMS_AGREEMENT : "version agreed"
    ADMIN_USER |o--o{ RESERVATION_STATUS_HISTORY : "changed by"
    ADMIN_USER |o--o{ PAYMENT : "recorded by"
    ADMIN_USER |o--o{ REFUND : "processed by"
    ADMIN_USER ||--o{ RESERVATION_MEMO : writes

    TRAVEL_PRODUCT {
        bigint id PK
        string product_code UK
        bigint category_id FK
        string name
        string product_type
        string region_type
        int nights
        int days
        int default_min_pax
        int default_max_pax "nullable"
        string deposit_type
        money deposit_amount "FIXED"
        int deposit_rate "RATE"
        int balance_due_days
        string status
        boolean visible
        int display_order
    }
    TRAVEL_DEPARTURE {
        bigint id PK
        bigint product_id FK
        date departure_date
        date return_date
        time start_time "nullable"
        string departure_place
        string flight_info
        int min_pax
        int max_pax "nullable"
        int reserved_pax "cache"
        datetime booking_deadline "nullable"
        string status
    }
    DEPARTURE_PRICE {
        bigint id PK
        bigint departure_id FK
        string age_type
        money price
        string age_rule_text
    }
    RESERVATION {
        bigint id PK
        string reservation_no UK
        bigint departure_id FK
        bigint product_id FK
        bigint member_id FK "nullable, P2"
        string channel
        string payment_plan
        string payment_method
        string booker_name
        string booker_phone
        string booker_email
        int pax_adult
        int pax_child
        int pax_infant
        money total_amount
        money deposit_amount
        datetime deposit_due_at
        datetime balance_due_at "nullable"
        string status
        string payment_status
        datetime requested_at
        datetime cancel_requested_at "nullable"
    }
    RESERVATION_TRAVELER {
        bigint id PK
        bigint reservation_id FK
        string age_type
        string name
        date birth_date
        string gender
        string phone
        string email "nullable"
        money price "snapshot"
    }
    PAYMENT {
        bigint id PK
        bigint reservation_id FK
        string payment_type
        string method
        money amount
        string depositor_name
        datetime paid_at
        bigint recorded_by FK
        bigint card_payment_attempt_id FK,UK "nullable"
        string pg_tid "nullable, unique for CARD only"
        datetime voided_at "nullable"
    }
    REFUND {
        bigint id PK
        bigint reservation_id FK
        string reason_type
        money paid_total
        money cancel_fee
        money refund_amount
        string status
        datetime refunded_at
    }
    CARD_PAYMENT_ATTEMPT {
        bigint id PK
        bigint reservation_id FK
        string order_id UK
        string payment_type
        money amount
        string status
        string payment_key UK "nullable"
        uuid request_id UK "nullable"
        datetime confirm_started_at "nullable"
        bigint reconciled_by FK "nullable"
    }
    CARD_CANCELLATION {
        bigint id PK
        bigint refund_id FK
        bigint payment_id FK
        money amount
        string status
        uuid request_id UK
        string transaction_key UK "nullable"
        bigint processed_by FK "nullable"
    }
    TERMS {
        bigint id PK
        string terms_type
        string version
        datetime effective_at
    }
    TERMS_AGREEMENT {
        bigint id PK
        bigint reservation_id FK "nullable"
        bigint member_id FK "nullable, P2"
        bigint terms_id FK
        datetime agreed_at
    }
    PRODUCT_COLLECTION {
        bigint id PK
        string name
        int display_order
        boolean visible
    }
    PRODUCT_COLLECTION_ITEM {
        bigint id PK
        bigint collection_id FK "cascade"
        bigint product_id FK
        int display_order
    }
    PRODUCT_OPTION {
        bigint id PK
        bigint product_id FK
        string option_type "SINGLE_ROOM"
        string name
        bigint price
        boolean visible
    }
    RESERVATION_OPTION {
        bigint id PK
        bigint reservation_id FK
        bigint option_id FK
        string name "snapshot"
        int qty
        money price "snapshot"
    }
    PRODUCT_DRAFT {
        bigint id PK
        bigint category_id FK "nullable, set null"
        string product_code "nullable"
        string name "nullable"
        bigint product_id FK,UK "nullable"
    }
```

다른 표와 잇지 않는 MVP 표: NOTICE, FAQ, COMPANY_HISTORY, SITE_SETTING.

비회원 조회 확인 토큰과 조회 실패 횟수는 서버 메모리에 저장한다(3.13–3.14).

### 2.3 P2·조건부 표

```mermaid
erDiagram
    MEMBER ||--o{ MEMBER_SOCIAL_ACCOUNT : "signs in with"
    MEMBER |o--o{ RESERVATION : "books (nullable)"
    MEMBER ||--o{ POINT_HISTORY : earns
    RESERVATION |o--o{ POINT_HISTORY : "earned or used in"
    MEMBER |o--o{ TERMS_AGREEMENT : agrees
    MEMBER ||--o{ REVIEW : writes
    TRAVEL_PRODUCT ||--o{ REVIEW : "reviewed in"
    RESERVATION ||--o| REVIEW : "completed trip"
    MEMBER |o--o{ INQUIRY : asks
    TRAVEL_DEPARTURE ||--o{ WAITLIST : "waits for"
    TRAVEL_PRODUCT ||--o{ TRAVEL_PRODUCT_TRANSLATION : "translated as"
```

약관 동의는 2.2의 예약과 2.3의 회원 가운데 한쪽에만 속한다(3.16).

번역 표는 원문 표마다 하나씩이다(4장). 그림에는 상품 하나만 그렸다.

## 3. 표 상세

"필수"가 비어 있는 칸은 비워 둘 수 있다(`null`).

### 3.1 CATEGORY (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| parent_id | FK → CATEGORY | | 비면 상위 카테고리. 2단계까지 |
| name | 문자열 | ✓ | 국내여행, 제주 … 국내여행 아래는 화성·제주·서울·강원도·남부·체험([requirements.md](requirements.md) 4.3, #240). 개발용 예시는 `db/16_product_experience_values_sample.sql`에서 맞춘다 |
| display_order | 정수 | ✓ | 같은 단계 안의 순서(오름차순) |
| visible | 참/거짓 | ✓ | 상위가 숨김이면 하위도 보내지 않는다 |

- 고객 화면 주소는 `id`를 쓴다(`categoryId`). `slug` 칸은 두지 않는다.
- 상품이 없는 카테고리도 고객에게 보낸다(상품을 올릴 자리를 먼저 둔다).

### 3.2 TRAVEL_PRODUCT (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| product_code | 문자열 UK | ✓ | 관리자가 입력(예: `JJ-001`). 자동으로 만들지는 [미확정] |
| category_id | FK → CATEGORY | ✓ | 한 상품은 한 카테고리. 여러 카테고리가 필요하면 연결 표 [조건부] |
| name | 문자열 | ✓ | 상품 이름 |
| summary | 문자열 | | 한 줄 소개 |
| product_type | 코드 | ✓ | `PACKAGE`(패키지) / `FREE`(자유여행) / `ACTIVITY`(체험). 시티투어는 상품으로 두지 않는다(5.8) |
| region_type | 코드 | ✓ | `DOMESTIC` / `OVERSEAS`. 둘 다 판다 |
| country_region | 문자열 | | 지역 자유 글(제주 동부). 검색(`q`) 대상 |
| nights, days | 정수 | ✓ | 3박 5일. 당일은 0박 1일 |
| default_min_pax | 정수 | ✓ | 출발건을 만들 때 넣는 기본값(보통 5–6명) |
| default_max_pax | 정수 | | 출발건을 만들 때 넣는 기본값(보통 20–30명). 비우면 그 상품의 기본은 인원 제한 없음이고, 출발건을 만들 때 최대 인원도 빈 채로 채운다(관리자가 그 자리에서 숫자를 넣을 수 있다 — #95). 있으면 `default_max_pax ≥ default_min_pax` |
| deposit_type | 코드 | ✓ | 예약금 방식 `FIXED`(정액) / `RATE`(비율) [가정] |
| deposit_amount | 금액 | `FIXED`일 때 | 1인 예약금 |
| deposit_rate | 정수 | `RATE`일 때 | 총액의 몇 %(1–100) |
| balance_due_days | 정수 | ✓ | 잔금은 출발 며칠 전까지 [가정] |
| highlights_html | HTML | | 핵심 포인트 |
| detail_html | HTML | | 상품 소개 |
| included_html, excluded_html | HTML | | 포함·불포함 |
| notice_html | HTML | | 유의사항(준비물·미팅 장소·쇼핑·선택관광을 한 칸에 섹션으로) |
| cancel_policy_html | HTML | | 취소·환불 규정(상품별) |
| status | 코드 | ✓ | `DRAFT`(준비중) / `ON_SALE`(판매중) / `STOPPED`(판매중지) / `ARCHIVED`(보관) |
| visible | 참/거짓 | ✓ | 판매중이어도 숨길 수 있다 |
| display_order | 정수 | ✓ | 추천순(오름차순) |

- 검사 제약: `deposit_type`이 `FIXED`면 `deposit_amount`만, `RATE`면 `deposit_rate`만 채운다.
- 고객에게 보이는 상품 = `status = ON_SALE` 이고 `visible`(product.md 1장).
- 메인의 대표 상품은 노출순서 앞 8개다. 관리자가 따로 고르는 칸은 두지 않는다 [가정 — 필요하면 `featured` 참/거짓 칸 하나를 더한다].
- 예약금 계산(정액은 1인 가격을 넘지 않음, 비율은 원 단위 아래 버림)은 product.md 「C-04 상품 상세」를 따른다.
- 지우지 않는다. 예약이 한 건이라도 있으면 `ARCHIVED`만 할 수 있다.
- 항공·숙박 정보는 `notice_html`이나 일정에 쓴다. 출발건마다 다른 항공편은 `TRAVEL_DEPARTURE.flight_info`.

### 3.3 PRODUCT_IMAGE (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| product_id | FK | ✓ | |
| image_type | 코드 | ✓ | `THUMBNAIL`(대표) / `GALLERY`(상세) |
| file_url | 문자열 | ✓ | 그림 주소. 올린 그림은 `/files/{저장 이름}`([api/README.md](api/README.md) 3.7) |
| alt_text | 문자열 | | 그림 설명. 비면 화면이 상품명을 쓴다 |
| display_order | 정수 | ✓ | 오름차순 |

- 목록의 그림(`thumbnailUrl`)은 `THUMBNAIL` 중 순서가 가장 앞선 것이다.
- 상세 본문 안의 그림은 리치텍스트 편집기가 올린다(행을 만들지 않는다).

### 3.4 PRODUCT_ITINERARY (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| product_id | FK | ✓ | |
| day_no | 정수 | ✓ | 1, 2, 3 … (상품 안에서 겹치지 않는다) |
| title | 문자열 | ✓ | "인천 → 울란바토르" |
| content_html | HTML | | 그날 일정 |
| hotel | 문자열 | | 숙소 |
| meal_breakfast, meal_lunch, meal_dinner | 문자열 | | 포함·불포함·현지식 같은 글 |

- **일정은 상품에 속한다.** 출발건마다 일정이 다르면 상품을 따로 등록한다 [가정]. 출발건별 일정 변형은 P2 이후에 다시 본다.

### 3.5 TRAVEL_DEPARTURE (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| product_id | FK | ✓ | |
| departure_code | 문자열 | | 표시용 행사코드 |
| departure_date | 날짜 | ✓ | 출발일(한국 날짜) |
| return_date | 날짜 | ✓ | 당일 상품은 출발일과 같다(출발일보다 앞설 수 없다) |
| start_time | 시각 | | 시작 시각(선택) [가정]. 체험은 시간 회차 없이 날짜로 예약한다([requirements.md](requirements.md) 4.3) |
| departure_place | 문자열 | | 출발지(김포·인천 …) [미확정: 출발지별로 모객을 합산하는지] |
| flight_info | 문자열 | | 항공편 자유 글. 항공 API는 쓰지 않는다 |
| min_pax | 정수 | ✓ | 상품 기본값을 복사해 넣고 고칠 수 있다 |
| max_pax | 정수 | | 상품 기본값을 복사해 넣고 고칠 수 있다. 비우면 인원 제한 없이 예약 마감일시까지 받는다(남은 자리 값도 빈 값). 있으면 `max_pax ≥ min_pax` |
| naver_quota | 정수 | ✓ | 네이버 예약에 떼어 둔 자리(기본 0, `db/06`). 표에는 두되 코드·API에서는 쓰지 않고, 기존 값은 `db/09`에서 0으로 돌렸다 — 네이버 등 다른 경로의 몫 칸을 따로 두지 않기로 한 [가정]이 바뀌면 되살린다(#110, requirements.md 4.3) |
| reserved_pax | 정수 | ✓ | **시스템만 고치는 캐시**(기본 0). 관리자가 손으로 고치지 않는다(5.2) |
| booking_deadline | 일시 | | 예약 마감 일시. 등록할 때 보내지 않으면 서버가 출발 3일 전 23:59:59(한국 시간)로 채운다. 비어 있는 옛 출발건은 출발일 전날까지(한국 날짜) |
| status | 코드 | ✓ | `READY` / `OPEN` / `GUARANTEED` / `CLOSED` / `CANCELLED` / `DEPARTED`(user-flow.md 4.3) |
| admin_note | 긴 글 | | 내부 메모. 고객 API에 보내지 않는다 |
| bulk_request_id | UUID | | 일괄 등록(A-22)의 요청 키. 개별 등록(A-21)·기존 출발건은 비운다 |
| bulk_seq | 정수 | | 그 일괄 등록에서의 줄 번호(0부터) |
| bulk_request_hash | 문자열(64) | | 그 일괄 등록 요청 전체의 SHA-256 지문(16진). 같은 키의 재시도가 같은 제출인지 견준다 |

- **일괄 등록 재시도**([db/19_departure_bulk_request.sql](../db/19_departure_bulk_request.sql)): `bulk_` 세 칸은 셋 다 비거나 셋 다 차 있고, (`bulk_request_id`, `bulk_seq`)가 유일하다. 같은 키가 다시 오면 지문이 같을 때만 처음 만든 출발건을 돌려주고, 다르면 409다([product.md](api/product.md) A-22).
- **마감**: 정원이 차거나 마감일시가 지나 닫히는 것은 상태를 바꾸지 않고 계산으로 막는다("예약할 수 있는 출발건", product.md 1장). `CLOSED`는 관리자가 일찍 닫은 것이다. 다시 열려면 `CLOSED` → `OPEN` 또는 `GUARANTEED`로 바꾼다(관리자가 고른다 — 닫기 전 상태는 저장하지 않는다). 정원·마감일시로 닫힌 것은 정원·마감일시를 고친다.
- **`DEPARTED`**: 출발일이 지나고 칸 값이 `OPEN`·`GUARANTEED`·`CLOSED`인 출발건은 출발완료로 본다. `READY`·`CANCELLED`는 떠난 적이 없으므로 칸 값 그대로 본다(고객 화면은 "출발일이 오늘 이후" 조건으로 이미 걸러 낸다). 서버는 이 값을 칸에 저장하지 않는다. 출발일 목록·출발건 조회(A-20·A-21·A-23)는 읽을 때 계산해 보이고(`AdminDepartureService.statusOn`), 예약 상세(A-31)는 저장된 값을 그대로 보인다.
- 같은 날 항공편이 다른 출발건이 있을 수 있어 (상품, 출발일) 유일 제약을 두지 않는다. 체험은 날짜당 출발건 하나로 운영하되 등록을 막지는 않는다 [가정]([#240 출발건 담당 리뷰](https://github.com/fds213/ieum-tour-team/pull/240#pullrequestreview-6255721089)).
- **고객 신청 한도**: 최대 인원에 홈페이지에서 받을 인원을 넣는다 [가정](requirements.md 4.3). 고객 신청은 `max_pax`가 있을 때만 `reserved_pax + 신청 인원 ≤ max_pax`일 때 받고, 비어 있으면 인원을 견주지 않는다. `reserved_pax`에는 대리 등록(네이버 경로 포함)까지 자리를 잡는 모든 예약을 세므로(#110), 네이버 예약을 대신 등록하면 홈페이지 남은 자리도 준다 — 고객 신청 한도에 어느 경로의 예약까지 셀지 [미확정]. 관리자 대리 등록은 최대 인원을 넘길 수 있다(5.2).

### 3.6 DEPARTURE_PRICE (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| departure_id | FK | ✓ | |
| age_type | 코드 | ✓ | `ADULT` / `CHILD` / `INFANT`. (출발건, 연령 구분)은 겹치지 않는다 |
| price | 금액 | ✓ | 1인 판매가 — 실제로 받는 가격(할인가). 예상 금액·신청 금액·최저가는 이 값을 쓴다 |
| list_price | 금액 | | 정가(할인 전 1인 가격). 비면 할인 없음. 있으면 `price`보다 크다 |
| age_rule_text | 문자열 | | "만 12세 이상" 같은 기준 글 |

- 출발건마다 `ADULT` 행은 꼭 있다(A-21). 연령 구분이 없는 상품은 `ADULT` 한 행.
- 성수기·비수기는 기간을 나눠 출발건을 등록하므로 출발건 가격이 곧 그날 가격이다(A-22).
- 연령별 가격은 출발건에 칸 셋을 두지 않고 행으로 나눈다. API가 연령별 가격을 목록(`prices[]`)으로 보낸다.

### 3.7 RESERVATION (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| reservation_no | 문자열 UK | ✓ | `IE-YYMMDD-XXXXXX` [가정: reservation.md 1.1]. 고객에게 보이는 번호 |
| departure_id | FK | ✓ | |
| product_id | FK | ✓ | 조회 편의를 위한 중복 |
| member_id | FK → MEMBER | | 로그인한 채 신청한 회원. 기존 예약과 비회원 예약은 비운다 |
| channel | 코드 | ✓ | 예약 경로 `WEB`(고객 신청) / `PHONE` / `EMAIL` / `KAKAO` / `NAVER` / `VISIT`. `WEB` 밖은 관리자 대리 등록(A-33). `NAVER`는 네이버 예약으로 받은 예약이다 |
| payment_plan | 코드 | ✓ | `FULL`(전액) / `DEPOSIT`(예약금 먼저 + 잔금 나중). 고객이 고른다 |
| payment_method | 코드 | ✓ | `BANK_TRANSFER`(무통장입금, 기존 예약과 기본값) / `CARD`(테스트 카드). 카드는 `WEB`이면서 `cash_receipt_requested`가 참이 아닐 때만 허용한다 |
| booker_name | 문자열 | ✓ | 1–50자 |
| booker_phone | 문자열 | ✓ | 숫자만 저장(`01`로 시작하는 10–11자리). 조회 확인에 쓴다 |
| booker_email | 문자열 | ✓ | 예약자 이메일. 고객 API에서는 가려서 보낸다 |
| pax_adult, pax_child, pax_infant | 정수 | ✓ | 각각 0 이상, 전체 1명 이상. 여행자 행의 연령 구분 개수와 같게 저장한다 |
| occupied_seats | 정수 | | 예약이 실제로 확보한 좌석 수. 0 이상이며, `null`은 미기록을 뜻한다 |
| total_amount | 금액 | ✓ | 신청 때는 여행자 `price`의 합(+옵션 [조건부]). 관리자가 금액을 고치면(A-34) 그 값 |
| deposit_amount | 금액 | ✓ | 예약금 규칙으로 계산한 값. `FULL`이어도 저장한다 |
| amount_adjusted_reason | 긴 글 | | 관리자가 금액을 고칠 때 사유(A-34) |
| deposit_due_at | 일시 | ✓ | 첫 입금 기한(reservation.md 1.5) |
| balance_due_at | 일시 | | `DEPOSIT`이면 필수이며 첫 입금 기한보다 뒤다. `FULL`이면 비운다 |
| status | 코드 | ✓ | 예약상태(user-flow.md 4.1) |
| payment_status | 코드 | ✓ | 결제상태(user-flow.md 4.2). 입금·환불 기록으로 갱신한다 |
| customer_request | 문자열 | | 요청사항 500자 이하 |
| cash_receipt_requested | 참/거짓 | | 현금영수증 신청 여부. `true`는 신청, `false`는 미신청, `null`은 미기록 |
| requested_at | 일시 | ✓ | 신청 시각 |
| confirmed_at | 일시 | | 확정 시각 |
| cancel_requested_at | 일시 | | **취소 요청 접수 시각**. 서버의 지금 시각(수수료 기준) |
| cancel_reason | 문자열 | | 500자 이하 |

- 금액·기한은 서버가 계산한다. 계산 규칙은 reservation.md 1.5에 있고 여기에 다시 적지 않는다.
- 새 신청은 언제나 `REQUESTED` + `UNPAID`. 두 값은 DB 기본값으로도 둔다.
- [22_reservation_cash_receipt_requested.sql](../db/22_reservation_cash_receipt_requested.sql)은 현금영수증 신청 여부 칸을 기본값 없이 추가한다. 기존 예약은 `null`로 둔다.
- [30_reservation_occupied_seats.sql](../db/30_reservation_occupied_seats.sql)은 확보 좌석 수 칸을 기본값 없이 추가한다. 기존 예약의 좌석 수는 이번 스크립트에서 채우지 않는다(#450).
- [24_member_tables.sql](../db/24_member_tables.sql)에서 `member_id`와 내 예약 조회용 색인 `(member_id, requested_at DESC, id DESC)`을 더한다. 회원 번호가 있는 예약만 색인에 넣는다.
- A-30의 최신순 조회에는 `requested_at` 내림차순, 같은 시각이면 `id` 내림차순 인덱스를 쓴다. 상품·출발건별 조회 인덱스도 둔다.

### 3.8 RESERVATION_TRAVELER (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| reservation_id | FK | ✓ | |
| age_type | 코드 | ✓ | 가격 구분. 생년월일과 어긋나도 막지 않고 담당자가 확인한다 [가정] |
| name | 문자열 | ✓ | 1–50자. 고객이 쓴 철자 그대로 |
| birth_date | 날짜 | ✓ | 여행자 생년월일. 연령 구분과 어긋나도 막지 않는다 |
| gender | 코드 | ✓ | `MALE` / `FEMALE` |
| phone | 문자열 | ✓ [가정] | 숫자만 저장(`01`로 시작하는 10–11자리) |
| email | 문자열 | | 입력하지 않으면 `null` ([db/10_reservation_traveler_email_nullable.sql](../db/10_reservation_traveler_email_nullable.sql)) |
| price | 금액 | ✓ | 신청한 순간의 1인 가격 — 스냅샷(5.1). API `travelers[].price` |

- 여행자 이름·생년월일·성별·휴대폰은 필수이고 이메일은 선택이다(#97).
- **여권 정보와 영문 이름은 사이트에서 받지 않는다.** 예약 확정 뒤 담당자가 따로 받는다(screens.md C-10). 그래서 `name_en`·`passport_no`·`passport_expiry` 칸을 두지 않는다.

### 3.9 PAYMENT (MVP) — 입금 기록

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| reservation_id | FK | ✓ | |
| payment_type | 코드 | ✓ | `DEPOSIT`(예약금) / `BALANCE`(잔금) / `FULL`(전액) / `EXTRA`(추가요금) |
| method | 코드 | ✓ | `BANK_TRANSFER`(무통장입금) / `CARD`(테스트 카드). 실제 카드 결제·실시간 계좌이체·간편결제는 P2로 미룬다. 가상계좌는 하지 않는다 |
| amount | 금액 | ✓ | 0보다 크다 |
| depositor_name | `text` | | 입금자명(예약자와 다를 수 있다). DB에 길이 제한을 두지 않는다 |
| paid_at | 일시 | ✓ | 무통장 입금 일시 또는 카드 승인 일시 |
| request_id | UUID | | A-32 등록 재시도 키. 기존 행은 비워 둔다. 같은 예약에서 같은 키는 한 번만 사용하고 정정한 행에도 키를 남긴다 |
| recorded_by | FK → ADMIN_USER | | 입금을 확인한 관리자. 카드 승인 시 서버가 기록하는 입금은 비운다 |
| memo | `text` | | DB에 길이 제한을 두지 않는다 |
| pg_tid | `text` | | 카드 입금은 주문의 `payment_key`를 기록하며 카드 입금끼리만 중복을 막는다. 서버는 무통장입금 때 이 칸을 비운다 |
| card_payment_attempt_id | FK → CARD_PAYMENT_ATTEMPT, UK | | 카드 입금은 주문 한 건과 연결한다. 무통장입금은 비운다 |
| voided_at, voided_by, void_reason | 일시, FK, `text` | | **정정**. 잘못 넣은 입금은 지우지 않고 이 칸을 채운다 |

- [17_reservation_payment_table.sql](../db/17_reservation_payment_table.sql)에서 표를 만들고, [18_reservation_payment_request_id.sql](../db/18_reservation_payment_request_id.sql)에서 예약별 키 유일 제약 `UNIQUE (reservation_id, request_id)`를 더한다. 기존 키 없는 입금은 그대로 두며 A-32에서는 새 등록의 키를 필수로 받는다. 예약별 입금 이력은 `paid_at`·`id` 내림차순 색인을 사용한다.
- [27_card_payment_tables.sql](../db/27_card_payment_tables.sql)에서 예약의 결제 수단과 카드 주문·취소 표를 더하고 입금 제약을 바꾼다. `(card_payment_attempt_id, reservation_id)`가 주문의 `(id, reservation_id)`를 참조하므로 다른 예약의 주문을 연결할 수 없다.
- 카드 입금은 `pg_tid`와 `card_payment_attempt_id`가 필수다. `payment_pg_tid_idx`는 `method = 'CARD'`인 행만 검사하므로 무통장입금의 `pg_tid`는 다른 무통장입금이나 카드 입금과 같아도 된다.
- 카드 입금은 입금자명·확인 관리자·A-32 재시도 키·정정 세 칸을 비우고 `EXTRA`는 허용하지 않는다. 서버는 예약과 입금의 수단, 승인한 주문의 상태·종류·금액·결제 식별값을 대조한다([예약 API](api/reservation.md) 1.7).
- 예약 한 건에 여러 행. 정정된 행(`voided_at`이 있는 행)은 합계·결제상태·고객 응답에서 뺀다.
- `EXTRA`는 총액(`total_amount`)에 들지 않으므로 결제상태와 잔금 계산에서 뺀다(user-flow.md 4.2, reservation.md 1.5.1).

### 3.10 REFUND (MVP) — 환불 기록

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| reservation_id | FK → RESERVATION | ✓ | 환불할 예약 |
| reason_type | `varchar(20)` | ✓ | `CUSTOMER`(고객 사정) / `AGENCY`(여행사 사정) / `MIN_PAX_NOT_MET`(인원 미달) / `ETC`(기타) |
| paid_total | 금액 | ✓ | 환불을 정하는 시점에 실제로 받은 돈 — 정정되지 않은 입금 기록의 합, **추가요금(`EXTRA`) 포함**. 결제상태의 "입금 합계"(추가요금 제외)와 다르다. 고객 API의 `paidAmount`와 같은 값 |
| cancel_fee | 금액 | ✓ | 고객 사정 등으로 직접 취소할 때 관리자가 넣는 수수료(규정은 참고로 보여 준다). 0원 이상이며 기본값은 없다. 거절·여행사 사정(`AGENCY`) 취소·행사취소는 0원 |
| compensation_amount | 금액 | | 여행사 사정 취소의 배상액 [조건부] — 이번 범위에서는 쓰지 않고 환불액 계산에 넣지 않는다. 배상 기준을 정할 때 함께 정한다 |
| refund_amount | 금액 | ✓ | 직접 취소·거절은 `paid_total` − `cancel_fee`, 행사취소는 `paid_total` 전액 |
| refund_bank, refund_account, refund_holder | 각각 `varchar(50)` | | [제안] 대기 등록 때는 비워 둔다. 송금 직전에 확인한 계좌 정보는 완료 시 가린 값만 저장한다(5.4) |
| status | `varchar(10)` | ✓ | `PENDING`(대기) / `DONE`(완료). 기본값은 없다 |
| refunded_at | 일시 | | 환불 완료를 기록할 때의 서버 시각 |
| processed_by | FK → ADMIN_USER | | 환불 완료를 기록한 관리자 |
| memo | `varchar(500)` | | 환불 메모. 취소·거절 사유는 예약 상태 이력(3.11)에 남으므로 여기에 다시 적지 않는다 |
| created_at, updated_at | 일시 | ✓ | 등록·수정 시각. 기본값은 각각 `now()`다 |
| created_by, updated_by | FK → ADMIN_USER | | 등록·수정한 관리자 |

- [20_reservation_refund_table.sql](../db/20_reservation_refund_table.sql)에서 표를 만든다. 예약 한 건에 환불을 여러 건 기록할 수 있다.
- 환불액이 0원이면 행을 만들지 않는다. 따라서 받은 돈(`paid_total`)과 환불액(`refund_amount`)은 모두 0보다 크다.
- `refund_amount = paid_total - cancel_fee`다. 받은 돈이 35,000원이고 수수료가 5,000원이면 환불액은 30,000원이다.
- 대기(`PENDING`)일 때는 `refunded_at`·`processed_by`와 계좌 세 칸을 모두 비워 둔다. 완료(`DONE`)할 때는 `refunded_at`·`processed_by`를 반드시 채운다. 카드 환불은 계좌를 받지 않는다. 무통장입금도 나중에 행은 남기고 개인정보만 파기할 수 있도록(5.3) 완료 후에 계좌 세 칸을 비울 수 있다.
- 여행사 사정(`AGENCY`)과 인원 미달(`MIN_PAX_NOT_MET`)일 때 수수료가 0원인지는 서버가 검사한다.
- 예약별 환불 상태를 찾을 때는 `(reservation_id, status)` 색인을 쓴다. 대기 목록은 `(status, id)` 색인으로 생성 순으로, 완료 목록은 `(status, refunded_at desc, id desc)` 색인으로 완료 시각이 늦은 순으로 읽는다. 완료 시각이 같으면 `id`가 큰 행이 먼저다.

#### 3.10.1 CARD_PAYMENT_ATTEMPT (MVP) — 테스트 카드 주문

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| reservation_id | FK → RESERVATION | ✓ | 결제할 예약 |
| order_id | `varchar(64)` UK | ✓ | 서버가 무작위로 만드는 주문번호 |
| payment_type | 코드 | ✓ | `DEPOSIT`(예약금) / `BALANCE`(잔금) / `FULL`(전액) |
| amount | 금액 | ✓ | 주문을 준비할 때 다시 계산한 금액. 100원 이상 |
| due_at | 일시 | ✓ | 주문을 준비할 때의 입금 기한 |
| expires_at | 일시 | ✓ | 준비 후 10분이 되는 시각. 자동 해제 대상의 첫 결제는 이 시각과 첫 입금 기한 중 이른 쪽 |
| status | 코드 | ✓ | `READY`(준비) / `CONFIRMING`(승인 중) / `CHECK_REQUIRED`(확인 필요) / `APPROVED`(승인 완료) / `FAILED`(실패) / `EXPIRED`(만료) |
| payment_key | `varchar(200)` UK | | 승인 요청 전에 저장하는 업체 결제 식별값 |
| request_id | UUID UK | | 승인할 때 만든 요청번호이자 승인 재시도 키. 입금으로 기록할 수 없는 승인을 취소할 때는 취소 사유로 보내고, 취소 재시도 키는 이 값과 `unmatched_cancel_requested_at`으로 따로 만든다 |
| confirm_started_at | 일시 | | 승인을 시작한 시각 |
| approved_at | 일시 | | `APPROVED`일 때만 반드시 채운다 |
| result_code | `varchar(100)` | | `FAILED`·`CHECK_REQUIRED`에서만 오류 코드를 남길 수 있다 |
| reconcile_reason, reconciled_by, reconciled_at | `varchar(500)`, FK → ADMIN_USER, 일시 | | 마지막 재조회 사유·관리자·시각. 셋을 함께 채우거나 모두 비운다 |
| unmatched_cancel_started_at | 일시 | | 입금으로 기록할 수 없는 승인의 취소를 시작한 시각. 5분 뒤 처리를 이어받거나 분명한 거절을 저장할 때 갱신하고 늦게 온 응답을 가려낸다 |
| unmatched_cancel_requested_at | 일시 | | 현재 취소 재시도 키의 기준 시각. 첫 취소 직전과 분명한 거절을 저장할 때만 취소 시작 시각과 같은 값으로 채운다. 재시도 기한 15일을 여기서부터 센다 |
| unmatched_cancel_balance | 금액 | | 현재 취소 재시도 키로 처음 보내기 직전에 조회한 업체 잔액. 0보다 크다. 같은 키로 다시 보내기 전에 새로 조회한 잔액과 대조한다. 분명한 거절을 저장할 때 비우고 새 키를 처음 쓸 때 다시 채운다 |

- 준비·만료이면 `payment_key`·`request_id`·`confirm_started_at`과 재조회 기록을 비우고 나머지 상태에서는 앞의 셋을 모두 채운다. 승인 완료만 입금으로 기록한다.
- 맞지 않는 승인 취소의 두 시각은 함께 비우거나 재조회 기록이 있는 `CHECK_REQUIRED`·`FAILED` 주문에만 함께 남긴다. 취소 재시도 키의 기준 시각은 이번 시작 시각보다 늦을 수 없다.
- [31_card_unmatched_cancel_balance.sql](../db/31_card_unmatched_cancel_balance.sql)에서 취소 잔액 칸을 비운 채 추가한다. 취소 재시도 키의 기준 시각이 있는 주문에만 채울 수 있다.
- `(reservation_id, id)` 유일 제약은 입금에서 참조하는 키이며 예약별로 끝난 주문까지 찾을 때도 쓴다.
- 준비·승인 중·확인 필요를 합쳐 예약당 한 건만 둔다(`reservation_id` 부분 유일 색인). 승인 중·확인 필요 주문을 자동으로 조회할 때는 `(status, confirm_started_at)` 부분 색인을 쓴다.

#### 3.10.2 CARD_CANCELLATION (MVP) — 테스트 카드 취소

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| refund_id | FK → REFUND | ✓ | 취소할 금액을 배분한 환불 |
| payment_id | FK → PAYMENT | ✓ | 취소할 카드 입금 |
| amount | 금액 | ✓ | 해당 입금에서 취소할 금액. 0보다 크다 |
| status | 코드 | ✓ | `PENDING`(대기) / `PROCESSING`(처리 중) / `CHECK_REQUIRED`(확인 필요) / `DONE`(완료) |
| request_id | UUID UK | ✓ | 환불 등록 때 만든 요청번호. 취소 사유로 보내며 요청 시각과 함께 재시도 키를 만든다 |
| requested_at | 일시 | | 현재 재시도 키의 기준 시각. 첫 취소 요청 직전에 기록하고 분명한 거절을 저장할 때만 갱신한다. 여기서부터 15일을 센다 |
| started_at | 일시 | | 이번 처리를 시작한 시각. 5분 뒤 처리를 이어받을 때 갱신하고 늦게 온 응답을 가려낸다 |
| transaction_key, canceled_at | `varchar(200)` UK, 일시 | | 업체 취소 거래번호와 취소 시각. `DONE`이면 둘 다 채우고 그 외에는 모두 비운다 |
| result_code | `varchar(100)` | | `CHECK_REQUIRED`와 재처리 중(`PROCESSING`)에만 오류 코드를 남길 수 있다 |
| processed_by | FK → ADMIN_USER | | 카드 취소를 처리한 관리자. 완료할 때 필수 |

- 대기일 때는 처리 시작·최초 요청 시각과 처리자를 비운다. 그 밖의 상태에서는 처리 시작 시각이 필수다. 업체에 처음 조회할 때 실패하면 취소를 요청하기 전이므로 최초 요청 시각은 비어 있다.
- `(refund_id, payment_id)`는 유일하다. 입금별 취소 기록은 `payment_id` 색인으로 찾는다. 서버는 예약을 잠근 뒤 같은 예약의 정정되지 않은 카드 입금인지, 다른 환불에 이미 배분했는지 확인한다. 건별 금액은 취소 가능한 잔액 이내이고 합계는 환불액과 같아야 한다.
- 최근 승인부터 배분한다. 예를 들어 예약금 3만 원과 잔금 7만 원 중 9만 원을 환불하면 잔금 7만 원과 예약금 2만 원을 각각 한 행에 기록한다.
- 주문과 취소에는 생성·수정 시각을 남기고 취소에는 등록·수정 관리자도 남긴다(0.2). 상태가 바뀌는 순서는 [예약 흐름](user-flow.md) 4.2.1, 재조회와 취소 절차는 [예약 API](api/reservation.md) A-31·A-35를 따른다.
- 주문번호·업체 결제 식별값·카드 입금의 `pg_tid`·취소 거래번호와 오류 코드는 빈 문자열이나 공백 문자를 허용하지 않는다. 재조회 사유에는 공백 외의 글자가 하나 이상 있어야 한다.

### 3.11 RESERVATION_STATUS_HISTORY (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| reservation_id | FK | ✓ | |
| field | 코드 | ✓ | `STATUS` / `PAYMENT_STATUS` |
| from_value | 코드 | | 이전 값. 새 신청의 첫 기록은 비운다 |
| to_value | 코드 | ✓ | 바뀐 값 |
| changed_by_type | 코드 | ✓ | `CUSTOMER` / `ADMIN` / `SYSTEM` |
| changed_by_id | FK → ADMIN_USER | | `ADMIN`일 때 필수. `CUSTOMER`·`SYSTEM`이면 비운다 |
| reason | 긴 글 | | 확정·거절·취소·여행완료·되돌리기의 사유(A-31은 필수), 고객 취소 사유 |
| created_at | 일시 | ✓ | 바뀐 시각 |

- DB는 `field`에 해당하는 상태 코드만 받는다. 상태 전이는 예약 서비스가 검사한다([user-flow.md](user-flow.md) 4장).
- 취소 요청을 철회할 때 돌아갈 상태를 이 이력에서 찾는다(user-flow.md 4.1).

### 3.12 RESERVATION_MEMO (MVP)

이 표는 아직 만들지 않았다. 메모 쓰기(A-31)를 만들 때 새 번호의 스크립트로 더한다.

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| reservation_id | FK | ✓ | |
| admin_id | FK → ADMIN_USER | ✓ | 쓴 사람 |
| content | 긴 글 | ✓ | |
| created_at | 일시 | ✓ | |

### 3.13 비회원 조회 확인 토큰 (MVP)

- API 서버 한 대를 전제로 토큰의 SHA-256 해시, 예약 ID, 만료 시각을 서버 메모리에 저장한다 [가정]. 받은 토큰은 해시해 비교한다. [저장 방식 합의](https://github.com/fds213/ieum-tour-team/issues/20#issuecomment-7377700950)
- 유효기간은 발급 후 30분이다 [가정: reservation.md 1.2]. 만료된 토큰은 요청 시 거절하고, 만료 기록은 주기적으로 지운다.
- 서버를 재시작하면 메모리 기록이 초기화되므로 고객은 예약을 다시 조회한다.

### 3.14 비회원 조회 실패 횟수 (MVP)

- 정규화한 예약번호를 키로 연속 실패 횟수·잠금 만료 시각·마지막 실패 시각을 서버 메모리에 저장한다(3.13과 같은 전제). 존재하지 않는 예약번호도 같은 방식으로 센다.
- 잠금 확인과 실패 횟수 갱신·초기화는 한 번에 하나씩 처리하고, 휴대폰 확인은 겹칠 수 있다. 같은 예약번호는 지금까지 틀린 횟수와 확인 중인 요청을 합쳐 5회까지만 받는다. 5회 연속 실패하면 10분 동안 잠그고, 잠금이 풀린 뒤 실패하면 1부터 센다 [가정].
- 조회에 성공하면 해당 기록을 지운다. 마지막 실패에서 하루가 지난 기록은 주기적으로 지운다 [가정].
- 메모리에는 실패 기록과 아직 기록이 없는 확인 중 예약번호를 합쳐 최대 10,000개를 둔다. 상한에서 새 번호를 받으면 확인 중이 아니면서 마지막 실패 후 24시간이 지난 기록을 먼저 정리한다. 그래도 자리가 없으면 휴대폰 확인 전에 429를 반환한다. 상한을 이유로 만료 전 기록이나 확인 중인 기록을 지우지 않는다.

### 3.15 TERMS (MVP) — 약관 판

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| terms_type | `varchar(30)` | ✓ | `SERVICE` / `OVERSEAS_TRAVEL` / `DOMESTIC_TRAVEL` / `DISPUTE_RESOLUTION` / `PRIVACY_POLICY` / `PRIVACY_CONSENT` / `MARKETING` / `SIGNUP_PRIVACY_CONSENT`만 허용한다 |
| title | `varchar(200)` | ✓ | 화면 제목 |
| version | `varchar(50)` | ✓ | "2026-11-01 판". `(terms_type, version)`은 중복할 수 없다 |
| content_html | HTML | ✓ | 본문 |
| effective_at | 일시 | ✓ | 시행 시각 |

- [04_content_tables.sql](../db/04_content_tables.sql)에서 만든다. 공통 등록·수정 시각은 `NOT NULL DEFAULT now()`이고, 작성자·수정자는 `ADMIN_USER.id`를 가리킨다. 예시·시험 데이터는 작성자·수정자를 비울 수 있다.
- [26_signup_terms_type.sql](../db/26_signup_terms_type.sql)에서 `terms_type_valid`에 가입용 개인정보 동의(`SIGNUP_PRIVACY_CONSENT`)를 추가한다. 예약용(`PRIVACY_CONSENT`)과 시행 판을 따로 고른다. 소셜 가입과 자체 가입은 [같은 가입용 판](api/member.md#33-회원-가입-c-20--post-apimembers)을 쓴다.
- 제약을 바꿔도 가입용 판은 생기지 않는다. 예시 없이 만든 DB에는 [약관 등록 방법](architecture.md#62-db와-예시-데이터)에 따라 확인한 문구로 판을 등록한다. 가입을 열기 전에 `GET /api/terms`에서 `SERVICE`와 `SIGNUP_PRIVACY_CONSENT`가 모두 시행 중인지 확인한다.
- 시행 중인 판은 종류별로 `effective_at`이 현재 시각 이하인 판 중 가장 늦은 것이다. 같은 종류에 시행 시각이 같은 판이 여러 개면 `id`가 큰 판을 우선한다 [가정]. 조회용 색인은 `(terms_type, effective_at DESC, id DESC)`다. 옛 판은 지우지 않는다(동의 기록이 가리킨다).
- **종류별 성질(필수인지, 신청서에서 받는지, 어느 상품에 적용하는지, 약관 화면에 싣는지)은 표에 두지 않고 코드(enum)에 둔다.** 관리자가 바꾸지 않는 값이다. 값은 content.md 「C-10, C-41 약관」 표. 그래서 `is_required` 칸을 두지 않는다.

### 3.16 TERMS_AGREEMENT (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| reservation_id | FK → RESERVATION | | 예약 신청에서 동의(회원·비회원 모두) |
| member_id | FK → MEMBER | | 회원가입에서 동의(P2) |
| terms_id | FK → TERMS | ✓ | 동의한 **판** |
| agreed_at | 일시 | ✓ | 서버가 정한 동의 시각 |

- [08_terms_agreement.sql](../db/08_terms_agreement.sql)에서 만든다. 기록 표라 `created_at`(`NOT NULL DEFAULT now()`)만 있고 수정 시각·작성자 칸은 없다.
- [24_member_tables.sql](../db/24_member_tables.sql)에서 `reservation_id`와 `member_id` 중 **정확히 하나**만 채우도록 바꾼다. 회원이 예약할 때도 동의에는 예약 번호만 둔다. 누가 예약했는지는 예약 표에서 찾는다.
- `(reservation_id, terms_id)`와 `(member_id, terms_id)`는 각각 중복할 수 없다. 가입 때 동의한 판에도 예약마다 다시 동의할 수 있다.
- FK는 기본 삭제 규칙(`NO ACTION`)이다. 동의 기록이 남은 예약·회원·약관 판은 지울 수 없다.
- 동의한 약관만 행을 만든다(선택 약관에 동의하지 않으면 행이 없다). 시행 판과 필수 동의 확인은 서버가 한다(#163).

### 3.17 NOTICE (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| title | 문자열 | ✓ | 공지 제목 |
| content_html | HTML | ✓ | 공지 본문. 저장할 때 허용한 태그만 남긴다 |
| pinned | 참/거짓 | ✓ | 상단고정 |
| visible | 참/거짓 | ✓ | 숨긴 공지는 고객에게 없는 것과 같다(404) |
| created_at | 일시 | ✓ | 등록 시각. 상단고정 다음 정렬 기준 |
| updated_at | 일시 | ✓ | 수정 시각 |
| created_by, updated_by | 관리자 FK | | 작성·수정 관리자([3.21](#321-admin_user-mvp)). 개발·시험 데이터는 비울 수 있다 |

- [11_notice_table.sql](../db/11_notice_table.sql)에서 만든다. 제목은 200자까지다.
- 고객 목록(C-30)과 메인(C-01, 최대 5개)은 보이는 공지만 `pinned DESC, created_at DESC, id DESC` 순으로 읽는다(등록 시각이 같으면 번호 큰 것 먼저). 이 순서의 부분 색인(`WHERE visible`)을 둔다.

### 3.18 FAQ (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| category | 문자열 | ✓ | 분류 이름을 글로 적는다("예약·결제"). 분류 표를 따로 두지 않고, A-41에서 기존 분류를 고르거나 새로 적는다 |
| question | 문자열 | ✓ | 질문 |
| answer_html | HTML | ✓ | 답. 저장할 때 허용한 태그만 남긴다 |
| display_order | 정수 | ✓ | 오름차순. 분류와 상관없이 전체 FAQ에 하나의 순서다 — 분류의 순서는 분류마다 가장 앞 FAQ의 자리로 정해진다. 같은 값이면 `id` 순 |
| visible | 참/거짓 | ✓ | 숨기면 고객 FAQ에 나오지 않는다 |

- [15_content_faq_history_table.sql](../db/15_content_faq_history_table.sql)에서 만든다. 분류는 50자, 질문은 300자까지다 [가정]. 0.2의 `created_at`·`updated_at`·`created_by`·`updated_by`도 둔다. 개발용 예시(보이는 FAQ 셋·숨긴 FAQ 하나)는 `db/15_content_faq_history_values_sample.sql`이다.
- 관리자는 A-41에서 쓰고 고친다([content.md](api/content.md) A-41). 새 FAQ는 가장 큰 `display_order` + 1로 맨 뒤에 붙는다. 수정·삭제 충돌은 `updated_at`(초까지 — 저장마다 앞으로만 바뀌게 적는다)을 견주어 막는다. FAQ는 운영 데이터가 아니라(5.3) 지울 때 행을 지운다.

### 3.19 COMPANY_HISTORY (MVP) — 회사 연혁

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| year | 정수 | ✓ | 2026 |
| month | 정수 | | 1–12. 비면 그 해의 일 |
| content | 문자열 | ✓ | 한 줄 내용(글만, HTML 아님) |
| display_order | 정수 | ✓ | 관리자가 정한 순서(오름차순). 새로 넣으면 맨 앞(최근 것 먼저) [가정] |

- [15_content_faq_history_table.sql](../db/15_content_faq_history_table.sql)에서 만든다. `month`는 비우거나 1–12만 받는다(검사 제약). 내용은 300자까지다 [가정]. 0.2의 `created_at`·`updated_at`·`created_by`·`updated_by`도 둔다. 개발용 예시(월이 있는 줄 둘·없는 줄 하나)는 `db/15_content_faq_history_values_sample.sql`이다.
- 회사 소개 글은 이 표가 아니라 SITE_SETTING의 `company_intro_html`이다(5.7).

### 3.20 SITE_SETTING (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| setting_key | `varchar(80)` UK | ✓ | 키는 중복할 수 없다. 키 목록은 5.7 |
| setting_value | 긴 글 | | 값. 목록은 JSON 글로 담는다 |

- [04_content_tables.sql](../db/04_content_tables.sql)에서 만든다. 공통 시각·작성자·수정자 칸은 TERMS(3.15)와 같다.
- 키-값으로 두는 이유: 사업자 정보·링크처럼 값이 하나씩이고 자주 늘어난다. 키를 더할 때 표 구조를 바꾸지 않는다.
- 키는 코드에 정해 둔다. 관리자 화면(A-49)은 정해진 키의 값만 고친다.

### 3.21 ADMIN_USER (MVP)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| login_id | 문자열 UK | ✓ | 사용 중지된 계정의 아이디도 다시 쓰지 않는다 |
| password_hash | 문자열 | ✓ | BCrypt 해시. 원문 비밀번호는 어디에도 남기지 않는다. 꼴(`$2a$`·`$2b$`·`$2y$`, 비용 04–31)은 검사 제약으로 막는다 — DB를 직접 고쳐 복구할 때 틀린 값이 들어가지 않게 |
| name | 문자열 | ✓ | 관리자 이름 |
| role | 코드 | ✓ | `SUPER` / `PRODUCT` / `RESERVATION`. MVP는 모두 `SUPER` [가정: user-flow.md 1.1] |
| status | 코드 | ✓ | `ACTIVE` / `DISABLED` |
| password_change_required | 참/거짓 | ✓ | 임시 비밀번호(계정 추가·비밀번호 초기화)면 참. 참이면 비밀번호를 바꾸기 전까지 다른 관리자 API를 막는다. 기본 참 |
| temporary_password_expires_at | 일시 | | 임시 비밀번호의 기간이 끝나는 시각 — 이 시각부터 그 임시 비밀번호로 로그인할 수 없다. 계정 추가·비밀번호 초기화 때 서버가 그때부터 24시간 뒤로 넣고, 자기 비밀번호를 바꾸면 비운다. `password_change_required`가 참인데 비었으면 지난 것으로 본다(로그인할 수 없다 — DB에 직접 넣은 행이 빠뜨려도 기간 없는 임시 비밀번호가 생기지 않게. 기존 행을 직접 초기화할 때는 예전 값이 남지 않게 함께 바꾼다 — [api/member.md](api/member.md) 1.3 끝) |
| failed_login_count | 정수 | ✓ | 로그인·비밀번호 바꾸기에서 틀린 횟수. 기본 0 |
| locked_until | 일시 | | 로그인 실패 잠금이 풀리는 시각. 잠금은 `status`가 아니라 이 칸으로 정한다 |
| last_login_at | 일시 | | 마지막으로 로그인한 시각. 첫 로그인 전에는 비운다 |
| session_version | 정수 | ✓ | 세션 판 번호. 사용 중지·비밀번호 초기화·자기 비밀번호 바꾸기 때 1 올린다. 서버는 관리자 API 요청마다 세션이 가진 번호와 견주어 다르면 그 세션을 끝낸다([api/member.md](api/member.md) 1.5). 다시 사용으로 바꿔도 내리지 않는다. 기본 0 |

- 잠금·임시 비밀번호(24시간 기간 포함)의 규칙은 [api/member.md](api/member.md) 1.3·1.4다. 아이디·이름 길이와 잠금 횟수·시간 같은 [가정] 숫자는 서버가 지키고 표에는 걸지 않는다.
- 계정은 지우지 않는다. 그만둔 관리자는 사용 중지한다(A-47). 상품의 작성자 칸(0.2), 입금·환불·상태 이력·메모의 처리자 칸이 이 표를 가리킨다.
- 0.2의 `created_by`·`updated_by`도 둔다 — 이 계정을 추가한 관리자와 마지막으로 바꾼 관리자다. 맨 처음 계정은 비운다.
- 로그인은 Spring Security 세션 방식이다([AGENTS.md](../AGENTS.md) 「로그인·보안」). 서버는 이 표로 로그인을 확인한다. 로컬 DB의 개발용 예시 계정은 `db/03_admin_sample.sql`에 있다.

### 3.22 조건부·P2 표

#### MEMBER — 회원 (C-20·C-21·C-22·C-23)

[24_member_tables.sql](../db/24_member_tables.sql)에서 관리자 계정과 별도로 만든다. 로그인·가입 절차는 [회원 명세](api/member.md) 3장에 있다.

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| name | 문자열(50) | ✓ | 공백만으로 된 이름은 허용하지 않는다 |
| phone | 문자열(11) | ✓ | `010`으로 시작하는 숫자 11자리. 휴대폰 중복 제한은 [미확정]이라 유일 제약을 두지 않는다 |
| email | 문자열(254) | | 자체 가입 회원의 아이디(UK). 소셜 회원은 비운다 |
| password_hash | 문자열(100) | | 자체 가입 회원의 BCrypt 해시(60자). 소셜 회원은 비운다 |
| failed_login_count | 정수 | ✓ | 로그인 비밀번호를 연속으로 틀린 횟수. 기본 0, 음수 금지. 비밀번호 재설정 요청은 세지 않는다 |
| locked_until | 일시 | | 로그인 잠금이 풀리는 시각. 비어 있거나 이 시각이 지나면 잠겨 있지 않다 |
| session_version | 정수 | ✓ | 회원 세션 판 번호. 기본 0, 음수 금지. 비밀번호를 재설정하면 1 올린다 |
| status | 코드(20) | ✓ | `ACTIVE`(사용, 기본값)·`DISABLED`(사용 중지) |
| last_login_at | 일시 | | 첫 로그인 전에는 비운다 |

- `created_at`과 `updated_at`은 필수이고 기본값은 `now()`다. 선택한 마케팅 동의는 약관 동의 표에 남긴다.
- [28_member_local_account.sql](../db/28_member_local_account.sql)에서 이메일과 해시를 함께 채우거나 함께 비우도록 한다. 같은 이메일은 한 번만 저장한다(`member_email_unique`).
- 서버는 이메일 앞뒤 공백을 지우고 영문·숫자·기호인지 확인한 뒤 소문자로 바꿔 저장한다. 표에서는 인쇄 가능한 ASCII 문자 중 공백과 대문자를 제외하고 `@` 앞뒤에 글자가 있는지 검사한다. 이메일 주소 형식은 서버에서 확인한다([회원 명세](api/member.md) 3.6).
- 포인트는 [미확정]이라 `point_balance`를 두지 않는다.

#### MEMBER_SOCIAL_ACCOUNT — 소셜 로그인 연결 (C-25)

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| member_id | FK → MEMBER | ✓ | 회원별 연결을 찾는 색인을 둔다 |
| provider | 코드(10) | ✓ | `GOOGLE`·`KAKAO`·`NAVER` |
| provider_user_id | 문자열(255) | ✓ | 제공자가 준 사용자 번호. 비어 있거나 공백뿐이면 거절한다 |

- `(provider, provider_user_id)`는 중복할 수 없다. 제공자가 다르면 같은 번호도 서로 다른 계정이다. 표는 한 회원에 여러 연결을 허용하지만 이번에는 다른 계정을 추가로 연결하는 기능을 만들지 않는다.
- 연결한 시각 `created_at`만 기록한다(필수, 기본값 `now()`). 제공자 토큰은 저장하지 않는다.

#### 그 밖의 조건부·P2 표

| 표 | 단계 | 핵심 칸 | 설명 |
|---|---|---|---|
| POINT_HISTORY | P2 | member_id, change_type(`EARN`·`USE`·`EXPIRE`·`CANCEL`), amount(±), reservation_id, reason, expires_at, created_at | 남은 포인트 = `amount`의 합. 포인트를 만들 때 `MEMBER.point_balance`를 캐시로 추가하는 안이다. 적립·사용 방법·기한, 1포인트 = 1원인지 [미확정: C-27] |
| REVIEW | P2 | member_id, product_id, reservation_id, rating(1–5), content, visible | 여행완료(`COMPLETED`) 예약의 회원만 쓴다 |
| INQUIRY | P2 | type(`QUOTE`), member_id(비울 수 있음), name, phone, email, pax, preferred_date(글), budget(글), content, answer, status | 단체 견적 문의(C-34). 1:1 문의는 카카오톡 채널로 받아 표를 두지 않는다(C-32, A-43 보류) |
| BANNER | P2 | image_url, link_url, start_at, end_at, display_order, visible | MVP는 메인 고정 이미지 |
| WAITLIST | P2 | departure_id, name, phone, pax, status | 대기예약 |

### 3.23 PRODUCT_DRAFT (MVP) — 상품 임시저장

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| product_code ~ display_order | TRAVEL_PRODUCT(3.2)의 A-11 기본정보 칸과 같다 | | 모두 비울 수 있다. 상세내용·이미지·일정은 등록한 뒤에 쓰므로 두지 않는다 |
| status | 코드 | | 등록할 때 고를 판매상태 `DRAFT`·`ON_SALE` |
| product_id | FK → TRAVEL_PRODUCT, UK | | 등록에 성공하면 만든 상품. 비어 있으면 등록 전 |

- [12_product_draft.sql](../db/12_product_draft.sql)에서 만든다. 칸의 타입·길이는 그 스크립트가 원본이다(#155 1절). 0.2의 `created_at`·`updated_at`·`created_by`·`updated_by`도 둔다.
- 칸 하나만 보는 검사(코드 값·범위)만 둔다. 최소 ≤ 최대 인원, 예약금 방식과 금액의 짝 같은 칸끼리 검사는 등록할 때 서버가 한다 — 예약금 방식만 골라 둔 임시저장도 저장되게.
- `product_code`는 유일 제약이 없다. 겹치는지는 등록할 때 `TRAVEL_PRODUCT`의 유일 제약이 본다.
- `category_id`는 `ON DELETE SET NULL`이다. 임시저장은 운영 데이터(5.3)가 아니라 카테고리를 지울 때 막지 않고 칸만 비운다. 이 칸에 색인을 둔다.
- `product_id`의 유일 제약은 상품 하나를 임시저장 둘이 가리키지 않게 한다. 임시저장 하나로 상품이 둘 생기지 않게 하는 것은 등록·덮어쓰기·버리기가 이 행을 잠가 읽는 서버 쪽이다(#155 3절).

### 3.24 PRODUCT_COLLECTION · PRODUCT_COLLECTION_ITEM (MVP) — 상품 묶음

**PRODUCT_COLLECTION** — 묶음

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| name | 문자열 | ✓ | "추천 상품", "이벤트", "가성비" (카테고리 이름과 같은 50자) |
| display_order | 정수 | ✓ | 메인·메뉴에서의 순서(오름차순, 같으면 `id` 순). 기본 0 |
| visible | 참/거짓 | ✓ | 숨기면 메인·메뉴·목록에서 빠진다. 기본 참 |

**PRODUCT_COLLECTION_ITEM** — 묶음에 넣은 상품

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| collection_id | FK → PRODUCT_COLLECTION | ✓ | 묶음을 지우면 이 행도 지워진다(`ON DELETE CASCADE`) |
| product_id | FK → TRAVEL_PRODUCT | ✓ | 상품은 지우지 않으므로 삭제 규칙이 없다 |
| display_order | 정수 | ✓ | 묶음 안의 순서. 저장할 때 보낸 순서대로 1부터 |

- [13_product_collection_table.sql](../db/13_product_collection_table.sql)에서 만든다. 개발용 예시(「추천 상품」 묶음 하나)는 `db/13_product_collection_values_sample.sql`이다(#154 2절).
- 묶음은 카테고리와 따로 둔다. 상품 하나가 묶음 여럿에 들어가고, 상품 표와 카테고리는 그대로다. 묶음에 넣어도 고객에게는 보이는 상품([product.md](api/product.md) 1장)만 나온다.
- 묶음 표에는 0.2의 `created_at`·`updated_at`·`created_by`·`updated_by`를 둔다. 연결 표는 목록을 통째로 바꾸므로 `created_at`·`created_by`(그 목록을 마지막으로 저장한 때·사람)만 둔다.
- `(collection_id, product_id)`는 중복할 수 없다. 첫 칸이 `collection_id`라 묶음별로 읽는 색인을 겸한다.
- `ON DELETE CASCADE`는 묶음이 운영 데이터(5.3)가 아니어서 둔다 — 묶음을 지우면 연결 행만 함께 지우고 상품은 그대로다.

### 3.25 PRODUCT_OPTION (MVP) — 상품 옵션

상품마다 고를 수 있는 추가요금이다. 이번에는 1인실만 둔다(#141). 관리자는 A-15에서 정하고, 고객은 C-04에서 고른다.

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| product_id | FK → TRAVEL_PRODUCT | ✓ | 상품은 지우지 않으므로 삭제 규칙이 없다 |
| option_type | 코드(20) | ✓ | `SINGLE_ROOM`(1인실) |
| name | 문자열(50) | ✓ | 화면에 보일 이름(「1인실 추가」 등). 공백만으로 된 이름은 허용하지 않는다 |
| price | 금액 | ✓ | 1인·전체 일정 기준 추가요금. 0원도 된다 |
| visible | 참/거짓 | ✓ | 끄면 고객이 고를 수 없다. 기본 참 |

- [25_product_option_table.sql](../db/25_product_option_table.sql)에서 만든다. 0.2의 `created_at`·`updated_at`·`created_by`·`updated_by`도 둔다.
- `(product_id, option_type)`는 중복할 수 없다 — 상품마다 1인실은 한 행이다. 첫 칸이 `product_id`라 상품별로 읽는 색인을 겸한다.
- 요금 단위는 1인·전체 일정으로 정해 두어 단위 칸(`price_unit`)을 두지 않는다. 다른 단위가 필요한 옵션을 만들 때 새 번호의 스크립트로 더한다.
- 판매를 멈추면 행을 지우지 않고 `visible`을 끈다. 다시 켜도 같은 행이라 옵션 번호가 그대로다. 예약이 고른 옵션(RESERVATION_OPTION)이 이 행을 가리키므로 운영 데이터(5.3)처럼 지우지 않는다.

### 3.26 RESERVATION_OPTION (MVP) — 예약 옵션

예약할 때 고객이 고른 상품 옵션의 스냅샷이다. 이번에는 1인실만 둔다(#141·#527). 신청(C-10)에서 저장하고, 예약 상세(C-13·C-23·A-31)와 명단(A-25)에서 읽는다.

| 칸 | 타입 | 필수 | 설명 |
|---|---|---|---|
| reservation_id | FK → RESERVATION | ✓ | 예약은 지우지 않으므로 삭제 규칙이 없다(기본 `NO ACTION`) |
| option_id | FK → PRODUCT_OPTION | ✓ | 참조 중인 상품 옵션 삭제를 막는다(기본 `NO ACTION`) |
| name | 문자열(50) | ✓ | 신청 시점의 옵션 이름 스냅샷. 공백만으로 된 이름은 허용하지 않는다 |
| qty | 정수 | ✓ | 사용 인원 수(`1–99`, 예약 한 건당 여행자 수 상한 #417·#536). 성인+아동 합계 이하는 서비스에서 검사한다 |
| price | 금액 | ✓ | 신청 시점의 1인·전체 일정 단가 스냅샷(`0–100,000,000`원, #141·#536). 0원 무료 옵션도 선택하면 저장한다 |

- [29_reservation_option.sql](../db/29_reservation_option.sql)에서 만든다. 0.2의 `created_at`·`updated_at`·`created_by`·`updated_by`도 둔다(고객 웹 신청은 `created_by`·`updated_by`를 비운다).
- `(reservation_id, option_id)`는 중복할 수 없다 — 같은 예약에 같은 옵션을 두 번 넣지 않는다. 첫 칸이 `reservation_id`라 예약별로 읽는 색인을 겸한다.
- `option_id`에는 상품 옵션별 참조 확인·조회용 색인(`reservation_option_option_id_idx`)을 둔다.
- `amount`(`price × qty`)는 조회할 때 계산하므로 별도 칸으로 저장하지 않는다.
- 신청 뒤 `PRODUCT_OPTION`의 이름·단가·노출이 바뀌거나 예약이 취소·환불돼도 저장한 스냅샷 행은 수정·삭제하지 않고 보존한다.

## 4. 다국어 — 번역 표 (P2)

다국어(영어·중국어·일본어)는 **원문 표마다 번역 표를 하나씩** 둔다.

| 규칙 | 내용 |
|---|---|
| 원문 | 각 표의 칸이 한국어 원문이다. 한국어만 쓰는 MVP는 번역 표 없이 돈다 |
| 번역 표 모양 | `{원문 표}_TRANSLATION`: `id`, `{원문 표 이름의 소문자}_id`(FK — 예: `travel_product_id`, `faq_id`), `lang`, 번역할 칸(원문과 같은 이름), 공통 칸(0.2). (원문 행, `lang`)은 겹치지 않는다 |
| `lang` 값 | `en`, `ja`, `zh-Hans`(간체) [미확정: 간체·번체] |
| 번역이 없을 때 | **칸마다** 한국어 원문을 쓴다. 번역 행이 있어도 비어 있는 칸은 원문 |
| 언제 만드나 | 다국어를 시작할 때 `db/`에 새 번호 스크립트로 번역 표를 더한다. 원문 표는 바꾸지 않는다 |

번역할 표와 칸:

| 원문 표 | 번역 표 | 칸 |
|---|---|---|
| CATEGORY | CATEGORY_TRANSLATION | name |
| TRAVEL_PRODUCT | TRAVEL_PRODUCT_TRANSLATION | name, summary, country_region, highlights_html, detail_html, included_html, excluded_html, notice_html, cancel_policy_html |
| PRODUCT_IMAGE | PRODUCT_IMAGE_TRANSLATION | alt_text |
| PRODUCT_ITINERARY | PRODUCT_ITINERARY_TRANSLATION | title, content_html, hotel, meal_breakfast, meal_lunch, meal_dinner |
| NOTICE | NOTICE_TRANSLATION | title, content_html |
| FAQ | FAQ_TRANSLATION | category, question, answer_html |
| COMPANY_HISTORY | COMPANY_HISTORY_TRANSLATION | content |
| SITE_SETTING | SITE_SETTING_TRANSLATION | setting_value — 5.7 표에서 "번역"에 ✓가 있는 키만 |

- **번역하지 않는 것**
  - 약관(TERMS): 법적 효력이 있는 한국어 원문만 둔다 [가정]. 다른 언어 화면에서는 한국어 원문을 보이고 그렇게 안내한다.
  - 출발건의 출발지·항공(`departure_place`·`flight_info`)과 가격의 연령 기준 글(`age_rule_text`): 출발건마다 있는 짧은 글이라, 매일 출발 상품이면 번역할 행이 너무 많다 [미확정: 다국어를 시작할 때 연령 기준을 상품 단위로 옮길지 다시 본다].
  - 고객이 입력한 예약 정보, 관리자 메모, 코드 값(표시명은 화면이 언어마다 바꾼다 — [api/README.md](api/README.md) 3.4).

## 5. 설계 규칙

### 5.1 가격 스냅샷과 금액
- 출발건 가격과 상품 옵션은 바뀔 수 있다. 예약은 **신청한 순간의 가격과 옵션을 `RESERVATION_TRAVELER.price`·`RESERVATION_OPTION`(`name`·`qty`·`price`)·`RESERVATION.total_amount`에 복사**해 둔다. 뒤에 `DEPARTURE_PRICE`나 `PRODUCT_OPTION`을 고쳐도 이미 받은 예약의 금액과 상세는 바뀌지 않는다.
- 금액은 서버가 계산한다. 화면이 본 총액과 서버 계산이 다르면 예약을 만들지 않는다(`409 RESERVATION_PRICE_CHANGED`, reservation.md C-10).
- 관리자가 금액을 고치면(A-34) `amount_adjusted_reason`에 사유를 남긴다.

### 5.2 예약인원과 초과 예약 막기
- 좌석을 잡는 예약 = `status`가 `REQUESTED`·`CONFIRMED`·`CANCEL_REQUESTED`·`COMPLETED`인 예약. **신청하는 순간 잡는다**(예약 인원에 바로 보여야 한다). 여행완료도 세는 것은 지난 출발건의 예약 인원(A-20·A-23)이 0으로 떨어지지 않게 하려는 것이다.
- 한 예약이 잡는 좌석 = 성인 + 아동 (+ 유아: 사이트 설정 `infant_occupies_seat`, 기본 포함 [가정]).
  - 신청(C-10)에서 `occupySeats`로 실제 확보한 좌석 수를 같은 트랜잭션의 `occupied_seats`에 그대로 저장한다. 취소·거절·환불·행사취소와 미입금 해제는 저장된 값을 그대로 반환에 사용한다(저장된 `0`도 그대로 0석으로 반환한다, #450·#494). 다만 유아 동반 예약의 미입금 자동 해제 제외 조건은 지금도 유지하며, 포함 여부는 후속에서 정한다 [미확정].
  - 기존 예약의 이행·반환 기준(#450): 기존 예약은 별도로 채우지 않고 `null`을 유지한다. `0`은 실제 확보한 좌석이 없었던 경우에 쓴다. `occupied_seats`가 `null`인 미기록 건을 반환할 때는 현재 `infant_occupies_seat` 설정으로 계산해 반환한다. A-49의 유아 좌석 설정은 재계산·동기화를 구현하기 전까지 읽기 전용으로 둔다.
- `reserved_pax` = 그 출발건에서 좌석을 잡는 예약의 좌석 합. 조회를 빠르게 하는 캐시라서 **예약 생성·상태 변경·인원 수정(A-34)과 같은 트랜잭션 안에서만** 고친다. `infant_occupies_seat`를 바꾸면 출발일이 지나지 않은 출발건의 `reserved_pax`를 다시 계산한다.
- 고객 화면은 지금 유아를 포함한 인원으로 남은 자리를 막는다(기본값과 같다). 이 설정을 끌 일이 생기면 고객 API에 그 값을 보내는 칸부터 명세에 더한다 [미확정].
- 고객에게는 실제 인원만 보인다.
- 동시 신청: 예약을 만들 때 **출발건 행을 잠그고(`SELECT … FOR UPDATE`)** 남은 자리를 확인한 뒤 넣는다(`max_pax`가 비면 견주지 않는다). 비관적 잠금으로 정했다(`DepartureRepository.findByIdForUpdate`, [AGENTS.md](../AGENTS.md) 「핵심 로직(예약·좌석·결제·로그인)」).
- 관리자 대리 등록도 같은 길(출발건 행 잠금)을 탄다. 고객 신청은 `max_pax`까지만 받고(비면 제한 없음, 3.5), 관리자 대리 등록·인원 늘리기는 정원을 견주지 않고 최대 인원을 넘겨 받을 수 있다 — 행사취소한 출발건만 거절한다(requirements.md 4.3 R6, #110).

### 5.3 삭제 정책
- 운영 데이터(상품·출발건·예약·결제·환불)는 **지우지 않는다.** 상태로 비활성화하고, 잘못 넣은 입금은 정정(`voided_at`)한다.
- 예약이 없는 출발건을 지울 수 있게 할지 [미확정] — 기본은 `CANCELLED`·비노출.
- 개인정보는 예외다. 보관 기간이 지나면 **파기(가리기)**해야 할 수 있다. 행은 남기고 개인정보 칸만 지운다. 보관 기간 [미확정: requirements.md 7장 C2].

### 5.4 개인정보 보호
- 카드 정보는 업체 결제창에서만 다룬다. 카드 환불에는 계좌를 받지 않는다. 결제 식별값과 취소 거래번호는 서버에서만 대조하며 응답·로그에 넣지 않는다. 업체 요청·응답 원문을 기록하지 않는다.
- 소셜 가입은 제공자와 사용자 번호로, 자체 가입은 이메일로 회원을 구분한다([회원 명세](api/member.md) 3.1·3.6). 두 방식 모두 이름·휴대폰과 가입·마지막 로그인 시각을 기록한다.
  - 소셜 회원은 계정 연결 시각을 기록하고 이메일과 비밀번호 해시는 저장하지 않는다. 로그인 실패 횟수는 0이고 잠금 해제 시각은 비어 있다.
  - 자체 가입 회원은 이메일과 비밀번호 해시를 저장하고 로그인 실패 횟수와 잠금 해제 시각을 갱신한다(3.22).
- 예약 때 받는 개인정보는 예약자 이름·휴대폰·이메일, 여행자 이름·생년월일·성별·휴대폰·이메일, 환불할 때의 환불계좌다. **여권번호 같은 고유식별정보는 받지 않는다.**
- [제안] 환불계좌는 송금 직전에 받고 원문은 저장하지 않는다. 완료 시 가린 값만 남긴다. 다른 담당자에게 원문 인계가 필요하면 저장·열람 방식을 별도로 정한다([A-35 이체 완료 기록](api/reservation.md#a-35-이체-완료-기록--patch-apiadminrefundsid)). 전화번호·이메일은 검색해야 해서 암호화할지 [미확정].
- 고객 API는 예약자 휴대폰·이메일을 서버가 가려서 보낸다(reservation.md 1.3). 관리자 목록도 가리고 상세에서만 전체를 보인다(P2: 열람 기록). 예외로 발권·현지 전달용 명단 파일(A-25)은 여행자·예약자 휴대폰 원문을 담는다 — 파일은 서버에 남기지 않는다([api/product.md](api/product.md#a-25-명단-파일-받기--get-apiadmindeparturesidrosterfile)).

### 5.5 비회원 예약 조회
- 예약 신청이 끝났거나 비회원 조회에서 `reservation_no`와 `booker_phone`이 일치하면 토큰을 발급하고, 서버 메모리에 해시와 만료 시각을 보관한다(3.13). 회원을 연결한 예약은 신청 직후에만 발급하고 비회원 조회에서는 발급하지 않는 안이다([회원 명세](api/member.md) 3.5 [제안]).
- 조회 실패 횟수와 잠금은 서버 메모리에서 예약번호별로 관리한다(3.14).
- 예약번호는 순번이 아닌 짐작하기 어려운 형식이고, 고객 API는 예약의 `id`를 내보내지 않는다.
- 지난 비회원 예약을 회원에 잇는 방법은 [미확정]이다. 휴대폰·이메일이 같아도 자동으로 잇지 않는다.

### 5.6 결제상태
- 결제상태는 관리자가 고르지 않는다. 입금 기록을 넣거나 정정할 때, 관리자가 총액을 고칠 때(A-34), 환불을 기록·완료할 때 서버가 다시 계산해 바꾼다. 규칙은 [user-flow.md](user-flow.md) 4.2.

### 5.7 사이트 설정 키

| 키 | 값 | 고객 공개 | 번역 | API 칸(content.md) |
|---|---|---|---|---|
| `company_name` | 글 | ✓ | ✓ | `companyName` |
| `ceo_name` | 글 | ✓ | | `ceoName` |
| `business_no` | 글 | ✓ | | `businessNo` |
| `tourism_business_no` | 글 | ✓ | | `tourismBusinessNo` |
| `mail_order_business_no` | 글 | ✓ | | `mailOrderBusinessNo` |
| `guarantee_insurance` | 글 | ✓ | ✓ | `guaranteeInsurance` |
| `address` | 글 | ✓ | ✓ | `address` |
| `phone` | 글 | ✓ | | `phone` |
| `email` | 글 | ✓ | | `email` |
| `business_hours` | 글 | ✓ | ✓ | `businessHours` |
| `lunch_hours` | `HH:mm~HH:mm` | ✓ | | `lunchHours` |
| `logo_url` | URL | ✓ | | `logoUrl` |
| `bank_name` | 글 | ✓ | | `bankAccount.bankName` |
| `bank_account_no` | 글 | ✓ | | `bankAccount.accountNo` |
| `bank_account_holder` | 글 | ✓ | | `bankAccount.accountHolder` |
| `kakao_channel_url` | URL | ✓ | | `kakaoChannelUrl` |
| `company_intro_html` | HTML | ✓ | ✓ | `companyIntroHtml` |
| `lodging_menu_enabled` | `Y`일 때만 `true`, 미설정 시 `false` | ✓ | | `lodgingMenuEnabled` — 숙박 메뉴 노출 여부 |
| `pass_menu_enabled` | `Y`일 때만 `true`, 미설정 시 `false` | ✓ | | `passMenuEnabled` — 패스 메뉴 노출 여부 |
| `city_tour_url` | URL | ✓ | | `cityTourUrl` |
| `related_links` | JSON 목록 `[{"name","url"}]` | ✓ | ✓ (`name`) | `relatedLinks` |
| `sns_links` | JSON 목록 `[{"type","url"}]` | ✓ | | `snsLinks` |
| `domestic_full_payment_limit_amount` | 0~9,007,199,254,740,991원 정수, 기본 미설정 | | | `domesticFullPaymentLimitAmount` — 국내 상품 전액 결제 기준 금액(#94) |
| `version` | 설정을 저장할 때마다 1씩 증가, 행이 없으면 0 | | | `version` — A-49 동시 수정 확인 |
| `unpaid_release_days` | 0–30 정수, 미설정 시 `2` | | | `unpaidReleaseDays` — 첫 입금 기한(reservation.md 1.5). 0이면 한국 시간으로 신청 당일 23:59:59 |
| `infant_occupies_seat` | 참/거짓, 기본 `true` | | | `infantOccupiesSeat` — 5.2 [가정] |
| `min_pax_cancel_notice` | [미확정] | | | — 인원 미달 취소를 정하는 기한. 기본은 표준약관 기준 [가정]. 값의 모양(출발 N일 전, 국내 당일·숙박 구분)은 약관 문구를 받은 뒤 정한다 |

- 고객 공개에 ✓가 없는 키(운영 설정)는 `GET /api/site-settings`가 보내지 않는다.
- `company_name`은 저장 API에서 필수로 검사한다. 고객 조회 API(`GET /api/site-settings`)는 `companyName`을 필수 문자열로 반환한다.
- 은행 세 키가 모두 있을 때만 `bankAccount`를 보내고, 하나라도 비면 `null`이다.
- 머리글(C-50, #465)의 숙박·패스 메뉴 설정은 관리자 화면(A-49)에서 편집하지 않는다. 개발용 예시에는 두 키가 없어 고객 조회 API가 두 값 모두 `false`로 보낸다.
- 그 밖의 값이 비면 API는 `null`(목록은 `[]`)을 보낸다.
- 로컬 개발 DB에는 `04_content_values_sample.sql`로 약관 7종과 입금 계좌를 포함한 설정을 넣는다. [26_signup_terms_values_sample.sql](../db/26_signup_terms_values_sample.sql)로 가입용 판을 더하면 총 8종이다. 이미 가입용 판이 있으면 예시를 넣지 않는다.
- 시험은 `backend/src/test/resources/content/fixtures.sql`을 쓰고 가입용 판이 필요하면 같은 폴더의 `signup-terms.sql`도 쓴다.

### 5.8 시티투어
- 시티투어는 기존 시티투어 예약 사이트를 그대로 쓴다. 우리 사이트에는 머리글 메뉴(`city_tour_url`)만 두고 상품·예약 표에 넣지 않는다. 시티투어 사이트는 따로 운영한다.

## 6. 지우거나 미룬 것

| 무엇 | 결정 | 이유 |
|---|---|---|
| USER 한 표(고객+관리자) | MEMBER와 ADMIN_USER로 나눔 | 고객 로그인 취약점이 관리자 권한으로 번지지 않게(user-flow.md 1.1) |
| 예약상태·결제상태 한 칸 | 두 칸으로 나눔 | user-flow.md 4장 |
| 일정을 상품 칸에 합치기 | PRODUCT_ITINERARY로 나눔 | |
| 여권 칸(`passport_no`·`passport_expiry`)과 영문 이름(`name_en`) | 두지 않음 | 사이트에서 받지 않는다(screens.md C-10). 출발 명단에 영문 이름을 담아야 하면 관리자만 넣는 칸을 다시 검토한다 [미확정] |
| 여행자 `name_ko` | `name` 하나로 | |
| 여행자 `is_booker` | 두지 않음 | "예약자와 동일"은 입력을 돕는 화면 기능 |
| CATEGORY `slug` | 두지 않음 | 주소는 `id`를 쓴다 |
| 출발건 `departure_time` | `start_time`(시각 칸)으로 | 시작 시각(선택). 항공 시각은 `flight_info` 글 |
| 상품 유형 `CITY_TOUR` | 두지 않음 | 시티투어는 외부 연결(5.8) |
| 결제 수단 `VBANK`(가상계좌) | 두지 않음 | 은행 신청이 필요해 하지 않는다 [확정] |
| TERMS `is_required` | 코드(enum)에 둠 | 종류마다 정해진 성질(3.15) |
| ADMIN_MEMO | RESERVATION_MEMO로 | 메모는 예약에 여러 개 달리고 쓴 사람·시각이 필요 |
| 1:1 문의 표 | 두지 않음 | 카카오톡 채널 한 곳으로 받는다 |
| REGION/COUNTRY 기준 표 | 두지 않음 | 카테고리가 지역 필터를 겸한다 |
| ROLE/PERMISSION 표 | 두지 않음 | 역할이 셋 이하면 코드로 충분 |
| 좌석(SEAT) 표 | 두지 않음 | 패키지 여행은 좌석을 지정하지 않는다 |
