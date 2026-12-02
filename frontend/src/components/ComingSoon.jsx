import styles from './Message.module.css'

/**
 * 아직 만들지 않은 화면의 자리. screenId 는 docs/screens.md 의 화면 ID, title 은 화면 이름.
 * 화면을 만들면 App.jsx 에서 이 자리를 그 화면으로 바꾼다.
 */
function ComingSoon({ screenId, title }) {
  return (
    <div className={styles.box}>
      <span className={styles.screenId}>{screenId}</span>
      <h1 className={styles.title}>{title}</h1>
      <p className={styles.text}>준비 중인 화면입니다.</p>
    </div>
  )
}

export { ComingSoon }
