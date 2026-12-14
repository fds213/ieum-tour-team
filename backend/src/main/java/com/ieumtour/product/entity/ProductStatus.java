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
    ARCHIVED;

    /** 판매를 시작한 뒤에는 준비중으로 돌아가지 않고, 보관은 판매중지로만 푼다. */
    public boolean canChangeTo(ProductStatus next) {
        return switch (this) {
            case DRAFT, STOPPED -> next == ON_SALE || next == ARCHIVED;
            case ON_SALE -> next == STOPPED || next == ARCHIVED;
            case ARCHIVED -> next == STOPPED;
        };
    }
}
