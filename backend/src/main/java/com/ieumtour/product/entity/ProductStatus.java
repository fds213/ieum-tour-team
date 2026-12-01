package com.ieumtour.product.entity;

/** 상품 판매상태 `TRAVEL_PRODUCT.status` (erd.md 3.2). 고객에게 보이는 상품은 `ON_SALE`이면서 노출(`visible`)인 상품이다. */
public enum ProductStatus {
    /** 준비중 */
    DRAFT,
    /** 판매중 */
    ON_SALE,
    /** 판매중지 */
    STOPPED,
    /** 보관. 예약이 있는 상품은 지우지 않고 보관한다 */
    ARCHIVED
}
