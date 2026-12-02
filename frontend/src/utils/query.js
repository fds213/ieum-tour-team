/*
 * 화면 주소 뒤 값(?categoryId=12&page=2)을 읽고 만드는 함수.
 * 목록의 조건·쪽 번호는 화면 주소 뒤 값에 둔다 — 링크로 공유할 수 있고, 뒤로 가기·새로고침해도 그대로다.
 * 주소는 사용자가 바꿀 수 있으니 읽을 때 모양을 확인한다.
 */

/** 서버(Java int)가 받을 수 있는 가장 큰 수 */
const MAX_INT = 2_147_483_647

/** 0 이상의 정수면 숫자, 아니면 undefined. searchParams 는 react-router 의 useSearchParams() 값 */
export function intParam(searchParams, name) {
  const value = searchParams.get(name)
  if (value === null || !/^\d{1,10}$/.test(value)) return undefined
  const number = Number(value)
  return number <= MAX_INT ? number : undefined
}

/**
 * 자료 번호(상품·출발건 id)면 숫자, 아니면 undefined. 서버의 번호는 long 이라 int 상한을 두지 않고,
 * 자바스크립트 숫자가 정확히 담을 수 있는 15자리까지만 받는다(그보다 크면 다른 번호로 바뀐다).
 */
export function idParam(value) {
  return typeof value === 'string' && /^\d{1,15}$/.test(value) ? Number(value) : undefined
}

/**
 * 지금 주소 뒤 값에 바꿀 값을 더한 주소를 만든다. 값을 undefined·null·''로 주면 그 이름을 뺀다. 배열이면 같은 이름을 여러 번.
 * linkWith('/products', searchParams, { month: '2027-01', page: undefined }) → "/products?categoryId=12&month=2027-01"
 */
export function linkWith(pathname, searchParams, changes = {}) {
  const next = new URLSearchParams(searchParams)
  for (const [name, value] of Object.entries(changes)) {
    next.delete(name)
    if (Array.isArray(value)) {
      value.forEach((item) => next.append(name, String(item)))
    } else if (value !== undefined && value !== null && value !== '') {
      next.set(name, String(value))
    }
  }
  const text = next.toString()
  return text ? `${pathname}?${text}` : pathname
}
