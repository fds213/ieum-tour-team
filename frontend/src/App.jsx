import { BrowserRouter, Route, Routes, useLocation, useNavigate, useParams } from 'react-router-dom'
import { canPreviewAdminProductForm } from './api/product.js'
import { ComingSoon } from './components/ComingSoon.jsx'
import { NotFound, PageNotFound } from './components/NotFound.jsx'
import { safeReturnPath } from './layouts/adminAuth.js'
import { AdminLayout } from './layouts/AdminLayout.jsx'
import { ADMIN_MENU } from './layouts/adminMenu.js'
import { CustomerLayout } from './layouts/CustomerLayout.jsx'
import { AdminLogin } from './pages/admin/member/AdminLogin.jsx'
import { AdminPasswordChange } from './pages/admin/member/AdminPasswordChange.jsx'
import { AdminUserList } from './pages/admin/member/AdminUserList.jsx'
import { AdminProductForm } from './pages/admin/product/AdminProductForm.jsx'
import { AdminProductList } from './pages/admin/product/AdminProductList.jsx'
import { AdminReservationList } from './pages/admin/reservation/AdminReservationList.jsx'
import { Company } from './pages/content/Company.jsx'
import { Faq } from './pages/content/Faq.jsx'
import { NoticeDetail } from './pages/content/NoticeDetail.jsx'
import { NoticeList } from './pages/content/NoticeList.jsx'
import { Support } from './pages/content/Support.jsx'
import { Terms } from './pages/content/Terms.jsx'
import { Home } from './pages/product/Home.jsx'
import { ProductDetail } from './pages/product/ProductDetail.jsx'
import { ProductList } from './pages/product/ProductList.jsx'
import { ReservationCancel } from './pages/reservation/ReservationCancel.jsx'
import { ReservationComplete } from './pages/reservation/ReservationComplete.jsx'
import { ReservationDetail } from './pages/reservation/ReservationDetail.jsx'
import { ReservationLookup } from './pages/reservation/ReservationLookup.jsx'
import { ReservationNew } from './pages/reservation/ReservationNew.jsx'
import { idParam } from './utils/query.js'

/*
 * 주소별 화면. 고객 화면은 CustomerLayout(머리글·바닥글) 안에, 관리자 화면은 /admin 아래 AdminLayout(왼쪽 메뉴) 안에 그린다.
 * 관리자 로그인(/admin/login)·비밀번호 바꾸기(/admin/password)는 왼쪽 메뉴 틀 밖에 그린다(docs/api/member.md 1.6).
 * 화면 ID 와 주소: docs/screens.md · docs/ui/
 *
 * 화면을 새로 만들면: ① 아래 "아직 만들지 않은 화면" 목록(또는 adminMenu.js 의 메뉴)에서 그 주소를 찾아
 * ② 만든 화면의 Route 를 "만든 화면" 쪽에 더하고 ③ 준비 중 목록에서 지운다(관리자는 ADMIN_BUILT 에 더한다).
 */

/** 아직 만들지 않은 고객 화면 — "준비 중인 화면"이 보인다. 예: { path: '/…', screens: 'C-…', title: '…' } (지금은 없다) */
const CUSTOMER_TODO = []

/** 만든 관리자 메뉴의 주소. 나머지 메뉴는 "준비 중인 화면"이 보인다 */
const ADMIN_BUILT = ['/admin/products', '/admin/admin-users', '/admin/reservations']

/** 관리자 상품 목록(A-10) 주소. 상품 등록·수정 폼의 「목록으로」가 돌아갈 주소를 넘겨받지 못했을 때 간다 */
const ADMIN_PRODUCTS_PATH = '/admin/products'

// 앱 전체: 주소 → 화면
function App() {
  const adminTodo = ADMIN_MENU.flatMap((group) => group.items).filter((item) => !ADMIN_BUILT.includes(item.path))

  return (
    <BrowserRouter>
      <Routes>
        <Route element={<CustomerLayout />}>
          {/* 만든 화면 */}
          <Route path="/" element={<Home />} />
          <Route path="/products" element={<ProductList />} />
          <Route path="/products/:id" element={<ProductDetail />} />
          <Route path="/notices" element={<NoticeList />} />
          <Route path="/notices/:id" element={<NoticeDetail />} />
          <Route path="/faq" element={<Faq />} />
          <Route path="/support" element={<Support />} />
          <Route path="/company" element={<Company />} />
          <Route path="/terms" element={<Terms />} />
          <Route path="/reservations/new" element={<ReservationNew />} />
          <Route path="/reservations/lookup" element={<ReservationLookup />} />
          <Route path="/reservations/:reservationNo" element={<ReservationDetail />} />
          <Route path="/reservations/:reservationNo/complete" element={<ReservationComplete />} />
          <Route path="/reservations/:reservationNo/cancel" element={<ReservationCancel />} />
          {/* 아직 만들지 않은 화면 */}
          {CUSTOMER_TODO.map((todo) => (
            <Route
              key={todo.path}
              path={todo.path}
              element={<ComingSoon screenId={todo.screens} title={todo.title} />}
            />
          ))}
          <Route path="*" element={<PageNotFound />} />
        </Route>

        {/* 관리자 로그인 — 메뉴 틀 밖. AdminLayout 이 로그인을 확인하고 이리로 보낸다 */}
        <Route path="/admin/login" element={<AdminLogin />} />
        <Route path="/admin/password" element={<AdminPasswordChange />} />

        <Route path="/admin" element={<AdminLayout />}>
          {/* 만든 화면 */}
          <Route path="/admin/products" element={<AdminProductList />} />
          <Route path="/admin/reservations" element={<AdminReservationList />} />
          {/* A-11 상품 등록·수정 — 상품 목록 아래 주소라 왼쪽 메뉴의 「상품」이 골라진 채로 남는다(#56) */}
          <Route path="/admin/products/new" element={<AdminProductEditorPage />} />
          <Route path="/admin/products/:id/edit" element={<AdminProductEditorPage />} />
          <Route path="/admin/admin-users" element={<AdminUserList />} />
          {/* 아직 만들지 않은 메뉴. 대시보드(/admin)는 index 로 둔다 */}
          {adminTodo.map((item) =>
            item.path === '/admin' ? (
              <Route key={item.path} index element={<ComingSoon screenId={item.screens} title={item.label} />} />
            ) : (
              <Route
                key={item.path}
                path={item.path}
                element={<ComingSoon screenId={item.screens} title={item.label} />}
              />
            ),
          )}
          <Route path="*" element={<NotFound linkTo="/admin" linkText="관리자 첫 화면으로" />} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}

/**
 * A-11 상품 등록(/admin/products/new)·수정(/admin/products/:id/edit) 주소에서 상품 담당의 폼(AdminProductForm)을 연다.
 * - 서버에 등록·수정 API가 생기기 전에는 목록 단추와 같은 조건(canPreviewAdminProductForm)일 때만 열고, 아니면 "준비 중인 화면"이다.
 * - 목록 단추는 지금 목록 주소(검색 조건 포함)를 state 의 from 으로 넘긴다:
 *   <Link to={`/admin/products/${id}/edit`} state={{ from: `${location.pathname}${location.search}` }}>
 *   「← 상품 목록」·「목록으로」는 그 주소로, 넘겨받지 못했으면(주소로 바로 열었으면) /admin/products 로 간다.
 *   관리자 틀의 비밀번호 바꾸기 링크와 같은 방식이다 — 돌아갈 주소를 화면 주소 뒤 값으로 받지 않는다(layouts/adminAuth.js).
 * - 등록을 마쳐도 주소는 /admin/products/new 그대로다. 폼이 그 자리에서 「상품 수정」으로 바뀌고 저장 확인을 보여 준다.
 */
function AdminProductEditorPage() {
  const { id } = useParams()
  const location = useLocation()
  const navigate = useNavigate()

  if (!canPreviewAdminProductForm()) return <ComingSoon screenId="A-11" title="상품 등록·수정" />
  // 수정 주소의 번호 자리는 1 이상의 자료 번호만 받는다. idParam 은 15자리까지만 숫자로 바꾼다(16자리부터는 다른 번호로 반올림될 수 있다).
  // /admin/products/abc/edit·/admin/products/0/edit·16자리 이상 → 없는 화면
  const productId = id === undefined ? null : idParam(id)
  if (productId === undefined || productId === 0) {
    return <NotFound linkTo={ADMIN_PRODUCTS_PATH} linkText="상품 목록으로" />
  }

  const back = productListReturnPath(location.state?.from) ?? ADMIN_PRODUCTS_PATH
  // key: 상품이 바뀌면 폼을 새로 그린다 — 앞 상품의 입력값이 남지 않게
  return <AdminProductForm key={productId ?? 'new'} productId={productId} onBack={() => navigate(back)} />
}

/** state 로 받은 「돌아갈 주소」가 상품 목록(검색 조건 포함)이면 그대로, 아니면 null */
function productListReturnPath(from) {
  const path = safeReturnPath(from)
  return path && path.split(/[?#]/)[0] === ADMIN_PRODUCTS_PATH ? path : null
}

export default App
