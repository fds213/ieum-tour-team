// A-16 관리자 카테고리 관리. 명세: docs/api/product.md 「A-10, A-16 카테고리」~「A-16 카테고리 삭제」, 그림: docs/ui/admin.md A-16
import { useEffect, useRef, useState } from 'react'
import {
  CATEGORY_NOT_FOUND,
  createAdminCategory,
  deleteAdminCategory,
  getAdminCategories,
  reorderAdminCategories,
  updateAdminCategory,
} from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import styles from './AdminCategoryPage.module.css'
import formStyles from './AdminProductForm.module.css'
import listStyles from './AdminProductList.module.css'

/*
 * 왼쪽은 카테고리 나무(2단계), 오른쪽은 고른 카테고리의 수정 칸 또는 새 카테고리 칸이다.
 * - 순서: 같은 단계 안에서 끌어 놓거나 ↑·↓ 단추로 옮긴다. 옮기면 바로 그 단계의 번호를 모두 보내 저장한다.
 *   다른 단계로 옮기는 것은 수정 칸의 「상위 카테고리」로 한다(옮기면 새 단계의 맨 뒤 — 서버가 정한다).
 * - 저장·삭제·순서 바꾸기 뒤에는 서버가 돌려준 나무로 다시 그린다.
 */

const NAME_MAX = 50
// 저장·삭제는 됐는데 나무를 다시 읽지 못했을 때 뒤에 붙이는 안내
const REFRESH_FAILED = '카테고리 나무를 다시 불러오지 못했습니다. 페이지를 새로고침해 주세요.'
// 새 카테고리 칸을 열 때마다 붙이는 번호 — 「+ 하위 추가」를 다시 누르면 칸을 비우고 새로 연다
let lastNewKey = 0

/** 카테고리 나무를 읽어 왼쪽에 그리고, 고른 카테고리를 오른쪽에서 고친다. */
function AdminCategoryPage() {
  const [tree, setTree] = useState(null)
  const [loadError, setLoadError] = useState(null)
  const [retry, setRetry] = useState(0)
  // { id } 이면 그 카테고리를 고치고, { parentId, newKey } 이면 새로 만든다. null 이면 아무것도 고르지 않았다
  const [selection, setSelection] = useState(null)
  const [notice, setNotice] = useState(null) // { tone: 'info' | 'error', text }
  const [ordering, setOrdering] = useState(false)
  const [collapsed, setCollapsed] = useState(() => new Set())
  const [drag, setDrag] = useState(null) // 끌고 있는 카테고리 { id, parentId, index }
  const [dropTargetId, setDropTargetId] = useState(null)
  // 나무가 바뀐 뒤 초점을 둘 요소 id — 옮기는 동안 단추가 잠기면 누른 단추가 초점을 잃는다
  const focusAfter = useRef(null)

  useEffect(() => {
    let stopped = false
    getAdminCategories()
      .then((data) => {
        if (!stopped) setTree(data)
      })
      .catch((error) => {
        if (!stopped) setLoadError(error)
      })
    return () => {
      stopped = true
    }
  }, [retry])

  useEffect(() => {
    if (!ordering && focusAfter.current) {
      document.getElementById(focusAfter.current)?.focus()
      focusAfter.current = null
    }
  }, [tree, ordering, selection])

  /** 서버의 나무를 다시 읽는다. 실패하면 안내만 하고 지금 나무를 둔다. */
  async function refresh() {
    try {
      setTree(await getAdminCategories())
      return true
    } catch (error) {
      setNotice({ tone: 'error', text: error.message })
      return false
    }
  }

  /** 한 단계의 번호를 새 순서대로 보내 저장한다. 그사이 나무가 바뀌어 맞지 않으면(400) 나무를 다시 불러온다. */
  async function saveOrder(parentId, categoryIds, focusId) {
    setOrdering(true)
    setNotice(null)
    try {
      const next = await reorderAdminCategories({ parentId, categoryIds })
      focusAfter.current = focusId
      setTree(next)
      setNotice({ tone: 'info', text: '순서를 바꿨습니다.' })
    } catch (error) {
      const changed = error.code === 'INVALID_INPUT' || error.code === CATEGORY_NOT_FOUND
      setNotice({
        tone: 'error',
        text: changed ? '그사이 다른 관리자가 카테고리를 바꿔 나무를 다시 불러왔습니다. 다시 옮겨 주세요.' : error.message,
      })
      if (changed) await refresh()
    } finally {
      setOrdering(false)
    }
  }

  /** level(같은 단계 목록)의 from 번째를 to 번째 자리로 옮긴다. */
  function move(level, parentId, from, to, focusId) {
    const ids = level.map((category) => category.id)
    const [moved] = ids.splice(from, 1)
    ids.splice(to, 0, moved)
    saveOrder(parentId, ids, focusId)
  }

  /** ↑·↓ 단추. 끝에 닿으면 초점은 반대쪽 단추로 간다(닿은 쪽 단추는 잠긴다). */
  function step(level, parentId, index, direction) {
    const to = index + direction
    const atEdge = to === 0 || to === level.length - 1
    const keep = (direction < 0) === atEdge ? 'down' : 'up'
    move(level, parentId, index, to, `category-${level[index].id}-${keep}`)
  }

  /** 카테고리를 골라 오른쪽에서 고친다. */
  function select(id) {
    setNotice(null)
    setSelection({ id })
  }

  /** 새 카테고리 칸을 연다. parentId 가 null 이면 최상위다. */
  function startNew(parentId) {
    setNotice(null)
    setSelection({ parentId, newKey: ++lastNewKey })
  }

  /** 「+ 하위 추가」의 상위: 고른 카테고리의 최상위, 없으면 첫 최상위 카테고리. */
  function defaultParentId() {
    if (selection?.id != null) {
      const found = findCategory(tree, selection.id)
      if (found) return found.parent?.id ?? found.category.id
    }
    return selection?.parentId ?? tree[0]?.id ?? null
  }

  /** 펼치기·접기(최상위 카테고리만). */
  function toggle(id) {
    setCollapsed((current) => {
      const next = new Set(current)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }

  /** 저장한 뒤: 나무를 다시 읽고, 새로 만들었으면 그 카테고리를 고른다. 상위가 접혀 있으면 편다. */
  async function handleSaved(saved, parentId, created) {
    const savedText = created ? `「${saved.name}」 카테고리를 만들었습니다.` : '저장했습니다.'
    if (!(await refresh())) {
      // 새로 만든 것은 옛 나무에 없다. 칸을 열어 두면 「만들기」를 다시 눌러 같은 이름이 둘 생길 수 있어 닫는다
      if (created) setSelection(null)
      setNotice({ tone: 'error', text: `${savedText} ${REFRESH_FAILED}` })
      return
    }
    if (parentId != null) {
      setCollapsed((current) => {
        const next = new Set(current)
        next.delete(parentId)
        return next
      })
    }
    if (created) {
      focusAfter.current = `category-${saved.id}-name`
      setSelection({ id: saved.id })
    }
    setNotice({ tone: 'info', text: savedText })
  }

  /** 지운 뒤 또는 고르던 카테고리가 그사이 없어졌을 때: 나무를 다시 읽고 고른 것을 비운다. */
  async function handleGone(text, tone) {
    const refreshed = await refresh()
    setSelection(null)
    setNotice(refreshed ? { tone, text } : { tone: 'error', text: `${text} ${REFRESH_FAILED}` })
  }

  /** 끌어 놓기: 같은 단계 안에서만 놓을 수 있다. 놓으면 놓은 줄의 자리로 옮긴다. */
  function dragProps(category, level, parentId, index) {
    const droppable = drag && drag.parentId === parentId && drag.id !== category.id
    return {
      draggable: !ordering,
      onDragStart: (event) => {
        event.dataTransfer.effectAllowed = 'move'
        event.dataTransfer.setData('text/plain', String(category.id))
        setDrag({ id: category.id, parentId, index })
      },
      onDragOver: (event) => {
        if (!droppable) return
        event.preventDefault()
        event.dataTransfer.dropEffect = 'move'
        if (dropTargetId !== category.id) setDropTargetId(category.id)
      },
      onDrop: (event) => {
        if (!droppable) return
        event.preventDefault()
        move(level, parentId, drag.index, index, null)
        setDrag(null)
        setDropTargetId(null)
      },
      onDragEnd: () => {
        setDrag(null)
        setDropTargetId(null)
      },
    }
  }

  /** 나무의 한 줄: 펼치기 단추(최상위), 이름(누르면 고르기), 숨김 표시, ↑·↓ 단추. */
  function row(category, level, parentId, index) {
    const top = parentId === null
    const selected = selection?.id === category.id
    const dropClass = dropTargetId === category.id && drag
      ? (drag.index < index ? styles.dropAfter : styles.dropBefore)
      : ''
    const isCollapsed = collapsed.has(category.id)
    return (
      <div
        className={`${styles.row} ${selected ? styles.selected : ''} ${drag?.id === category.id ? styles.dragging : ''} ${dropClass}`}
        {...dragProps(category, level, parentId, index)}
      >
        {top && category.children.length > 0 ? (
          <button
            type="button"
            className={styles.toggle}
            aria-expanded={!isCollapsed}
            aria-label={`${category.name} 하위 ${isCollapsed ? '펼치기' : '접기'}`}
            onClick={() => toggle(category.id)}
          >
            {isCollapsed ? '▸' : '▾'}
          </button>
        ) : (
          <span className={styles.toggle} aria-hidden="true" />
        )}
        <button
          type="button"
          id={`category-${category.id}-name`}
          className={`${styles.name} ${top ? styles.topName : ''}`}
          aria-current={selected ? 'true' : undefined}
          onClick={() => select(category.id)}
        >
          {category.name}
          {!category.visible && <span className={styles.hiddenBadge}>숨김</span>}
        </button>
        <span className={styles.moves}>
          <button
            type="button"
            id={`category-${category.id}-up`}
            aria-label={`${category.name} 위로`}
            disabled={ordering || index === 0}
            onClick={() => step(level, parentId, index, -1)}
          >
            ↑
          </button>
          <button
            type="button"
            id={`category-${category.id}-down`}
            aria-label={`${category.name} 아래로`}
            disabled={ordering || index === level.length - 1}
            onClick={() => step(level, parentId, index, 1)}
          >
            ↓
          </button>
        </span>
      </div>
    )
  }

  return (
    <section className={styles.page} aria-labelledby="category-page-title">
      <header className={listStyles.header}>
        <div>
          <h1 id="category-page-title">카테고리</h1>
          <p>고객 메뉴(머리글)에 보이는 2단계 카테고리를 만들고 순서·노출을 바꿉니다.</p>
        </div>
      </header>

      {notice && <Notice tone={notice.tone}>{notice.text}</Notice>}

      {loadError ? (
        <ErrorMessage
          error={loadError}
          onRetry={() => {
            setLoadError(null)
            setRetry((value) => value + 1)
          }}
        />
      ) : !tree ? (
        <Loading />
      ) : (
        <div className={styles.layout}>
          <section className={formStyles.card} aria-labelledby="category-tree-title">
            <div>
              <h2 id="category-tree-title">카테고리 나무</h2>
              <p className={styles.help}>같은 단계 안에서 끌어 놓거나 ↑·↓로 순서를 바꿉니다. 바꾸면 바로 저장됩니다.</p>
            </div>
            {tree.length === 0 ? (
              <p className={styles.empty}>카테고리가 없습니다. 「+ 최상위 추가」로 만들어 주세요.</p>
            ) : (
              <ul className={styles.tree} aria-busy={ordering || undefined}>
                {tree.map((top, index) => (
                  <li key={top.id}>
                    {row(top, tree, null, index)}
                    {top.children.length > 0 && !collapsed.has(top.id) && (
                      <ul className={styles.children}>
                        {top.children.map((child, childIndex) => (
                          <li key={child.id}>{row(child, top.children, top.id, childIndex)}</li>
                        ))}
                      </ul>
                    )}
                  </li>
                ))}
              </ul>
            )}
            <div className={styles.addButtons}>
              <button type="button" className={listStyles.secondary} onClick={() => startNew(null)}>
                + 최상위 추가
              </button>
              <button
                type="button"
                className={listStyles.secondary}
                onClick={() => startNew(defaultParentId())}
                disabled={tree.length === 0}
              >
                + 하위 추가
              </button>
            </div>
          </section>

          {selection ? (
            <CategoryEditor
              key={selection.id != null ? `edit-${selection.id}` : `new-${selection.newKey}`}
              tree={tree}
              selection={selection}
              onSaved={handleSaved}
              onGone={handleGone}
            />
          ) : (
            <section className={`${formStyles.card} ${styles.placeholder}`}>
              <p>나무에서 카테고리를 고르거나 「+ 최상위 추가」·「+ 하위 추가」를 눌러 주세요.</p>
            </section>
          )}
        </div>
      )}
    </section>
  )
}

/** 고른 카테고리의 수정 칸(이름·상위·노출, 저장·삭제) 또는 새 카테고리 칸. */
function CategoryEditor({ tree, selection, onSaved, onGone }) {
  const editing = selection.id != null
  const found = editing ? findCategory(tree, selection.id) : null
  const category = found?.category
  const [name, setName] = useState(category?.name ?? '')
  const [parentId, setParentId] = useState(String((editing ? found?.parent?.id : selection.parentId) ?? ''))
  const [visible, setVisible] = useState(category?.visible ?? true)
  const [fieldErrors, setFieldErrors] = useState({})
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const [confirmingDelete, setConfirmingDelete] = useState(false)
  // 삭제 확인을 닫은 뒤(그만두기·지우지 못함) 초점을 「삭제」 단추로 돌린다 — 누른 단추가 사라져 초점을 잃는다
  const focusDelete = useRef(false)

  useEffect(() => {
    if (!confirmingDelete && !busy && focusDelete.current) {
      document.getElementById('category-delete')?.focus()
      focusDelete.current = false
    }
  }, [confirmingDelete, busy])

  if (editing && !category) {
    return (
      <section className={`${formStyles.card} ${styles.placeholder}`}>
        <p>고른 카테고리가 없습니다. 그사이 지워졌을 수 있습니다.</p>
      </section>
    )
  }

  // 하위가 있는 카테고리는 다른 카테고리 아래로 옮길 수 없다(3단계가 된다) — 최상위에만 둔다
  const hasChildren = (category?.children.length ?? 0) > 0
  const parentChoices = tree.filter((top) => top.id !== category?.id)
  const parentName = tree.find((top) => String(top.id) === parentId)?.name
  const heading = editing
    ? `${category.name} — 수정`
    : parentId ? `${parentName ?? ''} 아래 새 카테고리` : '새 최상위 카테고리'

  /** 칸을 고치면 그 칸의 옛 오류를 지운다. */
  function clearError(field) {
    setFieldErrors((current) => (current[field] ? { ...current, [field]: undefined } : current))
  }

  /** 오류를 칸과 안내로 나눈다. 없는 카테고리(404)면 화면이 나무를 다시 읽는다(서버 문장의 「다시 불러와 주세요」는 쓰지 않는다). */
  function showError(error) {
    if (error.code === CATEGORY_NOT_FOUND) {
      onGone('그사이 다른 관리자가 지운 카테고리입니다.', 'error')
      return
    }
    setFieldErrors(Object.fromEntries((error.fieldErrors ?? []).map(({ field, reason }) => [field, reason])))
    setMessage(error.message)
  }

  /** 등록하거나 통째로 고친다. 상위가 그대로여도 parentId 를 보낸다(명세 — 빼면 400). */
  async function handleSave(event) {
    event.preventDefault()
    if (busy) return
    const request = { name: name.trim(), parentId: parentId === '' ? null : Number(parentId), visible }
    setMessage('')
    setConfirmingDelete(false)
    if (!request.name) {
      setFieldErrors({ name: '이름을 입력해 주세요.' })
      document.getElementById('category-name')?.focus()
      return
    }
    setFieldErrors({})
    setBusy(true)
    try {
      const saved = editing
        ? await updateAdminCategory(category.id, request)
        : await createAdminCategory(request)
      setName(saved.name)
      await onSaved(saved, request.parentId, !editing)
    } catch (error) {
      showError(error)
    } finally {
      setBusy(false)
    }
  }

  /** 확인을 받은 뒤 지운다. 하위나 상품이 있으면 서버가 막는다(409 — 서버 문장을 보인다). */
  async function handleDelete() {
    setBusy(true)
    setMessage('')
    try {
      await deleteAdminCategory(category.id)
      await onGone(`「${category.name}」 카테고리를 지웠습니다.`, 'info')
    } catch (error) {
      focusDelete.current = true
      setConfirmingDelete(false)
      showError(error)
      setBusy(false)
    }
  }

  return (
    <section className={formStyles.card} aria-labelledby="category-editor-title">
      <h2 id="category-editor-title">{heading}</h2>
      {message && <Notice>{message}</Notice>}
      <form className={styles.editorForm} onSubmit={handleSave} noValidate>
        <fieldset className={styles.fields} disabled={busy}>
          <Field id="category-name" label="이름" required error={fieldErrors.name}>
            <TextInput
              id="category-name"
              value={name}
              maxLength={NAME_MAX}
              error={fieldErrors.name}
              onChange={(event) => {
                setName(event.target.value)
                clearError('name')
              }}
              autoFocus={!editing}
            />
          </Field>
          <Field
            id="category-parent"
            label="상위 카테고리"
            error={fieldErrors.parentId}
            hint={hasChildren
              ? '하위 카테고리가 있어 최상위에만 둘 수 있습니다(2단계까지).'
              : '상위를 바꾸면 그 단계의 맨 뒤로 갑니다.'}
          >
            <select
              id="category-parent"
              className={formStyles.select}
              value={parentId}
              onChange={(event) => {
                setParentId(event.target.value)
                clearError('parentId')
              }}
              disabled={hasChildren}
              aria-invalid={fieldErrors.parentId ? true : undefined}
              aria-describedby={fieldErrors.parentId ? 'category-parent-error' : undefined}
            >
              <option value="">없음 (최상위)</option>
              {parentChoices.map((top) => (
                <option key={top.id} value={top.id}>
                  {top.name}{top.visible ? '' : ' (숨김)'}
                </option>
              ))}
            </select>
          </Field>
          <label className={formStyles.checkbox}>
            <input type="checkbox" checked={visible} onChange={(event) => setVisible(event.target.checked)} />
            고객 화면에 노출
          </label>
          {fieldErrors.visible && <p className={styles.fieldError} role="alert">{fieldErrors.visible}</p>}
          <p className={styles.help}>
            2단계까지 만듭니다. 상위를 숨기면 하위도 고객에게 보이지 않습니다. 하위 카테고리나 상품이 달린 카테고리는 지울 수 없으니
            감추려면 노출을 끕니다.
          </p>
        </fieldset>

        {confirmingDelete ? (
          <div className={styles.confirm} role="group" aria-labelledby="category-delete-question">
            <p id="category-delete-question">「{category.name}」 카테고리를 지울까요? 되돌릴 수 없습니다.</p>
            <div className={styles.buttons}>
              <button type="button" className={styles.danger} onClick={handleDelete} disabled={busy}>
                {busy ? '지우는 중…' : '지우기'}
              </button>
              <button
                type="button"
                className={listStyles.secondary}
                onClick={() => {
                  focusDelete.current = true
                  setConfirmingDelete(false)
                }}
                disabled={busy}
                autoFocus
              >
                그만두기
              </button>
            </div>
          </div>
        ) : (
          <div className={styles.buttons}>
            <button type="submit" className={listStyles.primary} disabled={busy}>
              {busy ? '저장 중…' : editing ? '저장' : '만들기'}
            </button>
            {editing && (
              <button
                type="button"
                id="category-delete"
                className={styles.dangerOutline}
                onClick={() => {
                  setMessage('')
                  setConfirmingDelete(true)
                }}
                disabled={busy}
              >
                삭제
              </button>
            )}
          </div>
        )}
      </form>
    </section>
  )
}

/** 나무에서 번호로 카테고리와 그 상위를 찾는다. 없으면 null. */
function findCategory(tree, id) {
  for (const top of tree) {
    if (top.id === id) return { category: top, parent: null }
    const child = top.children.find((entry) => entry.id === id)
    if (child) return { category: child, parent: top }
  }
  return null
}

export { AdminCategoryPage }
