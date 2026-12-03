package com.ieumtour.product.entity;

/** 예약금 방식 `TRAVEL_PRODUCT.deposit_type` (erd.md 3.2). */
public enum DepositType {
    /** 정액: 1인 예약금 */
    FIXED,
    /** 비율: 총액의 몇 % */
    RATE
}
