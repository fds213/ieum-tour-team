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
    DEPARTED;

    /** 관리자가 이 상태에서 next로 바꿀 수 있는가 (product.md A-20 표, user-flow.md 4.3). */
    public boolean canChangeTo(DepartureStatus next) {
        return switch (this) {
            case READY -> next == OPEN;
            case OPEN -> next == GUARANTEED || next == CLOSED;
            case GUARANTEED -> next == CLOSED;
            case CLOSED -> next == OPEN || next == GUARANTEED;
            case CANCELLED, DEPARTED -> false;
        };
    }
}
