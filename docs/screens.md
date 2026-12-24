# 화면 목록

> - 기준: 설계 v0.2(2026-11-23). 팀 저장소로 옮겼다(2026-12-02).
> - **필수** 칸은 서비스 단계(MVP·P2·P3·보류)를 나타낸다. 이번 프로젝트의 우선순위는 해당 칸이나 기능 설명에 덧붙인다. [MVP 범위](mvp-scope.md) 0장의 「꼭 / 시간 되면 / 규칙부터」를 따른다. 「규칙부터」는 확인할 것으로 남기고 이번에는 만들지 않는다.
> - **관련 API**는 화면이 부르는 API의 주소다. 요청·응답 모양과 업무 규칙은 [api/](api/README.md)의 영역별 명세에 적고, 주소가 이 문서와 다르면 명세를 따른다. 아직 명세가 없는 화면은 주소 규칙([api/README.md](api/README.md) 3.1)으로 정한 주소다.
> - 데이터명은 [erd.md](erd.md) Entity 기준. 상태 코드는 [user-flow.md](user-flow.md) 4장 기준.
> - 접근권한: GUEST(비회원 포함 누구나) / MEMBER / ADMIN(MVP는 단일 권한, P2에서 SUPER·PRODUCT·RESERVATION 분리)

## 1. 고객 화면

### 1.1 탐색·상품

| ID | 화면명 | 주요 기능 | 권한 | 관련 API / 데이터 | 필수 |
|---|---|---|---|---|---|
| C-01 | 메인 | 노출 상품 묶음과 묶음별 전체 보기, 국내여행·해외여행 카테고리 바로가기, 출발 임박/출발확정 상품, 공지·FAQ 요약, 상담 연락처. 체험은 「국내여행 › 체험」에서 찾는다 | GUEST | `GET /api/main` · PRODUCT_COLLECTION, PRODUCT_COLLECTION_ITEM, TRAVEL_PRODUCT, TRAVEL_DEPARTURE, NOTICE (P2: BANNER) | MVP |
| C-02 | 상품 목록(카테고리) | 카테고리별·기획전 묶음별 목록(`categoryId`·`collectionId`), 필터(지역·상품 유형·출발 상태), 기존 주소의 여행 기간·출발월 조건 적용과 개별 해제, 정렬(추천·가격·출발일), 최저가 표시 | GUEST | `GET /api/products`([테마 검색 조건](ui/customer.md#c-02-상품-목록카테고리) 포함) · `GET /api/collections`(묶음 이름) · TRAVEL_PRODUCT, CATEGORY, PRODUCT_COLLECTION, PRODUCT_COLLECTION_ITEM, DEPARTURE_PRICE | MVP |
| C-03 | 검색 결과 | 키워드 검색(상품명·지역·상품코드) | GUEST | `GET /api/products?q=`([테마 조건과 함께 검색](ui/customer.md#c-03-검색-결과)) | MVP (C-02와 같은 화면 재사용) |
| C-04 | 상품 상세 | 요약(기간·출발지·예약금), 이미지, 탭(상품정보/일정/포함·불포함/유의사항/취소규정/후기), **출발일 달력**(일자별 가격 — 성수기·비수기 가격은 출발건마다 다른 가격으로 보인다), 출발건 리스트(항공·시작 시각·예약 인원·최소 출발 인원·상태 배지), 인원 선택(`remainingPax` 이하이면서 한 건 99명 이하), **예상 금액(총액·예약금)**, 예약하기. P2 지도(미팅 장소·일정 경로) [가정] — 규칙부터 | GUEST | `GET /api/products/{id}` · `GET /api/products/{id}/departures?month=` · TRAVEL_PRODUCT, PRODUCT_IMAGE, PRODUCT_ITINERARY, TRAVEL_DEPARTURE, DEPARTURE_PRICE (조건부 PRODUCT_OPTION) | MVP |
| C-05 | 기획전·이벤트 | 노출한 상품 묶음을 카드로 모아 보이고, 카드를 고르면 그 묶음의 상품 목록(C-02, `collectionId`)을 연다. 맨 위에는 대표 배너를 최대 3개 둔다. 이벤트 탭은 이벤트 표·API가 생길 때까지 모의 모드(`npm run dev:mock`)에서만 보인다 | GUEST | `GET /api/collections`(묶음) · `GET /api/main`(묶음의 첫 상품 사진·요약) · PRODUCT_COLLECTION, PRODUCT_COLLECTION_ITEM, TRAVEL_PRODUCT | MVP |
| C-06 | 이벤트 상세 | 이벤트 이름·사진·상태·참여 기간. 모의 모드의 예시만 연다. 실제 서버로 돌 때는 주소로 열어도 「페이지를 찾을 수 없습니다」를 보인다. 이벤트 데이터와 참여 방법은 [미확정] | GUEST | 이벤트 표·API는 이번에 만들지 않는다 | P2 [가정] — 이번에는 모의 모드 예시만 |

#### 홈페이지 개편 A안 [가정]

| 화면 | 변경 검토 내용 | 연동 기준 |
|---|---|---|
| C-01 | 스크롤에 따라 층마다 다르게 움직이는 랜드마크 배너, 여행 종류·도착지·날짜 검색, 상품 묶음, 국내여행·해외여행 상품 섹션, 공지·FAQ 요약, 빠른 메뉴. 체험은 국내여행 아래의 검색 조건과 상품 탭에서 찾고, 상품 상세(C-04)에서 날짜 단위로 예약한다. 국내·해외 섹션에서 「추천 여행」 탭과 카드의 「추천」 표시는 뺀다. 「곧 출발」 표시는 출발건을 기준으로 보여 준다 | 묶음은 `GET /api/main`의 `collections`를 사용하고, 묶음별 전체 보기는 `/products?collectionId={id}`로 연결한다. 국내·해외의 전체 보기는 선택한 `categoryId`를 전달한다. 체험 탭에서는 체험 하위 카테고리의 ID를 쓴다. 카테고리·상품 검색, 공지와 FAQ, 사이트 설정을 활용한다. |
| C-02·C-03 | 지역 미정 상태의 탐색과 검색어 유지, 지역 조건 재선택 | 상품 유형·출발일·귀환일은 `GET /api/products`의 `productType`·`date`·`returnDate`로 보낸다. 출발지·인원·좌석 조건은 계약 합의 후 연결한다 [미확정]. |
| C-04 | 월별 출발일과 그날 예약 가능한 성인 1인 최저가 비교 | 기존 출발건 API를 사용한다. 예약 정책·금액 산정은 기존 담당 영역의 계약을 따른다. |
| C-50 | 해외여행·국내여행·투어·티켓·기획전·이벤트, 통합 검색 모달 | 해외여행은 형태와 지역으로 찾고, 국내여행은 제주·내륙과 섬으로 찾는다. 체험은 국내여행과 투어·티켓에서 찾으며, 투어·티켓에는 설정된 외부 시티투어도 둔다. 기획전·이벤트는 바로 뒤에 두고, 노출한 상품 묶음이 있을 때만 보이며 C-05를 연다. |
| C-51 | 약관·안내 아래 사업자 정보, 다음 행에 상담과 입금 계좌 | 기존 사이트 설정을 사용한다. 인스타그램·블로그 버튼 제거는 [미확정]. 결정 전에는 C-51 5번에 따라 사이트 설정에 등록된 SNS를 표시한다. |

### 1.2 예약

| ID | 화면명 | 주요 기능 | 권한 | 관련 API / 데이터 | 필수 |
|---|---|---|---|---|---|
| C-10 | 예약 신청서 | 선택 출발건·인원·금액 확인 → 예약자 정보 → 여행자 정보(인원수만큼, "예약자와 동일" 체크로 첫 여행자 채우기) → 요청사항 → **예약자 휴대폰 본인인증**(비회원, PASS 앱·문자. 아이핀은 두지 않고, 예약 조회(C-12) 때는 인증하지 않는다. 인증 업체가 정해질 때까지 인증 자리와 가짜 구현만 둔다 [미확정: 업체·요청 칸·인증 API]) → **결제 방식 선택(전액 / 예약금 먼저 + 잔금 나중)** — 국내 상품은 예약 총액이 기준 금액 이하면(같아도) 전액만 보인다. 기준을 넘거나 해외 상품이면 신청서용 출발건의 `paymentPlans`대로 보인다(잔금 기한·예약금 규칙은 그대로). 1인실을 고르면 1인실 추가 요금(상품 옵션)을 총액에 더하고, 정액 예약금에는 넣지 않으며 비율 예약금은 옵션 포함 총액에 매긴다(요금 단위 1인·전체 일정, 수량 상한 성인+아동 수, C-04에서 `optionId`·`optionQty`로 전달). 할인 이벤트 중에는 할인된 1인 가격으로 계산한다 [가정] → **결제 수단 선택**(무통장입금 기본 · 출발건에서 허용할 때만 테스트 카드, 카드 선택 시 현금영수증 신청 해제·잠금) → **현금영수증 신청**(신청 여부만 받는다. 발급은 담당자가 사이트 밖에서 한다) → **약관 전체동의**(필수/선택 분리 — 신청 단추 바로 위). [가정] 체험 신청에만 면책·건강 안내 동의 칸을 두고 옆 링크로 C-42를 새 탭에서 연다. 여행자 항목: 이름·생년월일·성별·휴대폰 필수, 이메일 선택. 한 건에 성인·아동·유아를 합쳐 1–99명(성인 1명 이상)까지 신청한다. 좌석을 쓰지 않거나 무료인 유아도 한 명으로 센다. 출발건 정원 검사는 `remainingPax`가 `null`이면 생략하고 숫자이면 필요한 좌석 수와 비교한다. 회원·비회원으로 열었는지와 관계없이 제출 직전 로그인 상태를 다시 확인해(비회원→회원 포함) 변경을 확인하면 제출을 멈춘다. 회원으로 연 경우에만 `X-Member-Reservation: true` 머리글로 신청해 서버 인증 회원의 `member_id`에 연결한다(미인증·세션 만료·중지 시 `401` 거절, 자동 재신청 안 함). "여권 정보는 담당자가 따로 연락드립니다" 안내 | GUEST(비회원·로그인한 회원) | `GET /api/departures/{id}` · `GET /api/terms` · `POST /api/reservations` (`X-Member-Reservation: true` 선택) · RESERVATION, RESERVATION_TRAVELER, RESERVATION_OPTION, TERMS, TERMS_AGREEMENT | MVP · 회원 신청(P2)도 이번에 꼭 만든다 |
| C-11 | 예약 신청 완료 | 예약번호, 낼 금액(예약금 또는 전액)·기한, 입금 계좌 또는 카드 결제 안내(결제창 열기, 회원은 내 예약으로 이동), "담당자 확인 후 확정" 안내, 조회 방법(완료·만료 시 회원은 내 예약(C-23)·비회원은 예약 조회(C-12) 두 경로 함께 안내) | GUEST | `GET /api/reservations/{reservationNo}` (신청 응답의 조회 확인 `accessToken`으로, 회원·비회원 모두 30분 유효) · 비회원 카드 준비 `POST /api/reservations/{reservationNo}/card-payments` | MVP |
| C-12 | 비회원 예약 조회 | 예약번호 + 휴대폰번호 입력, 시도 횟수 제한. `member_id`가 비어 있는 비회원 예약만 조회하며 회원 예약은 없는 예약과 같은 실패(`404`)·시도 제한(`429`)으로 처리한다 | GUEST | `POST /api/reservations/lookup` | MVP |
| C-13 | 예약 상세 | 예약상태·결제상태, 출발건 정보, 금액·결제 수단·선택 옵션·입금내역 요약, 무통장입금 안내 또는 카드 결제 안내(결제창 열기), 여행자, 취소규정, 취소 요청 버튼(C-14 보류 중에는 숨긴다 [가정]). 토큰 만료 시 내 예약(C-23)·예약 조회(C-12) 두 경로를 함께 안내한다 | 신청 직후(C-11, 회원·비회원)·비회원 조회(C-12)는 조회 확인 토큰, 마이페이지(C-23)는 로그인한 회원의 본인 예약만 | 신청 직후·비회원 `GET /api/reservations/{reservationNo}` (`X-Reservation-Token`) · 회원 마이페이지 `GET /api/me/reservations/{reservationNo}` (회원 세션) · 카드 준비는 해당 상세 주소 뒤에 `/card-payments`를 붙여 POST, 승인은 그 뒤에 `/{orderId}/confirm`을 붙여 POST, 결과 조회는 `/{orderId}`를 붙여 GET(회원은 회원 세션 필수) · RESERVATION, PAYMENT(합계), RESERVATION_TRAVELER, RESERVATION_OPTION | MVP · 회원 본인 예약 조회(P2)도 이번에 꼭 만든다 |
| C-14 | 취소 요청 | 사유 입력, 수수료 규정 안내(참고), 요청 접수 → 접수시각 표시 | 본인 | `POST /api/reservations/{reservationNo}/cancel-request` · RESERVATION.cancel_requested_at, RESERVATION_STATUS_HISTORY | MVP [보류: 사이트에서 취소를 계속 받을지가 정해질 때까지 서버 API 구현을 미룬다. 주소로 직접 접속하면 「준비 중인 화면」을 보여 준다 [가정]. requirements.md 4.3] |

- 회원이 로그인한 채 신청한 예약(C-10)은 서버 인증 정보의 회원 번호(`member_id`)에 연결한다(과거 비회원 예약은 소급 연결하지 않는다). 화면은 신청서를 회원·비회원 어느 쪽으로 열었는지와 관계없이 열 때와 제출 직전에 `GET /api/me`로 로그인 상태를 확인한다. 두 번 모두 회원이면 `data.accountKey`를 숫자로 바꾸지 않고 문자열 그대로 비교해 이름이 같은 다른 계정도 구별한다(이름은 표시에만 쓴다). 회원과 비회원 사이에 바뀌거나 `accountKey`가 달라지면 제출을 멈추고, 처음 조회하거나 재확인할 때 회원 응답에 `accountKey`가 없거나 10진수 문자열 형식에 맞지 않으면(빈 값 포함) 비회원으로 처리하지 않고 멈춘다(재확인 실패도 마찬가지, 신청 요청 0건, 자동 재신청 안 함). `accountKey`는 신청 본문이나 머리글에 보내지 않으며, `X-Member-Reservation: true` 머리글은 회원으로 열었을 때만 보내 세션이 사라져도 비회원으로 저장되지 않게 한다(잘못된 값·중복 `400`, 회원 인증 없음·만료·중지 `401`). 예약이 저장되지 않는 것은 서버가 `401`로 거절했거나 화면이 변경·확인 실패를 확인해 제출을 멈춘 경우이며, 한계로 재확인 직후 계정이 바뀌면 요청 시점의 회원에게 연결될 수 있다. 신청 직후(C-11)에는 회원도 예외로 신청 응답의 30분 토큰(회원 세션과 별개)으로 `GET /api/reservations/{reservationNo}`를 연다. 비회원 조회(C-12)는 회원 예약을 제외하고 없는 예약과 같은 `404`·실패 횟수·`429` 제한을 적용한다. 마이페이지(C-23)에서 상세(C-13)를 열 때는 회원 세션으로 `GET /api/me/reservations/{reservationNo}`를 부른다([예약 명세](api/reservation.md#12-조회-확인accesstoken)·[회원 명세](api/member.md#35-내-예약-c-10c-23c-13)). 완료(C-11)와 토큰 만료 화면에서는 회원은 내 예약(C-23), 비회원은 예약 조회(C-12) 두 경로를 함께 안내한다.
- 결제 수단: MVP는 무통장입금. 카드·실시간 계좌이체·간편결제는 결제대행(PG)을 붙이는 P2 [가정]. 가상계좌는 하지 않는다. 결제대행 가운데 이번에 만드는 것은 카드결제 테스트 연동(#506)이다. 실제 돈은 오가지 않는다. [예약 명세 1.7.1](api/reservation.md#171-켜는-조건과-시험용-키)의 조건을 모두 갖출 때까지 카드 신청을 꺼 두고, 그동안 신청서에는 무통장입금만 보인다. 카드 예약은 C-11·C-13의 계좌 안내와 A-35의 이체 완료 기록 대신 카드 결제 안내와 테스트 카드 취소를 쓴다([UI설계서 고객](ui/customer.md#카드-결제-c-11c-13)·[관리자](ui/admin.md#a-35-취소환불-처리)).
- 여권정보는 사이트에서 받지 않는다. 확정 뒤 담당자가 따로 받는다.
- 1인실은 꼭 만든다. 상품 상세(C-04)에서 고르고 신청서(C-10)에서 추가 요금을 계산한다. 고객·관리자 예약 상세(C-13·A-31)에 선택한 옵션을 표시한다.

### 1.3 회원 (P2)

[회원 명세](api/member.md#31-가입과-로그인-방식)에 따라 로그인(`/login`)과 회원가입(`/signup`)에서 이메일·비밀번호와 소셜 로그인 중 하나를 고른다. 연락처가 같아도 계정과 예약 내역은 따로 관리한다. ‘통합 계정’이라는 표현은 쓰지 않는다. 마이페이지에서 내 예약을 확인하려면 신청할 때 쓴 계정으로 로그인한다. 이번 범위에서는 비회원으로 신청한 예약을 나중에 가입하거나 로그인해도 [내 예약](api/member.md#35-내-예약-c-10c-23c-13)에 연결하지 않는다.

- **가입** — `/signup`을 열면 바로 이메일과 비밀번호를 입력한다. 소셜 가입은 처음 로그인한 뒤 `/signup/social`에서 이어간다. 같은 양식에서 이름과 휴대폰을 받고 [가입 약관](api/member.md#33-회원-가입-c-20--post-apimembers)에 동의한다. 자체 가입을 마치면 `/login`으로 돌아가고 소셜 가입을 마치면 같은 제공자로 다시 로그인한다.
- **로그인** — `/login`에서 이메일과 비밀번호를 입력하거나 소셜 제공자를 고른다. 로그인 뒤 `/login/complete`에서 내 정보로 로그인을 확인하고 홈(`/`)으로 이동한다. 확인하지 못하면 안내와 ‘다시 로그인’을 보여 준다. 로그인한 채 `/login`을 열어도 홈으로 이동한다. 마이페이지와 로그아웃은 머리글(C-50)의 ‘{이름} 님’ 메뉴에 있다.
- **휴대폰 본인인증** — 두 방식 모두 가입할 때 한 번 거친다. 회원이 예약할 때는 반복하지 않는다([요구사항](requirements.md) 4.3). 로그인 화면에서 ‘비밀번호 찾기’를 고르면 자체 계정의 이메일을 입력하고 가입 때와 같은 방식으로 새로 인증한 뒤 새 비밀번호를 정한다. 번호를 바꾸면 다시 인증한다. 이메일 확인 단계는 없다.
- **시험용 인증** — 가입과 비밀번호 찾기의 휴대폰 본인인증은 번호 소유를 확인하지 않는 시험용이다. ‘시험용 인증’이라는 표시와 가짜 정보만 입력하라는 안내는 시험 환경에서만 여는 비밀번호 찾기 화면에 둔다. 자체 가입에서는 중복 안내로 이메일 등록 여부가 드러난다. 중복이면 기존 회원 정보를 보여 주지 않고 다른 이메일 입력이나 자체 로그인을 안내한다.
- **비밀번호 찾기** — 가짜 계정만 쓰는 시험 환경에서만 [재설정](api/member.md#36-자체-가입로그인과-비밀번호-찾기)을 제공한다. 재설정 시도 한도를 넘겨도 같은 안내를 보여 주고 로그인은 막지 않는다.
- **화면 설정** — 로그인 화면에서 ‘비밀번호 찾기’를 누르면 `/login/password-reset`으로 이동한다. 체험 화면도 `VITE_TEST_PASSWORD_RESET_ENABLED=true`로 실행하거나 빌드해야 링크와 양식이 보인다. 기본은 숨김이다. 서버의 허용 여부는 별도로 검사한다. 서버가 거절하면 “지금은 쓸 수 없습니다.”라고 안내한다.

| ID | 화면명 | 주요 기능 | 권한 | 관련 API / 데이터 | 필수 |
|---|---|---|---|---|---|
| C-20 | 회원가입 | 이름·휴대폰 시험 인증·가입 약관 동의, 가입 방식별 중복 확인 | GUEST | `GET /api/terms` · 자체 `POST /api/members/local` · 소셜 `GET /api/members/signup-pending` → `POST /api/members` | P2 — 꼭 |
| C-21 | 로그인 / 로그아웃 | 이메일·비밀번호 또는 소셜 로그인(C-25), 로그아웃 | GUEST(로그인) · MEMBER·가입 대기(로그아웃) | `POST /api/auth/login` · `GET /api/me` · `POST /api/members/logout` | P2 — 꼭 |
| C-22 | 비밀번호 찾기·재설정 | 시험 환경에서만 자체 계정의 휴대폰 시험 인증 후 재설정, 기존 세션 종료, 다시 로그인 | GUEST | `POST /api/auth/password-reset` | P2 — 꼭 |
| C-23 | 마이페이지·예약내역 | 로그인한 채 신청한 내 예약 건수·목록, 상세(C-13 재사용) | MEMBER | `GET /api/me/reservations` · `GET /api/me/reservations/{reservationNo}` | P2 — 꼭 |
| C-24 | 회원정보 수정·탈퇴 | | MEMBER | `PUT /api/me` | P2 — 이번 범위 밖 |
| C-25 | 소셜 로그인 | 카카오/네이버/구글 | GUEST | `GET /oauth2/authorization/{provider}` → `GET /login/oauth2/code/{provider}` | P2 — 꼭 |
| C-26 | 찜 목록 | | MEMBER | WISHLIST | P3 |
| C-27 | 포인트 | 적립·사용 내역, 남은 포인트. 적립·사용 방법·기한 [미확정] | MEMBER | `GET /api/me/points` · POINT_HISTORY | P2 — 규칙부터 |

### 1.4 고객센터·회사 정보

| ID | 화면명 | 주요 기능 | 권한 | 관련 API / 데이터 | 필수 |
|---|---|---|---|---|---|
| C-30 | 공지사항 목록/상세 | 상단고정 | GUEST | `GET /api/notices` · `GET /api/notices/{id}` · NOTICE | MVP |
| C-31 | FAQ | 분류별 아코디언 | GUEST | `GET /api/faqs` · FAQ | MVP |
| C-32 | 1:1 상담 (카카오톡 채널) | 사이트에 문의 게시판을 두지 않고 카카오톡 채널 상담으로 연결한다. 전화·상담 시간을 안내한다. 점심시간은 관리자(A-49)에서 입력만 하고 아직 표시하지 않는다 | GUEST | `GET /api/site-settings` · SITE_SETTING | MVP [가정: 채널을 연 뒤] |
| C-33 | 여행후기 목록/작성 | 여행완료 예약자만 작성 | GUEST 조회 / MEMBER 작성 | REVIEW | P2 — 시간 되면 |
| C-34 | 단체 견적 문의 | 인원·일정·예산 입력 | GUEST | INQUIRY(type=QUOTE) | P2 — 시간 되면 |
| C-40 | 회사 소개·연혁 | 관리자가 입력한 회사 소개 글과 연도·월별 연혁을 디자인된 한 화면으로 (A-51) | GUEST | `GET /api/site-settings` · `GET /api/company-histories` · SITE_SETTING, COMPANY_HISTORY | MVP |
| C-41 | 약관·방침 | 이용약관 / 국외여행 표준약관 / 국내여행 표준약관 / 소비자분쟁해결기준 / 개인정보처리방침. 이용약관·국내외 여행약관은 표준약관 문구를 그대로 싣고 판을 표시한다. 다국어 화면에서도 약관은 한국어 원문을 보여 준다. 지금 들어 있는 약관 본문은 예시 글이다 | GUEST | `GET /api/terms` · TERMS | MVP |
| C-42 | 체험 면책·건강 안내 | `/activity-notice` — C-10에서 새 탭으로 연다. 모든 체험에 같은 면책·건강 안내문을 보여 주고 설문은 받지 않는다 | GUEST | 화면에 적은 안내문 | MVP |

### 1.5 공통

| ID | 화면명 | 주요 기능 | 권한 | 관련 API / 데이터 | 필수 |
|---|---|---|---|---|---|
| C-50 | 머리글·메뉴 | 로고, 해외여행·국내여행·투어·티켓·기획전·이벤트, 통합 검색, 예약 조회. 체험은 국내여행과 투어·티켓에서 찾는다. 투어·티켓 안의 시티투어는 기존 예약 사이트로 연결한다. 기획전·이벤트는 노출한 상품 묶음이 있을 때만 보이고 C-05를 연다. P2 로그인·마이페이지 메뉴는 꼭 만든다. P2 언어 선택(영·중·일) [가정] — 규칙부터 | GUEST | `GET /api/me` · `GET /api/categories` · `GET /api/collections` · `GET /api/site-settings` · `GET /api/products`(통합 검색, 해외·국내 메뉴의 추천 상품) · `GET /api/notices` · `GET /api/faqs` · CATEGORY, PRODUCT_COLLECTION, SITE_SETTING, TRAVEL_PRODUCT, NOTICE, FAQ | MVP |
| C-51 | 바닥글 | 상호·대표·사업자번호·관광사업자 등록번호·보증보험·통신판매업·연락처·입금계좌, 패밀리 사이트·관련 링크(시티투어, 지역 관광 정보 등), SNS 링크, 약관 링크. 점심시간은 관리자(A-49)에서 입력만 하고 아직 표시하지 않는다 | GUEST | `GET /api/site-settings` · SITE_SETTING | MVP |

- 시티투어는 기존 시스템(감면 확인 연동 포함)을 그대로 쓰고, 우리 사이트에는 메뉴만 둔다. 시티투어 사이트는 따로 운영한다.
- 다국어(영·중·일)는 규칙부터 확인한다. 적용 대상은 고객 화면 전체다. 저장 방식은 번역 표다([erd.md](erd.md) 4장).

## 2. 관리자 화면

> 관리자 API 주소는 `/api/admin/{자원}`이다 → [api/README.md](api/README.md) 3.1
>
> **「사이트에서 보기」 링크**: 고객 화면에 보이는 내용을 고치는 관리자 수정 화면에는 고객 화면의 그 페이지를 새 탭으로 여는 링크를 둔다. 관리자가 고친 결과를 바로 보게 하려는 것이다. 관리자 화면(`/admin`)과 고객 화면이 한 앱이라 같은 앱 안의 주소로 연결한다.
>
> | 관리자 수정 화면 | 여는 고객 화면 |
> |---|---|
> | A-11–A-14 상품 등록/수정 | C-04 그 상품의 상세 |
> | A-40 공지사항 관리 | C-30 그 공지의 상세 |
> | A-41 FAQ 관리 | C-31 FAQ |
> | A-42 약관 관리 | C-41 그 약관 |
> | A-49 사이트 설정 | C-01 메인(머리글·바닥글이 보인다) |
> | A-51 회사 소개·연혁 관리 | C-40 회사 소개·연혁 |
>
> 뒤로 미룬 것 [미확정]: 저장하기 전 미리보기(상품 상세·회사 소개의 긴 글), 고객 화면에서 관리자에게만 보이는 고치기 단추(고객 화면이 관리자 로그인을 알아보는 방법을 정한 뒤).

### 2.1 공통·대시보드

| ID | 화면명 | 주요 기능 | 권한 | 관련 API / 데이터 | 필수 |
|---|---|---|---|---|---|
| A-01 | 관리자 로그인 | ID/PW, 실패 잠금, 첫 로그인 때 비밀번호 바꾸기 (P2: IP제한·2FA) | - | `POST /api/admin/login` · `POST /api/admin/logout` · `GET /api/admin/me` · `PUT /api/admin/me/password` · ADMIN_USER | MVP |
| A-02 | 대시보드 | 미처리 신청(경과시간), 오늘 신청, 입금기한 경과, 잔금기한 임박, 취소요청, 환불대기, 출발 30일 내 출발건 모객현황(예약/최소/최대) | ADMIN | `GET /api/admin/dashboard` · RESERVATION, TRAVEL_DEPARTURE, REFUND | MVP |

### 2.2 상품관리

| ID | 화면명 | 주요 기능 | 권한 | 관련 API / 데이터 | 필수 |
|---|---|---|---|---|---|
| A-10 | 상품 목록 | 검색(명·코드·카테고리·상태), 판매상태 변경, 노출순서, 복사 | ADMIN(P2: PRODUCT) | `GET /api/admin/products` · `PATCH /api/admin/products/{id}/status` [제안] · TRAVEL_PRODUCT | MVP — 복사는 시간 되면 |
| A-11 | 상품 등록/수정 — 기본정보 | 코드, 명, 카테고리, 유형, 지역, 박/일, 기본 인원, **예약금(정액·비율 중 선택 + 값)** [가정], **잔금기한(출발 N일 전)** [가정], 판매상태, 노출여부. **임시저장**(등록 화면에서 — 비운 칸이 있어도 따로 보관했다가 불러와 등록, #155). 「사이트에서 보기」(C-04) | ADMIN | `POST /api/admin/products` · `GET /api/admin/products/{id}` · `PUT /api/admin/products/{id}` · `PATCH /api/admin/products/{id}/status` [제안] · `/api/admin/product-drafts`(임시저장) · TRAVEL_PRODUCT, PRODUCT_DRAFT | MVP |
| A-12 | 상품 등록/수정 — 상세내용 | 리치텍스트: 소개·핵심포인트·포함/불포함·유의사항·취소규정. 「사이트에서 보기」(C-04) | ADMIN | `GET /api/admin/products/{id}` · `PUT /api/admin/products/{id}/detail` · TRAVEL_PRODUCT | MVP |
| A-13 | 상품 등록/수정 — 이미지 | 대표/상세 업로드, 순서 변경. 「사이트에서 보기」(C-04) | ADMIN | [제안] `GET`·`POST`·`PUT /api/admin/products/{id}/images`, `DELETE /api/admin/products/{id}/images/{imageId}` · PRODUCT_IMAGE | MVP |
| A-14 | 상품 등록/수정 — 일정 | 일차 추가/삭제/순서, 숙소·식사. 「사이트에서 보기」(C-04) | ADMIN | `GET·PUT /api/admin/products/{id}/itineraries` · PRODUCT_ITINERARY | MVP |
| A-15 | 상품 옵션 | 1인실 추가요금·고객 화면 노출 설정 | ADMIN | `GET`·`PUT /api/admin/products/{id}/single-room-option` · PRODUCT_OPTION | MVP (1인실). 나머지 상품 옵션은 [조건부] |
| A-16 | 카테고리 관리 | 2단계, 순서·노출. 국내여행 아래는 지역(화성·제주·서울·강원도·남부)과 체험 — requirements.md 4.3 | ADMIN | `/api/admin/categories` · CATEGORY | MVP — 묶음 관리는 시간 되면 |

- A-11~A-15는 한 화면의 탭으로 구성.
- 상품 복사: 시즌마다 비슷한 상품을 다시 등록하는 일을 줄인다.
- A-10의 복사와 A-16 안의 상품 묶음 관리(#154)는 시간 되면 만든다. 메인(C-01)과 기획전·이벤트 화면(C-05)은 개발용 예시 데이터로 넣은 묶음을 보여 준다([mvp-scope.md](mvp-scope.md) 0장).

### 2.3 출발일관리

| ID | 화면명 | 주요 기능 | 권한 | 관련 API / 데이터 | 필수 |
|---|---|---|---|---|---|
| A-20 | 출발일 목록 | 상품별/월별 조회, 리스트 보기, 상태·예약/최소/최대 인원, 상태 변경. **마감**: 정원이 차거나 마감일시가 지나면 자동 마감, 관리자가 더 일찍 닫거나 다시 열 수 있다 | ADMIN | `GET /api/admin/departures?productId=&month=` · TRAVEL_DEPARTURE | MVP |
| A-21 | 출발일 등록/수정 | 출발·귀국일, 시작 시각(선택) [가정], 항공·출발지, 최소/최대(최대는 비울 수 있다), 연령별 가격(성인·아동·유아), 마감일시(비우면 출발 3일 전 23:59:59), 상태(등록은 언제나 준비중, 수정 때 보이기만) | ADMIN | `POST /api/admin/departures` · `PUT /api/admin/departures/{id}` · TRAVEL_DEPARTURE, DEPARTURE_PRICE | MVP |
| A-22 | 출발일 일괄 등록 | 기간 + 요일 선택 → 여러 출발건 생성, 공통 가격 적용 후 개별 수정. 성수기·비수기는 기간을 나눠 각각 등록한다 | ADMIN | `POST /api/admin/departures/bulk` | MVP (없으면 매일출발 상품 등록 불가) |
| A-23 | 출발건 상세·명단 | 소속 예약 목록, 여행자 명단, 입금 현황 합계, 출발확정/마감/행사취소 버튼, 명단 인쇄, 명단 받기(A-25) | ADMIN | `GET /api/admin/departures/{id}` · `GET /api/admin/departures/{id}/roster` · `GET /api/admin/departures/{id}/reservations` · RESERVATION, RESERVATION_TRAVELER, PAYMENT | MVP |
| A-24 | 행사취소 일괄처리 | 사유 선택(인원미달·여행사사정) → 소속 예약 일괄 취소, 환불 건 생성 | ADMIN | `POST /api/admin/departures/{id}/cancel` · RESERVATION, REFUND, RESERVATION_STATUS_HISTORY | MVP |
| A-25 | 명단 파일 받기 | A-23의 「명단 받기」 단추. 엑셀(xlsx)·CSV 중 골라 여행자 명단(일행 번호·예약자·휴대폰·요청사항·빈 객실 칸·1인실 수량, 예약번호는 넣지 않음)을 받는다. xlsx에는 출발 정보와 일차별 숙소 시트를 더한다 | ADMIN | `GET /api/admin/departures/{id}/roster/file?format=` · TRAVEL_PRODUCT, TRAVEL_DEPARTURE, PRODUCT_ITINERARY, RESERVATION, RESERVATION_TRAVELER, PRODUCT_OPTION, RESERVATION_OPTION | MVP |

### 2.4 예약관리

| ID | 화면명 | 주요 기능 | 권한 | 관련 API / 데이터 | 필수 |
|---|---|---|---|---|---|
| A-30 | 예약 목록 | 검색(예약번호·예약자명·전화), 필터(예약상태·결제상태·상품·출발일·신청일·채널), 연락처 마스킹 | ADMIN(P2: RESERVATION) | `GET /api/admin/reservations` · RESERVATION | MVP |
| A-31 | 예약 상세 | 예약·결제 상태, 결제 수단, 카드 주문 확인(다시 조회·맞지 않는 승인 취소·거래 없음으로 끝내기), 승인 확인 중·확인 필요 시 거절·취소 제한, 출발건, 금액, 여행자 정보, 상태 변경(확정/거절/취소/여행완료, 사유 필수. 여행완료 되돌리기는 그날만), 상태 이력, 메모, 현금영수증 신청 여부. 1인실을 고른 예약은 신청 시점의 옵션 이름·수량·1인 단가·합계를 금액에 표시한다. 상세 응답은 A-34의 정원 초과 안내를 위해 출발건 최대 인원과 현재 확보한 좌석 수(`reservedPax`, 대리 등록 포함)를 제공한다. **입금 전에도 확정할 수 있다**(단체 등 예외) — 미입금 확정은 확인 창을 띄운다 | ADMIN | `GET /api/admin/reservations/{id}` · `PATCH /api/admin/reservations/{id}/status` · `POST /api/admin/reservations/{id}/card-payments/{orderId}/reconcile` · CARD_PAYMENT_ATTEMPT, RESERVATION, RESERVATION_TRAVELER, RESERVATION_OPTION, RESERVATION_STATUS_HISTORY, RESERVATION_MEMO | MVP |
| A-32 | 입금 등록 | 유형(예약금/잔금/전액), 금액, 입금자명, 입금일시 → 결제상태 자동 갱신, 정정(void) | ADMIN | `POST /api/admin/reservations/{id}/payments` · 정정 `PATCH /api/admin/reservations/{id}/payments/{paymentId}/void` · PAYMENT | MVP (A-31 내 패널) |
| A-33 | 예약 대리 등록 | 전화·메일·카카오톡·네이버로 들어온 예약을 관리자가 입력, 예약 경로 선택. 담당자는 최대 인원을 넘겨 등록할 수 있고, 행사취소 출발건은 등록을 막는다. 최대 인원이 있고 등록 뒤 총 좌석이 정원을 넘으면 확인 후 저장한다. 최대 인원이 없으면 확인창을 띄우지 않는다. 네이버 예약과 자리를 맞추는 방법 [미확정] | ADMIN | `POST /api/admin/reservations` | MVP — 시간 되면 |
| A-34 | 예약 정보 수정 | 인원·여행자·금액 조정(사유 필수). A-31 상세에서 받은 유아 좌석 포함 여부(`infantOccupiesSeat`)를 수정 전후 좌석 계산에 똑같이 적용한다. 담당자가 인원을 늘릴 때 최대 인원을 넘길 수 있고, 행사취소 출발건의 좌석 추가는 막는다. 최대 인원이 있고 점유 좌석이 늘어 총 좌석이 정원을 넘으면 확인 후 저장한다. 최대 인원이 없거나 점유 좌석이 늘지 않으면 확인창을 띄우지 않는다 | ADMIN | `PUT /api/admin/reservations/{id}` | MVP — 금액 수정만 시간 되면 |
| A-35 | 취소·환불 처리 | 환불 대기·완료 목록, 송금 직전 계좌 확인과 이체 완료 기록. 받은 돈이 있는 예약을 거절·취소할 때는 A-31에서 환불 등록 양식을 연다. 직접 취소는 수수료 입력 후 환불액 확인(거절·여행사 사정 취소는 수수료 0원). 행사취소는 전액 환불 대기 건을 처리한다. 카드 환불은 이체 대신 건별 상태 확인과 테스트 카드 취소 | ADMIN | `GET /api/admin/refunds` · `POST /api/admin/reservations/{id}/refunds` · `PATCH /api/admin/refunds/{id}` · `POST /api/admin/refunds/{id}/card-cancellations` · REFUND | MVP — 환불 대기·환불 완료(행사취소·관리자가 직접 한 취소·입금 뒤 예약불가로 생긴 환불). 취소요청 목록은 [보류: 사이트에서 취소를 계속 받을지가 정해질 때까지 C-14와 함께 만들지 않는다. requirements.md 4.3] |
| A-36 | 대기예약 관리 | | ADMIN | WAITLIST | P2 — 시간 되면 |

- 대리 등록(A-33)·금액 수정(A-34)·메모 쓰기(A-31)는 시간 되면 만든다. 인원·여행자 수정은 이번 범위에서 제외한다. 대리 등록이 없을 때는 고객 온라인 신청으로만 예약을 받는다([MVP 범위](mvp-scope.md) 0장).

### 2.5 게시판·설정·기타

| ID | 화면명 | 주요 기능 | 권한 | 관련 API / 데이터 | 필수 |
|---|---|---|---|---|---|
| A-40 | 공지사항 관리 | 「사이트에서 보기」(C-30) | ADMIN | `/api/admin/notices` · NOTICE | MVP |
| A-41 | FAQ 관리 | 분류별 질문 목록, 끌어서 순서(전체 하나 — 분류 순서는 분류의 첫 질문 자리), 메인에 보이는 다섯 개 표시, 쓰기·수정·삭제는 오른쪽 서랍, 분류는 글(기존 분류 고르기·새로 적기), 노출. 「사이트에서 보기」(C-31) | ADMIN | `/api/admin/faqs` · FAQ | MVP |
| A-42 | 약관 관리 | 버전 등록, 시행일. 「사이트에서 보기」(C-41) | ADMIN(SUPER) | `/api/admin/terms` · TERMS | MVP (최소: 코드/설정으로 관리해도 됨) — 시간 되면 |
| A-43 | 문의 관리 | 답변, 상태 | ADMIN | INQUIRY | 보류 (문의는 카카오톡 채널로 받는다, C-32) |
| A-44 | 후기 관리 | 노출/숨김 | ADMIN | REVIEW | P2 — 시간 되면 |
| A-45 | 메인 배너 관리 | | ADMIN | BANNER | P2 — 시간 되면 |
| A-46 | 회원 관리 | 조회·상태 변경 | ADMIN | MEMBER | P2 — 이번 범위 밖 |
| A-47 | 관리자 계정 관리 | 추가·비활성화·비밀번호 초기화 | SUPER | `/api/admin/admin-users` · ADMIN_USER | MVP (최소 기능) |
| A-48 | 권한 관리 | 역할별 메뉴 접근 | SUPER | ADMIN_USER.role | P2 — 시간 되면 |
| A-49 | 사이트 설정 | 로고, 사업자 정보(상호·대표·사업자번호·관광사업자 등록번호·보증보험·통신판매업), 입금계좌, 상담 연락처·상담 시간·점심시간(별도 입력), 카카오톡 채널 주소, 관련 링크(패밀리 사이트·SNS), 국내 상품 전액 결제 기준 금액, 첫 입금 기한 설정(기본 2일은 신청 뒤 48시간, 자동 취소는 서버 설정으로 따로 켜며 마감 뒤 첫 평일 18시부터), 유아 좌석 포함 여부 조회 [가정]. 인원 미달 취소 결정 기한은 형식 [미확정]으로 편집에서 제외. 「사이트에서 보기」(C-01) | SUPER | `/api/admin/site-settings` · SITE_SETTING (키-값) | MVP |
| A-50 | 매출·예약 통계 | | ADMIN | | P3 |
| A-51 | 회사 소개·연혁 관리 | 회사 소개 글(리치텍스트), 연혁(연·월·내용) 추가·수정·순서. 게시판처럼 입력하면 C-40에 한 화면으로 보인다. 「사이트에서 보기」(C-40) | ADMIN | `/api/admin/company-histories` · 소개 글은 `/api/admin/site-settings` · SITE_SETTING, COMPANY_HISTORY | MVP — 시간 되면 |

- A-49용 SITE_SETTING(키-값 설정 표)과 키 목록은 erd.md 3.20·5.7, A-51의 연혁 표 COMPANY_HISTORY는 erd.md 3.19에 있다.

## 3. 화면 수 요약

| 구분 | MVP | 조건부 | P2 | P3 | 보류 | 합계 |
|---|---|---|---|---|---|---|
| 고객 | 18 | 0 | 10 | 1 | 0 | 29 |
| 관리자 | 26 | 1 | 5 | 1 | 1 | 34 |

- 화면 ID마다 서비스 단계로 한 번씩 센다. 고객 MVP 18개에는 머리글·바닥글과 취소 요청(C-14, 보류 중)이 들어간다. 관리자 상품 옵션(A-15)은 조건부로 한 번 세고, 그중 1인실은 MVP로 꼭 만든다.
- 이번에 꼭 만드는 P2 화면은 고객 가입·로그인·비밀번호 찾기(시험 환경 전용)·내 예약·소셜 로그인(C-20·C-21·C-22·C-23·C-25)이다.
- 관리자 MVP 26개 중 출발건 명단 파일 받기(A-25, 엑셀·CSV)를 포함해 22개는 꼭 만든다. 나머지 4개(A-33·A-34·A-42·A-51)는 시간이 되면 만든다.
- A-34는 금액 수정만 다루고 인원·여행자 수정은 이번에 만들지 않는다. 상품 복사(A-10), 상품 묶음 관리(A-16), 메모 쓰기(A-31)도 시간이 되면 해당 화면에 더한다.
