import styles from './PhoneText.module.css'

/**
 * 전화번호를 되도록 번호 안에서 줄을 바꾸지 않고 보인다 — 「031-」 다음 줄에 「000-0000」 처럼 끊기지 않게.
 * 번호마다 한 덩어리(inline-block)로 둔다. 줄에 남은 자리가 모자라면 덩어리째 다음 줄로 가고,
 * 번호 하나가 칸보다 넓을 때만(글자를 크게 키운 좁은 화면) 그 안에서 줄을 바꾼다.
 * 띄어 쓴 곳에서 나눈다 — 명세상 번호는 하나지만(docs/api/content.md 사이트 설정 phone) 여러 개가 와도 버티게.
 */
function PhoneText({ value }) {
  return value.split(/(\s+)/).map((part, i) =>
    part.trim() ? (
      <span key={i} className={styles.part}>
        {part}
      </span>
    ) : (
      part
    ),
  )
}

export { PhoneText }
