// C-01 A안 검토용 상품과 생성 사진. dev:mock 상품에서만 사용한다.
const freeDomestic = `제주|월정리 바다와 제주 스테이|2|129|0
부산|광안리 오션뷰 주말여행|1|119|1
강릉|안목 커피거리 바다 스테이|1|89|2
전주|한옥마을 하룻밤|1|109|3
여수|섬과 바다를 잇는 여수 2일|1|139|4
서울|북촌·서촌 골목 스테이|1|99|5
경주|황리단길과 월정교 야경|1|105|6
제주|성산 일출과 동쪽 제주|2|159|7
제주|애월 노을과 서쪽 카페 여행|2|175
제주|서귀포 올레길과 폭포 산책|2|149
제주|제주 숲길과 조용한 독채|2|219
부산|해운대 해변 열차와 마린시티|2|169
부산|영도 흰여울 문화마을 산책|1|89
부산|남포동과 국제시장 맛집 여행|1|95
강릉|경포호 자전거와 바다 산책|1|108
강릉|정동진 일출 기차여행|1|115
전주|전주 객리단길과 전통시장|1|93
전주|덕진공원과 전주 미식 테마 여행|1|109
여수|오동도 산책과 돌산 바다 숙소|2|179
여수|향일암 일출과 포구 스테이|1|119
서울|성수 카페와 서울숲 주말|1|125
서울|한강과 망원동 골목여행|1|85
경주|불국사와 보문호 자전거|2|165
경주|대릉원 돌담길과 한옥 숙소|1|109
화성|제부도 바닷길과 궁평항 노을 1박 2일|1|95
속초|속초 중앙시장과 아바이마을|1|99
인천|개항장 골목과 월미도 산책|1|89
대전|소제동 산책과 대전 미식|1|79`

const freeOverseas = `후쿠오카|후쿠오카 골목과 온천 스테이|2|329|8
오사카|오사카 난바 주말 자유여행|3|429|9
타이베이|지우펀 야경과 타이베이 산책|3|469|10
다낭|다낭 미케비치 리조트|3|459|11
오키나와|푸른 바다를 따라 오키나와 4일|3|569|12
홍콩|홍콩 하버뷰 시티브레이크|2|489|13
하노이|하노이 커피와 구시가지 스테이|3|419|14
삿포로|삿포로 눈길과 온천 여행|3|589|15
후쿠오카|하카타 미식과 모모치 해변|2|339
후쿠오카|다자이후 반나절과 텐진 쇼핑|3|415
오사카|교토 한나절과 우메다 스테이|3|489
오사카|오사카 카페와 고베 항구 산책|4|525
타이베이|디화제 골목과 단수이 노을|3|429
타이베이|베이터우 온천과 야시장 투어|3|509
다낭|호이안 등불과 다낭 풀빌라 허니문|4|589
다낭|다낭 해변에서 쉬는 3일|2|369
오키나와|나하 시장과 섬 드라이브|4|659
오키나와|차탄 선셋과 해안 리조트|3|599
홍콩|센트럴 카페와 빅토리아 피크|3|565
하노이|호안끼엠 호수와 하노이 미식|2|379
삿포로|오타루 운하와 삿포로 야경|4|675
도쿄|도쿄 시부야와 다이칸야마|3|509
도쿄|도쿄 미술관과 기치조지 산책|3|539
방콕|차오프라야 강변 부티크 호텔|3|459
방콕|아리 카페와 방콕 야시장|4|509
싱가포르|마리나베이와 티옹바루 산책|3|749
싱가포르|가든스 바이 더 베이 주말|2|689`

const packages = `화성|전곡항과 제부도 바닷길 1박 2일|1|69
제주|우도·성산 동부 제주 3일|2|319
제주|제주 중문 골프와 오설록 3일|2|349
서울|고궁·북촌 해설과 한옥 2일|1|159
강릉|정동진·주문진 동해 일주|1|169
경주|신라 유적과 황리단길 2일|1|159
후쿠오카|후쿠오카·유후인 온천 3일|2|649
오사카|오사카·교토 핵심 일정 4일|3|799
타이베이|타이베이·예류·지우펀 4일|3|699
다낭|다낭·호이안 리조트와 바나힐|3|739
오키나와|오키나와 북부와 나하 4일|3|829
홍콩|홍콩·마카오 시티투어 4일|3|849`

const experiences = `화성|전곡항 선셋 요트|0|45|16
제주|제주 바다 패들보드|0|39|17
서울|성수 도자기 원데이 클래스|0|48|18
전주|한옥에서 즐기는 전통 차|0|28|19
양양|양양 초보 서핑 클래스|0|55|20
서울|서울 고궁 야간 산책|0|32|21
강원|강원 숲길 가이드 트레킹|0|36|22
강원|산 위에서 만나는 별 관측|0|42|23
부산|광안리 해 질 무렵 해변 산책|0|22|1`

const photoByPlace = {
  제주: 0, 부산: 1, 강릉: 2, 전주: 3, 여수: 4, 서울: 5, 경주: 6, 화성: 16, 속초: 2,
  인천: 4, 대전: 5, 광주: 3, 후쿠오카: 8, 오사카: 9, 타이베이: 10, 다낭: 11, 오키나와: 12,
  홍콩: 13, 하노이: 14, 삿포로: 15, 도쿄: 9, 방콕: 14, 싱가포르: 13, 양양: 20, 강원: 22,
}
const regionIds = {
  화성: 11, 제주: 12, 서울: 13, 강릉: 14, 속초: 14, 부산: 15, 전주: 15, 여수: 15,
  경주: 15, 인천: 13, 대전: 15, 광주: 15, 후쿠오카: 21, 오사카: 21, 오키나와: 21,
  삿포로: 21, 도쿄: 21, 다낭: 22, 하노이: 22, 방콕: 22, 싱가포르: 22, 타이베이: 26, 홍콩: 27,
}

// 화성 숙박 예시의 이틀 일정. 요트 등 당일 체험에는 적용하지 않는다.
function hwaseongStay(type) {
  const first = type === 'FREE' ? '제부도 바닷길과 해안 산책' : '전곡항 마리나와 제부도 바닷길'
  return [
    { dayNo: 1, title: first, contentHtml: '<p>화성 해안을 둘러본 뒤 숙소에 체크인합니다.</p>',
      hotel: '화성 숙소', mealBreakfast: null, mealLunch: null, mealDinner: null },
    { dayNo: 2, title: '궁평항 산책과 귀가', contentHtml: '<p>숙소에서 나와 궁평항을 둘러본 뒤 귀가합니다.</p>',
      hotel: null, mealBreakfast: null, mealLunch: null, mealDinner: null },
  ]
}

const originalPhoto = [16, 16, 7, 0, 5, 22, 9, 11, 22, 15]

// 기본 설치 예시의 대표 이미지(서버 예시 파일)에만 같은 생성 사진의 화면 쪽 파일을 연결한다 — 서버 없이도 보이게.
export function sampleProductImage(productId, url) {
  const index = originalPhoto[productId - 1]
  if (index === undefined || !url) return url
  const paths = ['svg', 'webp'].map((type) => `/dev-images/${productId}-0.${type}`)
  return paths.some((path) => [path, `http://localhost:8080${path}`].includes(url)) ? homePhoto(index) : url
}

export const HOME_MOCK_CATEGORIES = [
  [1, 15, '남부'], [2, 26, '대만'], [2, 27, '홍콩'],
].map(([parentId, id, name], index) => ({ parentId, id, name, displayOrder: parentId === 1 ? 5 : 10 + index, visible: true }))

// 생성 여행지 사진을 Vite 정적 경로로 읽는다.
export function homePhoto(index) {
  return `/home/a/card-${String(index + 1).padStart(2, '0')}.webp`
}

// 원래 열 개 예시 상품을 포함한 전체 수량은 자유여행 56, 패키지 20, 체험 10개다.
export function homeMockProducts() {
  let id = 1000
  return [
    [freeDomestic, 'FREE', 'DOMESTIC', 0],
    [freeOverseas, 'FREE', 'OVERSEAS', 1],
    [packages, 'PACKAGE', null, 0],
    [experiences, 'ACTIVITY', 'DOMESTIC', 0],
  ].flatMap(([records, type, region, offset]) => records.split('\n').map((record, index) => {
    const [place, name, nightsText, priceText, photoText] = record.split('|')
    const nights = Number(nightsText)
    const amount = Number(priceText) * 1000
    const categoryId = type === 'ACTIVITY' ? 3 : regionIds[place]
    const overseas = region === 'OVERSEAS' || [21, 22, 26, 27].includes(categoryId)
    const flight = overseas || (place === '제주' && type !== 'ACTIVITY')
    const isExperience = type === 'ACTIVITY'
    const trip = type === 'FREE' && index > 7 && index % 5 === 0 ? 'oneway' : 'round'
    const departurePlace = isExperience ? '현지 집결' : index % 4 === 1 ? '부산' : index % 9 === 3 && overseas ? '제주' : '서울·수도권'
    const photo = photoText === undefined ? photoByPlace[place] : Number(photoText)
    id += 1
    return {
      id, productCode: `HOME-${id}`, categoryId, name,
      summary: `${place} 여행`, productType: type, regionType: overseas ? 'OVERSEAS' : 'DOMESTIC', countryRegion: place,
      nights, days: nights + 1, defaultMinPax: 1, defaultMaxPax: 18,
      depositType: 'RATE', depositAmount: null, depositRate: 30, balanceDueDays: 2,
      highlightsHtml: null, detailHtml: '<p>개발 화면에서 탐색과 예약 흐름을 확인하는 예시 상품입니다.</p>',
      includedHtml: null, excludedHtml: null, noticeHtml: null, cancelPolicyHtml: null,
      status: 'ON_SALE', visible: true, displayOrder: type === 'FREE' ? index * 2 + offset : isExperience ? 100 + index : 200 + index,
      images: [{ imageType: 'THUMBNAIL', fileUrl: homePhoto(photo), altText: `${place} 여행지 이미지` }],
      itineraries: place === '화성' && !isExperience ? hwaseongStay(type) : [],
      plan: {
        weekdays: [1, 3, 5, 6], startTimes: [null], maxPax: 18, departurePlace,
        deadlineDaysBefore: 2, peak: true, weekendExtra: true, flightInfo: flight ? '예시 항공편' : null,
        startOffset: type === 'FREE' && index % 4 < 2 ? 32 : 3,
        trip,
        seatClasses: flight ? ['economy', ...(index % 2 ? ['business'] : ['premium'])] : [],
        prices: [
          { ageType: 'ADULT', price: amount, ageRuleText: '만 12세 이상' },
          { ageType: 'CHILD', price: Math.round(amount * .75 / 1000) * 1000, ageRuleText: '만 2세 이상 12세 미만' },
          { ageType: 'INFANT', price: 0, ageRuleText: '만 2세 미만' },
        ],
      },
    }
  }))
}
