import { BrowserRouter, Route, Routes } from 'react-router-dom'
import { cancelRequestEnabled } from './api/reservation.js'
import { ComingSoon } from './components/ComingSoon.jsx'
import { NotFound, PageNotFound } from './components/NotFound.jsx'
import { AdminLayout } from './layouts/AdminLayout.jsx'
import { ADMIN_MENU } from './layouts/adminMenu.js'
import { CustomerLayout } from './layouts/CustomerLayout.jsx'
import { contentRoutes } from './pages/admin/content/routes.jsx'
import { AdminLogin } from './pages/admin/member/AdminLogin.jsx'
import { AdminPasswordChange } from './pages/admin/member/AdminPasswordChange.jsx'
import { memberRoutes } from './pages/admin/member/routes.jsx'
import { productRoutes } from './pages/admin/product/routes.jsx'
import { reservationRoutes } from './pages/admin/reservation/routes.jsx'
import { ActivityNotice } from './pages/content/ActivityNotice.jsx'
import { Company } from './pages/content/Company.jsx'
import { Faq } from './pages/content/Faq.jsx'
import { NoticeDetail } from './pages/content/NoticeDetail.jsx'
import { NoticeList } from './pages/content/NoticeList.jsx'
import { Support } from './pages/content/Support.jsx'
import { Terms } from './pages/content/Terms.jsx'
import { PasswordReset } from './pages/member/PasswordReset.jsx'
import { MemberEntry } from './pages/content/MemberEntry.jsx'
import { MemberReservations } from './pages/member/MemberReservations.jsx'
import { Home } from './pages/product/Home.jsx'
import { ProductDetail } from './pages/product/ProductDetail.jsx'
import { ProductList } from './pages/product/ProductList.jsx'
import { PromotionEventDetail, Promotions } from './pages/product/Promotions.jsx'
import { CardPaymentReturn } from './pages/reservation/CardPaymentReturn.jsx'
import { CardPaymentReturnReady } from './pages/reservation/cardPaymentSession.js'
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
 * 관리자 틀에서 열 화면은 담당 영역의 pages/admin/<영역>/routes.jsx에 등록한다.
 * 등록·수정·상세 화면은 해당 메뉴 주소 아래에 둔다(예: /admin/products/:id/edit). 그래야 왼쪽 메뉴가 선택된 채로 남는다.
 * 새 고객 화면은 아래에 Route를 더하고 CUSTOMER_TODO에 있으면 그 항목을 지운다.
 */

/** 아직 만들지 않은 고객 화면 — "준비 중인 화면"이 보인다. 예: { path: '/…', screens: 'C-…', title: '…' } (지금은 없다) */
const CUSTOMER_TODO = []

// 등록된 주소만 실제 화면으로 열고, 나머지 메뉴는 준비 중 안내를 보여 준다.
const adminRoutes = [...productRoutes, ...reservationRoutes, ...contentRoutes, ...memberRoutes]
const ADMIN_BUILT = new Set(adminRoutes.map(({ path }) => path))
const pendingAdminRoutes = ADMIN_MENU.flatMap((group) => group.items)
  .filter(({ path }) => !ADMIN_BUILT.has(path))
  .map(({ path, screens, label }) => ({ path, element: <ComingSoon screenId={screens} title={label} /> }))

// 앱 전체: 주소 → 화면
function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={
          <CardPaymentReturnReady value>
            <CustomerLayout />
          </CardPaymentReturnReady>
        }>
          {/* 만든 화면 */}
          <Route path="/" element={<Home />} />
          <Route path="/login/password-reset" element={<PasswordReset />} />
          <Route path="/login" element={<MemberEntry key="login" />} />
          <Route path="/signup" element={<MemberEntry key="signup" signup />} />
          <Route path="/products" element={<ProductList />} />
          <Route path="/promotions" element={<Promotions />} />
          <Route path="/promotions/events/:eventId" element={<PromotionEventDetail />} />
          <Route path="/products/:id" element={<ProductDetail />} />
          <Route path="/notices" element={<NoticeList />} />
          <Route path="/notices/:id" element={<NoticeDetail />} />
          <Route path="/faq" element={<Faq />} />
          <Route path="/support" element={<Support />} />
          <Route path="/login/complete" element={<MemberEntry key="complete" complete />} />
          <Route path="/me/reservations/:reservationNo?" element={<MemberReservations />} />
          <Route path="/signup/social" element={<MemberEntry key="social" pending />} />
          <Route path="/company" element={<Company />} />
          <Route path="/terms" element={<Terms />} />
          <Route path="/activity-notice" element={<ActivityNotice />} />
          <Route path="/reservations/new" element={<ReservationNew />} />
          <Route path="/reservations/lookup" element={<ReservationLookup />} />
          <Route path="/reservations/card-payment/success" element={<CardPaymentReturn key="success" success />} />
          <Route path="/reservations/card-payment/fail" element={<CardPaymentReturn key="fail" />} />
          <Route path="/reservations/:reservationNo" element={<ReservationDetail />} />
          <Route path="/reservations/:reservationNo/complete" element={<ReservationComplete />} />
          <Route
            path="/reservations/:reservationNo/cancel"
            element={cancelRequestEnabled ? <ReservationCancel /> : <ComingSoon screenId="C-14" title="취소 요청" />}
          />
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
          {/* 대시보드(/admin)는 관리자 틀의 첫 화면이다. */}
          {[...adminRoutes, ...pendingAdminRoutes].map(({ path, element }) =>
            path === '/admin' ? (
              <Route key={path} index element={element} />
            ) : (
              <Route key={path} path={path} element={element} />
            ),
          )}
          <Route path="*" element={<NotFound linkTo="/admin" linkText="관리자 첫 화면으로" />} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}

export default App
