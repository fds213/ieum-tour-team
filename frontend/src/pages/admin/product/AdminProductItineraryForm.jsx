// A-14 관리자 상품 수정 — 일정
import { useEffect, useRef, useState } from 'react'
import { getAdminItineraries, saveAdminItineraries } from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { RichTextEditor } from '../../../components/RichTextEditor.jsx'
import styles from './AdminProductForm.module.css'
import listStyles from './AdminProductList.module.css'

// 숙소·식사 칸 — 칸 이름(명세 AdminItinerarySaveRequest)·이름표·글자 수 상한. 순서는 UI설계서 A-14 그림과 같다
const STAY_FIELDS = [
  { name: 'hotel', label: '숙소', maxLength: 200 },
  { name: 'mealBreakfast', label: '아침', maxLength: 100 },
  { name: 'mealLunch', label: '점심', maxLength: 100 },
  { name: 'mealDinner', label: '저녁', maxLength: 100 },
]
const TITLE_MAX = 200
const EMPTY_DAY = { title: '', contentHtml: '', hotel: '', mealBreakfast: '', mealLunch: '', mealDinner: '' }
// 일차 카드마다 붙이는 화면 안 번호 — 순서를 바꿔도 같은 카드(편집기)가 따라 움직이게 key 로 쓴다
let lastKey = 0

/** 서버 일차(또는 새 빈 일차)에 화면 번호를 붙이고, 빈 칸(null)은 입력 칸이 다루기 쉽게 ''로 바꾼다. */
function toDay(entry, key = ++lastKey) {
  return { key, ...Object.fromEntries(Object.keys(EMPTY_DAY).map((field) => [field, entry[field] ?? ''])) }
}

/** 일정을 읽어 일차 카드로 고치고, 순서 바꾸기·추가·삭제까지 「저장」 한 번에 통째로 저장한다. */
function AdminProductItineraryForm({ productId, onBack, locked, onStatusConflict }) {
  const [days, setDays] = useState(null)
  const [loadError, setLoadError] = useState(null)
  const [retry, setRetry] = useState(0)
  const [fieldErrors, setFieldErrors] = useState({})
  const [message, setMessage] = useState('')
  const [saved, setSaved] = useState(false)
  const [saving, setSaving] = useState(false)
  // 카드를 옮기거나 더하거나 지운 뒤 초점을 둘 요소 id
  const focusAfter = useRef(null)

  useEffect(() => {
    let stopped = false
    getAdminItineraries(productId)
      .then((list) => {
        if (!stopped) setDays(list.map((entry) => toDay(entry)))
      })
      .catch((error) => {
        if (!stopped) setLoadError(error)
      })
    return () => {
      stopped = true
    }
  }, [productId, retry])

  useEffect(() => {
    if (focusAfter.current) {
      document.getElementById(focusAfter.current)?.focus()
      focusAfter.current = null
    }
  }, [days])

  /** 한 일차의 한 칸을 바꾼다. */
  function changeField(key, field, value) {
    setSaved(false)
    setDays((current) => current.map((entry) => (entry.key === key ? { ...entry, [field]: value } : entry)))
  }

  /**
   * 일차를 옮기거나 더하거나 지운다. 칸 오류는 일차 번호(days[1].title)로 오므로, 번호가 바뀌면 옛 오류를 지운다.
   * focusId 는 바꾼 뒤 초점을 둘 요소다 — 카드가 옮겨지면 누른 단추가 초점을 잃는다.
   */
  function reshape(nextDays, focusId) {
    setSaved(false)
    setFieldErrors({})
    focusAfter.current = focusId
    setDays(nextDays)
  }

  /** index 번째 일차를 한 칸 위(-1)나 아래(+1)로 옮긴다. 끝에 닿으면 초점은 반대쪽 단추로 간다. */
  function move(index, step) {
    const next = [...days]
    const [moved] = next.splice(index, 1)
    next.splice(index + step, 0, moved)
    const atEdge = index + step === 0 || index + step === next.length - 1
    const direction = (step < 0) === atEdge ? 'down' : 'up'
    reshape(next, `itinerary-${moved.key}-${next.length > 1 ? direction : 'title'}`)
  }

  /** index 번째 일차를 뺀다(저장할 때 반영된다). 초점은 다음 일차, 없으면 앞 일차, 그마저 없으면 「일차 추가」. */
  function remove(index) {
    const next = days.filter((_, at) => at !== index)
    const neighbor = next[index] ?? next[index - 1]
    reshape(next, neighbor ? `itinerary-${neighbor.key}-title` : 'itinerary-add')
  }

  /** 맨 뒤에 빈 일차 하나를 더하고 그 제목 칸으로 간다. */
  function add() {
    const added = toDay(EMPTY_DAY)
    reshape([...days, added], `itinerary-${added.key}-title`)
  }

  /** 지금 보이는 순서대로 모든 일차를 보낸다 — 빈 칸은 명세대로 null(제목은 서버가 비었는지 본다). */
  async function handleSave(event) {
    event.preventDefault()
    if (saving || locked) return
    const request = {
      days: days.map(({ title, contentHtml, ...stay }) => ({
        title,
        contentHtml: contentHtml || null,
        ...Object.fromEntries(STAY_FIELDS.map(({ name }) => [name, stay[name] || null])),
      })),
    }
    setFieldErrors({})
    setMessage('')
    setSaved(false)
    setSaving(true)
    try {
      const response = await saveAdminItineraries(productId, request)
      // 서버가 보낸 순서 그대로 돌려주므로 화면 번호를 이어 붙인다 — 편집기를 새로 만들지 않고 거른 HTML 만 다시 그린다
      setDays(response.map((entry, index) => toDay(entry, response.length === days.length ? days[index].key : undefined)))
      setSaved(true)
    } catch (error) {
      if (error.code === 'PRODUCT_INVALID_STATUS') {
        await onStatusConflict()
        return
      }
      setFieldErrors(Object.fromEntries((error.fieldErrors ?? []).map(({ field, reason }) => [field, reason])))
      setMessage(error.message)
    } finally {
      setSaving(false)
    }
  }

  if (loadError) {
    return (
      <ErrorMessage error={loadError} onRetry={() => {
        setLoadError(null)
        setRetry((value) => value + 1)
      }} />
    )
  }
  if (!days) return <Loading />

  return (
    <form className={styles.form} onSubmit={handleSave}>
      {saved && <Notice tone="info">일정을 저장했습니다.</Notice>}
      {message && <Notice>{message}</Notice>}
      <p className={styles.tabHint}>순서 바꾸기·추가·삭제는 「저장」을 눌러야 반영됩니다.</p>

      {days.length === 0 && <p className={styles.empty}>아직 일정이 없습니다. 「+ 일차 추가」로 1일차부터 넣어 주세요.</p>}
      <ol className={styles.days}>
        {days.map((entry, index) => {
          const dayNo = index + 1
          const id = (field) => `itinerary-${entry.key}-${field}`
          const error = (field) => fieldErrors[`days[${index}].${field}`]
          return (
            <li key={entry.key} className={`${styles.card} ${styles.day}`}>
              <div className={styles.dayHeader}>
                <h2>{dayNo}일차</h2>
                <Field id={id('title')} label="제목" required error={error('title')} className={styles.dayTitle}>
                  <TextInput id={id('title')} value={entry.title} required maxLength={TITLE_MAX} disabled={locked || saving}
                    error={error('title')} onChange={(event) => changeField(entry.key, 'title', event.target.value)} />
                </Field>
                <div className={styles.dayActions}>
                  <button type="button" id={id('up')} className={listStyles.secondary} aria-label={`${dayNo}일차를 위로`}
                    disabled={locked || saving || index === 0} onClick={() => move(index, -1)}>↑</button>
                  <button type="button" id={id('down')} className={listStyles.secondary} aria-label={`${dayNo}일차를 아래로`}
                    disabled={locked || saving || index === days.length - 1} onClick={() => move(index, 1)}>↓</button>
                  <button type="button" className={styles.danger} aria-label={`${dayNo}일차 삭제`}
                    disabled={locked || saving} onClick={() => remove(index)}>삭제</button>
                </div>
              </div>
              <Field id={id('content')} label="내용" error={error('contentHtml')}>
                <RichTextEditor id={id('content')} value={entry.contentHtml} error={error('contentHtml')} disabled={locked || saving}
                  onChange={(html) => changeField(entry.key, 'contentHtml', html)} />
              </Field>
              <div className={styles.stay}>
                {STAY_FIELDS.map(({ name, label, maxLength }) => (
                  <Field key={name} id={id(name)} label={label} error={error(name)}>
                    <TextInput id={id(name)} value={entry[name]} maxLength={maxLength} disabled={locked || saving} error={error(name)}
                      onChange={(event) => changeField(entry.key, name, event.target.value)} />
                  </Field>
                ))}
              </div>
            </li>
          )
        })}
      </ol>
      <div>
        <button type="button" id="itinerary-add" className={listStyles.secondary} disabled={locked || saving} onClick={add}>
          + 일차 추가
        </button>
      </div>

      <div className={styles.footer}>
        <button type="button" className={listStyles.secondary} onClick={onBack} disabled={saving}>목록으로</button>
        <button type="submit" className={listStyles.primary} disabled={locked || saving}>{saving ? '저장 중…' : '저장'}</button>
      </div>
    </form>
  )
}

export { AdminProductItineraryForm }
