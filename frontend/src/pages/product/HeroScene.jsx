// C-01 메인 배너와 여행 검색. 그림은 하늘 · 지구본과 명소 · 비행기 · 꽃 네 층이고, 스크롤과 마우스에 층마다 다르게 움직인다(heroMotion.js).
import { useEffect, useRef } from 'react'
import { approach, followScroll, HERO_LAYERS, HERO_START, heroProgress, layerStyle } from './heroMotion.js'
import styles from './HeroScene.module.css'

// 휴대폰용 그림(그림의 가운데 오른쪽을 잘라 낸 것)을 받는 폭
const SMALL_IMAGE = '(max-width: 39rem)'

// children은 검색 칸이다.
function HeroScene({ children }) {
  const visualRef = useRef(null)
  const layerRefs = useRef({})

  useEffect(() => {
    const visual = visualRef.current
    if (!visual) return
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)')
    const finePointer = window.matchMedia('(pointer: fine)')
    const narrow = window.matchMedia(SMALL_IMAGE)
    const now = { ...HERO_START }
    const aim = { ...HERO_START }
    let head = 0
    let frame = 0
    let before = 0

    // 지금 값(now)으로 네 층을 그린다
    const draw = () => {
      for (const name of HERO_LAYERS) Object.assign(layerRefs.current[name]?.style ?? {}, layerStyle(name, now, narrow.matches))
    }

    // 움직일 것이 남았을 때만 그린다(가만히 있으면 멈춘다)
    const tick = (time) => {
      const elapsed = before ? Math.min(time - before, 100) : 1000 / 60
      before = time
      now.scroll = followScroll(now.scroll, aim.scroll, elapsed)
      now.mouseX = approach(now.mouseX, aim.mouseX, 0.06, elapsed)
      now.mouseY = approach(now.mouseY, aim.mouseY, 0.06, elapsed)
      const rest = Math.max(
        Math.abs(aim.scroll - now.scroll),
        Math.abs(aim.mouseX - now.mouseX),
        Math.abs(aim.mouseY - now.mouseY),
      )
      if (rest < 0.0005) Object.assign(now, aim)
      draw()
      frame = rest < 0.0005 ? 0 : requestAnimationFrame(tick)
    }
    // 멈춰 있으면 다음 장부터 다시 그리기 시작한다
    const wake = () => {
      if (frame) return
      before = 0
      frame = requestAnimationFrame(tick)
    }

    // 배너가 머리글 줄 뒤로 얼마나 들어갔는지
    const readScroll = () => {
      const rect = visual.getBoundingClientRect()
      aim.scroll = reduced.matches ? 0 : heroProgress(head - rect.top, rect.height)
    }

    // 배너는 머리글 바로 아래에서 시작하니, 문서에서의 자리가 곧 머리글 줄이다(머리글은 메뉴 · 글꼴이 늦게 와 높이가 바뀔 수 있다).
    const fit = () => {
      head = visual.getBoundingClientRect().top + window.scrollY
      readScroll()
    }

    // 진행률이 바뀌었을 때만 다시 그린다(배너가 다 지나갔거나 움직임 줄이기를 켰으면 그대로다)
    const onScroll = () => {
      if (reduced.matches) return
      const previous = aim.scroll
      readScroll()
      if (aim.scroll !== previous || aim.scroll !== now.scroll) wake()
    }
    // 마우스를 따라 층을 조금씩 옮긴다(마우스를 쓰는 화면에서만)
    const onPointerMove = (event) => {
      if (!finePointer.matches || reduced.matches || visual.getBoundingClientRect().bottom < 0) return
      aim.mouseX = event.clientX / window.innerWidth - 0.5
      aim.mouseY = event.clientY / window.innerHeight - 0.5
      wake()
    }
    // 크기가 바뀌면 머리글 줄과 휴대폰 폭 여부를 다시 잰다
    const onResize = () => {
      fit()
      wake()
    }
    const onReducedChange = () => {
      // 설정을 켠 순간 되돌아가는 움직임도 보이지 않게 바로 바꾼다
      aim.mouseX = aim.mouseY = 0
      fit()
      Object.assign(now, aim)
      draw()
    }

    // 스크롤된 채 열렸으면(새로고침 · 뒤로 가기) 그 자리 모양에서 시작한다
    fit()
    Object.assign(now, aim)
    draw()

    // 크기를 알린 바로 그 순간에 다시 재면 사파리가 오류를 알리므로 다음 장에서 잰다
    let resizeFrame = 0
    const bodySize = new ResizeObserver(() => {
      cancelAnimationFrame(resizeFrame)
      resizeFrame = requestAnimationFrame(onResize)
    })
    bodySize.observe(document.body)
    window.addEventListener('scroll', onScroll, { passive: true })
    window.addEventListener('pointermove', onPointerMove, { passive: true })
    reduced.addEventListener('change', onReducedChange)
    return () => {
      cancelAnimationFrame(frame)
      cancelAnimationFrame(resizeFrame)
      bodySize.disconnect()
      window.removeEventListener('scroll', onScroll)
      window.removeEventListener('pointermove', onPointerMove)
      reduced.removeEventListener('change', onReducedChange)
    }
  }, [])

  return (
    <section className={styles.stage} aria-labelledby="home-title">
      <div ref={visualRef} className={styles.visual}>
        <div className={styles.scene}>
          <div className={styles.frame}>
            {HERO_LAYERS.map((name) => (
              <Layer key={name} name={name} ref={(element) => { layerRefs.current[name] = element }} />
            ))}
          </div>
        </div>
        <div className={styles.copy}>
          <h1 id="home-title">
            가고 싶은 때,
            <br />내 방식대로.
          </h1>
          <p>
            가벼운 주말부터 길게 머무는 여행까지.
            <br />내 일정에 맞는 자유여행을 찾아보세요.
          </p>
        </div>
      </div>
      <div className={styles.searchArea}>
        <div className={styles.search}>{children}</div>
      </div>
    </section>
  )
}

// 층 그림 한 장. 첫 렌더링부터 처음 모양으로 그려 움직임을 계산하기 시작할 때 그림이 튀지 않게 한다.
function Layer({ ref, name }) {
  return (
    <picture>
      <source media={SMALL_IMAGE} srcSet={`/home/hero/${name}-mobile.avif`} />
      <img
        ref={ref}
        className={styles.layer}
        style={layerStyle(name, HERO_START)}
        src={`/home/hero/${name}.avif`}
        alt=""
        width={1760}
        height={880}
        fetchPriority={name === 'sky' || name === 'mid' ? 'high' : undefined}
      />
    </picture>
  )
}

export { HeroScene }
