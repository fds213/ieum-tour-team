export const memberPreview = false
export const requests = []
// 내 예약 시험에서 응답을 보낼 시점과 순서를 정한다.
export const getMemberReservations = () => new Promise((resolve, reject) => requests.push({ resolve, reject }))
export const getMemberReservation = getMemberReservations
