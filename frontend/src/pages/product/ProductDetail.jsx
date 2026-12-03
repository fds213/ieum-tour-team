// C-04 상품 상세. 명세: docs/api/product.md 「C-04 상품 상세」「C-04 출발일」
import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { getCategories, getProduct, PRODUCT_NOT_FOUND } from '../../api/product.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Loading } from '../../components/Loading.jsx'
import { NotFound } from '../../components/NotFound.jsx'
import { ProductImage } from '../../components/ProductImage.jsx'
import { RichText } from '../../components/RichText.jsx'
import { formatPrice, formatTripLength } from '../../utils/format.js'
import { REGION_TYPE_LABEL } from '../../utils/labels.js'
import { idParam } from '../../utils/query.js'
import { DepartureCalendar } from './DepartureCalendar.jsx'
import styles from './ProductDetail.module.css'

// 상품 상세 화면. 주소의 상품 번호가 바뀌면(다른 상품으로 가면) key 로 화면을 새로 그려 이전 상품이 남지 않게 한다.
function ProductDetail() {
  const { id } = useParams()
  const productId = idParam(id)
  if (productId === undefined) return <ProductNotFound />
  return <ProductView key={productId} id={productId} />
}

// 상품 하나를 불러와 그린다
function ProductView({ id }) {
  const [product, setProduct] = useState(null)
  const [error, setError] = useState(null)
  const [categories, setCategories] = useState([])
  const [retry, setRetry] = useState(0)

  useEffect(() => {
    let ignore = false
    getProduct(id)
      .then((data) => {
        if (ignore) return
        setProduct(data)
        setError(null)
      })
      .catch((e) => {
        if (!ignore) setError(e)
      })
    return () => {
      ignore = true
    }
  }, [id, retry])

  // 위치 표시(홈 › 국내여행 › 제주)에 쓴다. 불러오지 못하면 위치만 줄인다.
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

  // 화면 제목(브라우저 탭)
  useEffect(() => {
    if (product) document.title = `${product.name} | 이음여행`
    return () => {
      document.title = '이음여행'
    }
  }, [product])

  if (error?.code === PRODUCT_NOT_FOUND) return <ProductNotFound />
  if (error) {
    return (
      <ErrorMessage
        error={error}
        onRetry={() => {
          setError(null)
          setRetry((n) => n + 1)
        }}
      />
    )
  }
  if (!product) return <Loading />

  return (
    <div className={styles.container}>
      <nav aria-label="위치" className={styles.breadcrumb}>
        <ol>
          <li>
            <Link to="/">홈</Link>
          </li>
          {categoryPath(categories, product.categoryId).map((category) => (
            <li key={category.id}>
              <span aria-hidden="true">›</span>
              <Link to={`/products?categoryId=${category.id}`}>{category.name}</Link>
            </li>
          ))}
        </ol>
      </nav>

      <div className={styles.layout}>
        <div className={styles.top}>
          <Gallery product={product} />
          <Summary product={product} />
        </div>
        <aside className={styles.aside} aria-label="출발일 선택">
          <DepartureCalendar product={product} />
        </aside>
        <div className={styles.content}>
          <Sections product={product} />
        </div>
      </div>
    </div>
  )
}

// 없거나 보이지 않는 상품(판매중지·숨김) — API 의 404 PRODUCT_NOT_FOUND
function ProductNotFound() {
  return (
    <NotFound
      title="판매가 끝났거나 없는 상품입니다"
      text="다른 여행 상품을 둘러보세요."
      linkTo="/products"
      linkText="여행 상품 보기"
    />
  )
}

/** 카테고리 나무에서 상품의 카테고리까지의 경로 [상위, 하위] */
function categoryPath(categories, categoryId) {
  for (const top of categories) {
    if (top.id === categoryId) return [top]
    const child = top.children.find((c) => c.id === categoryId)
    if (child) return [top, child]
  }
  return []
}

// 그림: 큰 그림 하나 + (넓은 화면에서) 작은 그림 둘
function Gallery({ product }) {
  const [main, ...rest] = product.images
  const thumbs = rest.slice(0, 2)
  return (
    // --thumbs: 작은 그림 수만큼 줄을 나눈다(큰 그림은 그 줄을 모두 차지한다)
    <div
      className={`${styles.gallery} ${thumbs.length > 0 ? styles.galleryWithThumbs : ''}`}
      style={{ '--thumbs': thumbs.length }}
    >
      <ProductImage src={main?.fileUrl ?? null} alt={main?.altText ?? product.name} className={styles.mainImage} />
      {thumbs.map((image) => (
        <ProductImage
          key={image.fileUrl}
          src={image.fileUrl}
          alt={image.altText ?? product.name}
          className={styles.thumb}
        />
      ))}
    </div>
  )
}

// 상품 이름·가격·요약 정보
function Summary({ product }) {
  const facts = [
    ['여행 기간', formatTripLength(product.nights, product.days)],
    ['지역', [REGION_TYPE_LABEL[product.regionType], product.countryRegion].filter(Boolean).join(' · ')],
    [
      '예약금',
      product.depositType === 'RATE'
        ? `총액의 ${product.depositRate}%`
        : `1인 ${formatPrice(product.depositAmount ?? 0)}`,
    ],
    ['잔금', `출발 ${product.balanceDueDays}일 전까지`],
  ]
  return (
    <div className={styles.summary}>
      <p className={styles.code}>상품코드 {product.productCode}</p>
      <h1 className={styles.name}>{product.name}</h1>
      {product.summary && <p className={styles.lead}>{product.summary}</p>}
      <p className={styles.price}>
        {product.minPrice !== null ? (
          <>
            <span>성인 1인 </span>
            <strong className="num">{formatPrice(product.minPrice)}</strong>
            <span>부터</span>
          </>
        ) : (
          <span>출발일 준비 중</span>
        )}
      </p>
      <dl className={styles.facts}>
        {facts.map(([label, value]) => (
          <div key={label}>
            <dt>{label}</dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
    </div>
  )
}

// 내용 탭: 상품정보 / 일정 / 포함·불포함 / 유의사항 / 취소규정. 내용이 없는 탭은 넣지 않는다. (후기는 P2)
function Sections({ product }) {
  const sections = [
    {
      id: 'info',
      title: '상품정보',
      show: Boolean(product.highlightsHtml || product.detailHtml),
      body: (
        <>
          {product.highlightsHtml && (
            <div className={styles.highlights}>
              <h3>이 여행의 핵심</h3>
              <RichText html={product.highlightsHtml} />
            </div>
          )}
          {product.detailHtml && <RichText html={product.detailHtml} />}
        </>
      ),
    },
    {
      id: 'itinerary',
      title: '일정',
      show: product.itineraries.length > 0,
      body: <Itinerary days={product.itineraries} />,
    },
    {
      id: 'included',
      title: '포함·불포함',
      show: Boolean(product.includedHtml || product.excludedHtml),
      body: (
        <div className={styles.twoColumns}>
          <div>
            <h3 className={styles.included}>포함</h3>
            {product.includedHtml ? <RichText html={product.includedHtml} /> : <p>-</p>}
          </div>
          <div>
            <h3 className={styles.excluded}>불포함</h3>
            {product.excludedHtml ? <RichText html={product.excludedHtml} /> : <p>-</p>}
          </div>
        </div>
      ),
    },
    {
      id: 'notice',
      title: '유의사항',
      show: Boolean(product.noticeHtml),
      body: <RichText html={product.noticeHtml} />,
    },
    {
      id: 'cancel',
      title: '취소규정',
      show: Boolean(product.cancelPolicyHtml),
      body: <RichText html={product.cancelPolicyHtml} />,
    },
  ].filter((section) => section.show)

  return (
    <>
      <nav aria-label="상품 내용" className={styles.tabs}>
        <ul>
          {sections.map((section) => (
            <li key={section.id}>
              <a href={`#${section.id}`}>{section.title}</a>
            </li>
          ))}
        </ul>
      </nav>
      {sections.map((section) => (
        <section key={section.id} id={section.id} className={styles.section}>
          <h2>{section.title}</h2>
          {section.body}
        </section>
      ))}
    </>
  )
}

// 일차별 일정
function Itinerary({ days }) {
  return (
    <ol className={styles.itinerary}>
      {days.map((day) => {
        const meals = [
          ['아침', day.mealBreakfast],
          ['점심', day.mealLunch],
          ['저녁', day.mealDinner],
        ].filter(([, value]) => value)
        return (
          <li key={day.dayNo}>
            <span className={styles.dayNo} aria-hidden="true">
              {day.dayNo}
            </span>
            <p className={styles.dayLabel}>{day.dayNo}일차</p>
            <h3>{day.title}</h3>
            {day.contentHtml && (
              <div className={styles.dayContent}>
                <RichText html={day.contentHtml} />
              </div>
            )}
            {(day.hotel || meals.length > 0) && (
              <dl className={styles.dayFacts}>
                {day.hotel && (
                  <div>
                    <dt>숙소</dt>
                    <dd>{day.hotel}</dd>
                  </div>
                )}
                {meals.map(([label, value]) => (
                  <div key={label}>
                    <dt>{label}</dt>
                    <dd>{value}</dd>
                  </div>
                ))}
              </dl>
            )}
          </li>
        )
      })}
    </ol>
  )
}

export { ProductDetail }
