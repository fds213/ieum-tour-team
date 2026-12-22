# 아키텍처

> - 기준: 팀 스택(2026-12-02). 프로그램이 어떻게 나뉘고 요청이 어디로 흐르는지 한 장에 모은다. 작업 규칙은 [AGENTS.md](../AGENTS.md), 실행 방법은 [README.md](../README.md).
> - 지금 있는 것과 아직 정하지 않은 것을 나눠 적는다. 정하지 않은 것은 **[미확정]**, 정해 두고 확인받지 않은 것은 **[가정]**이다.
> - 그림은 Mermaid로 그렸다. GitHub에서 그림으로 보인다.

## 1. 한눈에 보기

프로그램은 둘이고 DB는 하나다. 화면은 브라우저에서 도는 React 앱 하나(고객 화면 + 관리자 화면 `/admin`)이고, 서버를 HTTP(JSON)로 부른다. DB는 서버만 만진다.

```mermaid
flowchart LR
  customer(["고객 (브라우저)"])
  staff(["직원 (브라우저)"])

  subgraph web["화면 — frontend/"]
    app["React 앱 하나<br/>고객 화면 · 관리자 화면(/admin)"]
  end

  subgraph api["서버 — backend/"]
    boot["Spring Boot<br/>/api/** · /api/admin/** · /files/**"]
  end

  db[("PostgreSQL<br/>표: db/ 스크립트")]

  customer --> app
  staff --> app
  app -- "API 호출 (JSON)" --> boot
  boot -- "JPA" --> db

  files[("올린 그림<br/>서버 디스크 폴더 (T4)")]
  social["소셜 로그인<br/>카카오 · 네이버 · 구글"]
  ext["카드결제 테스트(시험용 키만)<br/>알림톡 실제 발송(P2)"]
  boot --> files
  boot --> social
  boot -.-> ext
```

점선은 시험으로만 쓰거나 아직 연결하지 않은 것이다(7장).

| 구성 | 폴더 | 기술·판 | 하는 일 |
|---|---|---|---|
| 화면 | `frontend/` | React 19, Vite, react-router, JavaScript(JSX) | 고객 화면(상품·예약·게시판)과 관리자 화면(`/admin` — 상품·출발일·예약 관리)을 한 앱에 둔다 |
| 서버 | `backend/` | Spring Boot 4.2, Java 21, Spring Data JPA, Spring Security, Gradle | 업무 규칙과 API. REST API만 만들고 화면을 그리지 않는다 |
| DB | `db/`, `docker-compose.yml` | PostgreSQL 18(도커 `postgres:18-alpine`) | 표 구조와 예시 데이터는 번호 붙은 SQL 스크립트로 만든다(4장) |

- 주소 규칙: 고객 화면이 부르는 API는 `/api/{자원}`, 관리자 화면이 부르는 API는 `/api/admin/{자원}`이다. 주소에 판 번호를 넣지 않는다([api/README.md](api/README.md) 3.1).
- 응답 모양 하나: 모든 API가 `{ success, data, error: { code, message, fieldErrors } }` + HTTP 상태 코드로 답한다(파일을 내려받는 주소만 성공 응답이 파일이다 — [api/README.md](api/README.md) 3.3). 서버는 `common/response/ApiResponse`로 만들고, 화면은 `src/api/client.js` 한 곳에서 이 모양을 푼다([api/README.md](api/README.md) 3.3).

### Spring Legacy와 다른 점

| Legacy(XML 설정·JSP·Tomcat 배포) | 이 프로젝트 |
|---|---|
| 톰캣을 따로 설치하고 WAR를 올린다 | 서버가 톰캣을 품고 `./gradlew bootRun` 또는 jar 하나로 켜진다 |
| JSP가 같은 서버에서 HTML을 만든다 | 화면은 따로 만든 React 앱이고, 서버는 JSON만 돌려준다 |
| XML로 빈·DB 연결을 적는다 | 자동 설정 + `application.yml`. 사람마다 다른 값은 `.env` |
| MyBatis 매퍼 XML에 SQL을 쓴다 | JPA 엔티티 + Repository. 조회는 JPA 메서드·JPQL·Specification(3.2) |
| 로그인 확인을 필터·인터셉터로 직접 짠다 | Spring Security 설정 한 곳(`common/config/SecurityConfig`)에서 주소별로 막는다 |

## 2. 화면 — 브라우저에서 도는 앱 하나

| 무엇 | 어디 |
|---|---|
| 고객 화면 | `src/pages/<영역>/` |
| 관리자 화면 | `src/pages/admin/<영역>/` (주소 `/admin/…`) |
| 함께 쓰는 부품 | `src/components/` |
| 서버 호출 | `src/api/client.js`(공통 응답 풀기·오류) + `src/api/<영역>.js`(API 함수) |
| 가짜 데이터 | `src/mocks/<영역>.js` |

- 화면은 `src/api/<영역>.js`의 함수만 부른다. 서버가 아직 없으면 같은 함수가 가짜 데이터를 돌려준다. 그래서 서버가 붙어도 화면 코드는 고치지 않는다([api/README.md](api/README.md) 2장).
- 개발 중에는 Vite 개발 서버(`npm run dev`, 5173)가 `/api` 요청과 올린 그림(`/files`)을 서버(8080)로 넘긴다(Vite 프록시). 브라우저는 화면과 API를 같은 주소로 보므로 세션 쿠키가 그대로 오가고 CORS 설정이 필요 없다.
- GET이 아닌 요청은 **로그인 요청부터** `XSRF-TOKEN` 쿠키 값을 `X-XSRF-TOKEN` 머리글로 보낸다(CSRF 막기, 3.3). 쿠키가 아직 없으면 먼저 GET 하나(예: `GET /api/ping`)를 불러 받는다. 로그인·로그아웃 응답이 새 토큰을 주므로 늘 가장 최근 쿠키 값을 쓴다. 이 처리는 `src/api/client.js`가 한 곳에서 한다.
- 브라우저에서 그리는 앱이라 서버가 상품 화면의 HTML을 그려 보내지 않는다. 검색 노출을 어떻게 할지는 [미확정]이다([requirements.md](requirements.md) 6장).
- 비회원 예약 조회 확인 토큰(`X-Reservation-Token`, [api/reservation.md](api/reservation.md) 1.2)은 브라우저 탭의 `sessionStorage`에 예약번호마다 둔다(`src/pages/reservation/reservationAccess.js`). 새로고침해도 남고 탭을 닫으면 사라진다. 브라우저가 이 저장소를 막으면 메모리에만 두므로, 새로고침한 뒤에는 다시 조회해야 한다.

## 3. 서버 안의 구조

### 3.1 패키지 — 영역 안에 계층

패키지는 `com.ieumtour.<영역>.<계층>`이다([AGENTS.md](../AGENTS.md) 「폴더·이름」). 영역은 `product`·`reservation`·`member`·`content`이고, 여럿이 함께 쓰는 것은 `common`에 둔다. 네 영역이 모두 있고, 아래 그림은 본보기인 `product`다.

```mermaid
flowchart TB
  subgraph c["common — 여러 영역이 함께 쓰는 것"]
    direction LR
    ccfg["config<br/>보안 · 시계 · JSON"]
    cexc["exception<br/>ErrorCode · BusinessException · GlobalExceptionHandler"]
    cres["response<br/>ApiResponse"]
    cstore["storage<br/>FileStorage(올린 그림)"]
    cetc["entity · util · security(로그인한 관리자) · controller(ping · files)"]
  end

  subgraph p["product — 상품 영역 (본보기)"]
    direction TB
    ctrl["controller<br/>ProductController · AdminProductController"]
    svc["service<br/>ProductService · AdminProductService · ProductErrorCode"]
    repo["repository<br/>JPA Repository · ProductSpecs"]
    ent["entity<br/>Product · Departure · Category … 코드 enum"]
    dto["dto<br/>명세 이름의 record"]
    ctrl --> svc
    svc --> repo
    repo --> ent
    ctrl -.-> dto
    svc -.-> dto
  end

  others["다른 영역<br/>reservation · member · content"] -. "같은 모양으로" .-> p
  p --> c
```

- 다른 영역의 기능이 필요하면 그 영역 Service의 public 메서드를 부른다. Controller끼리 부르지 않는다([AGENTS.md](../AGENTS.md) 「수정 범위」).
- 응답 record 이름은 API 명세의 이름과 같다. 엔티티와 이름이 겹치면 `…Response`를 붙인다(`CategoryResponse`).

### 3.2 조회와 쓰기

- 조회는 JPA 메서드와 JPQL(`@Query`)로 쓴다. 검색 조건이 여럿이면 Specification을 쓴다(`product/repository/ProductSpecs`). SQL을 직접 쓰는 native 쿼리는 쓰지 않고, 꼭 필요하면 PR에 이유를 적는다.
- 고객 상품 목록은 조건에 맞는 상품을 모두 읽어 서비스에서 최저가·다음 출발일을 붙이고 정렬·쪽 나누기를 한다. 보이는 상품이 많아야 수백 개라서다 [가정]. 계속 늘어나는 목록(예약 등)은 이렇게 하지 않고 DB에서 쪽을 나눈다.
- 응답을 만드는 동안 DB 연결을 붙잡지 않는다(`open-in-view: false`). 지연 로딩은 서비스(트랜잭션) 안에서 끝낸다.
- `@Transactional`은 Service에 붙인다. 외부 호출(결제 승인·메일·알림)은 트랜잭션 안에서 하지 않는다([AGENTS.md](../AGENTS.md) 「핵심 로직(예약·좌석·결제·로그인)」).
- 예약 알림톡은 서버 안에서만 발송을 흉내 낸다. 고객 신청 접수, 관리자 확정, 새 입금 확인, 잔금 안내, 취소 처리 때 예약 서비스가 이벤트를 발행한다. 잔금 안내는 새 입금으로 입금대기에서 예약금입금으로 바뀔 때만 입금 확인과 함께 요청한다. 직접 취소·환불 등록·행사취소·미입금 자동 해제 때는 새로 취소된 예약마다 한 번만 요청한다.
- `@TransactionalEventListener`가 커밋 뒤에만 `ReservationAlimtalkSender`를 부른다. 저장을 되돌리면 발송하지 않는다. 로그에는 알림 종류와 모의 발송 결과만 남긴다. 발송에 실패해도 저장한 예약은 유지하고 재시도하지 않는다. 담당자가 직접 안내하는 절차는 그대로다.

### 3.3 요청 하나가 지나는 곳

```mermaid
flowchart LR
  req["HTTP 요청"] --> sec["Spring Security<br/>/api/admin/** 은 관리자만 · CSRF 확인"]
  sec --> ctrl["Controller"]
  ctrl --> svc["Service<br/>트랜잭션"]
  svc --> repo["Repository"]
  repo --> db[("PostgreSQL")]
  ctrl -- "성공" --> ok["ApiResponse.ok(data)"]
  svc -- "BusinessException" --> geh["GlobalExceptionHandler<br/>ErrorCode → 상태 코드 + 오류 응답"]
  sec -- "401 · 403" --> err["오류 응답 JSON"]
```

- 오류 응답의 모양은 하나다. 컨트롤러·서비스에서 난 오류는 `GlobalExceptionHandler`가, 로그인·권한 오류(401·403)는 보안 필터(`SecurityConfig`)가 같은 모양으로 쓴다. 영역마다 `ErrorCode`를 구현한 enum(`ProductErrorCode`)을 두고, 서비스는 `BusinessException`을 던지기만 한다. 여러 영역이 같이 쓰는 코드는 `CommonErrorCode`(`INVALID_INPUT`·`UNAUTHORIZED`·`FORBIDDEN` 등)다.
- 날짜·시각: DB `timestamptz` → 엔티티 `Instant` → 응답 `OffsetDateTime`(`+09:00`, `KoreaTime.toApi`). "오늘·지금"은 주입한 `Clock`(한국 시간, `ClockConfig`)으로 정해 시험에서 시계를 고정한다.
- 로그인: Spring Security 세션 방식이다. `POST /api/admin/login`(JSON이 아니라 폼 값 `username`·`password`, CSRF 머리글 필요)이 맞으면 서버 세션에 로그인 정보를 담고 브라우저는 세션 쿠키를 받는다. 로그아웃은 `POST /api/admin/logout`(세션을 끝내고 세션 쿠키를 지운다). 오류 코드·실패 잠금·첫 로그인 비밀번호 바꾸기는 [api/member.md](api/member.md) 1장.
- 권한: `/api/admin/**`는 관리자 역할만 통과한다. 로그인하지 않았으면 `401`, 권한이 없으면 `403`을 공통 응답 JSON으로 돌려준다. 데이터마다 다른 권한(내 예약 등)은 Service에서 확인한다.
- CSRF: 서버가 `XSRF-TOKEN` 쿠키를 주고, 화면은 GET이 아닌 요청에 그 값을 `X-XSRF-TOKEN` 머리글로 보낸다. 세션 쿠키로 로그인하므로 CSRF 보호를 끄지 않는다. 세션 쿠키와 이 쿠키는 `SameSite=Lax`이고, https로 받은 요청이면 `Secure`다 — HTTPS를 받는 앞단 뒤에서는 앞단이 덮어써 넘긴 `X-Forwarded-Proto`로 본다(`server.forward-headers-strategy: native`, [api/member.md](api/member.md) 1.1). 다만 올린 그림 읽기(`GET`·`HEAD /files/**`)는 누구나 같이 담아 두는 응답이라 이 쿠키를 붙이지 않는다(`SecurityConfig`의 `fileFilterChain`).
- 로그인 확인은 관리자 계정 표(ADMIN_USER)를 읽는다(`member/service/AdminAuthenticationProvider`). 관리자 API 요청마다 로그인한 지 12시간이 지난 세션을 끝내고(`401`, 절대 수명), 계정을 다시 읽어 사용 중지·비밀번호 초기화·역할이 바뀐 세션도 끝내고(`401`), 임시 비밀번호를 바꾸기 전에는 비밀번호 바꾸기·내 정보·로그아웃 밖을 막는다(`403 ADMIN_PASSWORD_CHANGE_REQUIRED`) — `AdminSessionFilter`, 이슈 #47.

## 4. 데이터

### 4.1 표 구조는 `db/` 스크립트가 원본이다

```mermaid
flowchart LR
  erd["erd.md<br/>설계 · 이유"] --> sql["db/NN_*.sql<br/>표 구조"]
  sample["db/NN_*_sample.sql<br/>개발용 예시 데이터"]
  sql --> dev["docker compose<br/>DB를 처음 만들 때 차례로 돈다"]
  sample --> dev
  sql --> test["Testcontainers<br/>시험 DB를 띄울 때 돈다"]
  sql --> jpa["JPA 엔티티<br/>ddl-auto: none — 표를 만들지 않는다"]
```

- 표를 만드는 것은 `db/`의 SQL 스크립트이고, JPA는 표를 만들지 않는다(`ddl-auto: none`). 엔티티는 표·칸 이름을 `@Table`·`@Column`으로 적는다.
- 표를 바꿀 때는 새 번호 파일을 더한다. `main`에 병합된 스크립트는 고치지 않는다(이미 돌린 PC와 어긋난다 — [AGENTS.md](../AGENTS.md) 「DB」). 표·칸을 더하거나 바꾸는 PR은 [erd.md](erd.md)도 같이 고친다.
- 다국어(P2)는 원문 표를 그대로 두고 표마다 번역 표 `{원문 표}_TRANSLATION`을 더한다([erd.md](erd.md) 4장).

### 4.2 DB가 있는 곳

| 쓰임 | DB | 표를 만드는 것 | 예시 데이터 |
|---|---|---|---|
| 내 컴퓨터 개발 | `docker compose`의 PostgreSQL(`localhost:5433`) | DB 컨테이너를 처음 만들 때 `db/` 스크립트 | `db/*_sample.sql` |
| 시험(`./gradlew build`) | Testcontainers가 띄우는 PostgreSQL(`support/TestcontainersConfig`) | 시험 DB를 띄울 때 `db/` 스크립트 | API 시험은 넣지 않고 시험마다 자기 데이터를 넣는다. 스크립트 시험(`DbScriptsTest`)만 예시 데이터까지 돌려 본다 |
| 테스트 서버(6장) | 서버 안 도커의 PostgreSQL(밖으로 포트를 열지 않는다) | DB 볼륨을 처음 만들 때 `db/` 스크립트 | 가짜 데이터를 넣는다. 공개된 예시 관리자(`db/03_admin_sample.sql`)는 넣지 않는다 |

- 시험도 진짜 PostgreSQL로 돈다. 좌석 잠금처럼 DB마다 동작이 다른 부분이 핵심이라서다. 그래서 `./gradlew build`에는 도커가 켜져 있어야 한다.
- 호스트 포트가 5432가 아니라 5433인 것은 PC에 따로 설치한 PostgreSQL과 겹치지 않게 하려는 것이다.
- 스크립트는 DB 볼륨이 비어 있을 때만 돈다. 새 스크립트가 들어오면 그 파일만 SQL 도구로 돌리거나 DB를 새로 만든다(`docker compose down -v` — 로컬 데이터가 모두 지워진다).

### 4.3 개발용 예시 데이터

- `db/02_product_sample.sql`이 카테고리·상품·출발건 예시를 넣는다. 출발건은 DB를 만든 날부터 120일 치라, 날이 많이 지나면 DB를 새로 만든다.
- 예약 예시는 `db/14_reservation_values_sample.sql`의 2건과 `db/23_reservation_more_values_sample.sql`의 50건이다. 같은 휴대폰 번호의 예약이 있거나 조건에 맞는 예시 출발건이 없으면 해당 건은 건너뛴다.
  - 기존 로컬 DB에 20번까지의 표와 예시가 있다면 현금영수증 신청 여부를 추가하는 `db/22_reservation_cash_receipt_requested.sql`과 예약 예시 23번을 차례로 실행한다. 22번을 이미 적용했다면 23번만 실행한다. 21번은 상품 사진용이다.
- 예시 상품 그림은 서버가 `/dev-images/`로 내준다(`backend/src/main/resources/static/dev-images/`).
- 화면의 가짜 데이터(`src/mocks/`)는 예시 데이터와 번호·값을 맞춘다 [가정].

## 5. 개발 환경과 검사

```mermaid
flowchart LR
  subgraph pc["개발자 컴퓨터"]
    direction LR
    f["화면<br/>npm run dev :5173"]
    s["서버<br/>./gradlew bootRun :8080"]
    d[("PostgreSQL :5433<br/>docker compose")]
    f -- "/api · /files (Vite 프록시)" --> s
    s --> d
  end
  env[".env<br/>(저장소 맨 위)"] -.-> s
  env -.-> d
```

- 저장소 맨 위 `.env` 하나를 Docker Compose와 서버가 같이 읽는다(`.env.example`을 복사). 값은 커밋하지 않는다.
- 판 고정: Java 21, PostgreSQL 18(이미지 태그).
- 끝났다고 보고하기 전에 서버는 `./gradlew build`(시험 포함), 화면은 `npm run lint`와 `npm run build`를 통과시킨다([AGENTS.md](../AGENTS.md) 「실행·확인」).
- 자동 검사(CI, `.github/workflows/ci.yml`)가 PR마다, 그리고 `main`에 병합될 때 돈다. 서버는 `./gradlew build`, 화면은 `npm run lint`·`npm test`·`npm run build`다. `main`이 대상인 PR에서는 바뀐 쪽만 빌드한다. PR이 이미 병합된 `db/` 스크립트를 고치거나 지웠는지도 본다.

## 6. 배포

테스트 서버 한 대가 있다(2026-12-14). AWS EC2 리눅스 서버(Ubuntu 24.04, ARM)에 도커 컨테이너 네 개를 띄웠다. 화면과 API가 한 주소를 써서 세션 쿠키(`SameSite=Lax`)가 그대로 오가고 CORS 설정이 필요 없다.

> 시연할 때 브라우저에 비밀번호 창이 뜨면 팀장에게 따로 받은 공용 아이디와 비밀번호를 입력한다.

```mermaid
flowchart LR
  browser(["브라우저"])

  subgraph server["서버 한 대 — 도커"]
    caddy["Caddy<br/>HTTPS 앞단"]
    nginx["nginx<br/>화면(정적 파일)"]
    boot["Spring Boot"]
    db[("PostgreSQL")]
    dbvol[("DB 볼륨")]
    files[("올린 그림 볼륨")]
    caddy --> nginx
    nginx -- "/api · /files · /dev-images" --> boot
    boot -- "JPA" --> db
    db --> dbvol
    boot --> files
  end

  browser -- "443 — 어디서든 · 공용 비밀번호<br/>80 — 인증서 확인 · https로 넘기기" --> caddy
```

### 6.1 앞단과 HTTPS

- 밖으로 포트를 연 컨테이너는 Caddy(80·443)뿐이다. nginx·서버·DB는 도커 안쪽에서만 닿는다.
- 443번은 어디서든 닿는다(2026-12-14부터). 대신 앞단(Caddy)이 443번으로 오는 모든 요청(화면·`/api`·`/files` 등 어느 주소든)에 공용 아이디·비밀번호(HTTP 기본 인증)를 먼저 묻는다. 맞을 때만 nginx로 넘기고, 틀리거나 없으면 앞단이 `401`로 돌려보낸다. 이 `401`은 서버의 공통 응답 JSON이 아니라 앞단의 응답이고, 브라우저가 비밀번호 창을 띄우게 하는 `WWW-Authenticate` 머리글을 붙인다. 비밀번호 없이 누구나 들어오게 여는 것은 사이트 보안 점검 뒤다. 서버 관리 접속(SSH)은 팀장만 한다.
- 앞단은 `Authorization` 머리글을 nginx·Spring Boot로 넘기지 않는다. 공용 비밀번호를 입력해도 관리자 API(로그인·로그아웃 제외)를 쓰려면 관리자로 따로 로그인해야 한다(세션).
- Caddy가 Let's Encrypt 인증서를 저절로 받고 갱신한다. 80번은 누구나 닿지만 인증서 확인에 답하고 https로 넘기기(308)만 한다.
- 서버는 앞단이 넘긴 `X-Forwarded-Proto`로 https인지 보고 세션 쿠키(`JSESSIONID`)와 CSRF 쿠키(`XSRF-TOKEN`)에 `Secure`를 붙인다([api/member.md](api/member.md) 1.1). Caddy는 브라우저가 보낸 값을 버리고 자기가 받은 방식을 적어 넘긴다.
- 저장소의 `frontend/nginx.conf`는 이 머리글을 nginx가 받은 방식(`$scheme`)으로 덮어쓴다. Caddy 뒤에 그대로 두면 `http`가 넘어가 쿠키에 `Secure`가 붙지 않는다. 그래서 서버에는 Caddy가 준 값을 이어 넘기게(`$http_x_forwarded_proto`) 바꾼 설정을 올린다. 밖에서 nginx에 바로 닿으면 이 머리글을 꾸며 보낼 수 있어 nginx 포트는 열지 않는다.

#### 공용 비밀번호 관리

- 서버에서는 공용 인증 정보를 별도 설정 파일(`gate.caddy`)에 두고 Caddy 컨테이너에 읽기 전용으로 연결한다. 이 파일에서 비밀번호를 복원할 수 있으므로 파일도 비밀번호처럼 관리한다.
- 공용 아이디·비밀번호와 앞단 설정 파일은 저장소에 올리지 않는다. 앞단의 접근·오류 로그에도 아이디·비밀번호와 `Authorization` 머리글 값을 남기지 않는다.
- 팀장은 접속을 허용한 팀원에게만 공용 아이디와 비밀번호를 개인 메시지로 보낸다. 단체 대화방이나 이슈·PR에는 올리지 않는다.
- 현재 앞단은 인증 실패 횟수를 제한하지 않는다. 같은 IP 주소에서 반복해서 실패해도 자동으로 차단하지 않는다. 실패 횟수를 자동으로 집계하거나 알리는 기능도 없다.
- 길고 추측하기 어려운 비밀번호를 쓴다. 처음에는 영문과 숫자 중 16자를 무작위로 골라 만든다. 교체할 때도 무작위로 만든 16자 이상을 권한다.

비밀번호를 함께 쓰므로 한 사람의 접속 권한만 거둘 수 없다. 팀원이 빠지는 등 공유 대상이 바뀌거나 유출이 의심되면 팀장이 즉시 비밀번호를 바꾼다. 인증 실패가 급증했다는 제보를 받았을 때도 같은 절차를 따른다.

1. 팀장이 보관하는 배포용 원본부터 바꾼다. 이 값으로 서버의 인증 설정 파일을 다시 만들어 설정을 검사한 뒤 Caddy에 적용한다. 서버 파일만 고치면 다음 배포 때 이전 값으로 돌아간다.
2. `GET /api/ping`을 새 비밀번호로 호출해 `200`을 확인한다. 이전 비밀번호로도 따로 호출해 앞단이 `401`과 `WWW-Authenticate: Basic` 머리글로 거부하는지 확인한다. 두 값 모두 명령 기록에 남기지 않는다.
3. 두 결과를 모두 확인한 뒤 현재 접속을 허용한 팀원에게만 새 비밀번호를 개인 메시지로 보낸다.

### 6.2 DB와 예시 데이터

- DB 볼륨을 처음 만들 때 `db/` 스크립트가 차례로 돈다. DB 비밀번호는 서버의 `.env`에만 둔다.
- 시험에 쓸 가짜 데이터를 넣는다. 예시 약관(`db/04_content_values_sample.sql`)도 여기에 들어 있다. 약관 관리 화면(A-42)을 이번에 만들지 않아, 예시 데이터를 넣지 않고 DB를 만들면 필수 약관이 없어 예약 신청(C-10)이 끝나지 않는다([mvp-scope.md](mvp-scope.md) 0장 — 그때 약관을 넣는 방법은 아래 줄). 공개된 예시 관리자(`db/03_admin_sample.sql`)는 넣지 않는다. 비밀번호가 공개 저장소에 있어 누구나 로그인할 수 있기 때문이다. 대신 무작위로 만든 비밀번호의 BCrypt 해시로 첫 관리자(`SUPER`)를 넣는 스크립트를 따로 만들어, DB를 처음 만들 때 함께 돌린다. 이 비밀번호와 스크립트는 저장소에 두지 않는다.
- 예시 데이터 없이 만든 DB에는 팀에서 확인한 약관 문구를 따로 만든 등록 SQL로 넣은 뒤에 예약을 연다 [제안]. 시연용 DB는 예시 약관을 그대로 써도 된다.
  - 예약에 꼭 필요한 것은 시행 중인 이용약관·개인정보 수집·이용 동의·국내여행 표준약관·국외여행 표준약관 네 종류다. 예약 한 건은 공통 둘과 그 상품 지역의 여행약관 하나에 동의한다. 마케팅 정보 수신 동의는 선택이고, 받으려면 그 판도 넣는다. 소비자분쟁해결기준·개인정보처리방침은 동의를 받지 않고 약관·방침 화면(C-41)에 보이기만 하는데, 그 화면에 보이려면 확정한 판을 넣어야 한다([api/content.md](api/content.md) 약관 종류 표).
  - 등록 SQL에는 종류·제목·판·본문·시행 시각을 넣는다. 화면은 저장된 본문을 그대로 그리므로 본문은 허용한 태그만 쓴다(`contentHtml` — 상품의 `…Html`과 같은 규칙). 같은 종류·판이 이미 있으면 건너뛰고, 문구를 바꿀 때는 새 판을 더해 이전 동의가 가리키는 행을 남긴다.
  - 넣은 뒤 `GET /api/terms`에 시행 중인 필수 네 종류가 나오는지 보고, 국내·국외 예약을 하나씩 필수 약관에만 동의해 신청해 각각 동의 세 건(공통 둘과 그 지역의 여행약관)이 저장되는지 본다. 「전체 동의」를 누르면 마케팅 동의까지 저장된다.
- 예시 상품 그림의 주소는 `http://localhost:8080/dev-images/…`라 다른 컴퓨터에서는 보이지 않는다. DB를 만들 때 마지막에 도는 SQL로 `/dev-images/…`로 바꾸고, 서버에 올리는 nginx 설정에 이 주소도 Spring Boot로 넘기게 더했다.
- 이 서버에는 가짜 데이터만 넣는다. 화면을 시험할 때도 실제 이름·전화번호를 적지 않는다.
- 서버가 국외(호주) 지역에 있다. 서버를 국내 지역에 두는 것은 개인정보 국외 이전 고지를 피하려는 [가정]이다([requirements.md](requirements.md) 6장).
- 리눅스 서버와 Spring Boot·PostgreSQL 컨테이너의 시간대는 한국(`Asia/Seoul`)이다.

### 6.3 올리는 방법

- 팀장이 자기 컴퓨터에서 `main`의 한 커밋으로 서버·화면 이미지(각 폴더 `Dockerfile`의 `prod` 단계)를 ARM용으로 만들어 SSH로 보내고, 서버에서 Docker Compose로 켠다. 서버에서는 빌드하지 않는다. 이미지 태그는 커밋 번호 앞 7자다. `main`의 자동 검사(CI)가 통과하면 팀장 컴퓨터가 이 방법으로 새 이미지를 올린다. GitHub Actions가 올리는 것은 아니다.
- 올리는 스크립트와 서버용 Compose 파일은 이 저장소에 없다. 저장소의 `prod` 프로필은 내 컴퓨터에서 돌려 보는 확인용이라 구성이 다르다([README.md](../README.md)).
- 다시 올려도 DB와 올린 그림은 각각의 도커 볼륨에 남는다. `db/`에 새 스크립트가 생겼으면 그 파일만 DB에 돌리고 서버의 스크립트 폴더에도 넣는다. 예시 데이터(`_sample.sql`)는 저절로 돌리지 않는다.
- 이 서버에서 DB를 새로 만들 때는 DB 볼륨과 올린 그림 볼륨을 함께 지운다. 그래서 예약과 올린 그림이 모두 없어지고 예시 데이터로 돌아간다. DB 볼륨만 지우면 그림 파일은 남지만, 어느 상품의 그림인지 적은 기록이 사라져 화면에 나오지 않는다.
- 올린 뒤마다 아래를 본다.
  - 공용 비밀번호 없이 부르면 화면·API 모두 앞단의 `401`이고 `WWW-Authenticate: Basic` 머리글이 붙는다.
  - 공용 비밀번호를 넣고 상품 목록 → 예약 신청 → 관리자 확인이 된다.
  - 공용 비밀번호를 넣고 관리자 로그인 없이 관리자 예약 목록(`GET /api/admin/reservations`)을 부르면 서버의 공통 응답 JSON으로 `401`(`UNAUTHORIZED`)이다. 앞단의 `401`과 헷갈리지 않게 응답 본문으로 가린다.
  - 6.1의 두 쿠키에 `Secure`가 붙는다.

### 6.4 아직 없는 것

- 매일 자동 백업([requirements.md](requirements.md) 6장)과 오류 알림이 없다.
- 앞단의 공용 비밀번호 인증 실패 횟수 제한과, 실패를 자동으로 집계하거나 알리는 기능이 없다. 인증 실패가 급증했다는 제보를 받으면 팀장이 비밀번호를 바꾼다(6.1).
- 올린 그림은 서버 디스크에 있다. 서버를 새로 만들거나 여러 대로 늘릴 때는 그 폴더를 옮기거나 오브젝트 스토리지로 바꾼다(7장).

## 7. 정한 것과 아직 정하지 않은 것

| 항목 | 지금 | 근거 |
|---|---|---|
| 파일 저장(그림 업로드) | 지금은 서버 디스크의 폴더 하나(테스트 서버에서는 도커 볼륨)에 두고 `common/storage/FileStorage` 인터페이스 뒤에 숨긴다. 서버를 새로 만들거나 늘릴 때 오브젝트 스토리지 + CDN으로 바꿀지 [미확정] | [mvp-scope.md](mvp-scope.md) T4, [api/README.md](api/README.md) 3.7 |
| 리치텍스트 편집기 | 정했다 — 편집기는 Tiptap(`src/components/RichTextEditor.jsx`)이고, 서버가 저장할 때 `HtmlSanitizer`(jsoup)로 허용한 태그만 남긴다 | mvp-scope T7 |
| 좌석 동시성 제어 | 정했다 — 출발건 행을 비관적 잠금(`SELECT … FOR UPDATE`)으로 잠근 뒤 남은 자리를 확인한다(`DepartureRepository.findByIdForUpdate`) | mvp-scope T9, [erd.md](erd.md) 5.2 |
| 백업·오류 알림 | 요구는 매일 백업이고, 테스트 서버에는 둘 다 아직 없다(6.4). 오류 알림 방법은 [미확정] | mvp-scope T10 |
| 외부 연동 | 소셜 로그인(카카오·네이버·구글)은 개발 중에 시험 API로 확인한다. 카드결제는 업체의 시험용 키만 쓴다. [예약 명세 1.7.1](api/reservation.md#171-켜는-조건과-시험용-키)의 조건을 모두 갖출 때까지 카드 신청은 꺼 둔다. 서버 시험에서는 업체 연결을 가짜 구현으로 바꾼다. 알림톡은 가짜 발송기만 쓴다(3.2). 알림톡 API 호출·문자 발송·발송 이력 저장은 하지 않는다 | [mvp-scope.md](mvp-scope.md) 0장·2장 |
| 비회원 조회 확인 토큰을 화면이 둘 곳 | 정했다 — 브라우저 탭의 `sessionStorage`에 예약번호마다 둔다 | 2장 |
| 상품 화면 검색 노출 | [미확정] | 2장 |
