// A-10 상품 목록 · A-11 상품 등록·수정 · A-16 카테고리 관리 · A-20 출발일 목록 · A-21 출발일 등록·수정 · A-22 출발일 일괄 등록 · A-23 출발건 상세·명단
import { AdminCategoryPage } from './AdminCategoryPage.jsx'
import { AdminDepartureBulk } from './AdminDepartureBulk.jsx'
import { AdminDepartureDetail } from './AdminDepartureDetail.jsx'
import { AdminDepartureForm } from './AdminDepartureForm.jsx'
import { AdminDepartureList } from './AdminDepartureList.jsx'
import { AdminProductEditorPage } from './AdminProductEditorPage.jsx'
import { AdminProductList } from './AdminProductList.jsx'

export const productRoutes = [
  { path: '/admin/categories', element: <AdminCategoryPage /> },
  { path: '/admin/products', element: <AdminProductList /> },
  { path: '/admin/products/new', element: <AdminProductEditorPage /> },
  { path: '/admin/products/:id/edit', element: <AdminProductEditorPage /> },
  { path: '/admin/departures', element: <AdminDepartureList /> },
  { path: '/admin/departures/new', element: <AdminDepartureForm /> },
  { path: '/admin/departures/bulk', element: <AdminDepartureBulk /> },
  { path: '/admin/departures/:id', element: <AdminDepartureDetail /> },
  { path: '/admin/departures/:id/edit', element: <AdminDepartureForm /> },
]
