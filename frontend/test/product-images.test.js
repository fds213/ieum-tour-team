import assert from 'node:assert/strict'
import { test } from 'node:test'
import { keepEdits } from '../src/pages/admin/product/productImageEdits.js'
import { api } from '../src/api/client.js'
import {
  deleteAdminProductImage, getAdminProductImages, saveAdminProductImages, uploadAdminProductImage,
} from '../src/api/product.js'
import {
  adminProductImagesMock, deleteAdminProductImageMock, saveAdminProductImagesMock, uploadAdminProductImageMock,
} from '../src/mocks/product.js'

test('상품의 사진 주소를 사용하고 파일은 한 장씩, 배치는 주소 없이 보낸다', async (t) => {
  const path = '/api/admin/products/3/images'
  const file = new File(['test'], 'sample.png')
  globalThis.document = { cookie: 'XSRF-TOKEN=test' }
  t.after(() => { delete globalThis.document })
  const request = t.mock.method(globalThis, 'fetch', async () => Response.json({ success: true, data: [] }))
  await getAdminProductImages(3)
  await uploadAdminProductImage(3, file)
  const photo = { id: 7, imageType: 'GALLERY', altText: null }
  const original = { ...photo, fileUrl: '/a', displayOrder: 1 }
  await saveAdminProductImages(3, { base: [original], images: [{ ...original, altText: '제주' }] })
  await deleteAdminProductImage(3, 7)
  await api.postForm('/api/admin/login', { username: 'a b' })
  const calls = request.mock.calls.map((call) => call.arguments)
  assert.deepEqual(calls.map(([url, { method }]) => [method, url]), [
    ['GET', path], ['POST', path], ['PUT', path], ['DELETE', path + '/7'], ['POST', '/api/admin/login'],
  ])
  const [, [, upload], [, save], , [, login]] = calls
  assert.ok(upload.body instanceof FormData)
  assert.deepEqual([...upload.body.entries()], [['file', file]])
  assert.equal(upload.headers['Content-Type'], undefined)
  assert.equal(upload.headers['X-XSRF-TOKEN'], 'test')
  assert.equal(save.headers['Content-Type'], 'application/json')
  assert.deepEqual(JSON.parse(save.body), { base: [photo], images: [{ ...photo, altText: '제주' }] })
  assert.equal(login.headers['Content-Type'], 'application/x-www-form-urlencoded;charset=UTF-8')
  assert.equal(login.body, 'username=a+b')
})

test('가짜 서버도 다른 상품과 중복 번호를 거절하고 대표를 지워도 새로 지정하지 않는다', () => {
  const [cover, ...rest] = adminProductImagesMock(3)
  const [other] = adminProductImagesMock(2)
  assert.throws(() => deleteAdminProductImageMock(3, other.id), { code: 'PRODUCT_IMAGE_NOT_FOUND' })
  for (const first of [other, rest[0]]) {
    assert.throws(() => saveAdminProductImagesMock(3, { base: [cover, ...rest], images: [first, ...rest] }), { status: 400 })
  }
  assert.throws(() => uploadAdminProductImageMock(3, new File(['x'], 'sample.svg')), { code: 'INVALID_IMAGE' })
  assert.ok(deleteAdminProductImageMock(3, cover.id).every((item) => item.imageType === 'GALLERY'))
  const [photo, ...gallery] = uploadAdminProductImageMock(3, new File(['x'], 'sample.png'))
  assert.equal(photo.imageType, 'THUMBNAIL')
  const request = { base: [photo, ...gallery], images: [{ ...photo, altText: '   ' }, ...gallery.reverse()] }
  const saved = saveAdminProductImagesMock(3, request)
  assert.throws(() => saveAdminProductImagesMock(3, request), { code: 'PRODUCT_IMAGES_CHANGED' })
  assert.equal(saved[0].altText, null)
  assert.equal(saved[1].id, rest.at(-1).id)
  deleteAdminProductImageMock(3, photo.id)
})

test('올리기·삭제로 받은 목록에 다른 관리자의 수정이 있으면 내 편집본으로 덮어쓰지 않는다', () => {
  const [a, b, c] = [1, 2, 3].map((id) => ({ id, imageType: 'GALLERY', altText: null }))
  const draft = { base: [a, b], images: [{ ...a, altText: '내 글' }, b] }
  const other = { ...b, altText: '다른 관리자' }
  const uploaded = keepEdits(draft, [a, b, c])
  assert.equal(uploaded.conflict, false)
  assert.equal(uploaded.images[0].altText, '내 글')
  assert.ok(keepEdits(draft, [a, other, c]).conflict)
  assert.ok(keepEdits(uploaded, [a, other], c.id).conflict)
})
