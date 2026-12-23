// C-22 자체 계정 비밀번호 찾기
import { useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { memberPreview, passwordResetEnabled, resetLocalPassword } from '../../api/member.js'
import { CheckIcon } from '../../components/Icons.jsx'
import { isValidPhone, normalizePhone } from '../../utils/validation.js'
import { formatPhoneInput, PHONE_DIGITS, reformatInput } from '../reservation/inputFormat.js'
import { passwordProblem } from './password.js'
import styles from './Member.module.css'

// 링크를 숨긴 환경에서는 주소로 들어와도 입력을 받지 않는다.
export function PasswordReset() {
  return (
    <section className={styles.entry} aria-labelledby="reset-title">
      <h1 id="reset-title">비밀번호 찾기</h1>
      {passwordResetEnabled ? <ResetForm /> : <p>지금은 쓸 수 없습니다.</p>}
      <Link to="/login">로그인으로 돌아가기</Link>
    </section>
  )
}

// 가입할 때와 같은 시험용 인증을 새로 받는다.
function ResetForm() {
  const [email, setEmail] = useState('')
  const [phone, setPhone] = useState('')
  const [verified, setVerified] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [errors, setErrors] = useState({})
  const [saving, setSaving] = useState(false)
  const [done, setDone] = useState(false)
  const submitting = useRef(false)
  const problem = passwordProblem(newPassword)
  const ready = email.trim() && isValidPhone(phone) && verified === phone && !problem

  // 숫자 11자리까지만 받는다. 번호가 그대로면 본인인증도 그대로 둔다.
  function changePhone(event) {
    const next = reformatInput(event.target, formatPhoneInput, PHONE_DIGITS, phone)
    if (next === phone) return
    setPhone(next)
    setVerified('')
  }

  // 결과로 계정 유무나 번호 일치 여부를 알리지 않는다.
  async function submit(event) {
    event.preventDefault()
    if (!ready || submitting.current) return
    submitting.current = true
    setSaving(true)
    setErrors({})
    try {
      await resetLocalPassword({ email: email.trim(), phone: normalizePhone(phone), newPassword })
      setNewPassword('')
      setDone(true)
    } catch (err) {
      if (err.code === 'INVALID_INPUT') {
        const fields = Object.fromEntries(err.fieldErrors.map(({ field, reason }) => [field, reason]))
        setErrors({ ...fields, form: '입력한 내용을 다시 확인해 주세요.' })
      } else {
        setErrors({ form: '지금은 쓸 수 없습니다.' })
      }
      submitting.current = false
      setSaving(false)
    }
  }

  if (done) return <p role="status">새 비밀번호로 로그인해 보세요. 실패하면 비밀번호를 반복해서 입력하지 말고 10분 뒤에 다시 재설정해 주세요.</p>

  return <>
    <p className={styles.note}>
      {memberPreview && '체험 화면입니다. '}
      시험용 인증은 문자 발송이나 휴대폰 소유 확인을 하지 않습니다.
      이메일과 번호를 알면 누구나 비밀번호를 바꿀 수 있습니다. 가짜 정보와 시험용 비밀번호만 입력해 주세요.
    </p>
    <form onSubmit={submit} method="post">
      <fieldset disabled={saving}>
        <input required name="email" aria-label="이메일" placeholder="이메일" inputMode="email" autoComplete="username"
          value={email} onChange={(e) => setEmail(e.target.value)} />
        {errors.email && <p role="alert">{errors.email}</p>}
        <input type="tel" required aria-label="가입할 때 쓴 휴대폰 번호" placeholder="가입할 때 쓴 휴대폰 번호" autoComplete="tel-national"
          aria-describedby="phone-help" value={phone} onChange={changePhone} />
        {errors.phone && <p role="alert">{errors.phone}</p>}
        <small id="phone-help">010으로 시작하는 11자리 번호를 입력해 주세요.</small>
        <button type="button" disabled={!isValidPhone(phone) || !!verified} onClick={() => setVerified(phone)}
          className={verified ? styles.verified : undefined}>
          {verified ? <><CheckIcon size={18} />본인인증 완료 (시험용)</> : '휴대폰 본인인증 (시험용)'}
        </button>
        {verified && <>
          <input required type="password" name="newPassword" aria-label="새 비밀번호" placeholder="새 비밀번호" autoComplete="new-password"
            aria-describedby="password-help" value={newPassword} onChange={(e) => setNewPassword(e.target.value)} />
          <small id="password-help">영문, 숫자, 특수문자로 8~32자를 입력해 주세요.</small>
          {newPassword && problem && <p role="status">{problem}</p>}
          {errors.newPassword && <p role="alert">{errors.newPassword}</p>}
        </>}
        {errors.form && <p role="alert">{errors.form}</p>}
        <button className={styles.submit} disabled={!ready || saving}>{saving ? '처리 중…' : '비밀번호 재설정'}</button>
      </fieldset>
    </form>
  </>
}
