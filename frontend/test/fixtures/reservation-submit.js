import { createElement } from 'react'
import { flushSync } from 'react-dom'
import { createRoot } from 'react-dom/client'
import { MemoryRouter } from 'react-router-dom'
import { ApiError } from '../../src/api/client.js'
import { readMemberSession } from '../../src/pages/reservation/memberSession.js'
import { ReservationNew } from '../../src/pages/reservation/ReservationNew.jsx'

const root = document.getElementById('root')
const sendResult = window.fetch.bind(window)
const params = new URLSearchParams(window.location.search)
const testCase = params.get('case')
const submitted = []
const bodies = []
const requestHeaders = []
let failWith401 = false
const limitMessage = '한 번에 최대 99명까지 신청할 수 있습니다. 인원을 줄여 주세요.'
const serverTravelerMessage = '시험 여행자 목록 오류'

const departure = {
  id: 301, productId: 3, productName: '시험 상품', productType: 'PACKAGE', bookable: true, remainingPax: null,
  departureDate: '2099-12-20', returnDate: '2099-12-20', nights: 0, days: 1,
  paymentPlans: ['FULL', 'DEPOSIT'], depositType: 'FIXED', depositAmount: 50_000, balanceDueDays: 7,
}
const activityDeparture = {
  ...departure,
  id: 302,
  productId: 2,
  productName: '시험 체험 상품',
  productType: 'ACTIVITY',
}
const terms = [{ id: 1, title: '시험 약관', required: true, agreeAtBooking: true, appliesTo: 'ALL' }]

// 실제 신청서를 그리되 제출과 재조회는 이 시험의 응답만 받게 한다
window.fetch = async (path, options) => {
  if (testCase === 'single-room' && path === '/api/departures/301') {
    return Response.json({ success: true, data: {
      ...departure,
      depositType: 'RATE',
      depositRate: 33,
      prices: [{ ageType: 'ADULT', price: 180_000 }, { ageType: 'INFANT', price: 0 }],
      singleRoomOption: { optionId: 12, name: '시험 1인실', price: 50_005 },
    } })
  }
  if (path === '/api/departures/301') {
    const prices = [
      { ageType: 'ADULT', price: submitted.length > 0 ? 200_000 : 180_000 },
      { ageType: 'INFANT', price: 0 },
    ]
    return Response.json({ success: true, data: { ...departure, prices } })
  }
  if (path === '/api/departures/302') {
    return Response.json({
      success: true,
      data: { ...activityDeparture, prices: [{ ageType: 'ADULT', price: 45_000 }] },
    })
  }
  if (path === '/api/terms') return Response.json({ success: true, data: terms })
  if (path === '/api/me') {
    return Response.json({ success: false, error: { code: 'UNAUTHORIZED', message: '로그인이 필요합니다.' } }, { status: 401 })
  }
  if (path === '/api/reservations' && options.method === 'POST') {
    const parsed = JSON.parse(options.body)
    bodies.push(parsed)
    requestHeaders.push({ ...(options.headers ?? {}) })
    submitted.push(parsed.paymentPlan)
    if (testCase === 'single-room') {
      const field = ['options', 'options[0].optionId', 'options[0].qty'][bodies.length - 1]
      return Response.json({ success: false, error: {
        code: 'INVALID_INPUT',
        message: '시험 입력 오류',
        fieldErrors: [{ field, reason: `시험 1인실 오류 ${field}` }],
      } }, { status: 400 })
    }
    if (failWith401) {
      return Response.json({ success: false, error: { code: 'UNAUTHORIZED', message: '로그인이 필요합니다.' } }, { status: 401 })
    }
    if (testCase === 'verification-consent' || testCase === 'member-apply') {
      return Response.json({
        success: true,
        data: {
          reservationNo: `IE-261217-TEST0${bodies.length}`,
          accessToken: `token-${bodies.length}`,
          accessExpiresAt: '2099-12-20T12:30:00+09:00',
        },
      })
    }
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
  document.getElementById('field-phoneVerification').click()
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

// 본인인증 전 제출 차단과 체험·비체험 면책 동의 분기 및 요청 스키마를 확인한다
async function runVerificationAndConsent() {
  document.cookie = 'XSRF-TOKEN=test'
  const app = createRoot(root)
  const fillPeople = () => {
    enter('field-bookerName', '시험 예약자')
    enter('field-bookerPhone', '01000000001')
    enter('field-bookerEmail', 'booking@example.test')
    enter('field-travelers[0].name', '시험 여행자')
    enter('field-travelers[0].phone', '01000000002')
    enter('field-travelers[0].birthDate', '19900101')
    document.getElementById('field-travelers[0].gender').click()
  }

  // 1) 비체험(PACKAGE): 면책 동의 칸 없음, 문자 인증 전 제출 차단 → 문자 인증 후 제출 성공
  app.render(createElement(
    MemoryRouter,
    { key: 'package', initialEntries: ['/reservations/new?departureId=301&adult=1'] },
    createElement(ReservationNew),
  ))
  await until(() => document.getElementById('field-bookerName'), '비체험 신청서가 열리지 않았습니다.')
  const packageHasNoActivityConsent = !document.getElementById('field-activityConsent')
    && !root.querySelector('a[href="/activity-notice"]')
    && !root.textContent.includes('아이핀')

  fillPeople()
  document.getElementById('field-agreedTermIds').click()
  root.querySelector('form').requestSubmit()
  await until(() => document.getElementById('field-phoneVerification-error'), '본인인증 누락 오류가 표시되지 않았습니다.')
  const blockedWithoutVerification = bodies.length === 0
    && document.activeElement?.id === 'field-phoneVerification'

  document.getElementById('field-phoneVerification-sms').click()
  await until(() => root.textContent.includes('문자 본인인증이 완료되었습니다.'), '문자 인증 완료 안내가 표시되지 않았습니다.')
  root.querySelector('form').requestSubmit()
  await until(() => bodies.length === 1, '문자 인증 뒤 신청 요청이 전송되지 않았습니다.')

  // 2) 체험(ACTIVITY): 면책 동의 칸·새 탭 링크 표시, 미동의 시 제출 차단 → 동의 후 제출 성공
  app.render(createElement(
    MemoryRouter,
    { key: 'activity', initialEntries: ['/reservations/new?departureId=302&adult=1'] },
    createElement(ReservationNew),
  ))
  await until(() => document.getElementById('field-activityConsent'), '체험 신청서의 면책 동의 칸이 열리지 않았습니다.')
  const noticeLink = root.querySelector('a[href="/activity-notice"]')
  const activityNoticeLinkValid = Boolean(noticeLink)
    && noticeLink.getAttribute('target') === '_blank'
    && noticeLink.getAttribute('rel') === 'noopener noreferrer'

  fillPeople()
  document.getElementById('field-phoneVerification').click()
  await until(() => root.textContent.includes('PASS 앱 본인인증이 완료되었습니다.'), 'PASS 앱 인증 완료 안내가 표시되지 않았습니다.')
  // 전체 동의 뒤 면책·건강 안내만 해제해 미동의 제출 차단을 확인한다
  document.getElementById('field-agreedTermIds').click()
  await until(() => document.getElementById('field-activityConsent').checked, '전체 동의로 체험 안내 동의가 선택되지 않았습니다.')
  document.getElementById('field-activityConsent').click()
  await until(() => !document.getElementById('field-activityConsent').checked, '체험 안내 동의 해제가 반영되지 않았습니다.')

  root.querySelector('form').requestSubmit()
  await until(() => document.getElementById('field-activityConsent-error'), '체험 안내 미동의 오류가 표시되지 않았습니다.')
  const blockedWithoutActivityConsent = bodies.length === 1
    && document.activeElement?.id === 'field-activityConsent'

  document.getElementById('field-activityConsent').click()
  root.querySelector('form').requestSubmit()
  await until(() => bodies.length === 2, '체험 안내 동의 뒤 신청 요청이 전송되지 않았습니다.')

  const allowedKeys = [
    'agreedTermIds',
    'bookerEmail',
    'bookerName',
    'bookerPhone',
    'cashReceiptRequested',
    'customerRequest',
    'departureId',
    'expectedDepositAmount',
    'expectedTotalAmount',
    'paymentMethod',
    'paymentPlan',
    'travelers',
  ]
  const schemaOnly = bodies.every((body) => JSON.stringify(Object.keys(body).sort()) === JSON.stringify(allowedKeys))

  return {
    packageHasNoActivityConsent,
    blockedWithoutVerification,
    activityNoticeLinkValid,
    blockedWithoutActivityConsent,
    submittedCount: bodies.length,
    schemaOnly,
  }
}

// 회원 신청 헤더 유/무, accountKey 기반 동명 계정·회원↔비회원·형식 오류·재확인 실패 차단, 401 재로그인 안내를 브라우저에서 확인한다
async function runMemberApply() {
  document.cookie = 'XSRF-TOKEN=test'
  const app = createRoot(root)
  const guestMe = async () => { throw new ApiError(401, 'UNAUTHORIZED', '로그인이 필요합니다.') }
  let fetchMemberMe = guestMe
  const checkMemberSession = () => readMemberSession(fetchMemberMe)
  const hasAccountKeyLeak = (body, headers) => Object.hasOwn(body, 'accountKey')
    || Object.keys(headers).some((key) => key.toLowerCase().includes('account'))
  const open = (key, props = {}) => app.render(createElement(
    MemoryRouter,
    { key, initialEntries: ['/reservations/new?departureId=301&adult=1'] },
    createElement(ReservationNew, { checkMemberSession, ...props }),
  ))
  const fillForm = (verifyPhone) => {
    enter('field-bookerName', '홍길동')
    enter('field-bookerPhone', '01012345678')
    enter('field-bookerEmail', 'member@example.test')
    enter('field-travelers[0].name', '홍길동')
    enter('field-travelers[0].phone', '01012345678')
    enter('field-travelers[0].birthDate', '19900101')
    document.getElementById('field-travelers[0].gender').click()
    if (verifyPhone) document.getElementById('field-phoneVerification').click()
    document.getElementById('field-agreedTermIds').click()
  }

  // 1) 비회원 신청: 본인인증 전 차단 → 인증 후 X-Member-Reservation 헤더 없이 전송
  open('guest')
  await until(() => document.getElementById('field-bookerName'), '비회원 신청서가 열리지 않았습니다.')
  fillForm(false)
  root.querySelector('form').requestSubmit()
  await until(() => document.getElementById('field-phoneVerification-error'), '비회원 본인인증 누락 오류가 나타나지 않았습니다.')
  const guestBlockedBeforeVerification = bodies.length === 0
  document.getElementById('field-phoneVerification').click()
  await until(() => root.textContent.includes('PASS 앱 본인인증이 완료되었습니다.'), '비회원 PASS 인증 완료 안내가 나타나지 않았습니다.')
  root.querySelector('form').requestSubmit()
  await until(() => bodies.length === 1, '비회원 신청 요청이 전송되지 않았습니다.')
  const guestHeaderAbsent = !Object.hasOwn(requestHeaders[0], 'X-Member-Reservation')
  const guestHasNoMemberId = !Object.hasOwn(bodies[0], 'memberId') && !hasAccountKeyLeak(bodies[0], requestHeaders[0])

  // 2) 회원만 체험용 + 실제 예약 API 조합: 체험 계정 안내 및 제출 차단(요청 0건 추가)
  fetchMemberMe = async () => ({ name: '홍길동', accountKey: '7' })
  open('preview-blocked', { memberBookingBlocked: true })
  await until(() => root.textContent.includes('체험용 회원 계정으로는 실제 예약을 신청할 수 없습니다'),
    '체험 회원 신청 차단 안내가 나타나지 않았습니다.')
  fillForm(false)
  root.querySelector('form').requestSubmit()
  await new Promise((resolve) => setTimeout(resolve, 60))
  const previewMemberBlocked = bodies.length === 1
    && root.querySelector('button[type="submit"]')?.disabled === true
    && !document.getElementById('field-phoneVerification')

  // 3) 회원 신청("7" → "7", 실제 회원 API): 본인인증 단추 없이 X-Member-Reservation: true 전송, accountKey 미포함
  open('member')
  await until(() => root.textContent.includes('홍길동 님 계정으로 예약을 신청합니다.'), '회원 신청 안내가 열리지 않았습니다.')
  const memberHasNoVerification = !document.getElementById('field-phoneVerification')
  fillForm(false)
  root.querySelector('form').requestSubmit()
  await until(() => bodies.length === 2, '회원 신청 요청이 전송되지 않았습니다.')
  const memberHeaderSent = requestHeaders[1]['X-Member-Reservation'] === 'true'
  const memberHasNoMemberId = !Object.hasOwn(bodies[1], 'memberId') && !hasAccountKeyLeak(bodies[1], requestHeaders[1])

  // 4) 동명 다른 계정 변경 차단: "7"(홍길동)으로 열고 제출 직전 "8"(홍길동)으로 변경 → POST 0건 + 계정 확인 안내
  fetchMemberMe = async () => ({ name: '홍길동', accountKey: '7' })
  open('same-name-changed', { memberBookingBlocked: false })
  await until(() => document.getElementById('field-bookerName'), '동명 계정 변경 확인용 신청서가 열리지 않았습니다.')
  fillForm(false)
  fetchMemberMe = async () => ({ name: '홍길동', accountKey: '8' })
  root.querySelector('form').requestSubmit()
  await until(() => root.textContent.includes('이름이 같은 다른 계정일 수 있으니 현재 계정을 확인하고'),
    '동명 다른 계정 차단 안내가 나타나지 않았습니다.')
  const blockedOnSameNameAccountChange = bodies.length === 2 && Boolean(root.querySelector('a[href="/login"]'))

  // 5) 다른 이름 계정 변경 차단: "7"(홍길동) → "8"(김영희) → POST 0건 + 안내
  fetchMemberMe = async () => ({ name: '홍길동', accountKey: '7' })
  open('changed', { memberBookingBlocked: false })
  await until(() => document.getElementById('field-bookerName') && !root.textContent.includes('이름이 같은 다른 계정'),
    '계정 변경 확인용 신청서가 열리지 않았습니다.')
  fillForm(false)
  fetchMemberMe = async () => ({ name: '김영희', accountKey: '8' })
  root.querySelector('form').requestSubmit()
  await until(() => root.textContent.includes('김영희 님'), '계정 변경 차단 안내가 나타나지 않았습니다.')
  const blockedOnAccountChange = bodies.length === 2 && Boolean(root.querySelector('a[href="/login"]'))

  // 6) 회원 → 비회원 변경 차단: "7"로 열고 제출 직전 401 → POST 0건
  fetchMemberMe = async () => ({ name: '홍길동', accountKey: '7' })
  open('member-to-guest', { memberBookingBlocked: false })
  await until(() => document.getElementById('field-bookerName') && !root.textContent.includes('김영희 님'),
    '회원→비회원 확인용 신청서가 열리지 않았습니다.')
  fillForm(false)
  fetchMemberMe = guestMe
  root.querySelector('form').requestSubmit()
  await until(() => root.textContent.includes('로그아웃되었거나 로그인 세션이 끝났습니다.'),
    '회원→비회원 차단 안내가 나타나지 않았습니다.')
  const blockedOnMemberToGuest = bodies.length === 2

  // 7) 비회원 → 회원 변경 차단: 401로 열고 제출 직전 "7" → POST 0건
  fetchMemberMe = guestMe
  open('guest-to-member', { memberBookingBlocked: false })
  await until(() => document.getElementById('field-phoneVerification'), '비회원→회원 확인용 신청서가 열리지 않았습니다.')
  fillForm(true)
  fetchMemberMe = async () => ({ name: '홍길동', accountKey: '7' })
  root.querySelector('form').requestSubmit()
  await until(() => root.textContent.includes('홍길동 님으로 로그인 상태가 바뀌었습니다.'),
    '비회원→회원 차단 안내가 나타나지 않았습니다.')
  const blockedOnGuestToMember = bodies.length === 2

  // 8) 처음 열 때 accountKey 없음: 비회원으로 처리하지 않고 오류 안내로 멈춤(폼 없음, POST 0건)
  fetchMemberMe = async () => ({ name: '홍길동' })
  open('open-missing-key', { memberBookingBlocked: false })
  await until(() => root.textContent.includes('로그인한 계정 정보를 확인하지 못했습니다.'),
    '초기 accountKey 누락 차단 안내가 나타나지 않았습니다.')
  const blockedOnOpenMissingKey = !root.querySelector('form') && bodies.length === 2

  // 9) 제출 직전 accountKey 형식 오류: "7"로 열고 제출 직전 "7a" → POST 0건
  fetchMemberMe = async () => ({ name: '홍길동', accountKey: '7' })
  open('recheck-invalid-key', { memberBookingBlocked: false })
  await until(() => document.getElementById('field-bookerName'), '형식 오류 확인용 신청서가 열리지 않았습니다.')
  fillForm(false)
  fetchMemberMe = async () => ({ name: '홍길동', accountKey: '7a' })
  root.querySelector('form').requestSubmit()
  await until(() => root.textContent.includes('로그인한 계정 정보를 확인하지 못했습니다.'),
    '재확인 accountKey 형식 오류 안내가 나타나지 않았습니다.')
  const blockedOnInvalidAccountKey = bodies.length === 2 && Boolean(root.querySelector('a[href="/login"]'))

  // 10) 제출 직전 재확인 실패(500): "7"로 열고 재확인 500 → POST 0건
  fetchMemberMe = async () => ({ name: '홍길동', accountKey: '7' })
  open('recheck-failed', { memberBookingBlocked: false })
  await until(() => document.getElementById('field-bookerName') && !root.textContent.includes('로그인한 계정 정보를 확인하지 못했습니다.'),
    '재확인 실패 확인용 신청서가 열리지 않았습니다.')
  fillForm(false)
  fetchMemberMe = async () => { throw new ApiError(500, 'SERVER_ERROR', '서버 오류') }
  root.querySelector('form').requestSubmit()
  await until(() => root.textContent.includes('로그인 상태를 확인하지 못했습니다.'),
    '재확인 실패 안내가 나타나지 않았습니다.')
  const blockedOnRecheckFailure = bodies.length === 2 && Boolean(root.querySelector('a[href="/login"]'))

  // 11) 401 응답 시 다시 로그인 안내, 자동 재신청 없음
  fetchMemberMe = async () => ({ name: '홍길동', accountKey: '7' })
  failWith401 = true
  open('unauthorized', { memberBookingBlocked: false })
  await until(() => document.getElementById('field-bookerName') && !root.textContent.includes('로그인 상태를 확인하지 못했습니다.'),
    '401 확인용 신청서가 열리지 않았습니다.')
  fillForm(false)
  root.querySelector('form').requestSubmit()
  await until(() => root.textContent.includes('다시 로그인하기'), '401 재로그인 안내가 나타나지 않았습니다.')
  await new Promise((resolve) => setTimeout(resolve, 100))
  const reloginShown = root.textContent.includes('자동으로 다시 신청되지 않으니')
    && Boolean(root.querySelector('a[href="/login"]'))
    && document.getElementById('field-bookerName')?.value === '홍길동'
  const noAutoRetryOn401 = bodies.length === 3
    && requestHeaders[2]['X-Member-Reservation'] === 'true'
    && !hasAccountKeyLeak(bodies[2], requestHeaders[2])

  return {
    guestBlockedBeforeVerification, guestHeaderAbsent, guestHasNoMemberId, previewMemberBlocked,
    memberHasNoVerification, memberHeaderSent, memberHasNoMemberId,
    blockedOnSameNameAccountChange, blockedOnAccountChange, blockedOnMemberToGuest, blockedOnGuestToMember,
    blockedOnOpenMissingKey, blockedOnInvalidAccountKey, blockedOnRecheckFailure,
    reloginShown, noAutoRetryOn401,
  }
}

// 실제 주소로 신청서를 열어 잘못된 인계값과 서버 옵션 거절 뒤의 제출 차단을 확인한다.
async function runSingleRoom() {
  document.cookie = 'XSRF-TOKEN=test'
  const app = createRoot(root)
  const open = (key, departureId, query) => flushSync(() => app.render(createElement(
    MemoryRouter,
    { key, initialEntries: [`/reservations/new?departureId=${departureId}&adult=1&${query}`] },
    createElement(ReservationNew),
  )))
  const blocked = []
  for (const [departureId, query] of [
    [301, 'optionId=12'], [301, 'optionQty=1'], [301, 'optionId=99&optionQty=1'],
    [301, 'optionId=12&optionQty=2&infant=1'], [301, 'optionId=12&optionQty=1.5'],
    [301, 'optionId=12&optionQty=0'], [301, 'optionId=12&optionQty=1&optionQty=2'],
    [302, 'optionId=12&optionQty=1'],
  ]) {
    open(query + departureId, departureId, query)
    await until(() => root.textContent.includes('선택한 1인실 옵션을 신청할 수 없습니다.'), query)
    blocked.push(!root.querySelector('form') && Boolean(root.querySelector('a[href^="/products/"]')))
  }
  const blockedPostCount = bodies.length

  const errors = []
  const amountText = []
  for (const field of ['options', 'options[0].optionId', 'options[0].qty']) {
    open(field, 301, 'optionId=12&optionQty=1')
    await until(() => document.getElementById('field-bookerName'), '1인실 신청서가 열리지 않았습니다.')
    enter('field-bookerName', '시험 예약자')
    enter('field-bookerPhone', '01000000001')
    enter('field-bookerEmail', 'booking@example.test')
    enter('field-travelers[0].name', '시험 여행자')
    enter('field-travelers[0].phone', '01000000002')
    enter('field-travelers[0].birthDate', '19900101')
    document.getElementById('field-travelers[0].gender').click()
    document.getElementById('field-phoneVerification').click()
    document.getElementById('field-agreedTermIds').click()
    const deposit = root.querySelectorAll('input[name="paymentPlan"]')[1]
    deposit.click()
    await until(() => deposit.checked, '예약금을 선택하지 못했습니다.')
    amountText.push(root.textContent.includes('시험 1인실 50,005원 × 1')
      && root.textContent.includes('지금 낼 예약금75,901원'))
    deposit.form.requestSubmit()
    await until(() => root.textContent.includes(`시험 1인실 오류 ${field}`), field)
    const retryLink = [...root.querySelectorAll('a')].find((link) =>
      link.textContent.trim() === '상품 상세에서 1인실 다시 고르기',
    )
    errors.push(root.querySelector('button[type="submit"]').disabled
      && retryLink?.getAttribute('href') === '/products/3?month=2099-12&date=2099-12-20&departureId=301')
    deposit.form.requestSubmit()
  }
  return { blocked, blockedPostCount, amountText, errors, bodies }
}

const runner = testCase === 'verification-consent'
  ? runVerificationAndConsent
  : testCase === 'member-apply'
    ? runMemberApply
    : testCase === 'single-room'
      ? runSingleRoom
      : run
const result = await runner().catch((error) => ({ error: error.stack }))
await sendResult('/__reservation-test-result', { method: 'POST', body: JSON.stringify(result) })
