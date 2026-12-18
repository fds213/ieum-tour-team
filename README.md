# 이음여행 홈페이지 — 팀 프로젝트

여행사 홈페이지(상품 보기·예약 신청·예약 조회·관리자 처리)를 만드는 팀 프로젝트다. 작업 규칙은 [AGENTS.md](AGENTS.md), 기준 문서는 [docs/](docs/)에 있다.

## 구성

| 폴더 | 내용 | 기술 |
|---|---|---|
| `backend/` | 서버 API | Spring Boot 4.2 · Java 21 · Gradle · JPA · Security |
| `frontend/` | 고객 화면 + 관리자 화면(`/admin`) | React 19 · Vite · react-router |
| `db/` | 표·예시 데이터 스크립트 | PostgreSQL 18(도커) |
| `docs/` | 요구사항·화면 목록·ERD·API 명세·UI설계서 | 마크다운 |

## 처음 한 번

1. 설치: JDK 21, Docker Desktop, Node.js(LTS), Git. IDE는 각자 쓰던 것(STS·VS Code·IntelliJ).
2. 저장소 초대를 수락하고 받는다.

   ```bash
   git clone https://github.com/fds213/ieum-tour-team.git
   ```

3. 설정 파일을 만든다 — **처음 한 번만** 한다(다시 하면 채워 둔 값을 덮는다). `.env.example`을 `.env`로 복사하고 값을 채운다. `DB_PASSWORD`는 자기 PC에서만 쓰는 값이라 각자 정한다. 소셜 로그인을 확인하려면 사용할 제공자의 키를 설정하고 아래 「실행」 표대로 서버를 Gradle로 켠다. Docker Compose로 켠 서버에는 소셜 키가 전달되지 않는다. 키는 팀장이 개인 메시지로 보내고, 대화방·저장소에는 올리지 않는다. 키 없이 화면만 볼 때는 패키지를 설치한 뒤 `frontend/`에서 `npm run dev:mock`을 쓴다.
   - 맥: `cp .env.example .env`
   - Windows PowerShell: `Copy-Item .env.example .env`
4. 화면 패키지를 설치한다: `frontend/`에서 `npm install`

## 실행

| 무엇 | 명령 | 어디서 | 주소 |
|---|---|---|---|
| DB | `docker compose up -d` | 저장소 맨 위 | `localhost:5433` |
| 서버 | `./gradlew bootRun` (Windows `gradlew.bat bootRun`) | `backend/` | `http://localhost:8080` |
| 화면 | `npm run dev` | `frontend/` | `http://localhost:5173` |

한 번에 띄우기: 저장소 맨 위의 `start-mac.command`(맥) 또는 `start-windows.bat`(Windows)을 두 번 누른다. 위 세 명령을 차례로 대신 해 준다.

- DB를 켜고 `healthy`가 될 때까지 기다린 뒤, 서버 창과 화면 창을 하나씩 새로 열어 띄운다. 둘 다 응답하면 브라우저로 화면 주소를 연다. 처음에는 서버가 준비되는 데 몇 분 걸릴 수 있다.
- 이미 켜져 있는 서버·화면은 다시 띄우지 않는다. 우리 것인지는 응답으로 본다 — 서버는 `/api/categories`에 공통 응답의 `success`가 있는지, 화면은 첫 화면에 `src/main.jsx`가 있는지. 그렇지 않은 프로그램이 8080·5173을 쓰고 있으면 그 포트를 알려 주고 멈춘다.
- 화면 패키지 설치(「처음 한 번」 4번)가 안 돼 있으면 `npm install`을 먼저 한다. `.env`는 「처음 한 번」 3번대로 먼저 만들어 둔다.
- 끄려면 서버 창·화면 창에서 Ctrl+C를 누르거나 창을 닫는다. DB는 켜 둔 채로 남는다(끄기 `docker compose down`).
- Windows에서는 관리자 권한으로 켜지 않는다(스크립트도 멈춘다). 관리자 권한으로 켜면 그때 생긴 파일·폴더의 주인이 관리자가 되어, 다음에 보통 권한으로 켤 때 그것 때문에 멈출 수 있다.

- DB를 처음 띄우면 `db/`의 스크립트가 차례로 돌아 표와 예시 데이터가 들어간다. `docker compose ps`에서 `healthy`가 된 뒤 서버를 켠다.
- DB 주소가 5432가 아니라 5433인 것은 PC에 따로 설치한 PostgreSQL과 겹치지 않게 하려는 것이다.
- 서버 시험(`./gradlew build`)은 도커로 시험용 DB를 잠깐 띄운다. 도커가 켜져 있어야 한다.
- 관리자 API(`/api/admin/**`)는 로그인해야 부를 수 있다. 로컬 DB의 예시 관리자(아이디 `admin`, 비밀번호 `dev-admin-1234` — `db/03_admin_sample.sql`)로 `POST /api/admin/login`을 부른다. 예전에 만든 DB라 `admin_user` 표가 없으면 `AGENTS.md` 「DB」대로 `db/03_…` 두 파일과 `db/07_admin_temporary_password_expiry.sql`을 넣는다. 표는 있는데 로그인이 안 되고 서버 로그에 `temporary_password_expires_at` 칸이 없다는 오류가 나오면 `db/07_…`만 넣는다. 표는 있는데 로그인이 `LOGIN_FAILED`면 `select id, login_id from admin_user order by id`로 `admin` 행이 있는지, 번호 1이 비어 있는지 본다. `admin`이 없고 번호 1도 비어 있으면 `db/03_admin_sample.sql`만 넣는다. 이 파일은 번호를 1로 정해 넣으므로, `admin`이 없어도 번호 1을 다른 계정이 쓰고 있으면 기본 키가 겹쳐 실패한다. 그때는 있던 계정을 지우지 말고 관리자 계정 표의 DB 담당(`fds213`)에게 넣는 방법을 묻는다.

### Docker Compose 스크립트 가이드

저장소 맨 위에서 스크립트로 DB·서버·화면을 한 번에 올리고 내릴 수 있다. 프로필 없이 `docker compose up -d`를 실행하면 기존처럼 DB만 켜진다.

- **처음 준비**: 위 「처음 한 번」 3번대로 `.env.example`을 `.env`로 복사해 값을 채운다. 이미 `.env`가 있으면 `.env.example`에 새로 생긴 줄을 옮겨 적는다. 이미 만들어 둔 로컬 DB 볼륨(`ieum-team_db-data`)이 있으면 `DB_USERNAME`·`DB_PASSWORD`를 볼륨을 처음 만든 값과 같게 맞춘다. `prod`는 `PROD_DB_PASSWORD`도 채운다.
- **올리기**:
  - 맥·Linux·Windows Git Bash: `./docker-up.sh dev` 또는 `./docker-up.sh prod`
  - Windows(Git Bash 없이): `docker-up.bat`을 두 번 눌러 `dev`·`prod`를 선택하거나 `docker-up.bat dev` / `docker-up.bat prod` 실행
- **내리기**(컨테이너만 내리고 볼륨·DB 데이터는 유지):
  - 맥·Linux·Windows Git Bash: `./docker-down.sh [dev|prod|all]` (인자 없으면 `all`)
  - Windows(Git Bash 없이): `docker-down.bat`을 두 번 누르면 `all`, 또는 `docker-down.bat dev|prod|all` 실행
- **dev와 prod 차이**:
  - `dev`: 기존 DB(`db-data`, 예시 데이터 포함) + 서버(소스 마운트 자동 반영, `localhost:8080`) + 화면(Vite 개발 서버, `localhost:5173`).
  - Windows에서 `dev`의 소스 변경 자동 반영은 미확인.
  - `prod`는 내 컴퓨터에서 예시 데이터 없이 서버(jar)와 화면(Nginx)을 돌려 보는 확인용이다. DB는 `dev`와 분리되고(`db-prod-data`), Nginx가 화면과 `/api`를 `localhost:8081`로 제공한다. 테스트 서버의 구성은 이것과 다르고 [아키텍처 6장](docs/architecture.md#6-배포)에 있다.
  - `prod`는 예시 데이터를 넣지 않아 **관리자 계정이 없다**(테스트 서버에 첫 관리자를 넣은 방법은 [아키텍처 6장](docs/architecture.md#6-배포)). 처음 만든 `prod` DB에는 필수 약관도 없어 예약 신청(C-10)이 끝나지 않는다(약관을 넣는 방법은 [아키텍처 6.2](docs/architecture.md#62-db와-예시-데이터)).
- Compose에서 올린 그림은 `dev`와 `prod`의 별도 볼륨에 저장되며, 내리기 스크립트로 내렸다가 켜도 유지된다.
- **로그 보기**: `docker compose --profile dev logs -f backend-dev` (`db`·`frontend-dev`, `prod`는 `--profile prod logs -f backend-prod`).

## 협업 흐름

이슈 만들기 → `main`에서 브랜치 만들기 → 작업·커밋 → push → PR(양식 채우기) → 짝 승인 → 작성자가 merge commit으로 병합 → 모두 `git pull`. 자세한 규칙은 [AGENTS.md](AGENTS.md) 「Git」에 있다.

### 점검 태그

점검 시점(세로 한 줄 완성, 기능 마감, 제출 전)에 팀장이 `main` 커밋에 태그(`v0.1`, `v0.2` …)를 붙인다. 확인할 커밋을 먼저 정하고, 아래를 모두 확인한 뒤 그 커밋에 붙여 올린다(`git tag v0.1 <커밋>` → `git push origin v0.1`).

1. 새 폴더에 저장소를 받아 그 커밋으로 옮긴 뒤(`git clone …` → `git switch --detach <커밋>`, 위 「처음 한 번」대로 준비) 서버 `./gradlew build`, 화면 `npm ci` → `npm run lint` → `npm run build`가 통과한다. 서버 시험이 빈 DB에 `db/` 스크립트를 모두 돌려 본다.
2. 서버와 화면을 띄워 그때까지 만든 흐름을 처음부터 끝까지 직접 해 본다(세로 한 줄 완성 때는 상품 등록 → 목록·상세 → 예약 신청 → 관리자 확인). 로컬 DB에 새 `db/` 스크립트가 빠져 있으면 [AGENTS.md](AGENTS.md) 「DB」대로 맞춘다.
3. 막고 있는 버그 이슈가 없다.

## AI 도구

- Claude Code·Codex는 저장소의 `AGENTS.md`를 저절로 읽는다(Claude Code는 `CLAUDE.md`를 거쳐서).
- ChatGPT 웹·앱은 저장소 파일을 저절로 읽지 않는다. ChatGPT 「프로젝트」를 만들고 지침 칸에 `AGENTS.md` 내용을 붙여 넣는다. `AGENTS.md`가 바뀌면 다시 붙여 넣는다.
