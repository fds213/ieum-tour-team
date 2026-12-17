// C-50 공개 상품과 콘텐츠 검색
import { useEffect, useId, useRef, useState } from 'react'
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
  ['국내여행 표준약관', '여행약관 취소 환불 위약금', '/terms?type=DOMESTIC_TRAVEL'],
  ['국외여행 표준약관', '여행약관 해외여행 취소 환불 위약금', '/terms?type=OVERSEAS_TRAVEL'],
].map(([title, terms, to]) => ({ title, terms: title + ' ' + terms, to, kind: '안내' }))

// 답변은 화면에 붙이지 않고 검색에 쓸 글자만 읽는다.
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

// 상품과 공개 콘텐츠를 한 목록에 모아 선택한 주소로 이동한다.
function SiteSearch({ initial, onDismiss }) {
  const navigate = useNavigate()
  const listId = useId()
  const input = useRef(null)
  const results = useRef(null)
  const [query, setQuery] = useState(initial)
  const [faqs, setFaqs] = useState(null)
  const [notices, setNotices] = useState({ byId: new Map(), next: 0 })
  const [products, setProducts] = useState(null)
  const [activePath, setActivePath] = useState(null)
  const [submitted, setSubmitted] = useState(false)
  const q = query.trim()
  const keyword = q.toLowerCase()
  const matches = ({ terms }) => terms.toLowerCase().includes(keyword)
  const noticeOptions = q ? [...notices.byId.values()].filter(matches).slice(0, 4) : []
  const nextPage = q && noticeOptions.length < 4 ? notices.next : null

  useEffect(() => {
    let current = true
    getFaqs().then(
      (data) => { if (current) setFaqs({ items: data.map(faqOption) }) },
      () => { if (current) setFaqs({ items: [], failed: true }) },
    )
    return () => { current = false }
  }, [])

  // 공지 API에는 검색 조건이 없다. 모달을 닫을 때까지 읽은 쪽은 검색어가 바뀌어도 재사용한다.
  useEffect(() => {
    if (nextPage === null) return
    let current = true
    getNotices({ page: nextPage, size: 50 }).then(
      ({ content, page }) => {
        if (!current) return
        setNotices((previous) => {
          const byId = new Map(previous.byId)
          for (const { id, title } of content) {
            byId.set(id, { title, terms: title, kind: '공지', to: '/notices/' + id })
          }
          return { byId, next: page.number + 1 < page.totalPages ? page.number + 1 : null }
        })
      },
      () => { if (current) setNotices((previous) => ({ ...previous, next: null, failed: true })) },
    )
    return () => { current = false }
  }, [nextPage])

  useEffect(() => {
    if (!q) return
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

  const productResult = products?.q === q ? products : null
  const options = q ? [
    ...GUIDES.filter(matches).slice(0, 4),
    ...(productResult?.items ?? []),
    ...(faqs?.items.filter(matches).slice(0, 4) ?? []),
    ...noticeOptions,
  ] : []
  const index = options.findIndex(({ to }) => to === activePath)
  const active = options[index]
  const activeId = active ? listId + '-' + index : undefined

  useEffect(() => {
    if (activeId) document.getElementById(activeId)?.scrollIntoView({ block: 'nearest' })
  }, [activeId])
  const pending = q && (!faqs || !productResult || nextPage !== null)
  const failed = faqs?.failed || notices.failed || productResult?.failed
  // 입력 직후 제출해도 응답 순서와 관계없이 같은 첫 결과를 한 번만 연다.
  const firstPath = submitted && !pending ? options[0]?.to : null
  useEffect(() => {
    if (!firstPath) return
    onDismiss()
    navigate(firstPath)
  }, [firstPath, navigate, onDismiss])

  function go(to) {
    onDismiss()
    navigate(to)
  }

  function changeQuery(value) {
    results.current.scrollTop = 0
    setSubmitted(false)
    setQuery(value)
    setActivePath(null)
  }

  function searchProducts(keyword) {
    go(linkWith('/products', new URLSearchParams(), { q: keyword }))
  }

  return (
    <CustomerDialog title="이음여행 통합 검색" onDismiss={onDismiss}>
      <form role="search" className={styles.searchForm}
        onBlur={(event) => {
          if (!event.currentTarget.contains(event.relatedTarget)) setSubmitted(false)
        }}
        onSubmit={(event) => {
          event.preventDefault()
          if (active) go(active.to)
          else if (q) setSubmitted(true)
        }}>
        <label htmlFor="site-keyword" className="sr-only">사이트 검색어</label>
        <input ref={input} id="site-keyword" type="search" role="combobox" data-initial-focus autoComplete="off" value={query}
          placeholder="상품, 결제, 예약, 문의 검색" aria-expanded={options.length > 0} aria-autocomplete="list"
          aria-controls={listId} aria-activedescendant={activeId}
          onChange={(event) => changeQuery(event.target.value)}
          onKeyDown={(event) => {
            if (!options.length || event.nativeEvent.isComposing || !['ArrowDown', 'ArrowUp'].includes(event.key)) return
            event.preventDefault()
            setSubmitted(false)
            const down = event.key === 'ArrowDown'
            const next = index < 0 ? (down ? 0 : options.length - 1) : (index + (down ? 1 : -1) + options.length) % options.length
            setActivePath(options[next].to)
          }} />
        <button type="submit" disabled={!q || (!pending && !options.length)}>검색</button>
      </form>
      <div ref={results} className={styles.searchResults}>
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
            <button type="button" onClick={() => { changeQuery('결제'); input.current.focus() }}>결제·입금</button>
            <button type="button" onClick={() => go('/reservations/lookup')}>예약 조회</button>
            <button type="button" onClick={() => go('/support')}>상담 안내</button>
          </div></div>
        </>}
      </div>
    </CustomerDialog>
  )
}

export { SiteSearch }
