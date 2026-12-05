// A-47 관리자 계정 관리의 대화상자 틀(계정 추가·한 번 묻기·임시 비밀번호). 브라우저의 <dialog> 를 모달로 연다
import { useEffect, useId, useRef } from 'react'
import styles from './AdminUserList.module.css'

/*
 * 그리면 바로 모달로 열리고, 지우면 닫힌다 — 열지 말지는 부르는 화면이 이 부품을 그릴지로 정한다.
 * 모달이 열린 동안 뒤 화면은 누를 수 없고, 키보드 이동도 대화상자 안에서만 돈다(브라우저가 한다).
 * Esc 를 누르면 onClose 를 부른다. closable 이 거짓이면(보내는 중·임시 비밀번호) Esc 로 닫지 않는다.
 * 다만 브라우저는 Esc 를 거듭 누르면 막아도 닫는다(Chrome) — 그렇게 닫히면 closable 일 때는 onClose 를 불러 화면과 맞추고,
 * 아닐 때는 다시 연다.
 */
function AdminDialog({ title, onClose, closable = true, children }) {
  const ref = useRef(null)
  const titleId = useId()
  const removing = useRef(false) // 부르는 화면이 이 부품을 지워서 닫는 중이다 — 그때는 onClose 를 부르지 않는다

  // 그리자마자 모달로 연다. 지우면 닫는다
  useEffect(() => {
    const dialog = ref.current
    removing.current = false
    if (!dialog.open) dialog.showModal()
    return () => {
      removing.current = true
      if (dialog.open) dialog.close()
    }
  }, [])

  /** Esc: 브라우저가 스스로 닫지 않게 막고, 닫아도 될 때만 부르는 화면에 알린다 */
  function onCancel(event) {
    event.preventDefault()
    if (closable) onClose()
  }

  /**
   * 브라우저가 대화상자를 닫았다(위 Esc 를 거듭 누른 때) — 부르는 화면도 닫힌 것으로 맞추거나 다시 연다.
   * close 알림은 닫은 뒤 늦게 온다. 그 사이 다시 열렸으면(개발 모드의 StrictMode 는 효과를 지웠다 다시 돌린다) 무시한다
   */
  function onBrowserClose() {
    const dialog = ref.current
    if (removing.current || !dialog || dialog.open) return
    if (closable) onClose()
    else dialog.showModal() // 닫으면 안 되는 때(보내는 중·임시 비밀번호)는 다시 연다
  }

  return (
    <dialog ref={ref} className={styles.dialog} aria-labelledby={titleId} onCancel={onCancel} onClose={onBrowserClose}>
      <h2 id={titleId} className={styles.dialogTitle}>
        {title}
      </h2>
      {children}
    </dialog>
  )
}

export { AdminDialog }
