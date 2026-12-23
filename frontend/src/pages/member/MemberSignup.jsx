// C-20 이메일 가입과 소셜 로그인 뒤 가입
import { useEffect, useRef, useState } from 'react'
import { getTerms } from '../../api/content.js'
import { signupLocal, signupMember } from '../../api/member.js'
import { CheckIcon } from '../../components/Icons.jsx'
import { RichText } from '../../components/RichText.jsx'
import { isValidPhone } from '../../utils/validation.js'
import { formatPhoneInput, PHONE_DIGITS, reformatInput } from '../reservation/inputFormat.js'
import { signupProblems, signupRequest, signupTerms } from './signup.js'
import styles from './Member.module.css'

const ERROR = '[aria-invalid="true"], [data-unverified]'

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
  const [checked, setChecked] = useState({})
  const form = useRef(null)
  const moveTo = useRef('')
  const pressed = useRef(false) // 마우스를 누르고 있는 동안 true

  // 가입하지 못하면 고칠 칸으로 옮긴다. 보내는 동안 잠긴 칸이 풀린 뒤에 옮기고, 고칠 칸이 없으면 가입 단추로 돌아간다.
  useEffect(() => {
    if (!moveTo.current || saving || !form.current) return
    const target = form.current.querySelector(moveTo.current) ?? form.current.querySelector('button:not([type="button"])')
    moveTo.current = ''
    target.scrollIntoView({ block: 'center' })
    target.focus({ preventScroll: true })
  })

  useEffect(() => {
    let current = true
    getTerms().then((data) => { if (current) setTerms(signupTerms(data)) },
      () => { if (current) setTerms([]) })
    return () => { current = false }
  }, [revision])

  useEffect(() => {
    const track = (event) => { pressed.current = event.type === 'mousedown' }
    window.addEventListener('mousedown', track, true)
    window.addEventListener('mouseup', track, true)
    return () => {
      window.removeEventListener('mousedown', track, true)
      window.removeEventListener('mouseup', track, true)
    }
  }, [])

  // 판이 바뀌면 선택 동의까지 다시 받는다.
  function reload() {
    setAgreed([])
    setTerms(null)
    setRevision((n) => n + 1)
  }

  const local = pending ? null : { email, password }
  const values = { signupId: pending?.signupId, local, name, phone, verified, terms: terms ?? [], agreed }
  const problems = signupProblems(values)

  // 서버가 알린 이유를 먼저 보인다. 화면에서 찾은 이유는 칸을 벗어나거나 가입을 누른 뒤에 보인다.
  const reason = (key) => errors[key] || (checked[key] && problems[key])
  const invalid = (key, help) => ({
    'aria-invalid': reason(key) ? true : undefined,
    'aria-describedby': [help, reason(key) && `signup-${key}-error`].filter(Boolean).join(' ') || undefined,
  })
  const message = (key) => reason(key) && <p id={`signup-${key}-error`} role="alert">{reason(key)}</p>

  // 칸을 벗어나면 이유를 보인다. 누르는 도중에 끼우면 누른 것이 밀려 클릭이 먹지 않으므로 마우스를 뗀 뒤에 보인다.
  function check(key, event) {
    if (!event.target.value) return
    const show = () => setChecked((now) => ({ ...now, [key]: true }))
    if (pressed.current) window.addEventListener('mouseup', () => setTimeout(show), { once: true })
    else show()
  }

  // 고친 칸에 서버가 알렸던 이유를 지운다.
  function clear(...keys) {
    if (keys.some((key) => errors[key])) setErrors({ ...errors, ...Object.fromEntries(keys.map((key) => [key, ''])), form: '' })
  }

  // 숫자 11자리까지만 받는다. 번호가 그대로면 본인인증도 그대로 둔다.
  function changePhone(event) {
    const next = reformatInput(event.target, formatPhoneInput, PHONE_DIGITS, phone)
    if (next === phone) return
    setPhone(next)
    setVerified('')
    clear('phone')
  }

  // 번호가 틀렸으면 이유를 보이고 번호 칸으로 돌아간다.
  function verify() {
    if (isValidPhone(phone)) return setVerified(phone)
    setChecked({ ...checked, phone: true })
    moveTo.current = '[type="tel"]'
  }

  // 가입만으로는 로그인되지 않는다. 가입한 방식으로 다시 로그인한다.
  async function submit(event) {
    event.preventDefault()
    if (submitting.current || saving || leaving) return
    if (Object.keys(problems).length) {
      setChecked(Object.fromEntries(Object.keys(problems).map((key) => [key, true])))
      moveTo.current = ERROR
      return
    }
    const request = signupRequest(values)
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
      moveTo.current = ERROR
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
    <form ref={form} onSubmit={submit} method="post" autoComplete="off" noValidate>
      <fieldset disabled={saving || leaving}>
        {local && <>
          <input required name="email" aria-label="이메일" placeholder="이메일" inputMode="email" autoComplete="username"
            {...invalid('email')} onBlur={(e) => check('email', e)}
            value={email} onChange={(e) => { setEmail(e.target.value); clear('email', 'password') }} />
          {message('email')}
          <input required type="password" name="password" aria-label="비밀번호" placeholder="비밀번호" autoComplete="new-password"
            {...invalid('password', 'password-help')} onBlur={(e) => check('password', e)}
            value={password} onChange={(e) => { setPassword(e.target.value); clear('password') }} />
          <small id="password-help">영문, 숫자, 특수문자로 8~32자를 입력해 주세요.</small>
          {message('password')}
        </>}
        <input required aria-label="이름" placeholder="이름" maxLength={50} {...invalid('name')} onBlur={(e) => check('name', e)}
          value={name} onChange={(e) => { setName(e.target.value); clear('name') }} />
        {message('name')}
        <input type="tel" required aria-label="휴대폰 번호" placeholder="휴대폰 번호 (010-0000-0000)"
          {...invalid('phone')} onBlur={(e) => check('phone', e)} value={phone} onChange={changePhone} />
        {message('phone')}
        <button type="button" disabled={!!verified} onClick={verify} data-unverified={reason('verified') ? '' : undefined}
          aria-describedby={reason('verified') ? 'signup-verified-error' : undefined}
          className={verified ? styles.verified : undefined}>
          {verified ? <><CheckIcon size={18} />본인인증 완료 (시험용)</> : '휴대폰 본인인증 (시험용)'}
        </button>
        {message('verified')}
        {terms.map((term) => (
          <div className={styles.term} key={term.id}>
            <label><input type="checkbox" required={term.required} checked={agreed.includes(term.id)}
              {...(term.required && !agreed.includes(term.id) && invalid('agreedTermIds'))}
              onChange={(e) => setAgreed(e.target.checked ? [...agreed, term.id] : agreed.filter((id) => id !== term.id))} />
              {term.required ? '(필수)' : '(선택)'} {term.title}</label>
            <details><summary>내용 보기</summary><RichText html={term.contentHtml} /></details>
          </div>
        ))}
        {message('agreedTermIds')}
        {errors.form && <p role="alert">{errors.form}</p>}
        <button className={styles.submit} disabled={saving}>{saving ? '처리 중…' : local ? '회원가입' : '가입하고 로그인'}</button>
      </fieldset>
    </form>
  )
}
