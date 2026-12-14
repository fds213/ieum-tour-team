// A-49 사이트 설정 — 읽기 전용 값과 화면에서만 쓰는 값은 저장 요청에 넣지 않는다.
import { SNS_LABEL } from '../../../utils/labels.js'

const TEXT_FIELDS = [
  'companyName', 'ceoName', 'businessNo', 'tourismBusinessNo', 'mailOrderBusinessNo',
  'address', 'guaranteeInsurance', 'phone', 'email', 'businessHours', 'lunchHours',
  'logoUrl', 'kakaoChannelUrl',
]
const BANK_FIELDS = ['bankName', 'accountNo', 'accountHolder']
const LUNCH = /^([01]\d|2[0-3]):[0-5]\d~([01]\d|2[0-3]):[0-5]\d$/

/** 빈 칸은 null로 보내고, 앞뒤 공백을 정리한다. */
function text(value) {
  return value?.trim() || null
}

/** 금액을 반올림하거나 빈 칸을 0원으로 바꾸지 않는다. */
function integer(value, max, field, errors) {
  const raw = String(value ?? '').trim()
  const number = Number(raw)
  if (!/^\d+$/.test(raw) || !Number.isSafeInteger(number) || number > max) {
    errors[field] = `0부터 ${max.toLocaleString('ko-KR')}까지 정수로 입력해 주세요.`
  }
  return number
}

/** 주소 전체가 필요한 칸에서 상대 주소와 다른 프로토콜을 거른다. */
function checkUrl(value, field, errors) {
  const url = URL.canParse(value) ? new URL(value) : null
  if (!/^https?:\/\/[^/\s]/i.test(value) || /\s/.test(value) || !url || url.username || url.password) {
    errors[field] = '계정 정보 없이 http:// 또는 https://로 시작하는 주소를 입력해 주세요. 포트 번호는 0부터 65535까지입니다.'
  }
}

/** 입력값을 전체 수정 요청으로 바꾸고, 잘못된 칸을 서버와 같은 이름으로 돌려준다. */
export function siteSettingsRequest(form) {
  const errors = {}
  const request = Object.fromEntries(TEXT_FIELDS.map((key) => [key, text(form[key])]))
  request.version = form.version
  if (!request.companyName) errors.companyName = '상호를 입력해 주세요.'
  if (request.lunchHours && !LUNCH.test(request.lunchHours)) errors.lunchHours = '12:00~13:00 형식으로 입력해 주세요.'
  for (const key of ['logoUrl', 'kakaoChannelUrl']) {
    if (request[key]) checkUrl(request[key], key, errors)
  }

  const bank = Object.fromEntries(BANK_FIELDS.map((key) => [key, text(form.bankAccount?.[key])]))
  request.bankAccount = Object.values(bank).some(Boolean) ? bank : null
  for (const key of BANK_FIELDS) {
    if (request.bankAccount && !bank[key]) errors[`bankAccount.${key}`] = '계좌 정보 세 칸을 모두 입력해 주세요.'
  }

  for (const key of ['relatedLinks', 'snsLinks']) {
    request[key] = form[key].map((row, index) => {
      const field = `${key}[${index}]`
      const url = text(row.url)
      checkUrl(url, `${field}.url`, errors)
      if (key === 'snsLinks') {
        if (!Object.hasOwn(SNS_LABEL, row.type)) errors[`${field}.type`] = 'SNS 종류를 선택해 주세요.'
        return { type: row.type, url }
      }
      const name = text(row.name)
      if (!name) errors[`${field}.name`] = '링크 이름을 입력해 주세요.'
      return { name, url }
    })
  }
  request.unpaidReleaseDays = integer(form.unpaidReleaseDays, 2147483647, 'unpaidReleaseDays', errors)
  const limit = String(form.domesticFullPaymentLimitAmount ?? '').trim()
  request.domesticFullPaymentLimitAmount = limit === '' ? null
    : integer(limit, Number.MAX_SAFE_INTEGER, 'domesticFullPaymentLimitAmount', errors)
  return { request, errors }
}

/** 목록을 바꿔도 같은 항목에 오류를 표시하고, 직접 고친 칸의 오류만 다시 판단한다. */
export function siteSettingsErrors(errors, form, next, edited) {
  if (!Object.keys(errors).length) return errors
  const remaining = siteSettingsRequest(next).errors
  const updated = {}
  for (const [field, message] of Object.entries(errors)) {
    const [, list, index, suffix] = field.match(/^(relatedLinks|snsLinks)\[(\d+)\](.*)$/) ?? []
    if (list === edited) {
      const position = next[list].indexOf(form[list][index])
      if (position >= 0) updated[`${list}[${position}]${suffix}`] = message
    } else if (!(field === edited || field.startsWith(edited + '.')) || remaining[field]) {
      updated[field] = message
    }
  }
  return updated
}
