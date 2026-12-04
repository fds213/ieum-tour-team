// A-01 관리자 로그인. 명세: docs/api/member.md 「A-01 로그인」·1.6 · 화면 그림: docs/ui/admin.md A-01
import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { ApiError, getLoginDemo, login } from '../../../api/member.js'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { safeReturnPath } from '../../../layouts/adminAuth.js'
import { useMountedRef } from '../../../utils/mounted.js'
import { usePageTitle } from '../../../utils/pageTitle.js'
import { AdminAuthFrame } from './AdminAuthFrame.jsx'
import styles from './AdminMember.module.css'

/*
 * 로그인하면 가려던 주소(관리자 틀이 state.from 으로 넘긴다), 없으면 대시보드(/admin)로 간다. 그 주소의 관리자 틀이
 * 내 정보(GET /api/admin/me)를 불러 갈 곳을 다시 정한다 — 임시 비밀번호면 비밀번호 바꾸기 화면(member.md 1.6).
 * 여기서 내 정보까지 부르면, 로그인은 됐는데 내 정보만 실패했을 때 로그인 화면에 갇힌다.
 * 틀리면(401 LOGIN_FAILED) 받은 문장을 그대로 보이고 비밀번호 칸을 비운다. 틀린 까닭은 서버가 가르지 않는다(member.md 1.3).
 */
function AdminLogin() {
  usePageTitle('관리자 로그인')
  const navigate = useNavigate()
  const location = useLocation()
  const from = safeReturnPath(location.state?.from)
  const mounted = useMountedRef()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [pending, setPending] = useState(false)
  const [failure, setFailure] = useState(null) // 위에 보일 문장
  const [emptyFields, setEmptyFields] = useState({}) // 비워 둔 칸 { username: true, password: true }
  const demo = getLoginDemo() // 가짜 데이터로 돌 때만 시험용 계정, 실제 서버면 null

  /** 로그인하고 갈 곳으로 옮긴다 */
  async function onSubmit(event) {
    event.preventDefault()
    if (pending) return
    // 빈 칸은 보내기 전에 막는다. 아이디는 서버처럼 앞뒤 빈칸을 지우고 보고, 비밀번호는 그대로 본다
    const empty = { username: username.trim() === '', password: password === '' }
    setEmptyFields(empty)
    if (empty.username || empty.password) return

    setPending(true)
    setFailure(null)
    try {
      await login({ username, password })
    } catch (error) {
      if (!mounted.current) return // 기다리는 사이 다른 화면으로 옮겼다
      setPending(false)
      setPassword('')
      setFailure(
        error instanceof ApiError ? error.message : '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.',
      )
      return
    }
    if (mounted.current) navigate(from ?? '/admin', { replace: true })
  }

  return (
    <AdminAuthFrame title="관리자 로그인">
      <form onSubmit={onSubmit} className={styles.form} noValidate>
        <Field id="username" label="아이디" error={emptyFields.username ? '아이디를 입력해 주세요.' : undefined}>
          <TextInput
            id="username"
            name="username"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            error={emptyFields.username ? '아이디를 입력해 주세요.' : undefined}
            autoComplete="username"
            autoCapitalize="none"
            spellCheck={false}
            maxLength={100}
            autoFocus
          />
        </Field>
        <Field id="password" label="비밀번호" error={emptyFields.password ? '비밀번호를 입력해 주세요.' : undefined}>
          <TextInput
            id="password"
            name="password"
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            error={emptyFields.password ? '비밀번호를 입력해 주세요.' : undefined}
            autoComplete="current-password"
          />
        </Field>
        {/* 실패 안내는 비밀번호 칸과 로그인 단추 사이(화면 그림의 3) */}
        {failure && <Notice>{failure}</Notice>}
        <button type="submit" disabled={pending} className={styles.submit}>
          {pending ? '로그인하는 중…' : '로그인'}
        </button>
      </form>
      {demo && <DemoHint demo={demo} />}
    </AdminAuthFrame>
  )
}

// 가짜 데이터로 돌 때만: 로그인해 볼 수 있는 시험용 계정
function DemoHint({ demo }) {
  return (
    <aside className={styles.demo}>
      <p className={styles.demoTitle}>시험용 계정 (가짜 데이터)</p>
      <ul className={styles.demoList}>
        {demo.map((item) => (
          <li key={item.loginId}>
            <span className={styles.mono}>{item.loginId}</span> / <span className={styles.mono}>{item.password}</span>
            <br />
            {item.note}
          </li>
        ))}
      </ul>
    </aside>
  )
}

export { AdminLogin }
