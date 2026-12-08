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

3. 설정 파일을 만든다 — **처음 한 번만** 한다(다시 하면 채워 둔 값을 덮는다). `.env.example`을 `.env`로 복사하고 값을 채운다. `DB_PASSWORD`는 자기 PC에서만 쓰는 값이라 각자 정한다. 외부 서비스 키(소셜 로그인 등)는 지금 필요 없다 — 그 연동을 시작할 때 팀장이 개인 메시지로 보내고, 대화방·저장소에는 올리지 않는다.
   - 맥: `cp .env.example .env`
   - Windows PowerShell: `Copy-Item .env.example .env`
4. 화면 패키지를 설치한다: `frontend/`에서 `npm install`

## 실행

| 무엇 | 명령 | 어디서 | 주소 |
|---|---|---|---|
| DB | `docker compose up -d` | 저장소 맨 위 | `localhost:5433` |
| 서버 | `./gradlew bootRun` (Windows `gradlew.bat bootRun`) | `backend/` | `http://localhost:8080` |
| 화면 | `npm run dev` | `frontend/` | `http://localhost:5173` |

- DB를 처음 띄우면 `db/`의 스크립트가 차례로 돌아 표와 예시 데이터가 들어간다. `docker compose ps`에서 `healthy`가 된 뒤 서버를 켠다.
- DB 주소가 5432가 아니라 5433인 것은 PC에 따로 설치한 PostgreSQL과 겹치지 않게 하려는 것이다.
- 서버 시험(`./gradlew build`)은 도커로 시험용 DB를 잠깐 띄운다. 도커가 켜져 있어야 한다.
- 관리자 API(`/api/admin/**`)는 로그인해야 부를 수 있다. 로컬 DB의 예시 관리자(아이디 `admin`, 비밀번호 `dev-admin-1234` — `db/03_admin_sample.sql`)로 `POST /api/admin/login`을 부른다. 예전에 만든 DB라 `admin_user` 표가 없으면 `AGENTS.md` 「DB」대로 `db/03_…` 두 파일을 넣는다. 표는 있는데 로그인이 `LOGIN_FAILED`면 `select id, login_id from admin_user order by id`로 `admin` 행이 있는지, 번호 1이 비어 있는지 본다. `admin`이 없고 번호 1도 비어 있으면 `db/03_admin_sample.sql`만 넣는다. 이 파일은 번호를 1로 정해 넣으므로, `admin`이 없어도 번호 1을 다른 계정이 쓰고 있으면 기본 키가 겹쳐 실패한다. 그때는 있던 계정을 지우지 말고 관리자 계정 표의 DB 담당(`fds213`)에게 넣는 방법을 묻는다.

### Docker Compose로 한 번에 실행

저장소 맨 위에서 `.env`를 준비한 뒤 스크립트로 빌드와 실행을 한 번에 할 수 있다(Windows는 Git Bash에서 실행). 프로필 없이 `docker compose up -d`를 실행하면 기존처럼 DB만 켜진다.

- 개발(`dev`, DB + 서버 + 화면 소스 마운트): `./docker-up.sh dev`
- 운영(`prod`, 예시 데이터 제외 DB + jar 서버 + Nginx 화면): `./docker-up.sh prod` (`.env`에 `PROD_DB_PASSWORD` 필요)
- Windows(Git Bash 없이): `docker-up.bat`을 두 번 눌러 `dev`·`prod`를 선택하거나 `docker-up.bat dev` / `docker-up.bat prod` 실행
- 내리기: `docker compose --profile dev down` 또는 `docker compose --profile prod down` (볼륨까지 지우려면 뒤에 `-v` 추가)

## 협업 흐름

이슈 만들기 → `main`에서 브랜치 만들기 → 작업·커밋 → push → PR(양식 채우기) → 짝 승인 → 작성자가 merge commit으로 병합 → 모두 `git pull`. 자세한 규칙은 [AGENTS.md](AGENTS.md) 「Git」에 있다.

## AI 도구

- Claude Code·Codex는 저장소의 `AGENTS.md`를 저절로 읽는다(Claude Code는 `CLAUDE.md`를 거쳐서).
- ChatGPT 웹·앱은 저장소 파일을 저절로 읽지 않는다. ChatGPT 「프로젝트」를 만들고 지침 칸에 `AGENTS.md` 내용을 붙여 넣는다. `AGENTS.md`가 바뀌면 다시 붙여 넣는다.
