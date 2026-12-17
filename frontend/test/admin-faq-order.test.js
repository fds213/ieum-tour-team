import assert from 'node:assert/strict'
import { test } from 'node:test'
import { deleteAdminFaq, reorderAdminFaqs } from '../src/api/content.js'
import { adminFaqsMock, deleteAdminFaqMock, reorderAdminFaqsMock } from '../src/mocks/content.js'
import { moveFaq, moveFaqCategory } from '../src/pages/admin/content/faqOrder.js'

const faqs = [
  { id: 1, category: '예약', visible: false },
  { id: 2, category: '취소', visible: true },
  { id: 3, category: '여행 준비', visible: true },
  { id: 4, category: '예약', visible: true },
  { id: 5, category: '취소', visible: false },
]

test('분류 안에서 질문을 옮기면 다른 분류와 숨긴 질문도 전체 순서에 남는다', () => {
  assert.deepEqual(moveFaq(faqs, '예약', 1, 0).map(({ id }) => id), [4, 2, 3, 1, 5])
  assert.deepEqual(moveFaq(faqs, '취소', 0, 1).map(({ id }) => id), [1, 5, 3, 4, 2])
  assert.equal(moveFaq(faqs, '예약', 0, -1), faqs)
  assert.equal(moveFaq(faqs, '예약', 1, 1), faqs)
})

test('분류를 바꾸면 뒤 분류의 흩어진 질문만 앞 분류 앞으로 옮긴다', () => {
  const ordered = moveFaqCategory(faqs, '예약', '취소')
  assert.deepEqual(ordered.map(({ id }) => id), [2, 5, 1, 3, 4])
  assert.deepEqual(moveFaqCategory(faqs, '취소', '여행 준비').map(({ id }) => id), [1, 3, 2, 4, 5])
  assert.equal(moveFaqCategory(faqs, '예약', '예약'), faqs)
})

test('전체 이전 순서와 분류를 보내고 삭제 시각의 시간대 부호를 인코딩한다', async (t) => {
  globalThis.document = { cookie: 'XSRF-TOKEN=example' }
  t.after(() => { delete globalThis.document })
  const calls = []
  const ordered = moveFaq(faqs, '예약', 0, 1)
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    calls.push({ url, ...options })
    return Response.json({ success: true, data: options.method === 'PATCH' ? ordered : null })
  })

  assert.deepEqual(await reorderAdminFaqs(faqs, ordered), ordered)
  assert.equal(calls[0].url, '/api/admin/faqs/order')
  assert.equal(calls[0].method, 'PATCH')
  assert.deepEqual(JSON.parse(calls[0].body), {
    faqIds: [4, 2, 3, 1, 5],
    before: faqs.map(({ id, category }) => ({ id, category })),
  })
  assert.equal(await deleteAdminFaq(4, '2026-12-14T10:00:00+09:00'), null)
  assert.equal(calls[1].method, 'DELETE')
  assert.equal(calls[1].url, '/api/admin/faqs/4?updatedAt=2026-12-14T10%3A00%3A00%2B09%3A00')
  assert.equal(calls[1].headers['X-XSRF-TOKEN'], 'example')
})

test('가짜 서버도 이전 목록과 수정 시각을 검사하고 성공한 작업만 저장한다', (t) => {
  const storage = new Map()
  globalThis.window = { localStorage: {
    getItem: (key) => storage.get(key) ?? null,
    setItem: (key, value) => storage.set(key, value),
  } }
  t.after(() => { delete globalThis.window })
  const initial = adminFaqsMock()
  const before = initial.map(({ id, category }) => ({ id, category }))
  const faqIds = initial.map(({ id }) => id).reverse()
  const stale = before.map((fq, index) => index === 0 ? { ...fq, category: '다른 분류' } : fq)

  assert.throws(() => reorderAdminFaqsMock({ faqIds, before: stale }), { code: 'FAQ_CHANGED' })
  assert.deepEqual(adminFaqsMock(), initial)
  assert.deepEqual(reorderAdminFaqsMock({ faqIds, before }), initial.toReversed())
  const { id, updatedAt } = initial[0]
  assert.throws(() => deleteAdminFaqMock(id, '2020-01-01T00:00:00Z'), { code: 'FAQ_CHANGED' })
  assert.equal(adminFaqsMock().length, initial.length)
  assert.equal(deleteAdminFaqMock(id, updatedAt), null)
  assert.deepEqual(adminFaqsMock(), initial.toReversed().filter((faq) => faq.id !== id))
  assert.throws(() => deleteAdminFaqMock(id, updatedAt), { code: 'FAQ_NOT_FOUND' })
})
