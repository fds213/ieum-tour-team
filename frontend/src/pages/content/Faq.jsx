// C-31 자주 묻는 질문. 명세: docs/api/content.md 「C-31 FAQ」 · 모양: docs/ui/customer.md C-31
import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router-dom'
import { getFaqs } from '../../api/content.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { ChevronIcon } from '../../components/Icons.jsx'
import { Loading } from '../../components/Loading.jsx'
import { RichText } from '../../components/RichText.jsx'
import { usePageTitle } from '../../utils/pageTitle.js'
import { linkWith } from '../../utils/query.js'
import styles from './Content.module.css'

/*
 * 분류(category)는 처음 나온 순서대로 묶는다. 분류 고르기는 화면 주소 뒤 값 ?category= (없으면 전체).
 * 아코디언은 <details> 라서 따로 상태를 두지 않는다.
 */

/** 분류가 처음 나온 순서대로 묶는다 → [{ category, items }] */
function groupByCategory(faqs) {
  const groups = new Map()
  for (const faq of faqs) {
    const list = groups.get(faq.category)
    if (list) list.push(faq)
    else groups.set(faq.category, [faq])
  }
  return [...groups].map(([category, items]) => ({ category, items }))
}

// FAQ 화면
function Faq() {
  usePageTitle('자주 묻는 질문')
  const [searchParams] = useSearchParams()
  const [faqs, setFaqs] = useState(null)
  const [error, setError] = useState(null)
  const [retry, setRetry] = useState(0)

  useEffect(() => {
    let ignore = false
    getFaqs()
      .then((data) => {
        if (ignore) return
        setFaqs(data)
        setError(null)
      })
      .catch((e) => {
        if (!ignore) setError(e)
      })
    return () => {
      ignore = true
    }
  }, [retry])

  let body
  if (error) {
    body = (
      <ErrorMessage
        error={error}
        onRetry={() => {
          setError(null)
          setRetry((n) => n + 1)
        }}
      />
    )
  } else if (!faqs) {
    body = <Loading />
  } else if (faqs.length === 0) {
    body = (
      <div className={styles.emptyBox}>
        <p>등록된 질문이 없습니다.</p>
        <SupportLink />
      </div>
    )
  } else {
    body = <FaqGroups faqs={faqs} requested={searchParams.get('category')} question={searchParams.get('question')} />
  }

  return (
    <div className={styles.container}>
      <h1 className={styles.title}>자주 묻는 질문</h1>
      {body}
    </div>
  )
}

// 분류 고르기 + 분류별 질문 + 「찾는 답이 없나요?」. requested 는 주소의 ?category= 값
function FaqGroups({ faqs, requested, question }) {
  const { key } = useLocation()
  const target = useRef(null)
  const groups = groupByCategory(faqs)
  // 주소는 사용자가 바꿀 수 있으니 없는 분류면 전체로 본다
  const selected = groups.find((g) => g.category === requested)?.category
  const shown = selected ? groups.filter((g) => g.category === selected) : groups

  // 직접 접은 질문을 검색에서 다시 고르면 같은 주소라도 다시 펼친다.
  useEffect(() => {
    if (!target.current) return
    target.current.open = true
    target.current.querySelector('summary').scrollIntoView({ block: 'center' })
  }, [key, question])

  return (
    <>
      {groups.length > 1 && (
        <nav aria-label="분류" className={styles.chips}>
          <CategoryChip to="/faq" active={!selected}>
            전체
          </CategoryChip>
          {groups.map((g) => (
            <CategoryChip
              key={g.category}
              to={linkWith('/faq', new URLSearchParams(), { category: g.category })}
              active={g.category === selected}
            >
              {g.category}
            </CategoryChip>
          ))}
        </nav>
      )}

      <div className={styles.faqGroups}>
        {shown.map((group) => (
          <section key={group.category} aria-labelledby={`faq-${group.items[0].id}`}>
            <h2 id={`faq-${group.items[0].id}`} className={styles.faqGroupTitle}>
              {group.category}
            </h2>
            <div className={styles.faqList}>
              {group.items.map((faq) => (
                <details key={faq.id} ref={String(faq.id) === question ? target : null}
                  open={String(faq.id) === question || undefined}>
                  <summary className={styles.question}>
                    <span className={styles.q}>Q</span>
                    <span className={styles.questionText}>{faq.question}</span>
                    <ChevronIcon className={styles.chevron} />
                  </summary>
                  <RichText html={faq.answerHtml} className={styles.answer} />
                </details>
              ))}
            </div>
          </section>
        ))}
      </div>

      <div className={styles.helpBox}>
        <p className={styles.helpTitle}>찾는 답이 없나요?</p>
        <p className={styles.helpText}>상담으로 편하게 물어봐 주세요.</p>
        <SupportLink />
      </div>
    </>
  )
}

// 상담 안내(C-32)로 가는 단추
function SupportLink() {
  return (
    <Link to="/support" className={styles.primaryButton}>
      상담 안내 보기
    </Link>
  )
}

// 분류 칩 하나(링크). active 면 골라진 모양
function CategoryChip({ to, active, children }) {
  return (
    <Link
      to={to}
      aria-current={active ? 'true' : undefined}
      className={`${styles.chip} ${active ? styles.chipActive : ''}`}
    >
      {children}
    </Link>
  )
}

export { Faq }
