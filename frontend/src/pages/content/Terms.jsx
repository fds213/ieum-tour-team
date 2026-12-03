// C-41 약관·방침. 명세: docs/api/content.md 「C-10, C-41 약관」 · 모양: docs/ui/customer.md C-41
import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { getTerms } from '../../api/content.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Loading } from '../../components/Loading.jsx'
import { RichText } from '../../components/RichText.jsx'
import { formatDateOfDateTime } from '../../utils/format.js'
import { usePageTitle } from '../../utils/pageTitle.js'
import { linkWith } from '../../utils/query.js'
import styles from './Content.module.css'

/*
 * 싣는 것은 listed 가 참인 약관(서버가 정한 순서). 하나씩 보이고, 고르는 값은 화면 주소 뒤 값 ?type= (없으면 첫째).
 * 바닥글(C-51)이 ?type= 으로 링크한다(이용약관 SERVICE · 개인정보처리방침 PRIVACY_POLICY · 여행약관 DOMESTIC_TRAVEL).
 */

// 약관·방침 화면
function Terms() {
  usePageTitle('약관·방침')
  const [searchParams] = useSearchParams()
  const [terms, setTerms] = useState(null)
  const [error, setError] = useState(null)
  const [retry, setRetry] = useState(0)

  useEffect(() => {
    let ignore = false
    getTerms()
      .then((data) => {
        if (ignore) return
        setTerms(data)
        setError(null)
      })
      .catch((e) => {
        if (!ignore) setError(e)
      })
    return () => {
      ignore = true
    }
  }, [retry])

  return (
    <div className={styles.container}>
      <h1 className={styles.title}>약관·방침</h1>
      {error ? (
        <ErrorMessage
          error={error}
          onRetry={() => {
            setError(null)
            setRetry((n) => n + 1)
          }}
        />
      ) : !terms ? (
        <Loading />
      ) : (
        <TermsView terms={terms} requested={searchParams.get('type')} />
      )}
    </div>
  )
}

// 약관 종류 고르기 + 고른 약관 본문. requested 는 주소의 ?type= 값
function TermsView({ terms, requested }) {
  const listed = terms.filter((term) => term.listed)
  if (listed.length === 0) return <p className={styles.emptyText}>등록된 약관이 없습니다.</p>

  // 주소는 사용자가 바꿀 수 있으니 없는 종류면 첫째를 보인다
  const current = listed.find((term) => term.termsType === requested) ?? listed[0]

  return (
    <>
      <nav aria-label="약관 종류" className={styles.chips}>
        {listed.map((term) => {
          const active = term.termsType === current.termsType
          return (
            <Link
              key={term.termsType}
              to={linkWith('/terms', new URLSearchParams(), { type: term.termsType })}
              aria-current={active ? 'true' : undefined}
              className={`${styles.chip} ${active ? styles.chipActive : ''}`}
            >
              {term.title}
            </Link>
          )
        })}
      </nav>

      <article className={styles.terms}>
        <header className={styles.articleHeader}>
          <h2 className={styles.termsTitle}>{current.title}</h2>
          <p className={styles.articleMeta}>
            {current.version} · {formatDateOfDateTime(current.effectiveAt)} 시행
          </p>
        </header>
        <RichText html={current.contentHtml} className={styles.termsBody} />
      </article>
    </>
  )
}

export { Terms }
