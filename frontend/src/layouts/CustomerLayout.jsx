// C-50 머리글·메뉴, C-51 바닥글 — 고객 화면의 공통 틀
import { useEffect, useState } from 'react'
import { Link, Outlet, useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { getCategories } from '../api/product.js'
import { Logo } from '../components/Logo.jsx'
import styles from './CustomerLayout.module.css'

/**
 * 시티투어 메뉴(C-50)의 바깥 주소 — 지역의 시티투어 예약 사이트. 시티투어는 우리 상품이 아니라 그 사이트로 보낸다.
 * 개발용 가짜 주소다. 실제 주소는 저장소에 적지 않는다.
 * [가정] 사이트 설정 API(GET /api/site-settings 의 cityTourUrl, 콘텐츠 영역)가 생기면 그 값으로 바꾼다.
 */
const CITY_TOUR_URL = 'https://example.com/city-tour'

/** 머리글·바닥글의 고객 메뉴. 화면이 아직 없는 것은 "준비 중인 화면"으로 간다(App.jsx) */
const CUSTOMER_LINKS = [
  { to: '/reservations/lookup', label: '예약 조회' },
  { to: '/notices', label: '공지사항' },
  { to: '/faq', label: '자주 묻는 질문' },
  { to: '/support', label: '상담 안내' },
]

// 고객 화면의 틀: 머리글 + 화면(Outlet) + 바닥글
function CustomerLayout() {
  const [categories, setCategories] = useState([])
  const [menuOpen, setMenuOpen] = useState(false)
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

  // 다른 화면으로 가면 맨 위에서 보인다(같은 화면 안에서 조건만 바꿀 때는 그 자리에 둔다).
  useEffect(() => {
    window.scrollTo(0, 0)
  }, [pathname])

  return (
    <div className={styles.page}>
      <a href="#main-content" className={styles.skipLink}>
        본문 바로가기
      </a>
      <header className={styles.header}>
        <div className={styles.topBar}>
          <div className={styles.inner}>
            <nav aria-label="고객 메뉴" className={styles.topLinks}>
              {CUSTOMER_LINKS.map((link) => (
                <Link key={link.to} to={link.to}>
                  {link.label}
                </Link>
              ))}
            </nav>
          </div>
        </div>
        <div className={`${styles.inner} ${styles.mainBar}`}>
          <Logo />
          <nav aria-label="상품 메뉴" className={styles.categoryNav}>
            <ul>
              {categories.map((category) => (
                <li key={category.id}>
                  <Link
                    to={`/products?categoryId=${category.id}`}
                    title={category.name}
                    className={styles.categoryLink}
                  >
                    {category.name}
                  </Link>
                </li>
              ))}
              <li>
                <a href={CITY_TOUR_URL} target="_blank" rel="noopener noreferrer" className={styles.categoryLink}>
                  시티투어 ↗<span className="sr-only">(새 창, 시티투어 예약 사이트)</span>
                </a>
              </li>
            </ul>
          </nav>
          <SearchForm id="q-header" className={styles.headerSearch} />
          <button
            type="button"
            className={styles.menuButton}
            aria-expanded={menuOpen}
            aria-controls="mobile-menu"
            onClick={() => setMenuOpen((open) => !open)}
          >
            <span aria-hidden="true">☰</span>
            <span className="sr-only">{menuOpen ? '메뉴 닫기' : '메뉴 열기'}</span>
          </button>
        </div>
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
            <nav aria-label="상품 메뉴">
              {categories.map((category) => (
                <div key={category.id} className={styles.mobileGroup}>
                  <Link to={`/products?categoryId=${category.id}`} className={styles.mobileTop}>
                    {category.name}
                  </Link>
                  {category.children.length > 0 && (
                    <ul>
                      {category.children.map((child) => (
                        <li key={child.id}>
                          <Link to={`/products?categoryId=${child.id}`}>{child.name}</Link>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              ))}
            </nav>
            <div className={styles.mobileLinks}>
              <a href={CITY_TOUR_URL} target="_blank" rel="noopener noreferrer">
                시티투어 ↗
              </a>
              {CUSTOMER_LINKS.map((link) => (
                <Link key={link.to} to={link.to}>
                  {link.label}
                </Link>
              ))}
            </div>
          </div>
        )}
      </header>

      <main id="main-content" tabIndex={-1} className={styles.main}>
        <Outlet />
      </main>

      <footer className={styles.footer}>
        <div className={styles.inner}>
          <nav aria-label="약관·안내" className={styles.footerLinks}>
            <Link to="/terms">이용약관</Link>
            <Link to="/terms" className={styles.strong}>
              개인정보처리방침
            </Link>
            <Link to="/company">회사 소개</Link>
            <Link to="/notices">공지사항</Link>
            <Link to="/faq">자주 묻는 질문</Link>
            <Link to="/support">상담 안내</Link>
          </nav>
          {/* 상호·대표·사업자 번호·연락처·입금 계좌는 사이트 설정 API(GET /api/site-settings, C-51)를 만들면 싣는다 */}
          <p className={styles.copyright}>© 이음여행</p>
        </div>
      </footer>
    </div>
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
        <svg viewBox="0 0 20 20" width="16" height="16" aria-hidden="true">
          <circle cx="9" cy="9" r="6" fill="none" stroke="currentColor" strokeWidth="2" />
          <path d="m13.5 13.5 4 4" stroke="currentColor" strokeWidth="2" strokeLinecap="round" />
        </svg>
      </button>
    </form>
  )
}

export { CustomerLayout }
