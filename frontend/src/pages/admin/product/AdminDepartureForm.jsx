// A-21 출발일 등록·수정(관리자). 명세: docs/api/product.md 「A-21 출발건 하나」·「A-21 출발일 등록」·「A-21 출발일 수정」
import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  createAdminDeparture,
  getAdminDeparture,
  getAdminProductForEdit,
  updateAdminDeparture,
} from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Field, Notice, TextArea, TextInput } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { ADMIN_DEPARTURE_STATUS_LABEL, AGE_TYPE_LABEL } from '../../../utils/labels.js'
import { intParam } from '../../../utils/query.js'
import styles from './AdminProductForm.module.css'
import listStyles from './AdminProductList.module.css'

/*
 * 등록: /admin/departures/new?productId=3 — 최소·최대 인원 칸은 상품의 기본 인원으로 채운다. 첫 상태는 언제나 준비중이고,
 *   모객은 목록(A-20)의 「모객 시작」으로 연다(명세 — ui/admin.md 의 등록 상태 칸은 쓰지 않는다).
 * 수정: /admin/departures/:id/edit — 상태는 보이기만 한다. 가격은 통째로 바꾼다(비운 연령은 지운다).
 */

const LIST_PATH = '/admin/departures'
const AGE_TYPES = Object.keys(AGE_TYPE_LABEL) // ADULT, CHILD, INFANT

// 출발일 등록·수정 화면 — 읽어 온 값으로 양식을 그린다
function AdminDepartureForm() {
  const { id } = useParams()
  const [searchParams] = useSearchParams()
  const productId = intParam(searchParams, 'productId')
  const [initial, setInitial] = useState(null)
  const [loadError, setLoadError] = useState(null)

  // 수정이면 출발건을, 등록이면 상품(기본 인원)을 읽어 양식의 처음 값을 만든다
  useEffect(() => {
    let ignore = false
    const load = id
      ? getAdminDeparture(id)
      : productId == null
        ? Promise.resolve(null)
        : getAdminProductForEdit(productId).then((p) => ({
            productId: p.id,
            productCode: p.productCode,
            productName: p.name,
            minPax: p.defaultMinPax,
            maxPax: p.defaultMaxPax,
            prices: [],
          }))
    load
      .then((data) => {
        if (!ignore) setInitial(data)
      })
      .catch((e) => {
        if (!ignore) setLoadError(e)
      })
    return () => {
      ignore = true
    }
  }, [id, productId])

  if (!id && productId == null) {
    return (
      <Notice>
        상품을 먼저 고르세요. <Link to={LIST_PATH}>출발일 목록으로</Link>
      </Notice>
    )
  }
  if (loadError) return <ErrorMessage error={loadError} />
  if (!initial) return <Loading />
  return <DepartureFields key={id ?? 'new'} departure={initial} editing={Boolean(id)} />
}

/** 입력 양식을 그려 등록·수정 요청을 보내고, 저장되면 그 달의 목록으로 돌아간다 */
function DepartureFields({ departure, editing }) {
  const navigate = useNavigate()
  const [fieldErrors, setFieldErrors] = useState({})
  const [message, setMessage] = useState('')
  const [saving, setSaving] = useState(false)
  // 마지막으로 보낸 가격 목록의 연령 순서 — 서버가 가격 칸 오류를 그 순서 번호(prices[1].price)로 돌려준다
  const [sentAges, setSentAges] = useState([])
  const priceOf = (ageType) => departure.prices.find((p) => p.ageType === ageType)
  const listLink = `${LIST_PATH}?productId=${departure.productId}${
    departure.departureDate ? `&month=${departure.departureDate.slice(0, 7)}` : ''
  }`

  // 「저장」: 양식 값을 명세 모양으로 바꿔 보낸다
  async function handleSave(event) {
    event.preventDefault()
    if (saving) return
    const request = toRequest(new FormData(event.currentTarget), departure.productId, departure.bookingDeadline)
    setSentAges(request.prices.map((p) => p.ageType))
    setFieldErrors({})
    setMessage('')
    setSaving(true)
    try {
      if (editing) await updateAdminDeparture(departure.id, request)
      else await createAdminDeparture(request)
      navigate(`${LIST_PATH}?productId=${departure.productId}&month=${request.departureDate.slice(0, 7)}`)
    } catch (e) {
      const fields = Object.fromEntries((e.fieldErrors ?? []).map(({ field, reason }) => [field, reason]))
      if (e.code === 'DEPARTURE_MAX_PAX_TOO_SMALL') fields.maxPax = e.message
      setFieldErrors(fields)
      setMessage(e.message)
      setSaving(false)
    }
  }

  // 이름표 있는 입력 칸 하나. 서버 칸 이름(name)으로 틀린 이유를 붙인다
  function input(name, label, { hint, ...props } = {}, value = departure[name]) {
    const id = `departure-${name}`
    return (
      <Field key={name} id={id} label={label} required={props.required} hint={hint} error={fieldErrors[name]}>
        <TextInput id={id} name={name} error={fieldErrors[name]} defaultValue={value ?? ''} {...props} />
      </Field>
    )
  }

  // 가격 칸의 틀린 이유: 서버 칸 이름 prices[번호].칸 의 번호를 보낸 연령으로 바꿔 찾는다
  const priceError = (ageType, field) => fieldErrors[`prices[${sentAges.indexOf(ageType)}].${field}`]

  return (
    <section className={styles.editor} aria-labelledby="departure-editor-title">
      <header className={listStyles.header}>
        <div>
          <Link to={listLink} className={styles.backLink}>
            ← 출발일 목록
          </Link>
          <h1 id="departure-editor-title">
            {editing ? '출발일 수정' : '출발일 등록'} — {departure.productCode} · {departure.productName}
          </h1>
          {editing && (
            <p>
              상태 {ADMIN_DEPARTURE_STATUS_LABEL[departure.status]} · 예약 {departure.reservedPax}명 — 상태는 목록에서
              바꿉니다. 최대 인원은 예약 인원보다 작게 줄일 수 없습니다.
            </p>
          )}
          {!editing && <p>준비중으로 등록됩니다. 목록에서 「모객 시작」을 눌러야 고객에게 보입니다.</p>}
        </div>
      </header>

      {message && <Notice>{message}</Notice>}

      <form className={`${styles.form} ${styles.basicForm}`} onSubmit={handleSave}>
        <fieldset className={styles.fields} disabled={saving}>
          <section className={`${styles.card} ${styles.basic}`} aria-labelledby="departure-schedule">
            <h2 id="departure-schedule">일정</h2>
            <div className={styles.details}>
              {input('departureDate', '출발일', { type: 'date', required: true })}
              {input('returnDate', '귀국일', { type: 'date', required: true, hint: '당일이면 출발일과 같게' })}
              {input('startTime', '시작 시각', { type: 'time', hint: '비워도 됩니다' }, departure.startTime?.slice(0, 5))}
              {input('departurePlace', '출발지', { maxLength: 100 })}
              {input('flightInfo', '항공편', { maxLength: 300, placeholder: '예: 김포 07:30 → 제주 08:40' })}
              {input('departureCode', '행사코드', { maxLength: 50 })}
            </div>
          </section>

          <section className={`${styles.card} ${styles.basic}`} aria-labelledby="departure-pax">
            <h2 id="departure-pax">인원·마감</h2>
            <div className={styles.details}>
              {input('minPax', '최소 인원', { type: 'number', min: 1, step: 1, required: true })}
              {input('maxPax', '최대 인원', { type: 'number', min: 1, step: 1, hint: '비우면 인원 제한 없음' })}
              {input(
                'bookingDeadline',
                '예약 마감 일시',
                { type: 'datetime-local', hint: '비우면 출발 3일 전 23:59:59' },
                departure.bookingDeadline?.slice(0, 16),
              )}
            </div>
          </section>

          <section className={`${styles.card} ${styles.basic}`} aria-labelledby="departure-prices">
            <h2 id="departure-prices">연령별 1인 가격</h2>
            {fieldErrors.prices && <Notice>{fieldErrors.prices}</Notice>}
            {AGE_TYPES.map((ageType) => {
              const price = priceOf(ageType)
              const adult = ageType === 'ADULT'
              return (
                <div key={ageType} className={styles.details}>
                  <PriceInput
                    ageType={ageType}
                    field="price"
                    label={`${AGE_TYPE_LABEL[ageType]} 판매가`}
                    required={adult}
                    hint={adult ? undefined : '비우면 이 연령은 고를 수 없음'}
                    value={price?.price}
                    error={priceError(ageType, 'price')}
                  />
                  <PriceInput
                    ageType={ageType}
                    field="listPrice"
                    label="정가"
                    hint="할인일 때만"
                    value={price?.listPrice}
                    error={priceError(ageType, 'listPrice')}
                  />
                  <PriceInput
                    ageType={ageType}
                    field="ageRuleText"
                    label="나이 기준"
                    text
                    value={price?.ageRuleText}
                    error={priceError(ageType, 'ageRuleText')}
                  />
                </div>
              )
            })}
          </section>

          <section className={`${styles.card} ${styles.basic}`} aria-labelledby="departure-note">
            <h2 id="departure-note">내부 메모</h2>
            <Field id="departure-adminNote" label="메모(고객에게 보이지 않음)" error={fieldErrors.adminNote}>
              <TextArea
                id="departure-adminNote"
                name="adminNote"
                rows={3}
                error={fieldErrors.adminNote}
                defaultValue={departure.adminNote ?? ''}
              />
            </Field>
          </section>

          <div className={styles.footer}>
            <Link to={listLink} className={listStyles.secondary}>
              목록으로
            </Link>
            <button type="submit" className={listStyles.primary} disabled={saving}>
              {saving ? '저장 중…' : '저장'}
            </button>
          </div>
        </fieldset>
      </form>
    </section>
  )
}

/** 연령 한 줄의 칸 하나(판매가·정가·나이 기준). 입력 이름은 `ADULT.price` 모양 */
function PriceInput({ ageType, field, label, required = false, hint, value, error, text = false }) {
  const id = `departure-${ageType}-${field}`
  return (
    <Field id={id} label={label} required={required} hint={hint} error={error}>
      <TextInput
        id={id}
        name={`${ageType}.${field}`}
        error={error}
        defaultValue={value ?? ''}
        required={required}
        {...(text ? { maxLength: 100 } : { type: 'number', min: 0, step: 1 })}
      />
    </Field>
  )
}

/** 양식 값 → AdminDepartureSaveRequest. 빈 글은 null, 판매가를 비운 연령은 가격 목록에서 뺀다. 마감 칸을 고치지 않았으면 처음 받은 마감(초까지)을 그대로 보낸다 */
function toRequest(form, productId, originalDeadline) {
  const text = (name) => form.get(name)?.trim() || null
  const number = (name) => (form.get(name) === '' ? null : Number(form.get(name)))
  const deadline = text('bookingDeadline')
  return {
    productId,
    departureCode: text('departureCode'),
    departureDate: form.get('departureDate'),
    returnDate: form.get('returnDate'),
    startTime: text('startTime'),
    departurePlace: text('departurePlace'),
    flightInfo: text('flightInfo'),
    minPax: number('minPax'),
    maxPax: number('maxPax'),
    // datetime-local 은 분까지·시각대 없음 — 고친 값만 한국 시간 0초로 붙이고, 그대로면 원래 값(23:59:59 등)을 지킨다
    bookingDeadline: !deadline ? null : deadline === originalDeadline?.slice(0, 16) ? originalDeadline : `${deadline}:00+09:00`,
    adminNote: text('adminNote'),
    prices: AGE_TYPES.filter((ageType) => form.get(`${ageType}.price`) !== '').map((ageType) => ({
      ageType,
      price: number(`${ageType}.price`),
      listPrice: number(`${ageType}.listPrice`),
      ageRuleText: text(`${ageType}.ageRuleText`),
    })),
  }
}

export { AdminDepartureForm }
