// C-20·C-21 회원 진입
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { CustomerDialog } from '../../components/CustomerDialog.jsx'
import styles from './MemberEntry.module.css'

function MemberEntry({ signup = false }) {
  const [method, setMethod] = useState(null)
  const action = signup ? '가입' : '로그인'
  return (
    <section className={styles.entry} aria-labelledby="member-title">
      <h1 id="member-title">{signup ? '회원가입' : '로그인'}</h1>
      <img className={styles.logo} src="/brand/logo-horizontal.svg" alt="이음여행" />
      <p className={styles.status}>회원 인증 준비 중</p>
      <fieldset className={styles.fields} disabled>
        <label>이메일<input type="email" autoComplete="email" /></label>
        {!signup && <label>비밀번호<input type="password" autoComplete="current-password" /></label>}
        <button type="button">{signup ? '이메일 인증 시작' : '이메일로 로그인'}</button>
      </fieldset>
      <p className={styles.divider}>{signup ? '소셜 계정으로 가입' : '소셜 로그인'}</p>
      <div className={styles.providers}>
        <button type="button" aria-label={`카카오로 ${action}`} onClick={() => setMethod('카카오')}><svg viewBox="0 0 24 24" aria-hidden="true"><path fill="#191600" d="M12 3C6.2 3 2 6.4 2 10.6c0 2.7 1.7 5.1 4.5 6.4l-1 3.5c-.1.4.3.7.7.4l3.8-2.6c.7.1 1.3.2 2 .2 5.8 0 10-3.4 10-7.9S17.8 3 12 3Z"/></svg></button>
        <button type="button" aria-label={`Google로 ${action}`} onClick={() => setMethod('Google')}><svg viewBox="0 0 48 48" aria-hidden="true"><path fill="#4285F4" d="M43.6 24.5c0-1.4-.1-2.8-.4-4.1H24v7.8h11a9.4 9.4 0 0 1-4.1 6.2v5h6.6c3.9-3.6 6.1-8.8 6.1-14.9Z"/><path fill="#34A853" d="M24 44c5.5 0 10.1-1.8 13.5-4.6l-6.6-5c-1.8 1.2-4.2 2-6.9 2-5.3 0-9.8-3.6-11.4-8.3H5.8v5.2A20 20 0 0 0 24 44Z"/><path fill="#FBBC05" d="M12.6 28.1a12.3 12.3 0 0 1 0-8.2v-5.2H5.8a20 20 0 0 0 0 18.6Z"/><path fill="#EA4335" d="M24 11.6c3 0 5.6 1 7.7 3l5.8-5.8A19.2 19.2 0 0 0 24 4 20 20 0 0 0 5.8 14.7l6.8 5.2c1.6-4.8 6.1-8.3 11.4-8.3Z"/></svg></button>
        <button type="button" aria-label={`네이버로 ${action}`} onClick={() => setMethod('네이버')}><svg viewBox="0 0 24 24" aria-hidden="true"><path fill="#fff" d="M4 4h5.4l5.2 8V4H20v16h-5.4l-5.2-8v8H4z"/></svg></button>
      </div>
      <Link className={styles.switch} to={signup ? '/login' : '/signup'}>{signup ? '통합 계정으로 로그인' : '통합 회원 가입'}</Link>
      <Link className={styles.guest} to="/reservations/lookup">비회원 예약 조회</Link>
      {method && <CustomerDialog title={method + ' ' + action} onDismiss={() => setMethod(null)}><p>회원 인증을 준비하고 있습니다.</p></CustomerDialog>}
    </section>
  )
}

export { MemberEntry }
