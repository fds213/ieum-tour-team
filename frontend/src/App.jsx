import { BrowserRouter, Route, Routes } from 'react-router-dom'
import { ComingSoon } from './components/ComingSoon.jsx'
import { NotFound, PageNotFound } from './components/NotFound.jsx'
import { AdminLayout } from './layouts/AdminLayout.jsx'
import { ADMIN_MENU } from './layouts/adminMenu.js'
import { CustomerLayout } from './layouts/CustomerLayout.jsx'
import { AdminLogin } from './pages/admin/member/AdminLogin.jsx'
import { AdminPasswordChange } from './pages/admin/member/AdminPasswordChange.jsx'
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
const ADMIN_BUILT = ['/admin/products', '/admin/reservations']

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

export default App
