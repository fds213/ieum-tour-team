// 예약 상세를 아직 그릴 수 없을 때(C-11·C-13·C-14 공통): 불러오는 중 · 실패 · 없는 예약번호 · 조회 확인 없음·만료
import { Navigate } from 'react-router-dom'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Loading } from '../../components/Loading.jsx'
import { PageNotFound } from '../../components/NotFound.jsx'
import { lookupHref } from './reservationAccess.js'

/**
 * access 는 useReservation() 의 결과. status 가 'ready' 가 아닐 때 화면 대신 그린다.
 * 조회 확인이 없거나 만료됐으면 예약 조회(C-12)로 보낸다 — 예약번호를 채워 두고, 만료면 "확인이 끝났습니다"를 보인다(명세 C-13 오류).
 * 이동은 replace — 뒤로 가기로 이 화면에 돌아와 다시 튕기지 않게.
 */
function ReservationNotReady({ access }) {
  switch (access.status) {
    case 'notFound':
      return <PageNotFound />
    case 'noAccess':
      return <Navigate to={lookupHref(access.reservationNo)} replace />
    case 'expired':
      return <Navigate to={lookupHref(access.reservationNo, true)} replace />
    case 'error':
      return <ErrorMessage error={access.error} onRetry={access.retry} />
    default:
      return <Loading />
  }
}

export { ReservationNotReady }
