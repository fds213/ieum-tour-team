// C-01 첫 화면과 여행 검색.
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { usesProductMock } from '../../api/product.js'
import { CustomerDialog } from '../../components/CustomerDialog.jsx'
import { ChevronIcon, SearchIcon } from '../../components/Icons.jsx'
import { addDays, addMonths, dayOfWeek, daysInMonth, koreaToday } from '../../utils/dates.js'
import { formatMonth, formatShortDate } from '../../utils/format.js'
import { linkWith } from '../../utils/query.js'
import { HOME_CATEGORY_ID } from './homeCategories.js'
import styles from './Home.module.css'

const POPULAR = {
  all: ['제주', '오사카', '부산', '다낭'],
  [HOME_CATEGORY_ID.domestic]: ['제주', '부산', '서울', '강릉'],
  [HOME_CATEGORY_ID.overseas]: ['후쿠오카', '오사카', '타이베이', '다낭'],
  [HOME_CATEGORY_ID.activity]: ['화성', '제주', '서울', '강원도'],
}
const PARTY = [['adult', '성인'], ['child', '아동'], ['infant', '유아']]
const SEATS = [['', '전체 좌석'], ['economy', '일반석'], ['premium', '프리미엄 일반석'], ['business', '비즈니스석']]
const DEPART_FROM = ['서울·수도권', '부산', '제주', '현지 집결']

// 메인의 여행 사진과 검색 조건을 표시한다.
function HomeHero({ categories, activityCategory }) {
  const navigate = useNavigate()
  const mock = usesProductMock()
  const [categoryId, setCategoryId] = useState(null)
  const [trip, setTrip] = useState('')
  const [from, setFrom] = useState('')
  const [destination, setDestination] = useState('')
  const [departure, setDeparture] = useState('')
  const [arrival, setArrival] = useState('')
  const [party, setParty] = useState({ adult: 1, child: 0, infant: 0, seat: '' })
  const [picker, setPicker] = useState(null)
  const [anchor, setAnchor] = useState(null)
  const activity = activityCategory?.id === categoryId
  const roots = categories?.filter(({ id }) => id !== activityCategory?.id) ?? []
  const domestic = roots.find(({ id }) => id === HOME_CATEGORY_ID.domestic)
  const selected = activity ? activityCategory : roots.find(({ id }) => id === categoryId)
  const regions = selected?.children.filter(({ id }) => id !== activityCategory?.id) ?? []
  const popular = POPULAR[categoryId ?? 'all'] ?? []
  const canSearch = Boolean(categories) && (categoryId === null || Boolean(selected))
  const count = party.adult + party.child + party.infant
  const hasCabin = !activity && from !== '현지 집결'

  // 지금 API가 해석할 수 있는 조건만 주소에 넣는다.
  function submit(event) {
    event.preventDefault()
    if (!canSearch) return
    const category = regions.find((item) => item.name === destination.trim())
    navigate(linkWith('/products', new URLSearchParams(), {
      categoryId: category?.id ?? categoryId,
      q: category ? undefined : destination.trim(),
      month: departure.slice(0, 7),
      ...(mock ? {
        trip: activity ? undefined : trip,
        origin: from,
        departure,
        arrival: activity || trip === 'oneway' ? undefined : arrival,
        pax: count > 1 ? count : undefined,
        seat: hasCabin ? party.seat : '',
      } : {}),
    }))
  }

  // 여행 종류를 바꾸면 이전 종류의 도착지 조건을 지운다.
  function changeGroup(value) {
    setCategoryId(value)
    setDestination('')
    if (value === activityCategory?.id) { setTrip(''); setFrom(''); setArrival('') }
  }

  // 모달을 열기 전 눌렀던 입력으로 초점을 돌려준다.
  function closePicker() {
    setPicker(null)
    requestAnimationFrame(() => anchor?.focus({ preventScroll: true }))
  }

  return (
    <div className={styles.frame}>
      <section className={styles.hero} aria-labelledby="home-title">
        <img src="/home/a/jeju-hero.webp" alt="" fetchPriority="high" />
        <div className={styles.heroContent}>
          <h1 id="home-title">가고 싶은 때,<br />내 방식대로.</h1>
          <p>가벼운 주말부터 길게 머무는 여행까지.<br />내 일정에 맞는 자유여행을 찾아보세요.</p>
        </div>
        <span className={styles.location}>제주 성산</span>
      </section>
      <form id="travel-search" aria-label="여행 상품 검색" className={styles.searchForm} onSubmit={submit}>
        <div className={styles.searchBar}>
          <div className={styles.categoryTabs} aria-label="여행 종류">
            <button type="button" aria-pressed={categoryId === null} onClick={() => changeGroup(null)}>전체</button>
            {roots.map(({ id, name }) => <button key={id} type="button"
              aria-pressed={categoryId === id || (id === HOME_CATEGORY_ID.domestic && activity)} onClick={() => changeGroup(id)}>{name}</button>)}
          </div>
          {activityCategory && (selected?.id === HOME_CATEGORY_ID.domestic || activity) && <div className={styles.trip} aria-label="국내여행 분류">
            {domestic && <button type="button"
              aria-pressed={!activity} onClick={() => changeGroup(HOME_CATEGORY_ID.domestic)}>{domestic.name} 전체</button>}
            <button type="button" aria-pressed={activity} onClick={() => changeGroup(activityCategory.id)}>{activityCategory.name}</button>
          </div>}
          {mock && !activity && <div className={styles.trip} aria-label="왕복 또는 편도">
            <button type="button" aria-pressed={trip === 'round'} onClick={() => setTrip('round')}>왕복</button>
            <button type="button" aria-pressed={trip === 'oneway'} onClick={() => { setTrip('oneway'); setArrival('') }}>편도</button>
          </div>}
        </div>
        <div className={`${styles.fields} ${mock ? '' : styles.liveFields}`}>
          {mock && <label className={styles.field}><span>출발지</span><select value={from} onChange={(event) => setFrom(event.target.value)}>
            <option value="">어디서든</option>{(activity ? ['현지 집결'] : DEPART_FROM).map((place) => <option key={place}>{place}</option>)}
          </select></label>}
          <label className={styles.field}><span>도착지</span><input type="search" list="home-destinations" placeholder="어디든지" value={destination} onChange={(event) => setDestination(event.target.value)} />
            <datalist id="home-destinations">{[...new Set([...regions.map((region) => region.name), ...popular])].map((name) => <option key={name} value={name} />)}</datalist>
          </label>
          <button type="button" className={styles.field} aria-haspopup="dialog" onClick={(event) => { setAnchor(event.currentTarget); setPicker('departure') }}>
            <span>{!mock ? '출발월' : activity ? '체험 날짜' : '가는 편'}</span><strong>{departure ? (mock ? formatShortDate(departure) : formatMonth(departure.slice(0, 7))) : '날짜 선택'}</strong>
          </button>
          {mock && <>
            <button type="button" className={styles.field} disabled={activity || trip === 'oneway'} aria-haspopup="dialog" onClick={(event) => { setAnchor(event.currentTarget); setPicker('arrival') }}>
              <span>오는 편</span><strong>{activity || trip === 'oneway' ? '선택 없음' : arrival ? formatShortDate(arrival) : '날짜 선택'}</strong>
            </button>
            <button type="button" className={styles.field} aria-haspopup="dialog" onClick={(event) => { setAnchor(event.currentTarget); setPicker('party') }}>
              <span>{hasCabin ? '여행자·좌석' : '여행자'}</span><strong>여행자 {count}명{hasCabin && ` · ${SEATS.find(([key]) => key === party.seat)?.[1]}`}</strong>
            </button>
          </>}
          <button type="submit" className={styles.primary} disabled={!canSearch}><SearchIcon size={17} />여행 검색</button>
        </div>
        {popular.length > 0 && <div className={styles.popular}><span>추천 여행지</span>{popular.map((name) => <button type="button" key={name} aria-pressed={destination === name} onClick={() => setDestination(name)}>{name}</button>)}</div>}
      </form>
      {(picker === 'departure' || picker === 'arrival') && <DatePicker key={picker} monthOnly={!mock}
        title={picker === 'arrival' ? '오는 편 날짜 선택' : !mock ? '출발월 선택' : activity ? '체험 날짜 선택' : '가는 편 날짜 선택'}
        minimum={picker === 'arrival' && departure ? departure : koreaToday()}
        value={picker === 'arrival' ? arrival : departure} onDismiss={closePicker} onSelect={(date) => {
          if (picker === 'arrival') setArrival(date)
          else { setDeparture(date); if (arrival && date > arrival) setArrival('') }
          closePicker()
        }} />}
      {picker === 'party' && <PartyPicker initial={party} hasCabin={hasCabin} onDismiss={closePicker} onApply={(value) => { setParty(value); closePicker() }} />}
    </div>
  )
}

// 달력은 날짜를 표시하고 일반 모드에서는 선택한 달을 목록 조건에 연결한다.
function DatePicker({ title, minimum, monthOnly, value, onDismiss, onSelect }) {
  const [month, setMonth] = useState((value || minimum).slice(0, 7))
  const minimumMonth = minimum.slice(0, 7)
  const first = `${month}-01`
  const lastMonth = addMonths(koreaToday().slice(0, 7), 5)
  return (
    <CustomerDialog title={title} onDismiss={onDismiss}>
      <div className={styles.monthNav}>
        <button type="button" aria-label="이전 달" disabled={month <= minimumMonth} onClick={() => setMonth(addMonths(month, -1))}><ChevronIcon direction="left" /></button>
        <strong aria-live="polite">{formatMonth(month)}</strong>
        <button type="button" aria-label="다음 달" disabled={month >= lastMonth} onClick={() => setMonth(addMonths(month, 1))}><ChevronIcon /></button>
      </div>
      <div className={styles.days}>
        {[...'일월화수목금토'].map((day) => <span key={day}>{day}</span>)}
        {Array.from({ length: dayOfWeek(first) }, (_, i) => <span key={`pad-${i}`} aria-hidden="true" />)}
        {Array.from({ length: daysInMonth(month) }, (_, i) => {
          const date = addDays(first, i)
          return <button key={date} type="button" aria-label={date} aria-pressed={!monthOnly && date === value} disabled={monthOnly || date < minimum} onClick={() => onSelect(date)}>{i + 1}</button>
        })}
      </div>
      <div className={styles.actions}>
        <button type="button" onClick={() => onSelect('')}>날짜 미정</button>
        {monthOnly && <button type="button" className={styles.primary} onClick={() => onSelect(first)}>이 달 선택</button>}
      </div>
    </CustomerDialog>
  )
}

// 변경했던 인원과 항공 좌석을 적용하기 전까지 모달 안에 둔다.
function PartyPicker({ initial, hasCabin, onDismiss, onApply }) {
  const [value, setValue] = useState(initial)
  const total = value.adult + value.child + value.infant
  function step(key, delta) { setValue((previous) => ({ ...previous, [key]: previous[key] + delta })) }
  return (
    <CustomerDialog title="여행자와 좌석" onDismiss={onDismiss}>
      {PARTY.map(([key, label]) => <div className={styles.partyRow} key={key}>
        <strong>{label}</strong><div>
          <button type="button" aria-label={`${label} 한 명 빼기`} disabled={value[key] <= (key === 'adult' ? Math.max(1, value.infant) : 0)} onClick={() => step(key, -1)}>−</button>
          <output>{value[key]}</output>
          <button type="button" aria-label={`${label} 한 명 더하기`} disabled={total >= 9 || (key === 'infant' && value.infant >= value.adult)} onClick={() => step(key, 1)}>+</button>
        </div>
      </div>)}
      {hasCabin && <label className={styles.partyRow}>항공 좌석 등급<select value={value.seat} onChange={(event) => setValue({ ...value, seat: event.target.value })}>
        {SEATS.map(([seat, label]) => <option value={seat} key={seat}>{label}</option>)}
      </select></label>}
      <div className={styles.actions}><button type="button" className={styles.primary} onClick={() => onApply(value)}>적용</button></div>
    </CustomerDialog>
  )
}

export { HomeHero }
