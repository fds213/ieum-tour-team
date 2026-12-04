# 화면 (frontend)

고객 화면과 관리자 화면(`/admin`)을 한 앱에 둔 React 19 + Vite + react-router(JavaScript) 프로젝트다. 규칙은 저장소 맨 위 [AGENTS.md](../AGENTS.md)를 따른다.

## 실행

| 무엇 | 명령 (`frontend/`에서) | 설명 |
|---|---|---|
| 처음 한 번 | `npm install` | 패키지 설치 |
| 화면 + 서버 | `npm run dev` | http://localhost:5173. `/api/…` 요청은 서버(8080)로 넘어간다(`vite.config.js`의 proxy). 서버를 먼저 켠다 |
| 화면만 (가짜 데이터) | `npm run dev:mock` | 서버 없이 모든 API를 `src/mocks/`의 가짜 데이터로 돌린다. 상품 그림은 서버가 내보내는 파일이라 서버가 꺼져 있으면 「사진 준비 중」으로 보인다 |
| 검사 | `npm run lint` · `npm run build` | 끝났다고 하기 전에 둘 다 통과시킨다 |

- 관리자 화면(`/admin`)은 로그인해야 열린다. 로그인하지 않았으면 로그인 화면(`/admin/login`)으로 가고, 로그인하면 가려던 화면으로 돌아온다. 실제 서버(`npm run dev`)에서 로그인할 관리자 계정은 맨 위 `README.md` 「실행」에 있다. 서버에 비밀번호 바꾸기 API(이슈 #52)가 생기기 전까지 실제 서버에서는 머리의 「비밀번호 바꾸기」가 보이지 않는다(가짜 데이터에서는 보인다). `npm run dev:mock`에서는 처음부터 가짜 관리자로 로그인해 있고, 로그아웃한 뒤 로그인 화면에 보이는 시험용 계정으로 다시 들어간다.
- 로그인 확인과 이동은 관리자 틀(`layouts/AdminLayout.jsx`·`layouts/adminAuth.js`)과 `api/client.js`가 한다. 관리자 API가 `401 UNAUTHORIZED`면 로그인 화면으로, `403 ADMIN_PASSWORD_CHANGE_REQUIRED`면 비밀번호 바꾸기 화면으로 간다(`docs/api/member.md` 1.6). 영역 화면은 로그인을 따로 확인하지 않는다.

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
  api/client.js          서버 호출 공통: 공통 응답 풀기, 오류(ApiError), CSRF 머리글, 폼 값 보내기, 관리자 로그인 풀림 알림, 가짜 데이터 전환
  api/<영역>.js          영역의 API 함수   예: api/product.js
  mocks/<영역>.js        서버가 없을 때 돌려줄 가짜 데이터
  utils/                 금액·날짜 표시(format.js), 날짜 계산(dates.js), 코드 값 이름(labels.js), 주소 뒤 값(query.js),
                         예상 금액(estimate.js), 입력 검사(validation.js), 탭 제목(pageTitle.js), 화면이 떠 있는지(mounted.js)
```

먼저 만들어 둔 고객 화면: 메인(C-01), 예약 신청·완료·조회·상세·취소(C-10–C-14), 공지·FAQ·상담 안내·회사 소개·약관(C-30–C-41), 머리글·바닥글(C-50·C-51), 상품 상세의 인원 선택·예상 금액. 서버 API가 아직 없는 콘텐츠·예약·메인은 `MOCK_API_GROUPS`로 가짜 데이터가 돈다. 모양·흐름은 `docs/ui/` 설계를 따른 것이라, 바꿀 곳이 있으면 문서(`docs/ui/`·`docs/api/`)를 먼저 고친다.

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
4. 서버에 아직 없는 API는 `api/client.js`의 `MOCK_API_GROUPS`에 있어 `npm run dev`에서도 가짜 데이터가 돈다. 영역이 아니라 API 묶음 단위로 바꾼다 — `isMocked`에 넘기는 묶음 이름은 주소에서 `/api/` 바로 다음 마디다(`/api/products/{id}` → `products`, 관리자 API는 `admin/` 뒤 마디까지 — `/api/admin/products` → `admin/products`). 같은 마디인데 서버에 생기는 때가 다르면 API 주인과 정해 묶음을 나누고, 나눈 묶음은 주소의 마디를 하나 더 붙여 부른다(`/api/admin/me/password` → `admin/me/password`). 이 목록은 화면 공통 담당만 고친다 — API 주인은 서버에 그 묶음이 생기면 화면 공통에 이슈로 실제 서버 전환을 요청한다(`AGENTS.md` 「수정 범위」).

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
- 아직 만들지 않은 화면은 `App.jsx`의 「준비 중」 목록에 있다. 화면을 만들면 그 목록에서 지우고 Route를 더한다.

## 모양(CSS)

- 화면마다 옆에 `이름.module.css`를 두고 `import styles from './이름.module.css'` → `className={styles.card}`로 쓴다(CSS Modules — 클래스 이름이 파일마다 따로라 서로 겹치지 않는다).
- 색은 `index.css`의 변수만 쓴다: `color: var(--brand-700)`. 새 색이 필요하면 화면 공통 담당에게 요청한다.
- 휴대폰 폭(390px)에서도 깨지지 않게 만든다. 넓은 화면 모양은 `@media (min-width: 64rem) { … }`에 쓴다.
