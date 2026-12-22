// C-02 상품 목록(카테고리), C-03 검색 결과 — 같은 화면이다. 명세: docs/api/product.md 「C-02 상품 목록·검색」
import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate, useNavigationType, useSearchParams } from 'react-router-dom'
import { getCategories, getCollections, getProducts, usesProductMock } from '../../api/product.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Loading } from '../../components/Loading.jsx'
import { Pagination } from '../../components/Pagination.jsx'
import { ProductCard } from '../../components/ProductCard.jsx'
import { isDate, isMonth } from '../../utils/dates.js'
import { formatCount, formatMonth, formatShortDate } from '../../utils/format.js'
import { PRODUCT_TYPE_LABEL } from '../../utils/labels.js'
import { idParam, intParam, linkWith } from '../../utils/query.js'
import { HOME_CATEGORY_ID } from './homeCategories.js'
import styles from './ProductList.module.css'

/*
 * 고른 조건은 모두 화면 주소 뒤 값에 둔다(링크로 공유·뒤로 가기가 된다). 화면 주소와 API 조건의 관계:
 * | 화면 주소               | API 조건                                   |
 * | categoryId, collectionId, q, month, date | 같은 이름                       |
 * | days=1 · 2-3 · 4-5 · 6- | daysFrom, daysTo                           |
 * | guaranteed=1            | departureStatus=GUARANTEED                 |
 * | sort=price-asc 등       | sort=minPrice,asc 등 (없으면 추천순)       |
 * | page=1부터              | page=0부터 (사람이 보는 주소라 1부터 센다) |
 */

const PAGE_SIZE = 20 // 한 쪽 20개 (docs/ui/customer.md C-02)

const DAYS_OPTIONS = [
  { value: '1', label: '당일', from: 1, to: 1 },
  { value: '2-3', label: '2–3일', from: 2, to: 3 },
  { value: '4-5', label: '4–5일', from: 4, to: 5 },
  { value: '6-', label: '6일 이상', from: 6, to: undefined },
]

const SORT_OPTIONS = [
  { value: undefined, label: '추천순', api: undefined },
  { value: 'price-asc', label: '낮은 가격순', api: 'minPrice,asc' },
  { value: 'price-desc', label: '높은 가격순', api: 'minPrice,desc' },
  { value: 'departure', label: '출발일 빠른순', api: 'nextDepartureDate,asc' },
]

// 상품 목록 화면
function ProductList() {
  const [searchParams] = useSearchParams()
  const navigate = useNavigate()
  const { key: historyKey } = useLocation()
  const navigationType = useNavigationType()
  const [initialOpen] = useState(() => typeof window === 'undefined' || window.matchMedia('(min-width: 64rem)').matches)
  const [categories, setCategories] = useState(null)
  const [collections, setCollections] = useState(null)
  // 상품 목록 API 의 응답({ content, page }) 또는 오류를, 그것을 부른 조건(key)과 함께 둔다
  const [loaded, setLoaded] = useState({ key: null, data: null, error: null })
  const [retry, setRetry] = useState(0) // 「다시 시도」를 누를 때마다 1씩 늘려 다시 부른다

  // 화면 주소 뒤 값 → 화면 조건. 주소는 사용자가 바꿀 수 있으니 모르는 값은 버린다.
  const categoryId = intParam(searchParams, 'categoryId')
  const collectionId = searchParams.get('collectionId')?.trim() || undefined
  const inCollection = collectionId !== undefined
  const productType = Object.keys(PRODUCT_TYPE_LABEL).find((type) => type === searchParams.get('productType'))
  const soon = searchParams.get('soon') === '1'
  const mock = usesProductMock()
  const origin = mock ? searchParams.get('origin')?.trim() : undefined
  const trip = mock && ['round', 'oneway'].includes(searchParams.get('trip')) ? searchParams.get('trip') : undefined
  const requestedDate = searchParams.get('date') ?? (mock ? searchParams.get('departure') : null)
  const departure = isDate(requestedDate) ? requestedDate : undefined
  const requestedReturn = searchParams.get('returnDate') ?? (mock ? searchParams.get('arrival') : null)
  const arrival = trip !== 'oneway' && isDate(requestedReturn) ? requestedReturn : undefined
  const theme = searchParams.get('theme') === '1'
  const paxValue = mock ? intParam(searchParams, 'pax') : undefined
  const pax = paxValue >= 1 && paxValue <= 9 ? paxValue : undefined
  const seat = mock && ['economy', 'premium', 'business'].includes(searchParams.get('seat')) ? searchParams.get('seat') : undefined
  const q = searchParams.get('q')?.trim() || undefined
  const days = DAYS_OPTIONS.find((o) => o.value === searchParams.get('days'))?.value
  const month = isMonth(searchParams.get('month')) ? searchParams.get('month') : undefined
  const guaranteed = searchParams.get('guaranteed') === '1'
  const sort = SORT_OPTIONS.find((o) => o.value && o.value === searchParams.get('sort'))?.value
  const page = Math.max(intParam(searchParams, 'page') ?? 1, 1)
  const requestKey = JSON.stringify([categoryId, collectionId, productType, soon, origin, trip, departure, arrival, pax, seat, theme, q, days, month, guaranteed, sort, page, retry])
  // 지금 조건의 응답이 아직 오지 않았으면 둘 다 null → 목록 자리에 「불러오는 중」(옛 조건의 목록을 남기지 않는다)
  const result = loaded.key === requestKey ? loaded.data : null
  const error = loaded.key === requestKey ? loaded.error : null
  const layoutReady = Boolean(result) && categories !== null && (!inCollection || collections !== null)
  const panelRef = useListScroll(historyKey, navigationType, layoutReady)

  // 카테고리 칸(제목·하위 카테고리 고르기). 불러오지 못하면 칸만 비운다.
  useEffect(() => {
    let ignore = false
    getCategories()
      .then((data) => {
        if (!ignore) setCategories(data)
      })
      .catch(() => {
        if (!ignore) setCategories([])
      })
    return () => {
      ignore = true
    }
  }, [])

  // 기획전 이름 조회는 상품 목록과 별개다. 조회에 실패하면 제목은 기본값을 쓴다.
  useEffect(() => {
    if (!inCollection) return
    let ignore = false
    getCollections().then(
      (data) => { if (!ignore) setCollections(data) },
      () => { if (!ignore) setCollections([]) },
    )
    return () => { ignore = true }
  }, [inCollection])

  // 조건이 바뀔 때마다 상품 목록을 부른다. ignore: 응답이 오기 전에 조건이 또 바뀌면 늦게 온 옛 응답은 버린다.
  useEffect(() => {
    let ignore = false
    const dayRange = DAYS_OPTIONS.find((o) => o.value === days)
    getProducts({
      categoryId,
      collectionId,
      productType,
      soon: soon || undefined,
      date: departure,
      returnDate: arrival,
      theme: theme || undefined,
      ...(mock ? { origin, trip, pax, seat } : {}),
      q,
      daysFrom: dayRange?.from,
      daysTo: dayRange?.to,
      month,
      departureStatus: guaranteed ? 'GUARANTEED' : undefined,
      sort: SORT_OPTIONS.find((o) => o.value === sort)?.api,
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
  }, [requestKey, categoryId, collectionId, productType, soon, mock, origin, trip, departure, arrival, pax, seat, theme, q, days, month, guaranteed, sort, page])

  /** 조건을 바꾸는 링크 — 조건이 바뀌면 1쪽부터 */
  const filterLink = (changes) => linkWith('/products', searchParams, { ...changes, page: undefined })
  const resetLink = linkWith('/products', new URLSearchParams(), { collectionId })

  const { parent, selected } = findCategory(categories ?? [], categoryId)
  const collectionName = collections?.find(({ id }) => id === idParam(collectionId))?.name
  const productTitle = q ? `'${q}' 검색 결과` : soon ? '곧 출발하는 여행' : (selected?.name ?? PRODUCT_TYPE_LABEL[productType] ?? (categoryId !== undefined ? '여행 상품' : '전체 상품'))
  const title = inCollection ? (collectionName ?? '기획전 상품') : productTitle
  const domestic = (parent ?? selected)?.id === HOME_CATEGORY_ID.domestic
  const isFiltered = Boolean(theme || days || month || guaranteed || soon || origin || trip || departure || arrival || pax || seat)
  const canReset = isFiltered || q || productType || categoryId !== undefined || sort || page > 1
  const legacyConditions = [
    days && [DAYS_OPTIONS.find(({ value }) => value === days).label, { days: undefined }],
    month && [formatMonth(month), { month: undefined }],
    departure && [`출발 ${formatShortDate(departure)}`, { date: undefined, departure: undefined }],
    arrival && [`귀환 ${formatShortDate(arrival)}`, { returnDate: undefined, arrival: undefined }],
    trip && [trip === 'round' ? '왕복' : '편도', { trip: undefined }],
    theme && ['테마여행', { theme: undefined }],
  ].filter(Boolean)

  return (
    <div className={styles.container}>
      <div className={styles.heading}>
        {parent && (
          <Link to={filterLink({ categoryId: parent.id })} className={styles.parentLink}>
            {parent.name}
          </Link>
        )}
        <h1>{title}</h1>
      </div>

      <div className={styles.resultsLayout}>
      <aside className={styles.filterPanel} aria-label="검색 조건">
        <details ref={panelRef} className={styles.filterDisclosure} open={initialOpen}>
          <summary>검색 조건</summary>
          <div className={styles.filterContent}>
            <RegionFilter categories={categories ?? []} parent={parent} selected={selected}
              categoryId={categoryId} toHref={(id) => filterLink({ categoryId: id })} />
            <fieldset className={styles.filterGroup}>
              <legend>상품 유형</legend>
              {Object.entries(PRODUCT_TYPE_LABEL).map(([type, label]) => (
                <label key={type} className={styles.checkRow}>
                  <input type="checkbox" checked={productType === type && !theme}
                    onChange={(event) => navigate(filterLink({ productType: event.target.checked ? type : undefined, theme: undefined }))} />
                  {label}
                </label>
              ))}
              {domestic && !theme && <Link className={styles.secondaryFilter} to={filterLink({ productType: undefined, theme: '1' })}>테마여행 검색</Link>}
            </fieldset>
            <fieldset className={styles.filterGroup}>
              <legend>출발 상태</legend>
              <label className={styles.switchRow}>
                출발 확정만 보기
                <input type="checkbox" role="switch" checked={guaranteed}
                  onChange={(event) => navigate(filterLink({ guaranteed: event.target.checked ? '1' : undefined }))} />
              </label>
              <label className={styles.switchRow}>
                곧 출발
                <input type="checkbox" role="switch" checked={soon}
                  onChange={(event) => navigate(filterLink({ soon: event.target.checked ? '1' : undefined }))} />
              </label>
            </fieldset>
          </div>
        </details>
        {canReset
          ? <Link to={resetLink} className={styles.reset}>↻ 초기화</Link>
          : <span className={styles.reset} aria-disabled="true">↻ 초기화</span>}
      </aside>
      <div className={styles.results}>
      {legacyConditions.length > 0 && (
        <nav aria-label="적용된 검색 조건" className={styles.appliedConditions}>
          {legacyConditions.map(([label, changes]) => (
            <Link key={label} to={filterLink(changes)} aria-label={`${label} 조건 지우기`}>{label} <span aria-hidden="true">×</span></Link>
          ))}
        </nav>
      )}
      <div className={styles.toolbar}>
        <p className={styles.count}>
          {result && (
            <>
              <strong className="num">{formatCount(result.page.totalElements)}</strong>개 상품
            </>
          )}
        </p>
        <nav aria-label="정렬" className={styles.sorts}>
          {SORT_OPTIONS.map((option) => (
            <Link
              key={option.label}
              to={filterLink({ sort: option.value })}
              aria-current={sort === option.value ? 'true' : undefined}
              className={sort === option.value ? styles.sortActive : styles.sort}
            >
              {option.label}
            </Link>
          ))}
        </nav>
      </div>

      {error ? (
        <ErrorMessage error={error} onRetry={() => setRetry((n) => n + 1)} />
      ) : !result ? (
        <Loading />
      ) : result.content.length === 0 && result.page.totalElements > 0 ? (
        // 상품은 있는데 이 쪽이 비었다 = 주소의 쪽 번호가 마지막 쪽보다 크다
        <div className={styles.empty}>
          <p className={styles.emptyTitle}>없는 쪽입니다.</p>
          <Link to={filterLink({})} className={styles.emptyButton}>
            1쪽으로
          </Link>
        </div>
      ) : result.content.length === 0 ? (
        <div className={styles.empty}>
          <p className={styles.emptyTitle}>조건에 맞는 상품이 없습니다.</p>
          <p className={styles.emptyHint}>
            {isFiltered ? '검색 조건을 줄여 다시 찾아보세요.' : '다른 검색어나 카테고리로 찾아보세요.'}
          </p>
          {(isFiltered || q || productType || categoryId !== undefined || inCollection) && (
            <Link
              to={isFiltered ? linkWith('/products', new URLSearchParams(), { categoryId, collectionId, q, productType }) : '/products'}
              className={styles.emptyButton}
            >
              {isFiltered ? '조건 지우기' : '전체 상품 보기'}
            </Link>
          )}
        </div>
      ) : (
        <div className={styles.grid} data-products-list>
          {result.content.map((product) => (
            <ProductCard key={product.id} product={product} departureDate={departure} />
          ))}
        </div>
      )}

      {result && (
        <Pagination
          page={page}
          totalPages={result.page.totalPages}
          toHref={(n) => linkWith('/products', searchParams, { page: n > 1 ? n : undefined })}
        />
      )}
      </div>
      </div>
    </div>
  )
}

// 좁은 화면은 검색 조건을 펼치면 카드가 밀리므로, 펼침 상태부터 되살린 뒤 스크롤한다.
function useListScroll(key, navigationType, ready) {
  const panelRef = useRef(null)
  useLayoutEffect(() => {
    if (!ready) return undefined
    const panel = panelRef.current
    // 주소를 직접 열면 라우터 키가 늘 'default'다. 새로고침해도 유지되는 브라우저 방문 기록 키를 쓴다.
    const storageKey = `ieum:products-scroll:${key === 'default' ? window.navigation?.currentEntry?.key ?? performance.timeOrigin : key}`
    let saved
    try {
      if (navigationType === 'POP') saved = JSON.parse(sessionStorage.getItem(storageKey))
    } catch { /* 세션 저장소를 쓸 수 없으면 기본 위치에서 시작한다. */ }
    if (typeof saved?.open === 'boolean') panel.open = saved.open
    window.scrollTo(0, saved?.y ?? 0)
    function save() {
      try {
        sessionStorage.setItem(storageKey, JSON.stringify({ open: panel.open, y: window.scrollY }))
      } catch { /* 저장이 막혀도 목록 조건은 URL에서 읽는다. */ }
    }
    const controller = new AbortController()
    window.addEventListener('scroll', save, { passive: true, signal: controller.signal })
    panel.addEventListener('toggle', save, { signal: controller.signal })
    return () => controller.abort()
  }, [key, navigationType, ready])
  return panelRef
}

/** 카테고리 나무에서 고른 카테고리(selected)와 그 상위 카테고리(parent)를 찾는다 */
function findCategory(categories, id) {
  for (const top of categories) {
    if (top.id === id) return { parent: undefined, selected: top }
    const child = top.children.find((c) => c.id === id)
    if (child) return { parent: top, selected: child }
  }
  return { parent: undefined, selected: undefined }
}

// 전체·국내·해외를 고르고 공개 하위 지역과 기존 독립 카테고리도 열 수 있다.
function RegionFilter({ categories, parent, selected, categoryId, toHref }) {
  const regionIds = [HOME_CATEGORY_ID.domestic, HOME_CATEGORY_ID.overseas]
  const region = parent ?? selected
  const regions = [[undefined, '전체'], ...regionIds.map((id, index) => [
    categories.find((category) => category.id === id)?.id,
    index === 0 ? '국내' : '해외',
  ]).filter(([id]) => id !== undefined)]
  const items = region && regionIds.includes(region.id)
    ? region.children
    : region?.children.length ? region.children : categories.filter(({ id }) => !regionIds.includes(id))

  return (
    <nav aria-label="지역 구분" className={styles.filterGroup}>
      <p className={styles.regionTitle}>지역 구분</p>
      <div className={styles.segments}>
        {regions.map(([id, label]) => (
          <Link key={label} to={toHref(id)} aria-current={(id === undefined ? categoryId === undefined : region?.id === id) ? 'true' : undefined}>
            {label}
          </Link>
        ))}
      </div>
      {items.length > 0 && (
        <ul className={styles.subregions}>
          {items.map(({ id, name }) => (
            <li key={id}><Link to={toHref(id)} aria-current={selected?.id === id ? 'true' : undefined}>{name}</Link></li>
          ))}
        </ul>
      )}
    </nav>
  )
}

export { ProductList }
