import assert from 'node:assert/strict'
import { after, mock, test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { createServer } from 'vite'
import * as client from '../src/api/client.js'
import {
  memberLoginMock, memberLogoutMock, memberReservationMock, memberReservationsMock, signupMock, signupPendingMock,
} from '../src/mocks/member.js'

const get = mock.fn((...args) => args)
mock.module('../src/api/client.js', {
  exports: { ...client, isMocked: () => false, api: { get } },
})
const { getMemberReservations, getMemberReservation } = await import('../src/api/member.js')

test('회원 조회에는 쪽 번호 또는 예약번호만 보내고 조회 확인 머리글을 넣지 않는다', async () => {
  assert.deepEqual(await getMemberReservations(0), ['/api/me/reservations?page=0'])
  assert.deepEqual(await getMemberReservations(1), ['/api/me/reservations?page=1'])
  assert.deepEqual(await getMemberReservation(' ie-261201-abc234 '), ['/api/me/reservations/IE-261201-ABC234'])
  const calls = get.mock.callCount()
  for (const number of ['..', 'IE-261201-ABC234/cancel', 'IE-261201-ABC234?memberId=2']) {
    await assert.rejects(getMemberReservation(number), { status: 403, code: 'RESERVATION_ACCESS_DENIED' })
  }
  assert.equal(get.mock.callCount(), calls)
})

// 취소 기능을 켜는 체험 모드에서도 회원 조회 권한으로는 취소할 수 없다.
const vite = await createServer({
  configFile: false, mode: 'mock', plugins: [react()],
  server: { middlewareMode: true, ws: false }, appType: 'custom',
})
after(() => vite.close())
const { ReservationResult } = await vite.ssrLoadModule('/src/pages/member/MemberReservations.jsx')
const { deniedReservationRedirect } = await vite.ssrLoadModule('/src/pages/member/reservationLinks.js')
const { cancelRequestEnabled } = await vite.ssrLoadModule('/src/api/reservation.js')

// 내 예약의 목록·상세·오류 화면을 각각 그린다.
function render(props) {
  return renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ReservationResult, props)))
}

// 가짜 회원은 가입을 마치고 같은 제공자로 다시 로그인한다.
function signIn(provider) {
  if (memberLoginMock(provider) === '/signup/social') {
    signupMock(signupPendingMock().signupId)
    memberLoginMock(provider)
  }
}

test('체험용 예시도 로그인 전과 로그아웃 후에는 잠기고, 다른 회원의 예약과 없는 예약은 같은 오류다', () => {
  memberLogoutMock()
  assert.throws(() => memberReservationsMock(0), { status: 401 })
  signIn('GOOGLE')
  const { reservationNo } = memberReservationsMock(0).content[0]
  memberLogoutMock()
  assert.throws(() => memberReservationMock(reservationNo), { status: 401 })
  signIn('KAKAO')
  for (const number of [reservationNo, 'IE-261201-ZZZZZZ']) {
    assert.throws(() => memberReservationMock(number), { status: 403, code: 'RESERVATION_ACCESS_DENIED' })
  }
  signIn('NAVER')
  assert.match(render({ data: memberReservationsMock(0) }), /이 계정으로 신청한 예약이 없습니다/)
})

test('둘째 쪽에서 건수·신청 시각·출발일·금액·두 상태를 보이고 회원 상세와 앞뒤 쪽을 연결한다', () => {
  signIn('KAKAO')
  const item = memberReservationsMock(0).content[0]
  const data = {
    content: [{ ...item, status: 'CANCELLED' }, { ...item, reservationNo: 'IE-261201-ZZZZZZ', status: 'REJECTED' }],
    page: { number: 1, totalElements: 6, totalPages: 3, size: 2 },
  }
  const html = render({ data })
  for (const value of ['전체 6건', item.productName, '취소완료', '예약불가', '결제완료', '89,000원',
    '출발 2026.12.20', '신청 2026.12.01', '10:30', 'href="/me/reservations"', 'href="/me/reservations?page=3"',
    `href="/me/reservations/${item.reservationNo}?page=2"`]) assert.ok(html.includes(value), value)
  assert.match(render({ data: memberReservationsMock(1) }), /첫 쪽으로/)
})

test('회원 상세에 가린 연락처와 여행자를 보이고 취소 가능한 상태여도 취소 단추를 숨긴다', () => {
  signIn('KAKAO')
  const { reservationNo } = memberReservationsMock(0).content[0]
  const data = memberReservationMock(reservationNo)
  assert.equal(cancelRequestEnabled, true)
  assert.equal(data.cancelable, true)
  const html = render({ data, reservationNo, settings: null })
  assert.match(html, /010-\*\*\*\*-0000/)
  assert.match(html, /여행자/)
  assert.doesNotMatch(html, /취소 요청하기|\/cancel"/)
  assert.equal(data.cancelable, true)
})

test('입금 안내는 사이트 설정을 기다렸다가 계좌를 함께 보인다', () => {
  signIn('KAKAO')
  const { reservationNo } = memberReservationsMock(0).content[0]
  const data = memberReservationMock(reservationNo)
  data.nextPayment = { paymentType: 'FULL', amount: data.totalAmount, dueAt: '2026-12-03T18:00:00+09:00' }
  const settings = { bankAccount: { bankName: '예시 은행', accountNo: '000-00', accountHolder: '예시 여행' } }
  assert.match(render({ data, reservationNo }), /불러오는 중/)
  assert.match(render({ data, reservationNo, settings }), /예시 은행 000-00/)
})

test('남의 상세를 거절하면 로그인이나 비회원 조회로 보내지 않고 목록에서 이유를 보인다', () => {
  const error = { status: 403, code: 'RESERVATION_ACCESS_DENIED' }
  assert.deepEqual(deniedReservationRedirect(error, 2, 'IE-261201-ZZZZZZ'), {
    to: '/me/reservations?page=2', replace: true, state: { denied: true },
  })
  assert.equal(deniedReservationRedirect({ status: 403, code: 'FORBIDDEN' }, 2, 'IE-261201-ZZZZZZ'), null)
  const html = render({ reservationNo: 'IE-261201-ZZZZZZ', page: 2, error })
  assert.doesNotMatch(html, /href=|로그인|다시 시도/)
  signIn('NAVER')
  const data = memberReservationsMock(0)
  assert.match(render({ data, denied: true }), /이 계정으로 확인할 수 없는 예약입니다/)
  assert.doesNotMatch(render({ data }), /이 계정으로 확인할 수 없는 예약입니다/)
})

test('세션 만료와 관리자 권한 거절은 회원 로그인으로 안내하고 통신 오류는 재시도할 수 있다', () => {
  for (const status of [401, 403]) {
    const error = { status, code: status === 401 ? 'UNAUTHORIZED' : 'FORBIDDEN' }
    for (const reservationNo of [undefined, 'IE-261201-ZZZZZZ']) {
      const html = render({ error, reservationNo, denied: true })
      assert.match(html, /href="\/login"/)
      assert.match(html, status === 401 ? /로그인이 필요합니다/ : /회원 계정으로만/)
      assert.doesNotMatch(html, /\/reservations\/lookup|이 계정으로 확인할 수 없는 예약입니다/)
    }
  }
  assert.match(render({ error: { status: 500 }, retry: () => {} }), /다시 시도/)
})
