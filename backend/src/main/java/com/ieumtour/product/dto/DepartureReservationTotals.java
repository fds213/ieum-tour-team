package com.ieumtour.product.dto;

/** 출발건의 활성 예약 수와 총액의 합(A-23 합계를 셀 때 쓰는 조회 결과). */
public record DepartureReservationTotals(long reservationCount, long totalAmount) {}
