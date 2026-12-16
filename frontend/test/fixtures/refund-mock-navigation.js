const frame = document.querySelector('iframe')
const menu = 'nav a[href="/admin/refunds"]'
const reservation = 'tbody a[href="/admin/reservations/2"]'
const transfer = '[aria-label="환불 2번 이체 확인"]'

/** 실제 mock 화면이 조회 결과를 그릴 때까지 기다린다. */
async function until(read, message = '') {
  const deadline = Date.now() + 5000
  let value = read()
  while (!value) {
    if (Date.now() > deadline) throw new Error(message)
    await new Promise((resolve) => setTimeout(resolve, 20))
    value = read()
  }
  return value
}

const find = (selector) => frame.contentDocument.querySelector(selector)
const text = (value) => frame.contentDocument.body?.innerText.includes(value)
const click = async (selector) => (await until(() => find(selector), selector)).click()

/** React가 입력 변경을 읽도록 브라우저의 기본 setter로 입력한다. */
function fill(selector, value) {
  const input = find(selector)
  Object.getOwnPropertyDescriptor(Object.getPrototypeOf(input), 'value').set.call(input, value)
  input.dispatchEvent(new Event(input.tagName === 'SELECT' ? 'change' : 'input', { bubbles: true }))
}

/** 같은 탭에서 새 문서를 읽고도 화면에 이전 처리가 나타나야 한다. */
async function reload() {
  const loaded = new Promise((resolve) => frame.addEventListener('load', resolve, { once: true }))
  frame.contentWindow.location.reload()
  await loaded
}

/** 예약 상세의 취소부터 실제 mock의 이체 완료까지 확인한다. */
async function run() {
  const cancel = await until(() => [...frame.contentDocument.querySelectorAll('button')]
    .find((button) => button.textContent === '예약 취소' && !button.disabled), '예약 취소 단추')
  cancel.click()
  await until(() => find('#refundReasonType'), '환불 등록 양식')
  fill('#refundReasonType', 'CUSTOMER')
  fill('#refundReason', '시험 환불 사유')
  fill('#refundFee', '5000')
  await click('form[aria-labelledby="refundTitle"] button[type="submit"]')
  await until(() => text('환불을 대기 상태로 등록했습니다'), '환불 등록 완료')

  await click(menu)
  const link = await until(() => find(reservation), '대기 목록 예약 링크')
  const documentBeforeClick = frame.contentDocument
  if (link.target === '_blank') throw new Error('mock 예약 링크가 별도 탭을 엽니다.')
  link.click()
  await until(() => text('환불대기'), '목록에서 이동한 예약 상세의 환불 대기 상태')
  if (frame.contentDocument !== documentBeforeClick) throw new Error('목록에서 상세로 이동하며 문서가 새로 열렸습니다.')
  await reload()
  await until(() => text('환불대기'), '새로고침 뒤 예약 상세의 환불 대기 상태')

  await click(menu)
  await click(transfer)
  await until(() => find('dialog:modal'), '이체 확인 창')
  fill('#refundBank', '예시은행')
  fill('#refundHolder', '시험 예약자')
  fill('#refundAccount', '00001234')
  await click('dialog button[type="submit"]')
  await until(() => text('환불 2번의 이체 완료를 기록했습니다'), '이체 완료 알림')
  await click('a[href="/admin/refunds?status=DONE"]')
  await until(() => find(reservation), '완료 목록 예약 링크')
  await reload()
  await click(reservation)
  await until(() => text('환불완료'), '새로고침한 완료 목록에서 이동한 예약의 환불 완료 상태')
  await reload()
  return { completed: await until(() => text('환불완료'), '새로고침 뒤 예약 상세의 환불 완료 상태') }
}

const result = await run().catch((error) => ({ error: error.stack }))
await fetch('/__reservation-test-result', { method: 'POST', body: JSON.stringify(result) })
