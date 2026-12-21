import { samePhotos } from '../api/productImageSnapshot.js'
import { ApiError } from '../api/client.js'
import { PRODUCT_STATUS_MOVES } from '../api/productStatus.js'
import { isSingleRoomOptionPrice } from '../api/productOption.js'
import { addDays, dayOfWeek, isDate, koreaIso, koreaToday } from '../utils/dates.js'
import { noticeListMock } from './content.js'
import { homeMockProducts, sampleProductImage, HOME_MOCK_CATEGORIES } from './homepageProducts.js'

/*
 * 상품 영역의 가짜 데이터. 서버가 없을 때 src/api/product.js 의 함수가 이 값을 돌려준다.
 *
 * - 번호·값은 서버 예시 데이터(db/02_product_sample.sql)와 같다. 그래서 서버를 붙여도 화면에 보이는 것이 같다.
 *   예시 데이터를 고치면 이 파일도 같이 고친다.
 * - 출발건은 오늘(한국 날짜)부터 120일 치를 SQL 과 같은 규칙(makeDeparture)으로 만든다 → 언제 열어도 출발일이 있다.
 *   서버 DB 는 DB 를 만든 날부터 120일 치라서, DB 를 오래 쓰면 마지막 달 근처가 조금 다를 수 있다.
 * - "보이는 상품·예약할 수 있는 출발건·최저가" 같은 서버 규칙(docs/api/product.md 1장)을 흉내 낸다.
 *   이 파일과 명세가 다르면 명세가 맞다.
 * - 함수의 now 는 "지금"이다. 시험할 때 날짜를 고정하려고 받는다. 화면에서는 넘기지 않는다.
 */

// ── 카테고리 (erd.md CATEGORY) ──────────────────────────────────

const SAMPLE_CATEGORIES = [
  { id: 1, parentId: null, name: '국내여행', displayOrder: 1, visible: true },
  { id: 2, parentId: null, name: '해외여행', displayOrder: 2, visible: true },
  { id: 3, parentId: 1, name: '체험', displayOrder: 6, visible: true },
  { id: 11, parentId: 1, name: '화성', displayOrder: 1, visible: true },
  { id: 12, parentId: 1, name: '제주', displayOrder: 2, visible: true },
  { id: 13, parentId: 1, name: '서울', displayOrder: 3, visible: true },
  { id: 14, parentId: 1, name: '강원도', displayOrder: 4, visible: true },
  { id: 21, parentId: 2, name: '일본', displayOrder: 1, visible: true },
  { id: 22, parentId: 2, name: '동남아', displayOrder: 2, visible: true },
  { id: 23, parentId: 2, name: '몽골', displayOrder: 3, visible: true },
  ...HOME_MOCK_CATEGORIES,
]

// A-16에서 고친 카테고리는 이번 브라우저 탭에 보관한다(상품과 같은 방식). 고객 메뉴·상품 목록도 이 값을 본다
const CATEGORY_STORE_KEY = 'ieum-admin-category-mock-v1'
const CATEGORIES = loadMockCategories()

// ── 상품 (erd.md TRAVEL_PRODUCT·PRODUCT_IMAGE·PRODUCT_ITINERARY) ──

const CANCEL_DOMESTIC =
  '<p>(예시) 국내여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 5일 전까지 알리면: 전액 환불</li><li>2일 전까지: 여행요금의 10% 공제</li><li>1일 전까지: 20% 공제</li><li>당일: 30% 공제</li></ul>'
const CANCEL_OVERSEAS =
  '<p>(예시) 국외여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 30일 전까지 알리면: 계약금 환불</li><li>20일 전까지: 여행요금의 10% 배상</li><li>10일 전까지: 15% 배상</li><li>8일 전까지: 20% 배상</li><li>1일 전까지: 30% 배상</li><li>당일: 50% 배상</li></ul><p>항공권 발권 뒤에는 항공사 규정에 따른 수수료가 더해질 수 있습니다.</p>'

/** 연령 구분의 기본 나이 기준. 상품마다 다르면 그 상품의 가격에 따로 적는다 */
const ADULT_12 = '만 12세 이상'
const CHILD_2_12 = '만 2세 이상 12세 미만'
const INFANT_2 = '만 2세 미만'

/** 마지막으로 고친 시각(관리자 목록). 서버는 DB 를 만든 시각이라 PC 마다 다르다 */
const UPDATED_AT = '2026-12-01T09:00:00+09:00'

/** 상품 그림. 서버가 내보내는 예시 사진(backend/src/main/resources/static/dev-images, db/21_product_photos_values_sample.sql 과 같은 값) — 서버(8080)가 켜져 있어야 보인다 */
function images(productId, altTexts) {
  return altTexts.map((altText, i) => ({
    imageType: i === 0 ? 'THUMBNAIL' : 'GALLERY',
    fileUrl: `http://localhost:8080/dev-images/${productId}-${i}.webp`,
    altText,
  }))
}

/** 하루 일정. meals = [아침, 점심, 저녁] */
function day(dayNo, title, contentHtml, hotel, [mealBreakfast, mealLunch, mealDinner]) {
  return { dayNo, title, contentHtml, hotel, mealBreakfast, mealLunch, mealDinner }
}

/** 출발건의 연령별 기본 1인 가격 */
function price(ageType, amount, ageRuleText) {
  return { ageType, price: amount, ageRuleText }
}

/*
 * plan: 출발건을 만드는 규칙(실제로는 관리자가 출발일을 등록한다 — A-21, A-22).
 *   weekdays: 출발 요일(0 = 일요일) · startTimes: 회차 시작 시각(회차가 없으면 [null]) · maxPax: 정원
 *   deadlineDaysBefore: 출발 며칠 전 18:00에 마감하나(null 이면 마감일시 없음 — 출발일 전날까지)
 *   peak: 12/20–1/3 출발이면 15% 더함 · weekendExtra: 금·토 출발이면 10% 더함 · prices: 기본 가격
 */
const SAMPLE_PRODUCTS = [
  {
    id: 1,
    productCode: 'HS-001',
    categoryId: 11,
    name: '제부도 바닷길과 서해 낙조 1박 2일',
    summary: '제부도 바닷길과 궁평항 해넘이를 즐기고 화성에서 하룻밤',
    productType: 'PACKAGE',
    regionType: 'DOMESTIC',
    countryRegion: '경기 화성 서신면',
    nights: 1,
    days: 2,
    defaultMinPax: 10,
    defaultMaxPax: 40,
    depositType: 'FIXED',
    depositAmount: 20000,
    depositRate: null,
    balanceDueDays: 3,
    highlightsHtml:
      '<ul><li>물때에 맞춰 건너는 제부도 바닷길</li><li>제부도 해안 데크길과 빨간 등대</li><li>궁평항 해넘이</li></ul>',
    detailHtml:
      '<p>제부도와 궁평항을 둘러보고 화성에서 하룻밤 묵는 여행입니다. 바닷길이 열리는 시간에 맞춰 일정을 짭니다.</p><p>물때에 따라 일정 순서가 바뀔 수 있습니다.</p>',
    includedHtml: '<ul><li>전용 버스</li><li>숙박 1박</li><li>첫날 점심 (바지락 칼국수)</li><li>여행자 보험</li></ul>',
    excludedHtml: '<ul><li>저녁 식사</li><li>개인 경비</li></ul>',
    noticeHtml: '<h4>모이는 곳</h4><p>화성시청 정문 앞, 오전 8시 30분</p><h4>준비물</h4><p>바람막이, 편한 신발</p>',
    cancelPolicyHtml: CANCEL_DOMESTIC,
    status: 'ON_SALE',
    visible: true,
    displayOrder: 3,
    images: images(1, ['제부도 바닷길', '제부도 해안 데크길', '궁평항 해넘이']),
    itineraries: [
      day(
        1,
        '화성시청 → 제부도 → 궁평항 → 숙소',
        '<ul><li>08:30 화성시청 출발</li><li>10:00 제부도 바닷길 건너기</li><li>12:00 점심</li><li>14:00 해안 데크길 산책</li><li>17:00 궁평항 해넘이</li><li>19:30 숙소 체크인</li></ul>',
        '화성 숙소',
        ['불포함', '바지락 칼국수', '불포함'],
      ),
      day(2, '화성 숙소 → 궁평항 → 화성시청',
        '<ul><li>09:30 숙소 체크아웃</li><li>10:30 궁평항 산책</li><li>13:00 화성시청 도착</li></ul>',
        null, ['불포함', '불포함', '불포함']),
    ],
    plan: {
      weekdays: [0, 3, 6],
      startTimes: [null],
      maxPax: 40,
      departurePlace: '화성시청',
      flightInfo: null,
      deadlineDaysBefore: 1,
      peak: false,
      weekendExtra: false,
      prices: [price('ADULT', 59000, ADULT_12), price('CHILD', 49000, CHILD_2_12), price('INFANT', 0, INFANT_2)],
    },
  },
  {
    id: 2,
    productCode: 'HS-002',
    categoryId: 3,
    name: '전곡항 요트 타고 서해 바다 체험',
    summary: '전곡항 마리나에서 요트로 1시간 30분, 바다 위에서 보는 화성',
    productType: 'ACTIVITY',
    regionType: 'DOMESTIC',
    countryRegion: '경기 화성 전곡항',
    nights: 0,
    days: 1,
    defaultMinPax: 2,
    defaultMaxPax: 12,
    depositType: 'RATE',
    depositAmount: null,
    depositRate: 30,
    balanceDueDays: 1,
    highlightsHtml: '<ul><li>하루 12명 정원의 세일링 요트</li><li>선장님이 들려주는 서해 이야기</li></ul>',
    detailHtml: '<p>전곡항 마리나에서 출발해 누에섬 앞바다까지 다녀오는 요트 체험입니다. 날짜를 골라 신청합니다.</p>',
    includedHtml: '<ul><li>요트 승선</li><li>구명조끼</li><li>음료 1잔</li></ul>',
    excludedHtml: '<ul><li>교통편 (전곡항까지 각자 오셔야 합니다)</li></ul>',
    noticeHtml:
      '<h4>모이는 곳</h4><p>전곡항 마리나 매표소 앞</p><h4>나이</h4><p>만 7세 미만은 탈 수 없습니다.</p><h4>날씨</h4><p>풍랑 특보가 나면 전액 환불합니다.</p>',
    cancelPolicyHtml: CANCEL_DOMESTIC,
    status: 'ON_SALE',
    visible: true,
    displayOrder: 125,
    images: images(2, ['전곡항 요트', '누에섬 앞바다', '전곡항 요트 마리나']),
    itineraries: [
      day(
        1,
        '전곡항 마리나 → 누에섬 앞바다 → 전곡항',
        '<p>요트 승선 1시간 30분. 집결 시각은 예약 확정 후 안내합니다.</p>',
        null,
        [null, null, null],
      ),
    ],
    plan: {
      weekdays: [0, 5, 6],
      startTimes: [null],
      maxPax: 12,
      departurePlace: '전곡항 마리나',
      flightInfo: null,
      deadlineDaysBefore: null,
      peak: false,
      weekendExtra: false,
      prices: [price('ADULT', 45000, '만 13세 이상'), price('CHILD', 35000, '만 7세 이상 13세 미만')],
    },
  },
  {
    id: 3,
    productCode: 'JJ-001',
    adminSingleRoomOption: { optionId: 12, name: '1인실 추가', price: 50_000, visible: true },
    categoryId: 12,
    name: '제주 동쪽 오름과 우도 3일',
    summary: '다랑쉬오름 일출, 우도 자전거, 성산 해녀의 집까지',
    productType: 'PACKAGE',
    regionType: 'DOMESTIC',
    countryRegion: '제주 동부',
    nights: 2,
    days: 3,
    defaultMinPax: 6,
    defaultMaxPax: 20,
    depositType: 'FIXED',
    depositAmount: 100000,
    depositRate: null,
    balanceDueDays: 14,
    highlightsHtml:
      '<ul><li>다랑쉬오름에서 맞는 일출</li><li>우도 해안도로 자전거 한 바퀴</li><li>성산 해녀의 집 점심</li></ul>',
    detailHtml: '<p>제주 동쪽의 오름과 바다를 천천히 걷는 3일입니다. 하루 걷는 거리는 6km 안팎입니다.</p>',
    includedHtml:
      '<ul><li>왕복 항공 (김포–제주)</li><li>숙박 2박 (2인 1실)</li><li>일정표의 식사</li><li>전용 차량·가이드</li></ul>',
    excludedHtml: '<ul><li>1인실 추가 요금</li><li>개인 경비</li></ul>',
    noticeHtml:
      '<h4>준비물</h4><p>편한 운동화, 얇은 겉옷 여러 벌</p><h4>미팅 장소</h4><p>김포공항 국내선 2층 3번 출구 앞, 출발 1시간 전</p>',
    cancelPolicyHtml: CANCEL_DOMESTIC,
    status: 'ON_SALE',
    visible: true,
    displayOrder: 1,
    images: images(3, ['다랑쉬오름 능선', '우도 해안도로', '성산일출봉']),
    itineraries: [
      day(
        1,
        '김포 → 제주, 성산',
        '<p>제주 도착 후 성산일출봉에 오르고 섭지코지를 걷습니다.</p>',
        '성산 바다호텔 또는 동급',
        ['불포함', '고기국수', '흑돼지 구이'],
      ),
      day(2, '우도', '<p>배로 우도에 들어가 해안도로를 자전거로 돕니다.</p>', '성산 바다호텔 또는 동급', [
        '호텔식',
        '해녀의 집',
        '자유식',
      ]),
      day(3, '다랑쉬오름 → 제주 → 김포', '<p>새벽에 다랑쉬오름에서 일출을 보고 공항으로 갑니다.</p>', null, [
        '도시락',
        '자유식',
        '불포함',
      ]),
    ],
    plan: {
      weekdays: [1, 4],
      startTimes: [null],
      maxPax: 20,
      departurePlace: '김포',
      flightInfo: '가는 편 07:30 김포 출발 · 오는 편 19:40 제주 출발',
      deadlineDaysBefore: 3,
      peak: true,
      weekendExtra: false,
      prices: [price('ADULT', 489000, ADULT_12), price('CHILD', 449000, CHILD_2_12), price('INFANT', 50000, INFANT_2)],
    },
  },
  {
    id: 4,
    productCode: 'JJ-002',
    categoryId: 12,
    name: '제주 올레 7·8코스 걷기 4일',
    summary: '외돌개에서 대평포구까지, 서귀포 바닷길을 사흘에 나눠 걷는다',
    productType: 'PACKAGE',
    regionType: 'DOMESTIC',
    countryRegion: '제주 서귀포',
    nights: 3,
    days: 4,
    defaultMinPax: 6,
    defaultMaxPax: 16,
    depositType: 'FIXED',
    depositAmount: 150000,
    depositRate: null,
    balanceDueDays: 14,
    highlightsHtml: '<ul><li>올레 7코스 외돌개 길</li><li>대평포구 박수기정</li></ul>',
    detailHtml: '<p>하루 10–15km를 걷습니다. 걷기에 익숙한 분께 맞습니다.</p>',
    includedHtml: '<ul><li>왕복 항공</li><li>숙박 3박</li><li>짐 옮기기</li></ul>',
    excludedHtml: '<ul><li>점심·저녁</li></ul>',
    noticeHtml: '<p>만 7세 미만은 신청할 수 없습니다.</p>',
    cancelPolicyHtml: CANCEL_DOMESTIC,
    status: 'ON_SALE',
    visible: true,
    displayOrder: 9,
    images: images(4, ['외돌개', '박수기정', '올레 해안 숲길']),
    itineraries: [
      day(1, '김포 → 제주, 서귀포', '<p>서귀포 숙소에 짐을 풀고 이중섭 거리를 걷습니다.</p>', '서귀포 게스트하우스', [
        null,
        null,
        null,
      ]),
      day(2, '올레 7코스', null, '서귀포 게스트하우스', ['포함', null, null]),
      day(3, '올레 8코스', null, '중문 숙소', ['포함', null, null]),
      day(4, '제주 → 김포', null, null, ['포함', null, null]),
    ],
    plan: {
      weekdays: [2],
      startTimes: [null],
      maxPax: 16,
      departurePlace: '김포',
      flightInfo: '가는 편 08:10 김포 출발 · 오는 편 18:20 제주 출발',
      deadlineDaysBefore: 5,
      peak: true,
      weekendExtra: false,
      prices: [price('ADULT', 620000, ADULT_12), price('CHILD', 590000, '만 7세 이상 12세 미만')],
    },
  },
  {
    id: 5,
    productCode: 'SE-001',
    categoryId: 13,
    name: '서울 궁궐 산책과 북촌 한옥 1박 2일',
    summary: '경복궁·창덕궁 후원을 해설과 함께 걷고, 한옥에서 하룻밤',
    productType: 'PACKAGE',
    regionType: 'DOMESTIC',
    countryRegion: '서울 종로',
    nights: 1,
    days: 2,
    defaultMinPax: 6,
    defaultMaxPax: 25,
    depositType: 'FIXED',
    depositAmount: 50000,
    depositRate: null,
    balanceDueDays: 7,
    highlightsHtml: '<ul><li>창덕궁 후원 해설 관람</li><li>북촌 한옥 숙박</li></ul>',
    detailHtml: '<p>화성에서 버스로 출발해 서울 궁궐을 돌아봅니다.</p>',
    includedHtml: '<ul><li>전용 버스</li><li>한옥 숙박 1박</li><li>궁궐 입장료</li></ul>',
    excludedHtml: '<ul><li>개인 경비</li></ul>',
    noticeHtml: '<p>한옥은 방마다 화장실을 함께 씁니다.</p>',
    cancelPolicyHtml: CANCEL_DOMESTIC,
    status: 'ON_SALE',
    visible: true,
    displayOrder: 6,
    images: images(5, ['경복궁 근정전', '북촌 한옥 골목', '창덕궁 후원']),
    itineraries: [
      day(1, '병점역 → 경복궁 → 북촌', null, '북촌 한옥 스테이', [null, '한정식', '자유식']),
      day(2, '창덕궁 후원 → 병점역', null, null, ['한식', '자유식', null]),
    ],
    plan: {
      weekdays: [6],
      startTimes: [null],
      maxPax: 25,
      departurePlace: '병점역 1번 출구',
      flightInfo: null,
      deadlineDaysBefore: 2,
      peak: false,
      weekendExtra: false,
      prices: [price('ADULT', 189000, ADULT_12), price('CHILD', 159000, CHILD_2_12), price('INFANT', 30000, INFANT_2)],
    },
  },
  {
    id: 6,
    productCode: 'GW-001',
    categoryId: 14,
    name: '설악산 눈꽃과 속초 대포항 1박 2일',
    summary: '권금성 케이블카로 오르는 겨울 설악, 대포항 회센터 저녁',
    productType: 'PACKAGE',
    regionType: 'DOMESTIC',
    countryRegion: '강원 속초',
    nights: 1,
    days: 2,
    defaultMinPax: 10,
    defaultMaxPax: 35,
    depositType: 'FIXED',
    depositAmount: 50000,
    depositRate: null,
    balanceDueDays: 7,
    highlightsHtml: '<ul><li>권금성 케이블카</li><li>속초 중앙시장·대포항</li></ul>',
    detailHtml: '<p>눈이 많이 오면 케이블카가 쉬고 신흥사 산책으로 바뀝니다.</p>',
    includedHtml: '<ul><li>전용 버스</li><li>숙박 1박</li><li>케이블카</li></ul>',
    excludedHtml: '<ul><li>저녁 식사</li></ul>',
    noticeHtml: '<p>아이젠을 챙겨 주세요.</p>',
    cancelPolicyHtml: CANCEL_DOMESTIC,
    status: 'ON_SALE',
    visible: true,
    displayOrder: 7,
    images: images(6, ['설악산 눈꽃', '대포항', '설악산 울산바위 설경']),
    itineraries: [
      day(1, '화성시청 → 설악산', null, '속초 리조트', [null, '산채비빔밥', '자유식']),
      day(2, '속초 중앙시장 → 화성시청', null, null, ['리조트 조식', '자유식', null]),
    ],
    plan: {
      weekdays: [3, 6],
      startTimes: [null],
      maxPax: 35,
      departurePlace: '화성시청',
      flightInfo: null,
      deadlineDaysBefore: 2,
      peak: true,
      weekendExtra: true,
      prices: [price('ADULT', 219000, ADULT_12), price('CHILD', 189000, CHILD_2_12), price('INFANT', 40000, INFANT_2)],
    },
  },
  {
    id: 7,
    productCode: 'JP-001',
    categoryId: 21,
    name: '오사카·교토 4일 — 료칸 1박 포함',
    summary: '도톤보리 먹거리, 교토 기요미즈데라, 아라시야마 대나무숲과 온천 료칸',
    productType: 'PACKAGE',
    regionType: 'OVERSEAS',
    countryRegion: '일본 오사카·교토',
    nights: 3,
    days: 4,
    defaultMinPax: 6,
    defaultMaxPax: 24,
    depositType: 'FIXED',
    depositAmount: 300000,
    depositRate: null,
    balanceDueDays: 21,
    highlightsHtml:
      '<ul><li>교토 기요미즈데라와 기온 거리</li><li>아라시야마 대나무숲</li><li>온천 료칸 1박 (가이세키 저녁)</li></ul>',
    detailHtml: '<p>오사카에서 2박, 교토 근교 료칸에서 1박 합니다. 인솔자가 함께 갑니다.</p>',
    includedHtml:
      '<ul><li>왕복 항공·유류할증료</li><li>숙박 3박</li><li>일정표의 식사·입장료</li><li>여행자 보험</li></ul>',
    excludedHtml: '<ul><li>가이드·기사 경비 (1인 4만 원, 현지 지불)</li><li>개인 경비</li></ul>',
    noticeHtml:
      '<h4>여권</h4><p>출발일 기준 6개월 이상 남은 여권이 필요합니다. 여권 정보는 예약 확정 뒤 담당자가 따로 받습니다.</p><h4>쇼핑</h4><p>쇼핑 센터 방문 없음</p>',
    cancelPolicyHtml: CANCEL_OVERSEAS,
    status: 'ON_SALE',
    visible: true,
    displayOrder: 2,
    images: images(7, ['도톤보리', '기요미즈데라', '아라시야마 대나무숲']),
    itineraries: [
      day(
        1,
        '인천 → 오사카',
        '<p>간사이 공항 도착 후 오사카성과 도톤보리를 돌아봅니다.</p>',
        '오사카 난바 호텔 또는 동급',
        ['기내식', '오코노미야키', '자유식'],
      ),
      day(2, '교토', '<p>기요미즈데라, 산넨자카, 기온 거리를 걷습니다.</p>', '오사카 난바 호텔 또는 동급', [
        '호텔식',
        '유도후 정식',
        '자유식',
      ]),
      day(3, '아라시야마 → 료칸', '<p>대나무숲과 도게쓰교를 지나 료칸으로 갑니다.</p>', '교토 근교 온천 료칸', [
        '호텔식',
        '소바',
        '가이세키',
      ]),
      day(4, '오사카 → 인천', null, null, ['료칸 조식', '기내식', null]),
    ],
    plan: {
      weekdays: [4],
      startTimes: [null],
      maxPax: 24,
      departurePlace: '인천',
      flightInfo: '가는 편 7C1302 09:10 인천 출발 · 오는 편 7C1305 15:20 간사이 출발',
      deadlineDaysBefore: 10,
      peak: true,
      weekendExtra: false,
      prices: [
        price('ADULT', 1190000, ADULT_12),
        price('CHILD', 1090000, CHILD_2_12),
        price('INFANT', 150000, INFANT_2),
      ],
    },
  },
  {
    id: 8,
    productCode: 'VN-001',
    categoryId: 22,
    name: '다낭·호이안 5일 — 바나힐과 올드타운',
    summary: '바나힐 골든브릿지, 호이안 등불 거리, 미케 해변 리조트',
    productType: 'PACKAGE',
    regionType: 'OVERSEAS',
    countryRegion: '베트남 다낭',
    nights: 3,
    days: 5,
    defaultMinPax: 6,
    defaultMaxPax: 30,
    depositType: 'RATE',
    depositAmount: null,
    depositRate: 20,
    balanceDueDays: 21,
    highlightsHtml: '<ul><li>바나힐 케이블카</li><li>호이안 올드타운 야경</li></ul>',
    detailHtml: '<p>밤 비행기로 출발해 5일째 아침에 돌아옵니다.</p>',
    includedHtml: '<ul><li>왕복 항공</li><li>리조트 3박</li><li>바나힐 입장권</li></ul>',
    excludedHtml: '<ul><li>가이드 경비 (1인 50달러)</li></ul>',
    noticeHtml: '<p>여권 정보는 예약 확정 뒤 담당자가 따로 받습니다.</p>',
    cancelPolicyHtml: CANCEL_OVERSEAS,
    status: 'ON_SALE',
    visible: true,
    displayOrder: 4,
    images: images(8, ['바나힐', '호이안 등불 거리', '미케 해변']),
    itineraries: [
      day(1, '인천 → 다낭', null, '미케 해변 리조트', [null, null, '기내식']),
      day(2, '바나힐', null, '미케 해변 리조트', ['리조트식', '뷔페', '해산물']),
      day(3, '호이안', null, '미케 해변 리조트', ['리조트식', '현지식', '자유식']),
      day(4, '자유 시간 → 공항', null, '기내', ['리조트식', '자유식', '현지식']),
      day(5, '인천 도착', null, null, ['기내식', null, null]),
    ],
    plan: {
      weekdays: [3, 6],
      startTimes: [null],
      maxPax: 30,
      departurePlace: '인천',
      flightInfo: '가는 편 VJ879 18:50 인천 출발 · 오는 편 VJ878 00:45 다낭 출발',
      deadlineDaysBefore: 10,
      peak: true,
      weekendExtra: false,
      prices: [price('ADULT', 899000, ADULT_12), price('CHILD', 799000, CHILD_2_12), price('INFANT', 120000, INFANT_2)],
    },
  },
  {
    id: 9,
    productCode: 'MN-001',
    categoryId: 23,
    name: '몽골 테를지 겨울 게르와 개썰매 5일',
    summary: '얼어붙은 툴강 위의 개썰매, 게르 난롯가에서 보는 겨울 별',
    productType: 'PACKAGE',
    regionType: 'OVERSEAS',
    countryRegion: '몽골 테를지',
    nights: 4,
    days: 5,
    defaultMinPax: 5,
    defaultMaxPax: 15,
    depositType: 'FIXED',
    depositAmount: 1000000,
    depositRate: null,
    balanceDueDays: 21,
    highlightsHtml: '<ul><li>개썰매·말썰매</li><li>게르 2박</li></ul>',
    detailHtml: '<p>영하 25도까지 내려갑니다. 방한 장비 목록을 꼭 확인해 주세요.</p>',
    includedHtml: '<ul><li>왕복 항공</li><li>게르 2박·호텔 2박</li><li>모든 식사</li></ul>',
    excludedHtml: '<ul><li>1인 게르 추가 요금</li></ul>',
    noticeHtml: '<p>만 7세 미만은 신청할 수 없습니다. 특수지역 특별약관이 적용됩니다.</p>',
    cancelPolicyHtml: CANCEL_OVERSEAS,
    status: 'ON_SALE',
    visible: true,
    displayOrder: 8,
    images: images(9, ['테를지 겨울 밤하늘', '테를지 게르', '설원 개썰매']),
    itineraries: [
      day(1, '인천 → 울란바토르', null, '울란바토르 호텔', [null, '기내식', '현지식']),
      day(2, '테를지 국립공원', null, '테를지 게르', ['호텔식', '허르헉', '게르식']),
      day(3, '개썰매·말썰매', null, '테를지 게르', ['게르식', '게르식', '게르식']),
      day(4, '울란바토르 시내', null, '울란바토르 호텔', ['게르식', '현지식', '샤부샤부']),
      day(5, '울란바토르 → 인천', null, null, ['기내식', null, null]),
    ],
    plan: {
      weekdays: [5],
      startTimes: [null],
      maxPax: 15,
      departurePlace: '인천',
      flightInfo: '가는 편 OM302 09:40 인천 출발 · 오는 편 OM301 01:30 울란바토르 출발',
      deadlineDaysBefore: 14,
      peak: false,
      weekendExtra: false,
      prices: [price('ADULT', 1590000, ADULT_12), price('CHILD', 1490000, '만 7세 이상 12세 미만')],
    },
  },
  {
    id: 10,
    productCode: 'JP-002',
    categoryId: 21,
    name: '홋카이도 노보리베쓰 온천 5일',
    summary: '오타루 운하, 비에이 설원, 노보리베쓰 지옥계곡 온천',
    productType: 'FREE',
    regionType: 'OVERSEAS',
    countryRegion: '일본 홋카이도',
    nights: 4,
    days: 5,
    defaultMinPax: 2,
    defaultMaxPax: 20,
    depositType: 'FIXED',
    depositAmount: 300000,
    depositRate: null,
    balanceDueDays: 21,
    highlightsHtml: '<ul><li>비에이 설원</li><li>노보리베쓰 온천 2박</li></ul>',
    detailHtml: '<p>출발일을 준비하고 있습니다.</p>',
    includedHtml: null,
    excludedHtml: null,
    noticeHtml: null,
    cancelPolicyHtml: CANCEL_OVERSEAS,
    status: 'ON_SALE',
    visible: true,
    displayOrder: 10,
    images: images(10, ['비에이 설원', '노보리베쓰 지옥계곡', '눈 내리는 노천탕']),
    itineraries: [],
    plan: null, // 출발건이 아직 없는 상품 — 화면은 "출발일 준비 중"
  },
]

const PRODUCT_STORE_KEY = 'ieum-admin-product-mock-v1'
const PRODUCT_STORE_VERSION = 2
const HOME_PRODUCTS = homeMockProducts()
const HOME_FIXTURES_BY_ID = new Map(HOME_PRODUCTS.map((product) => [product.id, product]))
const LEGACY_CATEGORY_IDS = new Map([[16, 15], [17, 15], [18, 15], [19, 13], [24, 15], [25, 15]])
const LEGACY_YACHT_TIMES = ['10:00', '14:00', '16:30']
const LEGACY_YACHT_COPY = {
  highlightsHtml: '<ul><li>회차별 12명 정원의 세일링 요트</li><li>선장님이 들려주는 서해 이야기</li></ul>',
  detailHtml: '<p>전곡항 마리나에서 출발해 누에섬 앞바다까지 다녀오는 요트 체험입니다. 회차를 골라 신청합니다.</p>',
  noticeHtml: '<h4>모이는 곳</h4><p>전곡항 마리나 매표소 앞, 시작 20분 전</p><h4>나이</h4><p>만 7세 미만은 탈 수 없습니다.</p><h4>날씨</h4><p>풍랑 특보가 나면 전액 환불합니다.</p>',
}
const LEGACY_HWASEONG_NAMES = {
  'HS-001': '제부도 바닷길과 서해 낙조 당일여행',
  'HOME-1056': '전곡항과 제부도 바닷길 당일 코스',
}
const HWASEONG_FIXTURES = new Map([...SAMPLE_PRODUCTS, ...HOME_PRODUCTS]
  .filter(({ categoryId }) => categoryId === 11).map((product) => [product.productCode, product]))
const LEGACY_HWASEONG_ITINERARY = day(1, '화성시청 → 제부도 → 궁평항 → 화성시청',
  '<ul><li>08:30 화성시청 출발</li><li>10:00 제부도 바닷길 건너기</li><li>12:00 점심</li><li>14:00 해안 데크길 산책</li><li>17:00 궁평항 해넘이</li><li>19:30 화성시청 도착</li></ul>',
  null, ['불포함', '바지락 칼국수', '불포함'])
const PRODUCTS = loadMockProducts()
// A-13 미리 보기 주소는 이 문서에서만 유효하다. 새로고침하면 예시 사진으로 돌아간다.
const originalPhotos = new Map(PRODUCTS.map((product) => [product.id, product.images]))
let nextImageId = 1

// 기존 저장값에서 이전 샘플 기본값만 옮긴다. 직접 편집한 상품·일정은 덮어쓰지 않는다.
function migrateSavedProduct(product) {
  const categoryId = LEGACY_CATEGORY_IDS.get(product.categoryId) ?? product.categoryId
  const saved = { ...product, categoryId }
  const homeFixture = HOME_FIXTURES_BY_ID.get(product.id)
  if (homeFixture?.productCode === product.productCode) {
    saved.depositType ??= homeFixture.depositType
    if (saved.depositType === 'RATE') saved.depositRate ??= homeFixture.depositRate
    saved.balanceDueDays ??= homeFixture.balanceDueDays
  }
  const startTimes = product.plan?.startTimes
  if (product.id === 2 && product.productCode === 'HS-002' &&
      startTimes?.length === LEGACY_YACHT_TIMES.length &&
      startTimes.every((time, index) => time === LEGACY_YACHT_TIMES[index])) {
    const yacht = SAMPLE_PRODUCTS[1]
    if (!product.updatedAt && product.displayOrder === 5) saved.displayOrder = yacht.displayOrder
    saved.plan = { ...product.plan, startTimes: [...yacht.plan.startTimes] }
    for (const [field, legacy] of Object.entries(LEGACY_YACHT_COPY)) {
      if (product[field] === legacy) saved[field] = yacht[field]
    }
    saved.itineraries = product.itineraries.map((entry) => entry.dayNo === 1 &&
      entry.contentHtml === '<p>요트 승선 1시간 30분. 시작 시각은 회차마다 다릅니다.</p>'
      ? { ...entry, contentHtml: yacht.itineraries[0].contentHtml } : entry)
  }

  const fixture = HWASEONG_FIXTURES.get(product.productCode)
  if (categoryId !== 11 || !fixture || fixture.id !== product.id || fixture.productType !== product.productType) return saved

  if (product.name === LEGACY_HWASEONG_NAMES[product.productCode] && product.nights === 0 && product.days === 1) {
    Object.assign(saved, { name: fixture.name, nights: fixture.nights, days: fixture.days })
    if (product.productCode === 'HS-001') {
      if (product.summary === '하루 두 번 열리는 바닷길을 건너 제부도를 걷고, 궁평항 해넘이까지') saved.summary = fixture.summary
      if (product.detailHtml === '<p>화성 서쪽 바다를 하루에 돌아보는 당일 여행입니다. 바닷길이 열리는 시간에 맞춰 일정을 짭니다.</p><p>물때에 따라 일정 순서가 바뀔 수 있습니다.</p>') saved.detailHtml = fixture.detailHtml
      if (product.includedHtml === '<ul><li>전용 버스</li><li>점심 (바지락 칼국수)</li><li>여행자 보험</li></ul>') saved.includedHtml = fixture.includedHtml
      const legacy = product.itineraries?.[0]
      if (product.itineraries?.length === 1 && Object.entries(LEGACY_HWASEONG_ITINERARY).every(([key, value]) => legacy[key] === value)) {
        saved.itineraries = structuredClone(fixture.itineraries)
      }
    }
  }
  if (product.id >= 1001 && saved.nights === fixture.nights && saved.days === fixture.days) {
    const oldFreeExample = fixture.productType === 'FREE' && product.name === '제부도 바닷길과 궁평항 노을'
    if (oldFreeExample) saved.name = fixture.name
    if (!product.updatedAt && product.itineraries?.length === 0 && (oldFreeExample || product.name === LEGACY_HWASEONG_NAMES[product.productCode])) {
      saved.itineraries = structuredClone(fixture.itineraries)
    }
  }
  return saved
}

// 기존 상품 번호와 저장한 변경을 살리고, 없는 A안 샘플과 대표 사진을 채운다.
function addHomeSamples(products) {
  const ids = new Set(products.map(({ id }) => id))
  return [
    ...products.map((product) => {
      return { ...product,
        images: product.images.map((item) => item.imageType === 'THUMBNAIL'
          ? { ...item, fileUrl: sampleProductImage(product.id, item.fileUrl) } : item) }
    }),
    ...HOME_PRODUCTS.filter(({ id, productCode }) => !ids.has(id) && !products.some((product) => product.productCode === productCode)),
  ]
}

/** 이번 브라우저 탭에서 가짜로 저장한 상품을 읽는다. */
function loadMockProducts() {
  try {
    const stored = JSON.parse(sessionStorage.getItem(PRODUCT_STORE_KEY))
    if (stored?.version === PRODUCT_STORE_VERSION && Array.isArray(stored.products)) return stored.products
    if (Array.isArray(stored) && stored.every((product) => Number.isSafeInteger(product?.id))) {
      const products = addHomeSamples(stored.map(migrateSavedProduct))
      persistMockProducts(products)
      return products
    }
  } catch {
    // sessionStorage를 쓸 수 없으면 이 실행에서만 값을 유지한다.
  }
  return addHomeSamples(structuredClone(SAMPLE_PRODUCTS))
}

// ── 출발건 만들기 (erd.md TRAVEL_DEPARTURE·DEPARTURE_PRICE) ──────

/** 오늘부터 며칠 치 출발건을 만드나 */
const WINDOW_DAYS = 120

/** 같은 글이면 늘 같은 수(FNV-1a 32비트). 출발건의 예약 인원·상태가 날마다 바뀌지 않게 정한다 */
function hash(text) {
  let h = 0x811c9dc5
  for (let i = 0; i < text.length; i++) {
    h ^= text.charCodeAt(i)
    h = Math.imul(h, 0x01000193)
  }
  return h >>> 0
}

/** 성수기(12/20–1/3) 출발인지 */
function isPeak(date) {
  const monthDay = date.slice(5)
  return monthDay >= '12-20' || monthDay <= '01-03'
}

/**
 * 출발건 하나 — 응답 모양(ProductDeparture). 규칙은 db/02_product_sample.sql 「출발건」 주석과 같다.
 *   번호 = 상품 번호 × 10,000,000 + 출발일(YYMMDD) × 10 + 회차
 *   예약 인원 = 해시 % (정원 + 1). 상태 = 해시를 256으로 나눈 몫이 11의 배수면 예약마감, 예약 인원이 정원의 절반 이상이면 출발확정, 아니면 모객중
 */
function makeDeparture(product, date, startTime, slot, now) {
  const plan = product.plan
  const h = hash(`${product.id}:${date}:${slot}`)
  const reservedPax = h % (plan.maxPax + 1)
  // 유아 가격이 있는 상품에는 좌석을 쓰지 않는 가짜 여행자도 일부 넣는다.
  const infantsWithoutSeats = plan.prices.some((p) => p.ageType === 'INFANT') ? Math.floor(reservedPax / 5) : 0
  const status = Math.floor(h / 256) % 11 === 0 ? 'CLOSED' : reservedPax * 2 >= plan.maxPax ? 'GUARANTEED' : 'OPEN'
  const remainingPax = Math.max(plan.maxPax - reservedPax, 0)
  const bookingDeadline =
    plan.deadlineDaysBefore === null ? null : `${addDays(date, -plan.deadlineDaysBefore)}T18:00:00+09:00`

  // 예약할 수 있는 출발건(명세 1장): 모객중·출발확정이고, 남은 자리가 있고, 마감 전.
  // 마감일시가 없으면 출발일 전날까지 — 출발일이 오늘보다 뒤면 된다.
  const beforeDeadline = bookingDeadline === null ? date > koreaToday(now) : Date.parse(bookingDeadline) > now.getTime()
  const bookable = status !== 'CLOSED' && remainingPax >= 1 && beforeDeadline

  const weekday = dayOfWeek(date)
  const factor =
    (plan.peak && isPeak(date) ? 1.15 : 1) * (plan.weekendExtra && (weekday === 5 || weekday === 6) ? 1.1 : 1)

  return {
    id: product.id * 10_000_000 + Number(date.replaceAll('-', '').slice(2)) * 10 + slot,
    departureDate: date,
    returnDate: addDays(date, product.days - 1),
    startTime,
    departurePlace: plan.departurePlace,
    flightInfo: plan.flightInfo,
    status,
    remainingPax,
    bookedTravelers: reservedPax + infantsWithoutSeats,
    minPax: product.defaultMinPax,
    bookable,
    bookingDeadline,
    // 천 원 단위로 반올림
    prices: plan.prices.map((base) => ({ ...base, price: Math.round((base.price * factor) / 1000) * 1000 })),
  }
}

/** 상품의 보이는 출발건 — 오늘부터 120일, 출발일·회차 순 */
function departuresOf(product, now) {
  if (!product.plan) return []
  const today = koreaToday(now)
  const departures = []
  for (let offset = product.plan.startOffset ?? 0; offset <= WINDOW_DAYS; offset++) {
    const date = addDays(today, offset)
    if (!product.plan.weekdays.includes(dayOfWeek(date))) continue
    product.plan.startTimes.forEach((startTime, slot) => {
      departures.push(makeDeparture(product, date, startTime, slot, now))
    })
  }
  return departures
}

/** 출발건들 중 예약할 수 있는 것으로 최저가·가장 이른 출발일·출발확정 여부를 계산한다 */
function summarize(departures) {
  const bookable = departures.filter((d) => d.bookable)
  const adultPrices = bookable.flatMap((d) => d.prices.filter((p) => p.ageType === 'ADULT').map((p) => p.price))
  return {
    minPrice: adultPrices.length > 0 ? Math.min(...adultPrices) : null,
    nextDepartureDate: bookable.length > 0 ? bookable[0].departureDate : null,
    guaranteed: bookable.some((d) => d.status === 'GUARANTEED'),
  }
}

// ── 도움 함수 ─────────────────────────────────────────────────

/** 고객에게 보이는 상품: 판매중이면서 노출 */
function isVisible(product) {
  return product.status === 'ON_SALE' && product.visible
}

/** 그 카테고리와 하위 카테고리의 번호 */
function categoryWithChildren(categoryId) {
  return [categoryId, ...CATEGORIES.filter((c) => c.parentId === categoryId).map((c) => c.id)]
}

/** 같은 단계 카테고리의 순서: 노출순서 → 번호 */
function byDisplayOrder(a, b) {
  return a.displayOrder - b.displayOrder || a.id - b.id
}

/** 추천순: 노출순서 → 최근 등록(번호가 큰 것) 먼저 */
function byRecommendation(a, b) {
  return a.displayOrder - b.displayOrder || b.id - a.id
}

/** 값 비교. null 은 방향과 상관없이 언제나 맨 뒤. direction 은 1(오름차순) 또는 -1(내림차순) */
function compareNullsLast(a, b, direction) {
  if (a === b) return 0
  if (a === null) return 1
  if (b === null) return -1
  return (a < b ? -1 : 1) * direction
}

/** "minPrice,asc" → { field: 'minPrice', direction: 1 }. 방향을 빼면 오름차순 */
function parseSort(sort) {
  const [field, order = 'asc'] = sort.split(',')
  return { field, direction: order === 'desc' ? -1 : 1, text: `${field},${order}` }
}

/** 지원하지 않는 정렬 — 서버와 같은 400 */
function invalidSort() {
  return new ApiError(400, 'INVALID_INPUT', '지원하지 않는 정렬입니다.')
}

/** 서버의 쪽 나누기(PagedModel)와 같은 모양으로 자른다. 쪽 번호는 0부터, 한 쪽은 기본 20개·많아야 100개 */
function toPage(rows, page, size) {
  const pageSize = size >= 1 ? Math.min(size, 100) : 20
  const number = Math.max(page ?? 0, 0)
  return {
    content: rows.slice(number * pageSize, (number + 1) * pageSize),
    page: { size: pageSize, number, totalElements: rows.length, totalPages: Math.ceil(rows.length / pageSize) },
  }
}

/** 상품 목록의 한 줄(ProductListItem). summary 는 summarize() 의 결과 — 상품 목록·메인이 같이 쓴다 */
function toListItem(product, summary) {
  return {
    id: product.id,
    productCode: product.productCode,
    name: product.name,
    summary: product.summary,
    thumbnailUrl: thumbnailOf(product),
    productType: product.productType,
    regionType: product.regionType,
    countryRegion: product.countryRegion,
    nights: product.nights,
    days: product.days,
    minPrice: summary.minPrice,
    nextDepartureDate: summary.nextDepartureDate,
    guaranteed: summary.guaranteed,
  }
}

/** 상품 대표 그림 주소. 없으면 null */
function thumbnailOf(product) {
  return product.images.find((i) => i.imageType === 'THUMBNAIL')?.fileUrl ?? null
}

/** 없거나 보이지 않는 상품 — 서버와 같은 404 */
function productNotFound() {
  return new ApiError(404, 'PRODUCT_NOT_FOUND', '판매가 끝났거나 없는 상품입니다.')
}

// ── API 별 가짜 응답 ──────────────────────────────────────────

/** 메인의 「곧 출발하는 여행」에 넣는 출발건: 오늘부터 며칠 안에 출발하나(오늘·마지막 날 포함) [가정: 30일 — 명세] */
const UPCOMING_DAYS = 30

/**
 * GET /api/main — 메인 묶음(MainResponse). 규칙은 명세(docs/api/product.md 「C-01 메인」)와 같다.
 * - 상품 묶음: 공개 상품이 있는 묶음마다 상품 목록(C-02)의 첫 8개
 * - 곧 출발하는 여행: 상품마다 30일 안의 예약할 수 있는 가장 이른 출발건 하나, 출발일·시작 시각 순으로 8개까지
 * - 공지: 공지 목록(C-30)과 같은 데이터·같은 순서에서 앞 5개(mocks/content.js)
 */
export function mainMock(now = new Date()) {
  const lastDate = addDays(koreaToday(now), UPCOMING_DAYS)
  const visible = PRODUCTS.filter(isVisible).sort(byRecommendation)

  const collections = collectionsMock()
    .map(({ id, name }) => ({ id, name, products: productListMock({ collectionId: id, size: 8 }, now).content }))
    .filter(({ products }) => products.length > 0)

  const upcomingDepartures = visible
    .flatMap((product) => {
      const first = departuresOf(product, now).find((d) => d.bookable && d.departureDate <= lastDate)
      if (!first) return []
      return [
        {
          departureId: first.id,
          productId: product.id,
          productName: product.name,
          thumbnailUrl: thumbnailOf(product),
          nights: product.nights,
          days: product.days,
          departureDate: first.departureDate,
          startTime: first.startTime,
          status: first.status,
          remainingPax: first.remainingPax,
          adultPrice: first.prices.find((p) => p.ageType === 'ADULT')?.price ?? 0,
        },
      ]
    })
    .sort(
      (a, b) =>
        a.departureDate.localeCompare(b.departureDate) || (a.startTime ?? '').localeCompare(b.startTime ?? ''),
    )
    .slice(0, 8)

  const notices = noticeListMock({ page: 0, size: 5 }).content
  return { collections, upcomingDepartures, notices }
}

/** GET /api/categories — 보이는 카테고리 2단계 나무(CategoryResponse[]) */
export function categoriesMock() {
  const visible = CATEGORIES.filter((c) => c.visible).sort(byDisplayOrder)
  return visible
    .filter((c) => c.parentId === null)
    .map((top) => ({
      id: top.id,
      name: top.name,
      children: visible.filter((c) => c.parentId === top.id).map((c) => ({ id: c.id, name: c.name, children: [] })),
    }))
}

// db/13_product_collection_values_sample.sql의 공개 묶음과 연결 순서.
const SAMPLE_COLLECTIONS = [
  { id: 1, name: '추천 상품', productIds: [3, 1, 7] },
]

/** GET /api/collections — 노출 묶음의 번호와 이름 목록. */
export function collectionsMock() {
  return SAMPLE_COLLECTIONS.map(({ id, name }) => ({ id, name }))
}

/** GET /api/products — 상품 목록(PagedModel<ProductListItem>) */
export function productListMock(params = {}, now = new Date()) {
  const sort = params.sort ? parseSort(params.sort) : null
  const sortable = ['minPrice,asc', 'minPrice,desc', 'nextDepartureDate,asc']
  if (sort && !sortable.includes(sort.text)) throw invalidSort()

  const categoryIds = params.categoryId == null ? null : categoryWithChildren(Number(params.categoryId))
  const collection = SAMPLE_COLLECTIONS.find(({ id }) => id === Number(params.collectionId))
  const collectionOrder = params.collectionId == null || params.collectionId === ''
    ? null
    : new Map((collection?.productIds ?? []).map((id, index) => [id, index]))
  const q = params.q?.trim().toLowerCase()
  const theme = params.theme === true || params.theme === 'true'
  if (params.departureStatus && params.departureStatus !== 'GUARANTEED') {
    throw new ApiError(400, 'INVALID_INPUT', '출발 상태는 출발확정(GUARANTEED)만 고를 수 있습니다.')
  }
  const dateErrors = ['date', 'returnDate']
    .filter((field) => params[field] != null && params[field] !== '' && !isDate(params[field]))
    .map((field) => ({ field, reason: '실제 날짜를 YYYY-MM-DD 형식으로 입력해 주세요.' }))
  if (dateErrors.length > 0) {
    throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', dateErrors)
  }
  const departureDate = params.date || params.departure
  const departureFiltered = Boolean(params.month || params.departureStatus || params.soon ||
    params.origin || departureDate || params.returnDate || params.arrival || params.pax || params.seat)
  const cutoff = params.soon ? addDays(koreaToday(now), UPCOMING_DAYS) : undefined

  const rows = PRODUCTS.filter(isVisible)
    .filter((p) => !collectionOrder || collectionOrder.has(p.id))
    .filter((p) => !categoryIds || categoryIds.includes(p.categoryId))
    .filter((p) => !params.productType || params.productType === p.productType)
    .filter((p) => !theme || ['테마', '골프', '허니문'].some((word) =>
      [p.name, p.countryRegion ?? '', p.productCode].some((value) => value.includes(word))))
    .filter((p) => !params.trip || p.productType === 'ACTIVITY' || params.trip === (p.plan?.trip ?? 'round'))
    .filter((p) => !params.arrival || p.productType !== 'ACTIVITY')
    .filter((p) => !params.seat || p.plan?.seatClasses?.includes(params.seat))
    .filter((p) => !q || [p.name, p.countryRegion ?? '', p.productCode].some((t) => t.toLowerCase().includes(q)))
    .filter((p) => params.daysFrom === undefined || p.days >= params.daysFrom)
    .filter((p) => params.daysTo === undefined || p.days <= params.daysTo)
    .sort(sort || !collectionOrder ? byRecommendation : (a, b) => collectionOrder.get(a.id) - collectionOrder.get(b.id))
    .map((product) => {
      // 출발월·출발 상태를 고르면 최저가·출발일도 그 조건에 맞는 출발건으로 계산한다(명세)
      const departures = departuresOf(product, now).filter(
        (d) =>
          (!params.month || d.departureDate.startsWith(params.month)) &&
          (!params.departureStatus || d.status === params.departureStatus) &&
          (!cutoff || d.departureDate <= cutoff) &&
          (!params.origin || d.departurePlace?.includes(params.origin)) &&
          (!departureDate || d.departureDate === departureDate) &&
          (!params.returnDate || d.returnDate === params.returnDate) &&
          (!params.arrival || d.returnDate === params.arrival) &&
          (!params.pax || d.remainingPax >= params.pax),
      )
      return toListItem(product, summarize(departures))
    })
    // 조건을 골랐으면 그 조건에 예약할 수 있는 출발건이 없는 상품은 뺀다
    .filter((item) => !departureFiltered || item.nextDepartureDate !== null)

  // 고른 정렬로 다시 줄 세운다. 값이 같으면 추천순 그대로(sort 는 같은 값끼리 원래 순서를 지킨다)
  if (sort) rows.sort((a, b) => compareNullsLast(a[sort.field], b[sort.field], sort.direction))
  return toPage(rows, params.page, params.size)
}

/** GET /api/products/{id} — 상품 상세(ProductDetail). 없거나 보이지 않으면 404 */
export function productDetailMock(id, now = new Date()) {
  const product = PRODUCTS.find((p) => p.id === Number(id))
  if (!product || !isVisible(product)) throw productNotFound()
  const departures = departuresOf(product, now)
  const months = departures.filter((d) => d.bookable).map((d) => d.departureDate.slice(0, 7))
  const option = product.adminSingleRoomOption
  return {
    id: product.id,
    productCode: product.productCode,
    name: product.name,
    summary: product.summary,
    categoryId: product.categoryId,
    regionType: product.regionType,
    countryRegion: product.countryRegion,
    nights: product.nights,
    days: product.days,
    minPrice: summarize(departures).minPrice,
    depositType: product.depositType,
    depositAmount: product.depositAmount,
    depositRate: product.depositRate,
    balanceDueDays: product.balanceDueDays,
    highlightsHtml: product.highlightsHtml,
    detailHtml: product.detailHtml,
    includedHtml: product.includedHtml,
    excludedHtml: product.excludedHtml,
    noticeHtml: product.noticeHtml,
    cancelPolicyHtml: product.cancelPolicyHtml,
    images: product.images,
    itineraries: product.itineraries,
    singleRoomOption: option?.visible ? { optionId: option.optionId, name: option.name, price: option.price } : null,
    departureMonths: [...new Set(months)],
  }
}

/** GET /api/products/{id}/departures?month= — 그 달의 보이는 출발건(ProductDeparture[]). 상품이 없으면 404 */
export function departuresMock(id, month, now = new Date()) {
  const product = PRODUCTS.find((p) => p.id === Number(id))
  if (!product || !isVisible(product)) throw productNotFound()
  return departuresOf(product, now).filter((d) => d.departureDate.startsWith(month))
}

/**
 * 출발건 번호로 그 출발건과 상품을 찾는다 — 예약 가짜 데이터(mocks/reservation.js)의 신청서용 출발건
 * GET /api/departures/{id}(docs/api/reservation.md)가 쓴다. 보이는 상품의 보이는 출발건이 아니면 null.
 * 출발건 번호에서 상품 번호를 거꾸로 찾는다(makeDeparture 의 번호 규칙 — 서버 예시 데이터와 같다).
 * 돌려주는 값: { departure(ProductDeparture), product: 신청서·예약 상세에 필요한 상품 칸 }
 */
export function departureWithProductMock(id, now = new Date(), useDatabaseSamples = false) {
  const productId = Math.floor(Number(id) / 10_000_000)
  const product = useDatabaseSamples ? databaseBookingSample(productId) : PRODUCTS.find((p) => p.id === productId)
  if (!product || !isVisible(product)) return null
  const departure = departuresOf(product, now).find((d) => d.id === Number(id))
  if (!departure) return null
  return {
    departure,
    product: {
      id: product.id,
      name: product.name,
      thumbnailUrl: thumbnailOf(product),
      regionType: product.regionType,
      nights: product.nights,
      days: product.days,
      depositType: product.depositType,
      depositAmount: product.depositAmount,
      depositRate: product.depositRate,
      balanceDueDays: product.balanceDueDays,
      cancelPolicyHtml: product.cancelPolicyHtml,
    },
  }
}

// 일반 실행의 예약 목은 DB 예시 출발건과 번호·일정이 일치해야 한다(#219 전환 전).
function databaseBookingSample(productId) {
  const sample = SAMPLE_PRODUCTS.find(({ id }) => id === productId)
  if (sample?.productCode === 'HS-001') {
    return { ...sample, name: LEGACY_HWASEONG_NAMES['HS-001'], nights: 0, days: 1 }
  }
  if (sample?.productCode === 'HS-002') {
    return { ...sample, plan: { ...sample.plan, startTimes: LEGACY_YACHT_TIMES } }
  }
  return sample
}

/** GET /api/admin/products — 관리자 상품 목록(PagedModel<AdminProductListItem>). 판매상태·노출과 상관없이 모두 */
export function adminProductListMock(params = {}, now = new Date()) {
  const sort = parseSort(params.sort ?? 'displayOrder,asc')
  if (!['displayOrder', 'productCode', 'name', 'updatedAt'].includes(sort.field)) throw invalidSort()

  const categoryIds = params.categoryId == null ? null : categoryWithChildren(Number(params.categoryId))
  const q = params.q?.trim().toLowerCase()
  const statuses = params.status ?? []

  const rows = PRODUCTS.filter((p) => !q || [p.name, p.productCode].some((t) => t.toLowerCase().includes(q)))
    .filter((p) => !categoryIds || categoryIds.includes(p.categoryId))
    .filter((p) => statuses.length === 0 || statuses.includes(p.status))
    .filter((p) => params.visible === undefined || p.visible === params.visible)
    .map((product) => {
      const category = CATEGORIES.find((c) => c.id === product.categoryId)
      const parent = CATEGORIES.find((c) => c.id === category.parentId)
      const summary = summarize(departuresOf(product, now))
      return {
        id: product.id,
        productCode: product.productCode,
        name: product.name,
        categoryId: product.categoryId,
        categoryPath: parent ? `${parent.name} › ${category.name}` : category.name,
        productType: product.productType,
        regionType: product.regionType,
        nights: product.nights,
        days: product.days,
        status: product.status,
        visible: product.visible,
        displayOrder: product.displayOrder,
        minPrice: summary.minPrice,
        nextDepartureDate: summary.nextDepartureDate,
        updatedAt: product.updatedAt ?? UPDATED_AT,
      }
    })
    // 고른 칸으로 줄 세우고, 값이 같으면 번호 내림차순(최근 등록 먼저)
    .sort((a, b) => compareNullsLast(a[sort.field], b[sort.field], sort.direction) || b.id - a.id)
  return toPage(rows, params.page, params.size)
}

/** GET /api/admin/categories — 모든 카테고리(숨김 포함) 2단계 나무(AdminCategory[]) */
export function adminCategoriesMock() {
  const sorted = [...CATEGORIES].sort(byDisplayOrder)
  const toItem = (c, children) => ({
    id: c.id,
    name: c.name,
    visible: c.visible,
    displayOrder: c.displayOrder,
    children,
  })
  return sorted
    .filter((c) => c.parentId === null)
    .map((top) =>
      toItem(
        top,
        sorted.filter((c) => c.parentId === top.id).map((c) => toItem(c, [])),
      ),
    )
}

/** 이번 브라우저 탭에서 가짜로 바꾼 카테고리를 읽는다. */
function loadMockCategories() {
  try {
    const stored = JSON.parse(sessionStorage.getItem(CATEGORY_STORE_KEY))
    if (Array.isArray(stored) && stored.every((category) => Number.isSafeInteger(category?.id))) return stored
  } catch {
    // sessionStorage를 쓸 수 없으면 이 실행에서만 값을 유지한다.
  }
  return structuredClone(SAMPLE_CATEGORIES)
}

/** 바꾼 카테고리를 이번 탭에 보관한다. */
function storeCategories() {
  try {
    sessionStorage.setItem(CATEGORY_STORE_KEY, JSON.stringify(CATEGORIES))
  } catch {
    // sessionStorage가 없는 실행에서는 메모리에만 보관한다.
  }
}

/** 고칠 카테고리 하나를 찾는다. 없으면 서버처럼 404. */
function findCategory(id) {
  const category = CATEGORIES.find((c) => c.id === Number(id))
  if (!category) throw new ApiError(404, 'CATEGORY_NOT_FOUND', '카테고리가 없습니다. 나무를 다시 불러와 주세요.')
  return category
}

/** 카테고리 하나를 AdminCategory 모양으로(하위가 있으면 노출순서대로 함께). */
function toAdminCategory(category) {
  const children = CATEGORIES.filter((c) => c.parentId === category.id).sort(byDisplayOrder)
  return {
    id: category.id,
    name: category.name,
    visible: category.visible,
    displayOrder: category.displayOrder,
    children: children.map((child) => ({ ...toAdminCategory(child), children: [] })),
  }
}

/** 그 단계(parentId 아래, null 이면 최상위)의 맨 뒤 노출순서. */
function nextCategoryOrder(parentId) {
  return Math.max(0, ...CATEGORIES.filter((c) => c.parentId === parentId).map((c) => c.displayOrder)) + 1
}

/**
 * 등록·수정 요청을 서버(AdminCategoryService)처럼 검사한다. self 는 수정할 카테고리(등록이면 없음).
 * parentId 칸이 빠지면 400(값이 null 인 것과 다르다 — 명세 「A-16 카테고리 수정」). 이름은 앞뒤 빈칸을 지운다.
 */
function checkCategoryRequest(request, self) {
  if (!Object.hasOwn(request ?? {}, 'parentId')) throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.')
  const errors = []
  const name = request.name?.trim() ?? ''
  if (!name) errors.push({ field: 'name', reason: '이름을 입력해 주세요.' })
  else if (request.name.length > 50) errors.push({ field: 'name', reason: '50자까지 입력할 수 있습니다.' })
  const parentId = request.parentId ?? null
  if (parentId !== null) {
    const parent = CATEGORIES.find((c) => c.id === parentId)
    if (self && parentId === self.id) {
      errors.push({ field: 'parentId', reason: '자기 자신을 상위 카테고리로 둘 수 없습니다.' })
    } else if (!parent) {
      errors.push({ field: 'parentId', reason: '존재하지 않는 카테고리입니다.' })
    } else if (parent.parentId !== null) {
      errors.push({ field: 'parentId', reason: '하위 카테고리 아래에는 둘 수 없습니다(2단계까지).' })
    } else if (self && CATEGORIES.some((c) => c.parentId === self.id)) {
      errors.push({ field: 'parentId', reason: '하위 카테고리가 있는 카테고리는 다른 카테고리 아래로 옮길 수 없습니다(3단계가 됩니다).' })
    }
  }
  if (typeof request.visible !== 'boolean') errors.push({ field: 'visible', reason: '노출 여부를 골라 주세요.' })
  if (errors.length) throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', errors)
  return { name, parentId, visible: request.visible }
}

/** POST /api/admin/categories — 같은 단계의 맨 뒤에 새 카테고리를 붙인다. */
export function createAdminCategoryMock(request) {
  const { name, parentId, visible } = checkCategoryRequest(request)
  // 홈 화면 예시에서 쓰는 27번까지는 새 번호로 발급하지 않는다.
  const id = Math.max(27, ...CATEGORIES.map((c) => c.id)) + 1
  const category = { id, parentId, name, displayOrder: nextCategoryOrder(parentId), visible }
  CATEGORIES.push(category)
  storeCategories()
  return toAdminCategory(category)
}

/** PUT /api/admin/categories/{id} — 이름·상위·노출을 바꾼다. 상위를 바꾸면 새 단계의 맨 뒤로 간다. */
export function updateAdminCategoryMock(id, request) {
  const category = findCategory(id)
  const { name, parentId, visible } = checkCategoryRequest(request, category)
  if (category.parentId !== parentId) {
    category.displayOrder = nextCategoryOrder(parentId)
    category.parentId = parentId
  }
  Object.assign(category, { name, visible })
  storeCategories()
  return toAdminCategory(category)
}

/** PATCH /api/admin/categories/order — 한 단계의 번호를 모두 받아 노출순서를 1부터 다시 매기고 전체 나무를 돌려준다. */
export function reorderAdminCategoriesMock(request) {
  const parentId = request?.parentId ?? null
  const ids = request?.categoryIds ?? []
  const level = CATEGORIES.filter((c) => c.parentId === parentId)
  const matches = ids.length === level.length && new Set(ids).size === ids.length && level.every((c) => ids.includes(c.id))
  if (!ids.length || !matches) {
    throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', [
      { field: 'categoryIds', reason: '그 단계의 카테고리와 맞지 않습니다. 나무를 다시 불러와 주세요.' },
    ])
  }
  ids.forEach((categoryId, index) => {
    level.find((c) => c.id === categoryId).displayOrder = index + 1
  })
  storeCategories()
  return adminCategoriesMock()
}

/** DELETE /api/admin/categories/{id} — 하위도 상품도 없는 카테고리만 지운다(상품은 판매상태·노출과 상관없이 센다). */
export function deleteAdminCategoryMock(id) {
  const category = findCategory(id)
  if (CATEGORIES.some((c) => c.parentId === category.id)) {
    throw new ApiError(409, 'CATEGORY_IN_USE', '하위 카테고리가 있어 지울 수 없습니다. 하위를 먼저 옮기거나 지우고, 감추려면 숨기기를 쓰세요.')
  }
  if (PRODUCTS.some((product) => product.categoryId === category.id)) {
    throw new ApiError(409, 'CATEGORY_IN_USE', '이 카테고리에 상품이 있어 지울 수 없습니다. 감추려면 숨기기를 쓰세요.')
  }
  CATEGORIES.splice(CATEGORIES.indexOf(category), 1)
  storeCategories()
  return null
}

const BASIC_FIELDS = [
  'productCode', 'name', 'summary', 'categoryId', 'productType', 'regionType', 'countryRegion',
  'nights', 'days', 'defaultMinPax', 'defaultMaxPax', 'depositType', 'depositAmount', 'depositRate',
  'balanceDueDays', 'status', 'visible', 'displayOrder',
]
const DETAIL_FIELDS = ['highlightsHtml', 'detailHtml', 'includedHtml', 'excludedHtml', 'noticeHtml', 'cancelPolicyHtml']

/** 판매상태나 노출 여부에 상관없이 수정할 상품 하나를 찾는다. */
function findProductForEdit(id) {
  const product = PRODUCTS.find((entry) => entry.id === Number(id))
  if (!product) throw new ApiError(404, 'PRODUCT_NOT_FOUND', '상품이 없습니다.')
  return product
}

/** PATCH /api/admin/products/{id}/status — 화면이 본 상태와 같을 때만 판매상태를 바꾼다. */
export function changeAdminProductStatusMock(id, { fromStatus, status } = {}) {
  if (![fromStatus, status].every((value) => Object.hasOwn(PRODUCT_STATUS_MOVES, value))) {
    throw new ApiError(400, 'INVALID_INPUT', '판매상태를 확인해 주세요.')
  }
  const product = findProductForEdit(id)
  if (product.status !== fromStatus || !PRODUCT_STATUS_MOVES[fromStatus].includes(status)) {
    throw new ApiError(409, 'PRODUCT_INVALID_STATUS', '현재 판매상태에서 요청한 변경을 할 수 없습니다.')
  }
  product.status = status
  product.updatedAt = koreaIso()
  persistMockProducts(PRODUCTS)
  return null
}

/** 보관 상품은 편집할 수 없고 기본정보 저장으로 판매상태를 바꿀 수 없다. */
function editableProduct(id, basicInfo) {
  const product = findProductForEdit(id)
  if (product.status === 'ARCHIVED' || (basicInfo && product.status !== basicInfo.status)) {
    throw new ApiError(409, 'PRODUCT_INVALID_STATUS', '현재 판매상태에서 요청한 수정을 저장할 수 없습니다.')
  }
  return product
}

/** GET /api/admin/products/{id} — 관리자 수정 폼의 기존 값. */
export function adminProductEditMock(id) {
  const product = findProductForEdit(id)
  return Object.fromEntries(['id', ...BASIC_FIELDS, ...DETAIL_FIELDS].map((field) => [field, product[field] ?? null]))
}

/** POST /api/admin/products — 아직 출발일·이미지·일정이 없는 상품을 등록한다. */
export function createAdminProductMock(request) {
  return saveAdminProductMock(request)
}

/** PUT /api/admin/products/{id} — 기존 상품의 기본정보만 바꾼다. */
export function updateAdminProductMock(id, request) {
  return saveAdminProductMock(request, editableProduct(id, request))
}

/** 등록·수정의 입력을 확인하고 가짜 서버의 상품에 반영한다. */
function saveAdminProductMock(request, existing) {
  const errors = []
  if (!request.productCode?.trim()) errors.push({ field: 'productCode', reason: '상품코드를 입력해 주세요.' })
  if (!request.name?.trim()) errors.push({ field: 'name', reason: '상품명을 입력해 주세요.' })
  if (!CATEGORIES.some((category) => category.id === request.categoryId)) {
    errors.push({ field: 'categoryId', reason: '존재하는 카테고리를 선택해 주세요.' })
  }
  // 기본 최대 인원은 비울 수 있다(null = 인원 제한 없음). 값이 있을 때만 최소 인원과 견준다
  if (request.defaultMaxPax != null && request.defaultMaxPax < request.defaultMinPax) {
    errors.push({ field: 'defaultMaxPax', reason: '최대 인원은 최소 인원 이상이어야 합니다.' })
  }
  if (errors.length) throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', errors)
  if (PRODUCTS.some((product) => product.id !== existing?.id && product.productCode === request.productCode)) {
    throw new ApiError(409, 'PRODUCT_CODE_DUPLICATE', '이미 등록된 상품코드입니다.')
  }
  const product = existing ?? { id: Math.max(0, ...PRODUCTS.map(({ id }) => id)) + 1, images: [], itineraries: [] }
  const basic = Object.fromEntries(BASIC_FIELDS.map((field) => [field, request[field]]))
  Object.assign(product, basic, { displayOrder: request.displayOrder ?? 0, updatedAt: koreaIso() })
  if (!existing) {
    DETAIL_FIELDS.forEach((field) => { product[field] = null })
    PRODUCTS.push(product)
  }
  return storeAndRespond(product)
}

/**
 * PUT /api/admin/products/{id}/detail — 상세내용 여섯 칸만 바꾼다.
 * 서버처럼 칸이 하나라도 빠지면 400이고 아무것도 바꾸지 않는다. 앞뒤 빈칸을 지워 남는 것이 없으면 null 로 둔다.
 * HTML 거르기는 서버(HtmlSanitizer)만 한다 — 가짜 데이터는 받은 HTML을 그대로 둔다.
 */
export function updateAdminProductDetailMock(id, request) {
  if (DETAIL_FIELDS.some((field) => !Object.hasOwn(request ?? {}, field))) {
    throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.')
  }
  const product = editableProduct(id)
  DETAIL_FIELDS.forEach((field) => { product[field] = request[field]?.trim() || null })
  product.updatedAt = koreaIso()
  return storeAndRespond(product)
}

/** A-13 예시 사진에도 이번 실행에서 쓸 고유 번호를 붙인다. */
export function adminProductImagesMock(id) {
  const product = findProductForEdit(id)
  let order = 0
  product.images = product.images.map((image) => ({
    ...image, id: image.id ?? nextImageId++, displayOrder: image.imageType === 'THUMBNAIL' ? 1 : ++order,
  }))
  return product.images
}

/** 사진을 바꿀 수 있는 상품인지 확인한다. */
function editablePhotos(id) {
  if (findProductForEdit(id).status === 'ARCHIVED') {
    throw new ApiError(409, 'PRODUCT_INVALID_STATUS', '보관 상품은 사진을 바꿀 수 없습니다.')
  }
  return adminProductImagesMock(id)
}

/** 바꾼 사진을 고객 목록과 상세에도 반영한다. */
function replacePhotos(id, images) {
  const covers = images.filter((image) => image.imageType === 'THUMBNAIL')
  const gallery = images.filter((image) => image.imageType === 'GALLERY')
  if (covers.length > 1 || gallery.length > 30 || covers.length + gallery.length !== images.length) {
    throw new ApiError(400, 'INVALID_INPUT', '대표 사진은 한 장, 상세 사진은 30장까지입니다.')
  }
  const product = findProductForEdit(id)
  product.images = [...covers, ...gallery]
  product.updatedAt = koreaIso()
  return adminProductImagesMock(id)
}

/** 한 장을 임시 주소로 미리 본다. 실제 파일 형식 검사는 서버에서 한다. */
export function uploadAdminProductImageMock(id, file) {
  const images = editablePhotos(id)
  if (file.size > 10 * 1024 * 1024) throw new ApiError(413, 'FILE_TOO_LARGE', '사진은 한 장에 10MB까지입니다.')
  if (!/\.(jpe?g|png|webp)$/i.test(file.name) || !file.size) {
    throw new ApiError(400, 'INVALID_IMAGE', 'JPEG·PNG·WebP 사진만 올릴 수 있습니다.')
  }
  const imageType = images.some((i) => i.imageType === 'THUMBNAIL') ? 'GALLERY' : 'THUMBNAIL'
  const fileUrl = URL.createObjectURL(file)
  try {
    return replacePhotos(id, [...images, { imageType, fileUrl, altText: null }])
  } catch (error) {
    URL.revokeObjectURL(fileUrl)
    throw error
  }
}

/** 사진이 빠지거나 겹치면 배치 저장을 거절한다. */
export function saveAdminProductImagesMock(id, { base, images }) {
  const photos = editablePhotos(id)
  if (!samePhotos(photos, base)) throw new ApiError(409, 'PRODUCT_IMAGES_CHANGED', '사진이 바뀌었습니다. 다시 불러와 주세요.')
  const current = new Map(photos.map((image) => [image.id, image]))
  const invalid = new ApiError(400, 'INVALID_INPUT', '원본과 저장할 목록에 사진을 한 번씩 모두 넣어 주세요.')
  if (current.size !== images.length) throw invalid
  return replacePhotos(id, images.map(({ id, imageType, altText }) => {
    const image = current.get(id)
    if (!current.delete(id) || altText === undefined) throw invalid
    const text = altText?.trim() || null
    if (text && [...text].length > 200) throw new ApiError(400, 'INVALID_INPUT', '대체 글은 200자까지입니다.')
    return { ...image, imageType, altText: text }
  }))
}

/** 올린 사진을 지우면 임시 주소도 반납한다. */
export function deleteAdminProductImageMock(id, imageId) {
  const images = editablePhotos(id)
  const target = images.find((image) => image.id === imageId)
  if (!target) throw new ApiError(404, 'PRODUCT_IMAGE_NOT_FOUND', '상품 사진이 없습니다.')
  if (target.fileUrl.startsWith('blob:')) URL.revokeObjectURL(target.fileUrl)
  return replacePhotos(id, images.filter((image) => image !== target))
}

// 일정 칸의 글자 수 상한(명세 A-14 일정 저장) — 제목 말고는 비울 수 있다
const ITINERARY_LIMITS = { title: 200, hotel: 200, mealBreakfast: 100, mealLunch: 100, mealDinner: 100 }

/** GET /api/admin/products/{id}/itineraries — 판매상태·노출과 상관없이 일정을 1일차부터 읽는다. */
export function adminItinerariesMock(id) {
  return findProductForEdit(id).itineraries.map((entry) => ({ ...entry }))
}

/**
 * PUT /api/admin/products/{id}/itineraries — 일정을 통째로 바꾼다. 보낸 순서대로 dayNo 를 1부터 다시 매긴다.
 * 서버처럼 제목이 비었거나 글자 수를 넘으면 400(칸 이름 `days[0].title` — 0부터)이고 아무것도 바꾸지 않는다.
 * 글은 앞뒤 빈칸을 지우고, 제목 말고는 남는 것이 없으면 null 로 둔다. HTML 거르기는 서버(HtmlSanitizer)만 한다.
 */
export function saveAdminItinerariesMock(id, request) {
  const product = editableProduct(id)
  if (!Array.isArray(request?.days)) throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.')
  const errors = request.days.flatMap((entry, index) => [
    ...(entry?.title?.trim() ? [] : [{ field: `days[${index}].title`, reason: '제목을 입력해 주세요.' }]),
    ...Object.entries(ITINERARY_LIMITS)
      .filter(([field, max]) => (entry?.[field]?.length ?? 0) > max)
      .map(([field, max]) => ({ field: `days[${index}].${field}`, reason: `${max}자 이하로 입력해 주세요.` })),
  ])
  if (errors.length) throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', errors)
  const text = (value) => value?.trim() || null
  product.itineraries = request.days.map((entry, index) => day(index + 1, entry.title.trim(), text(entry.contentHtml),
    text(entry.hotel), [text(entry.mealBreakfast), text(entry.mealLunch), text(entry.mealDinner)]))
  product.updatedAt = koreaIso()
  storeAndRespond(product)
  return adminItinerariesMock(id)
}

/** A-15 관리자 상품 옵션 조회. 숨긴 옵션도 읽고, 미설정이면 null이다. */
export function adminSingleRoomOptionMock(id) {
  if (!Number.isSafeInteger(Number(id)) || Number(id) <= 0) {
    throw new ApiError(400, 'INVALID_INPUT', '상품 번호는 1 이상이어야 합니다.', [{ field: 'id', reason: '상품 번호는 1 이상이어야 합니다.' }])
  }
  const option = findProductForEdit(id).adminSingleRoomOption
  return option ? { ...option } : null
}

/** A-15 옵션을 모의 상품과 함께 저장하며 숨김과 재노출에도 번호를 유지한다. */
export function saveAdminSingleRoomOptionMock(id, request) {
  const current = adminSingleRoomOptionMock(id)
  const product = editableProduct(id)
  const name = typeof request?.name === 'string' ? request.name.trim() : ''
  const price = request?.price
  const visible = request?.visible
  const errors = []
  if (!name || [...name].length > 50) errors.push({ field: 'name', reason: '1인실 옵션 이름은 1~50자로 입력해 주세요.' })
  if (!isSingleRoomOptionPrice(price)) errors.push({ field: 'price', reason: '추가요금을 0원 이상 1억 원 이하의 정수로 입력해 주세요.' })
  if (typeof visible !== 'boolean') errors.push({ field: 'visible', reason: '고객 화면 노출 여부를 선택해 주세요.' })
  if (errors.length) throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', errors)

  // 모의 상품마다 한 옵션만 있어 처음 저장할 때 상품 번호를 옵션 번호로 쓴다.
  const option = { optionId: current?.optionId ?? product.id, name, price, visible }
  product.adminSingleRoomOption = option
  product.updatedAt = koreaIso()
  storeAndRespond(product)
  return { ...option }
}

function persistMockProducts(products) {
  try {
    sessionStorage.setItem(PRODUCT_STORE_KEY, JSON.stringify({
      version: PRODUCT_STORE_VERSION,
      products: products.map((p) => ({ ...p, images: originalPhotos.get(p.id) ?? [] })),
    }))
  } catch {
    // sessionStorage가 없는 실행에서는 메모리에만 보관한다.
  }
}

/** 가짜 서버의 상품을 이번 탭에 보관하고 저장 응답(AdminProductSaveResponse)을 만든다. */
function storeAndRespond(product) {
  persistMockProducts(PRODUCTS)
  const { id, productCode, name, status, visible } = product
  return { id, productCode, name, status, visible }
}

// ── 관리자 출발일 (A-20·A-21) ─────────────────────────────────────
// shortcut: 이번 실행의 메모리에만 둔다(새로고침하면 처음 값). 가짜 데이터로 화면을 볼 때만 쓰므로 sessionStorage 에 두지 않는다.

/** 만들거나 고친 출발건(번호 → AdminDeparture). 처음 읽는 상품의 출발건은 고객용 출발건에서 만든다 */
const ADMIN_DEPARTURES = new Map()
const SEEDED_PRODUCTS = new Set()
let nextDepartureId = 1

/** 상품의 고객용 출발건을 관리자 모양으로 한 번만 옮겨 둔다 */
function seedAdminDepartures(product, now) {
  if (SEEDED_PRODUCTS.has(product.id)) return
  SEEDED_PRODUCTS.add(product.id)
  for (const d of departuresOf(product, now)) {
    ADMIN_DEPARTURES.set(d.id, {
      ...d,
      productId: product.id,
      departureCode: null,
      minPax: product.defaultMinPax,
      maxPax: product.plan.maxPax,
      reservedPax: product.plan.maxPax - d.remainingPax,
      adminNote: null,
      prices: d.prices.map((p) => ({ ...p, listPrice: null })),
      createdAt: UPDATED_AT,
      updatedAt: UPDATED_AT,
    })
  }
}

/** 서버처럼 남은 자리·예약 가능·출발완료를 다시 계산한다(명세 1장) */
function toAdminDeparture(d, now) {
  const product = PRODUCTS.find((p) => p.id === d.productId)
  const today = koreaToday(now)
  const departed = d.departureDate < today && ['OPEN', 'GUARANTEED', 'CLOSED'].includes(d.status)
  const remainingPax = d.maxPax == null ? null : Math.max(d.maxPax - d.reservedPax, 0)
  const beforeDeadline = d.bookingDeadline == null ? d.departureDate > today : Date.parse(d.bookingDeadline) > now.getTime()
  const bookable = !departed && ['OPEN', 'GUARANTEED'].includes(d.status) && remainingPax !== 0 && beforeDeadline
  return {
    ...d,
    productCode: product.productCode,
    productName: product.name,
    status: departed ? 'DEPARTED' : d.status,
    remainingPax,
    bookable,
    adultPrice: d.prices.find((p) => p.ageType === 'ADULT').price,
  }
}

function departureNotFound() {
  return new ApiError(404, 'DEPARTURE_NOT_FOUND', '출발건이 없습니다.')
}

/** 번호로 출발건을 찾는다. 새로고침 뒤 상세·수정 주소로 바로 들어와도 보이게, 번호 규칙(상품 × 10,000,000 + …)의 상품을 먼저 채운다 */
function findAdminDeparture(id, now = new Date()) {
  const product = PRODUCTS.find((p) => p.id === Math.floor(Number(id) / 10_000_000))
  if (product) seedAdminDepartures(product, now)
  return ADMIN_DEPARTURES.get(Number(id))
}

/** GET /api/admin/departures?productId=&month=&status= — 그 달의 출발건. status를 주면 거른 상태(출발완료 포함)로 고른다 */
export function adminDeparturesMock({ productId, month, status }, now = new Date()) {
  const product = PRODUCTS.find((p) => p.id === Number(productId))
  if (!product) throw productNotFound()
  seedAdminDepartures(product, now)
  return [...ADMIN_DEPARTURES.values()]
    .filter((d) => d.productId === product.id && d.departureDate.startsWith(month))
    .sort((a, b) => a.departureDate.localeCompare(b.departureDate) || (a.startTime ?? '').localeCompare(b.startTime ?? '') || a.id - b.id)
    .map((d) => toAdminDeparture(d, now))
    .filter((d) => !status || d.status === status)
}

/** GET /api/admin/departures/{id} */
export function adminDepartureMock(id, now = new Date()) {
  const d = findAdminDeparture(id)
  if (!d) throw departureNotFound()
  return toAdminDeparture(d, now)
}

/** user-flow.md 4.3 — 상태 바꾸기 API로 갈 수 있는 방향 */
const STATUS_MOVES = { READY: ['OPEN'], OPEN: ['GUARANTEED', 'CLOSED'], GUARANTEED: ['CLOSED'], CLOSED: ['OPEN', 'GUARANTEED'] }

/** PATCH /api/admin/departures/{id}/status */
export function changeAdminDepartureStatusMock(id, { fromStatus, status }, now = new Date()) {
  const d = findAdminDeparture(id)
  if (!d) throw departureNotFound()
  const shown = toAdminDeparture(d, now).status
  // 서버처럼 출발일이 지난 출발건(준비중 포함)은 바꾸지 않는다
  if (d.departureDate < koreaToday(now) || shown !== fromStatus || !(STATUS_MOVES[shown] ?? []).includes(status)) {
    throw new ApiError(409, 'DEPARTURE_INVALID_STATUS', '다른 관리자가 먼저 바꿨거나 바꿀 수 없는 상태입니다.')
  }
  d.status = status
  return null
}

/** POST /api/admin/departures(id 가 null) · PUT /api/admin/departures/{id} — 서버 검사 중 화면이 보는 것만 흉내 낸다 */
export function saveAdminDepartureMock(id, request) {
  const existing = id == null ? null : findAdminDeparture(id)
  if (id != null && !existing) throw departureNotFound()
  const product = PRODUCTS.find((p) => p.id === (existing?.productId ?? Number(request.productId)))
  if (!product) throw productNotFound()
  const errors = []
  if (request.returnDate < request.departureDate) errors.push({ field: 'returnDate', reason: '귀국일은 출발일과 같거나 뒤여야 합니다.' })
  if (request.maxPax != null && request.maxPax < request.minPax) errors.push({ field: 'maxPax', reason: '최대 인원은 최소 인원 이상이어야 합니다.' })
  if (!request.prices.some((p) => p.ageType === 'ADULT')) errors.push({ field: 'prices', reason: '성인 가격을 입력해 주세요.' })
  if (errors.length) throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', errors)
  if (existing && request.maxPax != null && (existing.maxPax == null || request.maxPax < existing.maxPax)
      && request.maxPax < existing.reservedPax) {
    throw new ApiError(409, 'DEPARTURE_MAX_PAX_TOO_SMALL', `예약 인원(${existing.reservedPax}명)보다 작게 줄일 수 없습니다.`)
  }
  const bookingDeadline = request.bookingDeadline ?? `${addDays(request.departureDate, -3)}T23:59:59+09:00`
  const saved = {
    ...(existing ?? { id: nextDepartureId++, productId: product.id, status: 'READY', reservedPax: 0, createdAt: koreaIso() }),
    ...request,
    productId: existing?.productId ?? product.id,
    bookingDeadline,
    prices: request.prices.map((p) => ({ ...p })),
    updatedAt: koreaIso(),
  }
  ADMIN_DEPARTURES.set(saved.id, saved)
  return id == null ? { id: saved.id } : null
}

// ── 관리자 출발건 상세·명단 (A-23) ─────────────────────────────────
// shortcut: 예약은 출발건의 예약 인원(reservedPax)을 한두 명씩 나눈 가짜 예약으로 만든다. 예약 쪽 가짜 데이터와 이어지지 않는다.

const ROSTER_NAMES = ['김이음', '박여행', '이바다', '최산', '정하늘', '한솔', '오누리', '윤별']
const INACTIVE_RESERVATION = ['CANCELLED', 'REJECTED']

/** 출발건 하나의 가짜 예약(취소 예약 하나 포함). 같은 출발건이면 늘 같은 값 */
function mockReservationsOf(d) {
  const adult = d.prices.find((p) => p.ageType === 'ADULT').price
  const child = d.prices.find((p) => p.ageType === 'CHILD')?.price ?? adult
  const rows = []
  let left = d.reservedPax
  for (let i = 0; left > 0 || i === 0; i++) {
    const h = hash(`${d.id}:${i}`)
    const cancelled = i === 1 // 둘째 예약은 취소완료 — 좌석을 잡지 않으므로 인원에서 빼지 않는다
    const paxChild = !cancelled && left >= 2 && h % 3 === 0 ? 1 : 0
    const paxAdult = cancelled ? 1 : Math.min(left - paxChild, 1 + (h % 2))
    if (!cancelled && paxAdult + paxChild === 0) break
    if (!cancelled) left -= paxAdult + paxChild
    const totalAmount = paxAdult * adult + paxChild * child
    const status = cancelled ? 'CANCELLED' : ['CONFIRMED', 'REQUESTED', 'CANCEL_REQUESTED'][h % 3]
    const paid = status === 'REQUESTED' ? 0 : Math.round(totalAmount * (h % 2 ? 1 : 0.3) / 1000) * 1000
    const extra = status === 'CONFIRMED' && h % 4 === 0 ? 5000 : 0
    const name = ROSTER_NAMES[h % ROSTER_NAMES.length]
    rows.push({
      id: d.id * 100 + i + 1,
      reservationNo: `IE-${d.departureDate.slice(2).replaceAll('-', '')}-M${String(i + 1).padStart(5, '0')}`,
      requestedAt: `${addDays(d.departureDate, -30 + i)}T10:${String(i % 60).padStart(2, '0')}:00+09:00`,
      bookerName: name,
      bookerPhone: `010-****-${String(1000 + (h % 9000))}`,
      // 제주 3일 예시의 첫 일행은 신청 때 성인마다 1인실을 골랐다. 지금의 옵션 노출 여부와 무관하다.
      singleRoomQty: d.productId === 3 && i === 0 ? paxAdult : null,
      paxAdult,
      paxChild,
      paxInfant: 0,
      status,
      paymentStatus: cancelled ? 'REFUNDED' : paid === 0 ? 'UNPAID' : paid >= totalAmount ? 'PAID' : 'DEPOSIT_PAID',
      totalAmount,
      paidAmount: paid + extra,
      extraPaidAmount: extra,
      travelers: [
        ...Array.from({ length: paxAdult }, (_, k) => ({ ageType: 'ADULT', name: k === 0 ? name : `${name[0]}동행${k}`, birthDate: '1988-07-15', gender: k % 2 ? 'MALE' : 'FEMALE' })),
        ...Array.from({ length: paxChild }, () => ({ ageType: 'CHILD', name: `${name[0]}아이`, birthDate: '2018-05-05', gender: 'MALE' })),
      ],
    })
  }
  return rows
}

/** 출발건을 찾고 그 예약을 만든다. 행사취소한 출발건은 취소할 때 남긴 예약 */
function reservationsOfDeparture(id) {
  const d = findAdminDeparture(id)
  if (!d) throw departureNotFound()
  return CANCELLED_RESERVATIONS.get(d.id) ?? mockReservationsOf(d)
}

const CANCELLABLE_DEPARTURE = ['READY', 'OPEN', 'GUARANTEED', 'CLOSED']
/** 행사취소한 출발건 id → 취소할 때의 예약(취소완료로 바꾼 것). 출발건 응답에 섞이지 않게 따로 둔다 */
const CANCELLED_RESERVATIONS = new Map()

/** POST /api/admin/departures/{id}/cancel — 활성 예약을 모두 취소완료로, 받은 돈이 있는 예약 수를 환불 대기 건수로 센다 */
export function cancelAdminDepartureMock(id, { fromStatus, reasonType, confirmationDate }, now = new Date()) {
  const d = findAdminDeparture(id)
  if (!d) throw departureNotFound()
  if (!['MIN_PAX_NOT_MET', 'AGENCY'].includes(reasonType)) {
    throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', [{ field: 'reasonType', reason: '사유를 골라 주세요.' }])
  }
  const shown = toAdminDeparture(d, now).status
  if (d.departureDate < koreaToday(now) || shown !== fromStatus || !CANCELLABLE_DEPARTURE.includes(shown)) {
    throw new ApiError(409, 'DEPARTURE_INVALID_STATUS', '다른 관리자가 먼저 바꿨거나 행사취소할 수 없는 상태입니다.')
  }
  if (confirmationDate !== d.departureDate) {
    throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', [{ field: 'confirmationDate', reason: '출발일과 다릅니다.' }])
  }
  const rows = mockReservationsOf(d)
  const cancelled = rows.filter((r) => !INACTIVE_RESERVATION.includes(r.status))
  CANCELLED_RESERVATIONS.set(d.id, rows.map((r) => (cancelled.includes(r)
    ? { ...r, status: 'CANCELLED', paymentStatus: r.paidAmount > 0 ? 'REFUND_PENDING' : r.paymentStatus }
    : r)))
  d.status = 'CANCELLED'
  d.reservedPax = 0
  return {
    id: d.id,
    status: 'CANCELLED',
    cancelledReservationCount: cancelled.length,
    pendingRefundCount: cancelled.filter((r) => r.paidAmount > 0).length,
  }
}

/** GET /api/admin/departures/{id}/roster — 활성 예약의 여행자 전체와 합계 */
export function adminDepartureRosterMock(id) {
  const active = reservationsOfDeparture(id).filter((r) => !INACTIVE_RESERVATION.includes(r.status))
  const travelers = active.flatMap((r) =>
    r.travelers.map((t) => ({ reservationId: r.id, reservationNo: r.reservationNo, ...t })))
  const sum = (key) => active.reduce((total, r) => total + r[key], 0)
  return {
    departureId: Number(id),
    travelers,
    summary: {
      reservationCount: active.length,
      travelerCount: travelers.length,
      totalAmount: sum('totalAmount'),
      paidAmount: sum('paidAmount'),
      extraPaidAmount: sum('extraPaidAmount'),
    },
  }
}

/** GET /api/admin/departures/{id}/reservations?page=&size= — 취소 예약까지 신청 시각 순으로 한 쪽 */
export function adminDepartureReservationsMock(id, { page = 0, size = 20, forRosterFile = false } = {}) {
  const rows = reservationsOfDeparture(id).map((r) => {
    const row = { ...r }
    delete row.travelers // 명단은 /roster 에만
    if (!forRosterFile) delete row.singleRoomQty
    return row
  })
  return toPage(rows, Number(page), Number(size))
}

// ── 관리자 출발일 일괄 등록 (A-22) ─────────────────────────────────

/** 요청 키 → { fingerprint, ids }. 같은 키의 재시도는 처음 id 를, 내용이 다르면 409 */
const BULK_REQUESTS = new Map()

const BULK_AGE_ORDER = ['ADULT', 'CHILD', 'INFANT']

/** 객체 칸을 이름순으로 다시 늘어놓는다(목록 순서는 그대로) */
function sortKeys(value) {
  if (Array.isArray(value)) return value.map(sortKeys)
  if (value && typeof value === 'object') {
    return Object.fromEntries(Object.keys(value).sort().map((key) => [key, sortKeys(value[key])]))
  }
  return value
}

/** A-22 요청 지문. 서버처럼 칸 순서·가격 순서·마감일시의 시간대 표기가 달라도 같은 제출이면 같은 값이다 */
function bulkFingerprint(productId, openNow, departures) {
  return JSON.stringify(sortKeys({
    productId: Number(productId),
    openNow: Boolean(openNow),
    departures: (departures ?? []).map((d) => ({
      ...d,
      bookingDeadline: d.bookingDeadline == null ? null : new Date(d.bookingDeadline).getTime(),
      prices: [...(d.prices ?? [])].sort((a, b) => BULK_AGE_ORDER.indexOf(a.ageType) - BULK_AGE_ORDER.indexOf(b.ageType)),
    })),
  }))
}

/** POST /api/admin/departures/bulk — 줄을 모두 검사한 뒤 한꺼번에 만든다(하나라도 틀리면 아무것도 안 만든다) */
export function createAdminDeparturesBulkMock({ requestId, productId, openNow, departures }) {
  // shortcut: 마감일시를 비운 줄은 서버처럼 기본값을 채우지 않고 null로 견준다. 비운 줄과 기본값을 적은 줄을 같은 제출로 봐야 할 때 고친다
  const fingerprint = bulkFingerprint(productId, openNow, departures)
  const done = BULK_REQUESTS.get(requestId)
  if (done) {
    if (done.fingerprint !== fingerprint) {
      throw new ApiError(409, 'DEPARTURE_BULK_REQUEST_MISMATCH', '같은 요청 키로 처음과 다른 내용을 보냈습니다.')
    }
    return { ids: done.ids }
  }
  if (!departures?.length || departures.length > 366) {
    throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', [{ field: 'departures', reason: '1줄부터 366줄까지 등록할 수 있습니다.' }])
  }
  if (!PRODUCTS.some((p) => p.id === Number(productId))) throw productNotFound()
  // 서버(AdminDepartureSaveRequest·AdminDepartureService.validate)와 같은 검사 — 하나라도 틀리면 아무것도 만들지 않는다
  const today = koreaToday()
  const wholeWon = (n) => Number.isInteger(n) && n >= 0
  const errors = departures.flatMap((d, i) => {
    const row = []
    const at = (field, reason) => row.push({ field: `departures[${i}].${field}`, reason })
    if (d.returnDate < d.departureDate) at('returnDate', '귀국일은 출발일과 같거나 뒤여야 합니다.')
    if (d.departureDate < today) at('departureDate', '지난 날짜에는 출발건을 만들 수 없습니다.')
    if (!Number.isInteger(d.minPax) || d.minPax < 1) at('minPax', '1 이상의 정수로 입력해 주세요.')
    if (d.maxPax != null && (!Number.isInteger(d.maxPax) || d.maxPax < 1)) at('maxPax', '1 이상의 정수로 입력해 주세요.')
    else if (d.maxPax != null && d.maxPax < d.minPax) at('maxPax', '최대 인원은 최소 인원보다 작을 수 없습니다.')
    if (d.bookingDeadline != null && new Date(d.bookingDeadline) >= new Date(`${d.departureDate}T00:00:00+09:00`)) {
      at('bookingDeadline', '예약 마감은 출발일 0시보다 앞이어야 합니다.')
    }
    if (!d.prices.some((p) => p.ageType === 'ADULT')) at('prices', '성인 가격을 꼭 하나 넣어 주세요.')
    d.prices.forEach((p, k) => {
      if (!wholeWon(p.price)) at(`prices[${k}].price`, '0 이상의 원 단위 정수로 입력해 주세요.')
      if (p.listPrice != null && (!wholeWon(p.listPrice) || p.listPrice <= p.price)) {
        at(`prices[${k}].listPrice`, '정가는 판매가보다 커야 합니다. 할인이 없으면 비워 주세요.')
      }
    })
    return row
  })
  if (errors.length) throw new ApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', errors)
  const ids = departures.map((d) => {
    const { id } = saveAdminDepartureMock(null, { ...d, productId })
    if (openNow) ADMIN_DEPARTURES.get(id).status = 'OPEN'
    return id
  })
  BULK_REQUESTS.set(requestId, { fingerprint, ids })
  return { ids }
}
