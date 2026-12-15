// C-10 예약 신청서가 불러온 출발건·약관(또는 오류)을 담는 상태. ReservationNew.jsx 가 쓴다.
// 신청서를 띄운 뒤 다시 불러오다(가격·결제 방식·약관 판이 바뀌었을 때) 실패하면 받아 둔 신청서는 그대로 둔다
// — 신청서가 내려가면 입력한 예약자·여행자 정보와 동의가 지워진다.
import {
  DEPARTURE_FULL,
  DEPARTURE_NOT_BOOKABLE,
  DEPARTURE_NOT_FOUND,
  RESERVATION_PRICE_CHANGED,
} from '../../api/reservation.js'
import { termsRejected } from './termsAgreement.js'

/** 아직 아무것도 받지 않았다 */
export const EMPTY_LOAD = { key: null, departure: null, terms: null, error: null, reloadError: null }

/** 출발건·약관을 받았다. key 는 그것을 부른 조건이다 */
export function loadSucceeded(key, departure, terms) {
  return { key, departure, terms, error: null, reloadError: null }
}

/** 불러오기가 실패했다. 신청서를 이미 띄웠으면 그대로 두고 다시 불러오기 실패(reloadError)만 적는다 */
export function loadFailed(previous, key, error) {
  // 출발건이 없어졌다는 답(404)은 다시 시도해도 같으니 신청서를 두지 않는다
  if (previous.departure && error?.code !== DEPARTURE_NOT_FOUND) {
    return { ...previous, key, error: null, reloadError: error }
  }
  return { key, departure: null, terms: null, error, reloadError: null }
}

// 신청이 거절된 이유에 따라 바꿀 안내와 다시 불러올 항목을 고른다
export function bookingFailureActions(failure) {
  const code = failure?.code
  const fields = failure?.fieldErrors ?? []
  return {
    chooseDeparture: code === DEPARTURE_FULL || code === DEPARTURE_NOT_BOOKABLE || code === DEPARTURE_NOT_FOUND,
    reloadPrice: code === RESERVATION_PRICE_CHANGED,
    reloadPlan: fields.some(({ field }) => field === 'paymentPlan'),
    reloadTerms: termsRejected(fields),
  }
}
