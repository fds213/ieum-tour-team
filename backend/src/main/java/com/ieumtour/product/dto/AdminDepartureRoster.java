package com.ieumtour.product.dto;

import java.util.List;

/**
 * 출발건 하나의 인쇄 명단과 금액 합계(A-23, GET /api/admin/departures/{id}/roster).
 * 명단·합계 모두 취소완료·예약불가를 뺀 활성 예약만 쓴다. 명세: docs/api/product.md 「A-23 출발건 명단·합계」.
 *
 * @param travelers 활성 예약의 여행자 전체(쪽을 나누지 않는다)
 * @param summary 출발건 전체의 활성 예약 합계
 */
public record AdminDepartureRoster(long departureId, List<AdminDepartureRosterTraveler> travelers, Summary summary) {

    /**
     * 활성 예약 합계.
     *
     * @param paidAmount 실제 받은 돈(정정 제외, 추가요금 포함)
     * @param extraPaidAmount 그중 추가요금
     */
    public record Summary(
            long reservationCount, int travelerCount, long totalAmount, long paidAmount, long extraPaidAmount) {}
}
