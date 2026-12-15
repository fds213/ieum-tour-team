import { createElement } from 'react'
import { createRoot } from 'react-dom/client'
import { MemoryRouter } from 'react-router-dom'
import { ReservationNew } from '../../src/pages/reservation/ReservationNew.jsx'

const root = document.getElementById('root')
const sendResult = window.fetch.bind(window)
const submitted = []
const limitMessage = '한 번에 최대 99명까지 신청할 수 있습니다. 인원을 줄여 주세요.'
const serverTravelerMessage = '시험 여행자 목록 오류'

const departure = {
  id: 301, productId: 3, productName: '시험 상품', bookable: true, remainingPax: null,
  departureDate: '2099-12-20', returnDate: '2099-12-20', nights: 0, days: 1,
  paymentPlans: ['FULL', 'DEPOSIT'], depositType: 'FIXED', depositAmount: 50_000, balanceDueDays: 7,
}
const terms = [{ id: 1, title: '시험 약관', required: true, agreeAtBooking: true, appliesTo: 'ALL' }]

// 실제 신청서를 그리되 제출과 재조회는 이 시험의 응답만 받게 한다
window.fetch = async (path, options) => {
  if (path === '/api/departures/301') {
    const prices = [
      { ageType: 'ADULT', price: submitted.length > 0 ? 200_000 : 180_000 },
      { ageType: 'INFANT', price: 0 },
    ]
    return Response.json({ success: true, data: { ...departure, prices } })
  }
  if (path === '/api/terms') return Response.json({ success: true, data: terms })
  if (path === '/api/reservations' && options.method === 'POST') {
    submitted.push(JSON.parse(options.body).paymentPlan)
    if (submitted.length === 2) {
      return Response.json({ success: false, error: {
        code: 'INVALID_INPUT',
        message: '시험 입력 오류',
        fieldErrors: [{ field: 'travelers', reason: serverTravelerMessage }],
      } }, { status: 400 })
    }
    return Response.json({ success: false, error: { code: 'RESERVATION_PRICE_CHANGED', message: '시험 가격 변경' } }, {
      status: 409,
    })
  }
  throw new Error(`시험에 없는 요청: ${path}`)
}

// React 이벤트를 통과하도록 브라우저 입력값을 바꾼다
function enter(id, value) {
  const input = document.getElementById(id)
  Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(input, value)
  input.dispatchEvent(new Event('input', { bubbles: true }))
}

// 화면에서 조건을 확인할 수 있을 때까지 기다린다
async function until(predicate, message) {
  const deadline = Date.now() + 5_000
  while (!predicate()) {
    if (Date.now() > deadline) throw new Error(message)
    await new Promise((resolve) => setTimeout(resolve, 20))
  }
}

// 필요한 칸을 채워 같은 틱에 두 번 제출하고 재조회 직후의 화면을 읽는다
async function run() {
  document.cookie = 'XSRF-TOKEN=test'
  const app = createRoot(root)
  const renderWithInfants = (infants) => app.render(createElement(
    MemoryRouter, { key: infants, initialEntries: [`/reservations/new?departureId=301&adult=1&infant=${infants}`] },
    createElement(ReservationNew),
  ))
  renderWithInfants(99)
  await until(() => root.textContent.includes(limitMessage), '100명 상한 안내가 나타나지 않았습니다.')
  const blocked100 = !root.querySelector('form') && submitted.length === 0
  renderWithInfants(98)
  await until(() => document.getElementById('field-travelers[98].name'), '99명 신청서가 열리지 않았습니다.')
  const opened99 = root.querySelectorAll('form input[id$=".name"]').length === 99

  renderWithInfants(0)
  await until(() => document.getElementById('field-bookerName') && !document.getElementById('field-travelers[98].name'),
    '1명 신청서가 열리지 않았습니다.')
  enter('field-bookerName', '시험 예약자')
  enter('field-bookerPhone', '01000000001')
  enter('field-bookerEmail', 'booking@example.test')
  enter('field-travelers[0].name', '시험 여행자')
  enter('field-travelers[0].phone', '01000000002')
  enter('field-travelers[0].birthDate', '19900101')
  document.getElementById('field-travelers[0].gender').click()
  document.getElementById('field-agreedTermIds').click()
  const deposit = root.querySelectorAll('input[name="paymentPlan"]')[1]
  deposit.click()
  await until(() => deposit.checked && root.textContent.includes('지금 낼 예약금'), '예약금을 선택하지 못했습니다.')

  const form = deposit.form
  form.requestSubmit()
  form.requestSubmit()
  const reloadNotice = '새 금액으로 다시 불러왔습니다.'
  await until(() => root.textContent.includes(reloadNotice), '새 금액 재조회 안내가 나타나지 않았습니다.')
  const result = {
    opened99,
    blocked100,
    submitted: [...submitted],
    depositSelected: root.querySelectorAll('input[name="paymentPlan"]')[1].checked,
    depositShown: root.textContent.includes('지금 낼 예약금'),
    updatedAmountShown: root.textContent.includes('200,000원'),
    reloadNoticeShown: root.textContent.includes(reloadNotice),
  }
  form.requestSubmit()
  await until(() => root.textContent.includes(serverTravelerMessage), '서버 여행자 오류가 나타나지 않았습니다.')
  result.serverTravelerErrorShown = document.getElementById('traveler-count-error')?.textContent === serverTravelerMessage
    && document.activeElement?.id === 'field-travelers'
  return result
}

const result = await run().catch((error) => ({ error: error.stack }))
await sendResult('/__reservation-test-result', { method: 'POST', body: JSON.stringify(result) })
