// A-35 취소·환불 처리
import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { isMocked } from '../../../api/client.js'
import { cancelAdminRefundCards, completeAdminRefund, getAdminRefunds } from '../../../api/refund.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Notice } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { Pagination } from '../../../components/Pagination.jsx'
import { formatCount, formatDateTime, formatPrice } from '../../../utils/format.js'
import { REFUND_REASON_TYPE_LABEL, REFUND_STATUS_LABEL } from '../../../utils/labels.js'
import { intParam, linkWith } from '../../../utils/query.js'
import { AdminCardCancellations } from './AdminCardCancellations.jsx'
import { RefundTransfer, TransferGuidance } from './RefundTransfer.jsx'
import { finishRefundRequest, startRefundRequest, useRefundRequest } from './refundRequests.js'
import list from './AdminReservationList.module.css'
import styles from './AdminRefundList.module.css'

const PATH = '/admin/refunds'
const PAGE_SIZE = 20
const REFUND = 'refund'

/** 탭과 쪽 번호를 주소에 두어 뒤로 가기에도 보던 목록을 유지한다. */
const refundPage = (status, page = 1) => linkWith(PATH, new URLSearchParams(), {
  status: status === 'DONE' ? status : undefined,
  page: page > 1 ? page : undefined,
})

/** 대기·완료 탭을 표시하고 탭을 바꾸면 첫 쪽으로 이동한다. */
export function AdminRefundList() {
  const [params] = useSearchParams()
  const status = params.get('status') === 'DONE' ? 'DONE' : 'PENDING'
  const page = Math.max(1, intParam(params, 'page') ?? 1)
  const { pendingId = null, result } = useRefundRequest(REFUND) ?? {}
  const [dismissed, setDismissed] = useState(null)

  /** 완료 요청과 재조회는 탭·쪽 이동으로 목록이 교체되어도 유지한다. */
  async function recordTransfer(id, request) {
    if (!startRefundRequest(REFUND, id)) return
    let feedback
    try {
      await completeAdminRefund(id, request)
      feedback = { tone: 'info', message: `환불 ${id}번의 이체 완료를 기록했습니다.` }
    } catch (failure) {
      if (failure.status === 400) throw failure
      const uncertain = ![401, 403, 404].includes(failure.status) && failure.code !== 'REFUND_INVALID_STATUS'
      feedback = {
        tone: 'error',
        message: uncertain
          ? `${failure.message} 완료 여부를 확인하려면 은행 거래내역과 최신 환불 목록을 대조해 주세요.`
          : failure.message,
      }
    } finally {
      finishRefundRequest(REFUND, feedback && { ...feedback, revision: (result?.revision ?? 0) + 1 })
    }
  }

  /** 일부 성공도 200이므로 환불 상태를 확인하고 모든 결과에서 목록을 다시 읽는다. */
  async function cancelCards(id) {
    if (!startRefundRequest(REFUND, id)) {
      return
    }
    setDismissed(result)
    let feedback
    try {
      const refund = await cancelAdminRefundCards(id)
      feedback = {
        tone: 'info',
        message: refund.status === 'DONE'
          ? `환불 ${id}번의 카드 취소가 끝나 환불 완료 탭으로 옮겼습니다.`
          : `환불 ${id}번에 끝나지 않은 카드 취소가 있습니다. 건별 상태를 확인해 주세요.`,
      }
    } catch (failure) {
      const uncertain = !failure.status || failure.status >= 500 || failure.code === 'INVALID_RESPONSE'
      feedback = {
        tone: 'error',
        message: uncertain
          ? `환불 ${id}번의 카드 취소 결과를 받지 못했습니다. 대기·완료 목록에서 결과를 확인해 주세요.`
          : failure.message,
      }
    } finally {
      finishRefundRequest(REFUND, { ...feedback, revision: (result?.revision ?? 0) + 1 })
    }
  }

  return (
    <div className={styles.page}>
      <h1 className={list.heading}>취소·환불</h1>
      <nav className={styles.tabs} aria-label="환불 상태">
        {Object.entries(REFUND_STATUS_LABEL).map(([code, label]) => (
          <Link key={code} to={refundPage(code)} aria-current={code === status ? 'true' : undefined}
            className={code === status ? list.primary : list.secondary} onClick={() => setDismissed(result)}>{label}</Link>
        ))}
      </nav>
      {status === 'PENDING' && <details className={styles.guide} open>
        <summary>무통장입금 이체 전 확인 사항</summary>
        <TransferGuidance />
      </details>}
      {result && result !== dismissed && <Notice tone={result.tone}>{result.message}</Notice>}
      <RefundResults key={`${status}:${page}:${result?.revision ?? 0}`} status={status} page={page}
        pendingId={pendingId} onTransfer={recordTransfer} onCancel={cancelCards} reloadAfterRequest={!!result} />
    </div>
  )
}

/** 새 요청 중에는 이전 목록을 숨기고, 비어 버린 쪽은 마지막 유효 쪽으로 이동한다. */
function RefundResults({ status, page, pendingId, onTransfer, onCancel, reloadAfterRequest }) {
  const [result, setResult] = useState(null)
  const [retry, setRetry] = useState(0)
  const [selected, setSelected] = useState(null)
  const navigate = useNavigate()

  /** 표시 중인 행을 내려 처리 단추가 최신 조회 전까지 다시 열리지 않게 한다. */
  function reload() {
    setResult(null)
    setRetry((count) => count + 1)
  }

  useEffect(() => {
    let ignore = false
    getAdminRefunds({ status, page: page - 1, size: PAGE_SIZE })
      .then((data) => {
        if (ignore) return
        if (reloadAfterRequest && data.content.length === 0 && page > 1) {
          navigate(refundPage(status, Math.max(1, Math.min(page - 1, data.page.totalPages))), { replace: true })
          return
        }
        setResult({ data })
      })
      .catch((error) => { if (!ignore) setResult({ error }) })
    return () => { ignore = true }
  }, [status, page, retry, reloadAfterRequest, navigate])

  if (!result) return <Loading text="환불 목록을 불러오는 중입니다…" />
  if (result.error) return <ErrorMessage error={result.error} onRetry={reload} />
  const { content, page: { totalElements, totalPages, number } } = result.data
  // mock 예약 변경은 탭의 sessionStorage에 저장되므로 같은 탭에서 상세를 연다.
  const openInNewTab = !isMocked('admin/refunds')

  return (
    <section aria-label="환불 조회 결과">
      <p className={list.total} role="status">모두 <strong className="num">{formatCount(totalElements)}</strong>건</p>
      <div className={list.tableBox} tabIndex={0} role="region" aria-label="환불 표, 가로 스크롤 가능">
        <table className={list.table}>
          <thead>
            <tr>
              <th scope="col">환불 번호</th>
              <th scope="col">예약번호</th>
              <th scope="col">사유 유형</th>
              <th scope="col" className={list.number}>받은 돈</th>
              <th scope="col" className={list.number}>수수료</th>
              <th scope="col" className={list.number}>환불액</th>
              <th scope="col">{status === 'DONE' ? '완료 기록 시각' : '환불 처리'}</th>
            </tr>
          </thead>
          <tbody>
            {content.length === 0 && <tr><td colSpan={7} className={list.empty}>
              {totalElements > 0 ? <>없는 쪽입니다. <Link to={refundPage(status)}>1쪽으로</Link></>
                : `${REFUND_STATUS_LABEL[status]} 건이 없습니다.`}
            </td></tr>}
            {content.map((row) => (
              <tr key={row.id}>
                <th scope="row" className="num">{row.id}</th>
                <td><Link className={list.link} to={`/admin/reservations/${row.reservationId}`}
                  target={openInNewTab ? '_blank' : undefined} rel={openInNewTab ? 'noopener noreferrer' : undefined}>
                  {row.reservationNo}{openInNewTab && ' (새 탭)'}
                </Link></td>
                <td>{REFUND_REASON_TYPE_LABEL[row.reasonType] ?? row.reasonType}</td>
                <td className={list.number}>{formatPrice(row.paidTotal)}</td>
                <td className={list.number}>{formatPrice(row.cancelFee)}</td>
                <td className={list.number}>{formatPrice(row.refundAmount)}</td>
                <td>
                  {status === 'DONE' && formatDateTime(row.refundedAt)}
                  {row.paymentMethod === 'CARD' && <AdminCardCancellations row={row} completed={status === 'DONE'}
                    pendingId={pendingId} onCancel={onCancel} onReload={reload} />}
                  {status === 'PENDING' && row.paymentMethod !== 'CARD' && (
                    <button type="button" className={list.secondary} aria-label={`환불 ${row.id}번 이체 확인`}
                      disabled={pendingId !== null} onClick={() => setSelected(row)}>
                      {pendingId === row.id ? '기록 중…' : '이체 확인'}
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <Pagination page={number + 1} totalPages={totalPages} toHref={(next) => refundPage(status, next)} />
      {selected && <RefundTransfer row={selected} onDismiss={() => setSelected(null)} onTransfer={onTransfer} />}
    </section>
  )
}
