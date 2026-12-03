// 관리자 화면(/admin)의 공통 틀 — 왼쪽 메뉴 + 화면
import { Link, NavLink, Outlet } from 'react-router-dom'
import { Logo } from '../components/Logo.jsx'
import { ADMIN_MENU } from './adminMenu.js'
import styles from './AdminLayout.module.css'

/*
 * 관리자 API(/api/admin/**)는 관리자로 로그인해야 부를 수 있다. 로그인하지 않으면 서버가 401 을 돌려주고
 * 화면에는 그 오류 문장("로그인이 필요합니다.")이 보인다. 관리자 로그인 화면(A-01)은 콘텐츠·운영 영역이 만든다.
 */
function AdminLayout() {
  return (
    <div className={styles.page}>
      <aside className={styles.sidebar}>
        <div className={styles.sidebarInner}>
          <div className={styles.brand}>
            <Logo to="/admin" suffix="관리자" light />
          </div>
          <nav aria-label="관리자 메뉴">
            {ADMIN_MENU.map((group, i) => (
              <div key={group.title ?? i} className={styles.group}>
                {group.title && <p className={styles.groupTitle}>{group.title}</p>}
                <ul>
                  {group.items.map((item) => (
                    <li key={item.path}>
                      {/* end: /admin(대시보드)은 /admin/products 에서도 골라진 것으로 보이지 않게 주소가 똑같을 때만 */}
                      <NavLink
                        to={item.path}
                        end={item.path === '/admin'}
                        className={({ isActive }) => `${styles.menuLink} ${isActive ? styles.active : ''}`}
                      >
                        {item.label}
                      </NavLink>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </nav>
          <Link to="/" className={styles.siteLink}>
            고객 화면 보기
          </Link>
        </div>
      </aside>
      <main className={styles.main}>
        <Outlet />
      </main>
    </div>
  )
}

export { AdminLayout }
