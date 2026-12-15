# AGENTS.md — 이음여행 팀 프로젝트

팀원이 쓰는 코딩 에이전트(Claude Code, Codex, ChatGPT 등)와 사람이 함께 따르는 지침이다. Codex는 이 파일을 바로 읽고, Claude Code는 `CLAUDE.md`를 거쳐 읽는다.

- 이 파일을 바꿀 때는 PR로 팀 합의를 거친다.
- ChatGPT 웹·앱은 저장소 파일을 저절로 읽지 않는다. ChatGPT 「프로젝트」의 지침 칸에 이 파일을 붙여 넣고, 이 파일이 바뀌면 다시 붙여 넣는다.
- 짧게 유지한다(Codex가 읽는 한도 32KiB 안). 길어지는 세부는 `docs/`에 쓰고 여기서는 가리킨다.

## 프로젝트

- 여행사 홈페이지다. 고객 화면(상품 보기·예약 신청·예약 조회·게시판), 관리자 화면(상품·출발일·예약 처리), 둘이 부르는 서버 API로 이루어진다.
- 기준 문서는 `docs/`에 있다. 기능을 만들기 전에 관련 장을 먼저 읽는다.
  - 범위: `requirements.md`(요구사항), `mvp-scope.md`(이번에 만드는 범위)
  - 화면: `screens.md`(화면 ID — 고객 `C-`, 관리자 `A-`), `ui/`(UI설계서 — 화면 그림과 번호 붙인 요소 표)
  - 데이터: `erd.md`(표·칸), `user-flow.md`(예약 상태 코드와 흐름)
  - API: `api/README.md`(공통 규칙), `api/<영역>.md`(영역별 명세)
- 문서에 없는 기능·표·칸·화면·API를 임의로 만들지 않는다. 요구가 불분명하거나 문서와 다르면 추측하지 말고 사람에게 묻는다. 모양을 바꿔야 하면 문서부터 고친다.
- `requirements.md`에 문장이 있어도 `mvp-scope.md`에서 이번 범위에 넣지 않은 기능은 만들지 않는다. 먼저 1장 MVP를 만들고, 그 밖으로 넓히는 것은 회의에서 정한다(0장).
- 개발과 시험은 가짜 데이터로 한다. 실제 고객 정보·실제 사업자 정보는 코드·데이터·문서에 넣지 않는다.
- 만드는 순서: 세로 한 줄(상품 등록 → 목록·상세 → 예약 신청 → 관리자 확인)을 먼저 끝까지 돌게 만들고, 그다음 영역별로 넓힌다. 일정: 마지막 날은 2026-12-24이고, 12-22까지 마무리한다. 중간 점검(세로 한 줄 완성)은 2026-12-15(화)이다. 발표일·제출 기한·기능 마감일은 [미확정]이다.

## 기술 스택

- 서버: Spring Boot 4.2, Java 21, Gradle. REST API만 만든다(화면은 React가 그린다). Spring Data JPA, Spring Security(세션 로그인)·OAuth2 Client(카카오·네이버·구글), Bean Validation, Lombok.
- DB: PostgreSQL 18(도커 `postgres:18-alpine`), 드라이버 `org.postgresql:postgresql`. 표는 `db/`의 SQL 스크립트로 만든다(JPA `ddl-auto: none`).
- 화면: React 19 + Vite + react-router, JavaScript(JSX). 고객 화면과 관리자 화면(`/admin`)을 한 앱(`frontend/`)에 둔다.
- 쓰지 않는다: MyBatis, JSP·Thymeleaf 화면, jQuery, TypeScript, Next.js, Flyway, 상태 관리 라이브러리(Redux 등), QueryDSL. 여러 조건 검색은 Specification으로 하고(「DB」), 그것으로 버거우면 그 영역 담당이 이유를 정리해 서버 공통 담당에게 요청한다.
- 의존성(`build.gradle`·`package.json`)을 더하거나 판을 바꾸는 일은 공통 담당이 한다. 에이전트는 더하지 않고, 필요하면 이유를 정리해 사람에게 요청한다.
- Boot 방식을 설명할 때는 Spring Legacy(XML 설정·JSP·Tomcat 배포)와 무엇이 다른지 함께 알려 준다.

## 실행·확인

- 처음 한 번 할 일은 `README.md` 「처음 한 번」에 있다.
- DB `docker compose up -d`(저장소 맨 위, `localhost:5433`) · 서버 `cd backend` → `./gradlew bootRun`(Windows `gradlew.bat bootRun`) · 화면 `cd frontend` → `npm run dev`.
- 끝났다고 보고하기 전에 서버는 `./gradlew build`(테스트 포함), 화면은 `npm run lint`와 `npm run build`를 통과시킨다. 돌리지 못한 확인은 못 했다고 쓴다.

## 개발 환경(Windows·맥)

- 파일 경로는 문자열로 이어 붙이지 않고 `Path.of(폴더, 이름)`을 쓴다.
- 파일·폴더·주소 이름은 대소문자까지 똑같이 쓴다(배포 서버인 리눅스는 대소문자를 가린다). 대소문자만 바꾸는 이름 변경은 `git mv`로 한다.
- 모든 파일은 UTF-8로 저장한다. 줄바꿈은 `.gitattributes`가 맞춘다.
- 사람마다 다른 값(DB 비밀번호, 키)은 `.env`에 둔다. 공통 설정 파일을 자기 PC 값으로 고쳐 커밋하지 않는다.
- IDE가 만드는 파일(`bin/`, `.idea/`, `.settings/`, `.vscode/`의 개인 설정)은 커밋하지 않는다.
- 서버 시간대는 한국(`Asia/Seoul`)이다. 신청 시각 같은 값은 서버가 정하고, 화면이 보낸 시각을 믿지 않는다.

## 폴더·이름

- 저장소: `backend/`(서버), `frontend/`(화면), `db/`(표·초기 데이터 스크립트), `docs/`(기준 문서), `docker-compose.yml`(DB).
- 서버 패키지는 `com.ieumtour.<영역>.<계층>`이다.
  - 영역: `product`(상품·출발일·카테고리), `reservation`(예약·좌석), `member`(회원·관리자 계정·로그인·관리자 대시보드), `content`(게시판·약관·회사 정보). 여럿이 함께 쓰는 것은 `common`.
  - 계층: 수업과 같은 `controller`·`service`·`repository`·`entity`·`dto`.
- 클래스 이름: 영역(`product`·`reservation`·`member`·`content`)의 Controller·Service는 영역 이름으로 시작하고, 관리자 화면용은 앞에 `Admin`을 붙인다(`ProductController`, `AdminProductController`, `AdminProductService`). 관리자 계정·로그인은 `Admin`으로 시작한다(`AdminAuthService`, `AdminMeController`). 엔티티와 Repository는 엔티티 이름으로 짓고(`Departure`, `DepartureRepository`, `AdminUser`), 코드 값 enum은 그 값이 나타내는 것으로 짓는다(`DepartureStatus`, `AgeType`, `AdminRole`). DTO는 용도를 붙인다(`CategoryResponse`, `AdminProductListItem`, `AdminProductSearchCondition`).
- 표·칸 이름은 `docs/erd.md` 그대로 쓰고, 엔티티에 `@Table`·`@Column(name = …)`으로 적는다. 표·칸 이름은 소문자 snake_case, Java 필드는 카멜 케이스다. SQL 예약어(`user`·`order`·`group`·`date`·`comment` 등)는 이름으로 쓰지 않는다.
- 화면 폴더: 고객은 `src/pages/<영역>/`, 관리자는 `src/pages/admin/<영역>/`, 함께 쓰는 부품은 `src/components/`. 관리자 틀에서 열 화면(목록·등록·수정·상세 등)은 화면 담당자가 자기 영역의 `src/pages/admin/<영역>/routes.jsx`에 주소와 화면을 등록한다. 이미 메뉴에 있는 주소는 등록하면 준비 중 안내가 실제 화면으로 바뀐다. 하위 화면의 주소는 해당 메뉴 주소 아래에 둔다. 새 메뉴 항목은 화면 공통 담당에게 요청한다.
- 서버 호출은 `src/api/<영역>.js`의 함수로만 한다. 서버가 아직 없을 때는 같은 함수가 `src/mocks/<영역>.js`의 가짜 데이터를 돌려준다. 화면은 함수만 부르므로 서버가 붙어도 고치지 않는다.
- 화면 파일 맨 위 주석에 화면 ID(`C-02` 등)를 적는다. 상태 코드·표·화면 ID는 설계 문서의 이름을 그대로 쓴다. 바꿔야 하면 문서부터 고친다.
- 코드 값(상태 등)에 붙이는 한글 이름은 화면의 `src/utils/labels.js` 한 곳에 모은다. 영역마다 자기 코드의 이름을 이 파일에 더하고, 화면마다 따로 적지 않는다.

## API

- 만들거나 부르기 전에 `docs/api/README.md`와 그 영역의 명세를 읽는다. 요점: 고객 API는 `/api/<자원>`, 관리자 API는 `/api/admin/<자원>` · 응답은 `{ success, data, error }`(파일 받기 주소만 성공 응답이 파일) · 금액은 원 단위 정수 · 날짜+시각은 `+09:00`을 붙인다 · 목록 쪽 번호는 0부터.
- 명세에 없는 API는 만들지 않는다. 화면과 서버 담당이 다르면 명세를 먼저 고치고(PR) 양쪽이 맞춘다.

## 수정 범위

- 자기 영역 안에서만 고친다. 다른 영역의 기능이 필요하면 그 영역 Service의 public 메서드를 부른다. Controller끼리 부르지 않는다. 필요한 메서드가 없으면 직접 만들지 말고 담당자에게 메서드 이름·입력·반환값을 정리해 요청한다.
- 다른 영역의 표를 조회에서 읽는 것(JOIN·연관)은 된다. 화면에 필요한 칸만 가져온다. 다른 영역의 표를 바꾸는 코드(저장·수정·삭제)는 두지 않고 그 영역 Service를 부른다.
- 아래 공통 파일은 담당자만 고친다. 에이전트는 고치지 않고 필요한 변경만 제안한다. 단, 서버 API 담당자는 아래 화면 공통 항목에 적힌 자기 묶음 전환을 직접 하거나 에이전트에 맡길 수 있다.
  - `build.gradle`·`settings.gradle`·`application*.yml`·`common` 패키지(보안·공통 응답·예외 처리) → 서버 공통 담당
  - `package.json`·`vite.config.js`·`src/App.jsx`·`src/components/`·`src/api/client.js`·`src/utils/`·레이아웃·전역 CSS → 화면 공통 담당(영역은 `src/utils/labels.js`에 자기 코드의 한글 이름만 더한다. 예상 금액 `src/utils/estimate.js`의 금액 규칙은 예약 금액 계산의 주인, 인원 규칙은 C-04의 주인이 정한다)
    - 서버 API 담당자는 자기 묶음의 호출이 모두 준비되면 그 API PR에 `src/api/client.js`의 `MOCK_API_GROUPS`에서 자기 묶음 줄을 지우는 변경을 함께 넣는다. `npm run dev`에서 실제 서버 응답으로 화면을 확인하고, 작성자가 아닌 화면 공통 담당 한 명이 승인한다.
    - 서로의 데이터를 쓰는 묶음은 담당자끼리 시점을 맞춰 한 PR에서 함께 전환한다. 첫 시연의 신청서용 출발건·고객 예약·약관은 화면 공통 담당이 [전환 이슈 #219](https://github.com/fds213/ieum-tour-team/issues/219)에서 함께 바꾼다. 선행 API와 취소 요청 화면의 처리 순서는 [첫 시연 이슈 #251](https://github.com/fds213/ieum-tour-team/issues/251)을 따른다. `src/mocks/`는 `npm run dev:mock`에서 계속 쓴다.
  - `db/`·`docs/erd.md` → DB 담당
  - `docker-compose.yml`·`.github/` → 팀장
  - `AGENTS.md`·`docs/`의 기준 문서 → 팀 합의
- 영역마다 두 사람이 짝을 지어 API·화면을 끝까지 만들고 자기 표는 칸·제약을 설계하며(스크립트는 「DB」), 짝끼리 리뷰한다. 화면·API·표마다 주인은 한 사람이다(아래 담당 칸). 짝의 것이 필요하면 직접 고치지 않고 주인에게 요청한다.

| 영역 | 범위(화면 ID는 `docs/screens.md`) | 담당 — 주인과 맡는 것 |
|---|---|---|
| 상품 | 상품·카테고리·출발일·좌석 수(C-01–C-04, A-10–A-14, A-16, A-20–A-25) | `yohan-02` 상품·카테고리(C-01–C-04 — C-04 화면 전체, A-10–A-14, A-16) · `kddong991121` 출발일·좌석 잡기·풀기·행사취소·명단 파일(A-20–A-25, C-04 안의 출발일 달력 부품과 출발건 API) |
| 예약·결제 | 예약 신청·조회·취소·입금·환불(C-10–C-14, A-30–A-35), 좌석 잠금, 금액 계산 | `wishufeelthesame` 고객 쪽·금액 계산·좌석 잠금 방식·조회 확인·환불(C-10–C-14, A-35, 조회 확인·환불 표) · `jbjsw0716` 관리자 쪽·상태 바꾸기·입금·메모(A-30–A-34, 예약·여행자·상태 이력·입금·메모 표) |
| 콘텐츠·운영 | 게시판·약관·회사 소개·사이트 설정·대시보드·관리자 로그인(C-30–C-32, C-40, C-41, A-01, A-02, A-40–A-42, A-47, A-49, A-51). 머리글·바닥글(C-50·C-51)은 화면 공통 `fds213`이 그리고, 들어갈 값과 요구는 `ksw1748`이 정한다 | `ksw1748` 게시판·약관·회사 소개·사이트 설정·대시보드(C-30–C-32, C-40, C-41, A-02, A-40–A-42, A-49, A-51) · `fds213` 관리자 로그인·계정(A-01, A-47) |

- 좌석 수(`reserved_pax`)는 상품 Service의 좌석 잡기·풀기 메서드(주인 `kddong991121`)로만 바꾸고, 예약 쪽이 예약을 바꾸는 트랜잭션 안에서 부른다. 잠금 방식은 예약 담당 `wishufeelthesame`이 정한다(「핵심 로직」). 행사취소(A-24)는 상품 Service가 트랜잭션을 열고 예약 Service의 일괄 취소(주인 `jbjsw0716`)를 부른다. 메서드 이름·입력·반환은 주인이 이슈로 정한다.
- 표의 주인은 위 담당 칸에 적은 사람이다(상품·카테고리 표 `yohan-02`, 출발건·가격 표 `kddong991121`, 약관·약관 동의 기록·사이트 설정·게시판 표 `ksw1748`, 관리자 계정 표 `fds213`, 예약 쪽 표는 예약·결제 칸). 표 주인은 칸·제약 설계를 이슈로 내고, `db/` 스크립트는 DB 담당이 쓴다(아래 「DB」). 표 주인이 DB 담당이면 자기 표를 직접 쓴다.
- MVP 밖(P2·[조건부])은 확정되면 이 영역이 맡는다: 회원·소셜 로그인·마이페이지·포인트·권한(C-20–C-25, C-27, A-46, A-48)은 콘텐츠·운영, 대기예약(A-36)·미입금 자동 해제·카드결제 테스트 연동은 예약·결제, 상품 옵션(A-15, [조건부])은 `yohan-02`(예약 쪽 옵션 표는 `wishufeelthesame`). 이번에 만들지는 `docs/mvp-scope.md`를 따르고, 넓히는 것은 회의에서 정한다.

| 공통 역할 | 담당 |
|---|---|
| 팀장·통합 | `fds213` |
| 서버 공통(보안·공통 응답·예외) | `fds213` |
| 화면 공통(레이아웃·부품·API 호출) | `jbjsw0716`·`fds213` |
| DB(스크립트 작성·취합·`erd.md`) | `jbjsw0716`·`fds213`·`kddong991121` |

- 승인은 한 PR에 한 명이면 된다(룰셋). 영역 파일만 바꾼 PR은 짝이, 공통 파일이 섞인 PR은 그 공통 담당 가운데 작성자가 아닌 사람이 승인한다. 담당이 한 사람뿐인 파일(서버 공통·팀장 파일 — `fds213`)은 다른 팀원 1명이 승인한다.

- 담당이 바뀌면 이 표와 `.github/CODEOWNERS`를 같이 고친다. 팀장·서버 공통·화면 공통 담당이 바뀌면 Dependabot이 여는 PR의 담당자(`.github/dependabot.yml`의 `assignees`)도 고친다. 브랜치에 붙이는 이니셜은 「Git」의 표에 있다.

## DB

- 각자 PC의 도커에 PostgreSQL을 하나씩 띄운다. `db/`의 번호 붙인 스크립트(`01_…sql`, `02_…sql`)는 DB 컨테이너를 처음 만들 때 차례로 돈다. 이름이 `_sample.sql`로 끝나는 파일은 개발용 예시 데이터이고, 시험 DB에는 넣지 않는다(빈 DB에 스크립트가 모두 도는지 보는 `DbScriptsTest`만 예시까지 돌린다).
- 표를 바꿀 때는 새 번호 파일을 더한다. `main`에 병합된 스크립트는 고치지 않는다(이미 돌린 PC와 어긋난다). 새 스크립트가 들어오면 그 파일만 SQL 도구로 돌리거나, DB를 새로 만든다(`docker compose down -v` → `docker compose up -d`. 로컬 가짜 데이터가 모두 지워진다).
- 표 주인이 칸·제약 설계를 이슈로 내면 DB 담당이 스크립트와 `docs/erd.md`를 같은 PR로 고친다. 누가 쓰는지: `yohan-02`·`kddong991121`·`ksw1748`의 표(상품·카테고리·출발건·가격, 약관·약관 동의 기록·사이트 설정·게시판·회사 연혁)는 `kddong991121`, 예약 쪽 표는 `jbjsw0716`, 관리자 계정 표는 `fds213`.
- 이 PR은 쓴 사람이 아닌 DB 담당 1명이 승인한다. 표 주인은 `CODEOWNERS`로 저절로 요청되지 않으니 「Reviewers」에 직접 더해 설계대로인지 보게 한다. 에이전트는 다른 영역의 표 스크립트를 쓰지 않는다.
- 표·조회를 쓰는 법:
  - 조회는 JPA 메서드와 JPQL(`@Query`)로 쓴다. 검색 조건이 여럿이면 Specification을 쓴다(본보기: `ProductSpecs`). SQL을 직접 쓰는 native 쿼리는 쓰지 않고, 꼭 필요하면 PR에 이유를 적는다.
  - 키는 `bigint generated by default as identity`(엔티티는 `GenerationType.IDENTITY`)로 만든다. 시퀀스를 따로 만들지 않는다.
  - 일시는 `timestamptz`(엔티티 `Instant`), 날짜만은 `date`(`LocalDate`), 시각만은 `time`(`LocalTime`)이다.
  - 참/거짓은 `boolean`, 금액은 원 단위 정수 `bigint`다. 코드 값은 `varchar`에 `check` 제약을 걸고(엔티티는 `@Enumerated(EnumType.STRING)`), PostgreSQL enum 타입은 쓰지 않는다.

## 로그인·보안

- 로그인은 Spring Security 세션 방식이다(수업과 같다). 화면은 개발 중 Vite 프록시로 서버를 같은 주소처럼 부른다. 로그인·CSRF 처리는 서버 공통 담당이 만든 본보기(`common/config/SecurityConfig`)를 따른다. 로컬에서는 관리자 계정 표의 예시 관리자(`db/03_admin_sample.sql`)로 로그인한다. 관리자 API 시험은 `@WithMockUser` 대신 시험용 관리자(`backend/src/test/resources/member/`)와 `@WithLoginAdmin`을 쓴다. 지금 관리자의 번호는 `@AuthenticationPrincipal LoginAdmin`에서 꺼낸다.
- 관리자 API(`/api/admin/**`)는 Security에서 관리자 역할만 통과시킨다. 메뉴를 숨기는 것만으로 권한을 처리하지 않는다.
- 내 예약처럼 데이터마다 다른 권한은 Service에서 확인한다. 주소나 파라미터의 ID만 바꿔서 남의 자료를 볼 수 없어야 한다. 로그인 사용자 정보는 서버의 인증 정보에서만 꺼낸다.
- 비밀번호는 BCrypt로 해시해 저장한다. 비밀번호·인증 코드·비회원 조회 확인 토큰은 로그에 남기지 않는다.
- JPQL에 입력값을 문자열로 이어 붙이지 않고 파라미터(`:이름`)로 넘긴다. 정렬 칸처럼 칸 이름을 입력으로 받으면 서버가 허용 목록으로 확인한다.
- 관리자가 쓴 HTML(`…Html` 칸)은 `src/components/RichText.jsx`로만 그린다. HTML을 거르는 것은 서버가 저장할 때 하고(`docs/api/product.md`), 거르는 시험을 함께 넣는다. `dangerouslySetInnerHTML`을 다른 곳에 쓰지 않는다 — 고객이 입력한 글(이름·요청사항 등)에 쓰면 스크립트가 실행될 수 있다.
- 올린 파일(상품 이미지 등)은 확장자와 실제 파일 형식을 함께 확인하고, 저장 이름은 UUID로 새로 만든다(올린 사람이 붙인 이름을 경로에 쓰지 않는다). 저장은 저장·읽기·삭제 메서드를 가진 인터페이스 하나로 감싼다 — 저장 위치가 [미확정]이라 나중에 바꿀 수 있게(`docs/architecture.md`).
- 비밀값(DB 비밀번호, OAuth 시크릿, 결제 테스트 키, AI API 키)은 커밋하지 않는다. `.env`에 두고, 값을 비운 `.env.example`만 올린다. 이 저장소는 공개 저장소다. 실수로 올린 비밀값은 커밋을 지워도 기록에 남으니 바로 그 키를 새로 발급받는다.

## 핵심 로직(예약·좌석·결제·로그인)

- 구조와 이유(트랜잭션 범위, 잠금 방식)는 담당자가 먼저 정해 이슈나 PR에 적고, 그 뒤에 AI에게 맡긴다.
- 이 부분의 PR에는 작성자가 "이렇게 만든 이유"를 자기 말로 쓰고 핵심 상황 테스트를 넣는다. 담당이 아니어도 모두 읽는다(발표 질의에 누구나 답할 수 있게).
- `@Transactional`은 Service에 붙인다. 외부 호출(결제 승인·메일·알림)은 트랜잭션 안에서 하지 않는다.
- 좌석: 동시에 신청해도 남은 자리가 0 아래로 내려가지 않아야 한다. 조건부 UPDATE 뒤 바뀐 행 수 확인과 비관적 잠금(`@Lock(PESSIMISTIC_WRITE)`) 가운데 예약 담당이 골라 PR에 쓴다. "조회해 보고 → 저장"으로 확인하지 않는다(동시 신청이 뚫는다).
- 결제는 테스트 연동까지다. 실제 돈이 오가지 않는다.

## 테스트

- JUnit 5 + Spring Boot Test. `@DisplayName`에 한국어로 시나리오를 적는다.
- DB를 거치는 시험은 Testcontainers가 도커로 잠깐 띄운 PostgreSQL에서 돈다(`support/TestcontainersConfig`). 도커가 켜져 있어야 `./gradlew build`가 된다.
- 꼭 넣는 것: 좌석 동시 신청, 예약 상태 바꾸기(`docs/user-flow.md`가 허용한 것만), 금액 계산, 권한 없이 남의 예약·관리자 API를 부르면 거절.

## Git

수업에서 배운 흐름(기능 브랜치 → PR → 다른 팀원 검토 → `main` 병합)에 규칙 몇 개를 더했다.

- `main` 하나를 통합 브랜치로 쓰고, 항상 실행되는 상태로 둔다. `main`에 직접 push하거나 강제 push하지 않는다(룰셋이 막는다).
- 작업 하나 = 이슈 하나 = 브랜치 하나 = PR 하나(사전 시험 `test/`만 PR 없이 이슈로 끝낸다 — 아래). 이슈를 먼저 만들고(양식 있음) 자기를 담당자로 지정한다.
- 끝난 이슈는 닫는다. PR 하나로 끝나는 이슈는 PR 본문의 `Closes #이슈번호`로 병합 때 저절로 닫힌다. 여러 PR에 걸친 이슈(설계 제안 `[제안]`, 서버와 화면을 나눈 일 등)는 중간 PR에 `Refs #이슈번호`를 쓰고 마지막 PR에만 `Closes`를 쓴다 — 중간 PR에 `Closes`를 쓰면 남은 일이 있는데 이슈가 닫힌다. 할 일이 끝났는데 이슈가 열려 있으면 이슈 작성자가 닫고, 남은 일이 있으면 다른 이슈로 옮긴 뒤 닫는다. 날짜와 담당을 적은 작업표 이슈는 완료 기준을 다 채웠거나 남은 일을 다음 작업표로 옮긴 뒤 작성자가 닫는다.
- 브랜치 이름 끝에는 만든 사람의 이니셜(아래 표)을 붙인다. 접두어(`feature/` 등) 뒤는 영어 소문자와 하이픈만 쓴다. 브랜치 목록에서 주인이 보이고 사람끼리 이름이 겹치지 않는다. 이니셜이 끝에 있어야 이름순으로 정렬할 때 영역끼리 모인다.
  - `feature/<영역>-<기능>-<이니셜>`: 기능(예: `feature/product-list-jw`)
  - `fix/<영역>-<내용>-<이니셜>`: 버그(예: `fix/reservation-seat-count-jw`)
  - `docs/<내용>-<이니셜>`: 문서만 고칠 때(예: `docs/api-reservation-jw`)
  - `test/<영역>-<내용>-<이니셜>`: 사전 시험 — 라이브러리나 방식을 미리 돌려 본다. 병합하지 않으므로 PR을 열지 않고, 결과(쓸지와 그 이유)를 이슈에 적어 닫는다. 시험 코드를 기능 브랜치에 섞지 않는다.

| GitHub 아이디 | 이니셜 |
|---|---|
| `fds213` | `jw` |
| `yohan-02` | `yh` |
| `kddong991121` | `sj` |
| `wishufeelthesame` | `jh` |
| `jbjsw0716` | 정하는 중 |
| `ksw1748` | `ksw` |

- 이니셜은 각자 정한다(영문 이름 두 글자, 겹치면 세 글자 — 제안). 정하면 담당표 PR(#12)에 댓글로 남기고, 팀장이 모아 이 표를 채운다. 나중에 바꿀 때도 팀장에게 알린다.

- 한 브랜치는 한 사람이 맡는다. 남의 브랜치에 커밋해야 하면 주인에게 먼저 말한다.
- 이름 규칙은 새로 만드는 브랜치부터 쓴다. 이미 PR을 연 브랜치의 이름은 바꾸지 않는다.
- 시작할 때: `git switch main` → `git pull` → `git switch -c <브랜치>`.
- 작업 중에 `main`의 새 내용을 받을 때: `git fetch origin` → `git merge origin/main`. rebase와 강제 push는 하지 않는다.
- 커밋: 파일을 골라 `git add <파일>`로 올린다(`git add .`는 비밀값·IDE 파일까지 올린다). 메시지는 `[영역] 작업 내용`(예: `[product] 상품 목록 API`).
- 파일 하나는 50MB 아래로 둔다(GitHub는 50MiB가 넘으면 경고하고 100MiB가 넘으면 push를 거절한다). 영상처럼 큰 파일은 저장소 밖에 두고 링크를 적는다. Git LFS는 쓰지 않는다.
- PR: 양식을 채우고 본문에 `Closes #이슈번호`를 쓴다(여러 PR에 걸친 이슈의 중간 PR은 `Refs #이슈번호` — 위). 연 뒤 오른쪽 칸을 채운다 — Assignees는 자기, Labels는 이슈와 같은 라벨, Reviewers는 아래 「리뷰」. 명령으로 열면 `gh pr create --assignee @me --label 문서`(라벨은 이슈 것)로 열고, 빠진 리뷰어는 연 뒤 `gh pr edit --add-reviewer <아이디>`로 더한다. 바꾼 줄이 500줄을 넘으면 나눈다. 하루 단위로 작게 올리고, 마지막에 몰아서 합치지 않는다.
- 리뷰: 짝 1명이 승인해야 병합된다(공통 파일·`db/`가 섞인 PR의 승인자는 「수정 범위」·「DB」). 바꾼 파일의 담당은 `.github/CODEOWNERS`대로 「Reviewers」에 자동으로 요청된다(초안 PR은 「Ready for review」로 바꿀 때). PR을 연 뒤 들어온 사람을 보고, 빠진 사람은 바꾼 파일의 담당에 맞춰 직접 더한다 — 담당이 작성자 한 사람뿐인 파일은 다른 팀원 1명, `AGENTS.md`·기준 문서처럼 팀 합의로 고치는 파일은 팀원 모두. 자동 요청이 빠지는 때: 작성자 자신이 그 파일의 유일한 담당일 때(예: `fds213`이 `AGENTS.md`·`.github/`·서버 공통을 고칠 때), 담당 줄이 없는 파일(맨 위 `README.md`·`.gitignore`·`.env.example` 등)만 바꿨을 때, `db/` PR에서 표 주인이 DB 담당이 아닐 때(「DB」). 리뷰는 반나절 안에 한다. 승인 뒤 커밋을 더 올리면 승인이 풀리니 다시 받는다. 에이전트로 1차 리뷰를 해도 되지만 승인은 사람이 한다.
- 병합: 승인을 받으면 작성자가 **Create a merge commit**으로 병합한다(충돌·실행 확인 책임이 작성자에게 있다). 예외로, 비밀값을 올렸다가 지운 커밋이 든 PR만 **Squash and merge**로 넣어 그 커밋이 `main` 기록에 남지 않게 한다. 그래도 브랜치·PR 기록에는 남으니 병합보다 먼저 그 키를 새로 발급받고(옛 키는 못 쓰게 한다) 팀장에게 알린다(「로그인·보안」). 병합한 원격 브랜치는 자동으로 지워진다. 그 뒤 모두 `git switch main` → `git pull`.
- `main`이 깨지면 깨뜨린 사람이 먼저 고치고, 그동안 다른 병합은 멈춘다.
- 점검 시점(세로 한 줄 완성, 기능 마감, 제출 전)에 팀장이 태그(`v0.1`, `v0.2` …)를 붙인다. 붙이기 전에 확인하는 것은 `README.md` 「점검 태그」에 있다.

## AI 사용

- AI가 쓴 코드도 올린 사람이 설명할 수 있어야 한다. 이해하지 못한 코드는 올리지 않는다.
- 새 기능은 본보기(상품 예시 한 줄: 엔티티 → Repository → Service → Controller → `src/api` 함수 → 화면)와 같은 모양으로 만든다.
- 여러 영역이나 공통 파일에 걸친 큰 변경은 하지 않는다. 필요하면 계획을 먼저 사람에게 보인다.
- 에이전트는 사람이 시키지 않으면 commit·push·PR 생성·병합을 하지 않는다.
- 작업이 끝나면 무엇을 왜 바꿨는지 짧게 요약한다.
- 확정되지 않은 내용은 [가정]·[미확정]으로 표시하고, 임의로 정해 구현하지 않는다.
- 답·주석·문서는 한국어로 쓴다. 메서드 바로 위에 역할을 한 줄 주석으로 단다(테스트는 `@DisplayName`이 대신한다).
- 개인 지침 파일(`CLAUDE.local.md`, Codex의 `~/.codex/AGENTS.md`)은 각자 만들어도 된다. 이 저장소에는 커밋하지 않는다.
