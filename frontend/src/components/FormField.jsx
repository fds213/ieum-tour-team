import styles from './FormField.module.css'

/*
 * 입력 양식의 부품: 입력 칸 한 줄(Field), 글자 입력 칸(TextInput·TextArea), 알림 상자(Notice).
 * 예약 신청서(C-10)·예약 조회(C-12)·취소 요청(C-14)이 쓰고, 다른 영역의 양식(관리자 등록 화면 등)도 같이 쓸 수 있다.
 *
 * 틀린 칸: Field 와 입력 칸에 같은 error 를 넘기면 입력 칸 테두리가 붉어지고, 칸 아래에 이유가 붉게 보인다.
 * 입력 칸은 aria-describedby 로 그 이유(id = `${id}-error`)를 가리킨다 — 화면 낭독기가 함께 읽는다.
 */

// 입력 칸 한 줄: 이름표 + 입력(children) + 도움말 + 틀린 이유. id 는 안의 입력 칸 id 와 같게 준다.
// 이름표에도 id(`${id}-label`)를 붙인다 — label 로 이어지지 않는 입력(리치텍스트 편집기)이 aria-labelledby 로 가리킨다
function Field({ id, label, required = false, hint, error, className = '', children }) {
  return (
    <div className={className}>
      <label id={`${id}-label`} htmlFor={id} className={styles.label}>
        {label}
        {required && (
          <span className={styles.required} aria-hidden="true">
            *
          </span>
        )}
      </label>
      {children}
      {hint && !error && <p className={styles.hint}>{hint}</p>}
      {error && (
        <p id={`${id}-error`} role="alert" className={styles.error}>
          {error}
        </p>
      )}
    </div>
  )
}

// 글자 입력 칸. 틀린 칸(error)은 붉은 테두리. 나머지 속성(value·onChange·type·placeholder …)은 input 에 그대로 넘긴다
function TextInput({ id, error, className = '', ...props }) {
  return (
    <input
      id={id}
      aria-invalid={error ? true : undefined}
      aria-describedby={error ? `${id}-error` : undefined}
      className={`${styles.input} ${error ? styles.inputError : ''} ${className}`}
      {...props}
    />
  )
}

// 여러 줄 입력 칸. 모양·속성은 TextInput 과 같다
function TextArea({ id, error, className = '', ...props }) {
  return (
    <textarea
      id={id}
      aria-invalid={error ? true : undefined}
      aria-describedby={error ? `${id}-error` : undefined}
      className={`${styles.input} ${error ? styles.inputError : ''} ${className}`}
      {...props}
    />
  )
}

// 알림 상자. tone="error"(붉은색 — 틀렸거나 막혔을 때, 기본) 또는 tone="info"(남색 — 안내)
function Notice({ tone = 'error', children }) {
  return (
    <div
      role={tone === 'error' ? 'alert' : 'status'}
      className={`${styles.notice} ${tone === 'error' ? styles.noticeError : styles.noticeInfo}`}
    >
      {children}
    </div>
  )
}

export { Field, Notice, TextArea, TextInput }
