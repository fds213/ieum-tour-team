import { useEffect, useId, useRef } from 'react'
import { CrossIcon } from './Icons.jsx'
import styles from './CustomerDialog.module.css'

// 고객 화면의 네이티브 모달. Esc와 초점 범위는 브라우저가 관리한다.
function CustomerDialog({ title, onDismiss, children }) {
  const ref = useRef(null)
  const titleId = useId()
  useEffect(() => {
    const dialog = ref.current
    if (!dialog.open) dialog.showModal()
    dialog.querySelector('[data-initial-focus]')?.focus()
  }, [])

  return (
    <dialog ref={ref} aria-labelledby={titleId} className={styles.dialog} onClose={onDismiss}>
      <header className={styles.header}>
        <h2 id={titleId}>{title}</h2>
        <button type="button" aria-label="닫기" onClick={() => ref.current.close()}><CrossIcon /></button>
      </header>
      <div className={styles.body}>{children}</div>
    </dialog>
  )
}

export { CustomerDialog }
