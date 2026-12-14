// frontend에서 node --test test/hero-motion.test.js로 실행한다.
import assert from 'node:assert/strict'
import { test } from 'node:test'
import { approach, copyStyle, HERO_START, layerStyle } from '../src/pages/product/heroMotion.js'

const LAYERS = ['bg', 'mid', 'front']
const scales = (scroll) => LAYERS.map((layer) =>
  Number(/scale\((.+)\)/.exec(layerStyle(layer, { ...HERO_START, scroll }).transform)[1]))

test('처음에는 층의 크기가 거의 같고, 다 내리면 앞에 있는 층일수록 크다', () => {
  const start = scales(0)
  assert.ok(Math.max(...start) - Math.min(...start) < 0.05)
  const [bg, mid, front] = scales(1)
  assert.ok(bg < mid && mid < front)
})

test('글은 40%를 내리면 사라진다', () => {
  assert.equal(copyStyle(HERO_START).opacity, '1')
  assert.equal(copyStyle({ ...HERO_START, scroll: 0.4 }).opacity, '0')
})

test('화면 주사율이 달라도 같은 시간에 같은 만큼 따라간다', () => {
  const run = (hz) => {
    let now = 0
    for (let i = 0; i < hz / 5; i++) now = approach(now, 1, 0.14, 1000 / hz)
    return now
  }
  assert.ok(Math.abs(run(120) - run(60)) < 1e-9)
})
