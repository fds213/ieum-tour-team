import assert from 'node:assert/strict'
import test from 'node:test'
import { adminSiteSettingsMock, siteSettingsMock, updateAdminSiteSettingsMock } from '../src/mocks/content.js'
import { siteSettingsErrors, siteSettingsRequest } from '../src/pages/admin/content/siteSettingsForm.js'

test('링크를 옮기거나 앞 행을 지우면 서버 오류도 이동하고 해당 행을 지우면 사라진다', () => {
  const form = adminSiteSettingsMock()
  const [first, second] = form.snsLinks
  const errors = { 'snsLinks[1].url': '주소 오류', 'relatedLinks[0].name': '이름 오류' }
  const after = (snsLinks) => siteSettingsErrors(errors, form, { ...form, snsLinks }, 'snsLinks')
  const moved = { 'snsLinks[0].url': '주소 오류', 'relatedLinks[0].name': '이름 오류' }
  assert.deepEqual(after([second, first]), moved)
  assert.deepEqual(after([second]), moved)
  assert.deepEqual(after([first]), { 'relatedLinks[0].name': '이름 오류' })
})

test('해제 기간과 전액 결제 기준의 상한을 유지하고 1일 또는 1원 초과는 거절한다', () => {
  const form = { ...adminSiteSettingsMock(), unpaidReleaseDays: '30', domesticFullPaymentLimitAmount: '9007199254740991' }
  const { request, errors } = siteSettingsRequest(form)
  assert.deepEqual(errors, {})
  assert.equal(request.domesticFullPaymentLimitAmount, Number.MAX_SAFE_INTEGER)
  const saved = updateAdminSiteSettingsMock(request)
  const next = siteSettingsRequest({ ...saved, businessHours: '평일 10:00–17:00' })
  assert.deepEqual(next.errors, {})
  assert.deepEqual(next.request, { ...request, version: saved.version, businessHours: '평일 10:00–17:00', unpaidReleaseDays: 30 })
  for (const [field, value] of Object.entries({ unpaidReleaseDays: 31, domesticFullPaymentLimitAmount: 9007199254740992 })) {
    assert.ok(siteSettingsRequest({ ...form, [field]: String(value) }).errors[field], field)
    assert.throws(() => updateAdminSiteSettingsMock({ ...next.request, [field]: value }), { status: 400, code: 'INVALID_INPUT' })
  }
})

test('계좌 해제 뒤 이전 버전으로 되돌릴 수 없고 운영 설정은 관리자에게만 보여 준다', () => {
  const form = { ...adminSiteSettingsMock(), unpaidReleaseDays: '0' }
  const stale = siteSettingsRequest({ ...form, businessHours: '평일 오후' }).request
  form.bankAccount = { bankName: ' ', accountNo: '', accountHolder: '' }
  form.lunchHours = '12:00~13:00'
  form.domesticFullPaymentLimitAmount = '0'
  form.relatedLinks.reverse()
  form.snsLinks.reverse()
  const { request, errors } = siteSettingsRequest(form)
  assert.deepEqual(errors, {})
  assert.equal(request.bankAccount, null)
  assert.equal(request.domesticFullPaymentLimitAmount, 0)
  assert.equal(request.unpaidReleaseDays, 0)
  for (const key of ['infantOccupiesSeat', 'cityTourUrl', 'companyIntroHtml']) assert.equal(key in request, false)
  assert.equal('lodgingMenuEnabled' in form, false)
  assert.equal('passMenuEnabled' in form, false)
  const saved = updateAdminSiteSettingsMock({ ...request, lodgingMenuEnabled: true, passMenuEnabled: true })
  assert.deepEqual(saved, { ...request, version: form.version + 1, infantOccupiesSeat: true })
  assert.throws(() => updateAdminSiteSettingsMock(stale), { status: 409, code: 'SITE_SETTINGS_CHANGED' })
  assert.deepEqual(adminSiteSettingsMock(), saved)
  const data = siteSettingsMock()
  for (const key of ['version', 'unpaidReleaseDays', 'domesticFullPaymentLimitAmount', 'infantOccupiesSeat']) {
    assert.equal(key in data, false)
  }
  assert.equal(data.lodgingMenuEnabled, false)
  assert.equal(data.passMenuEnabled, false)
  assert.equal(data.lunchHours, form.lunchHours)
  assert.deepEqual(data.relatedLinks, form.relatedLinks)
  assert.deepEqual(data.snsLinks, form.snsLinks)
  assert.equal(siteSettingsRequest({ ...form, domesticFullPaymentLimitAmount: '' }).request.domesticFullPaymentLimitAmount, null)
})

test('계좌 일부, 잘못된 시간·금액·주소는 칸별로 바로잡을 수 있다', () => {
  const form = { ...adminSiteSettingsMock(), bankAccount: { bankName: '예시은행' }, lunchHours: '25:00~13:00',
    logoUrl: 'javascript:void(0)', unpaidReleaseDays: '-1', domesticFullPaymentLimitAmount: '1.5' }
  const { errors } = siteSettingsRequest(form)
  for (const field of ['bankAccount.accountNo', 'bankAccount.accountHolder', 'lunchHours', 'logoUrl',
    'unpaidReleaseDays', 'domesticFullPaymentLimitAmount']) assert.ok(errors[field], field)
})
