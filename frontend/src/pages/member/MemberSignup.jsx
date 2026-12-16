// C-20 소셜 로그인 뒤 가입
import { useEffect, useState } from 'react'
import { getTerms } from '../../api/content.js'
import { signupMember } from '../../api/member.js'
import { RichText } from '../../components/RichText.jsx'
import { MEMBER_PROVIDER_LABEL } from '../../utils/labels.js'
import { isValidPhone } from '../../utils/validation.js'
import { signupRequest, signupTerms } from './signup.js'
import styles from './Member.module.css'

// 약관만 다시 읽어도 처음 받은 가입 대기 번호는 바뀌지 않는다.
export function MemberSignup({ pending, login, leaving, saving, setSaving, restart }) {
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

  const request = signupRequest({ signupId: pending.signupId, name, phone, verified, terms: terms ?? [], agreed })

  // 가입이 끝나도 로그인 권한은 없으므로 같은 제공자에게 다시 보낸다.
  async function submit(event) {
    event.preventDefault()
    if (!request || saving || leaving) return
    setSaving(true)
    setErrors({})
    try {
      const result = await signupMember(request)
      if (result.provider !== pending.provider) restart('가입 정보를 확인할 수 없습니다.')
      else login(result.provider)
    } catch (err) {
      if (err.code === 'MEMBER_SIGNUP_EXPIRED') restart('가입 시간이 지났습니다.')
      else if (err.code === 'MEMBER_ALREADY_REGISTERED') restart('이미 가입한 계정입니다.')
      else if (err.code === 'INVALID_INPUT') {
        const fields = Object.fromEntries(err.fieldErrors.map(({ field, reason }) => [field, reason]))
        if (fields.agreedTermIds) reload()
        setErrors({ ...fields, form: '입력한 내용과 약관 동의를 다시 확인해 주세요.' })
      } else setErrors({ form: '가입을 마치지 못했습니다. 잠시 후 다시 시도해 주세요.' })
      setSaving(false)
    }
  }

  if (!terms) return <p role="status">약관을 불러오고 있습니다.</p>
  if (!terms.length) return <>
    <p role="alert">필수 약관을 불러오지 못했습니다. 약관을 다시 불러와 주세요.</p>
    <button type="button" onClick={reload}>약관 다시 불러오기</button>
  </>
  return (
    <form onSubmit={submit} autoComplete="off">
      <fieldset disabled={saving || leaving}>
        <legend>{MEMBER_PROVIDER_LABEL[pending.provider]} 계정으로 가입</legend>
        <label>이름<input required maxLength={50} value={name} onChange={(e) => setName(e.target.value)} /></label>
        {errors.name && <p role="alert">{errors.name}</p>}
        <label>휴대폰 번호<input type="tel" required placeholder="010-0000-0000" value={phone}
          onChange={(e) => { setPhone(e.target.value); setVerified('') }} /></label>
        {errors.phone && <p role="alert">{errors.phone}</p>}
        <small>010으로 시작하는 11자리 번호를 입력해 주세요. 실제 문자는 발송되지 않습니다.</small>
        <button type="button" disabled={!isValidPhone(phone) || !!verified} onClick={() => setVerified(phone)}>
          {verified ? '본인인증 완료 (시험용)' : '휴대폰 본인인증 (시험용)'}
        </button>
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
        <button className={styles.submit} disabled={!request || saving}>{saving ? '처리 중…' : '가입하고 로그인'}</button>
      </fieldset>
    </form>
  )
}
