import { Link } from 'react-router-dom'
import styles from './Logo.module.css'

// 사이트 로고(남색·금색 두 고리 + 상호). to 는 누르면 갈 주소, suffix 는 상호 뒤에 붙일 글(관리자 등)
function Logo({ to = '/', suffix, light = false }) {
  return (
    <Link
      to={to}
      className={`${styles.logo} ${light ? styles.light : ''}`}
      aria-label={`이음여행${suffix ? ` ${suffix}` : ''} 첫 화면`}
    >
      <svg viewBox="0 0 32 32" width="32" height="32" aria-hidden="true">
        <circle cx="12" cy="16" r="8" fill="none" stroke="var(--brand-500)" strokeWidth="3.5" />
        <circle cx="20" cy="16" r="8" fill="none" stroke="var(--accent-500)" strokeWidth="3.5" />
      </svg>
      <span className={styles.name}>이음여행</span>
      {suffix && <span className={styles.suffix}>{suffix}</span>}
    </Link>
  )
}

export { Logo }
