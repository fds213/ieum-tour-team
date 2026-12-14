// frontend에서 node --test test/hero-motion.test.js로 실행한다.
import assert from 'node:assert/strict'
import { test } from 'node:test'
import { approach, copyStyle, HERO_START, layerStyle } from '../src/pages/product/heroMotion.js'

const LAYERS = ['bg', 'mid', 'front']
const scales = (scroll, shape) => LAYERS.map((layer) =>
  Number(/scale\((.+)\)/.exec(layerStyle(layer, { ...HERO_START, scroll }, shape).transform)[1]))

for (const shape of ['full', 'card']) {
  test(`층(${shape}): 처음에는 크기가 거의 같고, 다 내리면 앞에 있는 층일수록 크다`, () => {
    const start = scales(0, shape)
    assert.ok(Math.max(...start) - Math.min(...start) < 0.05)
    const [bg, mid, front] = scales(1, shape)
    assert.ok(bg < mid && mid < front)
  })
}

test('처음 모양은 넓은 화면과 휴대폰이 같다', () => {
  for (const layer of LAYERS) assert.deepEqual(layerStyle(layer, HERO_START, 'card'), layerStyle(layer, HERO_START, 'full'))
})

test('글은 넓은 화면에서 40%를 내리면 사라지고, 휴대폰에서는 그대로다', () => {
  assert.equal(copyStyle(HERO_START, 'full').opacity, '1')
  assert.equal(copyStyle({ ...HERO_START, scroll: 0.4 }, 'full').opacity, '0')
  assert.equal(copyStyle({ ...HERO_START, scroll: 1 }, 'card').opacity, '1')
})

test('화면 주사율이 달라도 같은 시간에 같은 만큼 따라간다', () => {
  const run = (hz) => {
    let now = 0
    for (let i = 0; i < hz / 5; i++) now = approach(now, 1, 0.14, 1000 / hz)
    return now
  }
  assert.ok(Math.abs(run(120) - run(60)) < 1e-9)
})
