/*
 * 관리자 메뉴. 메뉴 이름(주소의 마지막 부분)이 곧 관리자 API 의 자원 이름이다: /admin/products → /api/admin/products
 * screens 는 그 메뉴가 맡는 화면 ID(docs/screens.md). 화면을 만들기 전에는 "준비 중인 화면"이 보인다(App.jsx).
 */
export const ADMIN_MENU = [
  { title: null, items: [{ path: '/admin', label: '대시보드', screens: 'A-02' }] },
  {
    title: '상품관리',
    items: [
      { path: '/admin/products', label: '상품', screens: 'A-10~A-15' },
      { path: '/admin/categories', label: '카테고리', screens: 'A-16' },
    ],
  },
  { title: '출발일관리', items: [{ path: '/admin/departures', label: '출발일', screens: 'A-20~A-24' }] },
  {
    title: '예약관리',
    items: [
      { path: '/admin/reservations', label: '예약', screens: 'A-30~A-34' },
      { path: '/admin/refunds', label: '취소·환불', screens: 'A-35' },
    ],
  },
  {
    title: '게시판',
    items: [
      { path: '/admin/notices', label: '공지사항', screens: 'A-40' },
      { path: '/admin/faqs', label: 'FAQ', screens: 'A-41' },
      { path: '/admin/terms', label: '약관', screens: 'A-42' },
      { path: '/admin/company-histories', label: '회사 소개·연혁', screens: 'A-51' },
    ],
  },
  {
    title: '설정',
    items: [
      { path: '/admin/admin-users', label: '관리자 계정', screens: 'A-47' },
      { path: '/admin/site-settings', label: '사이트 설정', screens: 'A-49' },
    ],
  },
]
