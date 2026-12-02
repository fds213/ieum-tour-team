import { Link } from 'react-router-dom'
import styles from './Pagination.module.css'

/**
 * 쪽 이동. 화면 주소의 쪽 번호는 1부터 센다(API 는 0부터 — 부르는 쪽이 1을 뺀다). 한 쪽뿐이면 그리지 않는다.
 * 쪽이 많으면 처음·끝·지금 앞뒤만 보인다. toHref(쪽 번호) 는 그 쪽의 주소를 돌려주는 함수다.
 */
function Pagination({ page, totalPages, toHref }) {
  if (totalPages <= 1) return null
  return (
    <nav aria-label="쪽" className={styles.pagination}>
      {page > 1 ? (
        <Link to={toHref(page - 1)} aria-label="이전 쪽" className={styles.cell}>
          ‹
        </Link>
      ) : (
        <span className={`${styles.cell} ${styles.disabled}`} aria-hidden="true">
          ‹
        </span>
      )}
      {pageItems(page, totalPages).map((item, i) =>
        item === null ? (
          <span key={`gap-${i}`} className={`${styles.cell} ${styles.disabled}`} aria-hidden="true">
            …
          </span>
        ) : (
          <Link
            key={item}
            to={toHref(item)}
            aria-current={item === page ? 'page' : undefined}
            className={`${styles.cell} num ${item === page ? styles.current : ''}`}
          >
            {item}
          </Link>
        ),
      )}
      {page < totalPages ? (
        <Link to={toHref(page + 1)} aria-label="다음 쪽" className={styles.cell}>
          ›
        </Link>
      ) : (
        <span className={`${styles.cell} ${styles.disabled}`} aria-hidden="true">
          ›
        </span>
      )}
    </nav>
  )
}

/** 보일 쪽 번호. 건너뛴 자리는 null(「…」). (5, 108) → [1, null, 4, 5, 6, null, 108] */
function pageItems(page, totalPages) {
  const shown = [1, page - 1, page, page + 1, totalPages].filter((n) => n >= 1 && n <= totalPages)
  const pages = [...new Set(shown)].sort((a, b) => a - b)
  const items = []
  pages.forEach((n, i) => {
    const prev = pages[i - 1]
    if (prev !== undefined && n - prev === 2) items.push(prev + 1)
    else if (prev !== undefined && n - prev > 2) items.push(null)
    items.push(n)
  })
  return items
}

export { Pagination }
