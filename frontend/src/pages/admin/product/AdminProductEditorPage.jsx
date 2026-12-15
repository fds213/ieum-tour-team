// A-11 상품 등록·수정 주소에서 상품 폼을 연다.
import { useLocation, useNavigate, useParams } from 'react-router-dom'
import { canPreviewAdminProductForm } from '../../../api/product.js'
import { ComingSoon } from '../../../components/ComingSoon.jsx'
import { NotFound } from '../../../components/NotFound.jsx'
import { safeReturnPath } from '../../../layouts/adminAuth.js'
import { idParam } from '../../../utils/query.js'
import { AdminProductForm } from './AdminProductForm.jsx'

/** 관리자 상품 목록(A-10) 주소. 상품 등록·수정 폼의 「목록으로」가 돌아갈 주소를 넘겨받지 못했을 때 간다 */
const ADMIN_PRODUCTS_PATH = '/admin/products'

/**
 * A-11 상품 등록(/admin/products/new)·수정(/admin/products/:id/edit) 주소에서 상품 담당의 폼(AdminProductForm)을 연다.
 * - 상품 목록 단추와 같은 조건(canPreviewAdminProductForm)으로 폼을 연다.
 * - 목록 단추는 지금 목록 주소(검색 조건 포함)를 state 의 from 으로 넘긴다:
 *   <Link to={`/admin/products/${id}/edit`} state={{ from: `${location.pathname}${location.search}` }}>
 *   「← 상품 목록」·「목록으로」는 그 주소로, 넘겨받지 못했으면(주소로 바로 열었으면) /admin/products 로 간다.
 *   관리자 틀의 비밀번호 바꾸기 링크와 같은 방식이다 — 돌아갈 주소를 화면 주소 뒤 값으로 받지 않는다(layouts/adminAuth.js).
 * - 임시저장에서 등록하면 새 상품의 수정 주소로 간다. 일반 등록은 같은 자리에서 수정 폼으로 바뀐다.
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
  return (
    <AdminProductForm key={productId ?? 'new'} productId={productId} onBack={() => navigate(back)}
      onSaved={(saved, fromDraft) => {
        if (fromDraft) navigate('/admin/products/' + saved.id + '/edit', { replace: true, state: { from: back } })
      }} />
  )
}

/** state 로 받은 「돌아갈 주소」가 상품 목록(검색 조건 포함)이면 그대로, 아니면 null */
function productListReturnPath(from) {
  const path = safeReturnPath(from)
  return path && path.split(/[?#]/)[0] === ADMIN_PRODUCTS_PATH ? path : null
}

export { AdminProductEditorPage }
