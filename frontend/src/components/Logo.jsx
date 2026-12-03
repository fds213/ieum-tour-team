import { useState } from 'react'
import { Link } from 'react-router-dom'
import styles from './Logo.module.css'

/**
 * 사이트 로고. to 는 누르면 갈 주소, suffix 는 상호 뒤에 붙일 글(관리자 등), name 은 상호(사이트 설정 companyName).
 * imageUrl(사이트 설정 logoUrl)을 주면 그 그림을 보이고, 없거나 그림이 오지 않으면 남색·금색 두 고리 + 상호 글자로 보인다.
 */
function Logo({ to = '/', suffix, light = false, name = '이음여행', imageUrl }) {
  const [failedUrl, setFailedUrl] = useState(null)
  const showImage = Boolean(imageUrl) && failedUrl !== imageUrl

  return (
    <Link
      to={to}
      className={`${styles.logo} ${light ? styles.light : ''}`}
      aria-label={`${name}${suffix ? ` ${suffix}` : ''} 첫 화면`}
    >
      {showImage ? (
        // 높이는 px 로 둔다 — 글자를 크게 키워도 로고가 커져 메뉴 단추를 밀어내지 않게
        <img src={imageUrl} alt="" className={styles.image} onError={() => setFailedUrl(imageUrl)} />
      ) : (
        <>
          <svg viewBox="0 0 32 32" width="32" height="32" aria-hidden="true" className={styles.mark}>
            <circle cx="12" cy="16" r="8" fill="none" stroke="var(--brand-500)" strokeWidth="3.5" />
            <circle cx="20" cy="16" r="8" fill="none" stroke="var(--accent-500)" strokeWidth="3.5" />
          </svg>
          <span className={styles.name}>{name}</span>
        </>
      )}
      {suffix && <span className={styles.suffix}>{suffix}</span>}
    </Link>
  )
}

export { Logo }
