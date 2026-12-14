// frontend에서 node --test test/hero-motion.test.js로 실행한다.
import assert from 'node:assert/strict'
import { test } from 'node:test'
import { approach, followScroll, HERO_LAG, HERO_LAYERS, HERO_START, heroProgress, layerStyle } from '../src/pages/product/heroMotion.js'

// transform 문자열에서 x·y(%)와 배율을 꺼낸다
const read = (layer, state, narrow = false) => {
  const [, x, y, scale] = /translate\((.+)%, (.+)%\) scale\((.+)\)/.exec(layerStyle(layer, { ...HERO_START, ...state }, narrow).transform)
  return { x: Number(x), y: Number(y), scale: Number(scale) }
}

// 하늘 위쪽 빈틈(층 높이의 %). 하늘은 아래를 기준으로 커지므로 위로 (배율 - 1)만큼 남고, 남는 것보다 더 내려간 만큼이 빈틈이다
const skyGap = (scroll) => {
  const { y, scale } = read('sky', { scroll })
  return y - (scale - 1) * 100
}

test('처음에는 지구본·비행기·꽃이 그림 그대로의 자리와 크기다', () => {
  for (const layer of HERO_LAYERS) {
    const { x, y } = read(layer, {})
    assert.equal(x, 0)
    assert.equal(y, 0)
  }
  for (const layer of ['mid', 'plane', 'flowers']) assert.equal(read(layer, {}).scale, 1)
})

test('다 내리면 하늘이 지구본보다 늦게 올라가고, 맨 앞의 꽃이 가장 크게 다가오며, 비행기는 오른쪽으로 날아간다', () => {
  const end = Object.fromEntries(HERO_LAYERS.map((layer) => [layer, read(layer, { scroll: 1 })]))
  assert.ok(end.sky.y > end.mid.y && end.mid.y > 0)
  assert.ok(Math.max(...HERO_LAYERS.map((layer) => end[layer].scale)) === end.flowers.scale)
  assert.ok(end.plane.x > 0)
})

test('그림이 실제 스크롤보다 HERO_LAG만큼 앞서거나 뒤처져도 하늘 위쪽 빈틈은 머리글 뒤로 들어간 길이보다 작다', () => {
  for (let actual = 0; actual <= 1.0001; actual += 0.05) {
    for (let shown = Math.max(0, actual - HERO_LAG); shown <= Math.min(1, actual + HERO_LAG) + 1e-9; shown += 0.01) {
      assert.ok(skyGap(shown) <= actual * 100 + 1e-9, `실제 ${actual.toFixed(2)} · 그림 ${shown.toFixed(2)}`)
    }
  }
})

test('배너를 다 지난 뒤 「맨 위로」로 한 번에 올라가도 어느 장에서도 하늘 위쪽이 비지 않는다', () => {
  let shown = 1
  for (let frame = 0; frame < 120; frame++) {
    shown = followScroll(shown, 0, 1000 / 60)
    assert.ok(skyGap(shown) <= 0, `${frame}번째 장`)
  }
  assert.ok(shown < 0.001)
})

test('가장자리까지 찬 지구본은 마우스를 어디로 옮겨도 가장자리가 비지 않는다', () => {
  for (const mouseX of [-0.5, 0, 0.5]) for (const mouseY of [-0.5, 0, 0.5]) {
    const { x, y, scale } = read('mid', { mouseX, mouseY })
    // 기준점(62%, 70%)에서 가장 가까운 오른쪽·아래 가장자리가 넘치는 양
    assert.ok((scale - 1) * 38 >= Math.abs(x) - 1e-9 && (scale - 1) * 30 >= Math.abs(y) - 1e-9, `마우스 ${mouseX}, ${mouseY}`)
  }
})

test('잘린 끝이 있는 층은 그쪽으로 떨어지지 않는다 — 꽃은 왼쪽으로, 휴대폰의 비행기는 오른쪽으로 옮기지 않는다', () => {
  for (const mouseX of [-0.5, 0, 0.5]) for (const scroll of [0, 0.5, 1]) {
    assert.ok(read('flowers', { scroll, mouseX }).x >= 0)
    assert.ok(read('plane', { scroll, mouseX }, true).x <= 0)
  }
  assert.ok(read('plane', { scroll: 1 }, true).y < read('plane', { scroll: 1 }).y)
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
