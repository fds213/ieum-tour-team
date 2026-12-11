// A-16 관리자 카테고리 관리. 명세: docs/api/product.md 「A-10, A-16 카테고리」~「A-16 카테고리 삭제」, 그림: docs/ui/admin.md A-16
import { useEffect, useRef, useState } from 'react'
import {
  CATEGORY_NOT_FOUND,
  getAdminCategories,
  reorderAdminCategories,
} from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Notice } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import styles from './AdminCategoryPage.module.css'
import formStyles from './AdminProductForm.module.css'
import listStyles from './AdminProductList.module.css'

/*
 * 2단계 카테고리의 노출 상태와 순서를 확인한다.
 * - 순서: 같은 단계 안에서 끌어 놓거나 ↑·↓ 단추로 옮긴다. 옮기면 바로 그 단계의 번호를 모두 보내 저장한다.
 *   순서를 바꾸면 서버가 돌려준 나무로 다시 그린다.
 */

function AdminCategoryPage() {
  const [tree, setTree] = useState(null)
  const [loadError, setLoadError] = useState(null)
  const [retry, setRetry] = useState(0)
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
  }, [tree, ordering])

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

  /** 펼치기·접기(최상위 카테고리만). */
  function toggle(id) {
    setCollapsed((current) => {
      const next = new Set(current)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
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

  /** 나무의 한 줄: 펼치기 단추(최상위), 이름, 숨김 표시, ↑·↓ 단추. */
  function row(category, level, parentId, index) {
    const top = parentId === null
    const dropClass = dropTargetId === category.id && drag
      ? (drag.index < index ? styles.dropAfter : styles.dropBefore)
      : ''
    const isCollapsed = collapsed.has(category.id)
    return (
      <div
        className={`${styles.row} ${drag?.id === category.id ? styles.dragging : ''} ${dropClass}`}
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
        <span className={`${styles.name} ${top ? styles.topName : ''}`}>
          {category.name}
          {!category.visible && <span className={styles.hiddenBadge}>숨김</span>}
        </span>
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
          <p>고객 메뉴의 카테고리를 확인하고 순서를 바꿉니다.</p>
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
              <p className={styles.empty}>카테고리가 없습니다.</p>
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
          </section>
        </div>
      )}
    </section>
  )
}

export { AdminCategoryPage }
