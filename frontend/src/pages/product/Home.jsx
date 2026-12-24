// C-01 메인. 모양: docs/ui/customer.md C-01
import { useEffect, useState } from 'react'
import { Link, useOutletContext } from 'react-router-dom'
import { getFaqs, getNotices } from '../../api/content.js'
import { getMain, getProducts } from '../../api/product.js'
import { ChevronIcon } from '../../components/Icons.jsx'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Loading } from '../../components/Loading.jsx'
import { ProductImage } from '../../components/ProductImage.jsx'
import { addDays, koreaToday } from '../../utils/dates.js'
import { formatDateOfDateTime, formatPriceOrFree, formatShortDate, formatTripLength } from '../../utils/format.js'
import { PRODUCT_TYPE_LABEL } from '../../utils/labels.js'
import { linkWith } from '../../utils/query.js'
import { HomeHero } from './HomeHero.jsx'
import { HOME_CATEGORY_ID } from './homeCategories.js'
import styles from './Home.module.css'

const SECTIONS = [
  { id: HOME_CATEGORY_ID.domestic, description: '가까운 곳에서 보내는 나만의 휴일' },
  { id: HOME_CATEGORY_ID.overseas, description: '항공과 숙소가 있는 자유여행' },
]
const SHELF_LIMIT = 8
const TABS = [['all', '전체'], ['soon', '곧 출발']]
const DESTINATIONS = [[12, 'card-08'], [14, 'card-21'], [24, 'card-02'], [21, 'card-10']]
const allSoon = '/products?soon=1&sort=departure'

// API 응답을 다른 섹션과 독립적으로 갱신한다.
function useSection(load, key) {
  const [state, setState] = useState(null)
  const [retry, setRetry] = useState(0)
  useEffect(() => {
    let active = true
    load(key).then(
      (data) => { if (active) setState({ key, retry, data }) },
      (error) => { if (active) setState({ key, retry, error }) },
    )
    return () => { active = false }
  }, [load, key, retry])
  return { ...(state?.key === key && state.retry === retry ? state : {}), retry: () => setRetry((n) => n + 1) }
}

// 지역별 추천순과 출발일순을 현재 상품 API에서 읽는다.
async function loadShelf(key) {
  const [categoryId, mode, activity] = key.split('/')
  const options = { categoryId: Number(categoryId), size: SHELF_LIMIT }
  if (mode === 'soon') return getProducts({ ...options, soon: true, sort: 'nextDepartureDate,asc' })
  if (activity) return getProducts(options)
  const free = await getProducts({ ...options, productType: 'FREE' })
  if (free.content.length === SHELF_LIMIT) return free
  const packages = await getProducts({ ...options, productType: 'PACKAGE', size: SHELF_LIMIT - free.content.length })
  const unique = [...new Map([...free.content, ...packages.content].map((item) => [item.id, item])).values()]
  return { content: unique }
}

// 공지·FAQ는 메인 조회가 실패해도 볼 수 있게 따로 부른다.
const loadNotices = () => getNotices({ page: 0, size: 5 })
const loadFaqs = () => getFaqs()

// 메인 화면과 공통 레이아웃에서 받은 설정을 표시한다.
function Home() {
  const { categories, categoryError, settings, activityCategory } = useOutletContext()
  const main = useSection(getMain, 'main')
  const notices = useSection(loadNotices, 'notices')
  const faqs = useSection(loadFaqs, 'faqs')
  const collections = main.data?.collections ?? []
  const destinations = DESTINATIONS.map(([id, photo]) => ({
    category: categories?.flatMap(({ children }) => children).find((item) => item.id === id),
    photo,
  })).filter(({ category }) => category)

  return (
    <div className={styles.home}>
      <HomeHero categories={categories} activityCategory={activityCategory} />
      <div className={`${styles.frame} ${styles.content}`}>
        {collections.length > 0 && (
          <nav className={styles.campaigns} aria-label="기획전">
            {collections.map(({ id, name, products }, index) => (
              <Link key={id} to={`/products?collectionId=${id}`} className={styles.campaign} data-tone={index % 2}>
                <div><span>기획전</span><strong>{name}</strong><span>기획전 보기 <ChevronIcon size={14} /></span></div>
                <ProductImage src={products[0]?.thumbnailUrl} alt="" className={styles.campaignImage} />
              </Link>
            ))}
          </nav>
        )}
        {destinations.length > 0 && (
          <section className={styles.shelf} aria-labelledby="home-destinations">
            <div className={styles.sectionHead}><h2 id="home-destinations">추천 여행지</h2></div>
            <ul className={styles.destinations}>
              {destinations.map(({ category, photo }) => (
                <li key={category.id}>
                  <Link to={`/products?categoryId=${category.id}`}>
                    <img src={`/home/a/${photo}.webp`} alt="" loading="lazy" />
                    <span>{category.name}<ChevronIcon size={16} /></span>
                  </Link>
                </li>
              ))}
            </ul>
          </section>
        )}
        {collections.map(({ id, name, products }) => (
          <section key={id} className={`${styles.shelf} ${styles.collection}`} aria-labelledby={`home-collection-${id}`}>
            <div className={styles.sectionHead}>
              <h2 id={`home-collection-${id}`}>{name}</h2>
              <Link to={`/products?collectionId=${id}`} className={styles.more} aria-label={`${name} 전체 보기`}>
                전체 보기 <ChevronIcon size={15} />
              </Link>
            </div>
            <ProductGrid products={products.slice(0, SHELF_LIMIT)} />
          </section>
        ))}
        {categoryError && <ErrorMessage error={categoryError} />}
        {!categories && !categoryError && <Loading text="여행 분류를 불러오는 중입니다…" />}
        {SECTIONS.map((section) => {
          const category = categories?.find((item) => item.id === section.id)
          return category && <HomeShelf key={category.id} category={category} section={section} activityCategory={section.id === HOME_CATEGORY_ID.domestic ? activityCategory : undefined} />
        })}
        <div className={styles.help}>
          <HelpShelf id="home-notices" title="공지사항" href="/notices" state={notices} items={notices.data?.content}
            linkTo={(item) => `/notices/${item.id}`} label={(item) => item.title} trailing={(item) => formatDateOfDateTime(item.createdAt)} />
          <HelpShelf id="home-faq" title="자주 묻는 질문" href="/faq" state={faqs} items={faqs.data}
            linkTo={(item) => linkWith('/faq', new URLSearchParams(), { category: item.category })} label={(item) => item.question} />
        </div>
      </div>
      <aside className={styles.quick} aria-label="빠른 메뉴">
        <Link to={allSoon}><QuickIcon name="calendar" />출발 일정</Link>
        {settings?.kakaoChannelUrl ? (
          <a href={settings.kakaoChannelUrl} target="_blank" rel="noopener noreferrer" className={styles.kakao}>
            <QuickIcon name="chat" />카톡 상담<span className="sr-only">(새 창)</span>
          </a>
        ) : (
          <Link to="/support" className={styles.kakao}><QuickIcon name="chat" />상담 안내</Link>
        )}
        <button type="button" onClick={() => window.scrollTo(0, 0)}><ChevronIcon direction="up" size={20} />맨 위로</button>
      </aside>
    </div>
  )
}

// 메인 상품 섹션의 목록·탭과 빈 상태를 표시한다.
function HomeShelf({ category, section, activityCategory }) {
  const [mode, setMode] = useState('all')
  const showActivities = mode === 'activity' && Boolean(activityCategory)
  const selectedCategory = showActivities ? activityCategory : category
  const listMode = mode === 'soon' ? 'soon' : 'all'
  const state = useSection(loadShelf, `${selectedCategory.id}/${listMode}/${showActivities ? 1 : ''}`)
  const href = linkWith('/products', new URLSearchParams(), { categoryId: selectedCategory.id })

  return (
    <section className={styles.shelf} aria-labelledby={`home-shelf-${category.id}`}>
      <div className={styles.sectionHead}>
        <div><h2 id={`home-shelf-${category.id}`}>{category.name}</h2><p>{section.description}</p></div>
        <Link to={href} className={styles.more}>{selectedCategory.name} 전체 보기 <ChevronIcon size={15} /></Link>
      </div>
      <div className={styles.tabs} aria-label={`${category.name} 보기 조건`}>
        {TABS.map(([value, label]) => <button key={value} type="button" aria-pressed={mode === value} onClick={() => setMode(value)}>{label}</button>)}
        {activityCategory && <button type="button" aria-pressed={showActivities} onClick={() => setMode('activity')}>{activityCategory.name}</button>}
      </div>
      {state.error && <ErrorMessage error={state.error} onRetry={state.retry} />}
      {!state.data && !state.error && <Loading text={`${category.name} 상품을 불러오는 중입니다…`} />}
      {state.data?.content.length === 0 && <p className={styles.empty}>표시할 상품이 없습니다.</p>}
      {state.data?.content.length > 0 && <ProductGrid products={state.data.content} />}
    </section>
  )
}

// 묶음과 지역별 목록에서 같은 카드와 곧 출발 기준을 쓴다.
function ProductGrid({ products }) {
  const today = koreaToday()
  const lastDay = addDays(today, 30)
  return (
    <ul className={styles.grid}>
      {products.map((product) => (
        <li key={product.id}>
          <HomeCard product={product} activity={product.productType === 'ACTIVITY'}
            soon={Boolean(product.nextDepartureDate && product.nextDepartureDate >= today && product.nextDepartureDate <= lastDay)} />
        </li>
      ))}
    </ul>
  )
}

// 메인의 사진형 상품 카드. 상세 주소와 금액 표기는 기존 상품 화면과 같다.
function HomeCard({ product, soon, activity }) {
  const type = PRODUCT_TYPE_LABEL[product.productType]
  return (
    <Link to={`/products/${product.id}`} className={styles.card}>
      <div className={styles.cardPhoto}>
        <ProductImage src={product.thumbnailUrl} alt={product.name} className={styles.cardImage} />
        <div className={styles.badges}>
          {!activity && soon && <span className={styles.soon}>곧 출발</span>}
        </div>
      </div>
      <div className={styles.cardCopy}>
        <p className={styles.cardMeta}>{[product.countryRegion, type, formatTripLength(product.nights, product.days)].filter(Boolean).join(' · ')}</p>
        <h3>{product.name}</h3>
        <div className={styles.cardBottom}>
          <span>{product.nextDepartureDate ? `${formatShortDate(product.nextDepartureDate)} ${activity ? '가능' : '출발'}` : '출발일 준비 중'}</span>
          {product.minPrice != null && <strong className="num">{formatPriceOrFree(product.minPrice)}{product.minPrice > 0 && <small>부터</small>}</strong>}
        </div>
      </div>
    </Link>
  )
}

// 공지·FAQ는 현재 게시판의 공개 데이터와 링크를 재사용한다.
function HelpShelf({ id, title, href, state, items, linkTo, label, trailing }) {
  return (
    <section aria-labelledby={id}>
      <div className={styles.sectionHead}><h2 id={id}>{title}</h2><Link className={styles.more} to={href} aria-label={`${title} 더 보기`}>더 보기 <ChevronIcon size={15} /></Link></div>
      {state.error && <ErrorMessage error={state.error} onRetry={state.retry} />}
      {!items && !state.error && <Loading />}
      {items?.length === 0 && <p className={styles.empty}>등록된 글이 없습니다.</p>}
      {items?.length > 0 && <ul className={styles.helpList}>
        {items.slice(0, 5).map((item) => <li key={item.id}><Link to={linkTo(item)}><span>{label(item)}</span>{trailing ? <small>{trailing(item)}</small> : <ChevronIcon size={15} />}</Link></li>)}
      </ul>}
    </section>
  )
}

// 기존 아이콘 묶음에 없는 빠른 메뉴용 달력·말풍선.
function QuickIcon({ name }) {
  return <svg viewBox="0 0 24 24" width="19" height="19" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    {name === 'calendar' ? <><rect x="3" y="5" width="18" height="16" rx="2" /><path d="M8 3v4m8-4v4M3 10h18M8 14h2m4 0h2m-8 4h2" /></> : <path d="M12 4c5 0 9 3 9 7s-4 7-9 7l-2-.2-4 2 1-3.4C4.5 15 3 13 3 11c0-4 4-7 9-7Z" />}
  </svg>
}

export { Home }
