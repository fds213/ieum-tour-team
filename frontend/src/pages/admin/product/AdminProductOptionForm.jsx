// A-15 관리자 상품 수정 — 1인실 옵션
import { useEffect, useState } from 'react'
import { getAdminSingleRoomOption, PRODUCT_NOT_FOUND, saveAdminSingleRoomOption } from '../../../api/product.js'
import { isSingleRoomOptionPrice } from '../../../api/productOption.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import styles from './AdminProductForm.module.css'
import listStyles from './AdminProductList.module.css'

const FIRST_OPTION = { name: '1인실 추가', price: '', visible: true }

/** API의 금액을 입력 칸에서 편집할 수 있는 글자로 바꾼다. */
function toForm(option) {
  return option ? { name: option.name, price: String(option.price), visible: option.visible } : FIRST_OPTION
}

/** 상품의 1인실 설정을 불러오고 저장한다. 보관 상품에서는 조회만 한다. */
function AdminProductOptionForm({ productId, onBack, onSaved, locked, onStatusConflict }) {
  const [form, setForm] = useState(null)
  const [loadError, setLoadError] = useState(null)
  const [retry, setRetry] = useState(0)
  const [fieldErrors, setFieldErrors] = useState({})
  const [message, setMessage] = useState('')
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    let stopped = false
    getAdminSingleRoomOption(productId)
      .then((option) => {
        if (!stopped) setForm(toForm(option))
      })
      .catch((error) => {
        if (!stopped) setLoadError(error)
      })
    return () => {
      stopped = true
    }
  }, [productId, retry])

  /** 입력을 바꾸면 해당 칸의 이전 오류를 지운다. */
  function changeField(name, value) {
    setForm((current) => ({ ...current, [name]: value }))
    setFieldErrors((current) => ({ ...current, [name]: undefined }))
    setMessage('')
  }

  /** 정리한 이름의 글자 수와 정수 원 단위 요금을 확인한 뒤 저장한다. */
  async function handleSave(event) {
    event.preventDefault()
    if (locked || saving) return

    const request = { name: form.name.trim(), price: Number(form.price), visible: form.visible }
    const errors = {}
    if (!request.name || [...request.name].length > 50) errors.name = '1인실 옵션 이름은 1~50자로 입력해 주세요.'
    if (!/^\d+$/.test(form.price) || !isSingleRoomOptionPrice(request.price)) {
      errors.price = '추가요금을 0원 이상 1억 원 이하의 정수로 입력해 주세요.'
    }
    setFieldErrors(errors)
    setMessage('')
    if (Object.keys(errors).length) return

    setSaving(true)
    try {
      setForm(toForm(await saveAdminSingleRoomOption(productId, request)))
      onSaved()
    } catch (error) {
      if (error.code === PRODUCT_NOT_FOUND) {
        setLoadError(error)
      } else if (error.code === 'PRODUCT_INVALID_STATUS') {
        await onStatusConflict()
      } else {
        setFieldErrors(Object.fromEntries((error.fieldErrors ?? []).map(({ field, reason }) => [field, reason])))
        setMessage(error.message)
      }
    } finally {
      setSaving(false)
    }
  }

  if (loadError) {
    if (loadError.code === PRODUCT_NOT_FOUND) {
      return (
        <>
          <ErrorMessage error={loadError} />
          <div className={styles.footer}>
            <button type="button" className={listStyles.secondary} onClick={onBack}>상품 목록으로</button>
          </div>
        </>
      )
    }
    return (
      <ErrorMessage error={loadError} onRetry={() => {
        setLoadError(null)
        setRetry((value) => value + 1)
      }} />
    )
  }
  if (!form) return <Loading />

  return (
    <form className={styles.form} onSubmit={handleSave} noValidate>
      {message && <Notice>{message}</Notice>}
      <div className={styles.fields}>
        <Field id="product-option-name" label="옵션 이름" required error={fieldErrors.name} hint="앞뒤 공백을 제외하고 1~50자로 입력하세요.">
          <TextInput id="product-option-name" required disabled={locked || saving}
            value={form.name} error={fieldErrors.name} onChange={(event) => changeField('name', event.target.value)} />
        </Field>
        <Field id="product-option-price" label="추가요금(원)" required error={fieldErrors.price}
          hint="한 사람이 전체 일정 동안 1인실을 쓰는 추가요금입니다. 무료 옵션은 0원이며 1억 원까지 입력할 수 있습니다.">
          <TextInput id="product-option-price" required inputMode="numeric" disabled={locked || saving}
            value={form.price} error={fieldErrors.price} onChange={(event) => changeField('price', event.target.value)} />
        </Field>
        <Field id="product-option-visible" label="고객 화면 노출" error={fieldErrors.visible}
          hint="체크하고 저장하면 고객이 상품 상세에서 1인실을 선택할 수 있습니다. 선택한 내용은 예약 신청서에 표시됩니다.">
          <input id="product-option-visible" type="checkbox" checked={form.visible} disabled={locked || saving}
            aria-invalid={fieldErrors.visible ? true : undefined}
            aria-describedby={fieldErrors.visible ? 'product-option-visible-error' : undefined}
            onChange={(event) => changeField('visible', event.target.checked)} />
        </Field>
      </div>
      <div className={styles.footer}>
        <button type="button" className={listStyles.secondary} onClick={onBack} disabled={saving}>목록으로</button>
        <button type="submit" className={listStyles.primary} disabled={locked || saving}>{saving ? '저장 중…' : '저장'}</button>
      </div>
    </form>
  )
}

export { AdminProductOptionForm }
