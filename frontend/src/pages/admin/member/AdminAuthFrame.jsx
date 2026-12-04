// A-01 로그인·비밀번호 바꾸기 화면의 틀 — 왼쪽 메뉴 없이 가운데 상자 하나(docs/ui/admin.md A-01)
import { Logo } from '../../../components/Logo.jsx'
import styles from './AdminMember.module.css'

// 회색 바탕 가운데의 흰 상자: 로고 + 제목 + 내용
function AdminAuthFrame({ title, children }) {
  return (
    <div className={styles.page}>
      <meta name="robots" content="noindex, nofollow" />
      <main className={styles.card}>
        <div className={styles.brand}>
          <Logo to="/admin" suffix="관리자" />
        </div>
        <h1 className={styles.title}>{title}</h1>
        {children}
      </main>
    </div>
  )
}

export { AdminAuthFrame }
