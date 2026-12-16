// A-41 관리자 FAQ 관리
import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { getAdminFaqs } from '../../../api/content.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { usePageTitle } from '../../../utils/pageTitle.js'
import { linkWith } from '../../../utils/query.js'
import styles from './AdminFaqs.module.css'

/** 관리자 FAQ를 불러와 현재 분류의 질문을 보여 준다. */
export function AdminFaqs() {
  usePageTitle('FAQ 관리')
  const [result, setResult] = useState(null)
  const [reload, setReload] = useState(0)

  useEffect(() => {
    let ignore = false
    getAdminFaqs()
      .then((faqs) => {
        if (!ignore) setResult({ faqs })
      })
      .catch((error) => {
        if (!ignore) setResult({ error })
      })
    return () => { ignore = true }
  }, [reload])

  function retry() {
    setResult(null)
    setReload((value) => value + 1)
  }

  let body = <Loading />
  if (result?.error) {
    body = <ErrorMessage error={result.error} onRetry={retry} />
  } else if (result?.faqs) {
    body = result.faqs.length > 0
      ? <FaqList faqs={result.faqs} />
      : <p className={styles.empty}>등록된 질문이 없습니다.</p>
  }

  return (
    <section className={styles.page} aria-labelledby="admin-faq-title">
      <h1 id="admin-faq-title">FAQ 관리</h1>
      {body}
    </section>
  )
}

/** 전체 목록의 순서는 유지하고, 선택한 분류의 질문만 표에 그린다. */
function FaqList({ faqs }) {
  const [searchParams, setSearchParams] = useSearchParams()
  const categories = [...new Set(faqs.map((faq) => faq.category))]
  const requested = searchParams.get('category')
  const category = categories.includes(requested) ? requested : categories[0]
  const items = faqs.filter((faq) => faq.category === category)
  const mainFaqIds = new Set(faqs.filter((faq) => faq.visible).slice(0, 5).map((faq) => faq.id))
  const hasVisible = items.some((faq) => faq.visible)

  return (
    <>
      <div className={styles.controls}>
        <label className={styles.category}>
          분류
          <select value={category} onChange={(event) => setSearchParams({ category: event.target.value })}>
            {categories.map((name) => <option key={name} value={name}>{name}</option>)}
          </select>
        </label>
        {hasVisible && (
          <Link
            className={styles.siteLink}
            to={linkWith('/faq', '', { category })}
            target="_blank"
            rel="noopener"
          >
            사이트에서 보기
          </Link>
        )}
      </div>
      <div className={styles.tableBox}>
        <table className={styles.table} aria-labelledby="admin-faq-title">
          <thead>
            <tr>
              <th scope="col">순서</th>
              <th scope="col">질문</th>
              <th scope="col">노출</th>
            </tr>
          </thead>
          <tbody>
            {items.map((faq, index) => (
              <tr key={faq.id}>
                <td>{index + 1}</td>
                <th scope="row">
                  {faq.question}
                  {mainFaqIds.has(faq.id) && <span className={styles.main}>메인에 보임</span>}
                </th>
                <td>
                  <span className={faq.visible ? styles.visible : styles.hidden}>
                    {faq.visible ? '노출' : '숨김'}
                  </span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  )
}
