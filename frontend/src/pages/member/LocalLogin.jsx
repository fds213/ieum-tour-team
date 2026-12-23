// C-21 이메일과 비밀번호로 로그인
import { useRef, useState } from 'react'
import { loginLocal, LOGIN_FAILED } from '../../api/member.js'
import styles from './Member.module.css'

// 비밀번호 관리자가 채운 값도 제출 시점에 그대로 읽는다.
export function LocalLogin({ saving, setSaving, onSuccess }) {
  const [error, setError] = useState('')
  const submitting = useRef(false)

  // 로그인 응답에는 이름이 없다. /login/complete 에서 새 세션으로 내 정보를 확인한다.
  async function submit(event) {
    event.preventDefault()
    if (submitting.current) return
    submitting.current = true
    const form = event.currentTarget
    const data = new FormData(form)
    setSaving(true)
    setError('')
    try {
      await loginLocal({ email: data.get('email').trim(), password: data.get('password') })
      onSuccess()
    } catch (err) {
      form.elements.password.value = ''
      setError(err.code === LOGIN_FAILED ? err.message : '로그인하지 못했습니다. 잠시 후 다시 시도해 주세요.')
      submitting.current = false
      setSaving(false)
    }
  }

  return (
    <form onSubmit={submit} method="post">
      <fieldset disabled={saving}>
        <input name="email" aria-label="이메일" placeholder="이메일" required inputMode="email" autoComplete="username" />
        <input name="password" aria-label="비밀번호" placeholder="비밀번호" required type="password" autoComplete="current-password" />
        {error && <p role="alert">{error}</p>}
        <button className={styles.submit}>{saving ? '로그인 중…' : '로그인'}</button>
      </fieldset>
    </form>
  )
}
