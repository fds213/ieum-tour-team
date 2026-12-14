// C-01 메인 배너(HeroScene.jsx)의 층마다 움직이는 양. 그림을 바꾸면 여기와 HeroScene.module.css 의 층 자리를 함께 맞춘다

// 뒤에서 앞 순서. 처음 → 배너가 머리글 뒤로 다 지나갔을 때.
// x·y 는 층 크기의 %, scale 은 배율, mouse 는 마우스를 화면 끝까지 옮겼을 때 움직이는 %의 두 배, origin 은 커지는 기준점(층 크기의 %).
// y 가 클수록 화면보다 늦게 올라가 멀리 있는 것처럼, 음수면 빨리 올라가 가까이 있는 것처럼 보인다.
// right 는 오른쪽 끝에 붙은 층이다 — 왼쪽으로 옮기면 잘린 끝이 보이니 오른쪽으로만 옮긴다.
// fill 은 가장자리까지 그림이 찬 층이다 — 마우스로 옮긴 만큼 더 키워 가장자리가 비지 않게 한다. 처음 배율은 1이라 그림 그대로다.
// narrow 는 휴대폰 폭에서 바꿔 쓰는 값이다. 휴대폰 그림은 왼쪽이 잘려 비행기 꼬리가 잘린 채 시작하니 오른쪽으로 옮기지 않는다.
// 꽃은 꽃 덩어리의 오른쪽 아래(그림 높이의 81%)를 기준으로 제자리에서 커진다 — 위로 옮기면 꽃 아래를 메운 자리가 드러난다.
const LAYERS = {
  sky: { x: [0, 0], y: [0, 24], scale: [1.04, 1.1], mouse: 0.4, origin: [50, 100] },
  mid: { x: [0, 0], y: [0, 12], scale: [1, 1.08], mouse: 1.1, origin: [62, 70], fill: true },
  plane: { x: [0, 26], y: [0, -4], scale: [1, 1.14], mouse: 1.8, origin: [35, 18], narrow: { x: [0, 0], y: [0, -12], left: true } },
  flowers: { x: [0, 2], y: [0, 0], scale: [1, 1.3], mouse: 1.6, origin: [100, 81], right: true },
}

// 그리는 순서(뒤 → 앞)
export const HERO_LAYERS = Object.keys(LAYERS)

// 스크롤(0 처음 – 1 배너가 머리글 뒤로 다 지나감)과 마우스(가운데에서 -0.5 – 0.5)
export const HERO_START = { scroll: 0, mouseX: 0, mouseY: 0 }

// 그림이 실제 스크롤보다 뒤처질 수 있는 최대 진행률. 「맨 위로」처럼 한 번에 올라가도 하늘 위쪽이 비지 않는 값이다(시험이 지킨다)
export const HERO_LAG = 0.2

// 배너가 머리글 줄 뒤로 들어간 길이(passed)를 배너 높이에 대한 비율로 바꾼다
export function heroProgress(passed, height) {
  if (!(height > 0)) return 0
  return Math.min(1, Math.max(0, passed / height))
}

// from 에서 0, to 에서 1. 양 끝에서 천천히
function ramp(value, from, to) {
  const t = Math.min(1, Math.max(0, (value - from) / (to - from)))
  return t * t * (3 - 2 * t)
}

// 층 하나의 transform. narrow 는 휴대폰 폭인지다
export function layerStyle(layer, { scroll, mouseX, mouseY }, narrow = false) {
  const base = LAYERS[layer]
  const { x, y, scale, mouse, origin, right, left, fill } = narrow && base.narrow ? { ...base, ...base.narrow } : base
  const passed = ramp(scroll, 0, 1)
  const at = ([start, end]) => start + (end - start) * passed
  const mx = mouseX * mouse
  const my = mouseY * mouse
  let moveX = at(x) - mx
  if (right) moveX = Math.max(0, moveX)
  if (left) moveX = Math.min(0, moveX)
  // 기준점에서 가장 가까운 가장자리도 마우스로 옮긴 만큼은 넘치게 키운다
  const extra = fill
    ? Math.max(Math.abs(mx) / Math.min(origin[0], 100 - origin[0]), Math.abs(my) / Math.min(origin[1], 100 - origin[1]))
    : 0
  return {
    transform: `translate(${moveX}%, ${at(y) - my}%) scale(${at(scale) + extra})`,
    transformOrigin: `${origin[0]}% ${origin[1]}%`,
  }
}

// now 를 aim 쪽으로 조금 옮긴다. ease 는 60Hz 한 장에 줄이는 비율이고, 화면 주사율이 달라도 빠르기가 같게 지난 시간(ms)으로 맞춘다
export function approach(now, aim, ease, elapsed) {
  return now + (aim - now) * (1 - (1 - ease) ** (elapsed / (1000 / 60)))
}

// 스크롤 진행률을 부드럽게 따라가되 실제보다 HERO_LAG 넘게 벌어지지 않게 한다
export function followScroll(now, aim, elapsed) {
  const next = approach(now, aim, 0.16, elapsed)
  return Math.min(aim + HERO_LAG, Math.max(aim - HERO_LAG, next))
}
