// C-20 가입 약관은 예약용 required·agreeAtBooking과 따로 고른다.
import { isValidPhone, normalizePhone } from '../../utils/validation.js'
import { passwordProblem } from './password.js'

/** 서버가 고른 현재 판 중 필수 둘이 모두 있어야 가입할 수 있다. */
export function signupTerms(terms) {
  const find = (type) => terms.find((term) => term.termsType === type)
  const required = [find('SERVICE'), find('SIGNUP_PRIVACY_CONSENT')]
  if (required.some((term) => !term)) return []
  const marketing = find('MARKETING')
  return [...required, ...(marketing ? [marketing] : [])].map((term) => ({
    ...term, required: term.termsType !== 'MARKETING',
  }))
}

/** 인증한 휴대폰과 현재 동의한 판에 가입 방식별 입력만 더한다. */
export function signupRequest({ signupId, local, name, phone, verified, terms, agreed }) {
  if (!name.trim() || name.trim().length > 50 || !isValidPhone(phone) || verified !== phone) return null
  if (!terms.length || terms.some((term) => term.required && !agreed.includes(term.id))) return null
  const agreedTermIds = terms.filter((term) => agreed.includes(term.id)).map((term) => term.id)
  const common = { name: name.trim(), phone: normalizePhone(phone), agreedTermIds }
  if (!local) return { ...common, signupId }
  if (!local.email.trim() || passwordProblem(local.password)) return null
  return { ...common, email: local.email.trim(), password: local.password }
}
