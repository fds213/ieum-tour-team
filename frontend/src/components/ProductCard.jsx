import { Link } from 'react-router-dom'
import { formatPriceOrFree, formatShortDate, formatTripLength } from '../utils/format.js'
import { DEPARTURE_STATUS_LABEL, REGION_TYPE_LABEL } from '../utils/labels.js'
import { ProductImage } from './ProductImage.jsx'
import { linkWith } from '../utils/query.js'
import styles from './ProductCard.module.css'

/**
 * 상품 카드 한 장(목록·메인). product 는 상품 목록 API 의 한 줄(ProductListItem).
 * variant="featured" 는 메인의 추천 여행 카드 — 살구빛 바탕, 낮은 그림, 이름 두 줄까지, 금색 가격.
 */
function ProductCard({ product, variant = 'standard', departureDate }) {
  const featured = variant === 'featured'
  const selection = { month: departureDate?.slice(0, 7), date: departureDate }
  const detailLink = linkWith(`/products/${product.id}`, new URLSearchParams(), selection)
  return (
    <Link to={detailLink} className={`${styles.card} ${featured ? styles.featured : ''}`}>
      <div className={styles.imageBox}>
        <ProductImage src={product.thumbnailUrl} alt={product.name} className={styles.image} />
        {product.guaranteed && <span className={styles.guaranteed}>{DEPARTURE_STATUS_LABEL.GUARANTEED}</span>}
      </div>
      <div className={styles.body}>
        <p className={styles.meta}>
          {REGION_TYPE_LABEL[product.regionType]}
          {product.countryRegion && ` · ${product.countryRegion}`}
          {` · ${formatTripLength(product.nights, product.days)}`}
        </p>
        <h3 className={styles.name}>{product.name}</h3>
        {product.summary && <p className={styles.summary}>{product.summary}</p>}
        <div className={styles.bottom}>
          <p className={styles.next}>
            {product.nextDepartureDate
              ? `가장 빠른 출발 ${formatShortDate(product.nextDepartureDate)}`
              : '출발일 준비 중'}
          </p>
          {product.minPrice !== null && (
            <p className={styles.price}>
              <strong className="num">{formatPriceOrFree(product.minPrice)}</strong>
              {product.minPrice > 0 && <span>~</span>}
            </p>
          )}
        </div>
      </div>
    </Link>
  )
}

export { ProductCard }
