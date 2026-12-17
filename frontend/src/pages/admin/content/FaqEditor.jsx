// A-41 관리자 FAQ 등록·수정 서랍
import { useEffect, useImperativeHandle, useRef, useState } from 'react'
import { createAdminFaq, deleteAdminFaq, getAdminFaqs, updateAdminFaq } from '../../../api/content.js'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { RichTextEditor } from '../../../components/RichTextEditor.jsx'
import { useMountedRef } from '../../../utils/mounted.js'
import styles from './AdminFaqs.module.css'

const FIELD_IDS = {
  category: 'faq-category',
  question: 'faq-question',
  answerHtml: 'faq-answer',
  visible: 'faq-visible',
}

/** 작성 양식은 저장 요청에 필요한 네 칸만 편집한다. */
function editableFields({ category, question, answerHtml, visible }) {
  return { category, question, answerHtml, visible }
}

/** 정리한 분류와 질문의 글자 수를 검사하고, 답에 글자가 있는지 확인한다. */
function validate({ category, question, answerHtml }) {
  const errors = {}
  if (!category || [...category].length > 50) errors.category = '분류를 1~50자로 입력해 주세요.'
  if (!question || [...question].length > 300) errors.question = '질문을 1~300자로 입력해 주세요.'
  const template = document.createElement('template')
  template.innerHTML = answerHtml
  if (!template.content.textContent.trim()) errors.answerHtml = '답을 입력해 주세요.'
  return errors
}

/** 목록의 질문을 바탕으로 열고, 수정할 때는 조회 시각을 함께 보낸다. */
export function FaqEditor({ ref, faq, categories, ordering, onDismiss, onRefresh, onSaved, onDeleted, onMissing }) {
  const [original, setOriginal] = useState(faq)
  const [draft, setDraft] = useState(() => editableFields(faq))
  const [errors, setErrors] = useState({})
  const [message, setMessage] = useState('')
  const [conflict, setConflict] = useState(false)
  const [confirmingDelete, setConfirmingDelete] = useState(false)
  const [working, setWorking] = useState(null)
  const [drawer, setDrawer] = useState(null)
  const busy = useRef(false)
  const pendingFocus = useRef(null)
  const deleteButton = useRef(null)
  const cancelButton = useRef(null)
  const mounted = useMountedRef()
  const isNew = original.id === undefined
  const mutationBlocked = Boolean(working) || ordering
  const dirty = Object.keys(FIELD_IDS).some((field) => original[field] !== draft[field])

  useEffect(() => {
    drawer?.querySelector(`#${FIELD_IDS.category}`)?.focus()
  }, [drawer])

  useEffect(() => {
    const field = pendingFocus.current
    if (!drawer || working || !field) return
    pendingFocus.current = null
    if (errors[field]) drawer.querySelector(`#${FIELD_IDS[field]}`)?.focus()
  }, [drawer, errors, working])

  useEffect(() => {
    if (confirmingDelete) cancelButton.current?.focus()
  }, [confirmingDelete])

  /** 목록의 다른 조작이나 닫기가 현재 입력을 버리기 전에 확인한다. */
  function confirmLeave() {
    return !busy.current && (!dirty || window.confirm('저장하지 않은 내용이 있습니다. 닫을까요?'))
  }

  useImperativeHandle(ref, () => ({ confirmLeave, isBusy: () => busy.current }))

  function dismiss() {
    if (confirmLeave()) onDismiss()
  }

  function change(field, value) {
    setDraft((current) => ({ ...current, [field]: value }))
    setErrors((current) => ({ ...current, [field]: undefined }))
  }

  /** 입력 칸이 활성화된 뒤 양식 순서상 첫 오류 칸에 초점을 둔다. */
  function showErrors(next) {
    pendingFocus.current = Object.keys(FIELD_IDS).find((field) => next[field])
    setErrors(next)
  }

  /** 폼의 입력과 기존 수정 시각을 서버에 보낸다. */
  async function save(event) {
    event.preventDefault()
    if (!drawer || busy.current || ordering || confirmingDelete) return
    setMessage('')
    const fields = { ...draft, category: draft.category.trim(), question: draft.question.trim() }
    const invalid = validate(fields)
    if (Object.keys(invalid).length > 0) {
      showErrors(invalid)
      return
    }

    setErrors({})
    busy.current = true
    setWorking('save')
    try {
      if (isNew) await createAdminFaq(fields)
      else await updateAdminFaq(original.id, { ...fields, updatedAt: original.updatedAt })
      if (mounted.current) onSaved()
    } catch (error) {
      if (!mounted.current) return
      if (error.code === 'FAQ_NOT_FOUND') {
        onMissing()
      } else if (error.code === 'FAQ_CHANGED') {
        setConflict(true)
      } else {
        const fields = error.fieldErrors ?? []
        const knownFields = fields.filter(({ field }) => Object.hasOwn(FIELD_IDS, field))
        showErrors(Object.fromEntries(knownFields.map(({ field, reason }) => [field, reason])))
        if (fields.length === 0 || knownFields.length !== fields.length) setMessage(error.message)
      }
    } finally {
      busy.current = false
      if (mounted.current) setWorking(null)
    }
  }

  function cancelDelete() {
    setConfirmingDelete(false)
    deleteButton.current?.focus()
  }

  /** 읽었던 판만 삭제하고, 충돌이면 최신 내용을 확인하게 한다. */
  async function remove() {
    if (isNew || !confirmingDelete || conflict || busy.current || ordering) return
    setMessage('')
    setErrors({})
    setConfirmingDelete(false)
    busy.current = true
    setWorking('delete')
    try {
      await deleteAdminFaq(original.id, original.updatedAt)
      if (mounted.current) onDeleted()
    } catch (error) {
      if (!mounted.current) return
      if (error.code === 'FAQ_NOT_FOUND') onMissing('이미 지워진 질문입니다.')
      else if (error.code === 'FAQ_CHANGED') setConflict(true)
      else setMessage(error.message)
    } finally {
      busy.current = false
      if (mounted.current) setWorking(null)
    }
  }

  /** 충돌했을 때 목록 API를 다시 읽어 같은 질문의 최신 값을 서랍에 넣는다. */
  async function reload() {
    if (busy.current || ordering || (dirty && !window.confirm('저장하지 않은 내용을 버리고 다시 불러올까요?'))) return
    setMessage('')
    busy.current = true
    setWorking('reload')
    try {
      const faqs = await getAdminFaqs()
      if (!mounted.current) return
      const current = faqs.find(({ id }) => id === original.id)
      if (!current) {
        onMissing()
        return
      }
      onRefresh(faqs)
      setOriginal(current)
      setDraft(editableFields(current))
      setConflict(false)
      setErrors({})
    } catch (error) {
      if (mounted.current) setMessage(error.message)
    } finally {
      busy.current = false
      if (mounted.current) setWorking(null)
    }
  }

  return (
    <section
      ref={setDrawer}
      role="dialog"
      aria-labelledby="faq-editor-title"
      className={styles.drawer}
      onKeyDown={(event) => {
        if (event.key === 'Escape' && !event.defaultPrevented && !event.nativeEvent.isComposing) {
          event.preventDefault()
          if (confirmingDelete) cancelDelete()
          else dismiss()
        }
      }}
    >
      <header className={styles.drawerHeader}>
        <h2 id="faq-editor-title">{isNew ? '질문 추가' : '질문 수정'}</h2>
        <button type="button" className={styles.secondary} onClick={dismiss} disabled={Boolean(working)}>닫기</button>
      </header>
      <form className={styles.form} onSubmit={save} noValidate aria-busy={Boolean(working)}>
        <Field id={FIELD_IDS.category} label="분류" required error={errors.category}>
          <TextInput
            id={FIELD_IDS.category}
            list="faq-category-options"
            value={draft.category}
            error={errors.category}
            required
            disabled={Boolean(working)}
            onChange={(event) => change('category', event.target.value)}
          />
          <datalist id="faq-category-options">
            {categories.map((category) => <option key={category} value={category} />)}
          </datalist>
        </Field>
        <Field id={FIELD_IDS.question} label="질문" required error={errors.question}>
          <TextInput
            id={FIELD_IDS.question}
            value={draft.question}
            error={errors.question}
            required
            disabled={Boolean(working)}
            onChange={(event) => change('question', event.target.value)}
          />
        </Field>
        <Field id={FIELD_IDS.answerHtml} label="답" required error={errors.answerHtml}>
          {/* 서랍이 DOM에 붙은 뒤에 답 편집기를 처음 연다. */}
          {drawer && (
            <RichTextEditor
              key={original.updatedAt}
              id={FIELD_IDS.answerHtml}
              className={styles.answerEditor}
              value={draft.answerHtml}
              error={errors.answerHtml}
              disabled={Boolean(working)}
              onChange={(html) => change('answerHtml', html)}
            />
          )}
        </Field>
        <Field id={FIELD_IDS.visible} label="노출" className={styles.checkField} error={errors.visible}>
          <input
            id={FIELD_IDS.visible}
            type="checkbox"
            checked={draft.visible}
            disabled={Boolean(working)}
            aria-invalid={errors.visible ? true : undefined}
            aria-describedby={errors.visible ? `${FIELD_IDS.visible}-error` : undefined}
            onChange={(event) => change('visible', event.target.checked)}
          />
        </Field>
        {conflict && (
          <>
            <Notice>그사이 다른 관리자가 이 질문을 고쳤습니다.</Notice>
            <button type="button" className={styles.secondary} onClick={reload} disabled={mutationBlocked}>
              {working === 'reload' ? '불러오는 중…' : '다시 불러오기'}
            </button>
          </>
        )}
        {message && <Notice>{message}</Notice>}
        {confirmingDelete && (
          <div className={styles.deleteConfirmation} role="group" aria-labelledby="faq-delete-message">
            <p id="faq-delete-message">이 질문을 지울까요? 되살릴 수 없습니다. 고객에게서만 감추려면 노출을 끄세요.</p>
            <div className={styles.moveControls}>
              <button ref={cancelButton} type="button" className={styles.secondary} onClick={cancelDelete}>그만두기</button>
              <button type="button" className={styles.danger} onClick={remove} disabled={mutationBlocked}>지우기</button>
            </div>
          </div>
        )}
        <footer className={styles.footer}>
          {!isNew && (
            <button ref={deleteButton} type="button" className={styles.danger} aria-expanded={confirmingDelete}
              disabled={mutationBlocked || conflict} onClick={() => setConfirmingDelete(true)}>
              {working === 'delete' ? '삭제 중…' : '삭제'}
            </button>
          )}
          <button type="submit" className={styles.primary} disabled={!drawer || mutationBlocked || confirmingDelete}>
            {working === 'save' ? '저장 중…' : '저장'}
          </button>
        </footer>
      </form>
    </section>
  )
}
