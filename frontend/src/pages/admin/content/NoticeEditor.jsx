// A-40 관리자 공지 등록·수정 서랍
import { lazy, Suspense, useEffect, useRef, useState } from 'react'
import { createAdminNotice, getAdminNotice, updateAdminNotice } from '../../../api/content.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import { useMountedRef } from '../../../utils/mounted.js'
import styles from './AdminNotices.module.css'

const RichTextEditor = lazy(() => import('../../../components/RichTextEditor.jsx')
  .then((module) => ({ default: module.RichTextEditor })))
const EMPTY_NOTICE = { title: '', contentHtml: '', pinned: false, visible: false }

/** 기존 공지를 읽거나 숨김 상태의 새 공지 양식을 연다. */
function NoticeEditor({ id, onDismiss, onSaved }) {
  const dialogRef = useRef(null)
  const mounted = useMountedRef()
  const [draft, setDraft] = useState(id === null ? EMPTY_NOTICE : null)
  const [published, setPublished] = useState(false)
  const [loadError, setLoadError] = useState(null)
  const [retry, setRetry] = useState(0)
  const [saving, setSaving] = useState(false)
  const [message, setMessage] = useState('')
  const [errors, setErrors] = useState({})

  useEffect(() => {
    const dialog = dialogRef.current
    dialog.showModal()
    return () => dialog.close()
  }, [])

  useEffect(() => {
    if (id === null) return
    let ignore = false
    getAdminNotice(id)
      .then(({ title, contentHtml, pinned, visible }) => {
        if (ignore) return
        setDraft({ title, contentHtml, pinned, visible })
        setPublished(visible)
      })
      .catch((error) => {
        if (!ignore) setLoadError(error)
      })
    return () => { ignore = true }
  }, [id, retry])

  /** 입력한 값과 바뀐 칸의 오류를 갱신한다. */
  function change(field, value) {
    setDraft((current) => ({ ...current, [field]: value }))
    setErrors((current) => ({ ...current, [field]: undefined }))
  }

  /** 제목을 검사하고 현재 양식 전체를 등록·수정 API로 보낸다. */
  async function save(event) {
    event.preventDefault()
    if (saving || !draft) return
    setMessage('')
    const title = draft.title.trim()
    const invalid = {}
    if (title === '' || [...title].length > 200) invalid.title = '제목을 1~200자로 입력해 주세요.'
    if (!draft.contentHtml) invalid.contentHtml = '공지 본문을 입력해 주세요.'
    setErrors(invalid)
    if (Object.keys(invalid).length > 0) {
      document.getElementById(invalid.title ? 'notice-title' : 'notice-content')?.focus()
      return
    }

    setSaving(true)
    try {
      const request = { ...draft, title }
      if (id === null) await createAdminNotice(request)
      else await updateAdminNotice(id, request)
      if (mounted.current) onSaved()
    } catch (error) {
      if (!mounted.current) return
      setErrors(Object.fromEntries((error.fieldErrors ?? []).map(({ field, reason }) => [field, reason])))
      setMessage(error.message)
      setSaving(false)
    }
  }

  return (
    <dialog
      ref={dialogRef}
      className={styles.drawer}
      aria-labelledby="notice-editor-title"
      onCancel={(event) => {
        event.preventDefault()
        if (!saving) onDismiss()
      }}
      onClose={() => {
        const dialog = dialogRef.current
        if (!dialog || dialog.open) return
        if (saving) dialog.showModal()
        else onDismiss()
      }}
    >
      <header className={styles.drawerHeader}>
        <h2 id="notice-editor-title">{id === null ? '공지 등록' : '공지 수정'}</h2>
        <div className={styles.actions}>
          {published && <a href={`/notices/${id}`} target="_blank" rel="noopener noreferrer">사이트에서 보기</a>}
          <button className={styles.secondary} type="button" onClick={onDismiss} disabled={saving}>닫기</button>
        </div>
      </header>

      {loadError ? (
        <ErrorMessage error={loadError} onRetry={() => {
          setLoadError(null)
          setRetry((value) => value + 1)
        }} />
      ) : !draft ? <Loading /> : (
        <Suspense fallback={<Loading text="편집기를 불러오는 중입니다…" />}>
          <form className={styles.form} onSubmit={save} noValidate aria-busy={saving}>
            <Field id="notice-title" label="제목" required error={errors.title}>
              <TextInput id="notice-title" value={draft.title} error={errors.title} required disabled={saving}
                onChange={(event) => change('title', event.target.value)} />
            </Field>
            <Field id="notice-content" label="본문" required error={errors.contentHtml}>
              <RichTextEditor id="notice-content" value={draft.contentHtml} error={errors.contentHtml}
                onChange={(html) => change('contentHtml', html)} disabled={saving} />
            </Field>
            <div className={styles.options}>
              <Field id="notice-pinned" label="상단고정" error={errors.pinned}>
                <input id="notice-pinned" type="checkbox" checked={draft.pinned} disabled={saving}
                  aria-describedby={errors.pinned ? 'notice-pinned-error' : undefined}
                  onChange={(event) => change('pinned', event.target.checked)} />
              </Field>
              <Field id="notice-visible" label="고객에게 공개" error={errors.visible}>
                <input id="notice-visible" type="checkbox" checked={draft.visible} disabled={saving}
                  aria-describedby={errors.visible ? 'notice-visible-error' : undefined}
                  onChange={(event) => change('visible', event.target.checked)} />
              </Field>
            </div>
            {message && <Notice>{message}</Notice>}
            <footer className={styles.footer}>
              <button className={styles.primary} type="submit" disabled={saving}>{saving ? '저장 중…' : '저장'}</button>
            </footer>
          </form>
        </Suspense>
      )}
    </dialog>
  )
}

export { NoticeEditor }
