// C-04 출발편 목록과 인원 선택에서 예약·최소 출발 인원을 같은 문구로 표시한다.
export function formatDepartureBookingCount({ bookedTravelers, minPax }) {
  if (!Number.isInteger(bookedTravelers) || !Number.isInteger(minPax)) return null
  return `예약 ${bookedTravelers}명 (최소출발 ${minPax}명)`
}
