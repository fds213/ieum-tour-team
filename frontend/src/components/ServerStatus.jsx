import { useEffect, useState } from 'react'
import { getPing } from '../api/common.js'
import styles from './ServerStatus.module.css'

/**
 * 개발할 때만 보이는 「서버 연결」 줄 — 화면이 서버(backend)를 부를 수 있는지 본다(GET /api/ping).
 * 메인(C-01) 맨 아래에 둔다. 배포한 화면에는 그리지 않는다(부르는 쪽이 import.meta.env.DEV 로 거른다).
 */
function ServerStatus() {
  const [status, setStatus] = useState(null)

  useEffect(() => {
    let ignore = false
    getPing()
      .then((data) => {
        if (!ignore) setStatus({ ok: true, message: data.message })
      })
      .catch((e) => {
        if (!ignore) setStatus({ ok: false, message: e.message })
      })
    return () => {
      ignore = true
    }
  }, [])

  if (!status) return null
  return status.ok ? (
    <p className={styles.ok}>서버 연결: 정상 ({status.message})</p>
  ) : (
    <p className={styles.fail}>서버 연결: 실패 — {status.message}</p>
  )
}

export { ServerStatus }
