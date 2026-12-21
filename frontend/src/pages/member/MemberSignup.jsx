// C-20 이메일 가입과 소셜 로그인 뒤 가입
import { useEffect, useRef, useState } from 'react'
import { getTerms } from '../../api/content.js'
import { signupLocal, signupMember } from '../../api/member.js'
import { passwordProblem } from './password.js'
import { RichText } from '../../components/RichText.jsx'
import { MEMBER_PROVIDER_LABEL } from '../../utils/labels.js'
import { isValidPhone } from '../../utils/validation.js'
import { signupRequest, signupTerms } from './signup.js'
import styles from './Member.module.css'

// 약관만 다시 읽어도 처음 받은 가입 대기 번호는 바뀌지 않는다.
export function MemberSignup({ pending, login, leaving, saving, setSaving, restart, onSuccess }) {
  const submitting = useRef(false)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [name, setName] = useState('')
  const [phone, setPhone] = useState('')
  const [verified, setVerified] = useState('')
  const [terms, setTerms] = useState(null)
  const [revision, setRevision] = useState(0)
  const [agreed, setAgreed] = useState([])
  const [errors, setErrors] = useState({})

  useEffect(() => {
    let current = true
    getTerms().then((data) => { if (current) setTerms(signupTerms(data)) },
      () => { if (current) setTerms([]) })
    return () => { current = false }
  }, [revision])

  // 판이 바뀌면 선택 동의까지 다시 받는다.
  function reload() {
    setAgreed([])
    setTerms(null)
    setRevision((n) => n + 1)
  }

  const local = pending ? null : { email, password }
  const request = signupRequest({ signupId: pending?.signupId, local, name, phone, verified, terms: terms ?? [], agreed })

  // 서버는 비밀번호와 이메일도 비교하므로 둘 중 하나가 바뀌면 이전 검사 결과를 지운다.
  function clearPasswordError() {
    if (errors.password) setErrors({ ...errors, password: '', form: '' })
  }

  // 가입만으로는 로그인되지 않는다. 가입한 방식으로 다시 로그인한다.
  async function submit(event) {
    event.preventDefault()
    if (!request || submitting.current || saving || leaving) return
    submitting.current = true
    setSaving(true)
    setErrors({})
    try {
      if (local) {
        await signupLocal(request)
        onSuccess()
        return
      }
      const result = await signupMember(request)
      if (result.provider !== pending.provider) restart('가입 정보를 확인할 수 없습니다.')
      else login(result.provider)
    } catch (err) {
      if (local && err.code === 'MEMBER_ALREADY_REGISTERED') {
        setErrors({ email: '이미 가입한 이메일입니다. 다른 이메일을 입력하거나 로그인해 주세요.' })
      } else if (!local && err.code === 'MEMBER_SIGNUP_EXPIRED') restart('가입 시간이 지났습니다.')
      else if (err.code === 'MEMBER_ALREADY_REGISTERED') restart('이미 가입한 계정입니다.')
      else if (err.code === 'INVALID_INPUT') {
        const fields = Object.fromEntries(err.fieldErrors.map(({ field, reason }) => [field, reason]))
        if (fields.agreedTermIds) reload()
        setErrors({ ...fields, form: '입력한 내용과 약관 동의를 다시 확인해 주세요.' })
      } else setErrors({ form: '가입을 마치지 못했습니다. 잠시 후 다시 시도해 주세요.' })
      submitting.current = false
      setSaving(false)
    }
  }

  if (!terms) return <p role="status">약관을 불러오고 있습니다.</p>
  if (!terms.length) return <>
    <p role="alert">필수 약관을 불러오지 못했습니다. 약관을 다시 불러와 주세요.</p>
    <button type="button" onClick={reload}>약관 다시 불러오기</button>
  </>
  return (
    <form onSubmit={submit} method="post" autoComplete="off">
      <fieldset disabled={saving || leaving}>
        <legend>{local ? '이메일로 가입' : MEMBER_PROVIDER_LABEL[pending.provider] + ' 계정으로 가입'}</legend>
        {local && <>
          <label>이메일<input required name="email" inputMode="email" autoComplete="username"
            value={email} onChange={(e) => { setEmail(e.target.value); clearPasswordError() }} /></label>
          {errors.email && <p role="alert">{errors.email}</p>}
          <label>비밀번호<input required type="password" name="password" autoComplete="new-password"
            aria-describedby="password-help" value={password}
            onChange={(e) => { setPassword(e.target.value); clearPasswordError() }} /></label>
          <small id="password-help">15자 이상, 72바이트 이하로 입력해 주세요. 한글은 한 글자에 3바이트입니다.</small>
          {password && passwordProblem(password) && <p role="status">{passwordProblem(password)}</p>}
          {errors.password && <p role="alert">{errors.password}</p>}
        </>}
        <label>이름<input required maxLength={50} value={name} onChange={(e) => setName(e.target.value)} /></label>
        {errors.name && <p role="alert">{errors.name}</p>}
        <label>휴대폰 번호<input type="tel" required placeholder="010-0000-0000" value={phone}
          onChange={(e) => { setPhone(e.target.value); setVerified('') }} /></label>
        {errors.phone && <p role="alert">{errors.phone}</p>}
        <small>010으로 시작하는 11자리 번호를 입력해 주세요. 시험용 인증은 문자를 보내지 않고 휴대폰 소유를 확인하지 않습니다.</small>
        <button type="button" disabled={!isValidPhone(phone) || !!verified} onClick={() => setVerified(phone)}>
          {verified ? '본인인증 완료 (시험용)' : '휴대폰 본인인증 (시험용)'}
        </button>
        {local && <small>이메일은 계정 식별, 로그인, 비밀번호 찾기에 씁니다. 이메일 소유를 확인하지 않아
          다른 사람이 먼저 가입할 수 있고, 이메일과 휴대폰 번호를 알면 비밀번호를 바꿀 수 있습니다.
          가짜 정보만 입력해 주세요.</small>}
        {terms.map((term) => (
          <div className={styles.term} key={term.id}>
            <label><input type="checkbox" required={term.required} checked={agreed.includes(term.id)}
              onChange={(e) => setAgreed(e.target.checked ? [...agreed, term.id] : agreed.filter((id) => id !== term.id))} />
              {term.required ? '(필수)' : '(선택)'} {term.title}</label>
            <details><summary>내용 보기</summary><RichText html={term.contentHtml} /></details>
          </div>
        ))}
        {errors.agreedTermIds && <p role="alert">{errors.agreedTermIds}</p>}
        {errors.form && <p role="alert">{errors.form}</p>}
        <button className={styles.submit} disabled={!request || saving}>{saving ? '처리 중…' : local ? '회원가입' : '가입하고 로그인'}</button>
      </fieldset>
    </form>
  )
}
