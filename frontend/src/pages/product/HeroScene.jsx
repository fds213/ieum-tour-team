// C-01 메인의 첫 화면 그림과 글. 사진 세 층(배경 · 가운데 · 앞)이 스크롤과 마우스에 서로 다르게 움직인다.
// 화면 높이를 채운 채 잠시 붙어 있고(HeroScene.module.css의 .track), 그동안 앞 층이 크게 지나간다.
// 휴대폰 폭에서는 작은 사진이고, 사진이 지나가는 동안 층이 조금씩 다르게 움직인다.
import { useEffect, useRef } from 'react'
import { approach, copyStyle, HERO_START, layerStyle, shadeStyle } from './heroMotion.js'
import styles from './HeroScene.module.css'

// 사진 속 장소. 실제 풍경 사진이 아니므로 AI로 만든 그림이라고 함께 적는다.
const PLACE = '제주 성산 · AI로 만든 그림'

// 작은 사진으로 보이는 폭. HeroScene.module.css의 같은 폭과 함께 바꾼다.
const CARD_WIDTH = '(max-width: 39rem)'

// children은 검색 칸이다. 처음부터 사진 위에 보이고 스크롤하는 동안에도 쓸 수 있다.
function HeroScene({ children }) {
  const trackRef = useRef(null)
  const stageRef = useRef(null)
  const copyRef = useRef(null)
  const shadeRef = useRef(null)
  const bgRef = useRef(null)
  const midRef = useRef(null)
  const frontRef = useRef(null)

  useEffect(() => {
    const track = trackRef.current
    const stage = stageRef.current
    if (!track || !stage) return
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)')
    const finePointer = window.matchMedia('(pointer: fine)')
    const card = window.matchMedia(CARD_WIDTH)
    const now = { ...HERO_START }
    const aim = { ...HERO_START }
    let stick = 0
    let frame = 0
    let before = 0

    const draw = () => {
      const shape = card.matches ? 'card' : 'full'
      Object.assign(bgRef.current?.style ?? {}, layerStyle('bg', now, shape))
      Object.assign(midRef.current?.style ?? {}, layerStyle('mid', now, shape))
      Object.assign(frontRef.current?.style ?? {}, layerStyle('front', now, shape))
      Object.assign(copyRef.current?.style ?? {}, copyStyle(now, shape))
      Object.assign(shadeRef.current?.style ?? {}, shadeStyle(now, shape))
    }

    // 움직일 것이 남았을 때만 그린다(가만히 있으면 멈춘다)
    const tick = (time) => {
      const elapsed = before ? Math.min(time - before, 100) : 1000 / 60
      before = time
      now.scroll = approach(now.scroll, aim.scroll, 0.14, elapsed)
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
    const wake = () => {
      if (frame) return
      before = 0
      frame = requestAnimationFrame(tick)
    }

    const readScroll = () => {
      // 작은 사진은 사진 높이만큼 내리는 동안, 가득 찬 사진은 붙어 있는 동안
      const run = card.matches ? (copyRef.current?.offsetHeight ?? 0) : track.offsetHeight - stage.offsetHeight
      const passed = card.matches ? window.scrollY : stick - track.getBoundingClientRect().top
      aim.scroll = reduced.matches || run <= 0 ? 0 : Math.min(1, Math.max(0, passed / run))
    }

    // 첫 화면은 머리글 바로 아래에서 시작하니, 문서에서의 자리가 곧 머리글 높이다(머리글은 메뉴 · 글꼴이 늦게 와 높이가 바뀔 수 있다).
    // 무대가 화면보다 길면(낮은 창 · 글자 크게) 아래쪽 검색 칸까지 보인 뒤에 붙게 한다.
    const fit = () => {
      const head = track.getBoundingClientRect().top + window.scrollY
      track.style.setProperty('--head', `${head}px`)
      stick = Math.min(head, window.innerHeight - stage.offsetHeight)
      track.style.setProperty('--stick', `${stick}px`)
      readScroll()
    }

    const onScroll = () => {
      readScroll()
      wake()
    }
    const onPointerMove = (event) => {
      if (!finePointer.matches || reduced.matches || card.matches || track.getBoundingClientRect().bottom < 0) return
      aim.mouseX = event.clientX / window.innerWidth - 0.5
      aim.mouseY = event.clientY / window.innerHeight - 0.5
      wake()
    }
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

    // 크기를 알린 바로 그 순간에 높이를 다시 바꾸면 사파리가 오류를 알리므로 다음 장에서 맞춘다
    let resizeFrame = 0
    const bodySize = new ResizeObserver(() => {
      cancelAnimationFrame(resizeFrame)
      resizeFrame = requestAnimationFrame(onResize)
    })
    bodySize.observe(document.body)
    window.addEventListener('resize', onResize)
    window.addEventListener('scroll', onScroll, { passive: true })
    window.addEventListener('pointermove', onPointerMove, { passive: true })
    reduced.addEventListener('change', onReducedChange)
    return () => {
      cancelAnimationFrame(frame)
      cancelAnimationFrame(resizeFrame)
      bodySize.disconnect()
      window.removeEventListener('resize', onResize)
      window.removeEventListener('scroll', onScroll)
      window.removeEventListener('pointermove', onPointerMove)
      reduced.removeEventListener('change', onReducedChange)
    }
  }, [])

  return (
    <div ref={trackRef} className={styles.track}>
      <section ref={stageRef} className={styles.stage} aria-labelledby="home-title">
        {/* 글은 가운데 층과 앞 층 사이에 있다 */}
        <div className={`${styles.scene} ${styles.behind}`}>
          <Layer ref={bgRef} name="bg" />
          <Layer ref={midRef} name="mid" />
          <div ref={shadeRef} className={styles.shade} />
        </div>
        <div ref={copyRef} className={styles.copy}>
          <h1 id="home-title">
            가고 싶은 때,
            <br />내 방식대로.
          </h1>
          <p>
            가벼운 주말부터 길게 머무는 여행까지.
            <br />내 일정에 맞는 자유여행을 찾아보세요.
          </p>
        </div>
        <div className={`${styles.scene} ${styles.ahead}`}>
          <Layer ref={frontRef} name="front" />
        </div>
        <span className={styles.place}>{PLACE}</span>
        <div className={styles.search}>{children}</div>
      </section>
    </div>
  )
}

// 첫 렌더링부터 처음 모양으로 그려 움직임을 계산하기 시작할 때 사진이 튀지 않게 한다.
function Layer({ ref, name }) {
  return (
    <picture>
      <source media={CARD_WIDTH} srcSet={`/home/hero/${name}-1600.avif`} />
      <img
        ref={ref}
        className={`${styles.layer} ${styles[name]}`}
        style={layerStyle(name, HERO_START, 'full')}
        src={`/home/hero/${name}-2400.avif`}
        alt=""
        fetchPriority={name === 'bg' ? 'high' : undefined}
      />
    </picture>
  )
}

export { HeroScene }
