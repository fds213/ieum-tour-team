/*
 * 화면에 쓰는 작은 선 그림(아이콘). 글자 색(currentColor)을 따른다. 장식이라 화면 낭독기는 읽지 않는다(aria-hidden).
 * size 는 가로·세로 px, className 으로 색·자리를 더 정할 수 있다.
 */

/** 모든 아이콘에 같은 선 모양 */
const BASE = {
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 1.8,
  strokeLinecap: 'round',
  strokeLinejoin: 'round',
  viewBox: '0 0 24 24',
  'aria-hidden': true,
  focusable: false,
}

// 돋보기(검색)
function SearchIcon({ size = 20, className }) {
  return (
    <svg {...BASE} width={size} height={size} className={className}>
      <circle cx="11" cy="11" r="7" />
      <path d="m20 20-3.5-3.5" />
    </svg>
  )
}

// 세 줄(메뉴 열기)
function MenuIcon({ size = 24, className }) {
  return (
    <svg {...BASE} width={size} height={size} className={className}>
      <path d="M4 7h16M4 12h16M4 17h16" />
    </svg>
  )
}

// 바깥 링크(새 창)
function ExternalIcon({ size = 14, className }) {
  return (
    <svg {...BASE} width={size} height={size} className={className}>
      <path d="M14 5h5v5M19 5l-8 8M18 14v4a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h4" />
    </svg>
  )
}

// 전화기
function PhoneIcon({ size = 16, className }) {
  return (
    <svg {...BASE} width={size} height={size} className={className}>
      <path d="M5 4h3l2 5-2.5 1.5a11 11 0 0 0 6 6L15 14l5 2v3a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2" />
    </svg>
  )
}

// 체크(포함 — 상품 상세 포함·불포함)
function CheckIcon({ size = 20, className }) {
  return (
    <svg {...BASE} width={size} height={size} className={className}>
      <path d="m5 12.5 4.5 4.5L19 7.5" />
    </svg>
  )
}

// 가위표(불포함 — 상품 상세 포함·불포함)
function CrossIcon({ size = 20, className }) {
  return (
    <svg {...BASE} width={size} height={size} className={className}>
      <path d="M7 7l10 10M17 7 7 17" />
    </svg>
  )
}

/** 꺾쇠 방향별 선 */
const CHEVRON_PATH = { left: 'm15 6-6 6 6 6', right: 'm9 6 6 6-6 6', down: 'm6 9 6 6 6-6', up: 'm6 15 6-6 6 6' }

// 꺾쇠(›). direction: left·right·down·up
function ChevronIcon({ size = 16, direction = 'right', className }) {
  return (
    <svg {...BASE} width={size} height={size} className={className}>
      <path d={CHEVRON_PATH[direction]} />
    </svg>
  )
}

export { CheckIcon, ChevronIcon, CrossIcon, ExternalIcon, MenuIcon, PhoneIcon, SearchIcon }
