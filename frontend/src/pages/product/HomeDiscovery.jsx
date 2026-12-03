// C-01 메인의 카테고리 바로가기·추천 여행·배너 — Home.jsx 가 그린다
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { getCategories } from '../../api/product.js'
import { ChevronIcon } from '../../components/Icons.jsx'
import { ProductCard } from '../../components/ProductCard.jsx'
import { SectionHeading } from '../../components/SectionHeading.jsx'
import styles from './Home.module.css'

/** 좁은 화면(700px 아래)에서 보여 주는 추천 여행 수 — Home.module.css 의 nth-child(n + 5) 와 같게 둔다 */
const RECOMMENDATIONS_ON_PHONE = 4

// 카테고리 그림: area 면 지역(핀), 아니면 최상위 카테고리(나침반)
function CategoryIcon({ area }) {
  return (
    <svg
      className={styles.categoryIcon}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.6"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      {area ? (
        <>
          <path d="M12 21s5.5-6.9 5.5-11a5.5 5.5 0 1 0-11 0c0 4.1 5.5 11 5.5 11Z" />
          <circle cx="12" cy="10" r="1.65" />
        </>
      ) : (
        <>
          <circle cx="12" cy="12" r="9" />
          <path d="m16 8-2.4 5.6L8 16l2.4-5.6L16 8Z" />
        </>
      )}
    </svg>
  )
}

/**
 * 카테고리 바로가기: 최상위 카테고리(국내여행·해외여행·체험)마다 한 줄 — 왼쪽은 그 카테고리 전체, 오른쪽은 하위 지역.
 * 하위가 넘치면 다음 줄로 내려간다(가로로 넘기지 않는다). 카테고리가 없거나 불러오지 못하면 줄을 그리지 않는다.
 */
function HomeCategoryShortcuts() {
  // undefined = 불러오는 중, null = 불러오지 못함
  const [categories, setCategories] = useState(undefined)

  useEffect(() => {
    let ignore = false
    getCategories()
      .then((data) => {
        if (!ignore) setCategories(data)
      })
      .catch(() => {
        if (!ignore) setCategories(null)
      })
    return () => {
      ignore = true
    }
  }, [])

  if (categories === undefined) return <div className={`${styles.categorySkeleton} ${styles.pulse}`} aria-hidden="true" />
  if (!categories?.length) return null

  return (
    <nav aria-label="여행 카테고리 바로가기">
      <ul className={styles.categoryGroups}>
        {categories.map((category) => (
          <li key={category.id} className={styles.categoryGroup}>
            <Link className={styles.categoryGroupLink} to={`/products?categoryId=${category.id}`}>
              <CategoryIcon area={false} />
              <span>{category.name}</span>
              <ChevronIcon className={styles.categoryChevron} />
            </Link>
            {category.children.length > 0 && (
              <ul className={styles.categoryChildren}>
                {category.children.map((child) => (
                  <li key={child.id}>
                    <Link
                      className={styles.categoryLink}
                      to={`/products?categoryId=${child.id}`}
                      aria-label={`${category.name} ${child.name}`}
                    >
                      <CategoryIcon area />
                      <span>{child.name}</span>
                    </Link>
                  </li>
                ))}
              </ul>
            )}
          </li>
        ))}
      </ul>
    </nav>
  )
}

// 배너 「지금 떠나는 이음여행」 — 출발일 빠른순 상품 목록으로. [가정: P2 에서 메인 배너 관리(A-45)로 바뀐다]
function HomeDepartureBanner() {
  return (
    <aside className={styles.banner} aria-labelledby="departure-banner-title">
      <div className={styles.bannerBody}>
        <p className={styles.bannerLabel}>출발 일정</p>
        <h2 id="departure-banner-title">
          지금 떠나는
          <br />
          이음여행
        </h2>
        <p>가까운 출발일부터 둘러보세요.</p>
        <Link to="/products?sort=departure" className={styles.bannerAction}>
          출발일 순으로 보기 <ChevronIcon />
        </Link>
      </div>
    </aside>
  )
}

/** 추천 여행(대표 상품 8개까지) + 배너. products 는 메인 API 의 featuredProducts(ProductListItem[]) */
function HomeRecommendations({ products }) {
  return (
    <div className={styles.discovery}>
      <section className={styles.recommendations} aria-label="추천 여행">
        <SectionHeading title="지금, 이음여행이 추천하는 여행" to="/products" />
        {products.length ? (
          <>
            <ul className={styles.recommendationList}>
              {products.map((product) => (
                <li key={product.id}>
                  <ProductCard product={product} variant="featured" />
                </li>
              ))}
            </ul>
            {/* 좁은 화면은 4개만 보여 주므로(Home.module.css) 그 아래에서 나머지로 이어 준다 */}
            {products.length > RECOMMENDATIONS_ON_PHONE && (
              <Link to="/products" className={styles.recommendationMore}>
                상품 전체 보기 <ChevronIcon />
              </Link>
            )}
          </>
        ) : (
          <p className={styles.empty}>지금 소개할 추천 여행이 없습니다.</p>
        )}
      </section>
      <HomeDepartureBanner />
    </div>
  )
}

// 추천 여행을 불러오는 동안의 자리 — 배너는 먼저 보인다
function HomeRecommendationsSkeleton() {
  return (
    <div className={styles.discovery} aria-busy="true">
      <div className={styles.recommendations}>
        <div className={`${styles.headingSkeleton} ${styles.pulse}`} />
        <ul className={styles.recommendationList} aria-hidden="true">
          {[1, 2, 3, 4].map((index) => (
            <li key={index}>
              <div className={styles.cardSkeleton}>
                <div className={`${styles.cardSkeletonImage} ${styles.pulse}`} />
                <div className={styles.cardSkeletonBody}>
                  <span className={styles.pulse} />
                  <span className={styles.pulse} />
                  <span className={styles.pulse} />
                </div>
              </div>
            </li>
          ))}
        </ul>
      </div>
      <HomeDepartureBanner />
    </div>
  )
}

export { HomeCategoryShortcuts, HomeRecommendations, HomeRecommendationsSkeleton }
