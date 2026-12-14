// 메인 첫 화면(HeroScene.jsx)의 층마다 움직이는 양. 그림을 바꾸면 여기와 HeroScene.module.css 의 층 자리를 함께 맞춘다

// 처음 → 다 내렸을 때. x·y 는 그림 크기의 %, scale 은 배율, mouse 는 마우스를 화면 끝까지 옮겼을 때 움직이는 %의 두 배.
const LAYERS = {
  bg: { x: [0, 0], y: [0, 0], scale: [1.07, 1.16], mouse: 0.5, origin: '42% 38%' },
  mid: { x: [0, 0], y: [0, 2], scale: [1.06, 1.6], mouse: 1.3, origin: '42% 40%' },
  front: { x: [0, 34], y: [0, 6], scale: [1.08, 2.23], mouse: 2.6, origin: '82% 62%' },
}

// 스크롤(0 처음 – 1 다 지나감)과 마우스(가운데에서 -0.5 – 0.5)
export const HERO_START = { scroll: 0, mouseX: 0, mouseY: 0 }

// from 에서 0, to 에서 1. 양 끝에서 천천히
function ramp(value, from, to) {
  const t = Math.min(1, Math.max(0, (value - from) / (to - from)))
  return t * t * (3 - 2 * t)
}

export function layerStyle(layer, { scroll, mouseX, mouseY }) {
  const { x, y, scale, mouse, origin } = LAYERS[layer]
  const passed = ramp(scroll, 0, 1)
  const at = ([start, end]) => start + (end - start) * passed
  return {
    transform: `translate(${at(x) - mouseX * mouse}%, ${at(y) - mouseY * mouse}%) scale(${at(scale)})`,
    transformOrigin: origin,
  }
}

// 글은 앞 층이 지나가기 전에 위로 물러나며 사라진다.
export function copyStyle({ scroll }) {
  return { transform: `translateY(${-30 * ramp(scroll, 0, 0.5)}%)`, opacity: `${1 - ramp(scroll, 0.1, 0.4)}` }
}

// 글을 읽히게 하던 남색 그늘은 글이 사라진 뒤 함께 사라진다 — 조금이라도 남기면 맑은 하늘에 세로줄이 보인다
export function shadeStyle({ scroll }) {
  return { opacity: `${1 - ramp(scroll, 0.25, 0.7)}` }
}

// now 를 aim 쪽으로 조금 옮긴다. ease 는 60Hz 한 장에 줄이는 비율이고, 화면 주사율이 달라도 빠르기가 같게 지난 시간(ms)으로 맞춘다
export function approach(now, aim, ease, elapsed) {
  return now + (aim - now) * (1 - (1 - ease) ** (elapsed / (1000 / 60)))
}
