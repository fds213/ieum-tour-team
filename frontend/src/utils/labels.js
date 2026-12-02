/*
 * 코드 값 → 화면에 보일 이름. 서버는 대문자 코드(ON_SALE 등)를 그대로 보내고 이름은 화면이 붙인다(docs/api/README.md).
 * 이름은 docs/erd.md·docs/user-flow.md 의 표시명을 그대로 쓴다.
 */

/** 국내·해외 (erd.md TRAVEL_PRODUCT.region_type) */
export const REGION_TYPE_LABEL = {
  DOMESTIC: '국내',
  OVERSEAS: '해외',
}

/** 상품 유형 (erd.md TRAVEL_PRODUCT.product_type) */
export const PRODUCT_TYPE_LABEL = {
  PACKAGE: '패키지',
  FREE: '자유여행',
  ACTIVITY: '체험',
}

/** 상품 판매상태 (erd.md TRAVEL_PRODUCT.status) */
export const PRODUCT_STATUS_LABEL = {
  DRAFT: '준비중',
  ON_SALE: '판매중',
  STOPPED: '판매중지',
  ARCHIVED: '보관',
}

/** 고객에게 보이는 출발건 상태 (user-flow.md 출발건 상태) */
export const DEPARTURE_STATUS_LABEL = {
  OPEN: '모객중',
  GUARANTEED: '출발확정',
  CLOSED: '예약마감',
}

/** 연령 구분 (erd.md DEPARTURE_PRICE.age_type) */
export const AGE_TYPE_LABEL = {
  ADULT: '성인',
  CHILD: '아동',
  INFANT: '유아',
}
