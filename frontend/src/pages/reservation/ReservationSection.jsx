// 예약 화면(C-10–C-14)이 같이 쓰는 묶음 카드와 이름표·값 줄
import styles from './Reservation.module.css'

// 예약 화면의 묶음: 제목 + (설명) + 내용. 카드 모양. className 은 화면이 더하는 모양(촘촘하게·자리 순서)
function Section({ title, description, className, children }) {
  return (
    <section className={className ? `${styles.section} ${className}` : styles.section}>
      <h2 className={styles.sectionTitle}>{title}</h2>
      {description && <p className={styles.sectionDescription}>{description}</p>}
      <div className={styles.sectionBody}>{children}</div>
    </section>
  )
}

// 이름표와 값을 한 줄씩 늘어놓는다. rows = [[이름표, 값], …]
function DefinitionList({ rows }) {
  return (
    <dl className={styles.definitions}>
      {rows.map(([label, value]) => (
        <div key={label}>
          <dt>{label}</dt>
          <dd>{value}</dd>
        </div>
      ))}
    </dl>
  )
}

export { DefinitionList, Section }
