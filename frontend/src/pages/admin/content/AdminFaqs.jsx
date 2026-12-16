// A-41 관리자 FAQ 관리
import { lazy, Suspense, useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { getAdminFaqs } from '../../../api/content.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Notice } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { usePageTitle } from '../../../utils/pageTitle.js'
import { linkWith } from '../../../utils/query.js'
import styles from './AdminFaqs.module.css'

const FaqEditor = lazy(() => import('./FaqEditor.jsx').then((module) => ({ default: module.FaqEditor })))

/** 관리자 FAQ를 불러와 현재 분류의 질문을 보여 준다. */
export function AdminFaqs() {
  usePageTitle('FAQ 관리')
  const [searchParams, setSearchParams] = useSearchParams()
  const [result, setResult] = useState(null)
  const [reload, setReload] = useState(0)
  const [editing, setEditing] = useState(null)
  const [message, setMessage] = useState(null)
  const editorRef = useRef(null)
  const titleRef = useRef(null)
  const openerRef = useRef(null)
  const faqs = result?.faqs
  const categories = [...new Set(faqs?.map((faq) => faq.category))]
  const requested = searchParams.get('category')
  const category = categories.includes(requested) ? requested : categories[0]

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

  /** 저장 전 변경을 확인한 뒤 목록에서 받은 값으로 서랍을 연다. */
  function openEditor(faq, event) {
    if (editorRef.current && !editorRef.current.confirmLeave()) return
    openerRef.current = event.currentTarget
    setMessage(null)
    setEditing((current) => ({
      faq: faq ?? { category: category ?? '', question: '', answerHtml: '', visible: true },
      key: (current?.key ?? 0) + 1,
    }))
  }

  /** 서랍을 닫고 두었던 초점을 목록으로 돌린다. */
  function dismiss() {
    setEditing(null)
    openerRef.current?.focus()
  }

  /** 고르던 분류를 바꾸기 전에 열린 서랍의 입력을 확인한다. */
  function changeCategory(next) {
    if (editorRef.current && !editorRef.current.confirmLeave()) return
    setEditing(null)
    setSearchParams({ category: next })
  }

  /** 저장이나 다른 관리자의 삭제 뒤에 목록을 서버 값으로 다시 채운다. */
  function finish(text, tone = 'info') {
    setEditing(null)
    titleRef.current?.focus()
    setMessage({ text, tone })
    retry()
  }

  let body = <Loading />
  if (result?.error) {
    body = <ErrorMessage error={result.error} onRetry={retry} />
  } else if (faqs) {
    body = faqs.length > 0
      ? <FaqList faqs={faqs} categories={categories} category={category} onCategoryChange={changeCategory} onEdit={openEditor} />
      : <p className={styles.empty}>등록된 질문이 없습니다.</p>
  }

  return (
    <section className={styles.page} aria-labelledby="admin-faq-title">
      <div className={styles.header}>
        <h1 id="admin-faq-title" ref={titleRef} tabIndex={-1}>FAQ 관리</h1>
        <button type="button" className={styles.primary} disabled={!faqs} onClick={(event) => openEditor(null, event)}>
          + 질문 추가
        </button>
      </div>
      {message && <Notice tone={message.tone}>{message.text}</Notice>}
      <div className={editing ? styles.withEditor : undefined}>
        <div className={styles.list}>{body}</div>
        {editing && (
          <Suspense fallback={<Loading text="편집기를 불러오는 중입니다…" />}>
            <FaqEditor
              key={editing.key}
              ref={editorRef}
              faq={editing.faq}
              categories={categories}
              onDismiss={dismiss}
              onRefresh={(items) => setResult({ faqs: items })}
              onSaved={() => finish('저장했습니다.')}
              onMissing={() => finish('그사이 다른 관리자가 지운 질문입니다.', 'error')}
            />
          </Suspense>
        )}
      </div>
    </section>
  )
}

/** 전체 목록의 순서는 유지하고, 선택한 분류의 질문만 표에 그린다. */
function FaqList({ faqs, categories, category, onCategoryChange, onEdit }) {
  const items = faqs.filter((faq) => faq.category === category)
  const mainFaqIds = new Set(faqs.filter((faq) => faq.visible).slice(0, 5).map((faq) => faq.id))
  const hasVisible = items.some((faq) => faq.visible)

  return (
    <>
      <div className={styles.controls}>
        <label className={styles.category}>
          분류
          <select value={category} onChange={(event) => onCategoryChange(event.target.value)}>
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
              <th scope="col">관리</th>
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
                <td>
                  <button className={styles.edit} type="button" aria-label={`${faq.question} 수정`} onClick={(event) => onEdit(faq, event)}>
                    수정
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  )
}
