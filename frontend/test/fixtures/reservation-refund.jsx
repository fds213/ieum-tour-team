import { flushSync } from 'react-dom'
import { createRoot } from 'react-dom/client'
import { adminReservationDetailMock } from '../../src/mocks/reservation.js'
import { ReservationCancellation } from '../../src/pages/admin/reservation/ReservationCancellation.jsx'

const scenario = new URLSearchParams(location.search).get('case')
const realFetch = globalThis.fetch
const posted = []
const firstPost = Promise.withResolvers()
const root = createRoot(document.getElementById('root'))
let reservation = { ...adminReservationDetailMock(1), status: 'REQUESTED', paidAmount: 35000 }

document.cookie = 'XSRF-TOKEN=test'
globalThis.fetch = async (url, options) => {
  if (url !== `/api/admin/reservations/${reservation.id}/refunds` || options.method !== 'POST') {
    throw new Error(`예상하지 않은 요청 ${url}`)
  }
  posted.push(JSON.parse(options.body))
  if (posted.length === 1) return firstPost.promise
  return Response.json({ success: true, data: { refundAmount: 18000 } })
}

// 최초 조회와 재조회가 반환한 예약 상세를 같은 화면에 반영한다.
function render() {
  root.render(<ReservationCancellation reservation={reservation} blocked={false} reload={render} />)
}

function button(label) {
  return [...document.querySelectorAll('button')].find((element) => element.textContent === label)
}

function input(id, value) {
  const element = document.getElementById(id)
  const descriptor = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(element), 'value')
  descriptor.set.call(element, value)
  element.dispatchEvent(new Event(element.tagName === 'SELECT' ? 'change' : 'input', { bubbles: true }))
}

function enterRefund(fee) {
  flushSync(() => input('refundReasonType', 'CUSTOMER'))
  flushSync(() => input('refundReason', '고객 일정 변경'))
  flushSync(() => input('refundFee', fee))
}

async function waitFor(check) {
  for (let attempt = 0; attempt < 100; attempt += 1) {
    if (check()) return
    await new Promise((resolve) => setTimeout(resolve, 10))
  }
  throw new Error('기대한 환불 화면 갱신이 발생하지 않았습니다.')
}

async function run() {
  flushSync(render)
  flushSync(() => button('예약 취소').click())
  enterRefund('5000')
  flushSync(() => button('예약 취소 및 환불 등록').click())

  if (scenario === 'pending') {
    reservation = { ...reservation, paidAmount: 20000 }
    flushSync(render)
    const submit = document.querySelector('button[type="submit"]')
    const disabled = submit.disabled
    // 양식이 다시 마운트된 뒤 입력을 채우고 제출해도 첫 POST만 남아야 한다.
    enterRefund('2000')
    submit.click()
    return { disabled, posted }
  }

  reservation = { ...reservation, status: 'CONFIRMED', paidAmount: 20000 }
  firstPost.resolve(Response.json({
    success: false,
    error: { code: 'REFUND_AMOUNT_CHANGED', message: '받은 돈이 바뀌었습니다.' },
  }, { status: 409 }))
  await waitFor(() => button('예약 취소') || button('예약 취소 및 환불 등록'))
  if (!document.getElementById('refundFee')) return { reopened: false, posted }
  const fee = document.getElementById('refundFee').value
  flushSync(() => input('refundFee', '2000'))
  button('예약 취소 및 환불 등록').click()
  return { reopened: true, fee, posted }
}

let result
try {
  result = await run()
} catch (error) {
  result = { error: error.message }
}
await realFetch('/__reservation-test-result', { method: 'POST', body: JSON.stringify(result) })
