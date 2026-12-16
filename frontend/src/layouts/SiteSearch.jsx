// C-50 공개 상품과 콘텐츠 검색
import { useEffect, useId, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { getFaqs, getNotices } from '../api/content.js'
import { getProducts } from '../api/product.js'
import { CustomerDialog } from '../components/CustomerDialog.jsx'
import { linkWith } from '../utils/query.js'
import styles from './CustomerLayout.module.css'

const DESTINATIONS = ['제주', '오사카', '부산', '다낭', '강릉', '타이베이']
const GUIDES = [
  ['자주 묻는 질문', '결제 입금 계좌 취소 환불 예약 변경 문의 질문 FAQ', '/faq'],
  ['예약 조회', '예약번호 확인 결제 입금 취소 환불', '/reservations/lookup'],
  ['상담 안내', '고객센터 문의 연락 전화 이메일 카카오톡 입금 계좌', '/support'],
  ['공지사항', '공지 안내 소식 일정 운영', '/notices'],
  ['이음여행 회사 소개', '회사 주소 위치 사업자 이음 투어', '/company'],
  ['이용약관', '약관 이용 계약', '/terms?type=SERVICE'],
  ['개인정보처리방침', '개인정보 보호 처리방침', '/terms?type=PRIVACY_POLICY'],
  ['여행약관', '약관 국내 해외 취소 환불 위약금', '/terms?type=DOMESTIC_TRAVEL'],
].map(([title, terms, to]) => ({ title, terms: title + ' ' + terms, to, kind: '안내' }))

function faqOption({ id, category, question, answerHtml }) {
  const template = document.createElement('template')
  template.innerHTML = answerHtml ?? ''
  return {
    title: question,
    kind: 'FAQ',
    terms: [question, category, template.content.textContent].join(' '),
    to: linkWith('/faq', new URLSearchParams(), { category, question: id }),
  }
}

function SiteSearch({ initial, onDismiss }) {
  const navigate = useNavigate()
  const listId = useId()
  const [query, setQuery] = useState(initial)
  const [content, setContent] = useState(null)
  const [products, setProducts] = useState(null)
  const [activePath, setActivePath] = useState(null)
  const q = query.trim()

  useEffect(() => {
    let current = true
    Promise.allSettled([getFaqs(), getNotices({ size: 50 })]).then(([faqs, notices]) => {
      if (!current) return
      setContent({
        faqs: faqs.status === 'fulfilled' ? faqs.value.map(faqOption) : [],
        notices: notices.status === 'fulfilled' ? notices.value.content.map(({ id, title }) => ({ title, terms: title, kind: '공지', to: '/notices/' + id })) : [],
        failed: faqs.status === 'rejected' || notices.status === 'rejected',
      })
    })
    return () => { current = false }
  }, [])

  useEffect(() => {
    if (q.length < 2) return
    let current = true
    const delay = window.setTimeout(() => {
      getProducts({ q, size: 5 }).then(
        ({ content }) => {
          if (current) setProducts({ q, items: content.map(({ id, name, productCode }) => ({ title: name, kind: '상품', detail: productCode, to: '/products/' + id })) })
        },
        () => { if (current) setProducts({ q, items: [], failed: true }) },
      )
    }, 180)
    return () => { current = false; window.clearTimeout(delay) }
  }, [q])

  const matches = ({ terms }) => terms.toLowerCase().includes(q.toLowerCase())
  const productResult = products?.q === q ? products : null
  const options = q ? [
    ...GUIDES.filter(matches).slice(0, 3),
    ...(productResult?.items ?? []),
    ...(content?.faqs.filter(matches).slice(0, 4) ?? []),
    ...(content?.notices.filter(matches).slice(0, 4) ?? []),
  ] : []
  const index = options.findIndex(({ to }) => to === activePath)
  const active = options[index]
  const activeId = active ? listId + '-' + index : undefined

  useEffect(() => {
    if (activeId) document.getElementById(activeId)?.scrollIntoView({ block: 'nearest' })
  }, [activeId])
  const pending = q && (!content || (q.length >= 2 && !productResult))
  const failed = content?.failed || productResult?.failed

  function go(to) {
    onDismiss()
    navigate(to)
  }

  function changeQuery(value) {
    setQuery(value)
    setActivePath(null)
  }

  function searchProducts(keyword) {
    go(linkWith('/products', new URLSearchParams(), { q: keyword }))
  }

  return (
    <CustomerDialog title="이음여행 통합 검색" onDismiss={onDismiss}>
      <form role="search" className={styles.searchForm} onSubmit={(event) => {
        event.preventDefault()
        const item = active ?? options[0]
        if (item) go(item.to)
      }}>
        <label htmlFor="site-keyword" className="sr-only">사이트 검색어</label>
        <input id="site-keyword" type="search" role="combobox" data-initial-focus autoComplete="off" value={query}
          placeholder="상품, 결제, 예약, 문의 검색" aria-expanded={options.length > 0} aria-autocomplete="list"
          aria-controls={listId} aria-activedescendant={activeId}
          onChange={(event) => changeQuery(event.target.value)}
          onKeyDown={(event) => {
            if (!options.length || event.nativeEvent.isComposing || !['ArrowDown', 'ArrowUp'].includes(event.key)) return
            event.preventDefault()
            const down = event.key === 'ArrowDown'
            const next = index < 0 ? (down ? 0 : options.length - 1) : (index + (down ? 1 : -1) + options.length) % options.length
            setActivePath(options[next].to)
          }} />
        <button type="submit" disabled={!options.length}>검색</button>
      </form>
      <div className={styles.searchResults}>
        <ul id={listId} role="listbox" aria-label="검색 결과" hidden={!options.length} className={styles.suggestions}>
          {options.map((item, i) => <li key={item.to} id={listId + '-' + i} role="option" aria-selected={i === index}>
            <button tabIndex={-1} type="button" onClick={() => go(item.to)}>
              <span><small className={styles.resultKind}>{item.kind}</small>{item.title}</span>{item.detail && <small>{item.detail}</small>}
            </button>
          </li>)}
        </ul>
        {q && <p className={styles.searchStatus} role="status">{pending ? '검색 중…' : failed ? '일부 검색 결과를 불러오지 못했습니다.' : !options.length ? '일치하는 결과가 없습니다.' : options.length + '개의 검색 결과'}</p>}
        {q ? <button type="button" className={styles.allProductResults} onClick={() => searchProducts(q)}>상품 목록에서 검색</button> : <>
          <div className={styles.popular}><h3>추천 여행지</h3><div>{DESTINATIONS.map((word) => <button type="button" key={word} onClick={() => searchProducts(word)}>{word}</button>)}</div></div>
          <div className={styles.popular}><h3>빠른 안내</h3><div>
            <button type="button" onClick={() => changeQuery('결제')}>결제·입금</button>
            <button type="button" onClick={() => go('/reservations/lookup')}>예약 조회</button>
            <button type="button" onClick={() => go('/support')}>상담 안내</button>
          </div></div>
        </>}
      </div>
    </CustomerDialog>
  )
}

export { SiteSearch }
