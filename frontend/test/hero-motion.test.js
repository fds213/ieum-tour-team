// frontend에서 node --test test/hero-motion.test.js로 실행한다.
import assert from 'node:assert/strict'
import { test } from 'node:test'
import { approach, HERO_LAYERS, HERO_START, heroProgress, layerStyle } from '../src/pages/product/heroMotion.js'

// transform 문자열에서 x·y(%)와 배율을 꺼낸다
const read = (layer, state) => {
  const [, x, y, scale] = /translate\((.+)%, (.+)%\) scale\((.+)\)/.exec(layerStyle(layer, { ...HERO_START, ...state }).transform)
  return { x: Number(x), y: Number(y), scale: Number(scale) }
}

test('처음에는 모든 층이 그림 그대로의 자리에 있다', () => {
  for (const layer of HERO_LAYERS) {
    const { x, y } = read(layer, {})
    assert.equal(x, 0)
    assert.equal(y, 0)
  }
})

test('다 내리면 하늘이 지구본보다 늦게 올라가고, 맨 앞의 꽃이 가장 크게 다가오며, 비행기는 오른쪽으로 날아간다', () => {
  const end = Object.fromEntries(HERO_LAYERS.map((layer) => [layer, read(layer, { scroll: 1 })]))
  assert.ok(end.sky.y > end.mid.y && end.mid.y > 0)
  assert.ok(Math.max(...HERO_LAYERS.map((layer) => end[layer].scale)) === end.flowers.scale)
  assert.ok(end.plane.x > 0)
})

test('하늘 위쪽에 생기는 빈틈은 언제나 머리글 뒤로 들어간 길이보다 작다', () => {
  // 하늘은 아래를 기준으로 커지므로 위로 (배율 - 1)만큼 남는다. 남는 것보다 더 내려간 만큼이 빈틈이다
  for (let scroll = 0; scroll <= 1; scroll += 0.05) {
    const { y, scale } = read('sky', { scroll })
    assert.ok(y - (scale - 1) * 100 < scroll * 100 + 1e-9, `스크롤 ${scroll.toFixed(2)}`)
  }
})

test('오른쪽 끝에 붙은 꽃은 마우스를 어디로 옮겨도 왼쪽으로 떨어지지 않는다', () => {
  for (const mouseX of [-0.5, 0, 0.5]) for (const scroll of [0, 0.5, 1]) assert.ok(read('flowers', { scroll, mouseX }).x >= 0)
})

test('지나간 길이는 0과 1 사이로 자르고, 높이가 없으면 0이다', () => {
  assert.equal(heroProgress(-50, 500), 0)
  assert.equal(heroProgress(250, 500), 0.5)
  assert.equal(heroProgress(900, 500), 1)
  assert.equal(heroProgress(10, 0), 0)
})

test('화면 주사율이 달라도 같은 시간에 같은 만큼 따라간다', () => {
  const run = (hz) => {
    let now = 0
    for (let i = 0; i < hz / 5; i++) now = approach(now, 1, 0.16, 1000 / hz)
    return now
  }
  assert.ok(Math.abs(run(120) - run(60)) < 1e-9)
})
