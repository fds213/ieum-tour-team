// A-10·A-11 판매상태 메뉴와 가짜 서버가 함께 쓰는 변경 규칙(docs/api/product.md).
export const PRODUCT_STATUS_MOVES = {
  DRAFT: ['ON_SALE', 'ARCHIVED'],
  ON_SALE: ['STOPPED', 'ARCHIVED'],
  STOPPED: ['ON_SALE', 'ARCHIVED'],
  ARCHIVED: ['STOPPED'],
}
