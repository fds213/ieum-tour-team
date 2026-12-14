// A-20 출발일 목록·A-23 출발건 상세가 함께 쓰는 상태 단추

/** 지금 상태에서 누를 수 있는 단추(user-flow.md 4.3). 행사취소는 A-24로만 한다 */
export const STATUS_ACTIONS = {
  READY: [{ status: 'OPEN', label: '모객 시작' }],
  OPEN: [
    { status: 'GUARANTEED', label: '출발확정' },
    { status: 'CLOSED', label: '마감' },
  ],
  GUARANTEED: [{ status: 'CLOSED', label: '마감' }],
  CLOSED: [
    { status: 'OPEN', label: '다시 열기(모객중)' },
    { status: 'GUARANTEED', label: '다시 열기(출발확정)' },
  ],
}
