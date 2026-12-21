// A-20 출발일 목록(관리자). 명세: docs/api/product.md 「A-20 출발일 목록」·「A-20 출발건 상태 바꾸기」
import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { changeAdminDepartureStatus, getAdminDepartures, getAdminProducts } from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Notice } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { addMonths, isMonth, koreaThisMonth, koreaToday } from '../../../utils/dates.js'
import { formatDate, formatDateTime, formatMonth, formatPrice } from '../../../utils/format.js'
import { ADMIN_DEPARTURE_STATUS_LABEL } from '../../../utils/labels.js'
import { intParam, linkWith } from '../../../utils/query.js'
import { STATUS_ACTIONS } from './departureStatus.js'
import styles from './AdminProductList.module.css'

/*
 * 상품·달은 화면 주소 뒤 값에 둔다(새로고침해도 그대로): /admin/departures?productId=3&month=2026-12
 * 출발일을 누르면 상세·명단(A-23), 「일괄 등록」은 A-22. 달력 보기·행사취소(A-24)는 뒤에 따로 만든다.
 */

const PATH = '/admin/departures'

// 관리자 출발일 목록 화면
function AdminDepartureList() {
  const [searchParams, setSearchParams] = useSearchParams()
  const [products, setProducts] = useState(null)
  const [productsError, setProductsError] = useState(null)
  const [loaded, setLoaded] = useState({ key: null, data: null, error: null })
  const [retry, setRetry] = useState(0)
  const [busyId, setBusyId] = useState(null)
  const navigate = useNavigate()
  const [message, setMessage] = useState('')

  const productId = intParam(searchParams, 'productId')
  const month = isMonth(searchParams.get('month')) ? searchParams.get('month') : koreaThisMonth()
  const status = ADMIN_DEPARTURE_STATUS_LABEL[searchParams.get('status')] ? searchParams.get('status') : ''
  const requestKey = [productId, month, status, retry].join('|')
  const departures = loaded.key === requestKey ? loaded.data : null
  const error = loaded.key === requestKey ? loaded.error : null

  // 상품 고르기 칸(판매상태·노출과 상관없이 모두 — 서버가 한 번에 주는 100개까지)
  useEffect(() => {
    let ignore = false
    getAdminProducts({ sort: 'productCode,asc', size: 100 })
      .then((data) => {
        if (!ignore) setProducts(data.content)
      })
      .catch((e) => {
        if (!ignore) setProductsError(e)
      })
    return () => {
      ignore = true
    }
  }, [])

  // 상품·달·상태가 바뀌면 그 달의 출발건을 부른다
  useEffect(() => {
    if (productId == null) return undefined
    let ignore = false
    getAdminDepartures({ productId, month, status })
      .then((data) => {
        if (!ignore) setLoaded({ key: requestKey, data, error: null })
      })
      .catch((e) => {
        if (!ignore) setLoaded({ key: requestKey, data: null, error: e })
      })
    return () => {
      ignore = true
    }
  }, [requestKey, productId, month, status])

  // 행의 아무 곳이나 누르면 상세로 간다. 링크·단추를 직접 누른 때와 글자를 끌어 고른 때는 그대로 둔다(키보드는 출발일 링크)
  function openDetail(event, id) {
    if (event.target.closest('a, button, input, select') || window.getSelection()?.toString()) return
    navigate(`${PATH}/${id}`)
  }

  // 상태 바꾸기 단추: 화면이 본 상태를 함께 보내고, 끝나면(실패해도) 목록을 다시 부른다
  async function handleStatus(departure, status) {
    setBusyId(departure.id)
    setMessage('')
    try {
      await changeAdminDepartureStatus(departure.id, { fromStatus: departure.status, status })
    } catch (e) {
      setMessage(e.message)
    } finally {
      setBusyId(null)
      setRetry((n) => n + 1)
    }
  }

  const monthLink = (months) => linkWith(PATH, searchParams, { month: addMonths(month, months) })
  const newLink = `${PATH}/new${productId == null ? '' : `?productId=${productId}`}`
  // 서버는 출발일이 지난 출발건의 상태 바꾸기·수정을 막는다(409) — 한국 날짜로 어제까지는 단추를 숨긴다
  const today = koreaToday()

  return (
    <div>
      <div className={styles.header}>
        <div>
          <h1>출발일</h1>
          <p>상품을 고르면 그 달의 출발건을 상태와 상관없이 모두 봅니다.</p>
        </div>
        {productId != null && (
          <div className={styles.buttons}>
            <Link to={`${PATH}/bulk?productId=${productId}`} className={styles.secondary}>
              일괄 등록
            </Link>
            <Link to={newLink} className={styles.primary}>
              + 출발일 등록
            </Link>
          </div>
        )}
      </div>

      <div className={`${styles.searchForm} ${styles.departureFilters}`}>
        <label className={styles.field}>
          <span>상품</span>
          <select
            value={productId ?? ''}
            onChange={(e) => setSearchParams(e.target.value ? { productId: e.target.value, month, ...(status && { status }) } : {})}
            disabled={!products}
          >
            <option value="">{products ? '상품을 고르세요' : '불러오는 중…'}</option>
            {products?.map((p) => (
              <option key={p.id} value={p.id}>
                {`${p.productCode} · ${p.name}`}
              </option>
            ))}
          </select>
        </label>
        <label className={styles.field}>
          <span>상태</span>
          <select
            value={status}
            onChange={(e) => {
              const next = new URLSearchParams(searchParams)
              if (e.target.value) next.set('status', e.target.value)
              else next.delete('status')
              setSearchParams(next)
            }}
          >
            <option value="">모두</option>
            {Object.entries(ADMIN_DEPARTURE_STATUS_LABEL).map(([code, label]) => (
              <option key={code} value={code}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <div className={styles.buttons}>
          <Link to={monthLink(-1)} className={styles.secondary} aria-label="이전 달">
            ◀
          </Link>
          <strong className="num">{formatMonth(month)}</strong>
          <Link to={monthLink(1)} className={styles.secondary} aria-label="다음 달">
            ▶
          </Link>
        </div>
      </div>

      {productsError && <ErrorMessage error={productsError} />}
      {message && <Notice>{message}</Notice>}

      {productId == null ? (
        <p className={styles.empty}>상품을 고르세요.</p>
      ) : error ? (
        <ErrorMessage error={error} onRetry={() => setRetry((n) => n + 1)} />
      ) : !departures ? (
        <Loading />
      ) : (
        <div className={styles.tableBox}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">출발일</th>
                <th scope="col">귀국일</th>
                <th scope="col">항공·출발</th>
                <th scope="col">상태</th>
                <th scope="col" className={styles.right}>
                  예약 / 최소 / 최대
                </th>
                <th scope="col" className={styles.right}>
                  성인 1인
                </th>
                <th scope="col">예약 마감</th>
                <th scope="col">관리</th>
              </tr>
            </thead>
            <tbody>
              {departures.length === 0 && (
                <tr>
                  <td colSpan={8} className={styles.empty}>
                    이 달에는 출발건이 없습니다.
                  </td>
                </tr>
              )}
              {departures.map((d) => (
                <tr key={d.id} className={styles.clickable} onClick={(event) => openDetail(event, d.id)}>
                  <td className={`${styles.departureInfo} num`}>
                    <Link to={`${PATH}/${d.id}`}>{formatDate(d.departureDate)}</Link>
                    {d.startTime && <span className={styles.sub}>{d.startTime.slice(0, 5)} 시작</span>}
                    {d.departureCode && <span className={styles.sub}>{d.departureCode}</span>}
                  </td>
                  <td className="num">{formatDate(d.returnDate)}</td>
                  <td>{d.flightInfo ?? <span className={styles.sub}>—</span>}</td>
                  <td className={styles.departureInfo}>
                    {ADMIN_DEPARTURE_STATUS_LABEL[d.status]}
                    {autoCloseReason(d) && <span className={styles.sub}>예약마감 · {autoCloseReason(d)}</span>}
                  </td>
                  <td className={`${styles.right} num`}>
                    {d.reservedPax} / {d.minPax} / {d.maxPax ?? '제한 없음'}
                  </td>
                  <td className={`${styles.right} num`}>{formatPrice(d.adultPrice)}</td>
                  <td className="num">{d.bookingDeadline ? formatDateTime(d.bookingDeadline) : '출발 전날까지'}</td>
                  <td>
                    <div className={styles.buttons}>
                      {(d.departureDate < today ? [] : (STATUS_ACTIONS[d.status] ?? [])).map(({ status, label }) => (
                        <button
                          key={status}
                          type="button"
                          className={styles.secondary}
                          disabled={busyId != null}
                          onClick={() => handleStatus(d, status)}
                        >
                          {label}
                        </button>
                      ))}
                      {d.departureDate >= today && !['CANCELLED', 'DEPARTED'].includes(d.status) && (
                        <Link to={`${PATH}/${d.id}/edit`} className={styles.secondary}>
                          {d.remainingPax === 0 ? '정원 늘리기' : '수정'}
                        </Link>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}

/** 모객중·출발확정인데 예약할 수 없으면 자동 마감 — 그 이유(명세 A-20). 아니면 null */
function autoCloseReason(d) {
  if (!['OPEN', 'GUARANTEED'].includes(d.status) || d.bookable) return null
  return d.remainingPax === 0 ? '정원 참 — 자동' : '마감일시 지남 — 자동'
}

export { AdminDepartureList }
