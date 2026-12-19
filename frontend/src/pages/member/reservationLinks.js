// C-23 내 예약 목록과 회원 상세(C-13) 주소
import { RESERVATION_ACCESS_DENIED } from '../../api/reservation.js'

/** 상세와 목록을 오갈 때 쪽 번호만 유지한다. */
export function memberReservationLink(page = 1, reservationNo) {
  const detail = reservationNo ? '/' + encodeURIComponent(reservationNo) : ''
  return '/me/reservations' + detail + (page > 1 ? `?page=${page}` : '')
}

/** 회원 본인 예약이 아닌 경우만 목록으로 돌아간다. 관리자 권한 거절과 구분한다. */
export function deniedReservationRedirect(error, page, reservationNo) {
  if (!reservationNo || error.code !== RESERVATION_ACCESS_DENIED) return null
  return { to: memberReservationLink(page), replace: true, state: { denied: true } }
}
