import { useCallback, useEffect, useRef } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { ADMIN_PASSWORD_CHANGE_REQUIRED, onAdminAuthError } from '../api/client.js'

/*
 * 관리자 로그인이 풀렸을 때 화면을 옮기는 일(docs/api/member.md 1.6). 관리자 틀(AdminLayout)과 비밀번호 바꾸기 화면이 쓴다.
 * - 401 UNAUTHORIZED → 로그인 화면(/admin/login). 가려던 주소를 함께 넘겨 로그인 뒤 그 주소로 돌아온다.
 * - 403 ADMIN_PASSWORD_CHANGE_REQUIRED → 비밀번호 바꾸기 화면(/admin/password). 바꾼 뒤 가려던 주소로 간다.
 * 가려던 주소는 화면 주소 뒤 값이 아니라 라우터 state 로 넘긴다 — 남이 만든 링크로 다른 사이트에 보낼 수 없게.
 */

export const ADMIN_LOGIN_PATH = '/admin/login'
export const ADMIN_PASSWORD_PATH = '/admin/password'

/**
 * state 로 받은 「가려던 주소」를 믿을 수 있으면 그대로, 아니면 null. 관리자 화면 주소만 받는다(로그인·비밀번호 화면 말고).
 * 검사는 경로(? 와 # 앞)에만 한다. 상위 폴더(..)·겹친 빗금(//)·역빗금이 든 경로는 관리자 밖이나 다른 사이트로 풀릴 수 있어 받지 않는다.
 * 검색 조건(? 뒤)과 # 뒤는 경로를 바꾸지 못하므로 그대로 둔다 — 검색어가 「제주..여행」이어도 그 목록으로 돌아온다.
 */
export function safeReturnPath(from) {
  if (typeof from !== 'string') return null
  const pathname = from.split(/[?#]/)[0]
  if (!/^\/admin(?:\/|$)/.test(pathname)) return null
  if (pathname.includes('..') || pathname.includes('//') || pathname.includes('\\')) return null
  if (pathname === ADMIN_LOGIN_PATH || pathname === ADMIN_PASSWORD_PATH) return null
  return from
}

/**
 * 관리자 API 가 401 UNAUTHORIZED·403 ADMIN_PASSWORD_CHANGE_REQUIRED 를 돌려주면 화면을 옮긴다.
 * 이 화면이 떠 있는 동안 client.js 에 등록해 두고, 직접 부를 수 있는 옮기는 함수(redirect)도 돌려준다
 * (가짜 데이터의 응답은 client.js 를 거치지 않으므로 GET /api/admin/me 를 부른 화면이 직접 부른다).
 * fallbackFrom: 지금 주소 대신 넘길 「가려던 주소」(비밀번호 바꾸기 화면이 자기가 받은 것을 이어 넘길 때)
 */
export function useAdminAuthRedirect(fallbackFrom = null) {
  const navigate = useNavigate()
  const location = useLocation()
  const fromRef = useRef(null)
  // navigate 는 주소가 바뀔 때마다 새 함수다(react-router). 그대로 쓰면 redirect 도 바뀌어 관리자 틀이
  // 메뉴를 옮길 때마다 내 정보를 다시 부르므로, 가장 최근 것을 ref 에 두고 redirect 는 한 번만 만든다
  const navigateRef = useRef(navigate)

  // 가려던 주소는 지금 화면 주소. 비밀번호 바꾸기 화면에서는 그 화면이 받은 주소
  useEffect(() => {
    navigateRef.current = navigate
    fromRef.current = fallbackFrom ?? `${location.pathname}${location.search}${location.hash}`
  }, [navigate, fallbackFrom, location.pathname, location.search, location.hash])

  const redirect = useCallback((error) => {
    const from = safeReturnPath(fromRef.current)
    const path = error.code === ADMIN_PASSWORD_CHANGE_REQUIRED ? ADMIN_PASSWORD_PATH : ADMIN_LOGIN_PATH
    navigateRef.current(path, { replace: true, state: from ? { from } : null })
  }, [])

  useEffect(() => onAdminAuthError(redirect), [redirect])

  return redirect
}
