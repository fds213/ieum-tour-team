// A-30 관리자 예약 목록의 검색·필터
import { useState } from 'react'
import { Link } from 'react-router-dom'
import styles from './AdminReservationList.module.css'

/** A-30 검색어·복수 코드·날짜 범위 입력을 표시한다. */
export function ReservationFilters({ filters, codeFilters, products, errors, onSubmit, resetTo }) {
  return (
    <form className={styles.filters} role="search" aria-label="예약 검색" onSubmit={onSubmit}>
      <Input name="q" label="검색어" type="search" placeholder="예약번호·예약자명·휴대폰" values={filters} errors={errors} />
      <CodeFilter name="status" label="예약상태" labels={codeFilters.status} selected={filters.status} error={errors.status} />
      <CodeFilter name="paymentStatus" label="결제상태" labels={codeFilters.paymentStatus} selected={filters.paymentStatus} error={errors.paymentStatus} />
      <Input
        name="productId"
        label="상품 번호"
        inputMode="numeric"
        pattern="[1-9][0-9]*"
        placeholder="전체"
        list="a30-products"
        values={filters}
        errors={errors}
      />
      <datalist id="a30-products">
        {products.map((product) => <option key={product.id} value={product.id} label={product.name} />)}
      </datalist>
      <DateRange name="departureDate" title="출발일" values={filters} errors={errors} />
      <DateRange name="requestedAt" title="신청일" values={filters} errors={errors} />
      <CodeFilter name="channel" label="예약 경로" labels={codeFilters.channel} selected={filters.channel} error={errors.channel} />
      <div className={styles.actions}>
        <button type="submit" className={styles.primary}>검색</button>
        <Link to={resetTo} className={styles.secondary}>초기화</Link>
      </div>
    </form>
  )
}

/** 서버가 반환한 오류를 입력과 연결한다. */
function Input({ name, label, values, errors, ...props }) {
  const error = errors[name]
  return (
    <label className={styles.field}>
      <span>{label}</span>
      <input
        {...props}
        name={name}
        defaultValue={values[name]}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? `a30-${name}-error` : undefined}
      />
      {error && <span id={`a30-${name}-error`} className={styles.fieldError}>{error}</span>}
    </label>
  )
}

/** 시작일과 종료일은 각각 비워 둘 수 있다. */
function DateRange({ name, title, values, errors }) {
  return (
    <fieldset className={styles.range}>
      <legend>{title}</legend>
      <div className={styles.rangeInputs}>
        <Input name={`${name}From`} label={`${title} 시작일`} type="date" values={values} errors={errors} />
        <Input name={`${name}To`} label={`${title} 종료일`} type="date" values={values} errors={errors} />
      </div>
    </fieldset>
  )
}

/** 여러 코드를 고르면 폼에 같은 이름으로 반복해 담는다. */
function CodeFilter({ name, label, labels, selected, error }) {
  const [checked, setChecked] = useState(selected)
  const errorId = error ? `a30-${name}-error` : undefined

  /** 선택 수를 표시하면서 폼의 복수 체크박스 값을 유지한다. */
  function toggle(event) {
    const { checked: isChecked, value } = event.target
    setChecked((items) => isChecked ? [...items, value] : items.filter((item) => item !== value))
  }

  return (
    <fieldset className={styles.field}>
      <legend id={`a30-${name}-label`}>{label}</legend>
      <details
        className={styles.choices}
        onBlur={(event) => {
          if (event.relatedTarget && !event.currentTarget.contains(event.relatedTarget)) event.currentTarget.open = false
        }}
        onKeyDown={(event) => {
          if (event.key === 'Escape' && event.currentTarget.open) {
            event.currentTarget.open = false
            event.currentTarget.querySelector('summary').focus()
          }
        }}
      >
        <summary aria-labelledby={`a30-${name}-label a30-${name}-selection`} aria-describedby={errorId}>
          <span id={`a30-${name}-selection`}>{checked.length ? `${checked.length}개 선택` : '전체'}</span>
        </summary>
        <div className={styles.choiceList}>
          {Object.entries(labels).map(([code, text]) => (
            <label key={code}>
              <input type="checkbox" name={name} value={code} checked={checked.includes(code)} onChange={toggle} />
              {text}
            </label>
          ))}
        </div>
      </details>
      {error && <span id={errorId} className={styles.fieldError}>{error}</span>}
    </fieldset>
  )
}
