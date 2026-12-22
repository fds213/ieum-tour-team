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

/** 상품 예약금 방식 (erd.md TRAVEL_PRODUCT.deposit_type) */
export const DEPOSIT_TYPE_LABEL = {
  FIXED: '정액',
  RATE: '비율',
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

/** 관리자 화면(A-20·A-21)의 출발건 상태 — 고객에게 보이지 않는 상태까지 (user-flow.md 4.3) */
export const ADMIN_DEPARTURE_STATUS_LABEL = {
  READY: '준비중',
  ...DEPARTURE_STATUS_LABEL,
  CANCELLED: '행사취소',
  DEPARTED: '출발완료',
}

/** 행사취소(A-24) 사유 — 환불 사유 코드와 같다 (erd.md REFUND.reason_type) */
export const DEPARTURE_CANCEL_REASON_LABEL = {
  MIN_PAX_NOT_MET: '인원미달',
  AGENCY: '여행사 사정',
}

/** 연령 구분 (erd.md DEPARTURE_PRICE.age_type) */
export const AGE_TYPE_LABEL = {
  ADULT: '성인',
  CHILD: '아동',
  INFANT: '유아',
}

/** 관리자 역할 (erd.md ADMIN_USER.role, user-flow.md 1.1) — MVP는 모두 SUPER */
export const ADMIN_ROLE_LABEL = {
  SUPER: '최고관리자',
  PRODUCT: '상품관리자',
  RESERVATION: '예약담당자',
}

/** 관리자 계정 상태 (erd.md ADMIN_USER.status, docs/api/member.md 1.3) */
export const ADMIN_STATUS_LABEL = {
  ACTIVE: '사용',
  DISABLED: '사용 중지',
}

/** SNS 종류 (docs/api/content.md 사이트 설정 snsLinks[].type) — 바닥글(C-51)의 SNS 링크 이름 */
export const SNS_LABEL = {
  INSTAGRAM: '인스타그램',
  FACEBOOK: '페이스북',
  THREADS: '스레드',
  YOUTUBE: '유튜브',
  BLOG: '블로그',
}

/**
 * 약관 종류 → 바닥글(C-51) 링크 이름 (docs/api/content.md 「약관」 termsType).
 * 약관 화면의 제목(명세의 정식 이름, 예: DOMESTIC_TRAVEL 은 「국내여행 표준약관」)과 달리 바닥글에 맞춰 줄인 이름이다.
 */
export const TERMS_TYPE_FOOTER_LABEL = {
  SERVICE: '이용약관',
  PRIVACY_POLICY: '개인정보처리방침',
  DOMESTIC_TRAVEL: '여행약관',
}

// ── 예약 (docs/user-flow.md 4.1·4.2, docs/api/reservation.md 1.4·1.5) ──

/** 예약상태 (user-flow.md 4.1) */
export const RESERVATION_STATUS_LABEL = {
  REQUESTED: '예약접수',
  CONFIRMED: '예약확정',
  CANCEL_REQUESTED: '취소요청',
  CANCELLED: '취소완료',
  REJECTED: '예약불가',
  COMPLETED: '여행완료',
}

/** 결제상태 (user-flow.md 4.2) */
export const PAYMENT_STATUS_LABEL = {
  UNPAID: '입금대기',
  DEPOSIT_PAID: '예약금입금 (잔금대기)',
  PAID: '결제완료',
  REFUND_PENDING: '환불대기',
  REFUNDED: '환불완료',
}

/** 예약 경로 (erd.md RESERVATION.channel) */
export const RESERVATION_CHANNEL_LABEL = {
  WEB: '고객 신청',
  PHONE: '전화',
  EMAIL: '이메일',
  KAKAO: '카카오톡',
  NAVER: '네이버',
  VISIT: '방문',
}

/** 결제 방식 — 신청할 때 고른다 (reservation.md 1.5) */
export const PAYMENT_PLAN_LABEL = {
  FULL: '전액 결제',
  DEPOSIT: '예약금 먼저, 잔금 나중',
}

/** 신청서의 결제 수단 (reservation.md 1.7) */
export const PAYMENT_METHOD_LABEL = {
  BANK_TRANSFER: '무통장입금',
  CARD: '테스트 카드',
}

/** 카드 주문과 카드 취소 (user-flow.md 4.2.1) */
export const CARD_PAYMENT_STATUS_LABEL = {
  READY: '결제 준비',
  CONFIRMING: '승인 확인 중',
  CHECK_REQUIRED: '확인 필요',
  APPROVED: '승인 완료',
  FAILED: '승인 실패',
  EXPIRED: '만료',
}

export const CARD_CANCELLATION_STATUS_LABEL = {
  PENDING: '취소 대기',
  PROCESSING: '취소 처리 중',
  CHECK_REQUIRED: '확인 필요',
  DONE: '취소 완료',
}

/** 입금 종류 (reservation.md 예약 상세 payments[].paymentType) */
export const PAYMENT_TYPE_LABEL = {
  DEPOSIT: '예약금',
  BALANCE: '잔금',
  FULL: '전액',
  EXTRA: '추가요금',
}

/** 성별 (reservation.md travelers[].gender) */
export const GENDER_LABEL = {
  MALE: '남',
  FEMALE: '여',
}

/** 환불 상태와 사유 유형 (reservation.md A-35) */
export const REFUND_STATUS_LABEL = {
  PENDING: '환불 대기',
  DONE: '환불 완료',
}

export const REFUND_REASON_TYPE_LABEL = {
  CUSTOMER: '고객 사정',
  AGENCY: '여행사 사정',
  MIN_PAX_NOT_MET: '인원 미달',
  ETC: '기타',
}

/** 소셜 로그인 제공자(C-20·C-21·C-25) */
export const MEMBER_PROVIDER_LABEL = { KAKAO: '카카오', GOOGLE: 'Google', NAVER: '네이버' }
