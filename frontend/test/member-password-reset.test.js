import assert from 'node:assert/strict'
import { mock, test } from 'node:test'
import * as client from '../src/api/client.js'

const signup = { email: 'one@example.test', phone: '01000000000', name: '예시', password: '가'.repeat(15) }
const reset = { email: ' ONE@example.test ', phone: signup.phone, newPassword: ' ' + '나'.repeat(15) + ' ' }

const preview = mock.module('../src/api/client.js', {
  exports: { ...client, isMocked: () => true, mockResponse: async (makeData) => makeData() },
})
const { signupLocal, loginLocal, getMemberMe, resetLocalPassword, passwordResetEnabled } = await import('../src/api/member.js?preview')
preview.restore()

test('체험 계정이 없거나 번호가 다르면 같은 응답을 주고 가입 비밀번호를 유지한다', async () => {
  await signupLocal(signup)
  assert.equal(await resetLocalPassword({ ...reset, email: 'unknown@example.test' }), null)
  assert.equal(await resetLocalPassword({ ...reset, phone: '01000000001' }), null)
  assert.equal(await loginLocal(signup), null)
})

test('체험 재설정은 대상만 로그아웃시키고 새 비밀번호의 공백을 보존한다', async () => {
  const other = { ...signup, email: 'two@example.test' }
  await signupLocal(other)
  await loginLocal(other)
  const request = { ...reset, email: other.email }
  assert.equal(await resetLocalPassword(request), null)
  await assert.rejects(getMemberMe(), { status: 401 })
  for (const password of [other.password, reset.newPassword.trim()]) {
    await assert.rejects(loginLocal({ ...other, password }), { status: 401 })
  }
  await loginLocal({ ...other, password: reset.newPassword })
  assert.equal((await getMemberMe()).name, other.name)
  await resetLocalPassword({ ...reset, email: 'another@example.test' })
  assert.equal((await getMemberMe()).name, other.name)
})

test('가입 때 받은 번호와 정리한 이메일로 대조한다', async () => {
  const email = 'three@example.test'
  await signupLocal({ ...signup, email })
  await resetLocalPassword({ ...reset, email: ' THREE@example.test ' })
  await loginLocal({ email, password: reset.newPassword })
})

mock.module('../src/api/client.js', {
  exports: { ...client, isMocked: () => false, api: { post: (...args) => args } },
})
const server = await import('../src/api/member.js?server')

test('체험과 서버 모두 기본은 숨김이고 재설정 요청은 공통 POST로 세 항목만 보낸다', () => {
  assert.equal(passwordResetEnabled, false)
  assert.equal(server.passwordResetEnabled, false)
  const mixed = { ...reset, signupId: 'social', password: signup.password, accountKey: '1' }
  assert.deepEqual(server.resetLocalPassword(mixed), ['/api/auth/password-reset', reset])
})
