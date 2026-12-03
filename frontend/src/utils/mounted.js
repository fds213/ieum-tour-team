import { useEffect, useRef } from 'react'

/**
 * 이 화면이 아직 떠 있는지(돌려준 값의 .current). 제출하고 응답을 기다리는 사이 다른 화면으로 옮겼으면 false.
 * 신청·조회·취소처럼 단추를 눌러 보내는 요청에서, 늦게 온 응답으로 화면을 옮기거나 바꾸지 않게 확인한다.
 * (화면을 열 때 불러오는 요청은 useEffect 안의 ignore 깃발로 같은 일을 한다 — pages/product/ProductList.jsx)
 */
export function useMountedRef() {
  const mounted = useRef(false)
  useEffect(() => {
    mounted.current = true
    return () => {
      mounted.current = false
    }
  }, [])
  return mounted
}
