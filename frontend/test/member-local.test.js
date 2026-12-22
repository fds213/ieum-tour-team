import assert from 'node:assert/strict'
import { mock, test } from 'node:test'
import * as client from '../src/api/client.js'
import { termsMock } from '../src/mocks/content.js'
import {
  loginLocalMock, memberLoginMock, memberLogoutMock, memberMeMock, memberReservationMock,
  memberReservationsMock, signupLocalMock, signupPendingMock,
} from '../src/mocks/member.js'
import { passwordProblem } from '../src/pages/member/password.js'
import { signupRequest, signupTerms } from '../src/pages/member/signup.js'

const local = { email: ' A.b+1@example.test ', password: ' ' + 'a'.repeat(15) + ' ' }
const form = {
  local, name: ' 예시 ', phone: '010-0000-0000', verified: '010-0000-0000',
  terms: signupTerms(termsMock()), agreed: [1, 8],
}

test('새 비밀번호는 영문·숫자·특수문자·공백 8~32자만 받는다', () => {
  assert.ok(passwordProblem('a'.repeat(7)))
  assert.equal(passwordProblem('a B1! 2c'), '')
  assert.equal(passwordProblem('a'.repeat(32)), '')
  assert.ok(passwordProblem('a'.repeat(33)))
  assert.match(passwordProblem('가'.repeat(8)), /한글은 쓸 수 없습니다/)
  assert.ok(passwordProblem('a'.repeat(15) + '🌈'))
})

test('이메일 가입도 현재 약관 두 판과 인증한 번호가 있어야 하고 비밀번호를 자르지 않는다', () => {
  assert.equal(signupRequest({ ...form, agreed: [1, 6] }), null)
  assert.equal(signupRequest({ ...form, phone: '01000000001' }), null)
  for (const password of ['a'.repeat(33), '가'.repeat(8), 'a'.repeat(7)]) {
    assert.equal(signupRequest({ ...form, local: { ...local, password } }), null)
  }
  assert.deepEqual(signupRequest({ ...form, signupId: 'social' }), {
    email: local.email.trim(), password: local.password, name: '예시', phone: '01000000000', agreedTermIds: [1, 8],
  })
})

test('한글·이모지·제어 문자와 일반 띄어쓰기 외의 공백을 길이보다 먼저 알리고, 앞뒤 띄어쓰기도 길이에 센다', () => {
  for (const value of ['한', 'a'.repeat(32) + '한', local.password + '🌈', 'abcd\0efgh', 'abcdefgh\t', 'abcdefgh\n',
    'abcdefgh\x7f', 'abcdefgh\u00a0']) {
    assert.equal(passwordProblem(value), '영문, 숫자, 특수문자만 쓸 수 있습니다. 한글은 쓸 수 없습니다.')
  }
  const limit = ' ' + 'a'.repeat(29) + '~ '
  assert.equal(passwordProblem(' ab123 '), '비밀번호를 8자 이상 입력해 주세요.')
  assert.equal(passwordProblem(' ab1234 '), '')
  assert.equal(passwordProblem(limit), '')
  assert.equal(passwordProblem(limit + 'b'), '비밀번호를 32자 이하로 입력해 주세요.')
})

test('중복 가입은 거절하고 로그인 전과 로그아웃 후에는 이름을 보여 주지 않는다', () => {
  const request = signupRequest(form)
  const { id } = signupLocalMock(request)
  const same = { ...request, email: request.email.toLowerCase() }
  assert.throws(() => signupLocalMock(same), { code: 'MEMBER_ALREADY_REGISTERED' })
  assert.throws(memberMeMock, { status: 401 })
  for (const wrong of [{ ...same, password: same.password.trim() }, { ...same, email: 'ab+1@example.test' }]) {
    assert.throws(() => loginLocalMock(wrong), { status: 401, code: 'LOGIN_FAILED' })
  }
  memberLoginMock('KAKAO')
  assert.equal(loginLocalMock(same), null)
  assert.throws(signupPendingMock, { code: 'MEMBER_SIGNUP_EXPIRED' })
  assert.deepEqual(memberMeMock(), { name: request.name, accountKey: String(id) })
  memberLogoutMock()
  assert.throws(memberMeMock, { status: 401 })
})

test('같은 이름으로 가입한 두 자체 계정 모두 소셜 예시 예약의 목록과 상세가 보이지 않는다', () => {
  const request = signupRequest(form)
  const keys = new Set()
  for (const email of ['one@example.test', 'two@example.test']) {
    signupLocalMock({ ...request, email })
    loginLocalMock({ email, password: request.password })
    keys.add(memberMeMock().accountKey)
    assert.deepEqual(memberReservationsMock(0).content, [])
    assert.throws(() => memberReservationMock('IE-261201-DEF567'), { status: 403 })
    memberLogoutMock()
  }
  assert.equal(keys.size, 2)
})

mock.module('../src/api/client.js', {
  exports: { ...client, api: { post: (...args) => args } },
})
const { signupLocal, loginLocal } = await import('../src/api/member.js')

test('공통 POST로 자체 가입과 로그인을 구분하고 각 요청에 허용한 칸만 보낸다', () => {
  const request = signupRequest(form)
  const mixed = { ...request, provider: 'NAVER', signupId: 'social', id: 7 }
  assert.deepEqual(signupLocal(mixed), ['/api/members/local', request])
  assert.deepEqual(loginLocal(mixed), ['/api/auth/login', { email: request.email, password: request.password }])
})
