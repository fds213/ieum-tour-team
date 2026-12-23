# 예약 API 명세 (예약·결제 영역)

> 공통 규칙(주소·칸 이름·날짜·금액·오류)은 [README.md](README.md)를 따른다. 화면 ID: [screens.md](../screens.md) · 상태 코드: [user-flow.md](../user-flow.md) 4장 · 표: [erd.md](../erd.md) 3.7–3.11, 5.1–5.2, 5.5

| API | 화면 | 상태 |
|---|---|---|
| [`GET /api/departures/{id}`](#c-10-신청서용-출발건--get-apideparturesid) | C-10 | 서버 |
| [`POST /api/reservations`](#c-10-예약-신청--post-apireservations) | C-10, C-11 | 서버·화면(한 건당 99명 상한 반영) |
| [`POST /api/reservations/lookup`](#c-12-비회원-예약-조회-확인--post-apireservationslookup) | C-12 | 서버 |
| [`GET /api/reservations/{reservationNo}`](#c-11-c-13-예약-상세--get-apireservationsreservationno) | C-11, C-13, C-14 | 서버 |
| [`POST /api/reservations/{reservationNo}/card-payments`](#c-11-c-13-카드-결제-준비--post-card-payments) · 회원 `POST /api/me/reservations/{reservationNo}/card-payments` | C-11, C-13 | 서버 |
| [`POST …/card-payments/{orderId}/confirm`](#c-13-카드-결제-승인--post-card-paymentsorderidconfirm) | C-13 | 서버 |
| [`GET …/card-payments/{orderId}`](#c-13-카드-결제-결과--get-card-paymentsorderid) | C-13 | 서버 |
| [`POST /api/reservations/{reservationNo}/cancel-request`](#c-14-취소-요청--post-apireservationsreservationnocancel-request) | C-14 | 명세 [보류] |
| [`GET /api/admin/reservations`](#a-30-예약-목록--get-apiadminreservations) | A-30 | 서버 |
| [`GET /api/admin/reservations/{id}`](#a-31-관리자-예약-상세--get-apiadminreservationsid) | A-31 | 서버 |
| [`PATCH /api/admin/reservations/{id}/status`](#a-31-예약-상태-변경--patch-apiadminreservationsidstatus) | A-31 | 서버(예약 확정·직접 거절·취소·여행완료·당일 되돌리기) |
| [`POST /api/admin/reservations/{id}/payments`](#a-32-입금-등록--post-apiadminreservationsidpayments) | A-32 | 서버 |
| [`PATCH /api/admin/reservations/{id}/payments/{paymentId}/void`](#a-32-입금-정정--patch-apiadminreservationsidpaymentspaymentidvoid) | A-32 | 서버 |
| [`POST /api/admin/reservations/{id}/card-payments/{orderId}/reconcile`](#a-31-카드-결제-재조회--post-apiadminreservationsidcard-paymentsorderidreconcile) | A-31 | 서버 |
| [`GET /api/admin/refunds`](#a-35-환불-목록--get-apiadminrefunds) | A-35 | 서버 |
| [`POST /api/admin/reservations/{id}/refunds`](#a-35-직접-취소거절과-환불-등록--post-apiadminreservationsidrefunds) | A-35 | 서버 |
| [`PATCH /api/admin/refunds/{id}`](#a-35-이체-완료-기록--patch-apiadminrefundsid) | A-35 | 서버 |
| [`POST /api/admin/refunds/{id}/card-cancellations`](#a-35-테스트-카드-취소--post-apiadminrefundsidcard-cancellations) | A-35 | 서버 |

카드결제 테스트 연동([#506](https://github.com/fds213/ieum-tour-team/issues/506))의 공통 규칙은 1.7에 모았다. 신청서의 결제 수단 목록과 신청할 때의 저장·입력 오류(C-10), 예약 상세의 `paymentMethod`·`cardPayment`(C-11·C-13), 관리자 상세의 `paymentMethod`·`cardPayments`(A-31)와 기존 카드 예약의 주문 준비(C-11·C-13), 승인과 결과 조회(C-13), 서버의 자동 조회(1.7.6), 테스트 카드 취소(A-35)까지 서버에 구현했다. 새 카드 신청은 서버에서 막는다(1.7.1). 담당자가 요청하는 재조회(A-31)와 환불 등록 전의 부분취소 가능 여부 조회(A-35)는 따로 만들고, 구현 상태는 위 표와 해당 절에 적는다. 실제 돈은 오가지 않는다.

약관 목록(`GET /api/terms`)은 신청서의 약관 동의에 쓰며 [content.md](content.md)에 있다. 회원의 내 예약 목록·상세(`GET /api/me/reservations`, `GET /api/me/reservations/{reservationNo}`)는 [member.md](member.md#35-내-예약-c-10c-23c-13) 3.5에, 관리자 API는 3장에 적는다. 로그인한 회원의 예약 연결(C-10)과 비회원 조회(C-12)의 회원 예약 제외는 #495부터 적용한다.

## 1. 이 영역의 공통 규칙

### 1.1 예약번호

- 형식: `IE-YYMMDD-XXXXXX` — 신청한 날(한국 날짜)과 6자리 무작위 글자. 글자는 헷갈리는 `0·O·1·I`를 뺀 영문 대문자·숫자. 예: `IE-261124-K7M3Q9`. [가정: 서버를 만들 때 확정]
- 순번(`id`)은 고객 API에 내보내지 않는다. 남의 예약 번호를 짐작하게 한다(README 3.1).
- 받는 쪽은 앞뒤 빈칸을 지우고 대문자로 바꿔 비교한다. 영문·숫자·`-`만 받는다.

### 1.2 조회 확인(`accessToken`)

비회원 예약 조회(C-12)에서는 `member_id`가 비어 있는 비회원 예약에 한해 **예약번호 + 예약자 휴대폰번호**로 본인을 확인한다([erd.md](../erd.md) 5.5). 확인이 끝나면 서버가 그 예약 하나에만 쓸 수 있는 `accessToken`을 준다.

| 구분 | 내용 |
|---|---|
| 받는 때 | 예약을 신청했을 때(`POST /api/reservations`, 회원·비회원 모두), 비회원 조회 확인에 성공했을 때(`POST /api/reservations/lookup`) |
| 보내는 법 | 이어지는 호출마다 요청 머리글 `X-Reservation-Token: {accessToken}` |
| 유효 | 받은 때부터 30분(`accessExpiresAt`). 그 예약번호 하나에만 쓸 수 있다 [가정] |
| 없거나 틀리거나 만료 | `403 RESERVATION_ACCESS_DENIED`. 없는 예약번호도 같은 `403`이다 — 예약번호가 있는지 없는지 알려 주지 않는다 |

- 값은 **암호학적으로 안전한 난수**로 만든 문자열이고 뜻이 없다(예약번호의 글자도 같다). 서버가 만든 값과 예약번호·만료 시각을 짝지어 저장해 두고 비교한다.
- 비회원은 이 토큰으로 신청 완료(C-11)와 예약 상세(C-13)를 본다.
- 로그인한 회원이 신청한 예약(C-10)은 서버 인증 정보의 회원 번호(`reservation.member_id`)로 해당 회원에게 연결한다([MVP 범위 0장](../mvp-scope.md#0-이-팀-프로젝트에서-만드는-범위)).
  - **신청 직후(C-11)**: 회원도 예외로 신청 응답의 `accessToken`을 `X-Reservation-Token`에 담아 기존 `GET /api/reservations/{reservationNo}`로 30분 동안 그 예약 한 건을 본다. 이 토큰은 회원 세션과 별개이며, 로그아웃하거나 회원이 사용 중지돼도 발급 뒤 30분 동안은 그대로 유효하다.
  - **비회원 조회(C-12)**: `member_id`가 비어 있는 예약에만 `accessToken`을 새로 발급한다. 회원 예약은 C-12에서 제외한다.
  - **마이페이지(C-23) → 상세(C-13)**: 회원은 로그인 세션으로 [`GET /api/me/reservations`](member.md#35-내-예약-c-10c-23c-13)와 `GET /api/me/reservations/{reservationNo}`를 호출해 본인 예약만 본다(`X-Reservation-Token`은 필요 없고 세션을 대신할 수도 없다).
- 관리자 로그인과 `401`·`403`의 공통 규칙은 [README.md](README.md) 3.3.

### 1.3 연락처·개인정보

- 휴대폰번호는 `010`으로 시작하는 숫자 11자리(`010` + 숫자 8자리)만 받는다 — 지역번호나 잘못된 번호가 통과하지 않게 한다. 하이픈·빈칸은 있어도 서버가 지우고 숫자만 비교·저장한다. 이 규칙은 예약 신청(C-10)과 비회원 예약 조회 확인(C-12)에 모두 그대로 적용한다(별도 완화 없음 — `010`이 아닌 번호로 저장된 예약은 C-12에서 조회되지 않는다).
- 고객 API와 관리자 목록(A-30)에서 예약자 휴대폰·이메일을 응답에 포함할 때는 **서버가 가려서** 보낸다([README.md](README.md) 3.4). 휴대폰은 가운데를 가린다 `"010-****-5678"`, 이메일은 아이디의 앞 2글자만 남긴다 `"he***@example.com"`(아이디가 2글자 이하면 1글자). 이 응답에는 여행자의 휴대폰·이메일을 넣지 않는다.
- 관리자 상세(A-31)는 업무에 필요한 예약자·여행자 연락처를 전체 값으로 보낸다([erd.md](../erd.md) 5.4).
- 여행자의 이름·생년월일·성별은 고객이 입력한 철자를 확인하도록 그대로 돌려준다.
- 여권 정보는 사이트에서 받지 않는다. 예약 확정 뒤 담당자가 따로 받는다([screens.md](../screens.md) C-10).

### 1.4 상태 코드

| 구분 | 코드 | 표시명 ([user-flow.md](../user-flow.md) 4.1·4.2) |
|---|---|---|
| 예약상태 `status` | `REQUESTED` | 예약접수 |
| | `CONFIRMED` | 예약확정 |
| | `CANCEL_REQUESTED` | 취소요청 |
| | `CANCELLED` | 취소완료 |
| | `REJECTED` | 예약불가 |
| | `COMPLETED` | 여행완료 |
| 결제상태 `paymentStatus` | `UNPAID` | 입금대기 |
| | `DEPOSIT_PAID` | 예약금입금 (잔금대기) |
| | `PAID` | 결제완료 |
| | `REFUND_PENDING` | 환불대기 |
| | `REFUNDED` | 환불완료 |

- 새 신청은 언제나 `REQUESTED` + `UNPAID`이다. 확정·입금 확인·거절·취소·여행완료는 관리자 화면(A-31–A-35)에서 처리한다. 미입금 자동 해제(1.6)만 시스템이 취소한다. 카드 예약의 입금은 서버가 업체의 승인을 확인하고 기록한다(1.7). 고객 API는 취소 요청(`CANCEL_REQUESTED`)만 바꾼다.

### 1.5 결제 방식과 금액

- 결제 방식 `paymentPlan`은 고객이 신청할 때 고른다([screens.md](../screens.md) C-10).
  - `FULL` 전액: 첫 입금 때 총액을 낸다.
  - `DEPOSIT` 예약금 먼저 + 잔금 나중: 첫 입금 때 예약금, 잔금은 출발 `balanceDueDays`일 전까지.
- 결제 수단 `paymentMethod`도 신청할 때 고른다. 무통장입금 `BANK_TRANSFER`와 테스트 카드 `CARD`(1.7)가 있다. 한 예약은 잔금과 환불까지 같은 수단을 쓰고 신청한 뒤에는 바꾸지 않는다. 기존 예약은 모두 무통장입금이다.
  - 무통장입금 계좌는 [사이트 설정](content.md#c-50-c-51-사이트-설정--get-apisite-settings)의 `bankAccount`다. 입금자명은 예약자 이름으로 안내한다.
- **금액은 서버가 계산한다.** 화면이 보낸 값은 서버 계산값과 비교에만 쓴다. 계산 규칙:
  - `totalAmount` = 연령별 1인 가격 × 인원의 합 + 1인실 추가 요금(고른 경우, 옵션 단가 × `qty`, 아래 1인실 줄). 가격은 신청한 순간의 출발건 가격과 1인실 옵션 단가다(erd 5.1 가격 스냅샷).
  - `depositAmount` = [상품 상세](product.md#c-04-상품-상세--get-apiproductsid)의 예약금 규칙(정액·비율)으로 계산한 값. `FULL`을 골라도 계산해서 저장한다. 정액 예약금에는 1인실 추가 요금을 넣지 않고, 비율 예약금은 1인실 추가 요금까지 더한 총액에 매긴다.
  - **청구 가격** [가정]: 할인은 관리자가 할인율과 할인 기간을 정하는 할인 이벤트다(requirements.md 4.3). 할인이 걸린 동안 총액에 넣는 연령별 1인 가격은 할인된 가격이다. 할인을 상품마다 걸지 출발건마다 걸지와 가격 표 모양은 [미확정: 출발건 가격 설계·#95]. 가격 표가 정해질 때까지는 출발건 가격의 판매가(`price`)로 셈하고 정가(`listPrice`)는 쓰지 않는다([product.md](product.md) A-21, `ReservationPriceCalculator`). C-04 예상 금액(`estimate.js`)과 신청 금액은 같은 가격을 읽는다.
  - **1인실**: 상품 옵션의 추가 요금으로 받는다(requirements.md 4.3, [mvp-scope.md](../mvp-scope.md) 0장, [#141](https://github.com/fds213/ieum-tour-team/issues/141)). 고르면 총액에 더하고(단가 × `qty`), 정액(`FIXED`) 예약금에는 넣지 않으며 비율(`RATE`) 예약금은 1인실 추가 요금을 더한 총액에 매긴다. 신청 시점의 옵션 이름(`name`)·수량(`qty`)·단가(`price`)는 별도 표 `RESERVATION_OPTION`에 스냅샷으로 저장하며(0원 무료 옵션도 선택했으면 저장), 이후 옵션 이름·가격이나 노출이 바뀌어도 기존 예약 상세와 금액은 저장값을 기준으로 본다. 요금 단위는 1인·전체 일정 기준이고 `qty`는 사용 인원 수이며 수량 범위는 1 이상, 성인+아동 수(유아 제외, 예약 한 건 최대 99명) 이하다. 이번 범위는 상품당 1인실(`SINGLE_ROOM`) 옵션 1개·예약당 선택 시 행 1개이며, 판매 중단 시 `visible=false`로 내리고 행을 보존한다. 신청 전에 옵션 단가가 바뀌면 기존 `expectedTotalAmount`·`expectedDepositAmount` 비교 규칙(`409 RESERVATION_PRICE_CHANGED`)으로 다시 확인받는다. 취소·환불이 일어나도 저장된 `RESERVATION_OPTION` 스냅샷은 삭제·수정하지 않고 보존하며, 환불은 기존대로 실제 입금액(`paidTotal`)과 취소 수수료 기준을 따르고 옵션만 따로 부분 취소·환불하지 않는다. 1인실 선택 수량은 객실 배정용이므로 좌석 수(`reserved_pax`)에 포함하지 않는다(1.6).
- **금액 상한**: 상한과 같은 값은 받고, 1원이라도 넘으면 거절한다. 이 범위에서는 화면과 서버의 계산이 같아 화면은 `BigInt`를 쓰지 않는다([#104](https://github.com/fds213/ieum-tour-team/issues/104)).
  - 1인 가격(연령별 판매가 `price`)은 100,000,000원 이하다. 출발건 가격을 저장할 때 검사한다(A-21). 정가(`listPrice`)는 금액 계산에 쓰지 않으므로 상한을 두지 않는다.
  - 1인실 추가 요금 단가(1인·전체 일정 기준 `price`)는 **0원 이상 100,000,000원 이하**의 원 단위 정수다(무료 옵션은 0원 허용, [#141](https://github.com/fds213/ieum-tour-team/issues/141)). A-15에서 옵션을 저장할 때 검사하며 1원이라도 초과하면 `400 INVALID_INPUT`(`fieldErrors`에 `price`)으로 거절한다([product.md](product.md#a-15-1인실-옵션-조회저장)). 저장 단계에서 막히는 값이므로 예약 신청 시점에 이 범위를 벗어난 단가가 DB에서 조회되면 데이터 오염으로 보고 `500 INTERNAL_ERROR`로 처리한다.
  - 예약 총액(`totalAmount`, 1인실 추가 요금 포함)은 100,000,000,000원 이하다. 넘으면 예약을 만들지 않고 `400 INVALID_INPUT`이며 `fieldErrors`에 `travelers`를 담는다. 화면(C-10)은 예상 총액이 넘으면 이유를 알리고 신청을 막는다.
- **첫 입금 기한** `depositDueAt`은 출발건을 잠근 뒤 정한 신청 시각(`requestedAt`, 초 단위)에 A-49의 설정 일수(`unpaid_release_days`) × 24시간을 더한다. 기본 2일은 **신청 뒤 48시간 이내 입금**이다. 0일은 기존대로 신청 당일 23:59:59다. 기존 예약은 저장한 기한을 유지한다.
  - C-11·C-13은 첫 입금액이 양수이고 기한이 신청 시각에서 정확히 48시간 뒤일 때만 48시간 안내를 붙인다. 잔금이나 기간이 다른 건은 실제 기한만 표시한다. 카드 첫 결제의 준비·승인 시작도 자동 해제 대상이면 이 기한의 같은 초까지만 받는다(1.7.3). 자동 취소까지의 대조 시간은 결제 기한에 더하지 않는다.
  - 신청서용 출발건 조회는 `paymentPlans`를 계산할 때, 실제 예약 신청은 결제 방식과 첫 입금 기한을 계산할 때 같은 설정값을 각각 읽는다.
  - **출발 전날 23:59:59를 넘지 않는다.** 다만 당일 출발이면 신청 당일 23:59:59다. 모든 시각은 한국 시각이다.
- **잔금 기한** `balanceDueAt` = 출발일 − `balanceDueDays`일의 23:59:59(`+09:00`). `DEPOSIT`일 때만 있고 `FULL`이면 `null`.
- 잔금 기한이 첫 입금 기한보다 **시각까지 비교해 늦어야** `DEPOSIT`을 고를 수 있다. 같은 날이라도 첫 입금 15시, 잔금 23:59:59라면 가능하다. 두 시각이 같거나 잔금이 더 이르면 전액만 받는다.
- 예약금(`depositAmount`)이 총액 이상이면 나눠 낼 잔금이 없으므로 `DEPOSIT`으로는 신청할 수 없다(`400`, `paymentPlan`). 총액은 인원에 따라 달라 출발건만으로는 알 수 없어서 신청할 때 검사한다. 화면은 이 경우 선택지를 보이지 않는다.
- **국내 상품 기준 금액**: `regionType`이 `DOMESTIC`이면 예약 총액(1인실 추가 요금 포함)이 기준 금액 이하일 때(같을 때도 포함) `FULL`만 받고, 넘으면 `FULL`·`DEPOSIT` 중에서 고른다. 해외 상품(`OVERSEAS`)에는 쓰지 않는다. 위의 잔금 기한·예약금 규칙은 그대로 함께 지킨다.
  - 관리자가 [사이트 설정](content.md)의 `domestic_full_payment_limit_amount`에 모든 국내 상품에 적용할 기준 금액을 정한다. 설정이 없거나 값이 비어 있으면 기준 금액 비교를 건너뛴다.
  - 총액이 인원에 따라 달라지므로 서버는 신청할 때 총액을 계산해 검사한다. 총액이 기준 금액 이하인데 `paymentPlan`이 `DEPOSIT`이면 `400 INVALID_INPUT`이고 `fieldErrors`에 `paymentPlan`을 담는다.
  - 화면은 예상 총액이 기준 금액 이하면 `FULL`만 보인다. 기준 금액은 신청서용 출발건 응답의 `paymentLimitAmount` 값을 쓴다.

### 1.5.1 다음 입금 `nextPayment`

서버가 지금 고객이 낼 돈을 계산해 보낸다. 화면은 다시 계산하지 않는다.

| 조건 | `nextPayment` |
|---|---|
| `status`가 `REQUESTED`·`CONFIRMED`이고 `paymentStatus`가 `UNPAID` | `FULL`이면 `{ paymentType: "FULL", amount: totalAmount, dueAt: depositDueAt }`, `DEPOSIT`이면 `{ paymentType: "DEPOSIT", amount: depositAmount, dueAt: depositDueAt }` |
| `status`가 `REQUESTED`·`CONFIRMED`이고 `paymentStatus`가 `DEPOSIT_PAID` | 정정한 입금과 추가요금(`EXTRA`)을 제외한 입금 합계를 총액에서 차감해 잔금을 구한다. **반영할 입금이 없거나 잔금이 0원 이하면 `null`**이다. 그 외에는 `{ paymentType: "BALANCE", amount: 잔금, dueAt: balanceDueAt ?? depositDueAt }`을 보낸다. 전액 방식(`FULL`)으로 신청해 일부만 입금한 경우처럼 잔금 기한이 없으면 첫 입금 기한을 쓴다 |
| 그 밖의 모든 경우(결제완료, 취소요청·취소완료·예약불가·여행완료, 환불) | `null` |

카드 예약도 같은 계산을 쓴다. `nextPayment`는 낼 금액과 기한만 알린다. 지금 카드로 낼 수 있는지는 상세 응답의 `cardPayment.state`로 본다.

### 1.6 좌석

- **고객 신청 한 건의 여행자 수**는 출발건 정원과 별도로 성인·아동·유아를 합쳐 1–99명이다([#417 합의](https://github.com/fds213/ieum-tour-team/issues/417#issuecomment-7724703850)). 좌석을 쓰지 않거나 무료인 유아도 한 명으로 센다.
  - 예를 들어 유아가 좌석을 쓰지 않는다면 성인 1명과 유아 98명은 여행자 99명이고 필요한 좌석은 1석이다. 유아를 한 명 더 넣으면 좌석이 남아도 신청할 수 없다.
- 신청하면 **그 자리에 바로 좌석을 잡는다**([user-flow.md](../user-flow.md) 2.1). 관리자의 직접 취소와 별도로 다음 조건을 모두 만족하면 **미입금 자동 해제**로 좌석을 한 번 돌려준다.
  - 저장한 `depositDueAt` **뒤에 처음 오는 평일 18:00**부터다. 한국 시각 월~금 18시부터 그날이 끝날 때까지, 마감이 그날 18시보다 이른 건을 검사한다. 18시 정각 마감은 다음 평일에 처리한다. 토·일은 건너뛰고 평일 공휴일은 포함한다. 연휴에는 관리자가 자동 해제를 끈다.
  - 설정을 바꿔도 기한을 다시 계산하지 않는다. 처리할 때 출발일이 오늘이거나 이후여야 한다. 신청한 날 출발하는 예약이나 주말 동안 출발일이 지난 예약은 제외한다.
  - `REQUESTED` + `UNPAID`이고 첫 입금액(`FULL`은 총액, `DEPOSIT`은 예약금)이 양수이며 입금 기록이 없어야 한다. 추가요금과 정정한 기록도 입금 기록으로 센다.
  - [예약별 확보 좌석 수](https://github.com/fds213/ieum-tour-team/issues/450)를 저장하기 전에는 유아가 있는 예약을 자동 해제하지 않는다. 현재 설정만으로는 신청 때 잡은 좌석 수를 알 수 없으므로 후보 조회와 잠금 뒤에 모두 제외한다.
  - 서버 시작 5분 뒤부터 검사하고, 검사가 끝날 때마다 5분 뒤에 다시 검사한다. 처음 켤 때와 재시작 때도 같은 기준으로 기존 예약을 검사한다. 기본은 꺼짐이다. 대상 목록과 송금을 대조한 뒤에만 서버에 `UNPAID_RELEASE_ENABLED=true`를 전달한다. 연휴에는 서버 설정을 `false`로 바꿔 끈다. 켜거나 끌 때는 서버를 다시 시작해야 하므로 메모리에 둔 로그인 세션과 예약 조회 토큰이 만료된다. 도커에서는 저장소의 `.env`만 바꿔도 이 값이 전달되지 않으므로 별도로 서버 컨테이너의 환경 변수에 넣어야 한다.
  - 한 건씩 출발건 → 예약 순으로 잠그고 위 조건을 다시 본다. 입금이나 확정이 먼저 저장되면 건너뛴다. 해제가 먼저면 새 입금은 409 `PAYMENT_NOT_EDITABLE`, 확정은 409 `RESERVATION_INVALID_STATUS`다.
  - 예약을 `CANCELLED`로 바꾸고 이력(`STATUS`, `REQUESTED → CANCELLED`, `SYSTEM`, ‘첫 입금 기한 경과’, 처리 시각)을 남긴다. `changed_by_id`와 `updated_by`는 비운다. 결제상태는 그대로 두고 환불은 만들지 않는다. 이력 저장이나 좌석 반환이 실패하면 그 예약의 변경만 모두 되돌리고 다음 검사 때 다시 시도한다.
  - 카드 예약은 예약 다음에 카드 주문까지 잠근다. 승인 중이거나 확인이 필요한 주문이 있으면 건너뛰고, 준비만 한 주문은 같은 트랜잭션에서 닫는다(1.7.5).
- 점유 인원의 기준은 [erd.md](../erd.md) 5.2다. 유아도 좌석을 차지하는지는 사이트 설정이고 기본은 차지한다 [가정: [product.md](product.md) 「C-04 출발일」과 같다].
- 1인실 옵션은 객실 배정용 추가 요금이므로 선택한 옵션 수량(`qty`)은 점유 좌석 수(`reserved_pax`) 계산과 좌석 잡기·풀기에 포함하지 않는다.
- 최대 인원을 둔 출발건은 신청을 저장하는 순간에 서버가 남은 자리 확인과 좌석 점유를 한 번에 한다 — 출발건 행을 비관적 잠금(`SELECT … FOR UPDATE`)으로 잠그고 확인한다([erd.md](../erd.md) 5.2). 화면에 보인 남은 자리를 믿지 않는다.
- 최대 인원이 빈 출발건은 여러 예약을 합한 좌석 수에 제한이 없다. `remainingPax`는 `null`(정원이 있고 자리가 없으면 `0`)이며, 정원 검사만 생략하고 한 건당 여행자 수 상한은 적용한다. 공개·예약 가능 상태·출발일·마감 조건과 신청 때 `occupySeats`에서 잠근 뒤의 재확인은 그대로 유지한다. 출발건을 잠근 뒤에는 상품의 공개·판매상태와 예약금 규칙을 최신 값으로 다시 읽어 확인하고, 그 뒤 확정한 접수 시각과 한국 날짜로 출발일·마감일시도 다시 확인한다.
- 취소 요청(`CANCEL_REQUESTED`) 중인 예약은 관리자가 처리하기 전까지 자리를 잡고 있다.

### 1.7 카드결제 테스트 연동

토스페이먼츠의 [카드 결제창](https://docs.tosspayments.com/guides/v2/payment-window/integration)과 [승인·조회·취소 API](https://docs.tosspayments.com/reference)를 시험용 키로만 쓴다. 예를 들어 10만 원짜리 예약의 예약금 3만 원을 카드로 내면 예약은 예약접수 그대로이고 결제상태만 예약금입금으로 바뀐다. 잔금 7만 원까지 승인되면 결제완료다. 예약 확정은 지금처럼 담당자가 한다.

#### 1.7.1 켜는 조건과 시험용 키

- 지금은 `CARD_PAYMENT_ENABLED=true`와 시험용 키 한 쌍을 설정해도 신청서에는 무통장입금만 보낸다. 다른 조건을 만족해도 `CARD`로 신청하면 `400 INVALID_INPUT`으로 거절한다. [회원 예약 연결 #492](https://github.com/fds213/ieum-tour-team/issues/492), 승인·취소 처리, 관리자 수동 입금·환불의 결제 수단 검사와 화면 보호 장치를 모두 갖춘 뒤에만 카드 신청을 허용한다.
- 키는 `.env`의 `TOSS_TEST_CLIENT_KEY`(`test_ck`로 시작)와 `TOSS_TEST_SECRET_KEY`(`test_sk`로 시작)다. 결제창과 맞는 [API 개별 연동 키](https://docs.tosspayments.com/reference/using-api/api-keys)만 받는다. 하나라도 없거나 시작 글자가 다르면 업체에 요청하지 않는다. `.env.example`에는 이름과 빈칸만 둔다. 화면에는 클라이언트 키만 보낸다.
- 신규 신청을 막아도 기존 카드 예약의 결제 가능 여부는 따로 판단한다. 시험용 키나 통신 설정 때문에 `CardPaymentGateway.isAvailable()`이 거짓이면 새 결제를 시작하지 않는다. 승인·취소까지 연결한 뒤에는 진행 중인 카드 건이 있는 동안 다른 시험 상점의 키로 바꾸지 않는다. 키나 통신 설정에 문제가 생기면 결제와 취소를 멈추고 담당자에게 알린다. 가짜 승인으로 대신하지 않는다.
- 서버는 인터페이스 `CardPaymentGateway`로만 업체를 부른다. 시험 코드는 이것을 가짜 구현으로 바꾼다. 업체 요청은 모두 DB 트랜잭션 밖에서 하고 응답은 60초까지 기다린다 [제안].

#### 1.7.2 신청할 때

- 결제 방식(`FULL`·`DEPOSIT`)을 고른 뒤 수단을 고른다. 1.5의 국내 전액 기준과 예약금 조건은 수단과 관계없이 같다.
- 카드로 낼 금액은 한 번에 [100원 이상](https://docs.tosspayments.com/guides/v2/get-started/payment-methods)이어야 한다. `FULL`은 총액, `DEPOSIT`은 예약금과 잔금(총액 − 예약금)을 각각 본다. 총액·예약금은 1.5대로 1인실 추가 요금까지 셈한 값이다(정액 예약금에는 1인실 추가 요금이 들어가지 않아 잔금에 붙는다). 총액 0원은 카드로 신청할 수 없다.
- 카드 예약은 현금영수증을 신청할 수 없다. 화면은 체크를 끄고 서버도 거절한다.
- 신청과 좌석 확보를 먼저 마치고 결제는 그다음에 한다. 결제하지 않아도 예약이 바로 취소되지는 않는다. 첫 결제 마감은 무통장입금과 같은 `depositDueAt`이고(예외는 1.7.3), 자동 해제를 켜 두었으면 1.6의 조건에 모두 맞는 예약만 마감 뒤 처음 오는 평일 18시부터 취소하고 좌석을 돌려준다.

#### 1.7.3 결제할 수 있는 때

| 낼 돈 | 받는 때 |
|---|---|
| 첫 결제(`FULL`·`DEPOSIT`) — 1.6의 자동 해제 대상 | 준비와 승인 시작 모두 `depositDueAt`과 같은 초까지(초 미만은 버린다). 자동 해제를 기다리는 동안에는 받지 않는다 |
| 첫 결제 — 자동 해제 대상이 아님(입금 전에 확정한 예약, 1.6에서 제외하는 유아 동반 예약) | 기한이 지나도 받는다. 화면은 기한이 지났다고 표시한다 |
| 잔금(`BALANCE`) | 잔금 기한이 지나도 예약접수·예약확정이면 받는다. 화면은 기한이 지났다고 표시한다 |

- 자동 해제 대상인지는 1.6의 예약상태·결제상태·첫 입금액·입금 기록·유아 조건으로 본다. 검사 시각과 출발일, 자동 해제를 켰는지는 보지 않는다. 꺼 둔 동안 받은 결제가 다시 켠 뒤의 해제와 엇갈리지 않게 하기 위해서다.
- 기한이 지나 막힌 예약은 담당자가 입금 전에 확정하면 다시 결제할 수 있다. 해제 대상이 아닌 예약까지 막으면 좌석은 남는데 완납할 방법이 없어진다.
- [제안] 입금이 없는 예약접수 건은 출발일이 지나면(한국 날짜) 받지 않는다.
- 제때 시작한 승인은 결과가 기한 뒤에 와도 1.7.4의 조건이 모두 맞으면 반영한다.

#### 1.7.4 준비 → 인증 → 승인 → 반영

1. **준비** — 예약을 잠그고 권한·상태·기한을 확인한다. 저장한 금액과 입금 기록으로 `nextPayment`를 다시 계산해 주문번호·종류·금액을 저장하고 커밋한다. 주문은 준비한 때부터 10분 동안 유효하다. 자동 해제 대상의 첫 결제는 그 전이라도 `depositDueAt`이 지나면 끝난다(1.7.3).
2. **인증** — 고객이 업체 결제창에서 인증한다. 카드 정보는 업체 창에서만 다룬다. 인증을 마치고 돌아온 것만으로는 입금으로 기록하지 않는다.
3. **승인 시작** — 예약 → 주문 순으로 잠그고 권한, 예약과 주문의 연결, 예약상태·수단·종류·금액·기한을 다시 확인한다. 주문을 승인 중으로 바꾸고 업체 결제 식별값(`paymentKey`)과 [재시도 키](https://docs.tosspayments.com/reference/using-api/authorization)를 저장해 커밋한다.
4. **승인 요청** — 잠금 없이 서버가 저장한 금액으로 업체에 승인을 한 번 요청한다. 화면이 보낸 금액은 비교에만 쓴다.
5. **반영** — 업체 응답의 주문번호·결제 식별값·통화(`KRW`)·총액·남은 금액·수단(`카드`)·상태(`DONE`)가 저장한 주문과 모두 같은지 본다. [제안] 간편결제 정보(`easyPay`)가 있으면 카드로 보지 않는다. 다시 예약 → 주문 순으로 잠그고 주문이 아직 끝나지 않았는지와 예약상태·낼 금액을 확인한다. 입금 한 건, 결제상태와 시스템 이력 한 건, 주문의 승인 완료를 한 트랜잭션에 저장한다.

- 입금에는 승인 시각을 `paidAt`으로 기록하고 입금자명과 확인한 관리자는 비운다. 첫 전액은 `UNPAID → PAID`, 나눠 내면 `UNPAID → DEPOSIT_PAID → PAID`다. 예약상태와 좌석은 바꾸지 않는다.
- 한 예약에는 끝나지 않은 주문(준비·승인 중·확인 필요)이 하나만 있다. 주문과 결제 식별값, 입금은 서로 한 건씩만 이어지도록 DB에도 유일 제약을 둔다.
- [알림톡 #489](https://github.com/fds213/ieum-tour-team/issues/489)와 연결하면 새 카드 입금이 커밋된 뒤에만 입금 확인을 한 번 보낸다. 첫 예약금이면 잔금 안내도 한 번 보낸다. 같은 승인을 다시 처리해도 더 보내지 않는다.

#### 1.7.5 다른 처리와 겹칠 때

카드 주문을 함께 다루는 처리는 출발건 → 예약 → 주문 순으로 잠근다. 결제 준비와 승인은 출발건을 잠그지 않고 예약부터 잠근다.

| 처리 | 준비만 한 주문이 있을 때 | 승인 중이거나 확인이 필요한 주문이 있을 때 |
|---|---|---|
| 미입금 자동 해제(1.6) | 주문을 닫고 해제한다 | 이번에는 건너뛴다. 승인되면 대상에서 벗어나고 실패하면 다음 검사에서 다시 판단한다 |
| 직접 거절·취소(A-31), 환불 등록(A-35) | 주문을 닫고 처리한다 | `409 CARD_PAYMENT_IN_PROGRESS`. 받은 돈이 0원인 직접 거절·취소도 아무것도 바꾸지 않는다 |
| 행사취소(A-24) | 주문을 닫고 처리한다 | `409 DEPARTURE_INVALID_STATUS`. 소속 예약 하나라도 해당하면 출발건을 포함해 전체를 되돌린다 |
| 예약 확정(A-31) | 그대로 확정한다 | 그대로 확정한다. 결제상태가 그사이 바뀌면 기존 `fromPaymentStatus` 비교로 409다 |

- 취소나 해제가 먼저 끝나면 늦게 돌아온 인증으로 예약을 살리거나 승인하지 않는다. 승인을 요청하지 않은 인증에는 돈이 나가지 않는다.
- 행사취소는 여행완료 예약이 섞였을 때와 같은 코드를 쓴다. 서버 문장은 “카드 결제를 확인하고 있는 예약이 있어 행사취소할 수 없습니다. 예약 상세에서 결제를 확인해 주세요.”다. [A-24 오류 표](product.md#a-24-출발건-행사취소--post-apiadmindeparturesidcancel)에도 같은 문장이 있다.
- 확인이 길어지면 그 예약의 취소와 같은 출발건의 행사취소도 늦어진다. 입금이 빠진 채 좌석이 풀리는 일을 막기 위한 선택이다.
- 보류 중인 취소 요청(C-14)이나 예약 금액 수정(A-34)을 만들 때도 승인 중·확인 필요이면 받지 않는다. 금액이 바뀌면 준비한 주문을 닫는다.

#### 1.7.6 승인 결과를 모를 때

응답을 받지 못했거나 값이 주문과 다르거나 우리 쪽 저장에 실패하면, 별도 트랜잭션에서 주문을 확인 필요로 남긴다. 승인 요청은 다시 보내지 않고, 저장한 `paymentKey`로 [업체에 조회](https://docs.tosspayments.com/reference)해 결말을 정한다. 두 탭에서 인증하면 한 주문번호에 인증이 둘 생길 수 있어, 주문번호로 조회하면 승인을 요청하지 않은 쪽이 나올 수 있다 [제안]. 승인 응답이 오류일 때는 [업체 오류 코드](https://docs.tosspayments.com/reference/error-codes)로 나눈다 [제안].

- **바로 실패** — 업체가 승인 요청을 받지 않았거나 카드사가 거절한 코드다. `INVALID_PAYMENT_KEY`·`NOT_FOUND_PAYMENT`·`NOT_FOUND_PAYMENT_SESSION`·`INVALID_REQUEST`·`FORBIDDEN_REQUEST`·`REJECT_CARD_COMPANY`·`INVALID_REJECT_CARD`와 아래 카드 거절 코드다. 결제창을 거치지 않고 아무 `paymentKey`나 보낸 요청이 확인 필요로 남으면, 돈을 내지 않은 예약 하나가 출발건의 행사취소를 막는다.
  - `REJECT_CARD_PAYMENT`·`INVALID_CARD_EXPIRATION`·`INVALID_STOPPED_CARD`·`INVALID_CARD_LOST_OR_STOLEN`·`INVALID_CARD_NUMBER`
  - `INVALID_CARD_INSTALLMENT_PLAN`·`EXCEED_MAX_CARD_INSTALLMENT_PLAN`·`NOT_SUPPORTED_INSTALLMENT_PLAN_CARD_OR_MERCHANT`·`NOT_SUPPORTED_MONTHLY_INSTALLMENT_PLAN`
  - `NOT_ALLOWED_POINT_USE`·`BELOW_MINIMUM_AMOUNT`·`EXCEED_MAX_DAILY_PAYMENT_COUNT`·`EXCEED_MAX_PAYMENT_AMOUNT`
  - `EXCEED_MAX_AMOUNT`·`EXCEED_MAX_MONTHLY_PAYMENT_AMOUNT`·`EXCEED_MAX_ONE_DAY_AMOUNT`·`EXCEED_MAX_AUTH_COUNT`·`INVALID_PASSWORD`·`FDS_ERROR`
- **확인 필요** — 응답 없음, 5xx, 401(키 오류), `ALREADY_PROCESSED_PAYMENT`·`ALREADY_PROCESSING_REQUEST`·`IDEMPOTENT_REQUEST_PROCESSING`, 그리고 위 목록에 없는 모든 코드다.

조회한 결과는 다음과 같이 다룬다.

- 조회 결과는 먼저 주문번호와 `paymentKey`가 우리 주문과 같은지 본다. 하나라도 다르면 업체 상태가 무엇이든 확인 필요로 둔다.
- 승인 응답, 자동 조회, 관리자 재조회의 결과는 모두 같은 방법으로 저장한다. 예약 → 주문 순으로 다시 잠그고 주문이 아직 승인 중이거나 확인 필요일 때만 바꾼다. 이미 끝난 주문은 늦게 온 결과로 바꾸지 않고 저장된 결과를 돌려준다. 담당자가 맞지 않는 승인의 취소(`CANCEL_UNMATCHED`)를 시작한 주문은 어떤 결과로도 승인 완료로 바꾸지 않고, 거래 없음 종결(`CLOSE_NOT_FOUND`)로도 끝내지 않는다. 전액 취소(1.7.6)를 확인할 때까지 확인 필요로 둔다. 그 취소는 처리권을 한 요청만 잡고, 다시 보내기 전에 항상 조회한다. 분명한 거절을 저장했을 때만 재시도 키를 바꾼다([A-31 재조회](#a-31-카드-결제-재조회--post-apiadminreservationsidcard-paymentsorderidreconcile)).

| 업체 조회 결과(주문번호·`paymentKey`가 같을 때) | 처리 |
|---|---|
| `DONE`이고 1.7.4의 5번 조건이 모두 맞음 | 입금을 한 번 반영하고 승인 완료로 끝낸다 |
| `ABORTED`·`EXPIRED`, 남은 금액이 0원인 `CANCELED`·`PARTIAL_CANCELED` | 실패로 끝낸다. 나눠 취소해도 남은 금액이 0원이면 전액 취소로 보고 `CANCELED`로 기록한다. 1.7.3에 맞으면 새 주문으로 다시 결제할 수 있다 |
| `DONE`이지만 수단·금액 등이 다름, `WAITING_FOR_DEPOSIT` 또는 잔액이 남은 `PARTIAL_CANCELED` | 확인 필요로 둔다. 입금에 넣지 않는다. 담당자가 A-31에서 그 승인을 취소한다(`CANCEL_UNMATCHED`) |
| `READY`·`IN_PROGRESS`, 거래 없음(HTTP 404와 `NOT_FOUND_PAYMENT`), 조회 실패, 그 밖의 값 | 확인 필요로 둔다. 이것만으로 다시 결제하게 하거나 예약을 해제하지 않는다 |

- **서버**는 미입금 자동 해제와 별도인 카드 조회 전용 스레드에서 시작 1분 뒤에 처음 조회하고, 이후에는 앞선 검사가 끝나고 1분 뒤에 다시 조회한다. 한 번에 주문 번호순으로 최대 5건을 읽어 한 건씩 확인한다.
- 한 바퀴를 시작할 때 승인 시작 2분이 지난 승인 중·확인 필요 주문을 대상으로 삼는다. 다음 실행은 앞 묶음의 마지막 번호 다음부터 이어 가고, 끝에 닿으면 처음부터 다시 본다. 도중에 2분이 된 주문은 다음 바퀴에 포함한다.
- 서버를 다시 켜면 DB에 남은 대상의 첫 번호부터 다시 본다. 승인 시작 24시간이 되면 차례를 기다리던 주문도 자동 조회를 멈추고 관리자 재조회(A-31)만 받는다.
- 승인 중으로 저장한 직후 서버가 멈춰 요청을 보내지 못했다면 업체가 거래를 만료시킬 때까지 확인 필요로 남는다. 업체의 결제창 유효시간은 30분, 인증 유효시간은 10분이다.

#### 1.7.7 업체에 보내는 값과 기록

- 업체에는 무작위 주문번호(UUID), 시험용 주문명, 금액만 보낸다. 예약자의 이름·이메일·휴대폰, 회원 번호, 예약번호, 조회 토큰은 보내지 않는다. 결제창의 고객 값은 비회원용(`ANONYMOUS`)을 쓴다.
- `paymentKey`와 취소 거래번호는 서버에서만 대조하고 어떤 응답에도 넣지 않는다. 주문번호는 우리가 만든 값이라 고객의 결제 응답과 관리자 상세에 넣는다.
- 키·조회 토큰·`paymentKey`와 업체 요청·응답 원문은 로그에 남기지 않는다. 서버와 프록시는 결제 복귀 주소의 조회 문자열과 카드 결제 주소의 경로·본문을 기록하지 않는다. 복귀 화면에는 `Referrer-Policy: no-referrer`를 적용한다.

## 2. 명세

### C-10 신청서용 출발건 — `GET /api/departures/{id}`

| 화면 | C-10 (선택한 출발건·인원·금액 확인, 결제 방식 고르기) |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 상세 화면(C-04)이 `/reservations/new?departureId=&adult=&child=&infant=`로 넘긴 출발건의 정보를 돌려준다(1인실을 1명 이상 고른 경우 무료 옵션 포함 `optionId`·`optionQty` 추가). 상품 `id`를 모르는 신청서가 [`GET /api/products/{id}/departures`](product.md#c-04-출발일--get-apiproductsiddepartures)(상품·달로만 부른다)를 대신할 수 없어 따로 둔다.
- **보이는 출발건**([product.md](product.md) 1장)만 돌려준다. 그 밖(준비중·행사취소·출발 완료·숨긴 상품)은 `404`다.
- 예약할 수 없는 출발건(`bookable`이 거짓)도 돌려준다. 화면이 "신청할 수 없는 출발일입니다"를 보이고 신청서를 막는다.
- 최대 인원이 빈 출발건은 `remainingPax`가 `null`(정원이 있고 자리가 없으면 `0`)이다. C-10은 숫자가 있을 때만 남은 자리와 비교한다. 한 건당 여행자 수 상한(1.6)은 정원 유무와 관계없이 적용한다. 아래 예시는 최대 인원을 둔 출발건이다.
- C-10에서 현재 선택 가능한 1인실 옵션은 응답의 `singleRoomOption`(`SingleRoomOption`: `optionId`·`name`·`price`, 설정하지 않았거나 노출을 끈(`visible=false`) 옵션이면 `null`, 무료 옵션은 `price`가 `0`)으로 받는다. `ProductOptionService.findSingleRoomOption(productId)`로 조회하며([#141](https://github.com/fds213/ieum-tour-team/issues/141)), C-04 상품 상세([product.md](product.md#c-04-상품-상세--get-apiproductsid))와 같은 모양이다. 신청서를 열 때 주소에 `optionId`·`optionQty` 중 한쪽만 있거나, `optionId`가 `singleRoomOption.optionId`와 다르거나 `singleRoomOption`이 `null`이거나(내려갔거나 다른 상품·없는 옵션), `optionQty`가 1 미만·정수가 아니거나 성인+아동 수를 초과하는 등 범위 밖·변조된 값이면 신청서를 열지 않고 차단한 뒤 메시지를 보이고 상세(C-04)로 되돌린다(한쪽만 있을 때도 옵션 없음으로 넘기지 않는다). `optionId`·`optionQty`가 모두 없는 미선택 신청만 그대로 진행한다.
- `paymentPlans`는 지금 이 출발건에서 고를 수 있는 결제 방식이다. `FULL`은 언제나 있고, `DEPOSIT`은 1.5의 잔금 기한 규칙(잔금 기한이 첫 입금 기한보다 늦을 것)을 지킬 때만 있다. 국내 상품의 기준 금액 규칙은 인원에 따라 달라지므로 여기서 가르지 않고, 응답의 `paymentLimitAmount` 값으로 알려 준다(1.5).
- 화면의 신청서용 출발건·고객 예약·약관 묶음은 #247·#248·#249가 모두 병합된 뒤 함께 전환한다. `npm run dev:mock`에서는 가짜 데이터를 계속 쓴다. [첫 시연 #251 2단계](https://github.com/fds213/ieum-tour-team/issues/251)

**요청**

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `id` (주소) | 정수 | ✓ | 출발건 `id` |

**응답 `data`**: `BookingDeparture` — [`ProductDeparture`](product.md#c-04-출발일--get-apiproductsiddepartures)의 모든 칸(`id`·`departureDate`·`returnDate`·`startTime`·`departurePlace`·`flightInfo`·`status`·`remainingPax`·`bookable`·`bookingDeadline`·`prices`)과 아래 칸

| 칸 | 형식 | 설명 |
|---|---|---|
| `productId` | 정수 | 상품 `id`. 상세로 돌아가는 링크에 쓴다 |
| `productName` | 문자열 | |
| `productType` | 코드(`PACKAGE`·`FREE`·`ACTIVITY`) | 패키지·자유여행·체험. `ACTIVITY`이면 신청서가 면책·건강 안내 동의 칸을 보인다([requirements.md](../requirements.md) 4.3, #285) |
| `thumbnailUrl` | URL? | 상품 대표 이미지 |
| `regionType` | 코드(`DOMESTIC`·`OVERSEAS`) | 신청서에 보일 약관을 가른다([content.md](content.md) `appliesTo`) |
| `nights` | 정수 | 박. 당일이면 `0` |
| `days` | 정수 | 일 |
| `depositType` | 코드(`FIXED`·`RATE`) | 상품 상세와 같다 |
| `depositAmount` | 금액? | |
| `depositRate` | 정수? | |
| `balanceDueDays` | 정수 | 잔금은 출발 며칠 전까지 |
| `paymentPlans` | 목록(코드 `FULL`·`DEPOSIT`) | 고를 수 있는 결제 방식. `FULL` 먼저 |
| `paymentMethods` | 목록(코드 `BANK_TRANSFER`·`CARD`) | 고를 수 있는 결제 수단. `BANK_TRANSFER`는 언제나 있고 `CARD`는 1.7.1의 조건을 갖췄을 때만 있다. 100원 기준은 인원과 1인실 선택에 따라 달라 화면과 신청 API가 따로 본다 |
| `paymentLimitAmount` | 금액? | 사이트 설정의 국내 전액 결제 기준 금액. 국내 상품의 예약 총액이 이 값 이하면 `FULL`만 된다. 미설정이거나 해외 상품이면 `null` |
| `singleRoomOption` | 객체? | `SingleRoomOption`. 현재 선택 가능한 1인실 옵션. 설정하지 않았거나 노출을 끈(`visible=false`) 옵션이면 `null` |
| `singleRoomOption.optionId` | 정수 | 신청 요청 `options[].optionId`에 보내는 상품 옵션 `id` |
| `singleRoomOption.name` | 문자열 | 화면 표시용 옵션 이름 |
| `singleRoomOption.price` | 금액 | 1인·전체 일정 1인실 추가 요금(0원 이상 100,000,000원 이하의 원 단위 정수, 무료 옵션은 `0`) |

```json
{
  "id": 302,
  "departureDate": "2026-12-24",
  "returnDate": "2026-12-26",
  "startTime": null,
  "departurePlace": "김포",
  "flightInfo": "가는 편 07:30 김포 출발 · 오는 편 19:40 제주 출발",
  "status": "GUARANTEED",
  "remainingPax": 6,
  "bookable": true,
  "bookingDeadline": "2026-12-20T18:00:00+09:00",
  "prices": [
    { "ageType": "ADULT", "price": 489000, "ageRuleText": "만 12세 이상" },
    { "ageType": "CHILD", "price": 449000, "ageRuleText": "만 2세 이상 12세 미만" },
    { "ageType": "INFANT", "price": 50000, "ageRuleText": "만 2세 미만" }
  ],
  "productId": 3,
  "productName": "제주 동쪽 오름과 우도 3일",
  "productType": "PACKAGE",
  "thumbnailUrl": "https://cdn.example.com/products/3/thumb.jpg",
  "regionType": "DOMESTIC",
  "nights": 2,
  "days": 3,
  "depositType": "FIXED",
  "depositAmount": 100000,
  "depositRate": null,
  "balanceDueDays": 14,
  "paymentPlans": ["FULL", "DEPOSIT"],
  "paymentMethods": ["BANK_TRANSFER"],
  "paymentLimitAmount": 500000,
  "singleRoomOption": null
}
```

위 예시는 1인실 옵션이 없거나 노출을 꺼서 `"singleRoomOption": null`인 경우다. 노출 중인 1인실 옵션이 있으면 `"singleRoomOption": { "optionId": 12, "name": "1인실 추가", "price": 50000 }`처럼 내려간다(무료 옵션은 `"price": 0`).

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 404 | `DEPARTURE_NOT_FOUND` | 없거나 보이지 않는 출발건 · "신청할 수 없는 출발일입니다" 화면과 상품 목록으로 가는 링크를 보인다 |

### C-10 예약 신청 — `POST /api/reservations`

| 화면 | C-10 (신청서), C-11 (완료) |
|---|---|
| 권한 | 누구나 (비회원·로그인한 회원, 1.2 참고) |
| 상태 | 서버·화면(한 건당 99명 상한 반영) |

**하는 일·업무 규칙**
- 예약 한 건을 만든다. 예약자 1명 + 여행자 N명, 선택한 옵션(있는 경우), 그리고 동의한 약관.
- 서버는 한 트랜잭션에서 출발건과 상품을 먼저 확인한다 → 출발건을 잠그고 회원 신청이면 먼저 인증을 다시 확인한다 → 마감 여부와 남은 자리를 확인하고 좌석을 잡는다(1.6) → 상품을 최신 값으로 다시 확인하고 회원 신청이면 접수 시각 기준으로 인증을 한 번 더 확인한다 → 선택한 옵션이 있으면 `ProductOptionService.findSingleRoomOption(productId)`로 해당 상품의 노출 중인 1인실 옵션을 잠금 없이 읽어 검증한다 → 금액과 예약금을 계산한다(1.5) → 예약(로그인한 회원이면 `member_id` 포함)·여행자별 가격·선택한 옵션(`RESERVATION_OPTION`, 신청 시점 `option_id`·`name`·`qty`·`price` 스냅샷)을 저장한다 → 약관 동의를 기록한다(`TERMS_AGREEMENT`) → 상태 이력을 남긴다. 예약은 `REQUESTED` + `UNPAID`, 예약 경로 `channel`은 `WEB`이다. 검증이나 금액 비교에 실패하면 트랜잭션을 되돌려 잡은 좌석도 함께 반환한다.
- **회원 예약 연결(`member_id`)**: 로그인한 회원이 신청하면 서버가 인증 정보에서 읽은 회원 번호를 예약 저장과 같은 트랜잭션에서 `reservation.member_id`에 기록한다. 화면이 보낸 회원 번호나 예약자 휴대폰번호로 회원을 정하지 않는다. 비회원이면 `member_id`를 비워 둔다. 예약자 연락처는 회원 가입 때 등록한 번호와 달라도 허용하며, 예약 약관 동의(`TERMS_AGREEMENT`)는 회원이라도 예약 번호로만 기록한다. 과거 비회원 예약은 회원에게 소급 연결하지 않는다.
- **회원 신청 표시(`X-Member-Reservation`)**: 회원으로 신청서를 연 화면은 요청 머리글 `X-Member-Reservation: true`를 함께 보낸다. 이 머리글은 회원으로 신청하겠다는 뜻만 전하며 권한을 주지 않는다.
  - CSRF 검사 뒤 본문 검사 전에 확인한다. 값이 `true`가 아니거나 머리글이 중복되면 `400 INVALID_INPUT`이다.
  - 머리글이 있는데 유효한 회원 인증이 없으면(미로그인·세션 만료·가입 대기·관리자 세션) 좌석을 잡기 전에 `401 UNAUTHORIZED`로 거절해 비회원 예약으로 저장되지 않게 한다. 가입 대기나 관리자 세션은 끝내지 않는다.
  - 머리글이 없어도 로그인한 회원이면 본인 예약으로 저장하고, 비회원이면 `member_id`를 비워 둔다.
  - 로그인한 회원 요청은 머리글과 관계없이 본문 검사 전에 회원 상태와 로그인 기한, 세션 판 번호를 확인하고, 하나라도 맞지 않으면 좌석을 잡지 않고 `401 UNAUTHORIZED`로 거절한다. 출발건을 조회하기 전에 요청 시작 때의 인증이 세션에 남아 있는지 확인한다. 출발건 잠금을 얻으면 마감·좌석 검사와 상품 재확인에 앞서 회원 상태, 로그인 기한(12시간), 세션 판 번호, 처음 인증이 세션에 남아 있는지를 다시 검사한다. 좌석을 잡고 상품을 다시 확인한 뒤에도 같은 검사를 한다. 비밀번호 재설정·사용 중지·기한 만료·로그아웃·재로그인으로 이전 인증을 쓸 수 없으면 `401 UNAUTHORIZED`를 돌려준다. 요청 시작 때의 인증이 그대로 남은 세션만 끝낸다. 이미 잡은 좌석은 되돌리고 회원·비회원 예약과 예약 약관 동의(`TERMS_AGREEMENT`)를 남기지 않는다.
- **작성 중 계정 변경**: 서버는 `X-Member-Reservation` 값으로 계정을 구별하지 않는다. 화면은 신청서를 회원·비회원 어느 쪽으로 열었는지와 관계없이 열 때와 제출 직전에 `GET /api/me`로 로그인 상태를 확인한다. 두 번 모두 회원이면 `data.accountKey`를 숫자로 바꾸지 않고 문자열 그대로 비교해 이름이 같은 다른 계정도 구별한다(이름은 표시에만 쓴다). 회원과 비회원 사이에 바뀌거나 `accountKey`가 달라지면 제출을 멈춘다. 처음 조회하거나 재확인할 때 회원 응답에 `accountKey`가 없거나 10진수 문자열 형식에 맞지 않으면(빈 값 포함) 비회원으로 처리하지 않고 멈추며, 재확인 실패도 마찬가지다. 이때 현재 계정을 확인하고 신청서를 다시 열도록 안내하며 자동으로 재신청하지 않는다. `accountKey`는 신청서를 열어 둔 동안만 기억하고 신청 본문이나 머리글에 보내지 않으며, `X-Member-Reservation: true` 머리글은 회원으로 신청서를 열었을 때만 보낸다. 예약이 저장되지 않는 경우는 서버가 `401`로 거절했거나 화면이 변경·확인 실패를 확인해 제출을 멈춘 경우로 한정된다. 한계: 재확인 직후 계정이 바뀐 요청은 요청 시점에 로그인한 회원에게 연결될 수 있다.
- **현금영수증은 신청 여부만 받는다**(`cashReceiptRequested`). 번호 같은 발급용 값은 받지 않고, 발급은 담당자가 사이트 밖에서 따로 한다(requirements.md 4.3).
- **여행자 수는 `travelers` 목록의 길이다.** 예약자 정보로 한 명을 더하지 않는다. 연령 구분별 인원은 `travelers[].ageType`의 개수다. 따로 보내지 않는다.
- **금액은 서버가 계산한다.** 총액은 연령별 1인 가격 × 인원의 합에 1인실 추가 요금(선택 시 서버가 읽은 옵션 단가 × `qty`)을 더하며, 정액(`FIXED`) 예약금은 여행자 가격만으로(옵션 제외), 비율(`RATE`) 예약금은 옵션 포함 총액으로 계산한다(1.5). 화면이 보여 준 총액(`expectedTotalAmount`)이 서버 계산과 다르면 만들지 않는다(→ `409 RESERVATION_PRICE_CHANGED`). 신청서를 연 뒤에 관리자가 출발건 가격이나 1인실 옵션 단가를 바꿔도 모르는 금액으로 신청되지 않게 한다.
  - `paymentPlan`이 `DEPOSIT`이면 화면이 보여 준 예약금(`expectedDepositAmount`)도 서버 계산과 비교해 다르면 같은 `409`다. 정액 예약금은 1인 예약금이 그 사람의 가격을 넘지 않게 깎이므로(1.5), 총액이 같아도 연령별 가격이 바뀌면 예약금이 달라질 수 있다. 관리자가 상품의 예약금 규칙(정액·비율)을 바꿔도 총액은 그대로이고 예약금만 달라질 수 있다. `FULL`은 예약금을 비교하지 않는다.
- 입력값이 틀리면 `400 INVALID_INPUT`이고, 칸별 이유를 `fieldErrors`에 담는다. 칸 이름은 요청의 칸 이름이고, 목록 안의 칸은 `travelers[0].birthDate`처럼 쓴다.
- 서버가 검사하는 것
  - 예약자: 이름 1–50자, 휴대폰(1.3), 이메일 형식.
  - 여행자는 1–99명이며 성인이 1명 이상 있어야 한다 [확정]. 연령 구분은 그 출발건의 `prices`에 있는 것만 받는다. 이름(1–50자)·생년월일(오늘 이전의 있는 날짜)·성별·휴대폰(1.3)은 필수다. 이메일은 선택이고, 넣으면 형식을 검사한다. 빈 문자열은 넣지 않은 것으로 본다 [가정].
  - **100명부터는 좌석을 잡기 전에 `400 INVALID_INPUT`으로 거절한다**(1.6). `error.fieldErrors`에 `{"field":"travelers","reason":"한 번에 최대 99명까지 신청할 수 있습니다. 인원을 줄여 주세요."}`를 담는다. 예약·여행자는 저장하지 않고 좌석 수도 바뀌지 않는다. 99명 이내여도 필요한 좌석 수(1.6)와 예약 총액 상한(1.5)은 따로 검사한다.
  - `options`: 선택(생략·`null`·빈 목록 `[]` 모두 미선택으로 본다). C-04에서 주소 쿼리(`optionId`·`optionQty`)로 넘긴 선택을 신청서 본문에 `options: [{ optionId, qty }]`로 담아 보낸다(단가·이름은 받지 않고 서버가 상품 옵션에서 읽는다).
    - **개수·형식·수량 범위**: 상품당 1인실 옵션 1개·예약당 선택 시 행 1개이므로 최대 1개만 받는다(2개 이상이거나 `null` 항목이 있으면 `400 INVALID_INPUT`). 항목의 `optionId`는 양의 정수(`1` 이상), `qty`는 `1` 이상의 정수이며 실제 `travelers`의 성인+아동 수(유아 제외, 예약 한 건 최대 99명) 이하여야 한다. 개수·형식·수량 범위 오류는 좌석을 잡기 전에 `400 INVALID_INPUT`으로 거절한다.
    - **소속 상품·유형·노출 검증(변조 포함)**: 좌석을 잡고 상품을 최신화한 뒤 같은 트랜잭션에서 `ProductOptionService.findSingleRoomOption(productId)`로 해당 상품의 노출 중인 1인실 옵션(`SINGLE_ROOM`, `visible=true`)을 잠금 없이 읽는다. 조회 결과가 비어 있거나(미등록·판매 중단 `visible=false`) 요청의 `options[0].optionId`와 다르면(없는 옵션 ID, 다른 상품의 옵션, 1인실 외 유형 변조 포함) `400 INVALID_INPUT`으로 거절하고 잡은 좌석을 함께 되돌린다.
    - **단가 범위·총액 상한·스냅샷 저장**: 조회한 옵션의 단가(`price`)는 0원 이상 100,000,000원 이하의 원 단위 정수다(A-15 저장 시 검사, 무료 옵션 0원 허용). 저장 단계에서 막히는 값이므로 신청 시점에 DB에서 0~100,000,000원 범위를 벗어난 단가가 조회되면 데이터 오염으로 보고 `500 INTERNAL_ERROR`로 거절한다(잡은 좌석도 함께 되돌린다). 옵션 금액(`price × qty`)을 더한 예약 총액(`totalAmount`)은 100,000,000,000원 이하여야 하며, 초과하거나 정수 계산 범위를 넘으면 `400 INVALID_INPUT`(`fieldErrors`: `travelers`)이다. 검증을 통과하면 같은 트랜잭션에서 `RESERVATION_OPTION`에 신청 시점의 `option_id`·`name`(1~50자)·`qty`·`price`를 스냅샷으로 저장한다(0원 무료 옵션도 선택했으면 저장).
    - **`fieldErrors` 칸 이름**: 항목 형식 오류(`optionId` 누락·0 이하, `qty` 누락·1 미만·비정수)는 `options[0].optionId`·`options[0].qty`를 쓰고, 목록 개수 초과·`null` 항목과 수량 초과(성인+아동 수 초과)·숨김·미존재·타 상품 등 서비스 검증 실패는 모두 `options`로 통일한다.
  - `paymentPlan`은 그 출발건의 `paymentPlans`에 있는 것이고, `DEPOSIT`이면 예약금이 총액보다 작아야 한다. 국내 상품이고 총액이 기준 금액 이하면 `DEPOSIT`은 받지 않는다(1.5).
  - 출발건의 `paymentMethods`에 없는 `CARD`를 보내면 `paymentMethod` 오류다. 카드 신청을 허용한 뒤에는 현금영수증을 신청하면 `cashReceiptRequested` 오류이고, 1.7.2의 금액 기준을 어기면 `paymentMethod` 오류다. 모두 `400 INVALID_INPUT`의 `fieldErrors`에 담고 예약과 좌석 점유는 남기지 않는다.
  - 예약자 휴대폰 본인인증: 비회원 예약자는 신청할 때 휴대폰 본인인증(PASS 앱·문자)을 한다. 아이핀은 두지 않는다. 예약 조회(C-12)는 예약번호와 휴대폰번호로만 확인하고 본인인증은 하지 않는다. 회원(P2)은 가입할 때 한 번 인증하고 예약 때 다시 하지 않는다. 인증 업체가 정해질 때까지 인증 자리와 가짜 구현만 둔다 — 가짜 구현은 항상 통과시키고 실제 인증은 하지 않는다. 인증 업체, 요청에 넣을 인증 결과 칸, 인증 API는 [미확정].
  - 서버가 계산한 총액(1인실 추가 요금 포함)은 100,000,000,000원 이하다(1.5 금액 상한). 넘거나 정수 계산 범위를 넘으면 `travelers`에 `fieldErrors`.
  - `expectedTotalAmount`는 0 이상의 정수. `expectedDepositAmount`는 `DEPOSIT`이면 필수이고 0 이상의 정수.
  - `agreedTermIds`에는 그 상품에 적용되는(`appliesTo`) **필수 약관이 모두** 들어 있어야 한다. 없으면 `agreedTermIds`에 `fieldErrors`. 지금 시행 중인 약관의 번호만 받는다.
  - `customerRequest`는 500자 이하.
- 생년월일과 연령 구분이 어긋나도(예: 아동으로 넣었는데 성인 나이) 서버는 막지 않는다. 연령 기준은 상품마다 다르므로 담당자가 확인한다 [확정].
- 같은 신청이 두 번 들어오는 것(더블 클릭)을 서버가 막을지는 서버를 만들 때 정한다 [미확정]. 화면은 신청 중에 단추를 잠근다.

**요청** (머리글 선택 · 본문 JSON)

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `X-Member-Reservation` (머리글) | 문자열 | | 회원으로 신청서를 열었을 때만 `true`를 보낸다. 다른 값·중복은 `400 INVALID_INPUT`, 회원 인증이 없으면 `401 UNAUTHORIZED` |
| `departureId` | 정수 | ✓ | 출발건 `id` |
| `paymentPlan` | 코드(`FULL`·`DEPOSIT`) | ✓ | 결제 방식 |
| `paymentMethod` | 코드(`BANK_TRANSFER`·`CARD`) | | 결제 수단. 보내지 않으면 `BANK_TRANSFER`로 본다 — 신청 화면을 바꾸기 전에도 기존 요청이 그대로 된다 |
| `expectedTotalAmount` | 금액 | ✓ | 화면이 보여 준 예상 총액 |
| `expectedDepositAmount` | 금액? | `DEPOSIT`이면 ✓ | 화면이 보여 준 예상 예약금. `FULL`이면 보내지 않는다 |
| `bookerName` | 문자열 | ✓ | 예약자 이름 |
| `bookerPhone` | 문자열 | ✓ | 예약자 휴대폰. 조회 확인(C-12)에 쓴다 |
| `bookerEmail` | 문자열 | ✓ | 예약자 이메일 |
| `travelers` | 목록 | ✓ | `TravelerInput` 1–99명(성인 1명 이상). 좌석을 쓰지 않거나 무료인 유아도 포함 |
| `travelers[].ageType` | 코드(`ADULT`·`CHILD`·`INFANT`) | ✓ | |
| `travelers[].name` | 문자열 | ✓ | |
| `travelers[].birthDate` | 날짜 | ✓ | |
| `travelers[].gender` | 코드(`MALE`·`FEMALE`) | ✓ | |
| `travelers[].phone` | 문자열 | ✓ | |
| `travelers[].email` | 문자열? | | 선택 |
| `options` | 목록? | | `ReservationOptionInput`. 선택한 1인실 옵션. 미선택이면 생략한다(`null`·빈 목록 `[]`도 미선택으로 본다). 예약당 최대 1개. 단가·이름은 받지 않고 서버가 상품 옵션에서 읽는다 |
| `options[].optionId` | 정수 | `options`에 항목이 있으면 ✓ | 상품 옵션 `id`(양의 정수, `1` 이상). `GET /api/departures/{id}`의 `singleRoomOption.optionId`와 같아야 한다 |
| `options[].qty` | 정수 | `options`에 항목이 있으면 ✓ | 사용 인원 수(`1` 이상, `travelers`의 성인+아동 수 이하, 유아 제외, 최대 99) |
| `customerRequest` | 문자열? | | 요청사항 |
| `cashReceiptRequested` | 참/거짓 | ✓ | 현금영수증 신청 여부. 요청의 `true` 또는 `false`를 `reservation.cash_receipt_requested`에 그대로 저장한다 |
| `agreedTermIds` | 목록(정수) | ✓ | 동의한 약관 `id` |

```json
{
  "departureId": 302,
  "paymentPlan": "DEPOSIT",
  "paymentMethod": "BANK_TRANSFER",
  "expectedTotalAmount": 1028000,
  "expectedDepositAmount": 250000,
  "bookerName": "김이음",
  "bookerPhone": "010-1234-5678",
  "bookerEmail": "ieum@example.com",
  "travelers": [
    { "ageType": "ADULT", "name": "김이음", "birthDate": "1985-03-02", "gender": "FEMALE", "phone": "010-1234-5678", "email": "ieum@example.com" },
    { "ageType": "ADULT", "name": "박이음", "birthDate": "1983-07-19", "gender": "MALE", "phone": "010-2222-3333", "email": "park@example.com" },
    { "ageType": "INFANT", "name": "박아이", "birthDate": "2025-05-01", "gender": "FEMALE", "phone": "010-2222-3333", "email": null }
  ],
  "customerRequest": "창가 쪽 자리를 부탁드립니다.",
  "cashReceiptRequested": true,
  "agreedTermIds": [1, 3, 6, 7]
}
```

위 예시는 1인실을 고르지 않아 `options`를 생략한 경우다(빈 목록 `"options": []`도 미선택으로 본다). 1인실을 고르면 `"options": [{ "optionId": 12, "qty": 1 }]`을 함께 보내고(0원 무료 옵션도 선택 시 전송) `expectedTotalAmount`에 옵션 금액을 더한다(정액 예약금에는 옵션 금액을 넣지 않고, 비율 예약금이면 `expectedDepositAmount`도 옵션 포함 총액 기준).

**응답 `data`**: `ReservationCreated`

| 칸 | 형식 | 설명 |
|---|---|---|
| `reservationNo` | 문자열 | 예약번호(1.1). 완료 화면(C-11)에 보인다 |
| `accessToken` | 문자열 | 조회 확인(1.2). 회원·비회원 모두 신청 직후 30분 동안 기존 상세 주소로 바로 예약 내용을 볼 수 있다 |
| `accessExpiresAt` | 날짜+시각 | `accessToken`의 만료 시각 |

```json
{
  "reservationNo": "IE-261124-K7M3Q9",
  "accessToken": "kQ2x8vT0aW5nZr3pLd9uYhB1sGe7MfCj",
  "accessExpiresAt": "2026-11-24T10:30:12+09:00"
}
```

신청 직후의 입금 안내(금액·기한)는 [예약 상세](#c-11-c-13-예약-상세--get-apireservationsreservationno)의 `nextPayment`로 받는다. 카드 예약도 신청 응답은 같고, 결제는 예약 상세의 `cardPayment`를 보고 시작한다.

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 400 | `INVALID_INPUT` | 입력값이 틀렸다(`X-Member-Reservation` 머리글의 잘못된 값·중복, `options` 개수 초과·형식 오류·수량 범위 초과, 신청서를 연 사이 옵션이 내려갔거나(`visible=false`) 없거나 다른 상품의 옵션인 경우 등 변조 포함 — 항목 형식 오류만 `options[0].optionId`·`options[0].qty`, 수량 초과·숨김·미존재·타 상품 등 서비스 검증 실패는 `options`로 통일) · `fieldErrors`를 칸 옆에 보이고(칸이 없는 것은 알림에 모두 보인다) 화면에서 가장 위에 있는 틀린 칸으로 옮긴다. `paymentPlan`·`paymentMethod` 오류면 출발건을 다시 불러오고, `agreedTermIds` 오류면 약관을 다시 불러와 입력은 그대로 두고 바뀐 판에 다시 동의받게 하고(신청서를 연 사이 새 판이 시행된 경우), 옵션 칸 오류면 메시지를 보이고 상세(C-04)로 돌아가 다시 고르게 한다 |
| 401 | `UNAUTHORIZED` | 회원 신청 표시(`X-Member-Reservation: true`)가 있는데 유효한 회원 인증이 없거나(미로그인·가입 대기·관리자 세션), 로그인한 회원의 세션이 만료·사용 중지됐거나 비밀번호 재설정·로그아웃·재로그인으로 이전 인증을 쓸 수 없다(출발건 잠금을 기다리는 사이에 바뀐 경우 포함) · 출발건 잠금을 기다리는 동안 인증이 바뀌면 마감·만석·상품 판매 중지보다 401이 먼저다. 요청 시작 때의 회원 인증이 남은 세션만 끝내고 이미 잡은 좌석은 되돌린다. 회원·비회원 예약과 예약 동의 기록은 남지 않으며, 다시 로그인을 안내하고 자동으로 재신청하지 않는다 |
| 404 | `DEPARTURE_NOT_FOUND` | 출발건이 없거나 보이지 않는다 · 메시지와 상품 목록으로 가는 링크를 보인다 |
| 409 | `DEPARTURE_FULL` | 정원이 있는 출발건에 자리가 남았지만 필요한 좌석 수(1.6)보다 적다 · 메시지를 보이고 출발일·인원을 다시 고르게 상세로 보낸다 |
| 409 | `DEPARTURE_NOT_BOOKABLE` | 그 사이 마감됐거나 마감일시가 지났거나 최대 인원을 둔 출발건의 남은 자리가 0이 됐다(`bookable`이 거짓) · 메시지를 보이고 상세로 보낸다 |
| 409 | `RESERVATION_PRICE_CHANGED` | 화면이 본 총액이나 예약금(`DEPOSIT`일 때)이 서버 계산과 다르다 · 메시지를 보이고 신청서의 출발건을 자동으로 다시 불러 새 금액을 보이고, 메시지로 알린다 |

위에서 출발건·약관을 다시 불러오다 실패하면(404 `DEPARTURE_NOT_FOUND` 제외) 신청서와 입력·동의는 그대로 두고 「다시 시도」를 보인다. 다시 불러오기에 성공할 때까지 신청 단추를 잠가 옛 금액·약관으로 보내지 않는다.

### C-12 비회원 예약 조회 확인 — `POST /api/reservations/lookup`

| 화면 | C-12 |
|---|---|
| 권한 | 누구나 |
| 상태 | 서버 |

**하는 일·업무 규칙**
- `member_id`가 비어 있는 비회원 예약에서 예약번호와 예약자 휴대폰번호가 맞으면 그 예약에 쓸 수 있는 `accessToken`을 준다. 화면은 이어서 예약 상세(C-13)를 연다. 로그인하지 않고 신청한 예약은 가입 시점과 관계없이 계속 조회할 수 있다.
- **회원 예약은 제외한다.** `member_id`가 있는 회원 예약은 예약번호와 예약자 휴대폰번호가 모두 맞아도 없는 예약과 같은 `404 RESERVATION_LOOKUP_FAILED`로 응답한다. 실패 횟수 누적과 `429 RESERVATION_LOOKUP_LIMITED` 시도 제한도 똑같이 적용한다.
- 휴대폰번호 형식 검사에는 1.3의 `010` + 숫자 8자리 규칙을 신청(C-10)과 동일하게 적용한다(별도 완화 없음). `010`이 아닌 번호는 `400 INVALID_INPUT`으로 거절하며, `010`이 아닌 번호로 저장된 예약은 조회되지 않는다.
- **예약번호가 없는 것·휴대폰번호가 틀린 것·회원 예약인 것을 구별해서 알려 주지 않는다.** 모두 `404 RESERVATION_LOOKUP_FAILED`다. 구별되면 예약번호를 하나씩 넣어 보며 있는 번호나 회원 여부를 찾아낼 수 있다.
- **시도 횟수를 제한한다**([user-flow.md](../user-flow.md) 2.2, 무차별 대입 방지): 같은 예약번호에서 5번 연속 틀리면 그 예약번호는 10분 동안 조회할 수 없다(`429`). 성공하면 횟수를 지운다. [가정: 횟수·시간] 확인 중인 요청도 함께 세어 5번을 넘기지 않는다. nginx를 거치는 배포에서는 접속 IP도 따로 본다 — 같은 IP의 조회를 처음 20건 뒤에는 10초마다 한 건으로 줄이고, 넘으면 `429 RESERVATION_LOOKUP_LIMITED`를 돌려준다.
- 마지막 실패로부터 하루가 지난 기록은 휴대폰 확인이 진행 중이지 않을 때 10분 간격으로 정리한다. 새 번호 조회에 필요한 자리가 없으면 같은 기준으로 먼저 정리한다. 정리 후에도 실패 기록과 진행 중인 새 번호의 자리로 1만 건이 차 있으면 휴대폰번호를 확인하기 전에 `429 RESERVATION_LOOKUP_LIMITED`로 응답한다.
- 취소된 예약(`CANCELLED`)·예약불가(`REJECTED`)도 조회된다. 고객이 결과를 볼 수 있어야 한다.

**요청** (본문 JSON)

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `reservationNo` | 문자열 | ✓ | 예약번호 |
| `bookerPhone` | 문자열 | ✓ | 예약자 휴대폰(1.3) |

```json
{ "reservationNo": "IE-261124-K7M3Q9", "bookerPhone": "010-1234-5678" }
```

**응답 `data`**: `ReservationAccess`

| 칸 | 형식 | 설명 |
|---|---|---|
| `reservationNo` | 문자열 | 받은 예약번호를 정리한 값(빈칸 제거·대문자) |
| `accessToken` | 문자열 | 조회 확인(1.2) |
| `accessExpiresAt` | 날짜+시각 | 만료 시각 |

```json
{
  "reservationNo": "IE-261124-K7M3Q9",
  "accessToken": "kQ2x8vT0aW5nZr3pLd9uYhB1sGe7MfCj",
  "accessExpiresAt": "2026-11-24T10:30:00+09:00"
}
```

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 400 | `INVALID_INPUT` | 예약번호나 휴대폰 형식이 틀렸다 · 칸 옆에 이유를 보인다 |
| 404 | `RESERVATION_LOOKUP_FAILED` | 예약번호와 휴대폰이 맞지 않거나 회원 예약이다(구별하지 않는다) · "예약번호와 휴대폰번호를 다시 확인해 주세요"(화면에는 회원 예약은 로그인 후 내 예약(C-23)에서 확인하도록 함께 안내한다) |
| 429 | `RESERVATION_LOOKUP_LIMITED` | 시도 횟수를 넘었거나 실패 기록을 새로 저장할 자리가 없다 · "잠시 뒤에 다시 시도해 주세요" 메시지만 보이고 입력은 막지 않는다 |

### C-11, C-13 예약 상세 — `GET /api/reservations/{reservationNo}`

| 화면 | C-11 (신청 완료: 예약번호·입금 안내), C-13 (예약 상세), C-14 (취소 요청: 취소규정·현재 상태) |
|---|---|
| 권한 | 이 주소는 조회 확인(1.2)을 받은 사람(신청 직후 회원·비회원, 비회원 조회 C-12). 마이페이지(C-23)에서 여는 회원 본인 상세는 회원 전용 주소 `GET /api/me/reservations/{reservationNo}`를 쓴다([member.md](member.md#35-내-예약-c-10c-23c-13) 3.5) |
| 상태 | 서버 |

**하는 일·업무 규칙**
- 예약 하나의 상태·출발건·금액·선택 옵션·입금내역·여행자·취소규정을 돌려준다. 신청한 직후(C-11)와 조회한 뒤(C-13)가 같은 응답(`ReservationDetail`)을 쓴다.
- **두 조회 방법**:
  - **조회 확인 토큰(`GET /api/reservations/{reservationNo}`)**: 신청 직후(C-11, 회원·비회원 모두)와 비회원 조회(C-12) 뒤에는 요청 머리글 `X-Reservation-Token`이 이 예약번호의 `accessToken`이어야 한다(1.2). 신청 직후 받은 토큰은 회원 세션과 별개이며, 로그아웃하거나 회원이 사용 중지돼도 발급 뒤 30분 동안은 그대로 유효하다.
  - **회원 세션(`GET /api/me/reservations/{reservationNo}`)**: 회원이 마이페이지(C-23)에서 상세(C-13)를 열 때는 로그인 세션으로 본인 예약만 조회한다([member.md](member.md#35-내-예약-c-10c-23c-13) 3.5). `X-Reservation-Token`은 받지 않아도 되며, 토큰으로 회원 세션을 대신할 수 없다. 응답 모양(`ReservationDetail`)·연락처 가리기·`cancelable`(상태만 표시, 새 취소 권한 없음)은 이 주소와 같다. 남의 예약·비회원 예약·없는 번호는 모두 `403 RESERVATION_ACCESS_DENIED`, 미로그인·세션 만료·가입 대기·사용 중지와 비밀번호 재설정 전의 세션은 `401 UNAUTHORIZED`, 관리자 세션은 `403 FORBIDDEN`이다.
- `options`는 신청 시점의 저장값(`RESERVATION_OPTION`)을 돌려준다. 선택한 옵션이 없으면 `[]`이고, `optionId`는 내보내지 않는다.
- `cancelable`은 예약 상태가 취소 요청을 허용하는지 나타낸다. `status`가 `REQUESTED`·`CONFIRMED`일 때만 참이다([user-flow.md](../user-flow.md) 2.2). 화면은 다시 계산하지 않는다. C-14 보류 중 화면 표시는 [screens.md](../screens.md)의 C-13을 따른다.
- `nextPayment`는 1.5.1, 입금 내역 `payments`는 입금 확인된 것만(정정으로 지운 입금은 넣지 않는다).
- 취소 요청을 했으면 `cancelRequestedAt`(접수 시각)과 `cancelReason`이 있다. 접수 시각이 취소 수수료를 가르는 기준이다([user-flow.md](../user-flow.md) 3.2).
- `cancelPolicyHtml`은 상품의 취소·환불 규정이다([상품 상세](product.md#c-04-상품-상세--get-apiproductsid)와 같은 값). 수수료를 자동으로 계산하지 않는다 — 규정은 참고용이고 담당자가 금액을 정한다 [가정].

**요청**

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `reservationNo` (주소) | 문자열 | ✓ | 예약번호 |
| `X-Reservation-Token` (머리글) | 문자열 | ✓ | `accessToken` |

**응답 `data`**: `ReservationDetail`

| 칸 | 형식 | 설명 |
|---|---|---|
| `reservationNo` | 문자열 | |
| `status` | 코드 | 예약상태(1.4) |
| `paymentStatus` | 코드 | 결제상태(1.4) |
| `paymentPlan` | 코드(`FULL`·`DEPOSIT`) | 신청할 때 고른 결제 방식 |
| `paymentMethod` | 코드(`BANK_TRANSFER`·`CARD`) | 신청할 때 고른 결제 수단 |
| `requestedAt` | 날짜+시각 | 신청 시각 |
| `confirmedAt` | 날짜+시각? | 확정 시각 |
| `cancelRequestedAt` | 날짜+시각? | 취소 요청 접수 시각 |
| `cancelReason` | 문자열? | 고객이 적은 취소 사유 |
| `cancelable` | 참/거짓 | 취소 요청을 할 수 있다 |
| `departure` | 객체 | `ReservationDeparture` |
| `departure.id` | 정수 | 출발건 `id` |
| `departure.productId` | 정수 | |
| `departure.productName` | 문자열 | |
| `departure.thumbnailUrl` | URL? | |
| `departure.nights` | 정수 | |
| `departure.days` | 정수 | |
| `departure.departureDate` | 날짜 | |
| `departure.returnDate` | 날짜 | |
| `departure.startTime` | 시각? | |
| `departure.departurePlace` | 문자열? | |
| `departure.flightInfo` | 문자열? | |
| `paxAdult` | 정수 | 성인 인원 |
| `paxChild` | 정수 | 아동 인원 |
| `paxInfant` | 정수 | 유아 인원 |
| `totalAmount` | 금액 | 총액(신청 때 가격으로 정한 값) |
| `depositAmount` | 금액 | 예약금 |
| `paidAmount` | 금액 | 입금 확인된 합계(추가요금 포함) |
| `depositDueAt` | 날짜+시각 | 첫 입금 기한(1.5) |
| `balanceDueAt` | 날짜+시각? | 잔금 기한. `FULL`이면 `null` |
| `nextPayment` | 객체? | 지금 낼 돈(1.5.1). 낼 것이 없으면 `null` |
| `nextPayment.paymentType` | 코드(`DEPOSIT`·`BALANCE`·`FULL`) | |
| `nextPayment.amount` | 금액 | |
| `nextPayment.dueAt` | 날짜+시각 | |
| `cardPayment` | 객체? | 카드 예약의 결제 안내. 무통장입금이면 `null` |
| `cardPayment.payBy` | 코드(`RESERVATION_TOKEN`·`MEMBER_SESSION`) | 결제를 여는 권한. 비회원 예약은 조회 확인 토큰, 회원 예약은 로그인 세션이다. 회원이 신청 직후 토큰으로 연 화면에도 `MEMBER_SESSION`을 준다 |
| `cardPayment.state` | 코드(아래 표) | 지금 결제할 수 있는지. 화면은 다시 계산하지 않는다 |
| `payments` | 목록 | `PaymentSummary`. 입금한 순 |
| `payments[].paymentType` | 코드(`DEPOSIT`·`BALANCE`·`FULL`·`EXTRA`) | 예약금·잔금·전액·추가요금 |
| `payments[].amount` | 금액 | |
| `payments[].paidAt` | 날짜+시각 | 입금 일시 |
| `bookerName` | 문자열 | |
| `bookerPhone` | 문자열 | 가린 값(1.3) |
| `bookerEmail` | 문자열 | 가린 값(1.3) |
| `customerRequest` | 문자열? | |
| `travelers` | 목록 | `ReservationTraveler`. 연령 순(성인·아동·유아), 같으면 신청한 순 |
| `travelers[].ageType` | 코드(`ADULT`·`CHILD`·`INFANT`) | |
| `travelers[].name` | 문자열 | |
| `travelers[].birthDate` | 날짜 | |
| `travelers[].gender` | 코드(`MALE`·`FEMALE`) | |
| `travelers[].price` | 금액 | 신청 때 1인 가격 |
| `options` | 목록 | `ReservationOptionResponse`. 선택한 옵션(신청 시점 저장값). 없으면 `[]`, `optionId`는 미노출 |
| `options[].name` | 문자열 | 신청 때 옵션 이름 |
| `options[].qty` | 정수 | 수량(사용 인원 수) |
| `options[].price` | 금액 | 신청 때 옵션 단가(1인 추가 요금) |
| `options[].amount` | 금액 | 옵션 합계(`price × qty`) |
| `cancelPolicyHtml` | HTML? | 상품의 취소·환불 규정 |

`cardPayment.state`는 위에서부터 먼저 맞는 값이다.

| 값 | 뜻 |
|---|---|
| `CONFIRMING` | 승인 결과를 기다리는 주문이 있다 |
| `CHECK_REQUIRED` | 확인이 필요한 주문이 있다. 다시 결제할 수 없다 |
| `NONE` | 낼 돈이 없다(`nextPayment`가 `null`) |
| `CLOSED` | 1.7.3의 기한이 지났거나 낼 금액이 100원 미만이라 카드로 받지 않는다 |
| `UNAVAILABLE` | 시험용 키나 통신 설정 때문에 업체에 요청할 수 없다 |
| `PAYABLE` | 지금 결제할 수 있다 |

```json
{
  "reservationNo": "IE-261124-K7M3Q9",
  "status": "REQUESTED",
  "paymentStatus": "UNPAID",
  "paymentPlan": "DEPOSIT",
  "paymentMethod": "BANK_TRANSFER",
  "requestedAt": "2026-11-24T10:00:12+09:00",
  "confirmedAt": null,
  "cancelRequestedAt": null,
  "cancelReason": null,
  "cancelable": true,
  "departure": {
    "id": 302,
    "productId": 3,
    "productName": "제주 동쪽 오름과 우도 3일",
    "thumbnailUrl": "https://cdn.example.com/products/3/thumb.jpg",
    "nights": 2,
    "days": 3,
    "departureDate": "2026-12-24",
    "returnDate": "2026-12-26",
    "startTime": null,
    "departurePlace": "김포",
    "flightInfo": "가는 편 07:30 김포 출발 · 오는 편 19:40 제주 출발"
  },
  "paxAdult": 2,
  "paxChild": 0,
  "paxInfant": 1,
  "totalAmount": 1028000,
  "depositAmount": 250000,
  "paidAmount": 0,
  "depositDueAt": "2026-11-26T10:00:12+09:00",
  "balanceDueAt": "2026-12-10T23:59:59+09:00",
  "nextPayment": { "paymentType": "DEPOSIT", "amount": 250000, "dueAt": "2026-11-26T10:00:12+09:00" },
  "cardPayment": null,
  "payments": [],
  "bookerName": "김이음",
  "bookerPhone": "010-****-5678",
  "bookerEmail": "ie***@example.com",
  "customerRequest": "창가 쪽 자리를 부탁드립니다.",
  "travelers": [
    { "ageType": "ADULT", "name": "김이음", "birthDate": "1985-03-02", "gender": "FEMALE", "price": 489000 },
    { "ageType": "ADULT", "name": "박이음", "birthDate": "1983-07-19", "gender": "MALE", "price": 489000 },
    { "ageType": "INFANT", "name": "박아이", "birthDate": "2025-05-01", "gender": "FEMALE", "price": 50000 }
  ],
  "options": [],
  "cancelPolicyHtml": "<p>국내여행 표준약관에 따릅니다.</p>"
}
```

예시의 날짜는 모두 신청일 2026-11-24 기준이다: 출발 12-24, 잔금 기한 = 출발일 − 14일 = 12-10, 첫 입금 기한은 11월 24일 10:00:12에서 48시간 뒤인 11월 26일 10:00:12다. 위 예시는 1인실을 고르지 않아 `"options": []`인 경우다. 1인실을 고르면 `"options": [{ "name": "1인실 추가", "qty": 1, "price": 50000, "amount": 50000 }]`처럼 내려간다(`optionId`는 미노출). 카드 신청을 허용한 뒤 비회원이 현금영수증 없이 카드로 신청하고 지금 결제할 수 있다면 `"paymentMethod": "CARD"`, `"cardPayment": { "payBy": "RESERVATION_TOKEN", "state": "PAYABLE" }`이다.

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 403 | `RESERVATION_ACCESS_DENIED` | 조회 확인이 없거나 만료됐다 · 만료 안내와 함께 회원은 내 예약(C-23), 비회원은 예약 조회(C-12, 예약번호 채움)로 이동하는 두 경로를 함께 안내한다 |

회원 전용 상세(`GET /api/me/reservations/{reservationNo}`)에서 `403 RESERVATION_ACCESS_DENIED`이면 이유를 보이고 내 예약(C-23)으로 돌아가며, `401 UNAUTHORIZED`이면 다시 로그인을 안내한다([member.md](member.md#35-내-예약-c-10c-23c-13) 3.5).

### C-11, C-13 카드 결제 준비 — `POST …/card-payments`

**서버** · 세 요청은 주소 앞부분과 권한이 같다. 쓰기 요청에는 공통 CSRF 머리글을 붙인다.

| 예약 | 주소 앞부분 | 권한 |
|---|---|---|
| 비회원 예약 | `/api/reservations/{reservationNo}/card-payments` | 이 예약의 유효한 `X-Reservation-Token`(1.2) |
| 회원 예약 | `/api/me/reservations/{reservationNo}/card-payments` | 본인의 로그인 세션([회원 명세](member.md#35-내-예약-c-10c-23c-13) 3.5) |

- 회원 예약을 비회원 주소로 부르면 신청 직후 받은 토큰이 유효해도 `403 RESERVATION_ACCESS_DENIED`다. 그 토큰은 상세를 읽는 데만 쓴다. 회원 주소에서는 남의 예약·비회원 예약·없는 번호가 모두 같은 403이고, 로그인이 없거나 끝났으면 `401 UNAUTHORIZED`다. 비밀번호를 재설정해 세션 판 번호가 달라진 로그인도 끝난 것으로 본다.
- 권한은 준비·승인·결과에서 매번 다시 확인한다. 회원의 준비와 승인은 예약을 잠근 뒤에도 회원 상태와 로그인 기한, 세션 판 번호와 요청 시작 때의 인증이 세션에 남아 있는지 다시 본다. 기다리는 사이 사용 중지·기한 만료·비밀번호 재설정·로그아웃·재로그인으로 이전 인증을 쓸 수 없으면 주문을 만들거나 바꾸지 않고 승인도 시작하지 않는다. 요청 시작 때의 인증이 그대로 남은 세션만 끝내고 `401 UNAUTHORIZED`를 돌려준다. 승인을 시작한 뒤 토큰이나 세션이 끝나도 서버는 처리를 마친다. 그래서 승인·결과 요청이 `403`·`401`로 거절돼도 화면은 결제되지 않았다고 알리지 않고, 결과를 확인할 수 없으니 예약 상세를 보라고 안내한다([화면 설명](../ui/customer.md#카드-결제-c-11c-13)).

**준비 요청** — 본문은 없다. 금액과 종류는 서버가 정한다(1.7.4). 유효한 준비 주문이 있고 종류·금액·기한이 그대로면 같은 주문을 돌려준다. 만료됐거나 값이 바뀌었으면 그 주문을 닫고 새로 만든다.

**응답 `data`** — `CardPaymentOrder`

| 칸 | 형식 | 설명 |
|---|---|---|
| `orderId` | 문자열 | 결제창과 승인에 쓰는 주문번호 |
| `orderName` | 문자열 | 결제창에 보일 시험용 주문명 |
| `paymentType` | 코드(`DEPOSIT`·`BALANCE`·`FULL`) | `nextPayment`와 같다 |
| `amount` | 금액 | 결제창에 넘길 금액 |
| `expiresAt` | 날짜+시각 | 이 시각까지 승인을 시작해야 한다. 자동 해제 대상의 첫 결제는 준비 뒤 10분과 `depositDueAt` 가운데 이른 쪽이고, 기한 뒤에도 받는 첫 결제와 잔금은 준비 뒤 10분이다 |
| `clientKey` | 문자열 | 결제창을 여는 시험용 클라이언트 키 |

```json
{ "orderId": "5b0c7c1e-8f0a-4a52-9d0e-2f1f6c1f7a11", "orderName": "이음여행 시험 결제(예약금)", "paymentType": "DEPOSIT", "amount": 250000, "expiresAt": "2026-11-24T10:12:00+09:00", "clientKey": "test_ck_…" }
```

**오류** (세 요청 공통)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 404 | `CARD_PAYMENT_NOT_FOUND` | 주문이 없거나 다른 예약의 주문이다 · 예약 상세를 다시 읽는다 |
| 409 | `CARD_PAYMENT_NOT_PAYABLE` | 무통장입금 예약이거나 예약상태·기한·금액 때문에 카드로 받을 수 없다 · 상세를 다시 읽고 `cardPayment.state`대로 안내한다 |
| 409 | `CARD_PAYMENT_IN_PROGRESS` | 승인 중이거나 확인이 필요한 주문이 있는데 새로 준비하려 한다 · 결제 단추를 숨기고 확인 중이라고 안내한다 |
| 409 | `CARD_PAYMENT_EXPIRED` | 만료됐거나 닫힌 주문으로 승인을 요청했다. 이 주문으로는 돈이 나가지 않았다 · 상세를 다시 읽고 같은 건을 아직 낼 수 있을 때만 다시 결제하게 한다 |
| 409 | `CARD_PAYMENT_CONFLICT` | 같은 주문에 금액이나 `paymentKey`가 다르거나, 다른 주문에 쓴 `paymentKey`다 · 승인하지 않고 상세를 다시 읽는다 |
| 409 | `CARD_PAYMENT_UNAVAILABLE` | 시험용 키나 통신 설정 때문에 업체에 요청할 수 없다 · 잠시 뒤 다시 하거나 담당자에게 문의하게 한다 |

### C-13 카드 결제 승인 — `POST …/card-payments/{orderId}/confirm`

**서버** · 결제창에서 돌아온 화면이 한 번 부른다.

```json
{ "paymentKey": "(결제창이 준 값)", "amount": 250000 }
```

`paymentKey`는 공백이 아닌 1–200자, `amount`는 100 이상의 정수다. 어긋나면 `400 INVALID_INPUT`이다.

서버는 예약 → 주문 순으로 잠근 뒤 다음 순서로 본다.

1. 이 주문에 저장된 `paymentKey`가 있으면 보낸 `paymentKey`·`amount`와 비교한다. 둘 다 같으면 업체를 다시 부르지 않고 지금 결과를 돌려준다. 하나라도 다르면 `409 CARD_PAYMENT_CONFLICT`다. 기한이나 예약상태는 그다음에 보므로, 응답을 못 받은 화면이 나중에 다시 보내도 처음 결과를 받는다.
2. 새 승인은 결제 키의 해시로 잠금을 더 얻고 회원 인증이나 비회원 조회 토큰을 다시 확인한다. 만료됐거나 닫힌 주문이면 `409 CARD_PAYMENT_EXPIRED`다. `expiresAt`과 같은 초까지는 받는다(초 미만은 버린다).
3. 예약상태·수단·기한과 다시 계산한 종류·금액이 주문과 맞지 않으면 주문을 닫고 `409 CARD_PAYMENT_NOT_PAYABLE`이다. 닫은 상태는 커밋한 뒤 오류를 돌려준다.
4. 보낸 `amount`가 주문 금액과 다르거나 다른 주문에 쓴 `paymentKey`면 `409 CARD_PAYMENT_CONFLICT`다. 주문은 준비 상태로 둔다.
5. 시험용 키가 없거나 맞지 않으면 `409 CARD_PAYMENT_UNAVAILABLE`이고 주문은 준비 상태로 둔다. 키를 확인한 뒤에만 승인 중으로 바꿔 커밋하고, 업체에 승인을 요청해 결과를 반영한다(1.7.4).

**응답 `data`** — `CardPaymentResult`. 승인이 거절돼도 요청은 처리된 것이라 200이고 `status`로 구분한다 [제안].

| 칸 | 형식 | 설명 |
|---|---|---|
| `orderId` | 문자열 | |
| `status` | 코드 | [카드 주문 상태](../user-flow.md#421-카드-주문과-카드-취소의-상태). `APPROVED`면 입금까지 기록됐다 |
| `paymentType`, `amount` | 코드, 금액 | 주문의 종류와 금액 |
| `approvedAt` | 날짜+시각? | 승인 시각. 승인 전이면 `null` |
| `paymentStatus` | 코드 | 지금 예약의 결제상태(1.4) |

```json
{ "orderId": "5b0c7c1e-8f0a-4a52-9d0e-2f1f6c1f7a11", "status": "APPROVED", "paymentType": "DEPOSIT", "amount": 250000, "approvedAt": "2026-11-24T10:05:21+09:00", "paymentStatus": "DEPOSIT_PAID" }
```

### C-13 카드 결제 결과 — `GET …/card-payments/{orderId}`

**서버** · 승인 응답을 못 받았거나 `CONFIRMING`·`CHECK_REQUIRED`일 때 이 주문을 시작한 화면이 결과를 다시 읽는다. 주문번호를 모르는 화면(새로 연 상세)은 예약 상세를 다시 읽어 `cardPayment.state`를 본다. 응답은 `CardPaymentResult`다. 저장된 값만 읽고 업체를 부르지 않는다.

### C-14 취소 요청 — `POST /api/reservations/{reservationNo}/cancel-request`

| 화면 | C-14 |
|---|---|
| 권한 | 본인 — 조회 확인(1.2)한 사람 |
| 상태 | 명세 [보류: 사이트에서 취소를 계속 받을지가 정해질 때까지 만들지 않는다. requirements.md 4.3] |

**하는 일·업무 규칙**
- 고객이 취소를 **요청**한다. 취소가 끝난 것이 아니다 — 담당자가 수수료·환불액을 정하고 처리한다(A-35).
- 예약상태를 `CANCEL_REQUESTED`로 바꾸고 **서버의 지금 시각을 `cancelRequestedAt`에 기록한다.** 업무시간 밖에 들어와도 접수 시각은 그대로다 [가정]. 사유는 `cancelReason`에, 상태 이력(`CUSTOMER`)에 남긴다.
- 좌석은 담당자가 취소를 처리할 때까지 그대로 잡고 있다(1.6).
- `status`가 `REQUESTED`·`CONFIRMED`가 아니면 `409`다(이미 취소 요청 중이거나 끝난 예약). 두 번 누르거나 두 탭에서 눌러도 접수 시각이 바뀌지 않는다.
- 취소 요청을 되돌리는 것(철회)은 고객 화면에 두지 않는다. 담당자에게 전화한다 [가정].

**요청**

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `reservationNo` (주소) | 문자열 | ✓ | 예약번호 |
| `X-Reservation-Token` (머리글) | 문자열 | ✓ | `accessToken` |
| `reason` (본문) | 문자열 | ✓ | 취소 사유. 앞뒤 빈칸을 지우고 1–500자. 줄바꿈은 1자로 센다(`\r\n`은 `\n` 하나로 본다) [가정] |

```json
{ "reason": "가족 일정이 바뀌어 여행을 갈 수 없게 됐습니다." }
```

**응답 `data`**: `CancelRequestResult`

| 칸 | 형식 | 설명 |
|---|---|---|
| `reservationNo` | 문자열 | |
| `status` | 코드(`CANCEL_REQUESTED`) | |
| `cancelRequestedAt` | 날짜+시각 | 접수 시각 |

```json
{
  "reservationNo": "IE-261124-K7M3Q9",
  "status": "CANCEL_REQUESTED",
  "cancelRequestedAt": "2026-11-24T14:05:31+09:00"
}
```

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 400 | `INVALID_INPUT` | 사유가 비었거나 500자를 넘었다 · 칸 옆에 이유를 보인다 |
| 403 | `RESERVATION_ACCESS_DENIED` | 조회 확인이 없거나 만료됐다 · 예약 조회(C-12)로 보낸다 |
| 409 | `RESERVATION_INVALID_STATUS` | 취소 요청을 할 수 없는 상태다 · 메시지를 보이고 예약 상세로 보낸다 |

## 3. 관리자 화면 명세

### A-30 예약 목록 — `GET /api/admin/reservations`

| 화면 | [A-30 예약 목록](../ui/admin.md#a-30-예약-목록) |
|---|---|
| 권한 | 관리자(`ADMIN`, A-01 로그인 세션) |
| 상태 | 서버 |

**하는 일·업무 규칙**

- 고객 신청(C-10)을 저장하면 A-30 기본 목록에 같은 예약번호가 `REQUESTED`(예약접수), `UNPAID`(입금대기), `WEB`(고객 신청)으로 표시된다. 목록은 예약 한 건을 한 행으로 돌려준다.
- 관리자 목록은 상품 노출 여부·판매 상태와 관계없이 저장된 예약을 조회한다. 서로 다른 필터와 검색어 조건을 모두 만족해야 한다. 같은 이름으로 여러 값을 받은 필터는 그중 하나에 맞으면 된다. 페이지의 전체 건수와 쪽 수는 이 조건을 적용한 결과로 센다.
- 신청 시각은 서버가 기록한 `requestedAt`을 쓰고 화면에서 경과 시간을 표시한다. 표의 인원은 성인·아동·유아 인원 합계이며, 총액은 저장된 `totalAmount`를 쓴다.
- 예약자 휴대폰은 서버에서 가려서 돌려준다(1.3). 응답은 목록에 필요한 값으로 한정한다. 관리자 상세(A-31)에서 예약을 식별할 때는 행의 `id`를 쓴다.
- 결제상태 표시와 필터에는 예약 표의 `payment_status`를 쓴다. 입금 기록이 없는 새 예약도 `UNPAID`로 조회된다. 입금자명 검색은 아직 만들지 않았다.
- [미확정] 대시보드(A-02)의 입금 기한 경과·잔금 기한 임박에서 A-30을 여는 경우의 필터는 A-02 명세를 정할 때 함께 맞춘다. 이 명세에는 입금·잔금 기한 필터가 없다.

**요청** (주소 뒤 값, 본문 없음)

| 이름 | 형식 | 필수 | 설명 |
|---|---|---|---|
| `q` | 문자열 | | 예약번호·예약자명·휴대폰 중 검색어가 들어 있는 칸이 하나라도 있으면 찾는다. 휴대폰의 검색어 조건은 아래 규칙을 따른다 |
| `status` | 코드 | | 예약상태(1.4). 여러 값은 같은 이름을 반복해서 보낸다 |
| `paymentStatus` | 코드 | | 결제상태(1.4). 여러 값은 같은 이름을 반복해서 보낸다 |
| `productId` | 정수 | | 상품 `id` |
| `departureDateFrom`, `departureDateTo` | 날짜 | | 출발일 범위 |
| `requestedAtFrom`, `requestedAtTo` | 날짜 | | 신청일 범위. 한국 날짜 기준으로 조회한다 |
| `channel` | 코드(`WEB`·`PHONE`·`EMAIL`·`KAKAO`·`NAVER`·`VISIT`) | | 예약 경로([erd.md](../erd.md) 3.7). 여러 값은 같은 이름을 반복해서 보낸다. 고객 신청은 `WEB`이다 |
| `page`, `size` | 정수 | | `page`는 0부터, 기본 `0`. `size`는 1–100, 기본 `20` ([README.md](README.md) 3.5). 범위를 벗어난 값의 처리는 아래 규칙을 따른다 |

- 검색어는 앞뒤 빈칸을 지우고, 빈 값은 조건을 생략한 것으로 본다. [가정] 예약번호·이름은 대소문자를 가리지 않고 포함 검색한다. 휴대폰은 검색어가 숫자·공백·하이픈으로만 이루어진 경우 공백과 하이픈을 뺀 숫자로 저장된 번호를 포함 검색한다. 입금자명 검색을 추가할 때는 정정되지 않은 입금 기록에서 찾는다. 여러 입금 기록이 일치해도 예약은 한 행으로 표시한다.
- 날짜 범위는 `YYYY-MM-DD`로 받고 한쪽만 보낼 수 있다.
  출발일 범위는 시작일과 종료일을 모두 포함한다.
  신청일은 한국 시간 기준으로 `requestedAtFrom` 당일 00:00부터 포함하고,
  `requestedAtTo` 다음 날 00:00부터는 제외한다.
- 여러 예약상태를 함께 찾으려면 `status=REQUESTED&status=CANCEL_REQUESTED`처럼 보낸다. `paymentStatus`, `channel`에도 같은 방식을 쓴다.
- 쪽 값은 관리자 상품 목록(A-10)과 같은 `Pageable` 방식으로 읽는다. 예를 들어 `page=-1`은 `0`, `size=500`은 `100`으로 읽는다.
- [가정] 목록은 `requestedAt` 내림차순, 같은 시각이면 `id` 내림차순으로 고정한다. 요청에 `sort`가 있으면 `400 INVALID_INPUT`을 돌려준다.

**응답 `data`**: `PagedModel<AdminReservationListItem>`

| 칸 | 형식 | 설명 |
|---|---|---|
| `id` | 정수 | 관리자 상세(A-31)에 쓰는 예약 `id` |
| `reservationNo` | 문자열 | 고객에게 발급한 예약번호 |
| `requestedAt` | 날짜+시각 | 신청 시각(`+09:00`) |
| `productName` | 문자열 | 상품명 |
| `departureDate` | 날짜 | 출발일 |
| `bookerName` | 문자열 | 예약자 이름 |
| `bookerPhone` | 문자열 | 서버에서 가린 휴대폰 번호 |
| `paxAdult`, `paxChild`, `paxInfant` | 정수 | 신청 인원. 각각 성인·아동·유아 |
| `totalAmount` | 금액 | 예약 총액(원 단위 정수) |
| `status` | 코드 | 예약상태(1.4) |
| `paymentStatus` | 코드 | 예약 표에 저장된 결제상태(1.4) |
| `channel` | 코드 | 예약 경로 |

응답의 `data` 예시다. 결과가 없으면 `200`으로 응답하고 `content`는 `[]`이다.

```json
{
  "content": [
    {
      "id": 7,
      "reservationNo": "IE-261124-K7M3Q9",
      "requestedAt": "2026-11-24T10:00:12+09:00",
      "productName": "제주 동쪽 오름과 우도 3일",
      "departureDate": "2026-12-24",
      "bookerName": "김이음",
      "bookerPhone": "010-****-5678",
      "paxAdult": 2,
      "paxChild": 0,
      "paxInfant": 1,
      "totalAmount": 1028000,
      "status": "REQUESTED",
      "paymentStatus": "UNPAID",
      "channel": "WEB"
    }
  ],
  "page": { "size": 20, "number": 0, "totalElements": 1, "totalPages": 1 }
}
```

**오류** (화면이 따로 처리하는 것만)

| 상태 | 코드 | 언제 · 화면이 하는 일 |
|---|---|---|
| 400 | `INVALID_INPUT` | 필터 형식이나 값이 틀리거나, 날짜 시작값이 종료값보다 늦거나, `sort`를 보냈다. `fieldErrors`에 있는 이유를 해당 입력에 표시한다 |

로그인·권한 오류는 [공통 규칙 3.3](README.md#33-응답)을 따른다.

### A-31 관리자 예약 상세 — `GET /api/admin/reservations/{id}`

**서버** · 관리자 세션. 목록(A-30)의 예약 `id`를 쓴다. 쓰기 요청에는 공통 CSRF 머리글을 붙인다. 상세 조회와 변경 결과는 공통 응답의 `data`에 담는다.

**응답 `data` — `AdminReservationDetailResponse`**

`GET /api/admin/reservations/{id}`. 본문 없이 호출한다. 성공은 200, 없는 예약은 `404 RESERVATION_NOT_FOUND`다.

| 응답 칸 | 값과 쓰임 |
|---|---|
| `id`, `reservationNo`, `channel`, `requestedAt`, `confirmedAt` | 내부 ID·예약번호·신청 경로·시각. 확정 전 `confirmedAt`은 null |
| `status`, `paymentStatus`, `paymentPlan`, `paymentMethod` | 1.4·1.5의 예약상태·결제상태·결제 방식·결제 수단 |
| `departure` | `id`, `productId`, `productName`, `departureDate`, `returnDate`, `status`, `maxPax`, `reservedPax`. 최대 인원 미지정은 null, 확보한 좌석은 대리 등록 포함. 최대 20석에 18석을 잡고 있으면 두 값은 20과 18 |
| `infantOccupiesSeat` | 참/거짓. 서버가 좌석 계산에 쓰는 현재 사이트 설정값. 설정이 없을 때의 기본값은 `true` [가정]이다([표 설계 5.2](../erd.md#52-예약인원과-초과-예약-막기)). A-34는 이 값이 참일 때만 성인·아동 수에 유아 수를 더해 수정 전후의 점유 좌석을 각각 구한다 |
| `paxAdult`, `paxChild`, `paxInfant`, `travelers[]` | 인원과 여행자별 `ageType`, `name`, `birthDate`, `gender`, `phone`, `email`(선택, null 가능), `price` |
| `bookerName`, `bookerPhone`, `bookerEmail`, `customerRequest` | 담당자가 업무에 쓰는 상세 화면에서만 연락처 전체를 보낸다(1.3) |
| `cashReceiptRequested` | 저장된 현금영수증 신청 여부. 화면에서 `true`는 「신청」, `false`는 「미신청」, `null`은 「기록 없음」으로 표시한다 |
| `totalAmount`, `depositAmount`, `depositDueAt`, `balanceDueAt`, `options[]` | 금액·기한과 신청 시점 옵션. `FULL`의 잔금 기한은 null. 1인실 옵션은 저장한 `name`, `qty`, `price`, `amount`를 반환한다. 이미 총액에 포함돼 있다 |
| `paidAmount`, `balanceAmount`, `payments[]` | 실제 받은 돈(정정분 제외, 추가요금 포함), 남은 잔금(0원 이상, 추가요금 제외), 입금 이력. 각 행에는 `id`, `paymentType`, `amount`, `depositorName`, `paidAt`, `voidedAt`, `voidReason`을 담는다. 정정한 행도 이력에 표시한다. 카드 입금은 `depositorName`이 null이고 `paidAt`이 승인 시각이다 |
| `cardPayments[]` | 승인을 시작한 카드 주문과 재조회 기록. 아래의 카드 주문 설명을 따른다 |
| `statusHistory[]`, `memos[]` | 이력은 `field`, `fromValue`, `toValue`, `changedByType`, `changedById`, `changedByName`, `reason`, `createdAt`. 메모는 `id`, `adminId`, `adminName`, `content`, `createdAt`. 첫 이력의 이전 값과 시스템·고객 변경의 관리자 번호는 null |
| `cancelPolicyHtml` | 직접 취소 시 수수료를 정할 때 참고할 상품 규정. 미등록은 null |

목록 값이 없으면 빈 배열을 보낸다. 담당자 메모와 정정된 입금 내역은 관리자용이다. 1인실 옵션은 신청 시점의 저장값(`RESERVATION_OPTION`)을 `options`로 돌려주며 선택하지 않았으면 `[]`이고 `optionId`는 내보내지 않는다. 메모 쓰기는 이번에 만들지 않아(#357) 지금 `memos`는 늘 빈 배열이다.

[가정] 이력·메모는 최신순(같은 시각은 ID 역순), 입금은 입금일시 최신순(같으면 ID 역순), 여행자는 C-13의 순서다. 요청사항·기존 입금의 입금자명·정정 전 사유와 시각은 null일 수 있다. 관리자 이름은 관리자 이력·메모와 카드 주문의 재조회 기록에만 포함한다.

```json
{
  "id": 42, "reservationNo": "IE-261208-K7M3Q9", "channel": "WEB", "requestedAt": "2026-12-08T10:00:00+09:00", "confirmedAt": null,
  "status": "REQUESTED", "paymentStatus": "UNPAID", "paymentPlan": "FULL", "paymentMethod": "BANK_TRANSFER",
  "departure": { "id": 302, "productId": 3, "productName": "예시 여행", "departureDate": "2026-12-22", "returnDate": "2026-12-22", "status": "OPEN", "maxPax": 20, "reservedPax": 18 },
  "infantOccupiesSeat": true, "paxAdult": 1, "paxChild": 0, "paxInfant": 0,
  "travelers": [{ "name": "김이음", "ageType": "ADULT", "birthDate": "1990-01-01", "gender": "FEMALE", "phone": "01000000000", "email": null, "price": 100000 }],
  "bookerName": "김이음", "bookerPhone": "01000000000", "bookerEmail": "sample@example.com", "customerRequest": null, "cashReceiptRequested": false,
  "totalAmount": 100000, "depositAmount": 30000, "depositDueAt": "2026-12-10T10:00:00+09:00", "balanceDueAt": null, "options": [],
  "paidAmount": 0, "balanceAmount": 100000, "payments": [], "cardPayments": [], "memos": [], "cancelPolicyHtml": null,
  "statusHistory": [{ "field": "STATUS", "fromValue": null, "toValue": "REQUESTED", "changedByType": "CUSTOMER", "changedById": null, "changedByName": null, "reason": null, "createdAt": "2026-12-08T10:00:00+09:00" }]
}
```

**카드 주문** — `cardPayments[]`는 승인 시작 시각이 최신인 순서로 보낸다(같은 시각은 ID 역순). 준비(`READY`)와 만료(`EXPIRED`) 주문은 포함하지 않는다. 무통장입금이면 빈 배열이다. 결제 식별값(`paymentKey`)과 재시도 키(`requestId`)는 보내지 않는다.

| 항목 | 내용 |
|---|---|
| `orderId`, `paymentType`, `amount` | 주문번호, 결제 구분(`DEPOSIT`·`BALANCE`·`FULL`), 요청 금액 |
| `status`, `confirmStartedAt` | 주문 상태(`CONFIRMING`·`CHECK_REQUIRED`·`APPROVED`·`FAILED`), 승인 시작 시각 |
| `approvedAt`, `resultCode` | 승인 시각은 `APPROVED`일 때만, 사유 코드는 `FAILED`·`CHECK_REQUIRED`일 때만 값이 있을 수 있다. 그 외에는 null이다 |
| `reconciledAt`, `reconciledByName`, `reconcileReason` | 담당자가 다시 조회한 시각, 담당자 이름, 사유. 재조회 기록이 없으면 모두 null이다 |

[제안] 실패하거나 확인이 필요한 이유는 `resultCode`에 업체 오류 코드나 아래 값으로 담는다.

- 응답이 없거나 업체 코드나 상태값이 비어 있거나 100자를 넘거나 공백이 있거나 `STORE_CHECKED_`로 시작하면 `NO_RESPONSE`로 적는다.
- 업체 상태로 실패가 확정되면 `ABORTED`·`EXPIRED`·`CANCELED`를 그대로 적는다. 이때 `EXPIRED`는 승인 요청 뒤 업체가 알려 준 사유다.
- `READY`·`IN_PROGRESS`·잔액이 남은 `CANCELED`와 알 수 없는 상태는 확인 필요로 두고 업체 상태를 그대로 적는다.
- 수단·금액이 다르거나 `WAITING_FOR_DEPOSIT` 또는 잔액이 남은 `PARTIAL_CANCELED`이면 `RESULT_MISMATCH`, 주문번호·`paymentKey`가 다르면 `OTHER_PAYMENT`, 저장에 실패하면 `SAVE_FAILED`로 적는다.
- 담당자가 시험 상점을 확인하고 거래 없음으로 끝냈으면 `STORE_CHECKED_NOT_FOUND_PAYMENT`나 `STORE_CHECKED_OTHER_PAYMENT`로 적는다([재조회](#a-31-카드-결제-재조회--post-apiadminreservationsidcard-paymentsorderidreconcile)).

`RESULT_MISMATCH`·`OTHER_PAYMENT`·`SAVE_FAILED`는 조회 실패나 중간 상태(`READY`·`IN_PROGRESS`·잔액이 남은 `CANCELED`·알 수 없는 상태)로 지우지 않는다. 이때 늦게 온 승인 거절만으로 주문을 닫지 않고, 뒤늦게 확인한 정상 승인은 1.7.6을 따라 반영한다.

### A-31 예약 상태 변경 — `PATCH /api/admin/reservations/{id}/status`

**서버(예약 확정·직접 거절·취소·여행완료·당일 되돌리기)** · 관리자 세션과 CSRF 머리글. 성공 응답 이름은 `AdminReservationStatusResponse`다.

현재 서버는 [예약 확정](https://github.com/fds213/ieum-tour-team/issues/364)과 [받은 돈이 없는 예약의 직접 거절·취소](https://github.com/fds213/ieum-tour-team/issues/386), [여행완료와 당일 되돌리기](https://github.com/fds213/ieum-tour-team/issues/394)를 처리한다. 아래 A-35 환불 양식을 연결하기 전까지는 받은 돈이 있으면 화면에 “환불 처리가 필요합니다”라고 안내하고 직접 거절·취소 요청을 보내지 않는다. 409 뒤 최신 상세를 읽지 못하면 다시 읽을 때까지 처리를 막는다.

신청과 반환은 각각 그때의 유아 좌석 설정을 읽는다. 현재 [사이트 설정(A-49)](content.md#a-49-관리자-사이트-설정-저장--put-apiadminsite-settings)에서 `infantOccupiesSeat`는 읽기 전용이며 저장 요청에 넣으면 400이다. 신청 뒤 DB에서 설정만 바꾸면 유아 수만큼 좌석이 남거나 더 풀릴 수 있다. 반환할 좌석이 점유 좌석보다 많으면 500으로 실패하고 상태·이력도 되돌린다. 편집을 허용하려면 [ERD 5.2](../erd.md#52-예약인원과-초과-예약-막기)에 따라 출발일이 지나지 않은 출발건의 점유 좌석도 함께 다시 계산해야 한다.

[행사취소(A-24)](product.md#a-24-출발건-행사취소--post-apiadmindeparturesidcancel)도 취소 시점의 설정으로 이번에 취소한 예약의 점유 좌석을 합쳐 한 번에 반환한다. 유아가 있는 예약을 받은 뒤 점유 좌석을 다시 계산하지 않고 DB 설정만 미포함에서 포함으로 바꾸면 유아 수만큼 더 반환하려 한다. 이때 합계가 출발건의 점유 좌석을 넘으면 반환에 실패해 출발건·예약·환불·이력 변경을 모두 되돌린다(공통 오류 500). 반대로 포함에서 미포함으로 바꾸면 행사취소 뒤에도 유아 수만큼 좌석이 남는다.

`PATCH /api/admin/reservations/{id}/status`. 본문의 `fromStatus`는 상세 화면에서 본 예약상태, `status`는 목표 예약상태다. 예약접수에서 확정하는 요청에만 그 화면에서 본 결제상태(`paymentStatus`)도 `fromPaymentStatus`로 보낸다. 확정할 때 이 값이 없거나 1.4의 결제상태 코드가 아니면 `400 INVALID_INPUT`이다. 직접 거절·취소 요청에서는 이 칸을 생략한다. 서버도 그 두 동작에서는 결제상태를 비교하지 않는다. 여행완료와 되돌리기 요청에서도 생략한다(아래 「여행완료」). `reason`은 앞뒤 공백을 지운 뒤 1–500자다. 처리자와 변경 시각은 서버가 기록한다.

```json
{ "fromStatus": "REQUESTED", "fromPaymentStatus": "UNPAID", "status": "CONFIRMED", "reason": "단체 담당자와 입금 일정을 확인했습니다." }
```

- `REQUESTED → CONFIRMED`는 입금 전에도 허용한다. 예약대금에 반영되는 입금이 0원이면, 곧 `paymentStatus`가 `UNPAID`(입금대기)이면 화면에서 한 번 더 확인한다. 이 금액은 [결제상태](../user-flow.md) 4.2의 입금 합계(정정하지 않은 입금에서 추가요금 `EXTRA`를 뺀 합)이고 `paidAmount`와 다르다. 예를 들어 추가요금 5,000원만 받은 예약은 `paidAmount`가 5,000원이어도 입금대기이므로 확인한다. 예약확정만으로 결제상태가 바뀌지 않는다.
- 확정할 때는 A-32 입금 등록·정정과 같은 예약 행을 잠근 뒤, 같은 트랜잭션에서 현재 예약상태·결제상태를 `fromStatus`·`fromPaymentStatus`와 각각 비교한다. 하나라도 다르면 `409 RESERVATION_INVALID_STATUS`로 끝내고 상태와 이력을 그대로 둔다. 예를 들어 상세를 연 뒤 입금을 정정해 `REQUESTED`는 같고 `DEPOSIT_PAID → UNPAID`만 바뀌어도 충돌이다. 화면은 상세를 다시 읽고 여전히 확정할 수 있으면 최신 결제상태로 판단한다. 입금대기면 확인 창을 띄워 담당자가 동의한 뒤에만 새 값으로 다시 제출한다. 충돌한 요청은 자동으로 재전송하지 않는다.
- 직접 거절·취소는 A-24 행사취소와 같은 순서로 잠근다. 예약에서 잠금 없이 `departure_id`만 읽고, 상품의 `DepartureSeatService.lockDeparture(long departureId)`로 출발건을 먼저 잠근 다음 예약을 잠근다. 이 메서드는 예약 쪽이 연 트랜잭션에서 실행되며(`MANDATORY`) 반환값은 없다. 출발건이 없으면 요청은 `404 DEPARTURE_NOT_FOUND`로 끝난다. 좌석을 풀 때도 같은 트랜잭션에서 상품의 `releaseSeats`를 호출한다. 메서드 이름과 형식은 [출발건 잠금 메서드 제안](https://github.com/fds213/ieum-tour-team/issues/253#issuecomment-7573888249)에서 확정한다.
- 직접 거절은 `REQUESTED → REJECTED`, 직접 취소는 `REQUESTED/CONFIRMED → CANCELLED`다. 실제 받은 돈 `paidAmount`(정정분 제외, 추가요금 포함)가 양수면 A-31에서 바로 A-35 양식을 열고, 담당자가 예약 상태 변경과 환불을 한 번에 제출한다. 추가요금 5,000원만 받은 예약도 여기에 해당한다. 0원이면 A-31에서 이 PATCH를 보낸다.
- 직접 거절·취소 요청을 받으면 출발건 → 예약 순서로 잠근 뒤 `fromStatus`와 허용 전이를 먼저 확인하고 받은 돈을 다시 읽는다. 받은 돈이 양수면 상태·이력·좌석을 그대로 두고 `409 RESERVATION_REFUND_REQUIRED`를 돌려준다. 화면은 상세를 다시 읽는다. 여전히 해당 거절·취소가 가능하고 받은 돈이 양수면 A-35 양식을 열어 최신 `status`와 `paidAmount`를 각각 `fromStatus`와 `expectedPaidTotal`에 쓴다. 담당자가 수수료와 환불액을 확인하고 직접 제출한다. 양식의 요청 칸은 [A-35 환불 등록](#a-35-직접-취소거절과-환불-등록--post-apiadminreservationsidrefunds)에 있다. 해당 전이를 할 수 없거나 받은 돈이 다시 0원이면 최신 상세에서 가능한 동작을 다시 고른다.
- 카드 예약을 직접 거절·취소할 때는 전이를 확인한 다음 받은 돈을 읽기 전에 카드 주문을 잠근다. 승인 중이거나 확인이 필요한 주문이 있으면 `409 CARD_PAYMENT_IN_PROGRESS`로 끝내고 상태·이력·좌석을 그대로 둔다. 준비만 한 주문은 거절·취소와 같은 트랜잭션에서 닫는다(1.7.5).
- 받은 돈이 0원이고 거절·취소가 가능하면 한 트랜잭션에서 예약상태를 바꾸고 상품의 좌석 풀기 메서드를 한 번 부른 뒤 관리자 이력에 사유를 남긴다. 이 사유는 고객에게 보이는 취소 사유와 구분한다. 이 PATCH에서 허용하는 전이는 위의 확정·직접 거절·직접 취소와 아래 여행완료·되돌리기뿐이다. [상태 전이표](../user-flow.md)의 취소요청 처리·철회를 이 주소로 요청하면 `409 RESERVATION_INVALID_STATUS`다.
- 성공은 200. 예를 들어 확정 뒤 `data`는 `{"id":42,"status":"CONFIRMED","paymentStatus":"UNPAID"}`다. 화면은 상세를 다시 읽는다. 입력 오류는 `400 INVALID_INPUT`, 없는 예약은 `404 RESERVATION_NOT_FOUND`다. 잠근 뒤 예약상태가 `fromStatus`와 다르거나 허용되지 않은 전이여도 `409 RESERVATION_INVALID_STATUS`로 끝내고 최신 상세를 보여 준다.

**여행완료 `CONFIRMED → COMPLETED`**

여행이 끝난 예약을 관리자가 예약 상세에서 한 건씩 닫는다([#357](https://github.com/fds213/ieum-tour-team/issues/357)). 신청을 그만 받는 예약 마감(출발건의 `bookingDeadline`)과는 별개다.

```json
{ "fromStatus": "CONFIRMED", "status": "COMPLETED", "reason": "귀국을 확인했습니다." }
```

- **조건**: 잠근 뒤 읽은 값이 아래를 모두 만족해야 한다. 하나라도 어긋나면 `409 RESERVATION_INVALID_STATUS`이고 아무것도 저장하지 않는다.
  - 예약상태가 `CONFIRMED`다. 귀국일이 된 예약접수(`REQUESTED`)는 먼저 확정하고, 취소요청(`CANCEL_REQUESTED`)은 먼저 처리한다.
  - 결제상태가 `PAID`다. 예약 표의 `payment_status`를 읽는다. 입금 등록·정정(A-32)이 입금 변경과 결제상태 갱신을 같은 예약 잠금과 트랜잭션에서 처리하므로 입금을 다시 합산하지 않는다. 잔금이 남았으면 A-32로 입금을 기록해 `PAID`가 된 뒤 처리한다. 총액이 0원인 예약은 낼 돈이 없어 입금 없이 `UNPAID`로 남으므로 `UNPAID`여도 받는다.
  - 출발건의 귀국일(`return_date`)이 서버 시계의 한국 날짜로 오늘이거나 오늘보다 앞이다. 날짜는 잠근 뒤에 판단한다. 귀국일이 2026-12-20이면 2026-12-20 00:00(`+09:00`)부터 처리할 수 있다.
  - 출발건이 행사취소(`CANCELLED`)가 아니다. 행사취소는 소속 예약을 모두 취소하므로 정상 흐름에서는 생기지 않는다.
- **잠금**: 직접 거절·취소, 행사취소(A-24)와 같은 순서다. 예약에서 잠금 없이 `departure_id`만 읽고 `DepartureSeatService.lockDeparture`로 출발건을 잠근 다음 예약을 잠근다. 귀국일과 출발건상태는 잠근 뒤 예약 쪽 조회로 읽는다. 출발건 수정(A-21)이나 행사취소가 겹쳐도 바뀌기 전 값으로 판단하지 않는다.
- **행사취소와 겹칠 때**: 출발일과 귀국일이 같은 상품은 그날 여행완료와 행사취소가 모두 가능하다. 출발건 잠금을 먼저 잡은 쪽만 처리된다. 행사취소가 먼저면 예약이 `CANCELLED`라 여행완료가 409다. 여행완료가 먼저면 행사취소가 전체를 되돌리고 `409 DEPARTURE_INVALID_STATUS`로 끝난다([product.md](product.md) A-24). 이때 행사를 취소해야 하면 아래 되돌리기를 먼저 한다.
- **출발건 날짜를 미룰 때**: 출발일이 오늘인 출발건은 A-21이 출발일·귀국일 변경을 예약 상태와 상관없이 `409 DEPARTURE_NOT_EDITABLE`로 거절한다([product.md](product.md) 「A-21 출발일 수정」, #382). 그래서 귀국일이 미래인 여행완료 예약은 생기지 않는다. 출발 당일에 일정을 미뤄야 하면 여행완료 예약이 있을 때 그날 안에 먼저 되돌리고, 행사취소(A-24)한 뒤 새 출발건을 등록한다. 되돌리지 않으면 여행완료 예약이 남아 행사취소가 409다(「행사취소와 겹칠 때」).
- **바뀌는 것**: 예약상태와 상태 이력 한 건(`STATUS`, `CONFIRMED → COMPLETED`, 관리자, 사유)이다. 결제상태·`confirmedAt`·좌석은 그대로다. 여행완료도 좌석을 잡는 예약으로 센다([erd.md](../erd.md) 5.2). 여행완료 시각은 이 이력의 `createdAt`으로 본다.
- **처리한 뒤**: 직접 취소와 A-35 환불 등록은 `409 RESERVATION_INVALID_STATUS`다. A-32의 새 입금 등록과 아직 정정하지 않은 입금의 정정은 `409 PAYMENT_NOT_EDITABLE`이다. 이미 저장한 입금을 같은 요청 키로 다시 보냈을 때처럼 그보다 먼저 확인하는 경우는 A-32 그대로다.

**여행완료 되돌리기 `COMPLETED → CONFIRMED`**

잘못 처리한 여행완료를 관리자만 예약확정으로 되돌릴 수 있다.

```json
{ "fromStatus": "COMPLETED", "status": "CONFIRMED", "reason": "다른 예약을 잘못 눌러 되돌립니다." }
```

- **조건**: 잠근 뒤 읽은 값이 아래를 모두 만족해야 한다. 하나라도 어긋나면 `409 RESERVATION_INVALID_STATUS`이고 아무것도 저장하지 않는다. 잠금은 여행완료와 같은 순서다.
  - 예약상태가 `COMPLETED`다.
  - 여행완료한 날이 서버 시계의 한국 날짜로 오늘이다. 여행완료한 날은 가장 최근 여행완료 이력(`STATUS`, `CONFIRMED → COMPLETED`)의 `createdAt`을 한국 날짜로 바꾼 값이다. 여행완료를 되돌린 뒤 다시 여행완료했으면 첫 이력이 아니라 다시 여행완료한 이력으로 본다. 그 이력이 없으면 받지 않는다. 귀국일로 세지 않는다. 귀국일이 2026-12-20인 예약을 2026-12-22 15:00에 여행완료했으면 2026-12-22 23:59:59(`+09:00`)까지 되돌릴 수 있고 2026-12-23 00:00부터는 409다.
- 기한은 당일에 잘못 누른 것을 바로잡는 데까지만 연다. 오래된 여행완료 예약의 취소·환불과 입금 정정이 다시 열리지 않게 하기 위해서다. 다음 날부터 알게 된 잘못을 고치는 기능은 이번에 두지 않는다.
- 상태 이력 한 건(`COMPLETED → CONFIRMED`, 관리자, 사유)을 남긴다. 결제상태·`confirmedAt`·좌석은 그대로다. 확정(`REQUESTED → CONFIRMED`)과 달리 `fromPaymentStatus`를 받지 않고 입금 전 확인 창도 띄우지 않는다.
- 되돌린 예약은 예약확정과 같다. 취소·환불과 입금 정정을 다시 할 수 있다.

여행완료와 되돌리기의 성공은 200이다. 여행완료 뒤 `data`는 `{"id":42,"status":"COMPLETED","paymentStatus":"PAID"}`다. 화면은 상세를 다시 읽는다. `409 RESERVATION_INVALID_STATUS`를 받으면 상세를 다시 읽고 단추를 다시 판단한다. 자동으로 다시 보내지 않는다.

[예약·환불 담당자 합의](https://github.com/fds213/ieum-tour-team/issues/256#issuecomment-7570563710) · [관리자 화면 설계](../ui/admin.md) · [예약·결제 상태 전이](../user-flow.md) · [표 설계](../erd.md)

### A-31 카드 결제 재조회 — `POST /api/admin/reservations/{id}/card-payments/{orderId}/reconcile`

**서버** · 관리자 세션과 CSRF 머리글. 승인 중이거나 확인이 필요한 주문을 담당자가 바로 다시 조회한다.

본문에는 아래 동작 가운데 하나를 보낸다.

```json
{ "action": "CHECK", "reason": "고객이 결제창을 닫았다고 해서 다시 확인합니다." }
```

```json
{ "action": "CANCEL_UNMATCHED", "reason": "주문 금액과 다르게 승인돼 취소합니다." }
```

```json
{ "action": "CLOSE_NOT_FOUND", "storeChecked": true, "reason": "시험 상점에 이 주문번호의 거래가 없습니다." }
```

| `action` | 하는 일 |
|---|---|
| `CHECK` | 업체에 조회하고 1.7.6의 표대로 결말을 정한다 |
| `CANCEL_UNMATCHED` [제안] | 조회한 거래가 우리 주문과 같지만 수단·금액 등이 달라 입금에 넣을 수 없을 때, 남은 금액 전부를 업체에 취소 요청한다. 순서는 아래 「맞지 않는 승인 취소」를 따른다. 취소를 시작한 주문은 그 뒤 어떤 결과로도 입금에 넣지 않는다. |
| `CLOSE_NOT_FOUND` | 승인을 시작한 지 한 시간이 지났고 이번 조회에서 업체가 거래 없음(HTTP 404와 `NOT_FOUND_PAYMENT`)이나 다른 주문의 거래(`OTHER_PAYMENT`)로 답할 때 실패로 끝낸다. 담당자는 먼저 시험 상점의 거래내역에 이 주문번호로 승인된 거래가 없는지 보고, 확인했다는 값(`storeChecked`)을 함께 보낸다. 이 길이 없으면 그 예약의 취소와 같은 출발건의 행사취소가 계속 막힌다 |

- `action`과 `reason`(앞뒤 공백을 지운 뒤 1–500자)은 필수다. 조건에 맞지 않는 `CANCEL_UNMATCHED`·`CLOSE_NOT_FOUND`는 `CHECK`와 같게 처리한다. 예를 들어 값이 모두 맞는 승인은 취소하지 않고 입금으로 반영한다. 담당자가 승인 완료로 직접 바꿀 수는 없다.
- `CLOSE_NOT_FOUND`에는 `storeChecked`도 필수이고 `true`만 받는다. 없거나 `false`이거나 문자열·숫자이면 `400 INVALID_INPUT`이다. 이때는 업체를 부르지 않고 주문과 기록도 바꾸지 않는다. 다른 동작에서는 이 값을 보지 않는다.
- 담당자가 적은 사유는 우리 기록에만 남긴다. `CANCEL_UNMATCHED`로 업체에 보내는 취소 사유에는 승인 때 만든 무작위 요청번호만 넣는다.
- 가상계좌로 잘못 승인돼 입금까지 처리된 거래는 환불 계좌가 있어야 API로 취소된다. 이때는 [시험 상점의 테스트 결제내역](https://docs.tosspayments.com/guides/v2/get-started/environment)에서 취소한 뒤 `CHECK`로 다시 조회한다.
- 조회를 마치면 사유·관리자·시각을 주문에 기록한다. 조회에 실패해도 기록은 남긴다. 주문 상태는 1.7.6대로 아직 끝나지 않았을 때만 바꾼다.
- 거래 없음으로 끝낸 주문은 `resultCode`에 `STORE_CHECKED_NOT_FOUND_PAYMENT`(거래 없음)나 `STORE_CHECKED_OTHER_PAYMENT`(다른 주문의 거래)를 적는다. 시험 상점을 확인하고 끝냈다는 뜻이고, 누가·언제·왜는 끝낸 담당자의 재조회 기록에 남는다. 먼저 출발한 다른 조회가 늦게 끝나도 이 기록은 바꾸지 않는다. `CHECK`와 같게 처리했거나 다른 이유로 끝난 주문에는 이 코드를 적지 않는다.
- 승인을 시작하지 않은 준비 주문, 승인을 시작한 지 2분이 안 된 승인 중 주문, 이미 끝난 주문이면 업체를 부르지 않고 기록도 남기지 않은 채 지금 상태를 돌려준다. 확인 필요 주문은 바로 조회한다.
- 성공은 200이고 응답은 `CardPaymentResult`다. 화면은 상세를 다시 읽는다. 없는 예약은 `404 RESERVATION_NOT_FOUND`, 없거나 다른 예약의 주문은 `404 CARD_PAYMENT_NOT_FOUND`, 키 문제는 `409 CARD_PAYMENT_UNAVAILABLE`이다.

**맞지 않는 승인 취소(`CANCEL_UNMATCHED`)** [제안] — 동시에 누른 요청과 응답을 받지 못한 요청은 [A-35 테스트 카드 취소](#a-35-테스트-카드-취소--post-apiadminrefundsidcard-cancellations)와 같은 방법으로 다룬다. 처리권은 한 요청만 잡고, 다시 보내기 전에 항상 조회한다. 분명한 거절을 저장했을 때만 재시도 키를 바꾼다. 주문에는 A-35의 취소 건처럼 취소 시작 시각(이어받거나 분명한 거절을 저장할 때 갱신)과 재시도 키의 기준 시각을 따로 남긴다. 그 키로 처음 보내기 직전에 조회한 업체 잔액(`unmatched_cancel_balance`)도 남긴다.

1. 잠금 없이 주문을 읽는다. 위 줄에서 업체를 부르지 않는 주문이거나 취소를 시작한 지 5분이 안 됐으면 업체를 부르지 않고 기록도 남기지 않은 채 지금 상태를 돌려준다. 아니면 업체에 조회한다. 결과가 1.7.6 표에서 담당자가 취소하는 줄(같은 거래지만 입금에 넣을 수 없음)이 아니거나 기준 시각부터 15일이 지났으면 취소를 보내지 않고 `CHECK`와 같게 처리한다. 취소를 이미 시작한 주문은 같은 거래에 남은 금액이 있으면 값이 맞는 `DONE`도 그 줄로 본다. 예를 들어 업체에서 이미 전액 취소(1.7.6)를 확인했다면 실패로 끝나고, 조회에 실패했거나 아직 `IN_PROGRESS`이면 취소를 시작하지 않는다. A-35와 달리 처리권보다 조회를 먼저 하는 것은 값이 모두 맞는 승인에 취소 시작 시각이 남아 입금으로 반영하지 못하게 되는 일을 막기 위해서다.
2. 예약 → 주문 순으로 잠그고 1번의 확인을 다시 한다. 모두 맞으면 처리권을 잡는다. 1번 조회 결과를 1.7.6대로 저장하고(확인 필요), 취소 시작 시각을 지금으로 바꾸고, 기준 시각이 비었으면 같은 값으로 채우고, 1번에서 조회한 업체 잔액과 사유·관리자·시각을 기록해 한 번에 커밋한다. 동시에 온 요청 가운데 하나만 이 단계를 지나고, 나머지는 지금 상태를 돌려준다. 주문에는 취소 처리 중 상태가 따로 없어, 결과를 모른 채 끝난 요청도 시작한 지 5분이 지나야 이어받는다.
3. 잠금 없이 업체에 취소를 요청한다. 취소 사유에는 승인 때 저장한 요청번호만 넣는다. [금액을 보내지 않으면](https://docs.tosspayments.com/reference) 일부 취소된 거래도 남은 금액을 모두 취소한다.
   - 같은 키로 다시 보낼 때는 우리 요청번호나 끝나지 않은 취소가 취소 내역에 없고, 이번에 조회한 잔액이 저장한 잔액과 같아야 한다. 예를 들어 90,000원을 보고 첫 취소를 보낸 뒤 조회한 잔액이 70,000원이면 보내지 않는다. 첫 조회에서 이미 70,000원이었고 지금도 70,000원이면 다시 보낸다. 서버와 업체의 시계가 다를 수 있어 취소된 시각으로는 판단하지 않는다.
   - 취소의 [재시도 키](https://docs.tosspayments.com/reference/using-api/authorization)는 승인 때 재시도 키로 보낸 요청번호와 다른 값이다. 요청번호와 기준 시각(`unmatched_cancel_requested_at`, 마이크로초 단위)으로 만든 UUID다. A-35와 같은 목록의 분명한 4xx 거절을 저장할 때만 기준 시각과 취소 시작 시각을 함께 갱신하고(직전 시작보다 최소 1마이크로초 뒤) 저장한 잔액을 비운다. 갱신한 시각부터 5분 뒤에 새 키로 다시 요청할 수 있고, 그때 조회한 잔액을 새로 저장한다. 15일 기한도 갱신한 시각부터 다시 센다. 5xx·시간 초과·처리 중·일시 오류·판독 실패·목록 밖 오류에는 두 시각과 잔액을 그대로 두고 같은 키를 쓴다.
4. 예약 → 주문 순으로 다시 잠그고 결과를 저장한다. 이미 끝났거나 그사이 다른 요청이 이어받은 주문(저장된 취소 시작 시각이 다름)이면 늦게 온 결과를 버린다. 취소 응답이 1번에서 조회한 거래와 주문번호·`paymentKey`가 같고 전액 취소(1.7.6)면 실패로 끝낸다. 응답이 없거나, 거절됐거나, 값이 다르거나, 남은 금액이 있으면 확인 필요로 두고 바로 다시 보내지 않는다. 결과 코드는 `RESULT_MISMATCH` 그대로 두어 화면의 취소 단추가 남게 한다. 다음 요청이 1번의 조회부터 한다.

- 자동 조회와 `CHECK`는 조회만 하고 취소를 요청하지 않는다. 결과는 1.7.6대로 저장한다. 전액 취소(1.7.6)를 먼저 저장한 쪽이 실패로 끝내고, 늦게 온 쪽은 저장된 결과를 돌려준다.
- 업체가 같은 취소를 계속 거절하거나 기준 시각부터 15일이 지나면 주문은 확인 필요로 남는다. A-35의 카드 환불과 달리 그동안 그 예약의 취소와 같은 출발건의 행사취소가 막힌다(1.7.5). 시험 상점의 테스트 결제내역에서 카드 거래를 직접 취소한 뒤 `CHECK`로 다시 조회해 전액 취소(1.7.6)를 확인하면 실패로 끝나고 막힘이 풀린다.

### A-32 입금 등록 — `POST /api/admin/reservations/{id}/payments`

**서버** · 관리자 예약 상세의 입금 패널. 두 요청 모두 관리자 세션과 공통 CSRF 머리글이 필요하다. 입금일시는 실제 입금 시각이며 등록·정정한 관리자는 서버가 세션에서 가져온다.

| 동작 | 주소 | 필수 본문 |
|---|---|---|
| 입금 등록 | `POST /api/admin/reservations/{id}/payments` | `paymentType`(화면은 `DEPOSIT`·`BALANCE`·`FULL`), `amount`(양의 정수, 원), `depositorName`(공백이 아닌 입금자명), `paidAt`(시간대 포함 일시), `requestId`(아래) |
| 잘못 등록한 입금 정정 | `PATCH /api/admin/reservations/{id}/payments/{paymentId}/void` | `reason`(정정 사유, 공백 제거 후 1–500자) |

```json
{ "paymentType": "DEPOSIT", "amount": 30000, "depositorName": "김이음", "paidAt": "2026-12-08T14:10:00+09:00", "requestId": "b90281ff-4732-47c9-9c30-59ad36c060ba" }
```

[제안] 화면은 입금 하나를 처음 보낼 때 UUID 하나를 만든다. 전송 전에 `requestId`와 입력 네 값(유형·금액·입금자명·입금 시각)을 해당 관리자 세션과 예약에 한해 임시 보관한다. 같은 세션에서 화면을 다시 열어도 미확인 요청을 복구할 수 있어야 한다. 응답을 기다리는 동안 등록 단추를 막고, 다시 보낼 때는 원래 키와 입력을 그대로 쓴다. 등록 결과를 확인하거나 관리자 세션이 끝나면 임시 보관한 값을 지운다.

응답을 못 받은 채 새로고침하거나 화면을 다시 열면, 새 키를 만들기 전에 관리자 예약 상세(`GET /api/admin/reservations/{id}`)의 `payments[]`를 다시 읽는다. 관리자는 정정된 행까지 보고 유형·금액·입금자명·입금 시각을 실제 입금 내역과 대조한다.

- 네 값이 모두 일치하는 행이 한 건이어도 별개 입금일 수 있다. 원래 요청이 남아 있으면 같은 키와 입력으로 다시 보내고, 서버가 돌려준 입금 ID로 결과를 확인한다. 이미 정정된 건이면 상세에서 그 ID의 정정 시각과 사유를 보여 준다.
- 이전 세션이 끝나 원래 요청이 없으면, 관리자가 실제 입금과 등록 기록을 확인할 때까지 등록을 보류한다. 이미 등록한 건이면 그 기록을 보여 주고, 별개 입금으로 확인한 건만 새 키로 등록한다. `409 PAYMENT_REQUEST_CONFLICT`도 새 키로 재시도하지 않고 상세 이력을 다시 확인한다.

서버는 형식 오류(`400 INVALID_INPUT`)를 먼저 거른 뒤 예약을 잠그고, 입금 가능 상태를 확인하기 전에 그 예약에서 같은 키로 저장된 입금부터 찾는다.

1. 같은 키·같은 입력: 새로 저장하지 않고 기존 입금 ID와 지금 상태로 다시 계산한 합계를 돌려준다. 그 사이 정정된 입금이면 `voidedAt`이 채워진 채로 돌려준다.
2. 같은 키·다른 입력(형식은 맞는 요청끼리): `409 PAYMENT_REQUEST_CONFLICT`다.
3. 처음 보는 키: 입금 가능 상태를 확인하고 저장한다. 별개로 받은 같은 금액은 서로 다른 키로 따로 저장된다.

같은 입력은 유형·금액·입금자명·입금 시각이 모두 같은 것이다. 입금 시각은 시간대 표기가 달라도 같은 순간이면 같다. 예를 들어 입금은 저장됐는데 화면이 응답을 받기 전에 예약이 취소됐다고 하자. 같은 키·같은 입력의 재전송은 1번대로 기존 ID를 받고, 새 키로 보낸 등록은 `409 PAYMENT_NOT_EDITABLE`이다. 요청 키는 입금 표에 저장하고, 예약 ID와 요청 키의 묶음이 DB에서 유일해야 한다. 정정한 입금도 이 유일성에 포함한다. 입금 표에는 `request_id`를 UUID로 저장한다. 기존 행의 키와 예약별 유일 제약은 [입금 표 설계](../erd.md#39-payment-mvp--입금-기록)를 따른다.

**금액과 상태**

- 이 등록과 아래 정정은 무통장입금 예약에만 쓴다. 카드 예약의 수동 등록과 정정을 모두 `409 PAYMENT_NOT_EDITABLE`로 거절한다. 예약을 잠근 뒤 입금 가능 상태를 볼 때 함께 확인한다. 형식 검사가 먼저라 `EXTRA`는 카드 예약에서도 `400 INVALID_INPUT`이다. 카드 입금은 승인으로만 생기고 A-35의 카드 취소로만 되돌린다.
- 실제 받은 돈 `paidAmount`는 정정되지 않은 모든 입금 합계다. 잔금과 결제상태에는 그중 `EXTRA`를 제외한 금액을 쓴다. 잔금 `balanceAmount`는 총액에서 그 금액을 뺀 값과 0 중 큰 값이다. 기존 추가요금은 상세와 정정 이력에서 구분한다. [제안] 이 POST는 위 세 유형만 받는다. `EXTRA`를 보내면 `400 INVALID_INPUT`이다. 추가요금을 새로 받는 화면과 절차는 [미확정]이다.
- 유효한 일반 입금이 0원이면 `UNPAID`, 0원보다 많고 총액 미만이면 `DEPOSIT_PAID`, 총액 이상이면 `PAID`다. 일부 입금도 받은 금액대로 기록한다. 환불이 걸린 예약에는 환불 상태가 우선한다([결제상태](../user-flow.md)).
- 접수·확정 상태에서 입금을 받거나 정정한다. 취소·거절 또는 환불 진행 뒤 금액이 소급해 달라지는 경우는 `409 PAYMENT_NOT_EDITABLE`로 돌려주고 환불 담당자와 처리 순서를 확인한다. 예약을 잠근 뒤 입금 가능 상태를 확인한다(등록은 위의 요청 키 확인 다음, 처음 보는 키일 때만). A-24도 같은 예약을 잠근 뒤 실제 입금을 읽으므로 먼저 처리된 입금까지 환불에 포함된다. 저장·합계 재계산·결제상태 변경 이력을 같은 트랜잭션에 넣어 동시에 두 건이 들어와도 마지막 합계가 맞게 한다.
- 등록 성공 시 `AdminPaymentResult`를 반환한다. 아래 예시와 응답 형식은 정정과 같다. 같은 요청 키 재전송도 같은 형식이다.

### A-32 입금 정정 — `PATCH /api/admin/reservations/{id}/payments/{paymentId}/void`

**서버** · 관리자 세션과 공통 CSRF 머리글. 성공 응답은 `AdminPaymentResult`다.

- 정정은 원본에 `voidedAt`, `voidedBy`, `voidReason`을 기록한다. 예약 상세의 관리자 이력에는 남기고 합계와 고객 응답에서 제외한다. 정정 요청 예시는 `{"reason":"입금 내역 중복 입력"}`이다. 같은 입금을 다시 정정하면 `409 PAYMENT_ALREADY_VOIDED`로 상세를 다시 읽는다.

**등록·정정 응답과 확인 예시**

두 요청 모두 성공은 200이다. 총액 100,000원인 예약에 30,000원을 처음 등록하면 `data`는 다음과 같다.

```json
{ "id": 81, "reservationId": 42, "voidedAt": null, "paidAmount": 30000, "balanceAmount": 70000, "paymentStatus": "DEPOSIT_PAID" }
```

여기에 기존 추가요금 5,000원이 있으면 받은 돈만 35,000원이 된다. 첫 30,000원을 정정하면 받은 돈 5,000원, 잔금 100,000원, 결제상태 `UNPAID`다. 응답의 `id`는 처리한 입금 ID이고, 정정한 응답에는 서버의 정정 시각이 들어간다.

화면 재진입과 전액 정정은 다음과 같이 확인한다.

- 등록은 저장됐지만 응답이 유실된 뒤 화면을 새로고침하거나 다시 연다. 상세 이력을 읽고 같은 키·입력으로 다시 보내면 원래 입금 ID를 받는다. 새 키로 보낸 POST는 0건이고 입금은 한 건이다.
- 첫 요청이 서버에 닿기 전에 끊겨 재진입 시 해당 입금이 없으면, 복구한 같은 키와 입력으로 다시 보낸다. 해당 입금은 한 건 생긴다. 네 값이 모두 같은 별개 입금이 이미 있었어도 기존 건과 새로 등록한 건의 ID는 서로 다르다.
- 총액 100,000원인 확정 예약에 전액 입금 100,000원 한 건만 등록한 뒤 그 건을 정정한다. 정정 응답은 `paymentStatus: UNPAID`, `paidAmount: 0`, `balanceAmount: 100000`이다. 관리자 상세의 `payments[]`에는 원래 입금 ID와 정정 시각이 남고, `statusHistory[]`에는 결제상태 변경(`PAID → UNPAID`)이 한 건 추가된다.

잘못된 유형·0원 이하·필수값 누락은 `400 INVALID_INPUT`이다. 예약이 없으면 `404 RESERVATION_NOT_FOUND`, 입금이 없거나 다른 예약에 속하면 `404 PAYMENT_NOT_FOUND`다.

서버 시험에서 볼 것: ① 같은 키·같은 입력을 차례로, 또 동시에 두 번 보냄 → 둘 다 200, 같은 ID, 입금 1건 ② 같은 키·다른 입력 → `409 PAYMENT_REQUEST_CONFLICT`, 입금 1건 그대로 ③ 서로 다른 키·같은 금액 → 입금 2건 ④ 저장 뒤 예약 취소 → 같은 키·같은 입력은 기존 ID, 새 키는 `409 PAYMENT_NOT_EDITABLE` ⑤ 저장 뒤 그 입금을 정정 → 같은 키·같은 입력은 기존 ID와 `voidedAt`, 정정 뒤 합계. [입금 패널](../ui/admin.md) · [입금 표 설계](../erd.md)

### A-35 환불 목록 — `GET /api/admin/refunds`

**서버** · 관리자 세션. 쓰기 요청은 공통 CSRF 머리글을 쓴다. MVP는 직접 취소·입금 뒤 예약불가·행사취소의 환불 대기와 완료 처리다. 고객의 사이트 취소요청 탭은 C-14와 함께 보류다.

**응답 `data` — `PagedModel<AdminRefundSummary>`**

`GET /api/admin/refunds?status=PENDING&page=0&size=20`. `status`는 `PENDING`(기본) 또는 `DONE`이다. [제안] 대기는 생성 순(`id` 오름차순), 완료는 `refundedAt` 내림차순에 같은 시각이면 `id` 내림차순이다. 쪽 번호는 0부터, 크기는 1–100이다. 성공은 200이며 공통 `PagedModel`을 반환한다.

```json
{
  "content": [{ "id": 91, "reservationId": 42, "reservationNo": "IE-261208-K7M3Q9", "reasonType": "CUSTOMER", "paidTotal": 35000, "cancelFee": 5000, "refundAmount": 30000, "status": "PENDING", "refundedAt": null, "paymentMethod": "BANK_TRANSFER", "cardCancellations": [] }],
  "page": { "size": 20, "number": 0, "totalElements": 1, "totalPages": 1 }
}
```

`paymentMethod`는 예약의 결제 수단(`BANK_TRANSFER` 또는 `CARD`)이다. `cardCancellations[]`는 카드로 낸 건마다 얼마를 취소할지이며 취소할 순서대로 `paymentType`, `amount`(취소할 금액), `status`, `canceledAt`, `resultCode`를 담는다. 처리를 시작한 지 5분 이상인 `PROCESSING` 건은 목록에서만 `CHECK_REQUIRED`로 보낸다. 무통장입금이면 빈 배열이다. 결제 식별값과 취소 거래번호는 보내지 않는다.

목록 응답에는 계좌 정보를 싣지 않는다. 환불 규정은 관리자 예약 상세의 `cancelPolicyHtml`에서 확인한다.

여행사 배상은 이번 범위에서 제외하고, 배상 기준은 나중에 따로 정한다.

### A-35 직접 취소·거절과 환불 등록 — `POST /api/admin/reservations/{id}/refunds`

**서버** · 관리자 세션과 CSRF 머리글. 성공 응답은 `AdminRefundCreateResult`다.

A-31에서 받은 돈(`paidAmount`, 추가요금 포함)이 있는 예약을 직접 취소·거절하면 상태 변경 PATCH를 보내기 전에 A-35 양식을 바로 연다. 관리자가 수수료를 확인하면 이 POST 한 번으로 제출한다. 대기 등록에는 계좌를 받지 않는다. 받은 돈이 0원이면 A-31의 상태 변경 PATCH로 처리한다. 행사취소는 A-24에서 환불 대기까지 처리하므로 이 POST를 다시 부르지 않는다.

```json
{ "fromStatus": "CONFIRMED", "status": "CANCELLED", "reasonType": "CUSTOMER", "reason": "담당자가 전화로 취소 의사를 확인했습니다.", "expectedPaidTotal": 35000, "cancelFee": 5000 }
```

필수 입력은 화면이 읽은 예약상태 `fromStatus`, 목표 예약상태 `status`, 사유 유형 `reasonType`(직접 처리는 `CUSTOMER`·`AGENCY`·`ETC` [제안]), 사유 `reason`(공백을 지운 뒤 1–500자), 화면에서 본 입금액 `expectedPaidTotal`(양의 정수), 수수료 `cancelFee`(0 이상 정수)다. 필수값 누락이나 형식 오류는 `400 INVALID_INPUT`이다.

환불 서비스가 트랜잭션을 열고 예약 ID로 `departure_id` 한 칸만 잠금 없이 조회한다. 상품의 `DepartureSeatService.lockDeparture(long departureId)`로 출발건을 먼저 잠근 뒤 예약 행을 잠가 최신 상태를 읽는다. [제안] `lockDeparture`는 호출한 트랜잭션 안에서만(`MANDATORY`) `findByIdForUpdate`로 출발건을 잠그며 반환값은 없다. 메서드 이름·인자·반환형은 [이슈 #253](https://github.com/fds213/ieum-tour-team/issues/253#issuecomment-7573888249)에서 확정한다.

두 행을 잠근 뒤 다음 순서로 확인한다. 검증에 실패하면 아무 변경도 저장하지 않는다.

1. 현재 예약상태가 `fromStatus`와 같고 전이가 가능한지 본다. 거절은 `REQUESTED → REJECTED`, 직접 취소는 `REQUESTED/CONFIRMED → CANCELLED`만 가능하다. 어긋나면 `409 RESERVATION_INVALID_STATUS`다. 이미 성공한 POST를 다시 보내도 여기서 멈춘다.
   - 전이를 확인한 뒤 카드 예약이면 받은 돈을 읽기 전에 주문을 잠근다. 승인 중이거나 확인이 필요한 주문이 있으면 `409 CARD_PAYMENT_IN_PROGRESS`로 끝낸다. 준비만 한 주문은 같은 트랜잭션에서 닫는다(1.7.5).
2. 정정되지 않은 입금 전체(`EXTRA` 포함)를 합친 `paidTotal`이 `expectedPaidTotal`과 다르면 `409 REFUND_AMOUNT_CHANGED`다. 예를 들어 받은 돈 35,000원에 수수료 30,000원을 입력한 사이 입금이 20,000원으로 줄면 이 오류를 먼저 돌려준다. 화면은 예약 상세를 다시 읽어 바뀐 금액을 보여 주고 수수료를 다시 확인받는다. 입금이 모두 정정돼 0원이면 A-31로 돌아가 직접 취소·거절을 다시 확인받는다.
3. 두 금액이 일치할 때만 실제 받은 돈을 기준으로 수수료 상한을 확인한다. `cancelFee > paidTotal`이면 `400 INVALID_INPUT`이다. [제안] 거절 또는 `AGENCY` 사유의 수수료가 0원이 아니어도 같은 오류다. 직접 취소·거절의 환불액은 받은 돈에서 수수료를 뺀 금액이다. A-24 행사취소의 환불액은 받은 돈 전액이다.

**카드 예약(#506)** — 요청과 응답은 무통장입금과 같다. 환불할 금액을 **최근 승인부터**(`paidAt` 내림차순, 같으면 입금 `id` 내림차순) 나눠 정하고 환불과 함께 저장한다. 예를 들어 예약금 30,000원과 잔금 70,000원을 카드로 받고 수수료가 10,000원이면 잔금 70,000원 전액과 예약금 20,000원을 취소 대기로 저장한다. 부분취소는 많아야 한 건이다.

- 행사취소(A-24)로 만드는 환불도 같은 트랜잭션에서 건별 취소 금액을 저장한다. 전액 환불이라 부분취소는 생기지 않는다.
- 환불액이 0원이면 환불과 카드 취소를 만들지 않고 결제상태를 유지한다.
- 환불 등록과 행사취소로는 카드 취소를 요청하지 않는다. 카드 취소 실행은 아래 「테스트 카드 취소」에서 따로 다룬다.

**부분취소 가능 여부 조회(서버)**

- 부분취소할 건이 있으면 잠금 없이 1번–3번과 카드 주문을 먼저 확인한다. 어긋나면 업체를 부르지 않고 그 오류로 끝낸다. 부분취소할 입금이 승인된 주문의 금액·종류·결제 식별값과 맞지 않으면 이때 `409 CARD_PARTIAL_CANCEL_UNAVAILABLE`이다. 모두 맞으면 읽기 전용 트랜잭션을 끝내고 등록 트랜잭션을 열기 전에 업체에 남은 금액과 [부분취소 가능 여부](https://docs.tosspayments.com/reference)를 조회한다. 부분취소할 수 없거나, 업체 응답이 아래 「테스트 카드 취소」 2번의 결제 확인 조건에 맞지 않거나, 남은 금액이 우리 입금 기록과 다르면 `409 CARD_PARTIAL_CANCEL_UNAVAILABLE`이고 예약과 좌석은 그대로다. 화면은 수수료를 다시 확인하게 한다. 시험용 키가 없거나 조회하지 못했으면 `409 CARD_PAYMENT_UNAVAILABLE`이다.
- 잠근 뒤 같은 확인을 처음부터 다시 하고 입금·승인 주문·배분이 조회할 때와 같은지도 본다. 달라졌으면 2번대로 `409 REFUND_AMOUNT_CHANGED`다.

검증을 마치면 같은 트랜잭션에서 예약의 `changeForRefund`가 허용된 전이인지 확인해 예약상태를 바꾸고, 상품의 `releaseSeats`로 좌석을 한 번 반환하며 예약상태 이력을 한 건 남긴다. 아래 두 경우 모두 성공은 200이고, `data.id`와 `data.status`는 환불 건을 가리킨다.

| 환불액 | 저장하는 내용 | 응답 `data` 예시 |
|---|---|---|
| 양수 | `PENDING` 환불 한 건을 만든 뒤 `refreshPaymentStatus`로 결제상태를 `REFUND_PENDING`으로 바꾼다. 결제상태가 바뀔 때만 이력을 남긴다. 추가요금만 받아 `UNPAID`였던 예약도 같다 | `{"id":91,"status":"PENDING","reservationId":42,"reservationStatus":"CANCELLED","paymentStatus":"REFUND_PENDING","refundAmount":30000}` |
| 0원(전액 수수료) | 예약상태 변경·좌석 반환·예약상태 이력은 한 번씩 처리한다. 환불 행과 결제상태 이력은 만들지 않고 기존 결제상태를 돌려준다 | `{"id":null,"status":null,"reservationId":42,"reservationStatus":"CANCELLED","paymentStatus":"DEPOSIT_PAID","refundAmount":0}` |

### A-35 이체 완료 기록 — `PATCH /api/admin/refunds/{id}`

**서버** · 관리자 세션과 CSRF 머리글. 성공 응답은 `AdminRefundCompleteResult`다.

MVP에서는 이체 담당을 한 명으로 정한다. 지정된 담당자가 송금 직전에 계좌를 받아 입력값을 확인하고, **이체를 마친 뒤** 이 PATCH로 완료를 기록한다. 행사취소로 이미 생성된 대기 건도 같다. 이 API의 잠금은 완료 기록의 중복을 막는다. 여러 사람이 동시에 송금해야 한다면 송금 전에 서버에서 한 건의 처리권을 한 사람만 잡는 절차가 먼저 필요하다.

담당자를 인계하거나 완료 응답을 받지 못하면 은행 거래내역과 환불 목록을 먼저 대조한다. 이미 이체했고 목록이 대기라면 송금 없이 완료 기록만 처리한다. 완료 입력에 필요한 계좌는 이체한 담당자가 확인한다. 이체 여부나 해당 계좌를 확인할 수 없다면 완료 입력을 보류한다. 이미 완료라면 여기서 마친다. 이체 여부가 불명확한 동안에는 다시 송금하거나 다른 담당자에게 배정하지 않는다.

```json
{ "fromStatus": "PENDING", "status": "DONE", "refundBank": "예시은행", "refundAccount": "0000000000", "refundHolder": "예시예약자" }
```

- [제안] 다섯 칸은 필수다. 은행·예금주는 공백 제거 후 1–50자, 계좌번호는 숫자 6–20자다. 완료 PATCH는 받은 계좌 정보를 저장 전에 가려서 가린 값만 남긴다. 원문은 저장하거나 요청 로그·오류·응답에 싣지 않는다. [미확정] 항목별로 몇 글자를 남길지는 환불 담당과 정한다. 계좌 원문을 다른 담당자에게 넘길 필요가 생기면 저장·열람 방식을 별도로 정한다.
- 예약을 잠근 뒤 환불의 완료 여부보다 결제 수단을 먼저 확인한다. 카드 예약의 환불을 이체 완료로 기록하려 하면 이미 완료한 건도 `409 REFUND_METHOD_MISMATCH`다. 계좌로 보낸 것처럼 완료할 수 없고 아래 카드 취소로만 끝낸다.
- 요청 상태 쌍은 `PENDING → DONE`만 허용한다(그 밖의 입력은 400). 서버는 같은 예약의 완료 요청을 예약 잠금으로 직렬화하고, 해당 환불이 여전히 대기인지 확인한다. 이미 완료면 `409 REFUND_INVALID_STATUS`다. 대기라면 완료 시각(서버 시계)과 처리자(세션)를 기록하고 같은 트랜잭션에서 `refreshPaymentStatus`만 호출한다. 예약상태 변경·좌석 반환·환불 행 생성을 되풀이하지 않는다.
- 같은 예약에 양수 대기가 남으면 결제상태는 `REFUND_PENDING`이다. 양수 환불이 한 건 이상이고 마지막 건까지 완료했을 때만 `REFUNDED`로 바꾸고 결제상태 이력을 남긴다.
- 성공 예시는 `{"id":91,"status":"DONE","refundedAt":"2026-12-09T14:30:00+09:00","paymentStatus":"REFUNDED"}`다. 이미 완료한 건을 다시 누르면 409로 목록을 새로 읽는다.

### A-35 테스트 카드 취소 — `POST /api/admin/refunds/{id}/card-cancellations`

**서버** · 관리자 세션과 CSRF 머리글. 본문은 없다. 환불 대기인 카드 환불에서 아직 끝나지 않은 취소를 차례로 처리한다. 자동으로 환불하지 않는다.

1. 예약 → 환불 → 취소 건 순으로 잠근다. 무통장입금 환불이면 `409 REFUND_METHOD_MISMATCH`, 이미 완료한 환불이면 `409 REFUND_INVALID_STATUS`, 키가 없거나 맞지 않으면 `409 CARD_PAYMENT_UNAVAILABLE`이고 아무것도 바꾸지 않는다. 처리 중인 지 5분이 안 된 건이 있으면 업체를 부르지 않고 지금 상태를 돌려준다 [제안]. 없으면 끝나지 않은 첫 건을 처리 중으로 바꾸고 시작 시각을 저장해 커밋한다. 동시에 온 요청 가운데 하나만 이 단계를 지난다.
   - 대기 중인 환불을 잠글 때마다 완료 건까지 포함한 배분 합계를 환불액과 대조한다. 배분이 없거나 합계가 다르면 `409 REFUND_AMOUNT_CHANGED`다. 업체를 부르거나 환불을 완료하지 않는다.
2. 잠금 없이 그 건을 업체에 조회한다. 응답의 결제 식별값·주문번호·승인 총액이 우리 승인 주문과 같고 통화가 `KRW`여야 그 결제로 본다. 하나라도 다르면 내역 불일치로 보고 새 취소를 보내지 않는다. 취소 사유에 우리 요청번호가 있고 금액·성공 상태·취소 거래번호·남은 금액이 모두 맞는 취소가 이미 있으면 요청하지 않고 4번에서 완료로 저장한다.
   - 새 취소를 보내기 전에 뒤에 남은 부분취소 건도 먼저 조회한다. 이미 성공한 취소를 찾으면 같은 순서로 다시 잠그고 처리권과 거래번호 중복 여부를 확인한 뒤 바로 완료로 저장한다. 그 뒤 앞 입금의 취소가 실패해도 이 기록은 남는다.
   - 아직 취소되지 않은 건(현재 건 포함)의 부분취소가 불가능하거나, 조회에 실패하거나, 다른 취소에 쓴 거래번호가 오면 새 취소를 보내지 않고 현재 처리 중인 건을 `CHECK_REQUIRED`로 둔다. `resultCode`는 부분취소 불가 시 `CARD_PARTIAL_CANCEL_UNAVAILABLE`, 조회 실패 시 업체 오류 코드나 `NO_RESPONSE`, 거래번호 중복 등 내역 불일치 시 `RESULT_MISMATCH`다.
3. 우리 취소가 없고 남은 금액이 취소 전 그대로일 때만 같은 금액과 사유(요청번호)로 취소를 요청한다. 다시 보낼 때도 먼저 조회한다.
   - 조회 뒤 같은 순서로 잠그고 처리 시작 시각이 내 것인지 확인한다. 다른 요청이 이어받았으면 보내지 않고 지금 상태를 돌려준다. 첫 요청이면 지금 시각을 마이크로초로 잘라 `requested_at`에 저장하고 커밋한 뒤 보낸다. 재시도 키는 요청번호와 이 시각으로 만든 UUID다. 환불 등록일과 관계없이 이 시각부터 [15일](https://docs.tosspayments.com/reference/using-api/authorization)이 지나면 조회만 한다. 완료를 확인하지 못하면 확인 필요로 두고 앞의 오류 코드(없으면 `NO_RESPONSE`)를 유지한다.
   - 업체가 취소 요청을 분명히 거절한 경우에만 결과를 저장하면서 기준 시각을 지금으로 바꾼다(마이크로초 단위로 이전 값보다 적어도 1마이크로초 뒤). 다음 요청은 새 키로 보낸다. 거절을 저장한 때부터 15일을 다시 세므로 새 키를 아직 쓰지 않았어도 기한이 지날 수 있다. [결제 취소 오류 표](https://docs.tosspayments.com/reference/error-codes)에서 잘못된 요청이나 금액, 권한 부족, 환불 거절 등 처리가 거부된 4xx만 인정한다(2026-12-22 확인, 목록은 `TossCardPaymentGateway`).
   - [시간 초과나 5xx](https://docs.tosspayments.com/resources/faq), 읽을 수 없는 응답, 일시 오류, 앞 요청 처리 중, 목록 밖 오류는 결과를 알 수 없다. 서버가 도중에 멈춘 경우처럼 기준 시각을 유지해 같은 키로 보낸다.
4. 같은 순서로 다시 잠그고 결과를 저장한다. 응답을 2번과 같이 확인해 맞으면 완료로 두고 다음 건을 1번부터 처리한다. 조회나 취소의 응답이 없거나, 거절됐거나, 남은 금액 등이 다르면 확인 필요로 두고 남은 건의 요청도 멈춘다. 이미 완료됐거나 그사이 다른 요청이 이어받은 건(저장된 시작 시각이 다름)이면 성공이든 실패든 늦게 온 결과를 버린다. 이어받은 요청이 조회로 같은 결과를 찾는다.
5. 모든 건이 완료됐고 환불이 아직 대기일 때만 환불을 완료로 바꾸고 누른 관리자와 완료 시각을 남긴다. 결제상태는 이체 완료와 같은 규칙으로 `REFUND_PENDING`에서 `REFUNDED`가 된다. 완료된 건은 다시 취소하지 않는다.

성공은 200이다. 두 건 중 한 건만 취소됐어도 200이고 `status`는 `PENDING`으로 남는다. 응답은 `AdminCardRefundResult`다.

```json
{ "id": 91, "status": "PENDING", "refundedAt": null, "paymentStatus": "REFUND_PENDING", "cardCancellations": [
  { "paymentType": "BALANCE", "amount": 70000, "status": "DONE", "canceledAt": "2026-12-09T14:30:00+09:00", "resultCode": null },
  { "paymentType": "DEPOSIT", "amount": 20000, "status": "CHECK_REQUIRED", "canceledAt": null, "resultCode": "NO_RESPONSE" }] }
```

[제안] 업체가 계속 거절하거나 같은 키에 5xx가 반복되거나 재시도 기한이 지난 건은 환불대기로 남기고 담당자가 시험 상점의 거래내역을 확인한다. 화면에서 완료로 바꾸는 길은 이번에 두지 않는다. 예약 취소와 좌석 반환은 이미 끝났고 실제 돈이 오가지 않는 시험 연동이기 때문이다.

### A-35 공통 오류

없는 예약·환불은 각각 `404 RESERVATION_NOT_FOUND`·`404 REFUND_NOT_FOUND`다. 직접 취소·거절 POST에서 잠글 출발건이 없으면 `404 DEPARTURE_NOT_FOUND`다. 잘못된 입력은 `400 INVALID_INPUT`이며 상태·금액 충돌은 위 순서대로 409를 반환한다. [화면 설계](../ui/admin.md#a-35-취소환불-처리) · [상태 전이](../user-flow.md#42-결제상태-reservationpayment_status) · [환불 표 설계](../erd.md#310-refund-mvp--환불-기록)
