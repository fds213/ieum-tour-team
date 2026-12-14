// C-50 머리글·메뉴, C-51 바닥글 — 고객 화면 공통.
import { useEffect, useId, useRef, useState } from 'react'
import { Link, Outlet, useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { getSiteSettings } from '../api/content.js'
import { getCategories, getCollections, getProducts } from '../api/product.js'
import { CustomerDialog } from '../components/CustomerDialog.jsx'
import { ChevronIcon, ExternalIcon, SearchIcon } from '../components/Icons.jsx'
import { Logo } from '../components/Logo.jsx'
import { PageErrorBoundary } from '../components/PageErrorBoundary.jsx'
import { PhoneText } from '../components/PhoneText.jsx'
import { PRODUCT_TYPE_LABEL, SNS_LABEL, TERMS_TYPE_FOOTER_LABEL } from '../utils/labels.js'
import { linkWith } from '../utils/query.js'
import { findHomeActivity, HOME_CATEGORY_ID } from '../pages/product/homeCategories.js'
import styles from './CustomerLayout.module.css'

const FOOTER_LINKS = [
  { to: '/terms?type=SERVICE', label: TERMS_TYPE_FOOTER_LABEL.SERVICE },
  { to: '/terms?type=PRIVACY_POLICY', label: TERMS_TYPE_FOOTER_LABEL.PRIVACY_POLICY, strong: true },
  { to: '/terms?type=DOMESTIC_TRAVEL', label: TERMS_TYPE_FOOTER_LABEL.DOMESTIC_TRAVEL },
  { to: '/company', label: '회사 소개' },
  { to: '/notices', label: '공지사항' },
  { to: '/faq', label: '자주 묻는 질문' },
  { to: '/support', label: '상담 안내' },
]
// [미확정] 인기 검색어 운영 기준을 정할 때까지 쓰는 예시다.
const POPULAR = ['제주', '오사카', '요트', '다낭', '경주']

// 공통에서 읽은 카테고리·사이트 설정은 메인에도 전달한다.
function CustomerLayout() {
  const [categories, setCategories] = useState(null)
  const [categoryError, setCategoryError] = useState(null)
  const [collections, setCollections] = useState([])
  const [settings, setSettings] = useState(null)
  const { pathname } = useLocation()
  const pageRef = useRef(null)
  const headerRef = useRef(null)

  useEffect(() => {
    let active = true
    getCategories().then(
      (data) => { if (active) setCategories(data) },
      (error) => { if (active) setCategoryError(error) },
    )
    getCollections().then((data) => { if (active) setCollections(data) }).catch(() => {})
    getSiteSettings().then((data) => { if (active) setSettings(data) }).catch(() => {})
    return () => { active = false }
  }, [])

  useEffect(() => {
    const page = pageRef.current
    const header = headerRef.current
    const updateHeaderHeight = () => {
      page.style.setProperty('--customer-header-height', `${header.getBoundingClientRect().height}px`)
    }
    updateHeaderHeight()
    const observer = new ResizeObserver(updateHeaderHeight)
    observer.observe(header)
    return () => observer.disconnect()
  }, [])

  useEffect(() => { window.scrollTo(0, 0) }, [pathname])

  const domesticCategory = categories?.find(({ id }) => id === HOME_CATEGORY_ID.domestic)
  const activityCategory = findHomeActivity(categories, domesticCategory)

  return (
    <div ref={pageRef} className={styles.page}>
      <a href="#main-content" className={styles.skipLink}>본문 바로가기</a>
      <SiteHeader settings={settings} headerRef={headerRef} domesticCategory={domesticCategory}
        activityCategory={activityCategory} collections={collections} />
      <main id="main-content" tabIndex={-1} className={styles.main}>
        <PageErrorBoundary resetKey={pathname}><Outlet context={{ categories, categoryError, settings, domesticCategory, activityCategory }} /></PageErrorBoundary>
      </main>
      <SiteFooter settings={settings} home={pathname === '/'} />
    </div>
  )
}

// 상품 메뉴와 고객 메뉴, 상품 검색 단추를 배치한다.
function SiteHeader({ settings, headerRef, domesticCategory, activityCategory, collections }) {
  const [open, setOpen] = useState(false)
  const opener = useRef(null)
  const [params] = useSearchParams()
  function dismiss() {
    setOpen(false)
    requestAnimationFrame(() => opener.current?.focus({ preventScroll: true }))
  }
  return (
    <header ref={headerRef} className={styles.header}>
      <div className={`${styles.inner} ${styles.mainBar}`}>
        <Logo name={settings?.companyName ?? '이음여행'} imageUrl={settings?.logoUrl} />
        <nav aria-label="상품 메뉴" className={styles.productNav}>
          {['FREE', 'PACKAGE'].map((type) => (
            <Link key={type} to={`/products?productType=${type}`}>{PRODUCT_TYPE_LABEL[type]}</Link>
          ))}
          {activityCategory && <Link to={`/products?categoryId=${activityCategory.id}`}>{[domesticCategory?.name, activityCategory.name].filter(Boolean).join(' › ')}</Link>}
          <CollectionMenu collections={collections} />
          {settings?.cityTourUrl && <a href={settings.cityTourUrl} target="_blank" rel="noopener noreferrer">시티투어 <ExternalIcon size={14} /><span className="sr-only">(새 창)</span></a>}
        </nav>
        <nav aria-label="고객 메뉴" className={styles.utility}>
          <Link to="/reservations/lookup">예약 조회</Link><Link to="/support">고객센터</Link>
        </nav>
        <button type="button" ref={opener} className={styles.headerSearch} aria-haspopup="dialog" onClick={() => setOpen(true)}><SearchIcon size={17} />상품 검색</button>
      </div>
      {open && <HeaderSearch initial={params.get('q') ?? ''} onDismiss={dismiss} />}
    </header>
  )
}

// 공개한 묶음이 있을 때만 기획전 단추를 보이고 묶음별 상품 링크를 펼친다.
function CollectionMenu({ collections }) {
  const { key: locationKey } = useLocation()
  const [openLocationKey, setOpenLocationKey] = useState(null)
  const open = openLocationKey === locationKey
  const menuRef = useRef(null)
  const buttonRef = useRef(null)
  const listId = useId()

  // 뒤로·앞으로 가기로 같은 위치에 돌아와도 다시 펼쳐지지 않게 한다.
  if (openLocationKey !== null && !open) setOpenLocationKey(null)

  // 링크를 고르거나 Esc를 누르면 감출 링크에서 단추로 초점을 옮긴다.
  function closeAndFocus() {
    setOpenLocationKey(null)
    buttonRef.current?.focus({ preventScroll: true })
  }

  // 상품 목록에서 묶음만 바뀌어도 새 목록의 제목부터 보인다.
  function selectCollection() {
    closeAndFocus()
    window.scrollTo(0, 0)
  }

  useEffect(() => {
    if (!open) return

    // 사파리에서 링크를 누르면 초점이 잠시 사라질 수 있어 바깥에서 일어난 입력만 확인한다.
    function closeOutside(event) {
      if (!menuRef.current?.contains(event.target)) setOpenLocationKey(null)
    }

    // 메뉴 안에서 초점이 사라져도 Esc로 닫을 수 있게 한다.
    function handleKeyDown(event) {
      if (event.key === 'Escape') closeAndFocus()
    }

    document.addEventListener('pointerdown', closeOutside)
    document.addEventListener('focusin', closeOutside)
    document.addEventListener('keydown', handleKeyDown)
    return () => {
      document.removeEventListener('pointerdown', closeOutside)
      document.removeEventListener('focusin', closeOutside)
      document.removeEventListener('keydown', handleKeyDown)
    }
  }, [open])

  if (!collections.length) return null
  return (
    <div ref={menuRef} className={styles.collectionMenu}>
      <button type="button" ref={buttonRef} className={styles.collectionButton}
        aria-expanded={open} aria-controls={listId} onClick={() => setOpenLocationKey(open ? null : locationKey)}>
        기획전 <ChevronIcon direction={open ? 'up' : 'down'} />
      </button>
      <ul id={listId} className={styles.collectionList} hidden={!open}>
        {collections.map(({ id, name }) => (
          <li key={id}><Link to={`/products?collectionId=${id}`} onClick={selectCollection}>{name}</Link></li>
        ))}
      </ul>
    </div>
  )
}

// 공개 키워드 검색을 짧게 기다렸다 호출하고, 이전 입력의 응답을 무시한다.
function HeaderSearch({ initial, onDismiss }) {
  const navigate = useNavigate()
  const [query, setQuery] = useState(initial)
  const [result, setResult] = useState(null)
  const [index, setIndex] = useState(-1)
  const q = query.trim()
  const options = result?.q === q ? result.items : []
  const active = options[index]
  useEffect(() => {
    if (q.length < 2) return
    let current = true
    const delay = window.setTimeout(() => {
      getProducts({ q, size: 6 }).then(
        (data) => { if (current) setResult({ q, items: data.content }) },
        () => { if (current) setResult({ q, items: [] }) },
      )
    }, 180)
    return () => { current = false; window.clearTimeout(delay) }
  }, [q])

  function go(keyword, item) {
    onDismiss()
    navigate(item ? `/products/${item.id}` : linkWith('/products', new URLSearchParams(), { q: keyword }))
  }

  return (
    <CustomerDialog title="어디로 떠나고 싶으세요?" onDismiss={onDismiss}>
      <form role="search" className={styles.searchForm} onSubmit={(event) => { event.preventDefault(); go(q, active) }}>
        <label htmlFor="header-keyword" className="sr-only">지역·상품명·상품코드</label>
        <input id="header-keyword" type="search" role="combobox" data-initial-focus autoComplete="off" value={query}
          placeholder="지역·상품명·상품코드" aria-expanded={options.length > 0} aria-autocomplete="list"
          aria-controls="header-suggestions" aria-activedescendant={active ? `header-option-${active.id}` : undefined}
          onChange={(event) => { setQuery(event.target.value); setIndex(-1) }}
          onKeyDown={(event) => {
            if (!options.length || event.nativeEvent.isComposing || !['ArrowDown', 'ArrowUp'].includes(event.key)) return
            event.preventDefault()
            const down = event.key === 'ArrowDown'
            setIndex((current) => current < 0 ? (down ? 0 : options.length - 1) : (current + (down ? 1 : -1) + options.length) % options.length)
          }} />
        <button type="submit">검색</button>
      </form>
      <ul id="header-suggestions" role="listbox" aria-label="자동완성" hidden={!options.length} className={styles.suggestions}>
        {options.map((item, i) => <li key={item.id} id={`header-option-${item.id}`} role="option" aria-selected={i === index}>
          <button tabIndex={-1} type="button" onClick={() => go(q, item)}>{item.name}<small>{item.productCode}</small></button>
        </li>)}
      </ul>
      {!q && <div className={styles.popular}><h3>인기 검색어</h3><div>{POPULAR.map((word) => <button type="button" key={word} onClick={() => go(word)}>{word}</button>)}</div></div>}
    </CustomerDialog>
  )
}

// 사업자와 상담 정보를 각각 한 줄로 배치한다. 좁은 화면에서는 자연스럽게 줄을 넘긴다.
function SiteFooter({ settings, home }) {
  const bank = settings?.bankAccount
  const business = [
    ['상호', settings?.companyName], ['대표', settings?.ceoName], ['사업자등록번호', settings?.businessNo],
    ['관광사업자 등록번호', settings?.tourismBusinessNo], ['통신판매업 신고번호', settings?.mailOrderBusinessNo],
    ['주소', settings?.address], ['보증보험', settings?.guaranteeInsurance],
  ]
  const contact = [
    ['상담', settings?.phone && <a href={`tel:${settings.phone}`}><PhoneText value={settings.phone} /></a>],
    ['운영 시간', settings?.businessHours], ['이메일', settings?.email],
    ['입금 계좌', bank && `${bank.bankName} ${bank.accountNo} · 예금주 ${bank.accountHolder}`],
  ]
  const related = settings?.relatedLinks ?? []
  const social = settings?.snsLinks ?? []

  return (
    <footer className={`${styles.footer} ${home ? styles.homeFooter : ''}`}>
      <div className={styles.inner}>
        <nav aria-label="약관·안내" className={styles.footerLinks}>
          {FOOTER_LINKS.map(({ to, label, strong }) => <Link key={to} to={to} className={strong ? styles.strong : undefined}>{label}</Link>)}
        </nav>
        <FooterRow entries={business} />
        <FooterRow entries={contact} />
        {(related.length > 0 || social.length > 0) && <div className={styles.related}>
          {related.map(({ url, name }) => <a key={url + name} href={url} target="_blank" rel="noopener noreferrer">{name}</a>)}
          {social.map(({ url, type }) => <a key={url + type} href={url} target="_blank" rel="noopener noreferrer">{SNS_LABEL[type]}</a>)}
        </div>}
        <p className={styles.copyright}>© {settings?.companyName ?? '이음여행'}</p>
      </div>
    </footer>
  )
}

// 등록되지 않은 운영 정보는 빈 라벨을 그리지 않는다.
function FooterRow({ entries }) {
  const shown = entries.filter(([, value]) => Boolean(value))
  return shown.length ? <dl className={styles.footerRow}>{shown.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl> : null
}

export { CustomerLayout, SiteHeader }
