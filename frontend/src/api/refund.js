import { completeAdminRefundMock, getAdminRefundsMock } from '../mocks/refund.js'
import { api, isMocked, mockResponse, toQueryString } from './client.js'

/** A-35 관리자 환불 목록을 읽는다. */
export function getAdminRefunds(query) {
  if (isMocked('admin/refunds')) return mockResponse(() => getAdminRefundsMock(query))
  return api.get(`/api/admin/refunds${toQueryString(query)}`)
}

/** 은행에서 이체를 마친 환불의 완료를 기록한다. */
export function completeAdminRefund(id, request) {
  if (isMocked('admin/refunds')) return mockResponse(() => completeAdminRefundMock(id, request))
  return api.patch(`/api/admin/refunds/${id}`, request)
}
