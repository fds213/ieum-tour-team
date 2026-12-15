// A-40 관리자 공지사항, A-49 관리자 사이트 설정
import { AdminNotices } from './AdminNotices.jsx'
import { AdminSiteSettings } from './AdminSiteSettings.jsx'

export const contentRoutes = [
  { path: '/admin/notices', element: <AdminNotices /> },
  { path: '/admin/site-settings', element: <AdminSiteSettings /> },
]
