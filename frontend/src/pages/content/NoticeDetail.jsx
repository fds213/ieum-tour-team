// C-30 공지사항 상세. 명세: docs/api/content.md 「C-30 공지 상세」 · 모양: docs/ui/customer.md C-30
import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { getNotice, NOTICE_NOT_FOUND } from '../../api/content.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Loading } from '../../components/Loading.jsx'
import { PageNotFound } from '../../components/NotFound.jsx'
import { RichText } from '../../components/RichText.jsx'
import { formatDateTime } from '../../utils/format.js'
import { usePageTitle } from '../../utils/pageTitle.js'
import { idParam } from '../../utils/query.js'
import styles from './Content.module.css'

// 공지 상세 화면. 주소의 번호가 바뀌면(다른 공지로 가면) key 로 새로 그려 이전 공지가 남지 않게 한다.
function NoticeDetail() {
  const { id } = useParams()
  const noticeId = idParam(id)
  if (noticeId === undefined) return <PageNotFound />
  return <NoticeView key={noticeId} id={noticeId} />
}

// 공지 하나를 불러와 그린다. 없거나 숨긴 공지(404)는 「없는 주소」 화면
function NoticeView({ id }) {
  const [notice, setNotice] = useState(null)
  const [error, setError] = useState(null)
  const [retry, setRetry] = useState(0)
  usePageTitle(notice?.title ?? '공지사항')

  useEffect(() => {
    let ignore = false
    getNotice(id)
      .then((data) => {
        if (ignore) return
        setNotice(data)
        setError(null)
      })
      .catch((e) => {
        if (!ignore) setError(e)
      })
    return () => {
      ignore = true
    }
  }, [id, retry])

  if (error?.code === NOTICE_NOT_FOUND) return <PageNotFound />
  if (error) {
    return (
      <div className={styles.container}>
        <ErrorMessage
          error={error}
          onRetry={() => {
            setError(null)
            setRetry((n) => n + 1)
          }}
        />
      </div>
    )
  }
  if (!notice) return <Loading />

  return (
    <div className={styles.container}>
      <article>
        <header className={styles.articleHeader}>
          {notice.pinned && <span className={styles.pinned}>공지</span>}
          <h1 className={styles.articleTitle}>{notice.title}</h1>
          <p className={`${styles.articleMeta} num`}>{formatDateTime(notice.createdAt)}</p>
        </header>
        <RichText html={notice.contentHtml} className={styles.articleBody} />
        <div className={styles.articleFooter}>
          <Link to="/notices" className={styles.outlineButton}>
            목록으로
          </Link>
        </div>
      </article>
    </div>
  )
}

export { NoticeDetail }
