package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepartureStatus;

/** 행사취소 결과 (A-24). 두 건수는 이번 요청에서 새로 취소한 예약 수와 새로 만든 환불 대기 건수. */
public record AdminDepartureCancelResult(
        long id, DepartureStatus status, int cancelledReservationCount, int pendingRefundCount) {}
