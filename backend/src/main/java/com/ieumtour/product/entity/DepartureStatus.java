package com.ieumtour.product.entity;

/** 출발건상태 `TRAVEL_DEPARTURE.status` (user-flow.md 4.3). */
public enum DepartureStatus {
    /** 준비 — 고객에게 보이지 않는다 */
    READY,
    /** 모객중 */
    OPEN,
    /** 출발확정 */
    GUARANTEED,
    /** 예약마감(관리자가 일찍 닫음). 정원·마감일시로 닫히는 것은 상태가 아니라 계산이다 */
    CLOSED,
    /** 행사취소 */
    CANCELLED,
    /** 출발완료 */
    DEPARTED
}
