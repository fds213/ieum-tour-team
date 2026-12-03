// C-40 회사 소개·연혁. 명세: docs/api/content.md 「C-40 회사 연혁」(소개 글은 사이트 설정의 companyIntroHtml) · 모양: docs/ui/customer.md C-40
import { useEffect, useState } from 'react'
import { getCompanyHistories, getSiteSettings } from '../../api/content.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Loading } from '../../components/Loading.jsx'
import { RichText } from '../../components/RichText.jsx'
import { usePageTitle } from '../../utils/pageTitle.js'
import styles from './Content.module.css'

/** 연도가 처음 나온 순서대로 묶는다(다시 정렬하지 않는다 — 순서는 관리자가 정한다) → [{ year, items }] */
function groupByYear(histories) {
  const groups = new Map()
  for (const history of histories) {
    const list = groups.get(history.year)
    if (list) list.push(history)
    else groups.set(history.year, [history])
  }
  return [...groups].map(([year, items]) => ({ year, items }))
}

// 회사 소개 화면
function Company() {
  usePageTitle('회사 소개')
  // { settings, histories } — 불러오는 중이면 null
  const [loaded, setLoaded] = useState(null)
  const [error, setError] = useState(null)
  const [retry, setRetry] = useState(0)

  useEffect(() => {
    let ignore = false
    // 연혁을 못 불러와도 소개 글은 보이게 한다
    Promise.all([getSiteSettings(), getCompanyHistories().catch(() => [])])
      .then(([settings, histories]) => {
        if (ignore) return
        setLoaded({ settings, histories })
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
      <h1 className={styles.title}>회사 소개</h1>
      {error ? (
        <ErrorMessage
          error={error}
          onRetry={() => {
            setError(null)
            setRetry((n) => n + 1)
          }}
        />
      ) : !loaded ? (
        <Loading />
      ) : (
        <CompanyBody settings={loaded.settings} histories={loaded.histories} />
      )}
    </div>
  )
}

// 소개 글 + 연도별 연혁. 연혁이 없으면 연혁 줄을 그리지 않는다
function CompanyBody({ settings, histories }) {
  const years = groupByYear(histories)
  return (
    <div className={styles.company}>
      <section aria-labelledby="intro-title">
        <h2 id="intro-title" className={styles.companyName}>
          {settings.companyName}
        </h2>
        {settings.companyIntroHtml ? (
          <RichText html={settings.companyIntroHtml} className={styles.intro} />
        ) : (
          <p className={styles.introEmpty}>소개 글을 준비하고 있습니다.</p>
        )}
      </section>

      {years.length > 0 && (
        <section aria-labelledby="history-title">
          <h2 id="history-title" className={styles.sectionTitle}>
            연혁
          </h2>
          <ol className={styles.timeline}>
            {years.map(({ year, items }) => (
              <li key={year}>
                <span className={styles.dot} aria-hidden="true" />
                <p className={`${styles.year} num`}>{year}</p>
                <ul className={styles.events}>
                  {items.map((item) => (
                    <li key={item.id}>
                      <span className={`${styles.month} num`}>{item.month ? `${item.month}월` : ''}</span>
                      <span>{item.content}</span>
                    </li>
                  ))}
                </ul>
              </li>
            ))}
          </ol>
        </section>
      )}
    </div>
  )
}

export { Company }
