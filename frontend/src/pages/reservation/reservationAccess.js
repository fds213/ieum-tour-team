import { useEffect, useState } from 'react'
import { getReservation, RESERVATION_ACCESS_DENIED } from '../../api/reservation.js'
import { isReservationNo, normalizeReservationNo } from '../../utils/validation.js'

/*
 * 비회원 예약의 조회 확인(accessToken)을 브라우저에 두고 꺼내는 곳. 규칙: docs/api/reservation.md 1.2
 * 예약 신청(C-10)·예약 조회(C-12)가 받은 토큰을 두고, 신청 완료(C-11)·예약 상세(C-13)·취소 요청(C-14)이 꺼내 쓴다.
 *
 * [가정] 브라우저 탭의 sessionStorage 에 예약번호마다 둔다. 둘 곳은 docs/architecture.md 에 [미확정]으로 남아 있다.
 * - 변수(메모리)에만 두면 새로고침할 때 사라져, 신청 완료 화면을 새로고침하면 다시 조회해야 한다.
 * - localStorage 는 탭을 닫아도 남는다. sessionStorage 는 탭을 닫으면 사라진다 — 같은 PC 를 쓰는 다음 사람이 보지 못하게.
 * - 주소(?token=)에는 두지 않는다 — 방문 기록·공유한 링크에 남는다.
 * - sessionStorage 는 이 화면의 자바스크립트가 읽을 수 있다. 원래 설계(Next.js 화면 서버)는 자바스크립트가 못 읽는
 *   httpOnly 쿠키에 두었지만 이 화면(React 만)에는 화면 서버가 없다. 서버가 쿠키로 주게 바꿀지는 예약 서버를 만들 때 정한다 [미확정].
 * 토큰은 30분 뒤 만료되고 그 예약 하나에만 쓸 수 있다. 만료됐는지는 서버가 403 으로 알린다 — 그러면 예약 조회 화면으로 보낸다.
 * 토큰·예약자 이름·전화번호는 console 에 찍지 않는다.
 */

const STORAGE_KEY = 'ieum-reservation-access'
/** 만료된 지 이만큼 지난 토큰은 저장할 때 치운다(만료 직후에는 "확인이 끝났습니다" 안내를 보이려고 조금 남겨 둔다) */
const KEEP_AFTER_EXPIRY_MS = 24 * 60 * 60 * 1000

/**
 * 탭 저장소(sessionStorage)를 쓸 수 없는 브라우저(사생활 보호 모드 등)에서 쓰는 사본.
 * 같은 탭에서 다음 화면(완료·상세·취소)으로는 이어지고, 새로고침하면 사라진다.
 */
let memoryCopy = {}
let storageWriteFailed = false

/** 저장한 조회 확인 전체: { [예약번호]: { accessToken, accessExpiresAt } }. 탭 저장소를 읽을 수 없으면 위 사본 */
function readAll() {
  try {
    const saved = storageWriteFailed ? null : JSON.parse(sessionStorage.getItem(STORAGE_KEY))
    if (saved && typeof saved === 'object' && !Array.isArray(saved)) {
      return Object.fromEntries(Object.entries(saved).filter(([, entry]) =>
        entry && typeof entry === 'object' && !Array.isArray(entry)
          && typeof entry.accessToken === 'string' && entry.accessToken.length > 0,
      ))
    }
  } catch {
    // 읽을 수 없다 — 아래 사본을 쓴다
  }
  return { ...memoryCopy }
}

/** 신청·조회 응답(ReservationAccess: reservationNo, accessToken, accessExpiresAt)을 둔다 */
export function saveAccess(access) {
  const { reservationNo, accessToken, accessExpiresAt } = access ?? {}
  if (typeof reservationNo !== 'string' || typeof accessToken !== 'string' || !accessToken) return
  const all = readAll()
  const now = Date.now()
  for (const [no, entry] of Object.entries(all)) {
    const expiresAt = entry?.accessExpiresAt
    if (typeof expiresAt === 'string' && Date.parse(expiresAt) + KEEP_AFTER_EXPIRY_MS < now) delete all[no]
  }
  memoryCopy = { ...all, [reservationNo]: { accessToken, accessExpiresAt } }
  try {
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(memoryCopy))
    storageWriteFailed = false
  } catch {
    // 저장할 수 없는 브라우저(사생활 보호 모드 등) — 같은 탭 안에서는 memoryCopy 로 이어진다
    storageWriteFailed = true
  }
}

/** 이 예약번호의 조회 확인 토큰. 없으면 undefined */
export function readAccess(reservationNo) {
  const token = readAll()[reservationNo]?.accessToken
  return typeof token === 'string' ? token : undefined
}

/** 예약 조회 화면(C-12) 주소. 예약번호를 채워 두고, 조회 확인이 끝나서 왔으면 그렇게 알린다(expired) */
export function lookupHref(reservationNo, expired = false) {
  const search = new URLSearchParams()
  if (reservationNo) search.set('reservationNo', reservationNo)
  if (expired) search.set('expired', '1')
  const text = search.toString()
  return text ? `/reservations/lookup?${text}` : '/reservations/lookup'
}

// 서버가 조회 확인을 거절했을 때만 만료 안내가 있는 조회 주소를 돌려준다
export function deniedLookupHref(reservationNo, error) {
  return error?.code === RESERVATION_ACCESS_DENIED ? lookupHref(reservationNo, true) : undefined
}

/**
 * 주소의 예약번호로 예약 상세를 불러온다(C-11·C-13·C-14). 돌려주는 값의 status:
 * - 'notFound': 예약번호 모양이 아니다 → 없는 화면
 * - 'noAccess': 이 탭에 조회 확인이 없다 → 예약 조회로 보낸다
 * - 'expired': 서버가 조회 확인을 거절했다(403, 만료) → expiredHref로 보내 "확인이 끝났습니다"를 보인다
 * - 'loading' · 'error'(그 밖의 실패 — retry 로 다시 부른다) · 'ready'(reservation 에 응답)
 */
export function useReservation(rawReservationNo) {
  const reservationNo = normalizeReservationNo(rawReservationNo ?? '')
  const valid = isReservationNo(reservationNo)
  const token = valid ? readAccess(reservationNo) : undefined
  const [retry, setRetry] = useState(0)
  // 응답 또는 오류를, 그것을 부른 조건(key)과 함께 둔다 — 조건이 바뀐 뒤에 온 옛 응답을 쓰지 않게
  const [loaded, setLoaded] = useState({ key: null, reservation: null, error: null })
  const requestKey = `${reservationNo}|${token ?? ''}|${retry}`

  useEffect(() => {
    if (!token) return undefined
    let ignore = false
    getReservation(reservationNo, token)
      .then((reservation) => {
        if (!ignore) setLoaded({ key: requestKey, reservation, error: null })
      })
      .catch((error) => {
        if (!ignore) setLoaded({ key: requestKey, reservation: null, error })
      })
    return () => {
      ignore = true
    }
  }, [requestKey, reservationNo, token])

  const result = { reservationNo, reservation: null, error: null, retry: () => setRetry((n) => n + 1) }
  if (!valid) return { ...result, status: 'notFound' }
  if (!token) return { ...result, status: 'noAccess' }
  if (loaded.key !== requestKey) return { ...result, status: 'loading' }
  const expiredHref = deniedLookupHref(reservationNo, loaded.error)
  if (expiredHref) return { ...result, status: 'expired', expiredHref }
  if (loaded.error) return { ...result, status: 'error', error: loaded.error }
  return { ...result, status: 'ready', reservation: loaded.reservation }
}
