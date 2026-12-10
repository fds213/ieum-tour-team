// A-10 상품 목록 · A-11 상품 등록·수정
import { AdminCategoryPage } from './AdminCategoryPage.jsx'
import { AdminProductEditorPage } from './AdminProductEditorPage.jsx'
import { AdminProductList } from './AdminProductList.jsx'

export const productRoutes = [
  { path: '/admin/categories', element: <AdminCategoryPage /> },
  { path: '/admin/products', element: <AdminProductList /> },
  { path: '/admin/products/new', element: <AdminProductEditorPage /> },
  { path: '/admin/products/:id/edit', element: <AdminProductEditorPage /> },
]
