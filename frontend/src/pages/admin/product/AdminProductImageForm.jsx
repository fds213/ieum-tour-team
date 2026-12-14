// A-13 관리자 상품 편집 — 이미지
import { useEffect, useRef, useState } from 'react'
import {
  deleteAdminProductImage, getAdminProductImages, saveAdminProductImages, uploadAdminProductImage,
} from '../../../api/product.js'
import { ErrorMessage } from '../../../components/ErrorMessage.jsx'
import { Field, Notice, TextInput } from '../../../components/FormField.jsx'
import { Loading } from '../../../components/Loading.jsx'
import form from './AdminProductForm.module.css'
import buttons from './AdminProductList.module.css'
import styles from './AdminProductImageForm.module.css'

const isCover = (image) => image.imageType === 'THUMBNAIL'

/** 바로 반영된 올리기·지우기와 아직 저장하지 않은 순서·대표·대체 글을 합친다. */
function keepEdits(images, result) {
  const kept = images.filter((image) => result.some((item) => item.id === image.id))
  const added = result.filter((item) => !kept.some((image) => image.id === item.id))
  for (const image of added) {
    if (isCover(image) && !kept.some(isCover)) kept.unshift(image)
    else kept.push({ ...image, imageType: 'GALLERY' })
  }
  return kept
}

/** 한 상품의 사진 목록과 저장 전 편집 내용을 관리한다. */
export function AdminProductImageForm({ productId, archived }) {
  const [images, setImages] = useState(null)
  // 처음에는 첫 사진을 보여 주고, 삭제 직후(null)에는 다시 고를 때까지 선택을 비운다.
  const [selected, setSelected] = useState()
  const [dirty, setDirty] = useState(false)
  const [busy, setBusy] = useState(false)
  const [progress, setProgress] = useState([])
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [retry, setRetry] = useState(0)
  const [drag, setDrag] = useState(null)
  const input = useRef(null)
  const active = useRef(false)

  useEffect(() => {
    let stopped = false
    active.current = true
    getAdminProductImages(productId)
      .then((data) => { if (!stopped) setImages(data) })
      .catch((err) => { if (!stopped) setError(err.message) })
    return () => {
      active.current = false
      stopped = true
    }
  }, [productId, retry])

  /** 배치 저장 도중 다른 관리자가 사진을 바꿨을 때 다시 읽는다. */
  function reload() {
    if (dirty && !window.confirm('저장하지 않은 변경을 버리고 다시 불러올까요?')) return
    setDirty(false)
    setImages(null)
    setSelected(undefined)
    setError('')
    setProgress([])
    setMessage('')
    setRetry(retry + 1)
  }

  if (!images) return error ? <ErrorMessage error={{ message: error }} onRetry={reload} /> : <Loading />
  const cover = images.find(isCover)
  const gallery = images.filter((image) => !isCover(image))
  const current = selected === undefined ? images[0] : images.find((image) => image.id === selected)
  const index = gallery.indexOf(current)
  const label = index < 0 ? '대표 사진' : `상세 사진 ${index + 1}`
  const locked = busy || archived

  /** 한 장씩 보내고 실패한 장의 파일 이름과 이유를 남긴다. */
  async function upload(files) {
    if (locked || !files.length) return
    setBusy(true)
    setMessage('')
    setError('')
    const rows = files.map((file) => ({ name: file.name, state: '대기 중' }))
    for (const [i, file] of files.entries()) {
      if (!active.current) break
      rows[i] = { name: file.name, state: '올리는 중…' }
      setProgress([...rows])
      try {
        const result = await uploadAdminProductImage(productId, file)
        setImages((before) => dirty ? keepEdits(before, result) : result)
        rows[i] = { name: file.name, state: '완료' }
      } catch (err) {
        rows[i] = { name: file.name, state: err.fieldErrors?.[0]?.reason ?? err.message, failed: true }
      }
      setProgress([...rows])
    }
    setBusy(false)
  }

  /** 저장하거나 선택한 사진을 지운다. 삭제는 대체 글과 순서 변경을 저장하지 않는다. */
  async function apply(remove) {
    if (locked || (remove && !window.confirm(`지울 사진은 ‘${label}’입니다. 바로 지울까요?`))) return
    setBusy(true)
    setError('')
    setMessage('')
    try {
      if (remove) {
        const result = await deleteAdminProductImage(productId, current.id)
        setImages(dirty ? keepEdits(images, result) : result)
        setSelected(result.length ? null : undefined)
        if (!result.length) setDirty(false)
        setMessage(result.length ? '사진을 지웠습니다. 편집할 사진을 선택하세요.' : '사진을 지웠습니다.')
      } else {
        setImages(await saveAdminProductImages(productId, images))
        setDirty(false)
        setMessage('사진을 저장했습니다.')
      }
    } catch (err) {
      setError(err.fieldErrors?.[0]?.reason ?? err.message)
    } finally {
      setBusy(false)
    }
  }

  /** 순서·대표·대체 글을 바꾼 뒤에는 저장을 안내한다. */
  function edit(next) {
    setDirty(true)
    setError('')
    setMessage('')
    setImages(next)
  }

  /** 상세 사진을 끌거나 키보드로 옮긴 뒤 같은 사진에 초점을 둔다. */
  function move(from, to) {
    if (locked || from < 0 || to < 0 || to >= gallery.length || from === to) return
    const next = [...gallery]
    const [moved] = next.splice(from, 1)
    next.splice(to, 0, moved)
    edit(cover ? [cover, ...next] : next)
    setSelected(moved.id)
    requestAnimationFrame(() => document.getElementById(`photo-${moved.id}`)?.focus())
  }

  /** 대표로 고른 사진과 기존 대표의 자리를 맞바꾼다. */
  function promote() {
    const next = [...gallery]
    if (cover) next[index] = { ...cover, imageType: 'GALLERY' }
    else next.splice(index, 1)
    edit([{ ...current, imageType: 'THUMBNAIL' }, ...next])
  }

  /** 사진마다 선택 상태와 순서를 표시한다. */
  function photo(image, at) {
    const movable = !locked && at >= 0
    const title = at < 0 ? '대표 사진' : `상세 사진 ${at + 1}`
    return (
      <button key={image.id} id={`photo-${image.id}`} type="button" className={styles.photo}
        aria-pressed={current === image} aria-label={title} onClick={() => setSelected(image.id)}
        draggable={movable} onDragStart={(event) => {
          event.dataTransfer.setData('text/plain', String(image.id))
          event.dataTransfer.effectAllowed = 'move'
          setDrag(at)
        }} onDragEnd={() => setDrag(null)}
        onDragOver={(event) => { if (movable && drag !== null) event.preventDefault() }}
        onDrop={(event) => {
          event.preventDefault()
          if (movable && drag !== null) move(drag, at)
          setDrag(null)
        }}
        onKeyDown={(event) => {
          if (movable && ['ArrowUp', 'ArrowDown'].includes(event.key)) {
            event.preventDefault()
            move(at, at + (event.key === 'ArrowUp' ? -1 : 1))
          }
        }}>
        <img src={image.fileUrl} alt={image.altText ?? title} draggable={false} />
        <span>{at < 0 ? '대표' : at + 1}</span>
      </button>
    )
  }

  return (
    <section className={form.card} aria-label="상품 사진" aria-busy={busy}>
      {archived ? <Notice tone="info">보관 상품은 사진을 보기만 할 수 있습니다.</Notice> : (
        <>
          <input type="file" multiple hidden ref={input} accept="image/jpeg,image/png,image/webp"
            onChange={(event) => {
              upload([...event.target.files])
              event.target.value = ''
            }} />
          <button className={styles.drop} type="button" disabled={busy} onClick={() => input.current.click()}
            onDragOver={(event) => event.preventDefault()}
            onDrop={(event) => { event.preventDefault(); upload([...event.dataTransfer.files]) }}>
            <strong>사진을 끌어 놓거나 눌러서 선택하세요</strong>
            JPEG · PNG · WebP 한 장에 10MB까지
          </button>
        </>
      )}
      <ul className={styles.progress} aria-live="polite">
        {progress.map((row, i) => (
          <li key={i} className={row.failed ? styles.failed : undefined}>{row.name} · {row.state}</li>
        ))}
      </ul>
      <h2>대표 사진</h2>
      {cover ? <div className={styles.photos}>{photo(cover, -1)}</div> : <p className={form.empty}>대표 사진이 없습니다</p>}
      <h2>상세 사진 <span className={form.assumption}>{gallery.length} / 30장</span></h2>
      {gallery.length > 1 && !archived && <p className={form.empty}>사진을 끌거나 ↑·↓ 키로 순서를 바꿀 수 있습니다.</p>}
      {!!gallery.length && <div className={styles.photos}>{gallery.map(photo)}</div>}
      {current && (
        <div className={styles.tools}>
          <Field id="image-alt" label={`${label} 대체 글`}>
            <TextInput id="image-alt" value={current.altText ?? ''} placeholder="비우면 상품명 사용 (최대 200자)"
              disabled={locked} onChange={(event) => edit(images.map((image) =>
                image === current ? { ...image, altText: event.target.value } : image))} />
          </Field>
          {!archived && <>
            {index >= 0 && <>
              <button className={buttons.secondary} disabled={busy || !index} onClick={() => move(index, index - 1)}>↑ 위로</button>
              <button className={buttons.secondary} disabled={busy || index === gallery.length - 1}
                onClick={() => move(index, index + 1)}>↓ 아래로</button>
              <button className={buttons.secondary} disabled={busy} onClick={promote}>대표로 지정</button>
            </>}
            <button className={form.danger} disabled={busy} onClick={() => apply(true)}>지우기</button>
          </>}
        </div>
      )}
      {error && <Notice>{error} <button disabled={busy} onClick={reload}>다시 불러오기</button></Notice>}
      {message && <Notice tone="info">{message}</Notice>}
      {!archived && <div className={form.footer}>
        {dirty && <span className={styles.pending}>저장하지 않은 변경이 있습니다.</span>}
        <button className={buttons.primary} disabled={!dirty || busy} onClick={() => apply(false)}>저장</button>
      </div>}
    </section>
  )
}
