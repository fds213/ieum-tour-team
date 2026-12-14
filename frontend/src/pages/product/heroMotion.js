// 메인 배너(HeroScene.jsx)의 층마다 움직이는 양. 그림을 바꾸면 여기와 HeroScene.module.css 의 층 자리를 함께 맞춘다

// 뒤에서 앞 순서. 처음 → 배너가 머리글 뒤로 다 지나갔을 때.
// x·y 는 층 크기의 %, scale 은 배율, mouse 는 마우스를 화면 끝까지 옮겼을 때 움직이는 %의 두 배.
// y 가 클수록 화면보다 늦게 올라가 멀리 있는 것처럼, 음수면 빨리 올라가 가까이 있는 것처럼 보인다.
// right 는 오른쪽 끝에 붙은 층이다 — 왼쪽으로 옮기면 잘린 끝이 보이니 오른쪽으로만 옮긴다.
// 꽃은 꽃 덩어리의 오른쪽 아래(그림 높이의 81%)를 기준으로 제자리에서 커진다 — 위로 옮기면 꽃 아래를 메운 자리가 드러난다.
const LAYERS = {
  sky: { x: [0, 0], y: [0, 24], scale: [1.04, 1.1], mouse: 0.4, origin: '50% 100%' },
  mid: { x: [0, 0], y: [0, 12], scale: [1.02, 1.08], mouse: 1.1, origin: '62% 70%' },
  plane: { x: [0, 26], y: [0, -4], scale: [1, 1.14], mouse: 1.8, origin: '35% 18%' },
  flowers: { x: [0, 2], y: [0, 0], scale: [1, 1.3], mouse: 1.6, origin: '100% 81%', right: true },
}

// 그리는 순서(뒤 → 앞)
export const HERO_LAYERS = Object.keys(LAYERS)

// 스크롤(0 처음 – 1 배너가 머리글 뒤로 다 지나감)과 마우스(가운데에서 -0.5 – 0.5)
export const HERO_START = { scroll: 0, mouseX: 0, mouseY: 0 }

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

// 층 하나의 transform. 처음 모양은 그림 그대로다(이동 0)
export function layerStyle(layer, { scroll, mouseX, mouseY }) {
  const { x, y, scale, mouse, origin, right } = LAYERS[layer]
  const passed = ramp(scroll, 0, 1)
  const at = ([start, end]) => start + (end - start) * passed
  const moveX = at(x) - mouseX * mouse
  return {
    transform: `translate(${right ? Math.max(0, moveX) : moveX}%, ${at(y) - mouseY * mouse}%) scale(${at(scale)})`,
    transformOrigin: origin,
  }
}

// now 를 aim 쪽으로 조금 옮긴다. ease 는 60Hz 한 장에 줄이는 비율이고, 화면 주사율이 달라도 빠르기가 같게 지난 시간(ms)으로 맞춘다
export function approach(now, aim, ease, elapsed) {
  return now + (aim - now) * (1 - (1 - ease) ** (elapsed / (1000 / 60)))
}
