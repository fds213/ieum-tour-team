// C-50 고객 상품 내비게이션. 공개 카테고리와 묶음 응답으로 탐색 링크를 만든다.
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { getProducts } from '../api/product.js'
import { CustomerDialog } from '../components/CustomerDialog.jsx'
import { ChevronIcon } from '../components/Icons.jsx'
import { ProductImage } from '../components/ProductImage.jsx'
import { PRODUCT_TYPE_LABEL } from '../utils/labels.js'
import { linkWith } from '../utils/query.js'
import { BrowseLinks, HeaderMenu } from './HeaderMenu.jsx'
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

// 해외 여행 형태를 기존 유형·테마 검색 주소로 연결한다.
function OverseasPanel({ category, onSelect, active }) {
  const [form, setForm] = useState('PACKAGE')
  if (!category) {
    const items = TRAVEL_FORMS.slice(0, 2).map(({ id, title }) => ({ label: title, to: productUrl({ productType: id }) }))
    return <BrowseLinks items={items} onSelect={onSelect} compact />
  }
  const formTitle = TRAVEL_FORMS.find(({ id }) => id === form).title
  const theme = form === 'THEME'
  const items = theme
    ? THEMES.map((label) => ({ label, to: productUrl({ categoryId: category.id, q: label }) }))
    : (category.children ?? []).map((region) => categoryLink(region, form))

  return (
    <TravelPanel title={theme ? '테마로 찾기' : '지역별 여행지'} label="해외여행 형태"
      choices={TRAVEL_FORMS} selected={form} onChange={setForm} items={items} onSelect={onSelect}
      categoryId={category.id} active={active}
      allLabel={theme ? '해외여행 전체 보기' : formTitle + ' 전체 보기'}
      allTo={productUrl({ categoryId: category.id, productType: theme ? undefined : form })} />
  )
}

// 공개된 국내 분류만 탭에 두고 내륙·섬 여행지를 처음 표시한다.
function DomesticPanel({ category, activity, onSelect, lodging, active }) {
  const [form, setForm] = useState('inland')
  const regions = (category.children ?? []).filter(({ id }) => id !== activity?.id)
  const jeju = findCategory(regions, '제주', '제주도')
  const otherRegions = regions.filter(({ id }) => id !== jeju?.id)
  const choices = [
    jeju && { id: 'jeju', title: '제주', heading: '제주 여행지', items: [categoryLink(jeju)] },
    otherRegions.length > 0 && { id: 'inland', title: '내륙·섬', heading: '지역별 여행지', items: otherRegions.map((region) => categoryLink(region)) },
    activity && { id: 'activity', title: '체험', heading: '국내 체험', items: [categoryLink(activity)] },
    lodging && { id: 'lodging', title: '숙박·펜션', heading: '숙박·펜션', items: [lodging] },
  ].filter(Boolean)
  const choice = choices.find(({ id }) => id === form) ?? choices[0]

  return (
    <TravelPanel title={choice?.heading ?? '지역별 여행지'} label="국내여행 분류"
      choices={choices} selected={choice?.id} onChange={setForm} items={choice?.items ?? []} onSelect={onSelect}
      categoryId={category.id} active={active} allLabel="국내여행 전체 보기"
      allTo={productUrl({ categoryId: category.id })} />
  )
}

// 국내와 해외가 같은 분류·지역·추천 구조를 쓴다.
function TravelPanel({ title, label, choices, selected, onChange, items, onSelect, categoryId, active, allLabel, allTo }) {
  return (
    <div className={styles.travelPanel}>
      {choices.length > 0 && (
        <div className={styles.formChoices} role="group" aria-label={label}>
          {choices.map(({ id, title: name, detail }) => (
            <button type="button" key={id} aria-pressed={selected === id} onClick={() => onChange(id)}
              onPointerEnter={(event) => { if (event.pointerType === 'mouse') onChange(id) }}>
              <span>{name}</span>{detail && <small>{detail}</small>}
            </button>
          ))}
        </div>
      )}
      <div className={styles.destinations}>
        <h3 className={styles.groupTitle}>{title}</h3>
        {items.length > 0 && <BrowseLinks items={items} onSelect={onSelect} compact />}
        <Link className={styles.allLink} to={allTo} onClick={onSelect} aria-label={allLabel}>
          전체 보기<ChevronIcon size={15} />
        </Link>
      </div>
      <MenuRecommendation categoryId={categoryId} active={active} onSelect={onSelect} />
    </div>
  )
}

// 패널을 처음 열 때 해당 지역의 공개 추천순 상품 한 건을 읽고 재사용한다.
function MenuRecommendation({ categoryId, active, onSelect }) {
  const [result, setResult] = useState(null)
  const loaded = result !== null && result.categoryId === categoryId

  useEffect(() => {
    if (!active || !categoryId || loaded) return
    let current = true
    getProducts({ categoryId, size: 1 }).then(
      ({ content }) => { if (current) setResult({ categoryId, product: content[0] }) },
      () => { if (current) setResult({ categoryId }) },
    )
    return () => { current = false }
  }, [active, categoryId, loaded])

  const product = loaded && result.product
  if (!product) return null
  return (
    <Link to={'/products/' + product.id} className={styles.recommendation} onClick={onSelect}>
      <ProductImage src={product.thumbnailUrl} alt="" className={styles.recommendationImage} />
      <div className={styles.recommendationCopy}>
        <span>추천 상품</span><strong>{product.name}</strong>
        {product.summary && <p>{product.summary}</p>}
      </div>
    </Link>
  )
}

// 독립 카테고리는 기존 일반 탐색 목록으로 표시한다.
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

// 공개 카테고리와 설정으로 상품 메뉴를 만든다. 열림 상태는 고객지원·회원 메뉴와 함께 쓴다.
function CustomerProductNav({ className, menu, categories, cityTourUrl, collections = [], lodgingEnabled, passEnabled, previewUpcoming = import.meta.env.DEV }) {
  const [upcoming, setUpcoming] = useState(null)
  function pendingItem(label, enabled, params) {
    if (enabled) return { label, to: productUrl(params) }
    if (!previewUpcoming) return null
    return { label, note: '준비 중', onClick: (event) => { setUpcoming({ label, trigger: event.currentTarget }) } }
  }
  const domesticCategory = findCategory(categories, '국내여행')
  const overseasCategory = findCategory(categories, '해외여행')
  const activityCategory = findCategory(domesticCategory?.children, '체험')
    ?? findCategory(categories, '체험')
  const assigned = [domesticCategory?.id, overseasCategory?.id, activityCategory?.id]
  const otherCategories = categories?.filter(({ id }) => !assigned.includes(id)) ?? []
  const lodging = lodgingEnabled && { label: '숙박·펜션', to: productUrl({ categoryId: domesticCategory?.id, q: '숙박' }) }
  const pass = pendingItem('입장권·패스', passEnabled, { q: '패스' })
  const tours = []
  if (cityTourUrl) tours.push({ label: '시티투어', to: cityTourUrl, external: true })
  if (activityCategory) tours.push({ ...categoryLink(activityCategory), label: '원데이클래스·체험' })
  if (pass) tours.push(pass)
  const menus = [
    { id: 'overseas', title: '해외여행', category: overseasCategory },
    domesticCategory && { id: 'domestic', title: '국내여행', category: domesticCategory },
    otherCategories.length > 0 && { id: 'categories', title: '전체 카테고리' },
    tours.length > 0 && { id: 'tours', title: '투어·티켓', items: tours },
  ].filter(Boolean)

  return (<>
    <nav aria-label="상품 메뉴" className={className} onPointerLeave={menu.leave}>
      {menus.map(({ id, title, category, items }) => {
        const expanded = menu.active?.id === id
        return (
          <HeaderMenu key={id} menu={menu} id={id} title={title}>
            {id === 'overseas' && <OverseasPanel category={category} onSelect={menu.select} active={expanded} />}
            {id === 'domestic' && <DomesticPanel category={category} activity={activityCategory} onSelect={menu.select} lodging={lodging} active={expanded} />}
            {id === 'categories' && <CategoryPanel categories={otherCategories} onSelect={menu.select} />}
            {items && <BrowseLinks items={items} onSelect={menu.select} columns />}
          </HeaderMenu>
        )
      })}
      {collections.length > 0 && <Link className={styles.trigger} to="/promotions" onPointerEnter={(event) => {
        if (event.pointerType === 'mouse') menu.close()
      }}>
        기획전·이벤트<span className={styles.eventBadge} aria-hidden="true">EVENT</span>
      </Link>}
    </nav>
    {upcoming && <CustomerDialog title={upcoming.label} onDismiss={() => {
      setUpcoming(null)
      requestAnimationFrame(() => upcoming.trigger?.focus({ preventScroll: true }))
    }}><p>준비 중입니다.</p></CustomerDialog>}
  </>)
}

export { CustomerProductNav }
