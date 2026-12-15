// A-31 여행자 표 · A-32 입금 내역 표
import styles from './AdminReservationDetail.module.css'

/** 키보드로도 가로로 움직일 수 있게 표를 감싼다. */
export function Table({ name, columns, className = '', children }) {
  return (
    <div className={styles.tableBox} tabIndex={0} role="region" aria-label={`${name} 표, 가로 스크롤 가능`}>
      <table className={`num ${className}`.trim()}>
        <thead><tr>{columns.map((column) => <th scope="col" key={column}>{column}</th>)}</tr></thead>
        <tbody>{children}</tbody>
      </table>
    </div>
  )
}
