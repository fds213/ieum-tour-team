package com.ieumtour.product.dto;

/**
 * 예약 하나(또는 출발건의 활성 예약 전체)의 정정하지 않은 입금 합(A-23을 셀 때 쓰는 조회 결과).
 *
 * @param reservationId 출발건 합계일 때는 0
 * @param paidAmount 실제 받은 돈(추가요금 포함)
 * @param extraPaidAmount 그중 추가요금
 */
public record ReservationPaidTotals(long reservationId, long paidAmount, long extraPaidAmount) {}
