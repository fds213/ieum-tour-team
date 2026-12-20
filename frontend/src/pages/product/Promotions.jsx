// C-50 기획전·이벤트 전용 탐색. 공개 상품 묶음은 기존 C-02 목록으로 연결한다.
import { useEffect, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { getCollections, getMain } from '../../api/product.js'
import { ChevronIcon } from '../../components/Icons.jsx'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Loading } from '../../components/Loading.jsx'
import { ProductImage } from '../../components/ProductImage.jsx'
import { eventExamples, exhibitionExamples } from '../../mocks/promotions.js'
import { koreaToday } from '../../utils/dates.js'
import { formatDate, formatShortDate } from '../../utils/format.js'
import { usePageTitle } from '../../utils/pageTitle.js'
import styles from './Promotions.module.css'

const MOCK_MODE = import.meta.env.MODE === 'mock'
const STATUSES = [
  ['active', '진행 중'],
  ['upcoming', '예정'],
  ['ended', '종료'],
]
const BADGES = { active: '진행 중', upcoming: '오픈 예정', ended: '종료' }

// 공개 묶음 이름과 메인 응답의 첫 상품 사진을 합친다.
function useExhibitions(today) {
  const [state, setState] = useState(null)
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    let current = true
    Promise.all([getCollections(), getMain().catch(() => null)]).then(
      ([collections, main]) => {
        if (current) setState({ collections, main })
      },
      (error) => { if (current) setState({ error }) },
    )
    return () => { current = false }
  }, [attempt])

  const products = new Map(state?.main?.collections.map(({ id, products }) => [id, products[0]]))
  const examples = MOCK_MODE ? exhibitionExamples(today) : null
  const items = state?.collections?.map(({ id, name }) => ({
    id, title: name, image: products.get(id)?.thumbnailUrl,
    description: products.get(id)?.summary,
    to: '/products?collectionId=' + id,
    ...examples?.get(id),
  })) ?? []
  return { items, loading: state === null, error: state?.error, retry: () => {
    setState(null)
    setAttempt((value) => value + 1)
  } }
}

// 한국 날짜로 시작일과 종료일을 포함해 상태를 정한다.
function eventStatus(item, today) {
  if (today < item.start) return 'upcoming'
  if (today > item.end) return 'ended'
  return 'active'
}

// 운영 이벤트 연동 전에는 모의 모드에서만 일정과 상세가 표시된다.
function publicEvents(today) {
  return MOCK_MODE ? eventExamples(today).map((item) => ({
    ...item, status: eventStatus(item, today), to: '/promotions/events/' + item.id,
  })) : []
}

// 탭과 상태는 주소로 관리해 새로고침과 뒤로 가기에서도 복원한다.
export function Promotions() {
  usePageTitle('기획전·이벤트')
  const [params] = useSearchParams()
  const eventsSelected = params.get('tab') === 'events'
  const status = STATUSES.find(([id]) => id === params.get('status'))?.[0] ?? 'active'
  const today = koreaToday()
  const exhibitions = useExhibitions(today)
  const events = publicEvents(today)
  const featured = [...exhibitions.items, ...events.filter((event) => event.status === 'active')].slice(0, 3)
  const items = eventsSelected ? events.filter((event) => event.status === status) : exhibitions.items

  return (
    <div className={styles.page}>
      <h1>기획전·이벤트</h1>
      {featured.length > 0 && <FeatureCarousel items={featured} />}
      <nav className={styles.tabs} aria-label="기획전과 이벤트">
        <Link to="?tab=exhibitions" aria-current={!eventsSelected ? 'page' : undefined}>추천 상품·기획전</Link>
        <Link to="?tab=events" aria-current={eventsSelected ? 'page' : undefined}>이벤트</Link>
      </nav>
      {eventsSelected && (
        <nav className={styles.statusTabs} aria-label="이벤트 상태">
          {STATUSES.map(([id, label]) => (
            <Link key={id} to={'?tab=events&status=' + id} aria-current={status === id ? 'page' : undefined}>{label}</Link>
          ))}
        </nav>
      )}
      {MOCK_MODE && <p className={styles.preview}>체험용 예시입니다. 실제 혜택이나 참여 신청은 제공되지 않습니다.</p>}
      {!eventsSelected && exhibitions.loading ? <Loading /> :
        !eventsSelected && exhibitions.error ? <ErrorMessage error={exhibitions.error} onRetry={exhibitions.retry} /> :
          items.length ? <ul className={styles.grid}>
            {items.map((item) => <li key={item.id}><PromotionCard item={item} today={today} /></li>)}
          </ul> : <EmptyPromotions events={eventsSelected} status={status} />}
    </div>
  )
}

// 최대 세 장의 대표 배너는 이전·다음 버튼으로 전환한다.
function FeatureCarousel({ items }) {
  const [selected, setSelected] = useState(0)
  const index = selected % items.length
  const item = items[index]
  const step = (delta) => setSelected((value) => (value + delta + items.length) % items.length)
  return (
    <section className={styles.feature} aria-label="대표 배너">
      <Link to={item.to} className={styles.featureLink}>
        <div className={styles.featureCopy} aria-live="polite">
          <span>{item.status ? '이벤트' : '추천 상품·기획전'}</span>
          <h2>{item.title}</h2>
          {item.description && <p>{item.description}</p>}
          <strong>자세히 보기 <ChevronIcon size={15} /></strong>
        </div>
        <ProductImage src={item.image} alt="" className={styles.featureImage} />
      </Link>
      {items.length > 1 && <div className={styles.carouselControls}>
        <button type="button" onClick={() => step(-1)} aria-label="이전 배너"><ChevronIcon direction="left" size={18} /></button>
        <span aria-live="polite" aria-label="현재 배너">{index + 1} / {items.length}</span>
        <button type="button" onClick={() => step(1)} aria-label="다음 배너"><ChevronIcon size={18} /></button>
      </div>}
    </section>
  )
}

// 이벤트에는 참여 기간을, 기획전에는 확인된 운영 기간과 혜택만 표시한다.
function PromotionCard({ item, today }) {
  const { status } = item
  return (
    <Link to={item.to} className={styles.card} data-status={status}>
      <div className={styles.media}>
        <ProductImage src={item.image} alt="" className={styles.image} />
        {status && <span className={styles.badge}>{BADGES[status]}</span>}
        {status === 'ended' && <span className={styles.endedOverlay}>종료된 이벤트</span>}
      </div>
      <div className={styles.cardCopy}>
        <h2>{item.title}</h2>
        {item.description && <p>{item.description}</p>}
        {item.benefit && <strong className={styles.benefit}>{item.benefit}</strong>}
        {item.start && <p className={styles.period}>{status ? '참여 기간' : '운영 기간'} {formatDate(item.start)} ~ {formatDate(item.end)}</p>}
        {status === 'active' && <strong className={styles.benefit}>{countdown(item.end, today)}</strong>}
        {status === 'upcoming' && <strong className={styles.upcoming}>{formatShortDate(item.start)} 오픈</strong>}
      </div>
    </Link>
  )
}

// 날짜 문자열의 UTC 자정 차이로 한국 달력상의 남은 날짜를 구한다.
function countdown(end, today) {
  const days = (Date.parse(end) - Date.parse(today)) / 86_400_000
  return days === 0 ? '오늘 마감' : 'D-' + days
}

// 현재 탭과 이벤트 상태에 맞는 빈 목록 안내를 보인다.
function EmptyPromotions({ events, status }) {
  const prefix = status === 'active' ? '진행 중인' : status === 'upcoming' ? '예정된' : '종료된'
  return (
    <div className={styles.empty}>
      <svg viewBox="0 0 24 24" width="32" height="32" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden="true">
        <path d="M4 6h16v14H4zM4 10h16M8 4v4m8-4v4m-7 6h6m-6 3h4" />
      </svg>
      <p>{events ? `현재 ${prefix} 이벤트가 없습니다.` : '현재 준비 중인 기획전이 없습니다.'}</p>
    </div>
  )
}

// 공개 이벤트 데이터가 없는 동안 모의 이벤트 카드의 상세 경로만 제공한다.
export function PromotionEventDetail() {
  const { eventId } = useParams()
  const today = koreaToday()
  const event = publicEvents(today).find(({ id }) => id === eventId)
  usePageTitle(event?.title ?? '이벤트')
  return (
    <div className={styles.page}>
      <Link className={styles.back} to={'/promotions?tab=events' + (event ? '&status=' + event.status : '')}>
        <ChevronIcon direction="left" size={15} /> 이벤트 목록
      </Link>
      {event ? <article className={styles.eventDetail}>
        <h1>{event.title}</h1>
        <p className={styles.preview}>체험용 예시 이벤트입니다.</p>
        <ProductImage src={event.image} alt="" className={styles.featureImage} />
        <p><strong>{BADGES[event.status]}</strong> · 참여 기간 {formatDate(event.start)} ~ {formatDate(event.end)}</p>
        {event.status === 'ended' && <p>이벤트가 종료되었습니다.</p>}
      </article> : <h1>이벤트를 찾을 수 없습니다.</h1>}
    </div>
  )
}
