import styles from './Message.module.css'

// 서버 응답을 기다리는 동안 보이는 자리
function Loading({ text = '불러오는 중입니다…' }) {
  return (
    <p className={styles.loading} role="status">
      {text}
    </p>
  )
}

export { Loading }
