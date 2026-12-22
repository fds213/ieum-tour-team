// A-23 출발건 상세·명단(관리자), A-25 명단 파일 받기. 명세: docs/api/product.md 「A-21 출발건 하나」·「A-23 출발건 명단·합계」·「A-23 출발건 예약 목록」·「A-25 명단 파일 받기」
import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  changeAdminDepartureStatus,
  downloadAdminDepartureRosterFile,
  getAdminDeparture,
  getAdminDepartureReservations,
  getAdminDepartureRoster,
} from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Notice } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { Pagination } from '../../../components/Pagination.jsx'
import { koreaToday } from '../../../utils/dates.js'
import { formatBirthDate, formatCount, formatDate, formatDateTime, formatPrice } from '../../../utils/format.js'
import {
  ADMIN_DEPARTURE_STATUS_LABEL,
  AGE_TYPE_LABEL,
  GENDER_LABEL,
  PAYMENT_STATUS_LABEL,
  RESERVATION_STATUS_LABEL,
} from '../../../utils/labels.js'
import { useMountedRef } from '../../../utils/mounted.js'
import { intParam, linkWith } from '../../../utils/query.js'
import {
  adultPriceOf,
  generalPaidAmount,
  shouldIgnoreRowClick,
  statusChangeConfirmMessage,
} from './departureDetail.js'
import { STATUS_ACTIONS } from './departureStatus.js'
import { DepartureCancelDialog } from './DepartureCancelDialog.jsx'
import styles from './AdminDepartureDetail.module.css'
import listStyles from './AdminProductList.module.css'

/*
 * /admin/departures/:id?page=2 — 예약 목록의 쪽은 화면 주소에서 1부터 센다(API는 0부터).
 * 출발건 칸은 A-21 출발건 하나, 명단·합계는 /roster, 예약 목록은 /reservations 로 따로 읽는다. 쪽을 바꿔도 명단·합계는 그대로다.
 * 행사취소(A-24)는 이 화면 위에 뜨는 창(DepartureCancelDialog)에서 한다.
 */

const PAGE_SIZE = 20

// 임시 링크는 바로 지우고, 브라우저가 저장을 시작할 시간을 주려고 파일 주소는 10초 뒤에 해제한다.
function saveFile({ blob, filename }) {
  const link = document.createElement('a')
  const url = URL.createObjectURL(blob)
  try {
    link.href = url
    link.download = filename
    document.body.append(link)
    link.click()
  } finally {
    link.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 10_000)
  }
}

// 출발건이 바뀌면 이전 화면을 닫아 늦게 도착한 명단 파일 응답을 무시한다.
function AdminDepartureDetail() {
  const { id } = useParams()
  return <DepartureDetail key={id} id={id} />
}

// 출발건·명단을 읽고, 예약 목록은 쪽마다 읽는다.
function DepartureDetail({ id }) {
  const mounted = useMountedRef()
  const [searchParams] = useSearchParams()
  const page = Math.max(intParam(searchParams, 'page') ?? 1, 1)
  const [head, setHead] = useState({ key: null, departure: null, roster: null, error: null })
  const [list, setList] = useState({ key: null, data: null, error: null })
  const [reload, setReload] = useState(0)
  const [busy, setBusy] = useState(false)
  const [showDownload, setShowDownload] = useState(false)
  const [downloading, setDownloading] = useState(false)
  const [message, setMessage] = useState('')
  const [done, setDone] = useState('') // 행사취소 결과
  const [cancelling, setCancelling] = useState(false) // 행사취소 창을 열었다
  const navigate = useNavigate()

  const headKey = `${id}|${reload}`
  const listKey = `${id}|${page}|${reload}`

  // 출발건 칸과 명단·합계(쪽과 상관없다)
  useEffect(() => {
    let ignore = false
    Promise.all([getAdminDeparture(id), getAdminDepartureRoster(id)])
      .then(([departure, roster]) => {
        if (!ignore) setHead({ key: headKey, departure, roster, error: null })
      })
      .catch((e) => {
        if (!ignore) setHead({ key: headKey, departure: null, roster: null, error: e })
      })
    return () => {
      ignore = true
    }
  }, [id, headKey])

  // 예약 목록 한 쪽
  useEffect(() => {
    let ignore = false
    getAdminDepartureReservations(id, { page: page - 1, size: PAGE_SIZE })
      .then((data) => {
        if (!ignore) setList({ key: listKey, data, error: null })
      })
      .catch((e) => {
        if (!ignore) setList({ key: listKey, data: null, error: e })
      })
    return () => {
      ignore = true
    }
  }, [id, page, listKey])

  // 상태 바꾸기: 출발일과 바뀔 상태를 확인한 뒤 보내고, 끝나면(실패해도) 다시 읽는다
  async function handleStatus(status) {
    if (!window.confirm(statusChangeConfirmMessage(head.departure.departureDate, status))) return
    setBusy(true)
    setMessage('')
    try {
      await changeAdminDepartureStatus(id, { fromStatus: head.departure.status, status })
    } catch (e) {
      setMessage(e.message)
    } finally {
      setBusy(false)
      setReload((n) => n + 1)
    }
  }

  // 없는 출발건(404)은 다시 시도해도 같으니 목록(A-20)으로 돌려보낸다(명세 오류 표)
  if (head.key === headKey && head.error?.status === 404) {
    return (
      <div>
        <ErrorMessage error={head.error} />
        <p className={styles.goBack}>
          <Link to="/admin/departures" className={listStyles.secondary}>
            출발일 목록으로
          </Link>
        </p>
      </div>
    )
  }
  if (head.key === headKey && head.error) return <ErrorMessage error={head.error} onRetry={() => setReload((n) => n + 1)} />
  if (head.key !== headKey && !head.departure) return <Loading />

  const { departure: d, roster } = head
  const { summary } = roster
  // 서버는 출발일이 지난 출발건의 상태 바꾸기·수정을 막는다(409) — 한국 날짜로 어제까지는 단추를 숨긴다
  const open = d.departureDate >= koreaToday()
  const editable = open && !['CANCELLED', 'DEPARTED'].includes(d.status)
  const statusActions = open ? (STATUS_ACTIONS[d.status] ?? []) : []
  const generalPaid = generalPaidAmount(summary)
  const adultPrice = adultPriceOf(d)
  const transportText = [d.startTime && `${d.startTime.slice(0, 5)} 시작`, d.departurePlace, d.flightInfo]
    .filter(Boolean)
    .join(' · ')
  const listLink = `/admin/departures?productId=${d.productId}&month=${d.departureDate.slice(0, 7)}`
  const productEditLink = `/admin/products/${d.productId}/edit`
  const reservations = list.key === listKey ? list.data : null
  const listError = list.key === listKey ? list.error : null

  // 여행자가 없어도 칸 이름과 출발 정보를 받을 수 있다.
  async function handleDownload(event) {
    event.preventDefault()
    const format = new FormData(event.currentTarget).get('format')
    setDownloading(true)
    setMessage('')
    try {
      const file = await downloadAdminDepartureRosterFile(d.id, format)
      if (!mounted.current) return
      saveFile(file)
      setShowDownload(false)
    } catch (e) {
      if (!mounted.current) return
      if (e.code === 'DEPARTURE_NOT_FOUND') navigate(listLink, { replace: true })
      else setMessage(e.message)
    } finally {
      if (mounted.current) setDownloading(false)
    }
  }

  return (
    <div>
      <div className={`${listStyles.header} ${styles.header} ${styles.noPrint}`}>
        <div className={styles.titleBlock}>
          <p className={styles.breadcrumb}>
            <Link to={listLink} className={styles.inlineLink}>
              출발일
            </Link>{' '}
            › 상세
          </p>
          <div className={styles.titleRow}>
            <h1>
              {d.productName} · <span className="num">{formatDate(d.departureDate)}</span>
            </h1>
            <StatusBadge code={d.status} labels={ADMIN_DEPARTURE_STATUS_LABEL} />
          </div>
          <p className={styles.titleMeta}>
            <Link to={productEditLink} className={styles.inlineLink}>
              상품 수정
            </Link>
            {d.productCode && <span className="num">상품코드 {d.productCode}</span>}
          </p>
        </div>
        <div className={styles.actionBar}>
          {statusActions.length > 0 && (
            <div className={styles.statusActions} role="group" aria-label="출발건 상태 변경">
              {statusActions.map(({ status, label }) => (
                <button
                  key={status}
                  type="button"
                  className={`${styles.statusButton} ${status === 'CLOSED' ? styles.statusClose : styles.statusAdvance}`}
                  disabled={busy}
                  onClick={() => handleStatus(status)}
                >
                  {label}
                </button>
              ))}
            </div>
          )}
          <div className={styles.utilityActions} role="group" aria-label="출발건 관리">
            <button
              type="button"
              className={listStyles.secondary}
              onClick={() => window.print()}
              disabled={roster.travelers.length === 0}
            >
              명단 인쇄
            </button>
            <button
              type="button"
              className={listStyles.secondary}
              aria-expanded={showDownload}
              aria-controls="roster-download"
              disabled={downloading || head.key !== headKey}
              onClick={() => setShowDownload(!showDownload)}
            >
              명단 받기
            </button>
            {editable && (
              <Link to={`/admin/departures/${d.id}/edit`} className={listStyles.secondary}>
                수정
              </Link>
            )}
            {/* 행사취소도 수정과 같이 준비중·모객중·출발확정·마감, 출발 당일까지(명세 A-24) */}
            {editable && (
              <button
                type="button"
                className={styles.danger}
                disabled={busy}
                onClick={() => {
                  setDone('')
                  setMessage('')
                  setCancelling(true)
                }}
              >
                행사취소
              </button>
            )}
          </div>
        </div>
      </div>

      {showDownload && (
        <form id="roster-download" className={`${styles.download} ${styles.noPrint}`} onSubmit={handleDownload}>
          <label htmlFor="roster-format">파일 형식</label>
          <select
            id="roster-format"
            name="format"
            defaultValue="xlsx"
            className={listStyles.secondary}
            aria-describedby="roster-hint"
            disabled={downloading}
          >
            <option value="xlsx">엑셀 (.xlsx)</option>
            <option value="csv">CSV</option>
          </select>
          <button type="submit" className={listStyles.primary} disabled={downloading || head.key !== headKey}>
            {downloading ? '받는 중…' : '파일 받기'}
          </button>
          <span id="roster-hint">객실을 적어 다시 보낼 파일은 엑셀을 쓰세요. CSV는 읽거나 다른 프로그램에 넣을 때만 쓰세요.</span>
        </form>
      )}

      {message && (
        <div className={`${styles.resultNotice} ${styles.noPrint}`}>
          <Notice>{message}</Notice>
        </div>
      )}
      {done && (
        <div className={`${styles.resultNotice} ${styles.noPrint}`}>
          <Notice tone="info">{done}</Notice>
        </div>
      )}

      {cancelling && (
        <DepartureCancelDialog
          departure={d}
          summary={summary}
          onClose={() => setCancelling(false)}
          onDone={({ cancelledReservationCount, pendingRefundCount }) => {
            setCancelling(false)
            setDone(`행사취소했습니다. 예약 ${cancelledReservationCount}건을 취소했고 환불 대기 ${pendingRefundCount}건을 만들었습니다. 고객에게 연락해 주세요.`)
            setReload((n) => n + 1)
          }}
          onConflict={(text) => {
            setCancelling(false)
            setMessage(text)
            setReload((n) => n + 1)
          }}
          onReload={() => setReload((n) => n + 1)}
          onNotFound={() => navigate('/admin/departures')}
        />
      )}

      <section className={`${styles.summary} ${styles.noPrint}`} aria-label="요약">
        <div className={styles.summaryGroup}>
          <h2 className={styles.summaryTitle}>일정</h2>
          <dl className={styles.summaryList}>
            <div className={styles.summaryItem}>
              <dt>여행 기간</dt>
              <dd className="num">
                {formatDate(d.departureDate)} – {formatDate(d.returnDate)}
              </dd>
            </div>
            {transportText && (
              <div className={styles.summaryItem}>
                <dt>출발·교통</dt>
                <dd>{transportText}</dd>
              </div>
            )}
            <div className={styles.summaryItem}>
              <dt>출발 코드</dt>
              <dd className="num">{d.departureCode || '—'}</dd>
            </div>
            <div className={styles.summaryItem}>
              <dt>예약 마감</dt>
              <dd className="num">{d.bookingDeadline ? formatDateTime(d.bookingDeadline) : '출발 전날까지'}</dd>
            </div>
          </dl>
        </div>

        <div className={styles.summaryGroup}>
          <h2 className={styles.summaryTitle}>인원</h2>
          <p className={`${styles.paxNumbers} num`}>
            예약 <strong>{formatCount(d.reservedPax)}명</strong> / 최소 {formatCount(d.minPax)}명 / 최대{' '}
            {d.maxPax != null ? `${formatCount(d.maxPax)}명` : '제한 없음'}
          </p>
          <div className={styles.paxBarBlock}>
            {d.maxPax != null && <PaxBar reserved={d.reservedPax} min={d.minPax} max={d.maxPax} />}
            <p className={styles.barLegend}>
              {d.maxPax != null && <span className={styles.barLegendMark} aria-hidden="true" />}
              <span>
                {d.maxPax != null
                  ? `빨간 선: 최소 출발 인원 (${formatCount(d.minPax)}명)`
                  : `최소 출발 인원: ${formatCount(d.minPax)}명 (최대 인원 제한 없음)`}
              </span>
            </p>
          </div>
        </div>

        <div className={styles.summaryGroup}>
          <h2 className={styles.summaryTitle}>금액</h2>
          <dl className={styles.summaryList}>
            <div className={styles.summaryItem}>
              <dt>성인 1인</dt>
              <dd className="num">{adultPrice != null ? formatPrice(adultPrice) : '—'}</dd>
            </div>
            <div className={styles.summaryItem}>
              <dt>예약 총액</dt>
              <dd className="num">{formatPrice(summary.totalAmount)}</dd>
            </div>
            <div className={styles.summaryItem}>
              <dt>일반 입금</dt>
              <dd className="num">
                <strong>{formatPrice(generalPaid)}</strong>
                <span className={styles.amountNote}> (예약 총액 대비)</span>
              </dd>
            </div>
            <div className={styles.summaryItem}>
              <dt>추가요금</dt>
              <dd className="num">
                {formatPrice(summary.extraPaidAmount)}
                <span className={styles.amountNote}> (총액 외 별도)</span>
              </dd>
            </div>
          </dl>
        </div>
      </section>

      <section className={`${styles.section} ${styles.noPrint}`}>
        <div className={styles.sectionHeader}>
          <h2>예약 목록</h2>
          <p className={styles.sectionMeta}>
            <span>
              전체{' '}
              <strong className="num">
                {listError ? '—' : reservations ? `${formatCount(reservations.page.totalElements)}건` : '불러오는 중'}
              </strong>
            </span>
            <span>
              활성{' '}
              <strong className="num">
                {formatCount(summary.reservationCount)}건 · {formatCount(summary.travelerCount)}명
              </strong>
            </span>
          </p>
        </div>
        {listError ? (
          <ErrorMessage error={listError} onRetry={() => setReload((n) => n + 1)} />
        ) : !reservations ? (
          <Loading />
        ) : (
          <>
            <ReservationTable rows={reservations.content} />
            <Pagination
              page={reservations.page.number + 1}
              totalPages={reservations.page.totalPages}
              toHref={(n) => linkWith(`/admin/departures/${d.id}`, searchParams, { page: n })}
            />
          </>
        )}
      </section>

      <section className={`${styles.section} ${styles.printArea}`}>
        <div className={styles.sectionHeader}>
          <h2>여행자 명단</h2>
          <p className={styles.printTitle}>
            {d.productName} · <span className="num">{formatDate(d.departureDate)}</span>
          </p>
          <p className={styles.sectionMeta}>
            <span>
              명단 인원 <strong className="num">{formatCount(summary.travelerCount)}명</strong>
            </span>
            <span>취소완료·예약불가 제외</span>
          </p>
        </div>
        <TravelerTable travelers={roster.travelers} />
      </section>
    </div>
  )
}

// 출발건·예약·결제 상태를 색과 한글 이름이 있는 배지로 표시한다
function StatusBadge({ code, labels }) {
  return <span className={`${styles.badge} ${styles[code] ?? ''}`}>{labels[code] ?? code}</span>
}

/** 예약/최대 막대. 빨간 줄이 최소 인원 자리 */
function PaxBar({ reserved, min, max }) {
  const percent = (n) => `${Math.min((n / max) * 100, 100)}%`
  return (
    <span className={styles.bar} role="img" aria-label={`예약 ${reserved}명, 최소 ${min}명, 최대 ${max}명`}>
      <span className={styles.barFill} style={{ width: percent(reserved), display: 'block' }} />
      <span className={styles.barMin} style={{ left: percent(min) }} />
    </span>
  )
}

/** 예약 목록 표. 행 아무 곳이나 누르면 예약 상세(A-31)로 이동한다 */
function ReservationTable({ rows }) {
  const navigate = useNavigate()

  // 행의 아무 곳이나 누르면 예약 상세로 간다. 링크·단추 클릭이나 글자 선택은 그대로 둔다(키보드는 예약번호 링크)
  function openReservation(event, reservationId) {
    if (shouldIgnoreRowClick(event.target, window.getSelection()?.toString())) return
    navigate(`/admin/reservations/${reservationId}`)
  }

  return (
    <div className={listStyles.tableBox}>
      <table className={`${listStyles.table} ${styles.reservationTable}`}>
        <thead>
          <tr>
            <th scope="col">예약번호</th>
            <th scope="col">신청</th>
            <th scope="col">예약자</th>
            <th scope="col">휴대폰</th>
            <th scope="col" className={listStyles.right}>
              인원
            </th>
            <th scope="col">예약상태</th>
            <th scope="col">결제상태</th>
            <th scope="col" className={listStyles.right}>
              총액
            </th>
            <th scope="col" className={listStyles.right}>
              입금
            </th>
          </tr>
        </thead>
        <tbody>
          {rows.length === 0 && (
            <tr>
              <td colSpan={9} className={listStyles.empty}>
                이 출발건에는 예약이 없습니다.
              </td>
            </tr>
          )}
          {rows.map((r) => (
            <tr key={r.id} className={listStyles.clickable} onClick={(event) => openReservation(event, r.id)}>
              <td className="num">
                <Link to={`/admin/reservations/${r.id}`} className={styles.reservationLink}>
                  {r.reservationNo}
                </Link>
              </td>
              <td className={`${styles.dateTimeCell} num`}>{formatDateTime(r.requestedAt)}</td>
              <td className={styles.bookerCell}>{r.bookerName}</td>
              <td className="num">{r.bookerPhone}</td>
              <td className={`${listStyles.right} num`}>{r.paxAdult + r.paxChild + r.paxInfant}</td>
              <td className={styles.statusCell}>
                <StatusBadge code={r.status} labels={RESERVATION_STATUS_LABEL} />
              </td>
              <td className={styles.statusCell}>
                <StatusBadge code={r.paymentStatus} labels={PAYMENT_STATUS_LABEL} />
              </td>
              <td className={`${listStyles.right} num`}>{formatPrice(r.totalAmount)}</td>
              <td className={`${listStyles.right} ${styles.amountCell} num`}>
                <span>{formatPrice(r.paidAmount)}</span>
                {r.extraPaidAmount > 0 && (
                  <span className={styles.extraPaidSub}>추가 {formatPrice(r.extraPaidAmount)} 포함</span>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/** 여행자 명단 표(인쇄 대상) */
function TravelerTable({ travelers }) {
  return (
    <div className={`${listStyles.tableBox} ${styles.printTableBox}`}>
      <table className={`${listStyles.table} ${styles.travelerTable}`}>
        <thead>
          <tr>
            <th scope="col">#</th>
            <th scope="col">이름</th>
            <th scope="col">연령</th>
            <th scope="col">생년월일</th>
            <th scope="col">성별</th>
            <th scope="col">예약번호</th>
          </tr>
        </thead>
        <tbody>
          {travelers.length === 0 && (
            <tr>
              <td colSpan={6} className={listStyles.empty}>
                명단에 올릴 여행자가 없습니다.
              </td>
            </tr>
          )}
          {travelers.map((t, i) => (
            <tr key={`${t.reservationId}-${i}`}>
              <td className="num">{i + 1}</td>
              <td className={styles.travelerName}>{t.name}</td>
              <td>{AGE_TYPE_LABEL[t.ageType] ?? t.ageType}</td>
              <td className="num">{t.birthDate ? formatBirthDate(t.birthDate) : '—'}</td>
              <td>{GENDER_LABEL[t.gender] ?? t.gender}</td>
              <td className="num">
                <Link to={`/admin/reservations/${t.reservationId}`} className={`${styles.reservationLink} ${styles.screenOnly}`}>
                  {t.reservationNo}
                </Link>
                <span className={styles.printOnly}>{t.reservationNo}</span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

export { AdminDepartureDetail, PaxBar, ReservationTable, StatusBadge, TravelerTable }
