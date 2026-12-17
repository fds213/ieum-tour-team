// C-01 첫 화면과 여행 검색.
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { usesProductMock } from '../../api/product.js'
import { CustomerDialog } from '../../components/CustomerDialog.jsx'
import { ChevronIcon, SearchIcon } from '../../components/Icons.jsx'
import { addDays, addMonths, dayOfWeek, daysInMonth, koreaToday } from '../../utils/dates.js'
import { formatMonth, formatShortDate } from '../../utils/format.js'
import { linkWith } from '../../utils/query.js'
import { HeroScene } from './HeroScene.jsx'
import { HOME_CATEGORY_ID } from './homeCategories.js'
import styles from './Home.module.css'

const PARTY = [['adult', '성인'], ['child', '아동'], ['infant', '유아']]
const SEATS = [['', '전체 좌석'], ['economy', '일반석'], ['premium', '프리미엄 일반석'], ['business', '비즈니스석']]
const DEPART_FROM = ['서울·수도권', '인천공항', '김포공항', '김해공항', '부산', '제주', '현지 집결'].map((name) => ({ name }))

// 메인의 여행 사진과 검색 조건을 표시한다.
function HomeHero({ categories, activityCategory }) {
  const navigate = useNavigate()
  const mock = usesProductMock()
  const [categoryId, setCategoryId] = useState(null)
  const [trip, setTrip] = useState('round')
  const [from, setFrom] = useState(null)
  const [destination, setDestination] = useState(null)
  const [departure, setDeparture] = useState('')
  const [arrival, setArrival] = useState('')
  const [party, setParty] = useState({ adult: 1, child: 0, infant: 0, seat: '' })
  const [picker, setPicker] = useState(null)
  const [anchor, setAnchor] = useState(null)
  const activity = Boolean(activityCategory && activityCategory.id === categoryId)
  const roots = categories?.filter(({ id }) => id !== activityCategory?.id) ?? []
  const domestic = roots.find(({ id }) => id === HOME_CATEGORY_ID.domestic)
  const selected = activity ? activityCategory : roots.find(({ id }) => id === categoryId)
  const regions = categoryId === null ? roots.flatMap(({ children }) => children) : selected?.children ?? []
  const destinations = regions.filter(({ id }) => id !== activityCategory?.id)
  const canSearch = categoryId === null || Boolean(selected)
  const count = party.adult + party.child + party.infant
  const hasCabin = !activity && from?.name !== '현지 집결'

  // 지금 API가 해석할 수 있는 조건만 주소에 넣는다.
  function submit(event) {
    event.preventDefault()
    if (!canSearch) return
    // 장소를 맞바꾼 뒤에도 현재 여행 종류에 속하는 목록 선택만 지역 번호로 보낸다.
    const category = destinations.find(({ id }) => id === destination?.id)
    navigate(linkWith('/products', new URLSearchParams(), {
      categoryId: category?.id ?? categoryId,
      q: category ? undefined : destination?.name,
      date: departure,
      returnDate: !activity && trip === 'round' ? arrival : undefined,
      ...(mock ? {
        trip: activity ? undefined : trip,
        origin: from?.name,
        pax: count > 1 ? count : undefined,
        seat: hasCabin ? party.seat : '',
      } : {}),
    }))
  }

  // 여행 종류를 바꾸면 이전 종류의 도착지 조건을 지운다.
  function changeGroup(value) {
    setCategoryId(value)
    setDestination(null)
    if (value === activityCategory?.id) { setFrom(null); setArrival('') }
  }

  function openPicker(event, type) {
    setAnchor(event.currentTarget)
    setPicker(type)
  }

  // 모달을 열기 전 눌렀던 입력으로 초점을 돌려준다.
  function closePicker() {
    setPicker(null)
    requestAnimationFrame(() => anchor?.focus({ preventScroll: true }))
  }

  return (
    <>
      <HeroScene>
        <form id="travel-search" aria-label="여행 상품 검색" className={styles.searchForm} onSubmit={submit}>
          {!activity && <div className={styles.tripSlot}>
            <div className={styles.trip} role="group" aria-label="왕복 또는 편도">
              <button type="button" aria-pressed={trip === 'round'} onClick={() => setTrip('round')}>왕복</button>
              <button type="button" aria-pressed={trip === 'oneway'} onClick={() => { setTrip('oneway'); setArrival('') }}>편도</button>
            </div>
          </div>}
          <div className={styles.searchBar}>
            <div className={styles.categoryTabs} role="group" aria-label="여행 종류">
              <button type="button" aria-pressed={categoryId === null} onClick={() => changeGroup(null)}>전체</button>
              {roots.map(({ id, name }) => <button key={id} type="button"
                aria-pressed={categoryId === id || (id === HOME_CATEGORY_ID.domestic && activity)} onClick={() => changeGroup(id)}>{name}</button>)}
            </div>
            <div className={styles.searchOptions}>
              <div className={styles.domesticSlot}>
                {activityCategory && (selected?.id === HOME_CATEGORY_ID.domestic || activity) && <div className={styles.trip} role="group" aria-label="국내여행 분류">
                  {domestic && <button type="button" aria-pressed={!activity} onClick={() => changeGroup(HOME_CATEGORY_ID.domestic)}>{domestic.name} 전체</button>}
                  <button type="button" aria-pressed={activity} onClick={() => changeGroup(activityCategory.id)}>{activityCategory.name}</button>
                </div>}
              </div>
            </div>
          </div>
          <div className={`${styles.fields} ${mock ? '' : styles.liveFields} ${!activity && trip === 'round' ? styles.roundFields : ''}`}>
            <div className={styles.routeFields}>
              <button type="button" className={styles.field} aria-haspopup="dialog" disabled={activity} onClick={(event) => openPicker(event, 'origin')}>
                <FieldIcon type="place" /><span>출발지</span><strong>{activity ? '현지 집결' : from?.name || '어디서든'}</strong>
              </button>
              <button type="button" className={styles.swap} aria-label="출발지와 도착지 바꾸기" title="출발지와 도착지 바꾸기"
                disabled={activity || (!from && !destination)} onClick={() => { setFrom(destination); setDestination(from) }}>
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M3 8h17m-4-4 4 4-4 4M21 16H4m4-4-4 4 4 4" /></svg>
              </button>
              <button type="button" className={styles.field} aria-haspopup="dialog" onClick={(event) => openPicker(event, 'destination')}>
                <FieldIcon type="place" /><span>도착지</span><strong>{destination?.name || '어디든지'}</strong>
              </button>
            </div>
            <button type="button" className={styles.field} aria-haspopup="dialog" onClick={(event) => openPicker(event, 'departure')}>
              <FieldIcon type="date" /><span>{activity ? '체험 날짜' : '출발일'}</span><strong>{departure ? formatShortDate(departure) : '날짜 선택'}</strong>
            </button>
            {!activity && trip === 'round' && (
              <button type="button" className={styles.field} aria-haspopup="dialog" onClick={(event) => openPicker(event, 'arrival')}>
                <FieldIcon type="date" /><span>귀환일</span><strong>{arrival ? formatShortDate(arrival) : '날짜 선택'}</strong>
              </button>
            )}
            {mock && <>
              <button type="button" className={styles.field} aria-haspopup="dialog" onClick={(event) => openPicker(event, 'party')}>
                <span>{hasCabin ? '여행자·좌석' : '여행자'}</span><strong>여행자 {count}명{hasCabin && ` · ${SEATS.find(([key]) => key === party.seat)?.[1]}`}</strong>
              </button>
            </>}
            <button type="submit" className={styles.primary} disabled={!canSearch}><SearchIcon size={17} />여행 검색</button>
          </div>
        </form>
      </HeroScene>
      {(picker === 'origin' || picker === 'destination') && <PlacePicker key={picker}
        label={picker === 'origin' ? '출발지' : '도착지'}
        value={picker === 'origin' ? from : destination}
        options={picker === 'origin' ? DEPART_FROM : destinations} onDismiss={closePicker}
        onSelect={(place) => {
          if (picker === 'origin') setFrom(place)
          else setDestination(place)
          closePicker()
        }} />}
      {(picker === 'departure' || picker === 'arrival') && <DatePicker key={picker}
        title={picker === 'arrival' ? '귀환일 선택' : activity ? '체험 날짜 선택' : '출발일 선택'}
        minimum={picker === 'arrival' && departure ? departure : koreaToday()}
        value={picker === 'arrival' ? arrival : departure} onDismiss={closePicker} onSelect={(date) => {
          if (picker === 'arrival') setArrival(date)
          else { setDeparture(date); if (arrival && date > arrival) setArrival('') }
          closePicker()
        }} />}
      {picker === 'party' && <PartyPicker initial={party} hasCabin={hasCabin} onDismiss={closePicker} onApply={(value) => { setParty(value); closePicker() }} />}
    </>
  )
}

function FieldIcon({ type }) {
  return (
    <svg className={styles.fieldIcon} viewBox="0 0 24 24" width="19" height="19" fill="none"
      stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      {type === 'place' ? <>
        <path d="M20 10c0 5-8 11-8 11S4 15 4 10a8 8 0 1 1 16 0Z" /><circle cx="12" cy="10" r="2.5" />
      </> : <>
        <rect x="4" y="5" width="16" height="15" rx="2" /><path d="M8 3v4m8-4v4M4 10h16m-11 4h.01m3-.01h.01m3 0h.01" />
      </>}
    </svg>
  )
}

function PlacePicker({ label, value, options, onDismiss, onSelect }) {
  const [query, setQuery] = useState(value?.name ?? '')
  const keyword = query.trim()
  const matches = options.filter(({ name }) => name.toLowerCase().includes(keyword.toLowerCase()))
  return (
    <CustomerDialog title={`${label} 선택`} onDismiss={onDismiss}>
      <form className={styles.placePicker} onSubmit={(event) => { event.preventDefault(); onSelect({ name: keyword }) }}>
        <label className="sr-only" htmlFor="travel-place">{label} 검색</label>
        <input id="travel-place" data-initial-focus type="search" autoComplete="off" maxLength={100}
          placeholder={`${label} 이름을 입력하세요`} value={query} onChange={(event) => setQuery(event.target.value)} />
        <ul className={styles.places} aria-label={`${label} 목록`}>
          {matches.map((place) => <li key={place.id ?? place.name}><button type="button"
            aria-pressed={value?.id === place.id && value?.name === place.name} onClick={() => onSelect(place)}>{place.name}</button></li>)}
        </ul>
        <div className={styles.actions}>
          <button type="button" onClick={() => onSelect(null)}>{label} 미정</button>
          <button type="submit" className={styles.primary} disabled={!keyword}>입력한 장소 선택</button>
        </div>
      </form>
    </CustomerDialog>
  )
}

function DatePicker({ title, minimum, value, onDismiss, onSelect }) {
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
          return <button key={date} type="button" aria-label={date} aria-pressed={date === value} disabled={date < minimum} onClick={() => onSelect(date)}>{i + 1}</button>
        })}
      </div>
      <div className={styles.actions}>
        <button type="button" onClick={() => onSelect('')}>날짜 미정</button>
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
