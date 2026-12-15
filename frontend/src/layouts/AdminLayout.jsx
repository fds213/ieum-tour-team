// 관리자 화면(/admin)의 공통 틀 — 왼쪽 메뉴 + 머리(이름·비밀번호 바꾸기·로그아웃) + 화면
import { useEffect, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { ADMIN_PASSWORD_CHANGE_REQUIRED, ApiError, isAdminAuthError } from '../api/client.js'
import { getMe, logout } from '../api/member.js'
import { ErrorMessage } from '../components/ErrorMessage.jsx'
import { Loading } from '../components/Loading.jsx'
import { Logo } from '../components/Logo.jsx'
import { PageErrorBoundary } from '../components/PageErrorBoundary.jsx'
import { useMountedRef } from '../utils/mounted.js'
import { ADMIN_LOGIN_PATH, ADMIN_PASSWORD_PATH, useAdminAuthRedirect } from './adminAuth.js'
import { ADMIN_MENU } from './adminMenu.js'
import styles from './AdminLayout.module.css'

/*
 * 관리자 API(/api/admin/**)는 관리자로 로그인해야 부를 수 있다(docs/api/member.md 1.6).
 * - 틀을 열면 먼저 GET /api/admin/me 로 로그인했는지 본다. 확인될 때까지 영역 화면을 그리지 않는다 —
 *   로그인하지 않았으면 로그인 화면으로, 임시 비밀번호로 들어왔으면 비밀번호 바꾸기 화면으로 보낸다.
 * - 쓰는 도중 어느 관리자 API든 401·403(비밀번호 바꾸기 전)이 오면 같은 곳으로 보낸다(adminAuth.js).
 * 영역 화면은 로그인을 따로 확인하지 않는다.
 */
function AdminLayout() {
  const location = useLocation()
  const redirect = useAdminAuthRedirect()
  const [me, setMe] = useState(null)
  const [error, setError] = useState(null)
  const [retry, setRetry] = useState(0)

  // 로그인한 관리자를 불러온다. 401 이면 로그인 화면, 비밀번호를 바꿔야 하면 비밀번호 바꾸기 화면으로
  useEffect(() => {
    let ignore = false
    getMe()
      .then((data) => {
        if (ignore) return
        if (data.passwordChangeRequired) redirect({ code: ADMIN_PASSWORD_CHANGE_REQUIRED })
        else setMe(data)
      })
      .catch((e) => {
        if (ignore) return
        if (isAdminAuthError(e)) redirect(e)
        else setError(e)
      })
    return () => {
      ignore = true
    }
  }, [redirect, retry])

  let content
  if (me) content = <Outlet context={me} />
  else if (error)
    content = (
      <ErrorMessage
        error={error}
        onRetry={() => {
          setError(null)
          setRetry((n) => n + 1)
        }}
      />
    )
  else content = <Loading text="로그인을 확인하는 중입니다…" />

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
      <div className={styles.body}>
        {me && <AdminHeader me={me} />}
        <main className={styles.main}>
          <PageErrorBoundary
            resetKey={location.key}
            message="잠시 후 다시 시도해 주세요. 오류가 계속되면 새로고침하거나 관리자 메뉴에서 다른 화면을 열어 주세요."
          >
            {content}
          </PageErrorBoundary>
        </main>
      </div>
    </div>
  )
}

// 머리: 로그인한 관리자 이름, 비밀번호 바꾸기(쓸 수 있을 때만 — api/member.js), 로그아웃
function AdminHeader({ me }) {
  const navigate = useNavigate()
  const location = useLocation()
  const mounted = useMountedRef()
  const [pending, setPending] = useState(false)
  const [failure, setFailure] = useState(null)
  const here = `${location.pathname}${location.search}${location.hash}`

  /** 로그아웃하고 로그인 화면으로. 실패하면 로그인이 남아 있으니 옮기지 않고 이유를 보인다 */
  async function onLogout() {
    if (pending) return
    setPending(true)
    setFailure(null)
    try {
      await logout()
    } catch (e) {
      if (!mounted.current) return
      setPending(false)
      setFailure(e instanceof ApiError ? e.message : '로그아웃하지 못했습니다. 잠시 후 다시 시도해 주세요.')
      return
    }
    if (mounted.current) navigate(ADMIN_LOGIN_PATH, { replace: true })
  }

  return (
    <header className={styles.header}>
      {failure && (
        <p role="alert" className={styles.headerError}>
          {failure}
        </p>
      )}
      <p className={styles.who}>
        <strong>{me.name}</strong>님
      </p>
      <Link to={ADMIN_PASSWORD_PATH} state={{ from: here }} className={styles.headerLink}>
        비밀번호 바꾸기
      </Link>
      <button type="button" onClick={onLogout} disabled={pending} className={styles.headerButton}>
        {pending ? '로그아웃하는 중…' : '로그아웃'}
      </button>
    </header>
  )
}

export { AdminLayout }
