// 기본 카테고리의 식별자는 상품 예시 데이터와 카테고리 이전에서 유지한다.
// 표시와 이동에는 공개 카테고리 응답에 실제로 있는 항목만 쓴다.
export const HOME_CATEGORY_ID = { domestic: 1, overseas: 2, activity: 3 }

// 이전 서버의 최상위 체험과 현재 국내여행 아래 체험을 모두 읽는다.
export function findHomeActivity(categories, domestic) {
  return domestic?.children.find(({ id }) => id === HOME_CATEGORY_ID.activity)
    ?? categories?.find(({ id }) => id === HOME_CATEGORY_ID.activity)
}
