// A-24 행사취소 일괄처리 — A-23 출발건 상세 위에 뜨는 창. 명세: docs/api/product.md 「A-24 출발건 행사취소」
import { useState } from 'react'
import { cancelAdminDeparture } from '../../../api/product.js'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { formatDate } from '../../../utils/format.js'
import { DEPARTURE_CANCEL_REASON_LABEL } from '../../../utils/labels.js'
import { AdminDialog } from '../member/AdminDialog.jsx'
import styles from './AdminDepartureDetail.module.css'
import listStyles from './AdminProductList.module.css'

/*
 * 출발일을 그대로 입력해야 처리 단추가 눌린다. 끝나면(성공·충돌) 부르는 화면이 창을 닫고 상세를 다시 읽는다.
 * 확인 날짜 칸 오류(400)면 창을 둔 채 상세를 다시 읽고 날짜를 다시 받는다. 없는 출발건(404)은 목록으로 돌아간다.
 * 보내는 중에는 닫기·Esc로 닫지 않는다 — 닫았다 다시 열면 처리 중 상태가 사라져 같은 출발건에 두 번 보낼 수 있다(#458 리뷰).
 */

// 행사취소 창 — 사유·영향 안내·출발일 확인 입력
function DepartureCancelDialog({ departure: d, summary, onClose, onDone, onConflict, onReload, onNotFound }) {
  const [reasonType, setReasonType] = useState('MIN_PAX_NOT_MET')
  const [date, setDate] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('') // 확인 날짜 밖의 오류
  const [dateError, setDateError] = useState('')

  // 화면에서 본 상태·사유·입력한 출발일을 한 번 보낸다
  async function submit(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    setDateError('')
    try {
      const result = await cancelAdminDeparture(d.id, { fromStatus: d.status, reasonType, confirmationDate: date })
      onDone(result)
    } catch (e) {
      if (e.status === 404) onNotFound()
      else if (e.status === 409) onConflict(e.message)
      else if (e.fieldErrors?.some((f) => f.field === 'confirmationDate')) {
        setDate('')
        setDateError('출발일이 맞지 않습니다. 다시 불러온 출발일을 입력해 주세요.')
        onReload()
      } else setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <AdminDialog title={`행사취소 — ${formatDate(d.departureDate)} 출발`} onClose={onClose} closable={!busy}>
      <form className={styles.cancelForm} onSubmit={submit}>
        <fieldset className={styles.reasons}>
          <legend>사유 (필수)</legend>
          {Object.entries(DEPARTURE_CANCEL_REASON_LABEL).map(([code, label]) => (
            <label key={code}>
              <input type="radio" name="reasonType" value={code} checked={reasonType === code} onChange={() => setReasonType(code)} />
              {label}
            </label>
          ))}
        </fieldset>
        <p>취소 알림톡은 모의 발송으로 기록합니다. 고객에게는 담당자가 전화로 알려 주세요.</p>
        <p className={styles.impact}>
          이 출발건의 예약 {summary.reservationCount}건({summary.travelerCount}명)을 모두 취소완료로 바꾸고, 받은 돈(추가요금 포함)이
          있는 예약은 전액을 환불 대기로 기록합니다(관리자 메뉴의 「취소·환불」에서 처리). 출발 당일도 처리할 수 있지만, 여행완료 예약이 하나라도
          있으면 처리하지 않습니다. 처리한 행사취소는 되돌릴 수 없습니다.
        </p>
        <Field id="cancel-date" label={`확인을 위해 출발일 ${d.departureDate} 을 입력하세요`} required error={dateError}>
          <TextInput
            id="cancel-date"
            value={date}
            onChange={(e) => setDate(e.target.value.trim())}
            placeholder="YYYY-MM-DD"
            autoComplete="off"
            error={dateError}
          />
        </Field>
        {error && <Notice>{error}</Notice>}
        <div className={styles.dialogButtons}>
          <button type="button" className={listStyles.secondary} onClick={onClose} disabled={busy}>
            닫기
          </button>
          <button type="submit" className={styles.danger} disabled={busy || date !== d.departureDate}>
            {busy ? '처리 중…' : '행사취소 처리'}
          </button>
        </div>
      </form>
    </AdminDialog>
  )
}

export { DepartureCancelDialog }
