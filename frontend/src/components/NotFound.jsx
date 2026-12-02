import { Link } from 'react-router-dom'
import styles from './Message.module.css'

// 없는 주소·없는 자료. title·text·돌아갈 링크(linkTo·linkText)를 바꿔 쓸 수 있다
function NotFound({
  title = '찾는 화면이 없습니다',
  text = '주소가 바뀌었거나 없어진 화면입니다.',
  linkTo = '/',
  linkText = '첫 화면으로',
}) {
  return (
    <div className={styles.box}>
      <h1 className={styles.title}>{title}</h1>
      <p className={styles.text}>{text}</p>
      <Link to={linkTo} className={styles.button}>
        {linkText}
      </Link>
    </div>
  )
}

export { NotFound }
