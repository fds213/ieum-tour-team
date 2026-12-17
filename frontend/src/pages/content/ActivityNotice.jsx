// C-42 체험 면책·건강 안내. 예약 신청서(C-10)에서 새 탭으로 연다.
import { Link } from 'react-router-dom'
import { usePageTitle } from '../../utils/pageTitle.js'
import styles from './Content.module.css'

// 모든 체험에 공통으로 쓰는 안내문을 보여 준다. 동의는 원래 신청서에서 받는다.
export function ActivityNotice() {
  usePageTitle('체험 면책·건강 안내')

  return (
    <article className={styles.container}>
      <header className={styles.articleHeader}>
        <h1 className={styles.title}>체험 면책·건강 안내</h1>
        <p className={styles.lead}>[가정] 모든 체험에 공통으로 쓰는 예시입니다.</p>
      </header>
      <section className={styles.terms}>
        <h2 className={styles.termsTitle}>면책 안내</h2>
        <p className={styles.lead}>
          상품 상세에 유의사항이 있다면 신청 전에 읽어 주세요.
          사고가 났을 때 누가 어디까지 책임지는지 궁금하시면 예약 전에 고객센터에 문의해 주세요.
        </p>
        <Link to="/support" className={styles.textLink}>고객센터 상담 안내 →</Link>
      </section>
      <section className={styles.termsBody}>
        <h2 className={styles.termsTitle}>건강 안내</h2>
        <p className={styles.lead}>
          체험 일정과 활동 강도를 살펴보고 참여하는 분들의 건강 상태에 맞는지 확인해 주세요.
          체험 중 몸이 불편하면 활동을 멈추고 진행자에게 알려 주세요.
        </p>
      </section>
      <footer className={styles.articleFooter}>
        신청서에서 오셨다면 이 탭을 닫고 원래 신청서에서 동의해 주세요.
      </footer>
    </article>
  )
}
