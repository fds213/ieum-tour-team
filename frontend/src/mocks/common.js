/*
 * 여러 영역이 함께 쓰는 API의 가짜 데이터. src/api/common.js 가 서버 없이 돌 때(npm run dev:mock) 돌려준다.
 */

/** GET /api/ping 의 data — 가짜 데이터라는 것을 글에 적어 둔다 */
export function pingMock() {
  return { message: 'pong (가짜 데이터)' }
}
