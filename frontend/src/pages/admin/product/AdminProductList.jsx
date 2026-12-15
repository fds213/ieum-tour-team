// A-10 상품 목록(관리자). 명세: docs/api/product.md 「A-10 상품 목록」
import { useEffect, useState } from 'react'
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { canPreviewAdminProductForm, changeAdminProductStatus, getAdminCategories, getAdminProducts } from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Notice } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { Pagination } from '../../../components/Pagination.jsx'
import { formatCount, formatDate, formatDateTime, formatPrice, formatTripLength } from '../../../utils/format.js'
import { PRODUCT_STATUS_LABEL, PRODUCT_TYPE_LABEL, REGION_TYPE_LABEL } from '../../../utils/labels.js'
import { intParam, linkWith } from '../../../utils/query.js'
import { ProductStatusMenu } from './ProductStatusMenu.jsx'
import styles from './AdminProductList.module.css'

/*
 * 검색 조건·정렬·쪽은 화면 주소 뒤 값에 둔다(새로고침해도 그대로). 이름은 API 조건과 같고, 쪽 번호만 1부터 센다.
 *   /admin/products?q=제주&status=ON_SALE&status=DRAFT&visible=true&sort=name,asc&page=2
 */

const PATH = '/admin/products'
const PAGE_SIZE = 20
const STATUSES = Object.keys(PRODUCT_STATUS_LABEL) // DRAFT, ON_SALE, STOPPED, ARCHIVED
/** 정렬할 수 있는 칸. 서버가 받는 칸만 정렬 단추를 단다(그 밖은 400) */
const SORTABLE = ['displayOrder', 'productCode', 'name', 'updatedAt']

// 관리자 상품 목록 화면
function AdminProductList() {
  const { pathname, search } = useLocation()
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const [categories, setCategories] = useState([])
  // 목록 API 의 응답({ content, page }) 또는 오류를, 그것을 부른 조건(key)과 함께 둔다
  const [loaded, setLoaded] = useState({ key: null, data: null, error: null })
  const [retry, setRetry] = useState(0)
  const [changing, setChanging] = useState(false)
  const [notice, setNotice] = useState(null)
  const [refresh, setRefresh] = useState(0)
  const showEditorActions = canPreviewAdminProductForm()
  const from = `${pathname}${search}`

  // 화면 주소 뒤 값 → 검색 조건. 모르는 값은 버린다.
  const q = searchParams.get('q')?.trim() || undefined
  const categoryId = intParam(searchParams, 'categoryId')
  const statuses = searchParams.getAll('status').filter((s) => STATUSES.includes(s))
  const statusKey = statuses.join(',') // 배열은 그릴 때마다 새로 만들어지므로, 다시 부를지 비교할 때는 글로 바꿔 본다
  const visible = ['true', 'false'].includes(searchParams.get('visible')) ? searchParams.get('visible') : undefined
  const [sortField, sortOrder] = (searchParams.get('sort') ?? '').split(',')
  const sort = SORTABLE.includes(sortField) ? { field: sortField, order: sortOrder === 'desc' ? 'desc' : 'asc' } : null
  const sortText = sort ? `${sort.field},${sort.order}` : undefined
  const page = Math.max(intParam(searchParams, 'page') ?? 1, 1)
  const requestKey = [q, categoryId, statusKey, visible, sortText, page, retry].join('|')
  // 지금 조건의 응답이 아직 오지 않았으면 둘 다 null → 표 자리에 「불러오는 중」
  const result = loaded.key === requestKey ? loaded.data : null
  const error = loaded.key === requestKey ? loaded.error : null

  // 카테고리로 찾기 칸의 목록(숨긴 카테고리도)
  useEffect(() => {
    let ignore = false
    getAdminCategories()
      .then((data) => {
        if (!ignore) setCategories(data)
      })
      .catch(() => {})
    return () => {
      ignore = true
    }
  }, [])

  // 조건이 바뀔 때마다 목록을 부른다
  useEffect(() => {
    let ignore = false
    getAdminProducts({
      q,
      categoryId,
      status: statusKey ? statusKey.split(',') : undefined,
      visible: visible === undefined ? undefined : visible === 'true',
      sort: sortText,
      page: page - 1,
      size: PAGE_SIZE,
    })
      .then((data) => {
        if (!ignore) setLoaded({ key: requestKey, data, error: null })
      })
      .catch((e) => {
        if (!ignore) setLoaded({ key: requestKey, data: null, error: e })
      })
    return () => {
      ignore = true
    }
  }, [requestKey, q, categoryId, statusKey, visible, sortText, page, refresh])

  /** 먼저 해당 줄에 반영하고, 표를 유지한 채 서버의 수정 시각·정렬·검색 결과를 맞춘다. */
  async function changeStatus(product, status) {
    if (changing) return
    setChanging(true)
    setNotice(null)
    try {
      await changeAdminProductStatus(product.id, { fromStatus: product.status, status })
      setLoaded((current) => {
        if (current.key !== requestKey || !current.data) return current
        const content = current.data.content.map((row) => row.id === product.id ? { ...row, status } : row)
        return { ...current, data: { ...current.data, content } }
      })
      setRefresh((n) => n + 1)
    } catch (error) {
      const conflict = error.code === 'PRODUCT_INVALID_STATUS'
      setNotice({ from, message: conflict ? '그사이 다른 관리자가 바꿨습니다. 목록을 다시 불러옵니다.' : error.message })
      if (conflict || error.code === 'PRODUCT_NOT_FOUND') setRetry((n) => n + 1)
    } finally {
      setChanging(false)
    }
  }

  /** 행의 아무 곳이나 누르면 수정 화면으로 간다. 판매상태 칸이나 링크·단추를 직접 누른 때와 글자를 끌어 고른 때는 그대로 둔다(키보드는 상품명 링크). */
  function openEdit(event, id) {
    if (event.target.closest('a, button, input, select, [data-status-cell]') || window.getSelection()?.toString()) return
    navigate(`${PATH}/${id}/edit`, { state: { from } })
  }

  // 「찾기」: 입력한 조건을 주소에 넣는다(1쪽부터, 정렬은 그대로)
  function handleSearch(event) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const next = new URLSearchParams()
    const text = form.get('q').trim()
    if (text) next.set('q', text)
    if (form.get('categoryId')) next.set('categoryId', form.get('categoryId'))
    form.getAll('status').forEach((s) => next.append('status', s))
    if (form.get('visible')) next.set('visible', form.get('visible'))
    if (sortText) next.set('sort', sortText)
    setSearchParams(next)
  }

  /** 칸 이름을 누르면: 처음엔 오름차순, 같은 칸을 다시 누르면 반대로 */
  const sortLink = (field) => {
    const current = sort ?? { field: 'displayOrder', order: 'asc' }
    const order = current.field === field && current.order === 'asc' ? 'desc' : 'asc'
    return linkWith(PATH, searchParams, { sort: `${field},${order}`, page: undefined })
  }
  const sortMark = (field) => {
    const current = sort ?? { field: 'displayOrder', order: 'asc' }
    if (current.field !== field) return null
    return current.order === 'asc' ? ' ▲' : ' ▼'
  }
  const sortHeader = (field, label, className) => (
    <th scope="col" className={className} aria-sort={ariaSort(sort, field)}>
      <Link to={sortLink(field)} className={styles.sortLink}>
        {label}
        {sortMark(field)}
      </Link>
    </th>
  )

  return (
    <div>
      <div className={styles.header}>
        <div>
          <h1>상품</h1>
          <p>판매상태·노출과 상관없이 모든 상품을 봅니다.</p>
        </div>
        {showEditorActions && (
          <Link to={`${PATH}/new`} state={{ from }} className={styles.primary}>+ 상품 등록</Link>
        )}
      </div>

      {/* key: 주소의 조건이 바뀌거나(조건 지우기·뒤로 가기) 카테고리 목록이 도착하면 입력 칸을 그 값으로 새로 그린다.
          카테고리 목록이 오기 전에는 고를 칸이 없어서 주소의 카테고리가 선택되지 않기 때문이다 */}
      <form
        key={`${searchParams}|${categories.length}`}
        className={styles.searchForm}
        onSubmit={handleSearch}
        role="search"
      >
        <label className={styles.field}>
          <span>상품명·코드</span>
          <input name="q" type="search" defaultValue={q ?? ''} placeholder="예: 제주, JJ-001" />
        </label>
        <label className={styles.field}>
          <span>카테고리</span>
          <select name="categoryId" defaultValue={categoryId ?? ''}>
            <option value="">전체</option>
            {categories.map((top) => [
              <option key={top.id} value={top.id}>
                {`${top.name}${top.visible ? '' : ' (숨김)'}`}
              </option>,
              ...top.children.map((child) => (
                <option key={child.id} value={child.id}>
                  {`\u3000└ ${child.name}${child.visible ? '' : ' (숨김)'}`}
                </option>
              )),
            ])}
          </select>
        </label>
        <fieldset className={styles.field}>
          <legend>판매상태</legend>
          <div className={styles.checks}>
            {STATUSES.map((status) => (
              <label key={status}>
                <input type="checkbox" name="status" value={status} defaultChecked={statuses.includes(status)} />
                {PRODUCT_STATUS_LABEL[status]}
              </label>
            ))}
          </div>
        </fieldset>
        <label className={styles.field}>
          <span>노출</span>
          <select name="visible" defaultValue={visible ?? ''}>
            <option value="">전체</option>
            <option value="true">노출</option>
            <option value="false">숨김</option>
          </select>
        </label>
        <div className={styles.buttons}>
          <button type="submit" className={styles.primary}>
            찾기
          </button>
          <Link to={PATH} className={styles.secondary}>
            조건 지우기
          </Link>
        </div>
      </form>

      {notice?.from === from && <Notice>{notice.message}</Notice>}
      {error ? (
        <ErrorMessage error={error} onRetry={() => setRetry((n) => n + 1)} />
      ) : !result ? (
        <Loading />
      ) : (
        <>
          <p className={styles.total}>
            모두 <strong className="num">{formatCount(result.page.totalElements)}</strong>개
          </p>
          <div className={styles.tableBox}>
            <table className={`${styles.table} ${styles.products}`}>
              <thead>
                <tr>
                  {sortHeader('displayOrder', '노출순서', styles.right)}
                  {sortHeader('productCode', '상품코드')}
                  {sortHeader('name', '상품명')}
                  <th scope="col">카테고리</th>
                  <th scope="col">판매상태</th>
                  <th scope="col">노출</th>
                  <th scope="col" className={styles.right}>
                    최저가(성인)
                  </th>
                  <th scope="col">다음 출발일</th>
                  {sortHeader('updatedAt', '수정 시각')}
                </tr>
              </thead>
              <tbody>
                {result.content.length === 0 && (
                  <tr>
                    <td colSpan={9} className={styles.empty}>
                      {result.page.totalElements > 0 ? (
                        // 상품은 있는데 이 쪽이 비었다 = 주소의 쪽 번호가 마지막 쪽보다 크다
                        <>
                          없는 쪽입니다. <Link to={linkWith(PATH, searchParams, { page: undefined })}>1쪽으로</Link>
                        </>
                      ) : (
                        '조건에 맞는 상품이 없습니다.'
                      )}
                    </td>
                  </tr>
                )}
                {result.content.map((product) => (
                  <tr
                    key={product.id}
                    className={showEditorActions ? styles.clickable : undefined}
                    onClick={showEditorActions ? (event) => openEdit(event, product.id) : undefined}
                  >
                    <td className={`${styles.right} num`}>{product.displayOrder}</td>
                    <td className="num">{product.productCode}</td>
                    <td>
                      {showEditorActions ? (
                        <Link to={`${PATH}/${product.id}/edit`} state={{ from }} className={styles.productName}>
                          {product.name}
                        </Link>
                      ) : (
                        <strong className={styles.productName}>{product.name}</strong>
                      )}
                      <span className={styles.sub}>
                        {PRODUCT_TYPE_LABEL[product.productType]} · {REGION_TYPE_LABEL[product.regionType]} ·{' '}
                        {formatTripLength(product.nights, product.days)}
                      </span>
                    </td>
                    <td>{product.categoryPath}</td>
                    <td data-status-cell="">
                      {showEditorActions ? (
                        <ProductStatusMenu product={product} inList disabled={changing}
                          onChange={(status) => changeStatus(product, status)} />
                      ) : (
                        <span className={`${styles.status} ${styles[product.status]}`}>
                          {PRODUCT_STATUS_LABEL[product.status]}
                        </span>
                      )}
                    </td>
                    <td>{product.visible ? '노출' : <span className={styles.sub}>숨김</span>}</td>
                    <td className={`${styles.right} num`}>
                      {product.minPrice === null ? '—' : formatPrice(product.minPrice)}
                    </td>
                    <td className="num">
                      {product.nextDepartureDate === null ? (
                        <span className={styles.sub}>예약할 출발일 없음</span>
                      ) : (
                        formatDate(product.nextDepartureDate)
                      )}
                    </td>
                    <td className="num">{formatDateTime(product.updatedAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pagination
            page={page}
            totalPages={result.page.totalPages}
            toHref={(n) => linkWith(PATH, searchParams, { page: n > 1 ? n : undefined })}
          />
        </>
      )}
    </div>
  )
}

/** 표 머리의 정렬 상태(화면 낭독기용). 정렬을 고르지 않았으면 노출순서 오름차순이다 */
function ariaSort(sort, field) {
  const current = sort ?? { field: 'displayOrder', order: 'asc' }
  if (current.field !== field) return undefined
  return current.order === 'asc' ? 'ascending' : 'descending'
}

export { AdminProductList }
