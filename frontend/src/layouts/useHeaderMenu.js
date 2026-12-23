// C-50 머리글의 상품·고객지원·회원 메뉴가 함께 쓰는 열림 상태. 한 번에 하나만 열린다.
import { useEffect, useId, useState } from 'react'
import { useLocation } from 'react-router-dom'

// 준비 중 안내 같은 대화상자가 떠 있는 동안에는 뒤의 메뉴를 그대로 둔다.
function dialogOpen() {
  return document.querySelector('dialog[open]') !== null
}

// 메뉴 단추 바로 뒤에 그 패널이 온다(HeaderMenu).
function triggerOf(regionId) {
  return document.getElementById(regionId)?.previousElementSibling
}

/** 마우스로 연 것(hover)과 눌러서 연 것(explicit)을 구분한다. 주소가 바뀌면 닫힌다. */
export function useHeaderMenu() {
  const { key: locationKey } = useLocation()
  const prefix = useId()
  const [opened, setOpened] = useState(null)
  const active = opened?.locationKey === locationKey ? opened : null
  if (opened && !active) setOpened(null)
  const activeRegion = active && prefix + '-' + active.id

  useEffect(() => {
    if (!activeRegion) return
    function closeOutside(event) {
      if (!dialogOpen() && !triggerOf(activeRegion)?.parentElement.contains(event.target)) setOpened(null)
    }
    function escape(event) {
      if (event.key !== 'Escape' || event.defaultPrevented || dialogOpen()) return
      event.preventDefault()
      triggerOf(activeRegion)?.focus({ preventScroll: true })
      setOpened(null)
    }
    document.addEventListener('pointerdown', closeOutside)
    document.addEventListener('focusin', closeOutside)
    document.addEventListener('keydown', escape)
    return () => {
      document.removeEventListener('pointerdown', closeOutside)
      document.removeEventListener('focusin', closeOutside)
      document.removeEventListener('keydown', escape)
    }
  }, [activeRegion])

  return {
    active,
    regionId: (id) => prefix + '-' + id,
    open: (id, mode) => setOpened({ id, mode, locationKey }),
    close: () => { if (!dialogOpen()) setOpened(null) },
    // 메뉴 줄에서 마우스가 나가면 닫는다. 눌러서 열었거나 패널 안에 초점이 있으면 둔다.
    leave: (event) => {
      if (event.pointerType === 'mouse' && active?.mode === 'hover' && !dialogOpen()
        && !document.getElementById(activeRegion)?.contains(document.activeElement)) setOpened(null)
    },
    select: () => {
      triggerOf(activeRegion)?.focus({ preventScroll: true })
      setOpened(null)
      window.scrollTo(0, 0)
    },
  }
}
