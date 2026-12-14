// C-01 메인 배너와 여행 검색
import styles from './HeroScene.module.css'

function HeroScene({ children }) {
  return (
    <section className={styles.stage} aria-labelledby="home-title">
      <div className={styles.visual}>
        <picture className={styles.scene}>
          <source media="(max-width: 39rem)" srcSet="/home/hero/world-landmarks-mobile.webp" />
          <img
            src="/home/hero/world-landmarks.webp"
            alt=""
            width={1760}
            height={880}
            fetchPriority="high"
          />
        </picture>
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

export { HeroScene }
