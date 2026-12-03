// C-32 상담 안내(1:1 상담 — 카카오톡 채널). 사이트 설정: docs/api/content.md 「C-50, C-51 사이트 설정」 · 모양: docs/ui/customer.md C-32
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { getSiteSettings } from '../../api/content.js'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { Loading } from '../../components/Loading.jsx'
import { PhoneText } from '../../components/PhoneText.jsx'
import { usePageTitle } from '../../utils/pageTitle.js'
import styles from './Content.module.css'

/*
 * 사이트에 문의 게시판을 두지 않고 카카오톡 채널 상담으로 연결한다(따로 API 가 없다 — 사이트 설정의 kakaoChannelUrl).
 * 채널 주소가 비어 있으면 전화·이메일 안내만 보인다 [가정: 채널을 연 뒤 주소를 넣는다].
 */

// 상담 안내 화면
function Support() {
  usePageTitle('상담 안내')
  const [settings, setSettings] = useState(null)
  const [error, setError] = useState(null)
  const [retry, setRetry] = useState(0)

  useEffect(() => {
    let ignore = false
    getSiteSettings()
      .then((data) => {
        if (ignore) return
        setSettings(data)
        setError(null)
      })
      .catch((e) => {
        if (!ignore) setError(e)
      })
    return () => {
      ignore = true
    }
  }, [retry])

  return (
    <div className={`${styles.container} ${styles.narrow}`}>
      <h1 className={styles.title}>상담 안내</h1>
      <p className={styles.lead}>예약과 여행에 대해 궁금한 점을 담당자에게 물어보세요.</p>
      {error ? (
        <ErrorMessage
          error={error}
          onRetry={() => {
            setError(null)
            setRetry((n) => n + 1)
          }}
        />
      ) : !settings ? (
        <Loading />
      ) : (
        <SupportBody settings={settings} />
      )}
    </div>
  )
}

// 카카오톡 상담 · 전화·이메일 · FAQ 안내. 연락처가 하나도 없으면 그렇다고 알린다
function SupportBody({ settings }) {
  const hasPhoneOrEmail = Boolean(settings.phone || settings.email)
  return (
    <div className={styles.supportBody}>
      {/* 연락처가 하나도 등록되지 않았으면(관리자 화면 A-49) 빈 화면 대신 그렇다고 알린다 */}
      {!settings.kakaoChannelUrl && !hasPhoneOrEmail && (
        <p className={styles.cardEmpty}>상담 연락처를 준비하고 있습니다.</p>
      )}

      {settings.kakaoChannelUrl && (
        <section className={styles.card}>
          <h2 className={styles.cardTitle}>카카오톡으로 상담하기</h2>
          <p className={styles.cardText}>채널을 추가하고 편한 시간에 남겨 주시면 순서대로 답해 드립니다.</p>
          <a href={settings.kakaoChannelUrl} target="_blank" rel="noopener noreferrer" className={styles.kakao}>
            카카오톡 상담 열기
          </a>
        </section>
      )}

      {hasPhoneOrEmail && (
        <section className={styles.card}>
          <h2 className={styles.cardTitle}>{settings.kakaoChannelUrl ? '전화·이메일' : '전화로 상담하기'}</h2>
          {settings.phone && (
            // 휴대폰에서 누르면 전화가 걸린다
            <a href={`tel:${settings.phone}`} className={`${styles.phone} num`}>
              <PhoneText value={settings.phone} />
            </a>
          )}
          {settings.businessHours && <p className={styles.cardText}>{settings.businessHours}</p>}
          {settings.email && <p className={styles.email}>{settings.email}</p>}
        </section>
      )}

      <p className={styles.faqHint}>
        먼저 <Link to="/faq">자주 묻는 질문</Link>에서 답을 찾아볼 수 있습니다.
      </p>
    </div>
  )
}

export { Support }
