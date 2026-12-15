// A-11 등록 전 임시저장 목록, 불러오기와 버리기
import { useEffect, useState } from 'react'
import {
  deleteAdminProductDraft,
  getAdminProductDraft,
  getAdminProductDrafts,
  PRODUCT_DRAFT_NOT_FOUND,
  PRODUCT_DRAFT_REGISTERED,
} from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Notice } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { formatDateTime } from '../../../utils/format.js'
import { AdminDialog } from '../member/AdminDialog.jsx'
import styles from './AdminProductForm.module.css'
import listStyles from './AdminProductList.module.css'

function AdminProductDraftDialog({ onClose, onLoad, onDiscard }) {
  const [data, setData] = useState(null)
  const [loadError, setLoadError] = useState(null)
  const [actionError, setActionError] = useState('')
  const [page, setPage] = useState(0)
  const [revision, setRevision] = useState(0)
  const [busy, setBusy] = useState(false)
  const [confirm, setConfirm] = useState(null)

  useEffect(() => {
    let stopped = false
    getAdminProductDrafts({ page }).then((result) => {
      if (stopped) return
      const lastPage = Math.max(0, result.page.totalPages - 1)
      if (page > lastPage) setPage(lastPage)
      else setData(result)
    }).catch((error) => {
      if (!stopped) setLoadError(error)
    })
    return () => { stopped = true }
  }, [page, revision])

  // 목록을 다시 읽기 전에 이전 응답과 조회 오류를 비운다.
  function reload() {
    setData(null)
    setLoadError(null)
    setRevision((value) => value + 1)
  }

  // 목록 항목의 최신 폼을 읽는다. 그사이 버려졌으면 목록을 갱신한다.
  async function load(id) {
    setBusy(true)
    setActionError('')
    try {
      await onLoad(await getAdminProductDraft(id))
    } catch (error) {
      setActionError(error.message)
      if (error.code === PRODUCT_DRAFT_NOT_FOUND) {
        onDiscard(id)
        reload()
      }
    } finally {
      setBusy(false)
    }
  }

  // 확인한 임시저장을 지우고 현재 쪽을 갱신한다.
  async function discard(id) {
    setBusy(true)
    setActionError('')
    try {
      await deleteAdminProductDraft(id)
      onDiscard(id)
      reload()
    } catch (error) {
      setActionError(error.message)
      if (error.code === PRODUCT_DRAFT_REGISTERED) {
        await load(id)
      } else if (error.code === PRODUCT_DRAFT_NOT_FOUND) {
        onDiscard(id)
        reload()
      }
    } finally {
      setConfirm(null)
      setBusy(false)
    }
  }

  // 새 쪽을 요청하고 이전 쪽에서 선택했던 행동을 닫는다.
  function move(nextPage) {
    setData(null)
    setLoadError(null)
    setActionError('')
    setConfirm(null)
    setPage(nextPage)
  }

  return (
    <AdminDialog title="임시저장 불러오기" onClose={onClose} closable={!busy}>
      {actionError && <Notice>{actionError}</Notice>}
      {loadError ? <ErrorMessage error={loadError} onRetry={reload} /> : !data ? <Loading /> : (
        <>
          {data.content.length === 0 ? <p>저장한 임시저장이 없습니다.</p> : (
            <ul className={styles.draftList}>
              {data.content.map((item) => (
                <li key={item.id} className={styles.draftRow}>
                  <strong>{item.name ?? '이름 없는 임시저장'}</strong>
                  <span className={styles.draftMeta}>상품코드 {item.productCode ?? '—'}</span>
                  <span className={styles.draftMeta}>{item.categoryPath ?? '카테고리 미선택'}</span>
                  <time dateTime={item.updatedAt}>{formatDateTime(item.updatedAt)}</time>
                  {confirm === item.id ? (
                    <div className={styles.draftActions}>
                      <span>이 임시저장을 버릴까요?</span>
                      <button type="button" className={listStyles.secondary} disabled={busy}
                        onClick={() => setConfirm(null)}>취소</button>
                      <button type="button" className={listStyles.primary} disabled={busy}
                        onClick={() => discard(item.id)}>버리기 확인</button>
                    </div>
                  ) : (
                    <div className={styles.draftActions}>
                      <button type="button" className={listStyles.primary} disabled={busy}
                        onClick={() => load(item.id)}>불러오기</button>
                      <button type="button" className={listStyles.secondary} disabled={busy}
                        onClick={() => { setConfirm(item.id); setActionError('') }}>버리기</button>
                    </div>
                  )}
                </li>
              ))}
            </ul>
          )}
          {data.page.totalPages > 1 && (
            <nav aria-label="임시저장 쪽 이동" className={styles.draftActions}>
              <button type="button" className={listStyles.secondary} disabled={busy || page === 0}
                onClick={() => move(page - 1)}>이전</button>
              <span>{page + 1} / {data.page.totalPages}</span>
              <button type="button" className={listStyles.secondary} disabled={busy || page + 1 >= data.page.totalPages}
                onClick={() => move(page + 1)}>다음</button>
            </nav>
          )}
        </>
      )}
      <div className={styles.draftActions}>
        <button type="button" className={listStyles.secondary} disabled={busy} onClick={onClose}>닫기</button>
      </div>
    </AdminDialog>
  )
}

export { AdminProductDraftDialog }
