import assert from 'node:assert/strict'
import test from 'node:test'
import { adminSiteSettingsMock, siteSettingsMock, updateAdminSiteSettingsMock } from '../src/mocks/content.js'
import { siteSettingsRequest } from '../src/pages/admin/content/siteSettingsForm.js'

test('계좌를 해제하고 운영 설정은 관리자에게만 보여 준다', () => {
  const form = adminSiteSettingsMock()
  form.bankAccount = { bankName: ' ', accountNo: '', accountHolder: '' }
  form.lunchHours = '12:00~13:00'
  form.domesticFullPaymentLimitAmount = '0'
  form.relatedLinks.reverse()
  form.snsLinks.reverse()
  const { request, errors } = siteSettingsRequest(form)
  assert.deepEqual(errors, {})
  assert.equal(request.bankAccount, null)
  assert.equal(request.domesticFullPaymentLimitAmount, 0)
  assert.equal('infantOccupiesSeat' in request, false)
  assert.equal('cityTourUrl' in request, false)
  assert.equal('companyIntroHtml' in request, false)
  const saved = updateAdminSiteSettingsMock(request)
  assert.deepEqual(saved, { ...request, infantOccupiesSeat: true })
  const data = siteSettingsMock()
  for (const key of ['unpaidReleaseDays', 'domesticFullPaymentLimitAmount', 'infantOccupiesSeat']) {
    assert.equal(key in data, false)
  }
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
