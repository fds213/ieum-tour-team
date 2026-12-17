// C-50 고객 상품 내비게이션. 공개 카테고리와 묶음 응답으로 탐색 링크를 만든다.
import { useEffect, useId, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { CustomerDialog } from '../components/CustomerDialog.jsx'
import { ChevronIcon, ExternalIcon } from '../components/Icons.jsx'
import { PRODUCT_TYPE_LABEL } from '../utils/labels.js'
import { linkWith } from '../utils/query.js'
import styles from './CustomerProductNav.module.css'

const TRAVEL_FORMS = [
  { id: 'PACKAGE', title: PRODUCT_TYPE_LABEL.PACKAGE },
  { id: 'FREE', title: PRODUCT_TYPE_LABEL.FREE, detail: '에어텔 등' },
  { id: 'THEME', title: '테마여행', detail: '골프·허니문' },
]
const THEMES = ['골프', '허니문']

// 이름은 전용 패널의 형식을 고를 때만 쓴다. 나머지 공개 항목은 일반 목록에 표시한다.
function findCategory(categories, ...names) {
  const matches = categories?.filter(({ name }) => names.includes(name.replace(/\s+/g, '')))
  return matches?.length === 1 ? matches[0] : undefined
}

function productUrl(params) {
  return linkWith('/products', new URLSearchParams(), params)
}

function categoryLink({ id, name }, type) {
  return { label: name, to: productUrl({ categoryId: id, productType: type }) }
}

function BrowseLinks({ items, onSelect, columns = false }) {
  return (
    <ul className={columns ? styles.linkColumns : styles.linkList}>
      {items.map(({ label, to, external, onClick }) => (
        <li key={to ?? label}>
          {onClick ? (
            <button type="button" onClick={onClick}>{label}<small>준비 중</small></button>
          ) : external ? (
            <a href={to} target="_blank" rel="noopener noreferrer" onClick={onSelect}>
              {label}<ExternalIcon size={15} /><span className="sr-only">(새 창)</span>
            </a>
          ) : (
            <Link to={to} onClick={onSelect}>{label}<ChevronIcon size={14} /></Link>
          )}
        </li>
      ))}
    </ul>
  )
}

function OverseasPanel({ category, onSelect }) {
  const [form, setForm] = useState('PACKAGE')
  const formTitle = TRAVEL_FORMS.find(({ id }) => id === form).title
  const theme = form === 'THEME'
  const items = theme
    ? THEMES.map((label) => ({ label, to: productUrl({ categoryId: category.id, q: label }) }))
    : (category.children ?? []).map((region) => categoryLink(region, form))

  return (
    <div className={styles.overseas}>
      <div>
        <h3 className={styles.groupTitle}>여행 형태</h3>
        <div className={styles.formChoices} role="group" aria-label="해외여행 형태">
          {TRAVEL_FORMS.map(({ id, title, detail }) => (
            <button type="button" key={id} aria-pressed={form === id} onClick={() => setForm(id)}
              onPointerEnter={(event) => { if (event.pointerType === 'mouse') setForm(id) }}>
              <span>{title}</span>{detail && <small>{detail}</small>}
            </button>
          ))}
        </div>
      </div>
      <div className={styles.destinations}>
        <h3 className={styles.groupTitle}>{theme ? '테마로 찾기' : '지역별 여행지'}</h3>
        {items.length > 0 && <BrowseLinks items={items} onSelect={onSelect} columns />}
        <Link className={styles.allLink}
          to={productUrl({ categoryId: category.id, productType: theme ? undefined : form })} onClick={onSelect}>
          {theme ? '해외여행 전체 보기' : formTitle + ' 전체 보기'}<ChevronIcon size={15} />
        </Link>
      </div>
    </div>
  )
}

function DomesticPanel({ category, activity, onSelect, lodging }) {
  const regions = (category.children ?? []).filter(({ id }) => id !== activity?.id)
  const jeju = findCategory(regions, '제주', '제주도')
  const otherRegions = regions.filter(({ id }) => id !== jeju?.id)

  return (
    <div className={styles.domestic}>
      {jeju && <BrowseLinks items={[categoryLink(jeju)]} onSelect={onSelect} columns />}
      {otherRegions.length > 0 && (
        <div>
          <h3 className={styles.inlandLabel}>내륙·섬</h3>
          <BrowseLinks items={otherRegions.map((region) => categoryLink(region))} onSelect={onSelect} columns />
        </div>
      )}
      {(activity || lodging) && <BrowseLinks items={[activity && categoryLink(activity), lodging].filter(Boolean)} onSelect={onSelect} columns />}
      <Link className={styles.allLink} to={productUrl({ categoryId: category.id })} onClick={onSelect}>
        국내여행 전체 보기<ChevronIcon size={15} />
      </Link>
    </div>
  )
}

function CategoryPanel({ categories, onSelect }) {
  return <div className={styles.domestic}>
    {categories.map((category) => (
      <div key={category.id}>
        <BrowseLinks items={[categoryLink(category)]} onSelect={onSelect} />
        {category.children?.length > 0 && <BrowseLinks items={category.children.map((child) => categoryLink(child))} onSelect={onSelect} columns />}
      </div>
    ))}
  </div>
}

function CustomerProductNav({ className, categories, cityTourUrl, collections = [], lodgingEnabled, passEnabled, previewUpcoming = import.meta.env.DEV }) {
  const { key: locationKey } = useLocation()
  const navRef = useRef(null)
  const triggerRefs = useRef({})
  const panelId = useId()
  const [opened, setOpened] = useState(null)
  const [upcoming, setUpcoming] = useState(null)
  const active = opened?.locationKey === locationKey ? opened : null
  if (opened && !active) setOpened(null)
  function pendingItem(label, enabled, params) {
    if (enabled) return { label, to: productUrl(params) }
    if (!previewUpcoming) return null
    return { label, onClick: (event) => { setUpcoming({ label, trigger: event.currentTarget }) } }
  }
  const domesticCategory = findCategory(categories, '국내여행')
  const overseasCategory = findCategory(categories, '해외여행')
  const activityCategory = findCategory(domesticCategory?.children, '체험')
    ?? findCategory(categories, '체험')
  const assigned = [domesticCategory?.id, overseasCategory?.id, activityCategory?.id]
  const otherCategories = categories?.filter(({ id }) => !assigned.includes(id)) ?? []
  const lodging = pendingItem('숙박·펜션', lodgingEnabled, { categoryId: domesticCategory?.id, q: '숙박' })
  const pass = pendingItem('입장권·패스', passEnabled, { q: '패스' })
  const tours = []
  if (cityTourUrl) tours.push({ label: '시티투어', to: cityTourUrl, external: true })
  if (activityCategory) tours.push({ ...categoryLink(activityCategory), label: '원데이클래스·체험' })
  if (pass) tours.push(pass)
  const events = collections.map(({ id, name }) => ({ label: name, to: productUrl({ collectionId: id }) }))
  const menus = [
    { id: 'overseas', title: '해외여행', category: overseasCategory,
      items: overseasCategory ? undefined : TRAVEL_FORMS.slice(0, 2).map(({ id, title }) => ({ label: title, to: productUrl({ productType: id }) })) },
    domesticCategory && { id: 'domestic', title: '국내여행', category: domesticCategory },
    otherCategories.length > 0 && { id: 'categories', title: '전체 카테고리' },
    tours.length > 0 && { id: 'tours', title: '투어·티켓', items: tours },
    events.length > 0 && { id: 'events', title: '기획전·이벤트', items: events },
  ].filter(Boolean)

  useEffect(() => {
    if (!active || upcoming) return
    function closeOutside(event) {
      if (!navRef.current?.contains(event.target) && !event.target.closest?.('dialog')) setOpened(null)
    }
    function escape(event) {
      if (event.key !== 'Escape' || event.defaultPrevented) return
      event.preventDefault()
      triggerRefs.current[active.id]?.focus({ preventScroll: true })
      setOpened(null)
    }
    document.addEventListener('pointerdown', closeOutside)
    document.addEventListener('focusin', closeOutside)
    document.addEventListener('keydown', escape)
    return () => {
      document.removeEventListener('pointerdown', closeOutside)
      document.removeEventListener('focusin', closeOutside)
      document.removeEventListener('keydown', escape)
    }
  }, [active, upcoming])

  function open(id, mode) {
    setOpened({ id, mode, locationKey })
  }

  function select() {
    triggerRefs.current[active?.id]?.focus({ preventScroll: true })
    setOpened(null)
    window.scrollTo(0, 0)
  }

  return (<>
    <nav aria-label="상품 메뉴" className={className} ref={navRef}
      onPointerLeave={(event) => {
        if (!upcoming && event.pointerType === 'mouse' && active?.mode === 'hover' && !document.getElementById(panelId + '-' + active.id)?.contains(document.activeElement)) setOpened(null)
      }}>
      {menus.map(({ id, title, category, items }) => {
        const expanded = active?.id === id
        const regionId = panelId + '-' + id
        return (
          <div className={styles.item} key={id} onPointerEnter={(event) => {
            if (event.pointerType === 'mouse' && !expanded && window.matchMedia('(min-width: 60.01rem)').matches) open(id, 'hover')
          }}>
            <button type="button" className={styles.trigger} aria-expanded={expanded} aria-controls={regionId}
              ref={(element) => { triggerRefs.current[id] = element }}
              onClick={() => expanded && active.mode === 'explicit' ? setOpened(null) : open(id, 'explicit')}
              onKeyDown={(event) => {
                if (event.key !== 'ArrowDown') return
                event.preventDefault()
                open(id, 'explicit')
                requestAnimationFrame(() => document.getElementById(regionId)?.querySelector('button, a')?.focus())
              }}>
              {title}<ChevronIcon size={13} direction="down" />
            </button>
            <section id={regionId} className={styles.panel} data-menu={id} aria-label={title + ' 메뉴'} hidden={!expanded}>
              <div className={styles.panelInner}>
                {id === 'overseas' && category && <OverseasPanel category={category} onSelect={select} />}
                {id === 'domestic' && <DomesticPanel category={category} activity={activityCategory} onSelect={select} lodging={lodging} />}
                {id === 'categories' && <CategoryPanel categories={otherCategories} onSelect={select} />}
                {items && <BrowseLinks items={items} onSelect={select} columns />}
              </div>
            </section>
          </div>
        )
      })}
    </nav>
    {upcoming && <CustomerDialog title={upcoming.label} onDismiss={() => {
      setUpcoming(null)
      requestAnimationFrame(() => upcoming.trigger?.focus({ preventScroll: true }))
    }}><p>준비 중입니다.</p></CustomerDialog>}
  </>)
}

export { CustomerProductNav }
