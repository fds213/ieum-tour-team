// A-12 관리자 상품 수정 — 상세내용
import { useState } from 'react'
import { updateAdminProductDetail } from '../../../api/product.js'
import { Field, Notice } from '../../../components/FormField.jsx'
import { RichTextEditor } from '../../../components/RichTextEditor.jsx'
import styles from './AdminProductForm.module.css'
import listStyles from './AdminProductList.module.css'

// 상세내용 여섯 칸 — 칸 이름(명세 ProductDetailUpdateRequest)·이름표·한 줄을 다 쓰는지. 순서는 UI설계서 A-12 그림과 같다
const DETAIL_FIELDS = [
  { name: 'highlightsHtml', label: '이 여행의 핵심', wide: true },
  { name: 'detailHtml', label: '상품 소개', wide: true },
  { name: 'includedHtml', label: '포함' },
  { name: 'excludedHtml', label: '불포함' },
  { name: 'noticeHtml', label: '유의사항' },
  { name: 'cancelPolicyHtml', label: '취소·환불 규정' },
]

/** 상세내용 여섯 칸을 리치텍스트로 고쳐 한 번에 저장한다(기본정보는 따로 저장한다). */
function AdminProductDetailForm({ productId, product, onBack, locked, onStatusConflict }) {
  const [fieldErrors, setFieldErrors] = useState({})
  const [message, setMessage] = useState('')
  const [saved, setSaved] = useState(false)
  const [saving, setSaving] = useState(false)

  /** 여섯 칸을 모두 담아 저장한다 — 빈 편집기('')는 명세대로 null 로 보낸다. */
  async function handleSave(event) {
    event.preventDefault()
    if (saving || locked) return
    const form = new FormData(event.currentTarget)
    const request = Object.fromEntries(DETAIL_FIELDS.map(({ name }) => [name, form.get(name) || null]))
    setFieldErrors({})
    setMessage('')
    setSaved(false)
    setSaving(true)
    try {
      await updateAdminProductDetail(productId, request)
      setSaved(true)
    } catch (error) {
      if (error.code === 'PRODUCT_INVALID_STATUS') {
        await onStatusConflict()
        return
      }
      setFieldErrors(Object.fromEntries((error.fieldErrors ?? []).map(({ field, reason }) => [field, reason])))
      setMessage(error.message)
    } finally {
      setSaving(false)
    }
  }

  return (
    <form className={styles.form} onSubmit={handleSave}>
      {saved && <Notice tone="info">상세내용을 저장했습니다.</Notice>}
      {message && <Notice>{message}</Notice>}
      <section className={`${styles.card} ${styles.detailGrid}`} aria-label="상세내용">
        {DETAIL_FIELDS.map(({ name, label, wide }) => {
          const id = `product-${name}`
          return (
            <Field key={name} id={id} label={label} error={fieldErrors[name]} className={wide ? styles.wide : ''}>
              <RichTextEditor id={id} name={name} defaultValue={product[name]} error={fieldErrors[name]} disabled={locked || saving} />
            </Field>
          )
        })}
      </section>
      <div className={styles.footer}>
        <button type="button" className={listStyles.secondary} onClick={onBack} disabled={saving}>목록으로</button>
        <button type="submit" className={listStyles.primary} disabled={locked || saving}>{saving ? '저장 중…' : '저장'}</button>
      </div>
    </form>
  )
}

export { AdminProductDetailForm }
