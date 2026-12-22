// C-04 상품 상세. 명세: docs/api/product.md 「C-04 상품 상세」「C-04 출발일」
import { useEffect, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { getCategories, getProduct, PRODUCT_NOT_FOUND } from '../../api/product.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { CheckIcon, ChevronIcon, CrossIcon } from '../../components/Icons.jsx'
import { Loading } from '../../components/Loading.jsx'
import { NotFound } from '../../components/NotFound.jsx'
import { ProductImage } from '../../components/ProductImage.jsx'
import { RichText } from '../../components/RichText.jsx'
import { addDays } from '../../utils/dates.js'
import { formatPrice, formatPriceOrFree, formatShortDate, formatTripLength } from '../../utils/format.js'
import { REGION_TYPE_LABEL } from '../../utils/labels.js'
import { idParam } from '../../utils/query.js'
import { DepartureCalendar } from './DepartureCalendar.jsx'
import styles from './ProductDetail.module.css'
import { itineraryRange, useBookingSelection } from './useBookingSelection.js'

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

  return <ProductBody product={product} categories={categories} />
}

// 불러온 상품을 그린다. 고른 출발편(useBookingSelection)은 출발일 선택 칸·일정의 날짜·휴대폰 아래 띠가 같이 쓴다.
function ProductBody({ product, categories }) {
  const [searchParams] = useSearchParams()
  const booking = useBookingSelection(product, searchParams)
  // 일정에 날짜를 붙일 첫날·끝날(귀국일)
  const dateRange = itineraryRange(booking.departures, booking.date, booking.selected)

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

      <header className={styles.detailHeading}>
        <p className={styles.code}>상품코드 {product.productCode}</p>
        <h1 className={styles.name}>{product.name}</h1>
      </header>
      <div className={styles.layout}>
        <div className={styles.top}>
          <Gallery product={product} />
          <Summary product={product} />
        </div>
        {/* id: 휴대폰 아래 띠의 「출발일 고르기」가 여기로 옮겨 온다 */}
        <aside id="booking" className={styles.aside} aria-label="출발일 선택">
          <DepartureCalendar
            product={product}
            booking={booking}
            singleRoomOption={product.singleRoomOption}
          />
        </aside>
        <div className={styles.content}>
          <Sections product={product} dateRange={dateRange} />
        </div>
      </div>
      <BookingBar minPrice={product.minPrice} selected={booking.selected} />
    </div>
  )
}

/**
 * 화면 아래 띠: 가격과 출발일 선택 칸으로 옮겨 가는 링크.
 * 넓은 화면(48rem 이상)에서는 출발편을 고른 뒤 인원 선택 칸이 보이지 않을 때만 보인다 — 다음 할 일이 화면 밖에 있기 때문이다.
 * 좁은 화면에서는 출발일 선택 칸이 그림·요약 바로 아래에 있어, 긴 일정을 읽은 뒤 위로 되돌아가지 않게 한다.
 * - 출발편을 고르기 전: 「성인 1인 기준」 최저가(0원이면 「성인 1인 최저가」 무료 — minPriceBasis)와 「출발일 고르기」(→ 출발일 선택 칸 #booking)
 * - 고른 뒤: 그 출발편의 날짜·성인 가격과 「예약 계속하기」(→ 인원 선택 칸 #booking-pax) — 이미 골랐는데
 *   「출발일 고르기」가 뜨면 헷갈린다
 * - 예약할 수 있는 출발일이 없으면(최저가 없음) 옮겨 가도 고를 것이 없으니 그리지 않는다.
 * - 화면 안 링크(#…)라 주소 뒤 값(고른 달·출발편)은 그대로다.
 * - fixed 가 아니라 화면 내용 끝의 sticky: 띠가 제 높이만큼 자리를 차지해 맨 아래에서 바닥글을 가리지 않는다.
 * - 띠 뒤의 단추에 키보드 초점이 가려지지 않게 전역 CSS(index.css)가 스크롤 여백을 둔다.
 */
function BookingBar({ minPrice, selected }) {
  const [paxInView, setPaxInView] = useState(false)
  // 인원 선택 칸이 머리글 아래부터 화면 가운데 사이에 걸치면 보이는 것으로 친다
  useEffect(() => {
    const pax = document.getElementById('booking-pax')
    if (!pax) return
    const observer = new IntersectionObserver(([entry]) => setPaxInView(entry.isIntersecting), { rootMargin: '-80px 0px -50% 0px' })
    observer.observe(pax)
    return () => observer.disconnect()
  }, [selected?.id])

  if (minPrice === null) return null
  // 성인 가격은 언제나 있다(명세 「C-04 출발일」 prices) — 없으면 최저가 쪽으로 돌아간다
  const adult = selected?.prices.find((p) => p.ageType === 'ADULT')
  const chosen = selected && adult ? selected : undefined
  return (
    <div id="mobile-booking-bar" className={`${styles.bookingBar} ${chosen ? styles.chosen : ''} ${paxInView ? styles.paxInView : ''}`}>
      {chosen ? (
        <p className={styles.bookingBarPrice}>
          <span className={`${styles.bookingBarLabel} num`}>
            {formatShortDate(chosen.departureDate)}
            {chosen.startTime && ` ${chosen.startTime}`} 출발 · 성인 1인
          </span>
          <strong className="num">{formatPriceOrFree(adult.price)}</strong>
        </p>
      ) : (
        <p className={styles.bookingBarPrice}>
          <span className={styles.bookingBarLabel}>{minPriceBasis(minPrice)}</span>
          <strong className="num">{formatPriceOrFree(minPrice)}</strong>
          {minPrice > 0 && <span className={styles.from}> 부터</span>}
        </p>
      )}
      <a href={chosen ? '#booking-pax' : '#booking'} className={styles.bookingBarButton}>
        {chosen ? '예약 계속하기' : '출발일 고르기'}
      </a>
    </div>
  )
}

// 출발편을 고르기 전 최저가 앞의 글 — 0원이면 「부터」가 없으니 「최저가」라고 적어, 유료 편이 섞인 상품이 무료로만 읽히지 않게 한다
function minPriceBasis(minPrice) {
  return minPrice === 0 ? '성인 1인 최저가' : '성인 1인 기준'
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

// 사진을 한 장씩 보여 주고 좌우 버튼으로 넘긴다. 마지막 장 다음은 첫 장이다.
function Gallery({ product }) {
  const { images } = product
  const [index, setIndex] = useState(0)
  const image = images[index]
  const move = (step) => setIndex((index + step + images.length) % images.length)
  return (
    <div className={styles.gallery} role="group" aria-label="상품 사진">
      <ProductImage src={image?.fileUrl ?? null} alt={image?.altText ?? product.name} className={styles.photo} />
      {images.length > 1 && (
        <>
          <button type="button" className={styles.previous} aria-label="이전 사진" onClick={() => move(-1)}>
            <ChevronIcon direction="left" size={22} />
          </button>
          <button type="button" className={styles.next} aria-label="다음 사진" onClick={() => move(1)}>
            <ChevronIcon size={22} />
          </button>
          <p className={`${styles.photoCount} num`} aria-live="polite">
            {index + 1} / {images.length}
          </p>
        </>
      )}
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
      {product.summary && <p className={styles.lead}>{product.summary}</p>}
      <p className={styles.price}>
        {product.minPrice !== null ? (
          <>
            {/* 이 숫자가 누구 몇 명 값인지 먼저 — 최저가는 성인 1인 가격이다(docs/api/product.md 「최저가」) */}
            <span className={styles.priceBasis}>{minPriceBasis(product.minPrice)}</span>
            {/* 0원은 목록 카드·달력처럼 「무료」로, 「부터」 없이 — 최저가임은 앞 글(minPriceBasis)이 밝힌다 */}
            <strong className="num">{formatPriceOrFree(product.minPrice)}</strong>
            {product.minPrice > 0 && <span> 부터</span>}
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
// dateRange: 고른 출발일부터 귀국일까지 — 있으면 일정의 일차마다 날짜를 붙인다
function Sections({ product, dateRange }) {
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
      body: <Itinerary days={product.itineraries} dateRange={dateRange} />,
    },
    {
      id: 'included',
      title: '포함·불포함',
      show: Boolean(product.includedHtml || product.excludedHtml),
      body: (
        // 값에 든 것과 따로 낼 것을 상자 둘로 가른다. 불포함도 빨강 없이 회색
        <div className={styles.twoColumns}>
          <div className={styles.includeBox}>
            <h3 className={styles.included}>
              <CheckIcon className={styles.includedIcon} />
              포함
            </h3>
            {product.includedHtml ? <RichText html={product.includedHtml} /> : <p>-</p>}
          </div>
          <div className={styles.includeBox}>
            <h3 className={styles.excluded}>
              <CrossIcon className={styles.excludedIcon} />
              불포함
            </h3>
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

// 일차별 일정. dateRange(고른 출발일·귀국일)가 있으면 「N일차」 옆에 그날 날짜를 붙인다 — 귀국일 뒤 일차에는 붙이지 않는다
function Itinerary({ days, dateRange }) {
  return (
    <ol className={styles.itinerary}>
      {days.map((day) => {
        const meals = [
          ['아침', day.mealBreakfast],
          ['점심', day.mealLunch],
          ['저녁', day.mealDinner],
        ].filter(([, value]) => value)
        const date = dateRange && addDays(dateRange.startDate, day.dayNo - 1)
        return (
          <li key={day.dayNo}>
            <span className={styles.dayNo} aria-hidden="true">
              {day.dayNo}
            </span>
            <p className={styles.dayLabel}>
              {day.dayNo}일차
              {date && date <= dateRange.endDate && (
                <span className={`${styles.dayDate} num`}> · {formatShortDate(date)}</span>
              )}
            </p>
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
