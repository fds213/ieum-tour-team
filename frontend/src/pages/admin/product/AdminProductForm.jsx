// A-11 관리자 상품 등록·수정 — 기본정보(A-12 상세내용은 같은 화면의 탭)
import { lazy, Suspense, useEffect, useReducer, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  changeAdminProductStatus,
  createAdminProduct,
  createAdminProductDraft,
  getAdminCategories,
  getAdminProductDraft,
  getAdminProductForEdit,
  PRODUCT_DRAFT_NOT_FOUND,
  PRODUCT_DRAFT_REGISTERED,
  updateAdminProduct,
  updateAdminProductDraft,
} from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { formatDateTime } from '../../../utils/format.js'
import { DEPOSIT_TYPE_LABEL, PRODUCT_STATUS_LABEL, PRODUCT_TYPE_LABEL, REGION_TYPE_LABEL } from '../../../utils/labels.js'
import { ProductStatusMenu } from './ProductStatusMenu.jsx'
import { SaveToast } from './SaveToast.jsx'
import { toastReducer } from './saveToast.js'
import styles from './AdminProductForm.module.css'
import listStyles from './AdminProductList.module.css'

const INITIAL_STATUSES = ['DRAFT', 'ON_SALE']
const BASIC_FIELDS = {
  productCode: '상품코드', name: '상품명', summary: '한 줄 소개', categoryId: '카테고리',
  productType: '상품 유형', regionType: '국내·해외', countryRegion: '지역', nights: '숙박', days: '여행 기간',
  defaultMinPax: '기본 최소 인원', defaultMaxPax: '기본 최대 인원', depositType: '예약금 방식',
  depositAmount: '예약금', depositRate: '예약금 비율', balanceDueDays: '잔금 기한',
  visible: '고객 화면에 노출', displayOrder: '노출순서',
}
const INTEGER_MAX = 2_147_483_647
const EMPTY_PRODUCT = {
  status: 'DRAFT',
  visible: true,
  depositType: 'FIXED',
}
// 편집 화면의 탭(UI설계서 A-11–A-15)
const TABS = [
  { key: 'basic', label: '기본정보' },
  { key: 'detail', label: '상세내용' },
  { key: 'images', label: '이미지' },
  { key: 'itineraries', label: '일정' },
  { key: 'options', label: '옵션' },
]
// A-12~A-14 폼은 처음 열 때 따로 받는다 — 리치텍스트 편집기(TipTap)가 커서, 함께 묶으면 고객 화면까지 그만큼 무거워진다
const AdminProductDetailForm = lazy(() =>
  import('./AdminProductDetailForm.jsx').then((module) => ({ default: module.AdminProductDetailForm })))
const AdminProductImageForm = lazy(() =>
  import('./AdminProductImageForm.jsx').then((module) => ({ default: module.AdminProductImageForm })))
const AdminProductItineraryForm = lazy(() =>
  import('./AdminProductItineraryForm.jsx').then((module) => ({ default: module.AdminProductItineraryForm })))
const AdminProductOptionForm = lazy(() =>
  import('./AdminProductOptionForm.jsx').then((module) => ({ default: module.AdminProductOptionForm })))
const AdminProductDraftDialog = lazy(() =>
  import('./AdminProductDraftDialog.jsx').then((module) => ({ default: module.AdminProductDraftDialog })))

/** 카테고리와 수정할 상품을 불러와 A-11 폼을 연다. */
function AdminProductForm({ productId, onBack, onSaved }) {
  const [loaded, setLoaded] = useState(null)
  const [loadError, setLoadError] = useState(null)
  const [retry, setRetry] = useState(0)

  useEffect(() => {
    let stopped = false
    Promise.all([getAdminCategories(), productId == null ? null : getAdminProductForEdit(productId)])
      .then(([categories, product]) => {
        if (!stopped) setLoaded({ categories, product: product ?? EMPTY_PRODUCT })
      })
      .catch((error) => {
        if (!stopped) setLoadError(error)
      })
    return () => {
      stopped = true
    }
  }, [productId, retry])

  if (loaded) {
    return <ProductFields {...loaded} onBack={onBack} onSaved={onSaved} />
  }

  return (
    <section className={styles.editor}>
      <button type="button" className={styles.backLink} onClick={onBack}>← 상품 목록</button>
      <h1>{productId == null ? '상품 등록' : '상품 수정'}</h1>
      {loadError ? (
        <ErrorMessage error={loadError} onRetry={() => {
          setLoadError(null)
          setRetry((value) => value + 1)
        }} />
      ) : <Loading />}
    </section>
  )
}

/** 입력 폼을 그려 신규·수정 요청을 보낸다. */
function ProductFields({ product, categories: initialCategories, onBack, onSaved }) {
  const [categories, setCategories] = useState(initialCategories)
  const [saved, setSaved] = useState(null)
  const [draft, setDraft] = useState(null)
  const [draftValues, setDraftValues] = useState(null)
  const [formVersion, setFormVersion] = useState(0)
  const [showDrafts, setShowDrafts] = useState(false)
  const [registeredProductId, setRegisteredProductId] = useState(null)
  const [depositType, setDepositType] = useState(product.depositType)
  const [visible, setVisible] = useState(product.visible ?? null)
  const [displayOrder, setDisplayOrder] = useState(product.displayOrder ?? '')
  const [fieldErrors, setFieldErrors] = useState({})
  const [message, setMessage] = useState('')
  const [statusNotice, setStatusNotice] = useState('')
  const [saving, setSaving] = useState(null)
  const [toast, dispatchToast] = useReducer(toastReducer, '')
  const [tab, setTab] = useState('basic')
  // 한 번이라도 연 탭 — 기본정보 말고는 처음 열 때 그린다
  const [opened, setOpened] = useState({ basic: true })

  const productId = saved?.id ?? product.id
  const visibleProduct = saved ?? product
  const archived = visibleProduct.status === 'ARCHIVED'
  const isEditing = productId != null
  const heading = isEditing ? '상품 수정' : '상품 등록'
  const fixed = depositType === 'FIXED'
  const fields = draftValues ?? product
  const busy = saving != null

  /** 서버의 공통 오류와 입력 칸별 오류를 폼에 표시한다. */
  function showError(error) {
    const errors = Object.fromEntries((error.fieldErrors ?? []).map(({ field, reason }) => [field, reason]))
    if (error.code === 'PRODUCT_CODE_DUPLICATE') errors.productCode = error.message
    setFieldErrors(errors)
    setMessage(error.message)
  }

  /** 다른 관리자가 버리거나 등록한 임시저장에 대한 안내를 갱신한다. */
  async function showDraftError(error) {
    showError(error)
    if (error.code === PRODUCT_DRAFT_NOT_FOUND) {
      setDraft(null)
    } else if (draft && error.code === PRODUCT_DRAFT_REGISTERED) {
      try {
        const current = await getAdminProductDraft(draft.id)
        setRegisteredProductId(current.productId)
      } catch (detailError) {
        setMessage(detailError.message)
      }
    }
  }

  /** 다른 관리자가 먼저 바꾼 상태만 다시 읽고 아직 저장하지 않은 입력은 그대로 둔다. */
  async function refreshStatus() {
    setStatusNotice('그사이 다른 관리자가 바꿨습니다. 현재 판매상태를 확인해 주세요.')
    try {
      const current = await getAdminProductForEdit(productId)
      // 입력은 그대로 두되, 다시 저장하면 덮어쓸 수 있는 기본정보를 알려 준다.
      setSaved((previous) => {
        const basic = previous?.basic ?? product
        const changed = Object.keys(BASIC_FIELDS).filter((key) => basic[key] !== current[key])
        return { ...current, basic, changed }
      })
    } catch (error) {
      setStatusNotice(`판매상태를 다시 읽지 못했습니다. ${error.message}`)
    }
  }

  /** 기본정보와 별도로 현재 상품의 판매상태만 바꾼다. */
  async function changeStatus(status) {
    if (busy) return
    setSaving('status')
    setMessage('')
    setStatusNotice('')
    try {
      await changeAdminProductStatus(productId, { fromStatus: visibleProduct.status, status })
      setSaved({ ...visibleProduct, status })
    } catch (error) {
      if (error.code === 'PRODUCT_INVALID_STATUS') await refreshStatus()
      else setMessage(error.message)
    } finally {
      setSaving(null)
    }
  }

  /** 값을 명세에 맞는 형식으로 바꾼 뒤 저장한다. */
  async function handleSave(event) {
    event.preventDefault()
    if (busy || archived) return
    const request = toRequest(new FormData(event.currentTarget), isEditing ? visibleProduct.status : null)
    const errors = checkForm(request)
    setFieldErrors(errors)
    setMessage('')
    setStatusNotice('')
    dispatchToast({ type: 'close' })
    setRegisteredProductId(null)
    if (Object.keys(errors).length) return

    const fromDraft = !isEditing && draft != null
    setSaving('product')
    try {
      const response = productId == null
        ? await createAdminProduct(fromDraft ? { ...request, draftId: draft.id } : request)
        : await updateAdminProduct(productId, request)
      setSaved({ ...response, basic: { displayOrder: 0, ...request } })
      dispatchToast({ type: 'show', message: '상품을 저장했습니다.' })
      setDraft(null)
      setDisplayOrder(request.displayOrder ?? 0)
      onSaved?.(response, fromDraft)
    } catch (error) {
      if (fromDraft) await showDraftError(error)
      else if (error.code === 'PRODUCT_INVALID_STATUS') await refreshStatus()
      else showError(error)
    } finally {
      setSaving(null)
    }
  }

  /** 빈 칸을 허용해 지금 입력한 폼을 새로 보관하거나 같은 번호에 덮어쓴다. */
  async function handleDraftSave(event) {
    if (isEditing || busy) return
    const form = event.currentTarget.form
    const errors = checkDraftFields(form)
    const request = toRequest(new FormData(form), null)
    setFieldErrors(errors)
    setMessage('')
    setRegisteredProductId(null)
    if (Object.keys(errors).length) return

    const body = { ...request, visible, displayOrder: request.displayOrder ?? null }
    setSaving('draft')
    try {
      setDraft(draft == null
        ? await createAdminProductDraft(body)
        : await updateAdminProductDraft(draft.id, body))
    } catch (error) {
      await showDraftError(error)
    } finally {
      setSaving(null)
    }
  }

  /** 카테고리까지 읽은 뒤 임시저장의 폼을 열고 등록된 건에는 상품 수정 링크를 보여 준다. */
  async function loadDraft(value) {
    const { categoryId, productId } = value
    if (productId == null && categoryId != null && !hasCategory(categories, categoryId)) {
      let currentCategories
      try {
        currentCategories = await getAdminCategories()
      } catch (error) {
        throw new Error('카테고리 목록을 다시 읽지 못했습니다. 같은 임시저장을 다시 불러와 주세요.', { cause: error })
      }
      if (!hasCategory(currentCategories, categoryId)) {
        throw new Error('임시저장의 카테고리를 찾을 수 없습니다. 같은 임시저장을 다시 불러와 주세요.')
      }
      setCategories(currentCategories)
    }
    setShowDrafts(false)
    setFieldErrors({})
    setRegisteredProductId(value.productId)
    if (value.productId != null) {
      setMessage('이미 상품을 등록한 임시저장입니다.')
      return
    }
    setMessage('')
    setDraft({ id: value.id, updatedAt: value.updatedAt })
    setDraftValues(value)
    setDepositType(value.depositType)
    setVisible(value.visible)
    setDisplayOrder(value.displayOrder ?? '')
    setFormVersion((version) => version + 1)
  }

  /** 현재 임시저장이 목록에서 사라지면 입력 중인 폼을 새로 저장할 수 있게 한다. */
  function discardDraft(id) {
    setDraft((current) => current?.id === id ? null : current)
  }

  /** 기존 값 또는 입력한 값을 이름표가 있는 입력 칸에 표시한다(hint는 칸 아래 도움말). */
  function inputField(name, label, { hint, ...props } = {}, wide = styles.row) {
    const id = `product-${name}`
    return (
      <Field key={name} id={id} label={label} required={props.required} hint={hint} error={fieldErrors[name]}
        className={wide}>
        <TextInput id={id} name={name} disabled={archived} error={fieldErrors[name]}
          {...('value' in props ? {} : { defaultValue: fields[name] ?? '' })} {...props} />
      </Field>
    )
  }

  /** 명세의 코드 값을 읽기 쉬운 선택 칸으로 표시한다. */
  function selectField(name, label, children, initial = fields[name], wide = styles.row) {
    const id = `product-${name}`
    const error = fieldErrors[name]
    return (
      <Field id={id} label={label} required error={error} className={wide}>
        <select
          id={id}
          name={name}
          className={styles.select}
          disabled={archived}
          defaultValue={initial ?? ''}
          aria-invalid={Boolean(error) || undefined}
          aria-describedby={error ? `${id}-error` : undefined}
          required
        >
          {children}
        </select>
      </Field>
    )
  }

  /** 열 수 있는 탭인지 — 등록 중에는 기본정보를 먼저 저장해야 나머지 탭이 열린다. */
  const isOpen = ({ key }) => key === 'basic' || isEditing

  /** 탭을 바꾼다. 한 번 연 탭은 계속 그려 두어, 탭을 오가도 저장하지 않은 글이 남는다. */
  function openTab(key) {
    dispatchToast({ type: 'close' })
    setTab(key)
    setOpened((current) => (current[key] ? current : { ...current, [key]: true }))
  }

  /** 왼쪽·오른쪽 화살표, Home·End로 열린 탭 사이를 옮긴다(탭 목록 키보드 규칙). */
  function handleTabKey(event) {
    const keys = TABS.filter(isOpen).map(({ key }) => key)
    const at = keys.indexOf(tab)
    const next = {
      ArrowLeft: keys[(at - 1 + keys.length) % keys.length],
      ArrowRight: keys[(at + 1) % keys.length],
      Home: keys[0],
      End: keys[keys.length - 1],
    }[event.key]
    if (!next) return
    event.preventDefault()
    openTab(next)
    document.getElementById(`product-tab-${next}`)?.focus()
  }

  /** 정수 칸의 최솟값과 최댓값을 붙인다. */
  const integer = (min, max = INTEGER_MAX) => ({ type: 'number', min, max, step: 1, required: true })

  return (
    // 입력하거나 누르면 저장 알림을 닫는다(저장 성공 때만 다시 켜진다)
    <section className={styles.editor} aria-labelledby="product-editor-title"
      onInput={() => dispatchToast({ type: 'close' })} onClick={() => dispatchToast({ type: 'close' })}>
      <SaveToast message={toast} dispatch={dispatchToast} />
      <header className={listStyles.header}>
        <div>
          <button type="button" className={styles.backLink} onClick={onBack} disabled={busy}>← 상품 목록</button>
          <h1 id="product-editor-title">{heading}{visibleProduct.productCode ? ` — ${visibleProduct.productCode}` : ''}</h1>
        </div>
        {productId != null && visibleProduct.status === 'ON_SALE' && visibleProduct.visible && (
          <Link to={`/products/${productId}`} className={listStyles.secondary}>사이트에서 보기</Link>
        )}
      </header>
      {statusNotice && <Notice>{statusNotice}</Notice>}
      {archived && <Notice>보관한 상품은 고칠 수 없습니다. 보관을 풀면 고칠 수 있습니다.</Notice>}
      <div className={styles.tabs} role="tablist" aria-label="상품 편집 항목" onKeyDown={handleTabKey}>
        {TABS.map((item) => (
          <button
            key={item.key}
            id={`product-tab-${item.key}`}
            type="button"
            role="tab"
            aria-selected={tab === item.key}
            aria-controls={!isOpen(item) ? undefined : `product-panel-${item.key}`}
            tabIndex={tab === item.key ? 0 : -1}
            disabled={!isOpen(item)}
            onClick={() => openTab(item.key)}
          >
            {item.label}
          </button>
        ))}
      </div>
      {!isEditing && <p className={styles.tabHint}>상세내용·이미지·일정·옵션은 기본정보를 저장한 뒤에 쓸 수 있습니다.</p>}

      <div id="product-panel-basic" role="tabpanel" aria-labelledby="product-tab-basic" className={styles.panel}
        hidden={tab !== 'basic'}>
        {saved?.changed?.length > 0 && (
          <Notice>
            다른 관리자가 기본정보도 바꿨습니다. 지금 저장하면 변경한 값을 덮어쓸 수 있습니다.
            {' '}저장 전에 {saved.changed.map((key) => BASIC_FIELDS[key]).join(', ')} 항목을 확인해 주세요.
          </Notice>
        )}
        {message && (
          <Notice>
            {message}
            {registeredProductId != null && (
              <>{' '}<Link to={`/admin/products/${registeredProductId}/edit`}>등록된 상품 수정</Link></>
            )}
          </Notice>
        )}

        <form key={formVersion} className={`${styles.form} ${styles.basicForm}`} onSubmit={handleSave}>
          <fieldset className={styles.fields} disabled={busy}>
            <section className={`${styles.card} ${styles.basic}`} aria-labelledby="product-basic">
              <div className={styles.columns}>
                <div className={styles.column}>
                  <h2 id="product-basic">기본정보</h2>
                  {inputField('productCode', '상품코드', { required: true, maxLength: 30, placeholder: '예: JJ-001' })}
                  {inputField('name', '상품명', { required: true, maxLength: 200 })}
                  {inputField('summary', '한 줄 소개', { maxLength: 300 })}
                  {selectField('categoryId', '카테고리', categoryOptions(categories))}
                  <div className={styles.pair}>
                    {selectField('productType', '상품 유형', options(PRODUCT_TYPE_LABEL))}
                    {selectField('regionType', '국내·해외', options(REGION_TYPE_LABEL))}
                  </div>
                  {inputField('countryRegion', '지역', { maxLength: 100 })}
                  <div className={styles.pair}>
                    {inputField('nights', '숙박(박)', integer(0))}
                    {inputField('days', '여행 기간(일)', integer(1))}
                  </div>
                  <div className={styles.pair}>
                    {inputField('defaultMinPax', '기본 최소 인원', integer(1))}
                    {inputField('defaultMaxPax', '기본 최대 인원', { ...integer(1), required: false, hint: '비우면 인원 제한 없음' })}
                  </div>
                </div>

                <div className={styles.column}>
                  <div role="group" aria-labelledby="product-deposit" className={styles.group}>
                    <h3 id="product-deposit">예약금 <span className={styles.assumption}>[가정]</span></h3>
                    <fieldset className={styles.deposit} disabled={archived}>
                      <legend>예약금 방식</legend>
                      <div className={styles.radios}>
                        {Object.entries(DEPOSIT_TYPE_LABEL).map(([value, label]) => (
                          <label key={value}>
                            <input type="radio" name="depositType" value={value} checked={depositType === value} required
                              onChange={() => setDepositType(value)} />
                            {label}
                          </label>
                        ))}
                      </div>
                    </fieldset>
                    {fixed
                      ? inputField('depositAmount', '1인 예약금(원)', integer(0, Number.MAX_SAFE_INTEGER))
                      : depositType === 'RATE' && inputField('depositRate', '예약금 비율(%)', integer(1, 100))}
                  </div>

                  <div role="group" aria-labelledby="product-balance" className={styles.group}>
                    <h3 id="product-balance">잔금 기한 <span className={styles.assumption}>[가정]</span></h3>
                    {inputField('balanceDueDays', '출발 며칠 전까지', integer(0))}
                  </div>

                  <div role="group" aria-labelledby="product-sale" className={styles.group}>
                    <h3 id="product-sale">판매·노출</h3>
                    {isEditing ? (
                      <Field id="product-status" label="판매상태" error={fieldErrors.status} className={styles.row}>
                        <div className={styles.statusActions}>
                          <TextInput id="product-status" value={PRODUCT_STATUS_LABEL[visibleProduct.status]}
                            error={fieldErrors.status} readOnly />
                          <ProductStatusMenu product={visibleProduct} disabled={busy} onChange={changeStatus} />
                        </div>
                      </Field>
                    ) : selectField('status', '판매상태', options(PRODUCT_STATUS_LABEL, INITIAL_STATUSES))}
                    <label className={styles.checkbox}>
                      <input type="checkbox" name="visible" disabled={archived} checked={visible === true}
                        onChange={(event) => setVisible(event.target.checked)} /> 고객 화면에 노출
                    </label>
                    {inputField('displayOrder', '노출순서', {
                      type: 'number', step: 1, min: -2_147_483_648, max: INTEGER_MAX,
                      required: productId != null, placeholder: '0', value: displayOrder,
                      onChange: (event) => setDisplayOrder(event.target.value),
                    })}
                  </div>
                </div>
              </div>
            </section>
          </fieldset>

          <div className={styles.footer}>
            <button type="button" className={listStyles.secondary} onClick={onBack} disabled={busy}>목록으로</button>
            {!isEditing && (
              <>
                {draft?.updatedAt && (
                  <span role="status" className={styles.draftMeta}>{formatDateTime(draft.updatedAt)}에 임시저장함</span>
                )}
                <button type="button" className={listStyles.secondary} onClick={() => setShowDrafts(true)}
                  disabled={busy}>임시저장 불러오기</button>
                <button type="button" className={listStyles.secondary} onClick={handleDraftSave} disabled={busy}>
                  {saving === 'draft' ? '임시저장 중…' : '임시저장'}
                </button>
              </>
            )}
            <button type="submit" className={listStyles.primary} disabled={busy || archived}>
              {saving === 'product' ? '저장 중…' : '저장'}
            </button>
          </div>
        </form>
        {showDrafts && (
          <Suspense fallback={<Loading />}>
            <AdminProductDraftDialog onClose={() => setShowDrafts(false)} onLoad={loadDraft} onDiscard={discardDraft} />
          </Suspense>
        )}
      </div>

      {isEditing && (
        <div id="product-panel-detail" role="tabpanel" aria-labelledby="product-tab-detail" className={styles.panel}
          hidden={tab !== 'detail'}>
          {opened.detail && (
            <Suspense fallback={<Loading />}>
              <AdminProductDetailForm productId={productId} product={product} onBack={onBack}
                locked={archived || busy} onStatusConflict={refreshStatus}
                onSaved={() => dispatchToast({ type: 'show', message: '상세내용을 저장했습니다.' })} />
            </Suspense>
          )}
        </div>
      )}
      {isEditing && (
        <div id="product-panel-images" role="tabpanel" aria-labelledby="product-tab-images" className={styles.panel}
          hidden={tab !== 'images'}>
          {opened.images && (
            <Suspense fallback={<Loading />}>
              <AdminProductImageForm productId={productId} archived={visibleProduct.status === 'ARCHIVED'} />
            </Suspense>
          )}
        </div>
      )}
      {isEditing && (
        <div id="product-panel-itineraries" role="tabpanel" aria-labelledby="product-tab-itineraries"
          className={styles.panel} hidden={tab !== 'itineraries'}>
          {opened.itineraries && (
            <Suspense fallback={<Loading />}>
              <AdminProductItineraryForm productId={productId} onBack={onBack}
                locked={archived || busy} onStatusConflict={refreshStatus}
                onSaved={() => dispatchToast({ type: 'show', message: '일정을 저장했습니다.' })} />
            </Suspense>
          )}
        </div>
      )}
      {isEditing && (
        <div id="product-panel-options" role="tabpanel" aria-labelledby="product-tab-options"
          className={styles.panel} hidden={tab !== 'options'}>
          {opened.options && (
            <Suspense fallback={<Loading />}>
              <AdminProductOptionForm productId={productId} onBack={onBack}
                locked={archived || busy} onStatusConflict={refreshStatus}
                onSaved={() => dispatchToast({ type: 'show', message: '1인실 옵션을 저장했습니다.' })} />
            </Suspense>
          )}
        </div>
      )}
    </section>
  )
}

/** 서버 코드와 표시 이름으로 선택지를 만든다. */
function options(labels, allowed = Object.keys(labels)) {
  return [
    <option key="" value="">선택하세요</option>,
    ...allowed.map((value) => <option key={value} value={value}>{labels[value]}</option>),
  ]
}

/** 화면의 카테고리 목록에 최상위 또는 하위 카테고리가 있는지 확인한다. */
function hasCategory(categories, id) {
  return categories.some((top) => top.id === id || top.children.some((child) => child.id === id))
}

/** 카테고리 이름에 상위 경로와 숨김 상태를 함께 표시한다. */
function categoryOptions(categories) {
  const hidden = (item) => item.visible ? '' : ' (숨김)'
  return [
    <option key="" value="">선택하세요</option>,
    ...categories.flatMap((top) => [
      <option key={top.id} value={top.id}>{top.name}{hidden(top)}</option>,
      ...top.children.map((child) => (
        <option key={child.id} value={child.id}>{top.name} › {child.name}{hidden(child)}</option>
      )),
    ]),
  ]
}

/** 빈 선택 값은 명세에 따른 null 또는 생략으로 바꾼다. */
function toRequest(form, currentStatus) {
  const text = (name) => form.get(name)?.trim() || null
  const number = (name) => text(name) == null ? null : Number(text(name))
  const depositType = form.get('depositType')
  const displayOrder = number('displayOrder')
  return {
    productCode: text('productCode'),
    name: text('name'),
    summary: text('summary'),
    categoryId: number('categoryId'),
    productType: text('productType'),
    regionType: text('regionType'),
    countryRegion: text('countryRegion'),
    nights: number('nights'),
    days: number('days'),
    defaultMinPax: number('defaultMinPax'),
    defaultMaxPax: number('defaultMaxPax'),
    depositType,
    depositAmount: depositType === 'FIXED' ? number('depositAmount') : null,
    depositRate: depositType === 'RATE' ? number('depositRate') : null,
    balanceDueDays: number('balanceDueDays'),
    status: currentStatus ?? text('status'),
    visible: form.has('visible'),
    ...(displayOrder == null ? {} : { displayOrder }),
  }
}

/** 임시저장은 필수값을 빼고, 넣은 값의 형식·길이·범위 오류를 보여 준다. */
function checkDraftFields(form) {
  const errors = {}
  for (const input of form.elements) {
    if (!input.name || !input.validity) continue
    const validity = input.validity
    if (validity.badInput || validity.tooLong || validity.rangeUnderflow || validity.rangeOverflow || validity.stepMismatch) {
      errors[input.name] = input.validationMessage
    }
  }
  return errors
}

/** 브라우저의 기본 검사로 알 수 없는 입력값을 확인한다. */
function checkForm(request) {
  const errors = {}
  if (!request.productCode) errors.productCode = '상품코드를 입력해 주세요.'
  if (!request.name) errors.name = '상품명을 입력해 주세요.'
  // 기본 최대 인원은 비울 수 있다(인원 제한 없음). 값이 있을 때만 최소 인원과 견준다
  if (request.defaultMaxPax != null && request.defaultMaxPax < request.defaultMinPax) {
    errors.defaultMaxPax = '최대 인원은 최소 인원 이상이어야 합니다.'
  }
  return errors
}

export { AdminProductForm }
