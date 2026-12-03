import { Link } from 'react-router-dom'
import styles from './Message.module.css'

/**
 * 없는 주소·없는 자료. title·text·돌아갈 링크(linkTo·linkText)를 바꿔 쓸 수 있다.
 * eyebrow 는 제목 위의 작은 글, secondLinkTo·secondLinkText 를 주면 옆에 둘째 링크(테두리 단추)를 둔다.
 */
function NotFound({
  eyebrow,
  title = '찾는 화면이 없습니다',
  text = '주소가 바뀌었거나 없어진 화면입니다.',
  linkTo = '/',
  linkText = '첫 화면으로',
  secondLinkTo,
  secondLinkText,
}) {
  return (
    <div className={styles.box}>
      {eyebrow && <p className={styles.eyebrow}>{eyebrow}</p>}
      <h1 className={styles.title}>{title}</h1>
      <p className={styles.text}>{text}</p>
      <div className={styles.actions}>
        <Link to={linkTo} className={styles.button}>
          {linkText}
        </Link>
        {secondLinkTo && (
          <Link to={secondLinkTo} className={styles.buttonSecondary}>
            {secondLinkText}
          </Link>
        )}
      </div>
    </div>
  )
}

// 고객 화면의 없는 주소·없거나 숨긴 공지 — 첫 화면과 상품 목록으로 이어 준다
function PageNotFound() {
  return (
    <NotFound
      eyebrow="페이지를 찾을 수 없습니다"
      title="준비 중인 화면이거나 주소가 바뀌었습니다"
      text="찾으시는 내용이 있으면 상담 전화로 문의해 주세요."
      secondLinkTo="/products"
      secondLinkText="여행 상품 보기"
    />
  )
}

export { NotFound, PageNotFound }
