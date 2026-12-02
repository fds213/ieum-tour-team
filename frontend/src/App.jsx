import { BrowserRouter, Route, Routes } from 'react-router-dom'
import { ComingSoon } from './components/ComingSoon.jsx'
import { NotFound } from './components/NotFound.jsx'
import { AdminLayout } from './layouts/AdminLayout.jsx'
import { ADMIN_MENU } from './layouts/adminMenu.js'
import { CustomerLayout } from './layouts/CustomerLayout.jsx'
import { AdminProductList } from './pages/admin/product/AdminProductList.jsx'
import { ProductDetail } from './pages/product/ProductDetail.jsx'
import { ProductList } from './pages/product/ProductList.jsx'

/*
 * 주소별 화면. 고객 화면은 CustomerLayout(머리글·바닥글) 안에, 관리자 화면은 /admin 아래 AdminLayout(왼쪽 메뉴) 안에 그린다.
 * 화면 ID 와 주소: docs/screens.md · docs/ui/
 *
 * 화면을 새로 만들면: ① 아래 "아직 만들지 않은 화면" 목록(또는 adminMenu.js 의 메뉴)에서 그 주소를 찾아
 * ② 만든 화면의 Route 를 "만든 화면" 쪽에 더하고 ③ 준비 중 목록에서 지운다(관리자는 ADMIN_BUILT 에 더한다).
 */

/** 아직 만들지 않은 고객 화면 — "준비 중인 화면"이 보인다 */
const CUSTOMER_TODO = [
  { path: '/', screens: 'C-01', title: '메인' },
  { path: '/reservations/new', screens: 'C-10', title: '예약 신청서' },
  { path: '/reservations/lookup', screens: 'C-12', title: '비회원 예약 조회' },
  { path: '/notices', screens: 'C-30', title: '공지사항' },
  { path: '/faq', screens: 'C-31', title: '자주 묻는 질문' },
  { path: '/support', screens: 'C-32', title: '상담 안내' },
  { path: '/company', screens: 'C-40', title: '회사 소개' },
  { path: '/terms', screens: 'C-41', title: '약관·방침' },
]

/** 만든 관리자 메뉴의 주소. 나머지 메뉴는 "준비 중인 화면"이 보인다 */
const ADMIN_BUILT = ['/admin/products']

// 앱 전체: 주소 → 화면
function App() {
  const adminTodo = ADMIN_MENU.flatMap((group) => group.items).filter((item) => !ADMIN_BUILT.includes(item.path))

  return (
    <BrowserRouter>
      <Routes>
        <Route element={<CustomerLayout />}>
          {/* 만든 화면 */}
          <Route path="/products" element={<ProductList />} />
          <Route path="/products/:id" element={<ProductDetail />} />
          {/* 아직 만들지 않은 화면 */}
          {CUSTOMER_TODO.map((todo) => (
            <Route
              key={todo.path}
              path={todo.path}
              element={<ComingSoon screenId={todo.screens} title={todo.title} />}
            />
          ))}
          <Route path="*" element={<NotFound />} />
        </Route>

        <Route path="/admin" element={<AdminLayout />}>
          {/* 만든 화면 */}
          <Route path="/admin/products" element={<AdminProductList />} />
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
