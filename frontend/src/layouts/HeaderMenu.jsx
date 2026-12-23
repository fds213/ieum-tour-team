// C-50 머리글 메뉴 하나(단추와 펼침 패널). 열림 상태는 useHeaderMenu 가 맡는다.
import { Link } from 'react-router-dom'
import { ChevronIcon, ExternalIcon } from '../components/Icons.jsx'
import styles from './CustomerProductNav.module.css'

// 마우스를 올리거나, 누르거나, 아래 방향키로 연다. compact 는 단추 바로 아래에 작은 목록(ul)으로 편다.
export function HeaderMenu({ menu, id, title, label = title, compact = false, children }) {
  const expanded = menu.active?.id === id
  const regionId = menu.regionId(id)
  return (
    <div className={`${styles.item} ${compact ? styles.compactItem : ''}`} onPointerEnter={(event) => {
      if (event.pointerType === 'mouse' && !expanded && window.matchMedia('(min-width: 60.01rem)').matches) menu.open(id, 'hover')
    }} onPointerLeave={compact ? menu.leave : undefined}>
      <button type="button" className={styles.trigger} aria-expanded={expanded} aria-controls={regionId}
        onClick={() => expanded && menu.active.mode === 'explicit' ? menu.close() : menu.open(id, 'explicit')}
        onKeyDown={(event) => {
          if (event.key !== 'ArrowDown') return
          event.preventDefault()
          menu.open(id, 'explicit')
          requestAnimationFrame(() => document.getElementById(regionId)?.querySelector('button, a')?.focus())
        }}>
        {compact ? <>
          <span>{label}</span>
          {/* 굵어질 때 옆 요소가 밀리지 않게 굵은 글자의 폭을 미리 잡는다 */}
          <span className={styles.boldWidth} aria-hidden="true">{label}</span>
        </> : <>{label}<ChevronIcon size={13} direction="down" /></>}
      </button>
      <section id={regionId} className={compact ? styles.compactPanel : styles.panel} data-menu={id} aria-label={title + ' 메뉴'} hidden={!expanded}>
        {compact ? children : <div className={styles.panelInner}>{children}</div>}
      </section>
    </div>
  )
}

// 지역은 화살표 없이 탐색하고 별도 메뉴는 기존 표시를 유지한다. onClick 이 있으면 단추로 그린다.
export function BrowseLinks({ items, onSelect, columns = false, compact = false }) {
  return (
    <ul className={compact ? styles.areaGrid : columns ? styles.linkColumns : styles.linkList}>
      {items.map(({ label, to, external, onClick, note }) => (
        <li key={to ?? label}>
          {onClick ? (
            <button type="button" onClick={onClick}>{label}{note && <small>{note}</small>}</button>
          ) : external ? (
            <a href={to} target="_blank" rel="noopener noreferrer" onClick={onSelect}>
              {label}<ExternalIcon size={15} /><span className="sr-only">(새 창)</span>
            </a>
          ) : (
            <Link to={to} onClick={onSelect}>{label}{!compact && <ChevronIcon size={14} />}</Link>
          )}
        </li>
      ))}
    </ul>
  )
}
