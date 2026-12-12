// A-30 예약 목록 · A-31 예약 상세
import { AdminReservationDetail } from './AdminReservationDetail.jsx'
import { AdminReservationList } from './AdminReservationList.jsx'

export const reservationRoutes = [
  { path: '/admin/reservations', element: <AdminReservationList /> },
  { path: '/admin/reservations/:id', element: <AdminReservationDetail /> },
]
