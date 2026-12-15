// 상품 등록·수정 화면(A-11~A-14) 공통 저장 완료 알림. 저장 성공 때 한 번 띄우고 TOAST_MS 뒤에 스스로 닫는다.
import { useEffect } from 'react'
import { TOAST_MS } from './saveToast.js'
import styles from './AdminProductForm.module.css'

/** 위쪽에 뜨는 초록 알림. dispatch 는 saveToast.js 의 toastReducer 용이다. */
function SaveToast({ message, dispatch }) {
  useEffect(() => {
    if (!message) return undefined
    const timer = setTimeout(() => dispatch({ type: 'close' }), TOAST_MS)
    return () => clearTimeout(timer)
  }, [message, dispatch])

  if (!message) return null
  return <div role="status" className={styles.toast}>{message}</div>
}

export { SaveToast }
