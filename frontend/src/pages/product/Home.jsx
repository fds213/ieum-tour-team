// C-01 메인. 명세: docs/api/product.md 「C-01 메인」 · 상담 안내 칸: docs/api/content.md 「사이트 설정」 · 모양: docs/ui/customer.md C-01
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { getSiteSettings } from '../../api/content.js'
import { getMain } from '../../api/product.js'
import { DepartureBadge } from '../../components/DepartureBadge.jsx'
import { ErrorMessage } from '../../components/ErrorMessage.jsx'
import { PhoneText } from '../../components/PhoneText.jsx'
import { ProductImage } from '../../components/ProductImage.jsx'
import { SectionHeading } from '../../components/SectionHeading.jsx'
import { ServerStatus } from '../../components/ServerStatus.jsx'
import { formatDateOfDateTime, formatPriceOrFree, formatShortDate, formatTripLength } from '../../utils/format.js'
import { HomeCategoryShortcuts, HomeRecommendations, HomeRecommendationsSkeleton } from './HomeDiscovery.jsx'
import { HomeHero } from './HomeHero.jsx'
import styles from './Home.module.css'

/*
 * 묶음마다 따로 불러온다 — 먼저 온 묶음부터 보인다.
 *   첫 화면·검색 칸: 부르는 것 없음 · 카테고리 바로가기: GET /api/categories · 추천·곧 출발·공지: GET /api/main
 *   상담 안내: GET /api/site-settings (못 불러오면 그 칸만 뺀다)
 * GET /api/main 은 상품 영역이지만 서버에 아직 없어 api/client.js 의 MOCK_API_GROUPS('main')로 `npm run dev` 에서도 가짜 데이터다.
 * 서버에 생기면 MOCK_API_GROUPS 에서 'main' 을 지운다. 못 불러오면 그 묶음 자리에 오류 안내가 보인다.
 */

// 메인 화면
function Home() {
  return (
    <div className={styles.home}>
      <HomeHero />
      <div className={`${styles.frame} ${styles.content}`}>
        <HomeCategoryShortcuts />
        <MainSections />
        {/* 개발할 때만: 화면이 서버(backend)를 부를 수 있는지 본다 */}
        {import.meta.env.DEV && <ServerStatus />}
      </div>
    </div>
  )
}

// 추천 여행 · 곧 출발하는 여행 · 공지 요약 · 상담 안내
function MainSections() {
  // { main, settings } 또는 오류. 불러오는 중이면 둘 다 null
  const [loaded, setLoaded] = useState(null)
  const [error, setError] = useState(null)
  const [retry, setRetry] = useState(0) // 「다시 시도」를 누를 때마다 1씩 늘려 다시 부른다

  useEffect(() => {
    let ignore = false
    Promise.all([getMain(), getSiteSettings().catch(() => null)])
      .then(([main, settings]) => {
        if (ignore) return
        setLoaded({ main, settings })
        setError(null)
      })
      .catch((e) => {
        if (!ignore) setError(e)
      })
    return () => {
      ignore = true
    }
  }, [retry])

  if (error) {
    return (
      <ErrorMessage
        error={error}
        onRetry={() => {
          setError(null)
          setRetry((n) => n + 1)
        }}
      />
    )
  }
  if (!loaded) return <HomeRecommendationsSkeleton />

  const { main, settings } = loaded
  // 상담 안내 칸은 연락할 길(전화·카카오톡·입금 계좌)이 하나라도 있을 때만 — 제목만 남은 칸을 보이지 않는다
  const hasContact = Boolean(settings?.phone || settings?.kakaoChannelUrl || settings?.bankAccount)

  return (
    <>
      <HomeRecommendations products={main.featuredProducts} />

      {main.upcomingDepartures.length > 0 && (
        <section>
          <SectionHeading
            title="곧 출발하는 여행"
            description="30일 안에 출발하고 지금 신청할 수 있는 출발일"
            to="/products?sort=departure"
            linkLabel="출발일 순으로 보기"
          />
          <ul className={styles.upcomingList}>
            {main.upcomingDepartures.map((departure) => (
              <li key={departure.departureId}>
                <UpcomingCard departure={departure} />
              </li>
            ))}
          </ul>
        </section>
      )}

      <div className={styles.bottomGrid}>
        <section>
          <SectionHeading title="공지사항" to="/notices" linkLabel="더 보기" />
          {main.notices.length === 0 ? (
            <p className={styles.emptyNote}>공지가 없습니다.</p>
          ) : (
            <ul className={styles.noticeList}>
              {main.notices.map((notice) => (
                <li key={notice.id}>
                  <Link to={`/notices/${notice.id}`} className={styles.noticeLink}>
                    {notice.pinned && <span className={styles.pinned}>공지</span>}
                    <span className={styles.noticeTitle}>{notice.title}</span>
                    <span className={`${styles.noticeDate} num`}>{formatDateOfDateTime(notice.createdAt)}</span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </section>

        {hasContact && (
          <section className={styles.contact} aria-labelledby="contact-title">
            <h2 id="contact-title">상담 안내</h2>
            {settings.phone && (
              <a href={`tel:${settings.phone}`} className={`${styles.contactPhone} num`}>
                <PhoneText value={settings.phone} />
              </a>
            )}
            {settings.businessHours && <p className={styles.contactHours}>{settings.businessHours}</p>}
            {settings.kakaoChannelUrl && (
              <a href={settings.kakaoChannelUrl} target="_blank" rel="noopener noreferrer" className={styles.kakao}>
                카카오톡으로 상담하기
              </a>
            )}
            {settings.bankAccount && (
              <div className={styles.bank}>
                <p>입금 계좌</p>
                <p className={styles.bankAccount}>
                  {settings.bankAccount.bankName} {settings.bankAccount.accountNo}
                </p>
                <p>예금주 {settings.bankAccount.accountHolder}</p>
              </div>
            )}
          </section>
        )}
      </div>
    </>
  )
}

/**
 * 곧 출발하는 출발건 한 장. 누르면 상품 상세(C-04)에서 그 달·그 날·그 출발건을 고른 채로 열린다.
 * departure 는 메인 API 의 upcomingDepartures 한 줄 — 모두 예약할 수 있는 출발건이라 배지는 출발확정·모객중뿐이다.
 */
function UpcomingCard({ departure }) {
  const month = departure.departureDate.slice(0, 7)
  return (
    <Link
      to={`/products/${departure.productId}?month=${month}&date=${departure.departureDate}&departureId=${departure.departureId}`}
      className={styles.upcomingCard}
    >
      <div className={styles.upcomingImage}>
        <ProductImage src={departure.thumbnailUrl} alt={departure.productName} className={styles.upcomingPhoto} />
        <div className={styles.upcomingOverlay}>
          <span className={`${styles.upcomingDate} num`}>
            {formatShortDate(departure.departureDate)}
            {departure.startTime && <span className={styles.upcomingTime}>{departure.startTime}</span>}
          </span>
          <DepartureBadge departure={{ status: departure.status, bookable: true }} />
        </div>
      </div>
      <div className={styles.upcomingBody}>
        <p className={styles.upcomingName}>{departure.productName}</p>
        <div className={styles.upcomingMeta}>
          <span>
            {formatTripLength(departure.nights, departure.days)} · 남은 자리 <strong>{departure.remainingPax}</strong>
          </span>
          <span className={`${styles.upcomingPrice} num`}>{formatPriceOrFree(departure.adultPrice)}</span>
        </div>
      </div>
    </Link>
  )
}

export { Home }
