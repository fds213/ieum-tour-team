// C-50 머리글·메뉴, C-51 바닥글 — 고객 화면 공통.
import { useEffect, useRef, useState } from 'react'
import { Link, Outlet, useLocation, useSearchParams } from 'react-router-dom'
import { getSiteSettings } from '../api/content.js'
import { getMemberMe } from '../api/member.js'
import { getCategories, getCollections } from '../api/product.js'
import { SearchIcon } from '../components/Icons.jsx'
import { Logo } from '../components/Logo.jsx'
import { PageErrorBoundary } from '../components/PageErrorBoundary.jsx'
import { PhoneText } from '../components/PhoneText.jsx'
import { SNS_LABEL, TERMS_TYPE_FOOTER_LABEL } from '../utils/labels.js'
import { SiteSearch } from './SiteSearch.jsx'
import { findHomeActivity, HOME_CATEGORY_ID } from '../pages/product/homeCategories.js'
import { memberReservationLink } from '../pages/member/reservationLinks.js'
import { CustomerProductNav } from './CustomerProductNav.jsx'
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

  // 목록은 로딩 뒤 직접 복원한다. 같은 상세에서 날짜만 바꾸면 그대로 둔다.
  useEffect(() => {
    if (pathname !== '/products') window.scrollTo(0, 0)
  }, [pathname])

  const domesticCategory = categories?.find(({ id }) => id === HOME_CATEGORY_ID.domestic)
  const activityCategory = findHomeActivity(categories, domesticCategory)

  return (
    <div ref={pageRef} className={styles.page}>
      <a href="#main-content" className={styles.skipLink}>본문 바로가기</a>
      <SiteHeader settings={settings} headerRef={headerRef} categories={categories} collections={collections} />
      <main id="main-content" tabIndex={-1} className={styles.main}>
        <PageErrorBoundary resetKey={pathname}><Outlet context={{ categories, categoryError, settings, domesticCategory, activityCategory }} /></PageErrorBoundary>
      </main>
      <SiteFooter settings={settings} home={pathname === '/'} />
    </div>
  )
}

// 상품 메뉴와 고객 메뉴, 통합 검색 단추를 배치한다.
function SiteHeader({ settings, headerRef, categories, collections, previewUpcoming }) {
  const [open, setOpen] = useState(false)
  const signedIn = useHeaderMember()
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
        <CustomerProductNav className={styles.productNav} categories={categories}
          cityTourUrl={settings?.cityTourUrl} collections={collections} lodgingEnabled={settings?.lodgingMenuEnabled}
          passEnabled={settings?.passMenuEnabled} previewUpcoming={previewUpcoming} />
        <div className={styles.utility}>
          <button type="button" ref={opener} className={styles.headerSearch} aria-haspopup="dialog" onClick={() => setOpen(true)}><SearchIcon size={17} />통합 검색</button>
          <SupportMenu />
          <Link className={styles.accountLink} to={signedIn ? memberReservationLink() : '/login'}>
            {signedIn ? '마이페이지' : '로그인'}
          </Link>
        </div>
      </div>
      {open && <SiteSearch initial={params.get('q') ?? ''} onDismiss={dismiss} />}
    </header>
  )
}

// 회원 이동과 탭 복귀 시 현재 세션을 확인한다. 목록의 쿼리 변경은 세션 조회를 반복하지 않는다.
function useHeaderMember() {
  const { pathname, key } = useLocation()
  const entryKey = /^\/(login|signup)(\/|$)/.test(pathname) ? key : pathname
  const [signedIn, setSignedIn] = useState(false)

  useEffect(() => {
    let request = 0
    function refresh() {
      if (document.hidden) return
      const current = ++request
      getMemberMe().then(
        (member) => { if (request === current) setSignedIn(Boolean(member?.name?.trim())) },
        () => { if (request === current) setSignedIn(false) },
      )
    }
    refresh()
    window.addEventListener('focus', refresh)
    window.addEventListener('pageshow', refresh)
    document.addEventListener('visibilitychange', refresh)
    return () => {
      request++
      window.removeEventListener('focus', refresh)
      window.removeEventListener('pageshow', refresh)
      document.removeEventListener('visibilitychange', refresh)
    }
  }, [entryKey])

  return signedIn
}

const SUPPORT_LINKS = [
  ['/notices', '공지사항'],
  ['/faq', 'FAQ'],
  ['/support', '고객센터'],
  ['/reservations/lookup', '예약 조회'],
]

// 고객지원은 다른 메뉴로 이동하거나 바깥을 누르면 닫는다.
function SupportMenu() {
  const details = useRef(null)
  const summary = useRef(null)
  const { key } = useLocation()
  useEffect(() => { details.current.open = false }, [key])
  useEffect(() => {
    function dismiss(event) {
      if (details.current?.open && !details.current.contains(event.target)) details.current.open = false
    }
    // 큰 화면에서는 클릭 없이 마우스만 옮겨도 상품 메뉴가 열린다.
    function enterProducts(event) {
      if (details.current?.open && event.pointerType === 'mouse' && window.matchMedia('(min-width: 60.01rem)').matches
        && event.target.closest?.(`.${styles.productNav}`)) dismiss(event)
    }
    document.addEventListener('pointerdown', dismiss)
    document.addEventListener('focusin', dismiss)
    document.addEventListener('pointerover', enterProducts)
    return () => {
      document.removeEventListener('pointerdown', dismiss)
      document.removeEventListener('focusin', dismiss)
      document.removeEventListener('pointerover', enterProducts)
    }
  }, [])

  return (
    <details ref={details} className={styles.supportMenu} onKeyDown={(event) => {
      if (event.key === 'Escape' && details.current.open) {
        event.preventDefault()
        details.current.open = false
        summary.current.focus()
      }
    }}>
      <summary ref={summary}>고객지원</summary>
      <ul>{SUPPORT_LINKS.map(([url, label]) => <li key={url}><Link to={url}>{label}</Link></li>)}</ul>
    </details>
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
