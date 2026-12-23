import assert from 'node:assert/strict'
import { mock, test } from 'node:test'
import * as client from '../src/api/client.js'
import { termsMock } from '../src/mocks/content.js'
import { memberLoginMock, memberMeMock, memberLogoutMock, signupPendingMock, signupMock } from '../src/mocks/member.js'
import { signupProblems, signupRequest, signupTerms } from '../src/pages/member/signup.js'

const terms = signupTerms(termsMock())
const form = { name: ' 예시 ', phone: '010-0000-0000', verified: '010-0000-0000', signupId: 'first', terms, agreed: [1, 8] }

test('가입 필수 두 판과 선택 한 판만 고르고 예약용 개인정보 동의로 대신할 수 없다', () => {
  assert.deepEqual(terms.map(({ id, required }) => [id, required]), [[1, true], [8, true], [7, false]])
  for (const id of [1, 8]) assert.deepEqual(signupTerms(termsMock().filter((term) => term.id !== id)), [])
  assert.equal(signupRequest({ ...form, agreed: [1, 6, 7] }), null)
  assert.deepEqual(signupRequest({ ...form, agreed: [6, 7, 8, 1] }).agreedTermIds, [1, 8, 7])
})

test('약관 판이 바뀌면 새 동의, 번호를 고치면 새 인증이 필요하다', () => {
  const updated = terms.map((term) => term.id === 8 ? { ...term, id: 9 } : term)
  assert.equal(signupRequest({ ...form, terms: updated }), null)
  assert.equal(signupRequest({ ...form, phone: '01000000001' }), null)
  assert.equal(signupRequest({ ...form, name: '  ' }), null)
  assert.deepEqual(signupRequest(form), {
    name: '예시', phone: '01000000000', signupId: 'first', agreedTermIds: [1, 8],
  })
})

test('가입을 막는 칸마다 이유를 알리고, 이유가 없을 때만 가입 요청을 만든다', () => {
  const local = { ...form, local: { email: ' a.b+1@example.test ', password: 'trip-2026-test' } }
  const keys = (changes) => Object.keys(signupProblems({ ...local, ...changes }))
  assert.deepEqual(keys(), [])
  assert.ok(signupRequest(local))
  assert.deepEqual(signupProblems(form), {}) // 소셜 가입은 이메일·비밀번호를 받지 않는다
  for (const email of ['', 'abc', 'a@b', 'a@@b.kr', '가@example.test', 'a b@example.test', 'a@example..test']) {
    assert.deepEqual(keys({ local: { ...local.local, email } }), ['email'], email)
  }
  assert.deepEqual(keys({ local: { ...local.local, password: 'short' } }), ['password'])
  assert.deepEqual(keys({ name: '  ' }), ['name'])
  assert.deepEqual(keys({ phone: '011-1234-5678' }), ['phone'])
  assert.deepEqual(keys({ verified: '' }), ['verified'])
  assert.deepEqual(keys({ agreed: [1] }), ['agreedTermIds'])
})

test('다른 탭에서 로그인을 시작했거나 10분이 지나면 이전 양식으로 가입하지 못한다', (t) => {
  t.mock.timers.enable({ apis: ['Date'] })
  memberLoginMock('KAKAO')
  const first = signupPendingMock()
  assert.throws(() => signupMock(), { code: 'MEMBER_SIGNUP_EXPIRED' })
  memberLoginMock('NAVER')
  assert.throws(() => signupMock(first.signupId), { code: 'MEMBER_SIGNUP_EXPIRED' })
  t.mock.timers.tick(600000)
  assert.throws(() => signupPendingMock(), { code: 'MEMBER_SIGNUP_EXPIRED' })
})

test('가입 직후에는 회원 권한이 없고 다시 로그인한 뒤에만 내 정보를 읽는다', () => {
  assert.equal(memberLoginMock('GOOGLE'), '/signup/social')
  const result = signupMock(signupPendingMock().signupId)
  assert.throws(memberMeMock, { status: 401 })
  assert.equal(memberLoginMock(result.provider), '/login/complete')
  assert.ok(memberMeMock().name)
  memberLogoutMock()
  assert.throws(memberMeMock, { status: 401 })
})

test('이름이 같은 체험 회원을 번갈아 로그인해도 가입 때 받은 번호가 문자열로 나온다', () => {
  const members = ['KAKAO', 'NAVER'].map((provider) => {
    assert.equal(memberLoginMock(provider), '/signup/social')
    return signupMock(signupPendingMock().signupId)
  })
  assert.notEqual(members[0].id, members[1].id)
  for (const { id, provider } of [members[0], members[1], members[0]]) {
    assert.equal(memberLoginMock(provider), '/login/complete')
    assert.deepEqual(memberMeMock(), { name: '예시 회원', accountKey: String(id) })
  }
  memberLogoutMock()
})

// 묶음을 실제 서버로 바꾼 뒤 보낼 주소와 본문을 공통 호출 직전에서 확인한다.
const post = mock.fn((...args) => args)
mock.module('../src/api/client.js', {
  exports: { ...client, api: { get: (url) => url, post } },
})
const api = await import('../src/api/member.js')

test('일반 실행은 가입 대기와 내 정보를 모두 서버에서 읽는다', async () => {
  assert.equal(await api.getSignupPending(), '/api/members/signup-pending')
  assert.equal(await api.getMemberMe(), '/api/me')
})

test('고정한 로그인 주소 세 곳만 허용하고 가입과 로그아웃은 공통 POST를 쓴다', async () => {
  for (const id of ['KAKAO', 'NAVER', 'GOOGLE']) {
    assert.equal(api.memberLoginPath(id), '/oauth2/authorization/' + id.toLowerCase())
  }
  for (const id of ['//example.org', 'constructor', 'KAKAO?next=/']) assert.throws(() => api.memberLoginPath(id))
  const request = signupRequest(form)
  assert.deepEqual(api.signupMember({ ...request, provider: 'NAVER', id: 7 }), ['/api/members', request])
  assert.deepEqual(await api.logoutMember(), ['/api/members/logout'])
})

test('이미 만료된 세션의 로그아웃은 끝내고 CSRF 거절은 실패로 알린다', async () => {
  post.mock.mockImplementationOnce(() => { throw new client.ApiError(401, 'UNAUTHORIZED') })
  assert.equal(await api.logoutMember(), null)
  post.mock.mockImplementationOnce(() => { throw new client.ApiError(403, 'FORBIDDEN') })
  await assert.rejects(api.logoutMember(), { status: 403 })
})
