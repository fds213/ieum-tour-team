import { Link } from 'react-router-dom'
import { ChevronIcon } from './Icons.jsx'
import styles from './SectionHeading.module.css'

/**
 * 화면 묶음의 제목 줄(메인의 「추천 여행」·「공지사항」 등). description 은 제목 아래 한 줄,
 * to 를 주면 오른쪽에 「전체 보기」 같은 링크(linkLabel)를 둔다.
 */
function SectionHeading({ title, description, to, linkLabel = '전체 보기' }) {
  return (
    <div className={styles.heading}>
      <div className={styles.text}>
        <h2 className={styles.title}>{title}</h2>
        {description && <p className={styles.description}>{description}</p>}
      </div>
      {to && (
        <Link to={to} className={styles.link}>
          {linkLabel}
          <ChevronIcon />
        </Link>
      )}
    </div>
  )
}

export { SectionHeading }
