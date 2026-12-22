// A-31 관리자 예약 상세 표시 계산
import { formatDateTime, formatPrice } from '../../../utils/format.js'
import {
  AGE_TYPE_LABEL, PAYMENT_PLAN_LABEL, PAYMENT_STATUS_LABEL, RESERVATION_STATUS_LABEL,
} from '../../../utils/labels.js'

/** 연령과 가격이 같은 여행자만 묶어 산출 내역을 만들고 서버 총액과 일치하는지 비교한다. */
export function totalBreakdown({ travelers = [], options = [], totalAmount }) {
  const sum = travelers.reduce((n, t) => n + t.price, 0) + options.reduce((n, o) => n + o.amount, 0)
  const groups = Object.groupBy(travelers, (t) => `${AGE_TYPE_LABEL[t.ageType] ?? t.ageType} ${formatPrice(t.price)}`)
  const parts = Object.entries(groups).map(([label, group]) => (group.length > 1 ? `${label} × ${group.length}` : label))
  parts.push(...options.map((o) => `${o.name} ${formatPrice(o.amount)}`))
  return { formula: parts.join(' + '), sum, matched: sum === totalAmount }
}

/** 결제 방식에 따라 전액은 입금 기한, 분할은 예약금과 두 기한으로 나눠 돌려준다. */
export function paymentSchedule({ paymentPlan, depositAmount, depositDueAt, balanceDueAt }) {
  const rows = [{ label: '결제 방식', value: PAYMENT_PLAN_LABEL[paymentPlan] ?? paymentPlan }]
  if (paymentPlan === 'FULL') {
    rows.push({ label: '입금 기한', value: depositDueAt ? formatDateTime(depositDueAt) : '–', numeric: Boolean(depositDueAt) })
    return rows
  }
  rows.push(
    { label: '예약금', value: formatPrice(depositAmount), numeric: true },
    { label: '예약금 기한', value: depositDueAt ? formatDateTime(depositDueAt) : '–', numeric: Boolean(depositDueAt) },
    { label: '잔금 기한', value: balanceDueAt ? formatDateTime(balanceDueAt) : '–', numeric: Boolean(balanceDueAt) },
  )
  return rows
}

/** 상태 이력 한 건의 구분과 변경 전후 이름, 담당자를 정리한다. 모르는 코드는 원래 값을 유지한다. */
export function historyEntryView(entry) {
  const { field, fromValue, toValue, changedByType, changedByName, createdAt, reason } = entry
  const booking = field === 'STATUS'
  const payment = field === 'PAYMENT_STATUS'
  const labels = booking ? RESERVATION_STATUS_LABEL : payment ? PAYMENT_STATUS_LABEL : {}
  const kind = booking ? '예약상태' : payment ? '결제상태' : field
  const kindCode = booking ? 'STATUS' : payment ? 'PAYMENT_STATUS' : 'OTHER'
  const fromLabel = fromValue ? (labels[fromValue] ?? fromValue) : null
  const toLabel = toValue ? (labels[toValue] ?? toValue) : ''
  const actor = changedByType === 'ADMIN' ? changedByName || '관리자' : changedByType === 'CUSTOMER' ? '고객' : '시스템'
  return { kind, kindCode, labels, fromValue, toValue, fromLabel, toLabel, actor, createdAt, reason }
}

/** 상태 줄 가까이 보여 줄 확정·거절·취소 결과를 현재 예약상태에 맞춰 고른다. */
export function visibleActionNotice(actionNotice, reservation) {
  if (!actionNotice || !reservation) return null
  if (actionNotice.kind === 'success') {
    const valid = reservation.status === actionNotice.fromStatus || reservation.status === actionNotice.targetStatus
    return valid ? { tone: 'info', text: actionNotice.text } : null
  }
  if (actionNotice.kind === 'error') {
    return actionNotice.activeStatuses.includes(reservation.status) ? null : { tone: 'error', text: actionNotice.text }
  }
  return null
}

/** 거래가 없다는 응답은 승인 시작 한 시간 뒤부터 담당자가 직접 확인하고 끝낼 수 있다. */
export function closeAvailableAt({ status, resultCode, confirmStartedAt }) {
  if (status !== 'CHECK_REQUIRED' || !['NOT_FOUND_PAYMENT', 'OTHER_PAYMENT'].includes(resultCode)) return null
  const start = Date.parse(confirmStartedAt)
  return Number.isFinite(start) ? start + 3_600_000 : null
}
