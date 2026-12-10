// A-10 상품 목록 · A-11 상품 등록·수정 · A-20 출발일 목록 · A-21 출발일 등록·수정
import { AdminDepartureForm } from './AdminDepartureForm.jsx'
import { AdminDepartureList } from './AdminDepartureList.jsx'
import { AdminProductEditorPage } from './AdminProductEditorPage.jsx'
import { AdminProductList } from './AdminProductList.jsx'

export const productRoutes = [
  { path: '/admin/products', element: <AdminProductList /> },
  { path: '/admin/products/new', element: <AdminProductEditorPage /> },
  { path: '/admin/products/:id/edit', element: <AdminProductEditorPage /> },
  { path: '/admin/departures', element: <AdminDepartureList /> },
  { path: '/admin/departures/new', element: <AdminDepartureForm /> },
  { path: '/admin/departures/:id/edit', element: <AdminDepartureForm /> },
]
