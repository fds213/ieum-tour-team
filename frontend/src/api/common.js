import { pingMock } from '../mocks/common.js'
import { api, isMocked, mockResponse } from './client.js'

/*
 * 여러 영역이 함께 쓰는 API. 명세: docs/api/README.md 「공통 응답」의 예시(GET /api/ping)
 * 서버 코드: backend 의 com.ieumtour.common.controller.PingController
 */

/** 서버가 켜져 있는지 확인한다(메인의 개발용 「서버 연결」 줄). 응답: { message: "pong" } */
export function getPing() {
  if (isMocked('common')) return mockResponse(() => pingMock())
  return api.get('/api/ping')
}
