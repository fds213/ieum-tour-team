// C-30 공지사항 목록. 명세: docs/api/content.md 「C-30 공지 목록」 · 모양: docs/ui/customer.md C-30
import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { getNotices } from '../../api/content.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Loading } from '../../components/Loading.jsx'
import { Pagination } from '../../components/Pagination.jsx'
import { formatDateOfDateTime } from '../../utils/format.js'
import { usePageTitle } from '../../utils/pageTitle.js'
import { intParam, linkWith } from '../../utils/query.js'
import styles from './Content.module.css'

const PAGE_SIZE = 10 // 한 쪽 10개 (docs/ui/customer.md C-30)

/*
 * 순서(상단고정 먼저, 그다음 최신 등록 순)는 서버가 정한다. 화면은 받은 순서 그대로 보인다.
 * 쪽은 화면 주소 뒤 값 ?page= (1부터). API 는 0부터라 하나 빼서 부른다.
 */

// 공지 목록 화면
function NoticeList() {
  usePageTitle('공지사항')
  const [searchParams] = useSearchParams()
  const page = Math.max(intParam(searchParams, 'page') ?? 1, 1)
  // 공지 목록 API 의 응답({ content, page }) 또는 오류를, 그것을 부른 조건(key)과 함께 둔다
  const [loaded, setLoaded] = useState({ key: null, data: null, error: null })
  const [retry, setRetry] = useState(0) // 「다시 시도」를 누를 때마다 1씩 늘려 다시 부른다
  const requestKey = `${page}|${retry}`
  const result = loaded.key === requestKey ? loaded.data : null
  const error = loaded.key === requestKey ? loaded.error : null

  // 쪽이 바뀔 때마다 부른다. 늦게 온 옛 응답은 버린다.
  useEffect(() => {
    let ignore = false
    getNotices({ page: page - 1, size: PAGE_SIZE })
      .then((data) => {
        if (!ignore) setLoaded({ key: requestKey, data, error: null })
      })
      .catch((e) => {
        if (!ignore) setLoaded({ key: requestKey, data: null, error: e })
      })
    return () => {
      ignore = true
    }
  }, [requestKey, page])

  return (
    <div className={styles.container}>
      <h1 className={styles.title}>공지사항</h1>
      {error ? (
        <ErrorMessage error={error} onRetry={() => setRetry((n) => n + 1)} />
      ) : !result ? (
        <Loading />
      ) : result.content.length === 0 ? (
        <div className={styles.emptyBox}>
          <p>{page > 1 ? '이 쪽에는 공지가 없습니다.' : '등록된 공지가 없습니다.'}</p>
          {page > 1 && (
            <Link to="/notices" className={styles.textLink}>
              첫 쪽으로
            </Link>
          )}
        </div>
      ) : (
        <>
          <ul className={styles.noticeList}>
            {result.content.map((notice) => (
              <li key={notice.id}>
                <Link to={`/notices/${notice.id}`} className={styles.noticeLink}>
                  {notice.pinned && <span className={styles.pinned}>공지</span>}
                  <span className={styles.noticeTitle}>{notice.title}</span>
                  <span className={`${styles.noticeDate} num`}>{formatDateOfDateTime(notice.createdAt)}</span>
                </Link>
              </li>
            ))}
          </ul>
          <Pagination
            page={page}
            totalPages={result.page.totalPages}
            toHref={(n) => linkWith('/notices', searchParams, { page: n > 1 ? n : undefined })}
          />
        </>
      )}
    </div>
  )
}

export { NoticeList }
