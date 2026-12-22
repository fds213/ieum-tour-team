// A-22 출발일 일괄 등록(관리자). 명세: docs/api/product.md 「A-22 출발일 일괄 등록」, 설계: docs/ui/admin.md A-22
import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { createAdminDeparturesBulk, getAdminDepartures, getAdminProductForEdit } from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { addDays, dayOfWeek, koreaIso } from '../../../utils/dates.js'
import { formatDateTime, formatPrice, formatShortDate } from '../../../utils/format.js'
import { intParam } from '../../../utils/query.js'
import styles from './AdminDepartureBulk.module.css'
import formStyles from './AdminProductForm.module.css'
import listStyles from './AdminProductList.module.css'

/*
 * /admin/departures/bulk?productId=3 — 상품은 출발일 목록에서 골라 온다(A-21 등록과 같다).
 * 「미리 보기」를 누를 때마다 줄과 새 요청 키를 만든다. 같은 미리 보기의 「등록」 재시도는 같은 키로 보내 한 번만 만든다.
 * 줄에서는 넣을지와 성인가만 고친다. 다른 칸을 바꾸려면 공통 값을 고쳐 미리 보기를 다시 만든다.
 */

const LIST_PATH = '/admin/departures'
const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토']
const MAX_ROWS = 366

// 출발일 일괄 등록 화면 — 상품(일수·기본 인원)을 읽고 양식을 그린다
function AdminDepartureBulk() {
  const [searchParams] = useSearchParams()
  const productId = intParam(searchParams, 'productId')
  const [product, setProduct] = useState(null)
  const [loadError, setLoadError] = useState(null)

  // 상품의 일수(귀국일 계산)와 기본 인원(처음 값)
  useEffect(() => {
    if (productId == null) return undefined
    let ignore = false
    getAdminProductForEdit(productId)
      .then((p) => {
        if (!ignore) setProduct(p)
      })
      .catch((e) => {
        if (!ignore) setLoadError(e)
      })
    return () => {
      ignore = true
    }
  }, [productId])

  if (productId == null) {
    return (
      <Notice>
        상품을 먼저 고르세요. <Link to={LIST_PATH}>출발일 목록으로</Link>
      </Notice>
    )
  }
  if (loadError) return <ErrorMessage error={loadError} />
  if (!product) return <Loading />
  return <BulkEditor product={product} />
}

/** 공통 값 양식 + 미리 보기 + 등록 */
function BulkEditor({ product }) {
  const navigate = useNavigate()
  const [preview, setPreview] = useState(null) // { requestId, firstMonth, common, rows }
  const [message, setMessage] = useState(null) // { text, mismatch }
  const [rowErrors, setRowErrors] = useState({}) // 출발일 → 이유들
  const [busy, setBusy] = useState(false)
  const listLink = `${LIST_PATH}?productId=${product.id}`

  // 「미리 보기」: 기간·요일로 날짜를 뽑고, 그 달들의 기존 출발건을 읽어 이미 있는 날짜는 뺀 채로 둔다
  async function handlePreview(event) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const from = form.get('from')
    const to = form.get('to')
    const weekdays = form.getAll('weekday').map(Number)
    setPreview(null) // 새 미리 보기가 다 만들어지기 전에는 등록할 수 없다 — 예전 공통 값(openNow 등)이 나가지 않게
    setMessage(null)
    setRowErrors({})
    if (!from || !to || to < from) return setMessage({ text: '기간을 시작일 ~ 종료일 순서로 넣어 주세요.' })
    if (weekdays.length === 0) return setMessage({ text: '요일을 하나 이상 고르세요.' })
    const dates = []
    for (let date = from; date <= to && dates.length <= MAX_ROWS; date = addDays(date, 1)) {
      if (weekdays.includes(dayOfWeek(date))) dates.push(date)
    }
    if (dates.length === 0) return setMessage({ text: '기간 안에 고른 요일이 없습니다.' })
    if (dates.length > MAX_ROWS) return setMessage({ text: `한 번에 ${MAX_ROWS}건까지 등록할 수 있습니다. 기간을 나눠 주세요.` })

    setBusy(true)
    try {
      const months = [...new Set(dates.map((d) => d.slice(0, 7)))]
      const lists = await Promise.all(months.map((month) => getAdminDepartures({ productId: product.id, month })))
      const existing = new Set(lists.flat().map((d) => d.departureDate))
      const common = toCommon(form)
      setPreview({
        requestId: crypto.randomUUID(),
        firstMonth: null, // 결과를 모른 채 끝난 첫 시도의 첫 줄 달. 줄을 바꿔 다시 보내도 409 안내가 그 달을 연다
        common,
        rows: dates.map((date) => ({
          departureDate: date,
          returnDate: addDays(date, product.days - 1),
          adultPrice: common.prices.ADULT,
          exists: existing.has(date),
          include: !existing.has(date),
        })),
      })
    } catch (e) {
      setMessage({ text: e.message })
    } finally {
      setBusy(false)
    }
  }

  // 줄 하나 고치기(넣을지·성인가)
  const updateRow = (date, changes) =>
    setPreview((p) => ({ ...p, rows: p.rows.map((r) => (r.departureDate === date ? { ...r, ...changes } : r)) }))

  // 「N건 등록」: 고른 줄만 같은 요청 키로 보낸다. 칸 오류는 보낸 줄 번호를 출발일로 바꿔 그 줄에 붙인다
  async function handleSubmit() {
    if (!preview || busy) return
    const sent = preview.rows.filter((r) => r.include)
    if (sent.length === 0) return
    const firstMonth = preview.firstMonth ?? sent[0].departureDate.slice(0, 7)
    setBusy(true)
    setMessage(null)
    setRowErrors({})
    try {
      await createAdminDeparturesBulk({
        requestId: preview.requestId,
        productId: product.id,
        openNow: preview.common.openNow,
        departures: sent.map((r) => toDeparture(preview.common, r)),
      })
      navigate(`${listLink}&month=${sent[0].departureDate.slice(0, 7)}`)
    } catch (e) {
      const byRow = {}
      const others = []
      for (const { field, reason } of e.fieldErrors ?? []) {
        const row = sent[Number(/^departures\[(\d+)\]/.exec(field)?.[1])]
        if (row) byRow[row.departureDate] = [...(byRow[row.departureDate] ?? []), reason]
        else others.push(reason)
      }
      setRowErrors(byRow)
      // 4xx는 저장하지 않고 거절한 것이다. 응답이 끊기거나 5xx면 저장됐을 수 있어 그 달을 기억한다
      const unknownResult = !(e.status >= 400 && e.status < 500)
      if (unknownResult && !preview.firstMonth) setPreview((p) => ({ ...p, firstMonth }))
      setMessage({
        text: [e.message, ...others].join(' '),
        mismatch: e.code === 'DEPARTURE_BULK_REQUEST_MISMATCH',
        month: firstMonth, // 409 안내 링크는 결과를 모른 첫 시도의 첫 줄 달을 연다
      })
      setBusy(false)
    }
  }

  const count = preview?.rows.filter((r) => r.include).length ?? 0
  const now = koreaIso()

  return (
    <section aria-labelledby="bulk-title">
      <header className={listStyles.header}>
        <div>
          <Link to={listLink} className={formStyles.backLink}>
            ← 출발일 목록
          </Link>
          <h1 id="bulk-title">
            출발일 일괄 등록 — {product.productCode} · {product.name}
          </h1>
          <p>성수기·비수기는 기간을 나눠 따로 등록합니다. 귀국일은 상품 일수({product.days}일)로 채웁니다.</p>
        </div>
      </header>

      {message && (
        <Notice>
          {message.mismatch
            ? '처음 등록이 이미 저장됐을 수 있습니다. 출발일 목록에서 먼저 확인해 주세요. 다시 등록하려면 미리 보기를 새로 만드세요. '
            : `${message.text} `}
          {message.mismatch && <Link to={`${listLink}&month=${message.month}`}>출발일 목록으로</Link>}
        </Notice>
      )}

      <div className={styles.layout}>
        {/* 기간·요일·공통 값을 바꾸면 미리 보기를 지운다 — 다시 「미리 보기」를 눌러야 등록할 수 있다 */}
        <form className={formStyles.card} onSubmit={handlePreview} onChange={() => setPreview(null)}>
          <fieldset className={formStyles.fields} disabled={busy}>
            <div className={`${formStyles.details} ${styles.details}`}>
              <Field id="bulk-from" label="시작일" required>
                <TextInput id="bulk-from" name="from" type="date" required />
              </Field>
              <Field id="bulk-to" label="종료일" required>
                <TextInput id="bulk-to" name="to" type="date" required />
              </Field>
            </div>
            <fieldset className={styles.weekdays}>
              <legend>요일</legend>
              {WEEKDAYS.map((label, i) => (
                <label key={label} className={styles.check}>
                  <input type="checkbox" name="weekday" value={i} /> {label}
                </label>
              ))}
            </fieldset>
            <div className={`${formStyles.details} ${styles.details}`}>
              {input('minPax', '최소 인원', { type: 'number', min: 1, step: 1, required: true, defaultValue: product.defaultMinPax })}
              {input('maxPax', '최대 인원', { type: 'number', min: 1, step: 1, hint: '비우면 제한 없음', defaultValue: product.defaultMaxPax ?? '' })}
              {input('ADULT', '성인가', { type: 'number', min: 0, step: 1, required: true })}
              {input('CHILD', '아동가', { type: 'number', min: 0, step: 1, hint: '비우면 고를 수 없음' })}
              {input('INFANT', '유아가', { type: 'number', min: 0, step: 1, hint: '비우면 고를 수 없음' })}
              {input('startTime', '시작 시각', { type: 'time' })}
              {input('departurePlace', '출발지', { maxLength: 100 })}
              {input('flightInfo', '항공편', { maxLength: 300, placeholder: '예: 김포 07:30 → 제주 08:40' })}
            </div>
            {input('bookingDeadline', '예약 마감 일시', { type: 'datetime-local', hint: '비우면 줄마다 출발 3일 전 23:59:59' })}
            <label className={styles.check}>
              <input type="checkbox" name="openNow" /> 바로 모객 시작 — 끄면 모두 준비중, 켜면 모두 모객중으로 등록
            </label>
            <div className={formStyles.footer}>
              <button type="submit" className={listStyles.secondary}>
                {busy && !preview ? '읽는 중…' : '미리 보기'}
              </button>
            </div>
          </fieldset>
        </form>

        <div className={styles.preview}>
          {!preview ? (
            <p className={listStyles.sub}>
              기간·요일·공통 값을 넣고 「미리 보기」를 누르면 만들어질 출발건이 보입니다. 값을 바꾸면 미리 보기를 다시 만듭니다.
            </p>
          ) : (
            <>
              <h2>
                만들어질 출발건 — {preview.rows.length}건 중 {count}건 ({preview.common.openNow ? '모객중' : '준비중'}으로)
              </h2>
              <div className={listStyles.tableBox}>
                <table className={listStyles.table}>
                  <thead>
                    <tr>
                      <th scope="col">넣기</th>
                      <th scope="col">출발일</th>
                      <th scope="col">귀국일</th>
                      <th scope="col" className={listStyles.right}>성인가</th>
                      <th scope="col">최소 / 최대</th>
                      <th scope="col">예약 마감</th>
                      <th scope="col">비고</th>
                    </tr>
                  </thead>
                  <tbody>
                    {preview.rows.map((r) => {
                      const deadline = preview.common.bookingDeadline ?? `${addDays(r.departureDate, -3)}T23:59:59+09:00`
                      const errors = rowErrors[r.departureDate]
                      return (
                        <tr key={r.departureDate} className={r.include ? undefined : styles.skipped}>
                          <td>
                            <input
                              type="checkbox"
                              checked={r.include}
                              aria-label={`${r.departureDate} 넣기`}
                              disabled={busy}
                              onChange={(e) => updateRow(r.departureDate, { include: e.target.checked })}
                            />
                          </td>
                          <td className="num">{formatShortDate(r.departureDate)}</td>
                          <td className="num">{formatShortDate(r.returnDate)}</td>
                          <td className={listStyles.right}>
                            <input
                              type="number"
                              min={0}
                              step={1}
                              className={`${styles.priceInput} num`}
                              aria-label={`${r.departureDate} 성인가`}
                              value={r.adultPrice ?? ''}
                              disabled={busy || !r.include}
                              onChange={(e) => updateRow(r.departureDate, { adultPrice: e.target.value === '' ? null : Number(e.target.value) })}
                            />
                          </td>
                          <td className="num">
                            {preview.common.minPax} / {preview.common.maxPax ?? '제한 없음'}
                          </td>
                          <td className="num">{formatDateTime(deadline)}</td>
                          <td>
                            {r.exists && <span className={listStyles.sub}>이미 있음 </span>}
                            {r.adultPrice !== preview.common.prices.ADULT && <span className={listStyles.sub}>고침 </span>}
                            {deadline < now && <span className={styles.warn}>마감 지남 — 모객을 시작해도 신청할 수 없음 </span>}
                            {errors && <span className={styles.error}>{errors.join(' ')}</span>}
                          </td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>
              <div className={styles.submitRow}>
                <button type="button" className={listStyles.primary} disabled={busy || count === 0} onClick={handleSubmit}>
                  {busy ? '등록 중…' : `${count}건 등록`}
                </button>
              </div>
              <p className={listStyles.sub}>
                성인가 {formatPrice(preview.common.prices.ADULT)} 기준. 다른 칸을 바꾸려면 공통 값을 고쳐 다시 미리 보기를 누르세요.
              </p>
            </>
          )}
        </div>
      </div>
    </section>
  )
}

/** 이름표 있는 입력 칸 하나 */
function input(name, label, { hint, ...props }) {
  const id = `bulk-${name}`
  return (
    <Field key={name} id={id} label={label} required={props.required} hint={hint}>
      <TextInput id={id} name={name} {...props} />
    </Field>
  )
}

/** 양식 → 공통 값. 빈 글은 null, 가격은 연령별 숫자(비우면 null) */
function toCommon(form) {
  const text = (name) => form.get(name)?.trim() || null
  const number = (name) => (form.get(name) === '' ? null : Number(form.get(name)))
  const deadline = text('bookingDeadline')
  return {
    minPax: number('minPax'),
    maxPax: number('maxPax'),
    startTime: text('startTime'),
    departurePlace: text('departurePlace'),
    flightInfo: text('flightInfo'),
    // datetime-local 은 분까지·시각대 없음 — 한국 시간 0초로 붙인다
    bookingDeadline: deadline ? `${deadline}:00+09:00` : null,
    openNow: form.get('openNow') === 'on',
    prices: { ADULT: number('ADULT'), CHILD: number('CHILD'), INFANT: number('INFANT') },
  }
}

/** 공통 값 + 줄 → departures[] 한 줄(A-21 등록 모양에서 productId 뺀 것). 가격은 ADULT·CHILD·INFANT 순, 비운 연령은 뺀다 */
function toDeparture(common, row) {
  const prices = { ...common.prices, ADULT: row.adultPrice }
  return {
    departureCode: null,
    departureDate: row.departureDate,
    returnDate: row.returnDate,
    startTime: common.startTime,
    departurePlace: common.departurePlace,
    flightInfo: common.flightInfo,
    minPax: common.minPax,
    maxPax: common.maxPax,
    bookingDeadline: common.bookingDeadline,
    adminNote: null,
    prices: ['ADULT', 'CHILD', 'INFANT']
      .filter((ageType) => prices[ageType] != null)
      .map((ageType) => ({ ageType, price: prices[ageType], listPrice: null, ageRuleText: null })),
  }
}

export { AdminDepartureBulk }
