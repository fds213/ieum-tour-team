// A-40 관리자 공지사항 관리
import { lazy, Suspense, useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { getAdminNotices } from '../../../api/content.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Notice } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { Pagination } from '../../../components/Pagination.jsx'
import { formatDateOfDateTime } from '../../../utils/format.js'
import { usePageTitle } from '../../../utils/pageTitle.js'
import { intParam, linkWith } from '../../../utils/query.js'
import styles from './AdminNotices.module.css'

const LIST_PATH = '/admin/notices'
const NoticeEditor = lazy(() => import('./NoticeEditor.jsx').then((module) => ({ default: module.NoticeEditor })))

/** 공지 목록과 등록·수정 서랍을 연다. */
function AdminNotices() {
  usePageTitle('공지사항 관리')
  const [searchParams, setSearchParams] = useSearchParams()
  const page = Math.max(intParam(searchParams, 'page') ?? 1, 1)
  const [loaded, setLoaded] = useState(null)
  const [reload, setReload] = useState(0)
  const [editing, setEditing] = useState(null)
  const [message, setMessage] = useState('')
  const current = loaded?.page === page && loaded.reload === reload ? loaded : null

  useEffect(() => {
    let ignore = false
    getAdminNotices({ page: page - 1 })
      .then((data) => {
        if (!ignore) setLoaded({ page, reload, data })
      })
      .catch((error) => {
        if (!ignore) setLoaded({ page, reload, error })
      })
    return () => { ignore = true }
  }, [page, reload])

  /** 저장이 끝나면 서버가 정한 순서로 목록을 다시 읽는다. */
  function onSaved() {
    setMessage(editing === 'new' ? '공지를 등록했습니다.' : '공지를 수정했습니다.')
    if (editing === 'new' && page > 1) setSearchParams({}, { replace: true })
    setEditing(null)
    setReload((value) => value + 1)
  }

  return (
    <section className={styles.page} aria-labelledby="admin-notice-list-title">
      <header className={styles.header}>
        <h1 id="admin-notice-list-title">공지사항 관리</h1>
        <button className={styles.primary} type="button" onClick={() => setEditing('new')}>
          공지 등록
        </button>
      </header>

      {message && <Notice tone="info">{message}</Notice>}
      {current?.error ? (
        <ErrorMessage error={current.error} onRetry={() => setReload((value) => value + 1)} />
      ) : !current ? <Loading /> : (
        <>
          <div className={styles.tableBox}>
            <table className={styles.table} aria-labelledby="admin-notice-list-title">
              <thead>
                <tr>
                  <th scope="col">상단고정</th>
                  <th scope="col">제목</th>
                  <th scope="col">노출</th>
                  <th scope="col">등록일</th>
                </tr>
              </thead>
              <tbody>
                {current.data.content.map((notice) => (
                  <tr key={notice.id}>
                    <td>{notice.pinned ? <span className={styles.badge}>고정</span> : '—'}</td>
                    <th scope="row">
                      <button type="button" className={styles.titleButton} onClick={() => setEditing(notice.id)}>
                        {notice.title}
                      </button>
                    </th>
                    <td><span className={notice.visible ? styles.visible : styles.badge}>
                      {notice.visible ? '공개' : '숨김'}
                    </span></td>
                    <td><time dateTime={notice.createdAt}>{formatDateOfDateTime(notice.createdAt)}</time></td>
                  </tr>
                ))}
                {current.data.content.length === 0 && (
                  <tr>
                    <td colSpan={4} className={styles.empty}>
                      {page > 1 ? <Link to={LIST_PATH}>첫 페이지로 돌아가기</Link> : '등록된 공지가 없습니다.'}
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          <Pagination
            page={page}
            totalPages={current.data.page.totalPages}
            toHref={(number) => linkWith(LIST_PATH, searchParams, { page: number > 1 ? number : undefined })}
          />
        </>
      )}

      {editing !== null && (
        <Suspense fallback={<Loading text="편집기를 불러오는 중입니다…" />}>
          <NoticeEditor
            key={editing}
            id={editing === 'new' ? null : editing}
            onDismiss={() => setEditing(null)}
            onSaved={onSaved}
          />
        </Suspense>
      )}
    </section>
  )
}

export { AdminNotices }
