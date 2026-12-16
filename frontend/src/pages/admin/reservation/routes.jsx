// A-30 예약 목록 · A-31 예약 상세 · A-35 취소·환불
import { AdminRefundList } from './AdminRefundList.jsx'

import { AdminReservationDetail } from './AdminReservationDetail.jsx'
import { AdminReservationList } from './AdminReservationList.jsx'

export const reservationRoutes = [
  { path: '/admin/refunds', element: <AdminRefundList /> },

  { path: '/admin/reservations', element: <AdminReservationList /> },
  { path: '/admin/reservations/:id', element: <AdminReservationDetail /> },
]
