package com.ieumtour.product.entity;

/** 상품 유형 `TRAVEL_PRODUCT.product_type` (erd.md 3.2). 시티투어는 상품으로 두지 않는다(erd.md 5.8). */
public enum ProductType {
    /** 패키지 */
    PACKAGE,
    /** 자유여행 */
    FREE,
    /** 체험 */
    ACTIVITY
}
