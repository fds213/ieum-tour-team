// C-50 머리글·메뉴, C-51 바닥글 — 고객 화면의 공통 틀
import { useEffect, useState } from 'react'
import { Link, Outlet, useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { getSiteSettings } from '../api/content.js'
import { getCategories } from '../api/product.js'
import { ExternalIcon, MenuIcon, PhoneIcon, SearchIcon } from '../components/Icons.jsx'
import { Logo } from '../components/Logo.jsx'
import { PageErrorBoundary } from '../components/PageErrorBoundary.jsx'
import { PhoneText } from '../components/PhoneText.jsx'
import { SNS_LABEL, TERMS_TYPE_FOOTER_LABEL } from '../utils/labels.js'
import styles from './CustomerLayout.module.css'

/*
 * 카테고리 메뉴는 GET /api/categories(상품 영역), 로고·상담 전화·시티투어·바닥글 사업자 정보는 GET /api/site-settings(콘텐츠 영역).
 * 머리글·바닥글은 불러오지 못한 부분만 빼고 그린다 — 화면 전체가 멈추지 않게.
 * 시티투어 메뉴는 우리 상품이 아니라 사이트 설정의 cityTourUrl(기존 시티투어 예약 사이트)로 보낸다. 비어 있으면 메뉴를 그리지 않는다.
 * 하위 카테고리는 PC 머리글에 펼치지 않는다 — 상품 목록 화면의 칸에서 고른다(docs/ui/customer.md C-50). 휴대폰 메뉴에는 보인다.
 */

/** 머리글 위 띠의 고객 메뉴(PC) */
const TOP_LINKS = [
  { to: '/reservations/lookup', label: '예약 조회' },
  { to: '/notices', label: '공지사항' },
  { to: '/faq', label: '자주 묻는 질문' },
]

/** 바닥글의 약관·안내 링크. 약관·방침(C-41)은 ?type= 으로 종류를 고른다 */
const FOOTER_LINKS = [
  { to: '/terms?type=SERVICE', label: TERMS_TYPE_FOOTER_LABEL.SERVICE },
  { to: '/terms?type=PRIVACY_POLICY', label: TERMS_TYPE_FOOTER_LABEL.PRIVACY_POLICY, strong: true },
  { to: '/terms?type=DOMESTIC_TRAVEL', label: TERMS_TYPE_FOOTER_LABEL.DOMESTIC_TRAVEL },
  { to: '/company', label: '회사 소개' },
  { to: '/notices', label: '공지사항' },
  { to: '/faq', label: '자주 묻는 질문' },
  { to: '/support', label: '상담 안내' },
]

// 고객 화면의 틀: 머리글 + 화면(Outlet) + 바닥글
function CustomerLayout() {
  const [categories, setCategories] = useState([])
  // 사이트 설정: undefined = 불러오는 중, null = 불러오지 못함
  const [settings, setSettings] = useState(undefined)
  const { pathname } = useLocation()

  // 카테고리 메뉴. 불러오지 못하면 메뉴만 비우고 화면은 그대로 보인다.
  useEffect(() => {
    let ignore = false
    getCategories()
      .then((data) => {
        if (!ignore) setCategories(data)
      })
      .catch(() => {})
    return () => {
      ignore = true
    }
  }, [])

  // 사이트 설정(로고·상담 전화·시티투어·사업자 정보). 불러오지 못하면 그 줄들만 뺀다.
  useEffect(() => {
    let ignore = false
    getSiteSettings()
      .then((data) => {
        if (!ignore) setSettings(data)
      })
      .catch(() => {
        if (!ignore) setSettings(null)
      })
    return () => {
      ignore = true
    }
  }, [])

  // 다른 화면으로 가면 맨 위에서 보인다(같은 화면 안에서 조건만 바꿀 때는 그 자리에 둔다).
  useEffect(() => {
    window.scrollTo(0, 0)
  }, [pathname])

  return (
    <div className={styles.page}>
      <a href="#main-content" className={styles.skipLink}>
        본문 바로가기
      </a>
      <SiteHeader categories={categories} settings={settings} />
      <main id="main-content" tabIndex={-1} className={styles.main}>
        <PageErrorBoundary resetKey={pathname}>
          <Outlet />
        </PageErrorBoundary>
      </main>
      {/* 메인은 살구빛 바탕이 바닥글에 바로 닿게 위 여백을 없앤다 */}
      <SiteFooter settings={settings} flush={pathname === '/'} />
    </div>
  )
}

// 머리글(C-50): 상담 띠(PC) · 로고 · 카테고리 메뉴 · 검색창 · 좁은 화면의 메뉴 단추
function SiteHeader({ categories, settings }) {
  const [menuOpen, setMenuOpen] = useState(false)
  const cityTourUrl = settings?.cityTourUrl
  const phone = settings?.phone

  return (
    <header className={styles.header}>
      {/* 고객 메뉴(예약 조회·공지·FAQ)는 늘 보인다 — PC 에서는 예약 조회로 가는 길이 여기뿐이다.
          상담 전화는 사이트 설정에 있을 때만(불러오는 중·실패·값 없음이면 그 자리만 비운다) */}
      <div className={styles.topBar}>
        <div className={`${styles.inner} ${styles.topBarInner}`}>
          {phone && (
            <p className={styles.topPhone}>
              <PhoneIcon size={14} />
              <span>
                상담 <PhoneText value={phone} />
                {settings.businessHours && ` · ${settings.businessHours}`}
              </span>
            </p>
          )}
          <nav aria-label="고객 메뉴" className={styles.topLinks}>
            {TOP_LINKS.map((link) => (
              <Link key={link.to} to={link.to}>
                {link.label}
              </Link>
            ))}
          </nav>
        </div>
      </div>
      {/* 최상위 카테고리가 많아 한 줄에 다 들어가지 않으면 메뉴가 둘째 줄로 내려간다(높이를 막지 않는다) */}
      <div className={`${styles.inner} ${styles.mainBar}`}>
        <Logo name={settings?.companyName ?? '이음여행'} imageUrl={settings?.logoUrl} />
        <nav aria-label="상품 메뉴" className={styles.categoryNav}>
          <ul>
            {categories.map((category) => (
              <li key={category.id}>
                {/* 긴 이름은 한 줄로 두고 줄여 보인다 — 전체 이름은 title 로 */}
                <Link to={`/products?categoryId=${category.id}`} title={category.name} className={styles.categoryLink}>
                  {category.name}
                </Link>
              </li>
            ))}
            {cityTourUrl && (
              <li>
                <a href={cityTourUrl} target="_blank" rel="noopener noreferrer" className={styles.cityTourLink}>
                  시티투어
                  <ExternalIcon />
                  <span className="sr-only">(새 창, 시티투어 예약 사이트)</span>
                </a>
              </li>
            )}
          </ul>
        </nav>
        <SearchForm id="q-header" className={styles.headerSearch} />
        <div className={styles.menuArea}>
          <button
            type="button"
            className={styles.menuButton}
            aria-expanded={menuOpen}
            aria-controls="mobile-menu"
            onClick={() => setMenuOpen((open) => !open)}
          >
            <MenuIcon />
            <span className="sr-only">{menuOpen ? '메뉴 닫기' : '메뉴 열기'}</span>
          </button>
          {menuOpen && (
            // 좁은 화면의 메뉴. 안의 링크를 누르면 닫는다.
            <div
              id="mobile-menu"
              className={styles.mobileMenu}
              onClick={(event) => {
                if (event.target.closest('a')) setMenuOpen(false)
              }}
            >
              <SearchForm id="q-menu" onSearch={() => setMenuOpen(false)} />
              <nav aria-label="상품 메뉴" className={styles.mobileNav}>
                {categories.map((category) => (
                  <div key={category.id}>
                    <Link to={`/products?categoryId=${category.id}`} className={styles.mobileTop}>
                      {category.name}
                    </Link>
                    {category.children.length > 0 && (
                      <ul className={styles.mobileChildren}>
                        {category.children.map((child) => (
                          <li key={child.id}>
                            <Link to={`/products?categoryId=${child.id}`}>{child.name}</Link>
                          </li>
                        ))}
                      </ul>
                    )}
                  </div>
                ))}
                <div className={styles.mobileLinks}>
                  {cityTourUrl && (
                    <a href={cityTourUrl} target="_blank" rel="noopener noreferrer" className={styles.withIcon}>
                      시티투어 <ExternalIcon />
                      <span className="sr-only">(새 창, 시티투어 예약 사이트)</span>
                    </a>
                  )}
                  {TOP_LINKS.map((link) => (
                    <Link key={link.to} to={link.to}>
                      {link.label}
                    </Link>
                  ))}
                  {phone && (
                    <a href={`tel:${phone}`}>
                      상담 <PhoneText value={phone} />
                    </a>
                  )}
                </div>
              </nav>
            </div>
          )}
        </div>
      </div>
    </header>
  )
}

// 상품 검색(C-03): 검색어를 넣으면 /products?q=검색어 로 간다
function SearchForm({ id, className = '', onSearch }) {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const current = searchParams.get('q') ?? ''

  // 찾기를 누르면 검색 결과(상품 목록) 화면으로
  function handleSubmit(event) {
    event.preventDefault()
    const q = new FormData(event.currentTarget).get('q').trim()
    navigate(q ? `/products?q=${encodeURIComponent(q)}` : '/products')
    onSearch?.()
  }

  return (
    <form role="search" className={`${styles.search} ${className}`} onSubmit={handleSubmit}>
      <label className="sr-only" htmlFor={id}>
        상품 검색
      </label>
      {/* key: 주소의 검색어가 바뀌면 입력 칸도 그 값으로 새로 그린다 */}
      <input
        key={current}
        id={id}
        name="q"
        type="search"
        defaultValue={current}
        placeholder="지역·상품명·상품코드 검색"
      />
      <button type="submit" aria-label="검색">
        <SearchIcon size={16} />
      </button>
    </form>
  )
}

// 바닥글(C-51): 약관·안내 링크 · 사업자 정보 · 상담·입금 계좌 · 관련 링크·SNS. 비어 있는 설정은 그 줄째 뺀다(명세).
function SiteFooter({ settings, flush }) {
  // 사업자 정보는 표시 의무가 있는 값이라 비어 있는 줄만 빼고 모두 싣는다(docs/api/content.md)
  const business = settings
    ? [
        ['상호', settings.companyName],
        ['대표', settings.ceoName],
        ['사업자등록번호', settings.businessNo],
        ['관광사업자 등록번호', settings.tourismBusinessNo],
        ['통신판매업 신고번호', settings.mailOrderBusinessNo],
        ['주소', settings.address],
        ['보증보험', settings.guaranteeInsurance],
      ].filter(([, value]) => Boolean(value))
    : []
  const hasContact = Boolean(settings?.phone || settings?.businessHours || settings?.email)
  const hasLinks = Boolean(settings && (settings.relatedLinks.length > 0 || settings.snsLinks.length > 0))

  return (
    <footer className={`${styles.footer} ${flush ? styles.footerFlush : ''}`}>
      <div className={styles.inner}>
        <nav aria-label="약관·안내" className={styles.footerLinks}>
          {FOOTER_LINKS.map((link) => (
            <Link key={link.to} to={link.to} className={link.strong ? styles.strong : undefined}>
              {link.label}
            </Link>
          ))}
        </nav>

        {settings && (
          <div className={styles.footerInfo}>
            {/* 이름표 칸은 많아야 40% — 긴 주소·번호가 와도 이름표가 눌리거나 값이 칸을 넘지 않는다 */}
            <dl className={styles.business}>
              {business.map(([label, value]) => (
                <div key={label}>
                  <dt>{label}</dt>
                  <dd>{value}</dd>
                </div>
              ))}
            </dl>
            <div className={styles.footerContact}>
              {hasContact && (
                <div>
                  <p className={styles.footerLabel}>상담</p>
                  {settings.phone && (
                    <a href={`tel:${settings.phone}`} className={`${styles.footerPhone} num`}>
                      <PhoneText value={settings.phone} />
                    </a>
                  )}
                  {settings.businessHours && <p className={styles.small}>{settings.businessHours}</p>}
                  {settings.email && <p className={styles.small}>{settings.email}</p>}
                </div>
              )}
              {settings.bankAccount && (
                <div>
                  <p className={styles.footerLabel}>입금 계좌</p>
                  <p className={styles.footerAccount}>
                    {settings.bankAccount.bankName} {settings.bankAccount.accountNo}
                  </p>
                  <p className={styles.small}>예금주 {settings.bankAccount.accountHolder}</p>
                </div>
              )}
            </div>
          </div>
        )}

        {hasLinks && (
          <div className={styles.footerRelated}>
            {settings.relatedLinks.map((link) => (
              <a key={link.url + link.name} href={link.url} target="_blank" rel="noopener noreferrer">
                {link.name}
              </a>
            ))}
            {settings.snsLinks.map((link) => (
              <a key={link.url} href={link.url} target="_blank" rel="noopener noreferrer" className={styles.sns}>
                {SNS_LABEL[link.type]}
              </a>
            ))}
          </div>
        )}
        <p className={styles.copyright}>© {settings?.companyName ?? '이음여행'}</p>
      </div>
    </footer>
  )
}

export { CustomerLayout }
