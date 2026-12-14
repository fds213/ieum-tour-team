// A-10 상품 목록·A-11 기본정보의 판매상태 바꾸기
import { PRODUCT_STATUS_MOVES } from '../../../api/productStatus.js'
import { PRODUCT_STATUS_LABEL } from '../../../utils/labels.js'
import styles from './AdminProductList.module.css'

/** 현재 상태에서 갈 수 있는 항목만 보여 준다. 취소하거나 요청이 끝나면 목록에서는 현재 상태, 수정 화면에서는 메뉴 이름을 표시한다. */
export function ProductStatusMenu({ product, disabled, onChange, inList = false }) {
  const label = inList ? PRODUCT_STATUS_LABEL[product.status] : '판매상태 바꾸기'
  const releasing = product.status === 'ARCHIVED'

  /** 상품명과 고객에게 미치는 영향을 확인한 뒤 선택한 상태를 넘긴다. */
  function select(event) {
    const status = event.target.value
    const target = PRODUCT_STATUS_LABEL[status]
    const question = releasing
      ? `『${product.name}』의 보관을 풀고 판매중지로 바꿀까요?`
      : `『${product.name}』을 ${target}${status === 'STOPPED' ? '로' : '으로'} 바꿀까요?`
    const hide = product.visible && product.status === 'ON_SALE'
    const show = product.visible && status === 'ON_SALE'
    const effect = hide ? ' 고객 화면에서 내려갑니다.' : show ? ' 고객 화면에 표시됩니다.' : ''
    if (window.confirm(question + effect)) onChange(status)
  }

  return (
    <select className={`${styles.secondary} ${inList ? styles[product.status] : ''}`} aria-label={`${product.name} 판매상태 바꾸기`}
      value="" disabled={disabled} onChange={select}>
      <option value="" disabled>{label}</option>
      {PRODUCT_STATUS_MOVES[product.status].map((status) => (
        <option key={status} value={status}>
          {releasing ? '보관 풀기 (판매중지)' : PRODUCT_STATUS_LABEL[status]}
        </option>
      ))}
    </select>
  )
}
