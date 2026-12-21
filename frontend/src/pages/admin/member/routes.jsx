// A-02 대시보드 · A-47 관리자 계정 목록
import { AdminDashboard } from './AdminDashboard.jsx'
import { AdminUserList } from './AdminUserList.jsx'

export const memberRoutes = [
  { path: '/admin', element: <AdminDashboard /> },
  { path: '/admin/admin-users', element: <AdminUserList /> },
]
