# 화면 (frontend)

고객 화면과 관리자 화면(`/admin`)을 한 앱에 둔 React 19 + Vite + react-router(JavaScript) 프로젝트다. 규칙은 저장소 맨 위 [AGENTS.md](../AGENTS.md)를 따른다.

## 실행

| 무엇 | 명령 (`frontend/`에서) | 설명 |
|---|---|---|
| 처음 한 번 | `npm install` | 패키지 설치 |
| 화면 + 서버 | `npm run dev` | http://localhost:5173. `/api/…` 요청과 올린 그림(`/files/…`)은 서버(8080)로 넘어간다(`vite.config.js`의 proxy). 서버를 먼저 켠다 |
| 화면만 (가짜 데이터) | `npm run dev:mock` | 서버 없이 모든 API를 `src/mocks/`의 가짜 데이터로 돌린다. 상품 그림은 서버가 내보내는 파일이라 서버가 꺼져 있으면 「사진 준비 중」으로 보인다 |
| 검사 | `npm run lint` · `npm test` · `npm run build` | 끝났다고 하기 전에 세 가지 모두 통과시킨다 |

- 소셜 로그인을 확인하려면 사용할 제공자의 키를 설정하고 서버를 `./gradlew bootRun`으로 켠다. 이 저장소의 Docker Compose는 서버 컨테이너에 소셜 키를 전달하지 않는다. 키 없이 화면만 보려면 `npm run dev:mock`을 쓴다.
- 기존 DB는 회원 표(24번), 가입용 약관 종류(26번), 자체 계정 칸과 제약(28번)을 확인한다. 시행 중인 이용약관과 가입용 개인정보 수집·이용 동의가 모두 있어야 가입 양식이 열린다. 가짜 계정만 쓰는 로컬 DB에 가입용 동의서가 없다면 `db/26_signup_terms_type.sql` 적용 뒤 `db/26_signup_terms_values_sample.sql`로 예시 판을 넣을 수 있다.
- 관리자 화면(`/admin`)은 로그인해야 열린다. 로그인하지 않았으면 로그인 화면(`/admin/login`)으로 가고, 로그인하면 가려던 화면으로 돌아온다. 실제 서버(`npm run dev`)에서 로그인할 관리자 계정은 맨 위 `README.md` 「실행」에 있다. `npm run dev:mock`에서는 처음부터 가짜 관리자로 로그인해 있고, 로그아웃한 뒤 로그인 화면에 보이는 시험용 계정으로 다시 들어간다.
- 로그인 확인과 이동은 관리자 틀(`layouts/AdminLayout.jsx`·`layouts/adminAuth.js`)과 `api/client.js`가 한다. 관리자 API가 `401 UNAUTHORIZED`면 로그인 화면으로, `403 ADMIN_PASSWORD_CHANGE_REQUIRED`면 비밀번호 바꾸기 화면으로 간다(`docs/api/member.md` 1.6). 영역 화면은 로그인을 따로 확인하지 않는다.

### 비밀번호 찾기(C-22)

- 기본으로 꺼져 있다. 가짜 정보만 쓰는 체험 화면에서는 `frontend/.env.mock.local`에 `VITE_TEST_PASSWORD_RESET_ENABLED=true`를 적고 `npm run dev:mock`을 다시 실행한다. 같은 탭에서 이메일로 가입하고 새로고침하지 않은 채 로그인 화면의 ‘비밀번호 찾기’를 누른다. 체험 계정은 메모리에만 남는다. 잠금과 시도 한도는 서버에서 시험한다.
- 실제 API를 연결할 때는 [가짜 계정 전용 시험 서버](../docs/api/member.md#36-자체-가입로그인과-비밀번호-찾기)에서만 켠다. 서버는 `fake-accounts` 프로필과 `TEST_PASSWORD_RESET_ENABLED=true`가 모두 필요하다. 로컬에서 `npm run dev`나 `npm run build`를 실행할 때는 `frontend/.env.local`에 `VITE_TEST_PASSWORD_RESET_ENABLED=true`를 적는다. 이 설정만으로 서버의 차단을 풀 수 없다. 확인 뒤 해당 줄을 지운다. 기본 Docker 빌드는 `.env.*` 파일을 포함하지 않는다.

## 폴더

```text
src/
  main.jsx · App.jsx     시작 파일 · 주소별 화면(라우터)
  index.css              전역 CSS — 사이트 색(--brand-…·--accent-…·--sand-…)·글꼴·기본 모양
  layouts/               고객 틀(머리글·바닥글), 관리자 틀(왼쪽 메뉴·머리·로그인 확인), 관리자 메뉴 목록(adminMenu.js),
                         로그인·비밀번호 바꾸기 화면으로 옮기기(adminAuth.js)
  components/            여럿이 함께 쓰는 부품(상품 카드, 쪽 이동, 오류·준비 중 안내 …)
  pages/<영역>/          고객 화면        예: pages/product/ProductList.jsx (C-02)
  pages/admin/<영역>/    관리자 화면      예: pages/admin/product/AdminProductList.jsx (A-10)
  pages/admin/<영역>/routes.jsx  관리자 틀에서 열 주소와 화면 목록
  api/client.js          서버 호출 공통: 공통 응답 풀기, 오류(ApiError), CSRF 머리글, 폼 값 보내기, 관리자 로그인 풀림 알림, 가짜 데이터 전환
  api/<영역>.js          영역의 API 함수   예: api/product.js
  mocks/<영역>.js        서버가 없을 때 돌려줄 가짜 데이터
  utils/                 금액·날짜 표시(format.js), 날짜 계산(dates.js), 코드 값 이름(labels.js), 주소 뒤 값(query.js),
                         예상 금액(estimate.js), 입력 검사(validation.js), 탭 제목(pageTitle.js), 화면이 떠 있는지(mounted.js)
```

먼저 만들어 둔 고객 화면: 메인(C-01), 예약 신청·완료·조회·상세·취소(C-10–C-14), 공지·FAQ·상담 안내·회사 소개·약관(C-30–C-41), 머리글·바닥글(C-50·C-51), 상품 상세의 인원 선택·예상 금액. 일반 실행에서는 메인 상품 묶음, 사이트 설정, 공지 목록·상세, FAQ, 회사 연혁, 고객 예약 신청·조회, 약관, 이메일과 소셜 계정으로 가입·로그인, 로그아웃, 내 정보와 내 예약 목록·상세(C-23·C-13)를 실제 서버로 연결한다(관리자 예약 목록도 실제 서버를 부른다). 취소 요청 화면은 서버가 준비될 때까지 가짜 데이터 모드에서만 연다. 현재 일반 실행에서 가짜 데이터를 쓰는 묶음은 없다(`src/api/client.js`의 `MOCK_API_GROUPS`). 모양·흐름은 `docs/ui/` 설계를 따른 것이라, 바꿀 곳이 있으면 문서(`docs/ui/`·`docs/api/`)를 먼저 고친다.

## 본보기: 상품 한 줄

상품 목록(C-02)·상세(C-04)·관리자 상품 목록(A-10)이 본보기다. 새 화면도 같은 모양으로 만든다.

1. **화면**(`pages/…`)은 `api/<영역>.js`의 함수만 부른다. `fetch`를 직접 쓰지 않는다.
2. **API 함수**는 서버가 없으면 가짜 데이터, 있으면 실제 API를 부른다.

   ```js
   export function getProducts(params = {}) {
     if (isMocked('products')) return mockResponse(() => productListMock(params))
     return api.get(`/api/products${toQueryString(params)}`)
   }
   ```

3. **가짜 데이터**(`mocks/<영역>.js`)는 API 명세(`docs/api/<영역>.md`)의 응답 모양 그대로 만든다. 칸 이름은 서버 DTO와 같게, 번호·값은 서버 예시 데이터(`db/*_sample.sql`)와 같게 둔다 — 서버를 붙여도 화면이 그대로다.
4. 서버에 아직 없는 API는 `api/client.js`의 `MOCK_API_GROUPS`에 있어 `npm run dev`에서도 가짜 데이터가 돈다. 영역이 아니라 API 묶음 단위로 바꾼다 — `isMocked`에 넘기는 묶음 이름은 주소에서 `/api/` 바로 다음 마디다(`/api/products/{id}` → `products`, 관리자 API는 `admin/` 뒤 마디까지 — `/api/admin/products` → `admin/products`). 같은 마디인데 서버에 생기는 때가 다르면 화면 공통 담당이 API 담당자와 정해 묶음을 나누고, 나눈 묶음은 주소의 마디를 하나 더 붙여 부른다(`/api/admin/me/password` → `admin/me/password`).
5. 한 묶음의 호출이 모두 준비되면 서버 API 담당자가 그 API PR에서 자기 묶음 줄을 지운다. `npm run dev`에서 실제 서버 응답으로 화면을 확인하고, 작성자가 아닌 화면 공통 담당 한 명이 승인한다. 서로의 데이터를 쓰는 묶음은 담당자끼리 맞춰 한 PR에서 함께 전환한다. 첫 시연의 신청서용 출발건·고객 예약·약관은 화면 공통 담당이 #219에서 함께 전환했다(`AGENTS.md` 「수정 범위」). `npm run dev:mock`용 가짜 데이터는 계속 둔다.

화면에서 서버를 부를 때의 틀(`pages/product/ProductList.jsx`):

```jsx
useEffect(() => {
  let ignore = false // 응답이 오기 전에 조건이 바뀌면 늦게 온 옛 응답은 버린다
  getProducts({ categoryId, page: page - 1 })
    .then((data) => { if (!ignore) setResult(data) })
    .catch((e) => { if (!ignore) setError(e) })
  return () => { ignore = true }
}, [categoryId, page])
```

- 실패하면 `ApiError`가 온다: `status`(HTTP 상태), `code`(오류 코드, 예 `PRODUCT_NOT_FOUND`), `message`(화면에 그대로 보여도 되는 문장), `fieldErrors`(입력 칸별 오류).
- 목록의 조건·정렬·쪽 번호는 화면 주소 뒤 값(`?categoryId=12&page=2`)에 둔다 — 새로고침·뒤로 가기·링크 공유가 된다. 화면 주소의 쪽 번호는 1부터, API는 0부터다.
- 단추를 눌러 보내는 요청(신청·조회·취소)은 응답이 오기 전에 다른 화면으로 옮겼을 수 있다 — `utils/mounted.js`의 `useMountedRef()`로 화면이 아직 떠 있을 때만 옮기거나 바꾼다(`pages/reservation/ReservationLookup.jsx`).
- 관리자 틀에서 열 화면(목록·등록·수정·상세 등)은 화면 담당자가 `src/pages/admin/<영역>/routes.jsx`에서 화면을 가져와 주소와 짝지어 등록한다. 예를 들어 상품 목록은 `{ path: '/admin/products', element: <AdminProductList /> }`이다. 메뉴에 있는 주소를 등록하면 준비 중 안내가 그 화면으로 바뀐다. 하위 화면의 주소는 해당 메뉴 주소 아래에 둔다. 새 메뉴 항목은 화면 공통 담당에게 요청한다.
- 고객 화면은 화면 공통 담당이 `App.jsx`에 Route를 더하고 `CUSTOMER_TODO`에 같은 주소가 있으면 지운다. 관리자 로그인·비밀번호 변경도 `App.jsx`에서 메뉴 틀 밖에 연결한다.

## 모양(CSS)

- 화면마다 옆에 `이름.module.css`를 두고 `import styles from './이름.module.css'` → `className={styles.card}`로 쓴다(CSS Modules — 클래스 이름이 파일마다 따로라 서로 겹치지 않는다).
- 색은 `index.css`의 변수만 쓴다: `color: var(--brand-700)`. 새 색이 필요하면 화면 공통 담당에게 요청한다.
- 휴대폰 폭(390px)에서도 깨지지 않게 만든다. 넓은 화면 모양은 `@media (min-width: 64rem) { … }`에 쓴다.
