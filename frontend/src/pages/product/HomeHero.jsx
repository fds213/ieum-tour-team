// C-01 메인의 첫 화면(히어로)과 여행 상품 검색 칸 — Home.jsx 가 그린다
import { useNavigate } from 'react-router-dom'
import { ChevronIcon, SearchIcon } from '../../components/Icons.jsx'
import { addMonths, koreaThisMonth } from '../../utils/dates.js'
import { formatMonth } from '../../utils/format.js'
import { linkWith } from '../../utils/query.js'
import styles from './Home.module.css'

// 첫 화면: 명조 제목·소개 글·「여행 찾아보기」(아래 검색 칸으로 내려간다) + 검색 칸
function HomeHero() {
  return (
    <>
      <section className={styles.hero} aria-labelledby="home-title">
        <div className={styles.heroPhoto} aria-hidden="true" />
        <div className={`${styles.frame} ${styles.heroContent}`}>
          <p className={styles.heroBrand} lang="en">
            IEUMTRAVEL
          </p>
          <h1 id="home-title" className={styles.heroTitle}>
            세상을 더 가깝게,
            <br />
            <span>여행으로 잇다</span>
          </h1>
          <p className={styles.heroDescription}>
            사람과 사람, 도시와 도시.
            <br />
            이음여행과 함께 특별한 순간을 만나보세요.
          </p>
          <a href="#travel-search" className={styles.primaryAction}>
            여행 찾아보기 <ChevronIcon />
          </a>
        </div>
      </section>
      <div className={`${styles.frame} ${styles.searchWidget}`}>
        <HomeSearch />
      </div>
    </>
  )
}

/**
 * 여행 상품 검색(C-03): 여행지·상품명과 출발 월을 골라 상품 목록(/products?q=…&month=…)으로 간다.
 * 출발 월은 이번 달(한국 날짜)부터 6달 — 상품 목록의 출발월 칸과 같은 범위·같은 값(month)이다.
 */
function HomeSearch() {
  const navigate = useNavigate()
  const thisMonth = koreaThisMonth()
  const months = Array.from({ length: 6 }, (_, i) => addMonths(thisMonth, i))

  // 「여행 검색」을 누르면 고른 조건으로 상품 목록 화면에 간다. 비운 조건은 주소에 넣지 않는다.
  function handleSubmit(event) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    navigate(linkWith('/products', new URLSearchParams(), { q: form.get('q').trim(), month: form.get('month') }))
  }

  return (
    <form
      role="search"
      aria-label="메인 여행 상품 검색"
      id="travel-search"
      tabIndex={-1}
      className={styles.searchForm}
      onSubmit={handleSubmit}
    >
      <p className={styles.searchTitle}>여행 상품 검색</p>
      <div className={styles.searchFields}>
        <div className={styles.searchField}>
          <label htmlFor="q-home">여행지 또는 상품명</label>
          <input id="q-home" name="q" type="search" placeholder="제주, 일본 등" />
        </div>
        <div className={styles.searchField}>
          <label htmlFor="month-home">출발 월</label>
          <select id="month-home" name="month" defaultValue="">
            <option value="">전체</option>
            {months.map((month) => (
              <option key={month} value={month}>
                {formatMonth(month)}
              </option>
            ))}
          </select>
        </div>
        <button type="submit" className={styles.searchButton}>
          <SearchIcon /> 여행 검색
        </button>
      </div>
    </form>
  )
}

export { HomeHero }
