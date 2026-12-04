// A-01 비밀번호 바꾸기(/admin/password). 명세: docs/api/member.md 「A-01 비밀번호 바꾸기」·1.4·1.6
import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import {
  ADMIN_CURRENT_PASSWORD_MISMATCH,
  ApiError,
  changeMyPassword,
  getMe,
  logout,
  UNAUTHORIZED,
} from '../../../api/member.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { ADMIN_LOGIN_PATH, safeReturnPath, useAdminAuthRedirect } from '../../../layouts/adminAuth.js'
import { useMountedRef } from '../../../utils/mounted.js'
import { usePageTitle } from '../../../utils/pageTitle.js'
import { adminPasswordProblem } from '../../../utils/validation.js'
import { AdminAuthFrame } from './AdminAuthFrame.jsx'
import styles from './AdminMember.module.css'

/*
 * 임시 비밀번호로 처음 로그인했을 때 반드시 거치고(관리자 틀이 이리로 보낸다), 머리의 「비밀번호 바꾸기」로 언제든 연다
 * (그 링크는 서버에 이 API 가 생기기 전까지 가짜 데이터로 돌 때만 보인다 — api/member.js 의 isPasswordChangeAvailable).
 * 화면 그림은 없다 — 로그인 화면과 같은 틀에 칸 셋과 규칙 안내를 둔다(명세).
 * 새 비밀번호는 두 번 받아 화면에서 같은지 보고, 서버에는 한 번만 보낸다. 다 되면 가려던 주소나 대시보드로 간다.
 * 이 화면에서는 로그인이 풀렸을 때(401)만 로그인 화면으로 옮긴다. 403(비밀번호를 바꿔야 함)은 이 화면이 받을 일이 없고,
 * 받더라도 제자리로 옮기면 안내 없이 멈추므로 오류 문장으로 보인다.
 */

/** 로그인이 풀렸다(세션이 끝났거나 로그인하지 않았다) */
function isLoggedOut(error) {
  return error instanceof ApiError && error.status === 401 && error.code === UNAUTHORIZED
}
function AdminPasswordChange() {
  usePageTitle('비밀번호 바꾸기')
  const location = useLocation()
  const from = safeReturnPath(location.state?.from)
  const redirect = useAdminAuthRedirect(from)
  const [me, setMe] = useState(null)
  const [error, setError] = useState(null)
  const [retry, setRetry] = useState(0)

  // 로그인한 관리자를 불러온다(아이디와 같은 비밀번호를 막고, 반드시 바꿔야 하는지 본다). 401 이면 로그인 화면으로
  useEffect(() => {
    let ignore = false
    getMe()
      .then((data) => {
        if (!ignore) setMe(data)
      })
      .catch((e) => {
        if (ignore) return
        if (isLoggedOut(e)) redirect(e)
        else setError(e)
      })
    return () => {
      ignore = true
    }
  }, [redirect, retry])

  let content
  if (me) content = <PasswordForm me={me} from={from} redirect={redirect} />
  else if (error)
    content = (
      <ErrorMessage
        error={error}
        onRetry={() => {
          setError(null)
          setRetry((n) => n + 1)
        }}
      />
    )
  else content = <Loading text="로그인을 확인하는 중입니다…" />

  return <AdminAuthFrame title="비밀번호 바꾸기">{content}</AdminAuthFrame>
}

/** 칸 셋(지금 비밀번호·새 비밀번호·새 비밀번호 확인). 틀린 칸 옆에 이유를 보인다 */
function PasswordForm({ me, from, redirect }) {
  const navigate = useNavigate()
  const mounted = useMountedRef()
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [errors, setErrors] = useState({}) // 칸별 이유 { currentPassword, newPassword, confirmPassword }
  const [failure, setFailure] = useState(null) // 칸 옆에 보일 이유가 없는 실패
  const [pending, setPending] = useState(false)
  const next = from ?? '/admin'

  /** 화면에서 볼 수 있는 규칙을 먼저 보고, 맞으면 서버로 보낸다 */
  async function onSubmit(event) {
    event.preventDefault()
    if (pending) return
    const found = {}
    if (currentPassword === '') found.currentPassword = '지금 비밀번호를 입력해 주세요.'
    found.newPassword = adminPasswordProblem(newPassword, me.loginId) ?? undefined
    if (confirmPassword === '') found.confirmPassword = '새 비밀번호를 한 번 더 입력해 주세요.'
    else if (confirmPassword !== newPassword) found.confirmPassword = '새 비밀번호가 서로 다릅니다.'
    setErrors(found)
    setFailure(null)
    if (Object.values(found).some(Boolean)) return

    setPending(true)
    try {
      await changeMyPassword({ currentPassword, newPassword })
    } catch (e) {
      if (!mounted.current) return // 기다리는 사이 다른 화면으로 옮겼다
      setPending(false)
      showFailure(e)
      return
    }
    if (mounted.current) navigate(next, { replace: true })
  }

  // 서버가 거절한 이유를 칸 옆이나 위에 보인다
  function showFailure(e) {
    if (isLoggedOut(e)) {
      redirect(e) // 세션이 끝났다 — 로그인 화면으로
      return
    }
    if (e instanceof ApiError && e.code === ADMIN_CURRENT_PASSWORD_MISMATCH) {
      setCurrentPassword('')
      setErrors({ currentPassword: e.message })
      return
    }
    const reason = e instanceof ApiError ? e.fieldErrors.find((item) => item.field === 'newPassword')?.reason : null
    if (reason) {
      setErrors({ newPassword: reason })
      return
    }
    setFailure(e instanceof ApiError ? e.message : '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.')
  }

  /** 반드시 바꿔야 하는데 지금 못 바꾸면 로그아웃할 수 있게 한다 */
  async function onLogout() {
    if (pending) return
    setPending(true)
    setFailure(null)
    try {
      await logout()
    } catch (e) {
      if (!mounted.current) return
      setPending(false)
      setFailure(e instanceof ApiError ? e.message : '로그아웃하지 못했습니다. 잠시 후 다시 시도해 주세요.')
      return
    }
    if (mounted.current) navigate(ADMIN_LOGIN_PATH, { replace: true })
  }

  return (
    <>
      <p className={styles.lead}>
        {me.passwordChangeRequired
          ? '임시 비밀번호로 로그인했습니다. 관리자 화면을 쓰려면 먼저 비밀번호를 바꿔 주세요.'
          : `${me.name}님의 비밀번호를 바꿉니다. 다른 곳에서 로그인해 둔 화면은 로그아웃됩니다.`}
      </p>
      <form onSubmit={onSubmit} className={styles.form} noValidate>
        {failure && <Notice>{failure}</Notice>}
        <Field id="currentPassword" label="지금 비밀번호" required error={errors.currentPassword}>
          <TextInput
            id="currentPassword"
            type="password"
            value={currentPassword}
            onChange={(e) => setCurrentPassword(e.target.value)}
            error={errors.currentPassword}
            autoComplete="current-password"
            autoFocus
          />
        </Field>
        <Field id="newPassword" label="새 비밀번호" required error={errors.newPassword}>
          <TextInput
            id="newPassword"
            type="password"
            value={newPassword}
            onChange={(e) => setNewPassword(e.target.value)}
            error={errors.newPassword}
            autoComplete="new-password"
          />
        </Field>
        <Field id="confirmPassword" label="새 비밀번호 확인" required error={errors.confirmPassword}>
          <TextInput
            id="confirmPassword"
            type="password"
            value={confirmPassword}
            onChange={(e) => setConfirmPassword(e.target.value)}
            error={errors.confirmPassword}
            autoComplete="new-password"
          />
        </Field>
        <ul className={styles.rules}>
          <li>10자 이상 64자 이하</li>
          <li>영문·숫자·키보드 특수문자만 (한글과 빈칸은 쓸 수 없습니다)</li>
          <li>아이디·지금 비밀번호와 다르게</li>
        </ul>
        <button type="submit" disabled={pending} className={styles.submit}>
          {pending ? '바꾸는 중…' : '비밀번호 바꾸기'}
        </button>
      </form>
      {me.passwordChangeRequired ? (
        <button type="button" onClick={onLogout} disabled={pending} className={styles.secondary}>
          로그아웃
        </button>
      ) : (
        <button type="button" onClick={() => navigate(next, { replace: true })} disabled={pending} className={styles.secondary}>
          바꾸지 않고 돌아가기
        </button>
      )}
    </>
  )
}

export { AdminPasswordChange }
