import { Component } from 'react'
import styles from './Message.module.css'

/**
 * 화면을 그리다 실패했을 때(코드 오류로 화면이 깨짐) 흰 화면 대신 안내와 「다시 시도」를 보인다.
 * 고객 틀(CustomerLayout)이 본문(Outlet)을 감싼다 — 머리글·바닥글은 그대로 남는다.
 * 서버 호출 실패는 여기까지 오지 않는다. 화면마다 ErrorMessage 로 보인다.
 * resetKey(주소)가 바뀌면 안내를 지우고 새 화면을 그린다. 오류를 잡는 부품은 아직 class 로만 만들 수 있다(React).
 */
class PageErrorBoundary extends Component {
  state = { error: null }

  // 아래 화면이 그리다 던진 오류를 받아 안내로 바꾼다
  static getDerivedStateFromError(error) {
    return { error }
  }

  // 오류 내용을 개발자 도구 콘솔에 남긴다
  componentDidCatch(error, info) {
    console.error(error, info.componentStack)
  }

  // 다른 주소로 가면 안내를 지운다
  componentDidUpdate(prevProps) {
    if (this.state.error && prevProps.resetKey !== this.props.resetKey) this.setState({ error: null })
  }

  // 안내 또는 원래 화면
  render() {
    if (!this.state.error) return this.props.children
    return (
      <div className={styles.box} role="alert">
        <h1 className={styles.title}>화면을 불러오지 못했습니다</h1>
        <p className={styles.text}>잠시 후 다시 시도해 주세요. 계속되면 상담 전화로 알려 주세요.</p>
        <div className={styles.actions}>
          <button type="button" className={styles.button} onClick={() => this.setState({ error: null })}>
            다시 시도
          </button>
        </div>
      </div>
    )
  }
}

export { PageErrorBoundary }
