import styles from './Message.module.css'

/**
 * API 호출이 실패했을 때 보이는 안내. error 는 src/api/client.js 의 ApiError — message 는 화면에 보여도 되는 문장이다.
 * onRetry 를 주면 「다시 시도」 단추를 보인다.
 */
function ErrorMessage({ error, onRetry }) {
  return (
    <div className={`${styles.box} ${styles.boxed}`} role="alert">
      <p className={styles.title}>불러오지 못했습니다</p>
      <p className={styles.text}>{error?.message ?? '잠시 후 다시 시도해 주세요.'}</p>
      {onRetry && (
        <button type="button" className={styles.button} onClick={onRetry}>
          다시 시도
        </button>
      )}
    </div>
  )
}

export { ErrorMessage }
